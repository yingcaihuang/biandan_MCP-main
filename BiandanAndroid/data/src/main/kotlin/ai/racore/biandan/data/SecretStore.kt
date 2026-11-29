package ai.racore.biandan.data

/**
 * Named secrets (AI key, CalDAV passwords). The Android implementation (app/auth/KeystoreSecretStore.kt) encrypts with an
 * AES-GCM Keystore key. Values must never reach DataStore, Room, logs or backups.
 */
interface SecretStore {
    fun get(name: String): String?
    fun put(name: String, value: String)
    fun remove(name: String)
}

object SecretNames {
    const val AI_KEY = "ai.key"
    fun caldavPassword(sourceId: String) = "caldav.$sourceId"
}

/** In-memory store for tests. */
class MemorySecretStore : SecretStore {
    private val map = HashMap<String, String>()
    @Synchronized override fun get(name: String) = map[name]
    @Synchronized override fun put(name: String, value: String) { map[name] = value }
    @Synchronized override fun remove(name: String) { map.remove(name) }
}
