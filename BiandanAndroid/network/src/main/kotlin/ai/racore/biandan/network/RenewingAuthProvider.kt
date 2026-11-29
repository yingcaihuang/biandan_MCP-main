package ai.racore.biandan.network

import ai.racore.biandan.core.AccountProfile
import ai.racore.biandan.core.AuthException
import ai.racore.biandan.core.AuthProvider
import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.RenewalStatus
import ai.racore.biandan.core.intValue
import ai.racore.biandan.core.string
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Swift: TokenProvider. The access token lives in memory only and expires `expires_in - min(60s, 10%)` early.
 * Renewal is lazy and serialized: concurrent callers wait on one lock, then reuse the fresh token, so one
 * renewal serves all of them. `accessToken(rejected = old)` forces a new token after a 401.
 * Reauthorization errors clear the store; 403/429/503/network errors keep it (RenewalUnavailable).
 */
class RenewingAuthProvider(
    private val store: CredentialStore,
    private val renewer: TokenRenewer = TokenRenewer(),
    private val clock: () -> Long = System::currentTimeMillis,
) : AuthProvider {
    private val lock = Any()
    private var accessToken: String? = null
    private var expiresAt = 0L
    private var accessExpiresAt: Long? = null
    private var credential: StoredCredential? = try { store.load() } catch (e: Exception) { null }

    override val isSignedIn: Boolean get() = synchronized(lock) { credential != null }

    /** Snapshot for display; contains no token content. */
    fun renewalStatus(): RenewalStatus = synchronized(lock) {
        val live = accessToken != null && clock() < expiresAt
        RenewalStatus(
            nextRenewalAt = if (live) expiresAt else null,
            accessExpiresAt = if (live) accessExpiresAt else null,
            refreshIssuedAt = credential?.refreshIssuedAt,
            deviceGrantExpiry = RenewalStatus.jwtExpiry(credential?.deviceGrant),
        )
    }

    /** Accepts the provider's token reply after the browser authorization and returns display data. */
    fun completeSignIn(reply: JsonObject): AccountProfile = synchronized(lock) {
        accessToken = null
        credential = null
        accept(reply)
        IdToken.profile(reply.string("id_token")) ?: AccountProfile("华为账号")
    }

    override fun signOut() = synchronized(lock) {
        accessToken = null
        expiresAt = 0L
        accessExpiresAt = null
        credential = null
        store.clear()
    }

    override fun accessToken(rejected: String?): String = synchronized(lock) {
        accessToken?.let { if (it != rejected && clock() < expiresAt) return it }
        val current = credential ?: throw AuthException.NotSignedIn
        renew(current)
    }

    private fun renew(current: StoredCredential): String {
        val reply = try {
            renewer.renew(current)
        } catch (e: CloudException) {
            if (e.isReauthorizationRequired) {
                accessToken = null
                expiresAt = 0L
                credential = null
                try { store.clear() } catch (_: Exception) { }
                throw AuthException.ReauthorizationRequired
            }
            throw AuthException.RenewalUnavailable(e.status)
        }
        if (reply.string("device_grant").isNullOrEmpty()) throw AuthException.InvalidResponse("the renewal service returned no device grant")
        accept(reply)
        return accessToken!!
    }

    private fun accept(reply: JsonObject) {
        val token = reply.string("access_token")
        val refresh = reply.string("refresh_token") ?: credential?.refreshToken
        val grant = reply.string("device_grant") ?: credential?.deviceGrant
        val rawExpiry = (reply["expires_in"] as? JsonPrimitive)?.takeIf { !it.isString }?.intValue()
        if (!isValidToken(token) || !isValidToken(refresh) || rawExpiry == null || rawExpiry <= 0) {
            throw AuthException.InvalidResponse("no usable token or lifetime in the reply")
        }
        if (grant != null && !isValidToken(grant)) throw AuthException.InvalidResponse("invalid device grant in the reply")
        val now = clock()
        val rotated = refresh != credential?.refreshToken
        val issuedAt = if (rotated) now else credential?.refreshIssuedAt ?: now
        val next = StoredCredential(refresh!!, grant, issuedAt)
        if (next != credential) {
            store.save(next)
            credential = next
        }
        val ahead = minOf(60.0, rawExpiry / 10.0)
        accessToken = token
        accessExpiresAt = now + rawExpiry * 1000L
        expiresAt = now + ((rawExpiry - ahead) * 1000).toLong()
    }

    companion object {
        /** 1..4096 printable ASCII bytes without spaces. */
        fun isValidToken(value: String?): Boolean {
            if (value == null) return false
            val bytes = value.toByteArray(Charsets.UTF_8)
            return bytes.size in 1..4096 && bytes.all { it.toInt() in 33..126 }
        }
    }
}
