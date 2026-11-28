package ai.racore.biandan.network

import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.OAuthConfig
import ai.racore.biandan.core.OAuthRequest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Calls the renewal service: first `/v1/device` (no grant yet), then `/v1/refresh` with the device grant. */
class TokenRenewer(
    private val transport: HttpTransport = HttpTransport(),
    private val refreshUrl: String = OAuthConfig.RENEWAL_REFRESH_URL,
    private val deviceUrl: String = OAuthConfig.RENEWAL_DEVICE_URL,
) {
    /** Throws [CloudException]; the caller decides what the status means for the stored credential. */
    fun renew(credential: StoredCredential): JsonObject {
        val headers = linkedMapOf("Content-Type" to "application/json")
        val url = credential.deviceGrant?.let { headers["Authorization"] = "Bearer $it"; refreshUrl } ?: deviceUrl
        val body = JsonObject(mapOf("refresh_token" to JsonPrimitive(credential.refreshToken))).toString()
        return transport.requestJson("POST", url, headers, body)
    }
}

/** Exchanges the authorization code (PKCE) for tokens at the provider's token endpoint. */
class OAuthTokenClient(
    private val transport: HttpTransport = HttpTransport(),
    private val tokenUrl: String = OAuthConfig.TOKEN_URL,
) {
    /** Returns the raw token reply; hand it to [RenewingAuthProvider.completeSignIn]. */
    fun exchange(request: OAuthRequest, code: String): JsonObject = transport.requestJson(
        "POST", tokenUrl,
        headers = mapOf("Accept" to "application/json"),
        body = request.tokenForm(code),
        contentType = "application/x-www-form-urlencoded",
    )
}
