package ai.racore.biandan.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Swift: StoredCredential. Saved atomically as one blob; `refreshIssuedAt` is epoch ms. */
@Serializable
data class StoredCredential(
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("device_grant") val deviceGrant: String? = null,
    @SerialName("refresh_issued_at") val refreshIssuedAt: Long? = null,
) {
    fun toJson(): String = codec.encodeToString(serializer(), this)

    // Keep secrets out of accidental logs.
    override fun toString() = "StoredCredential(***)"

    companion object {
        private val codec = Json { ignoreUnknownKeys = true }
        fun fromJson(text: String): StoredCredential? =
            try { codec.decodeFromString(serializer(), text) } catch (e: Exception) { null }
    }
}

/** Persistent home of the refresh credential. The Android implementation (Keystore AES-GCM) lives in :app. */
interface CredentialStore {
    fun load(): StoredCredential?
    fun save(credential: StoredCredential)
    fun clear()
}

class InMemoryCredentialStore(private var value: StoredCredential? = null) : CredentialStore {
    var saves = 0
        private set
    override fun load() = value
    override fun save(credential: StoredCredential) { value = credential; saves++ }
    override fun clear() { value = null }
}
