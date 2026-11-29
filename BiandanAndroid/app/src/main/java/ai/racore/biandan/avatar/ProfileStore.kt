package ai.racore.biandan.avatar
import ai.racore.biandan.core.AccountProfile
import android.content.Context
/** Minimal storage seam so persistence can be tested without Android. */
interface ProfileBacking {
    fun getString(key: String): String?
    fun getLong(key: String): Long
    fun write(strings: Map<String, String?>, longs: Map<String, Long>)
    fun clear()
}
private class PrefsBacking(context: Context) : ProfileBacking {
    private val prefs = context.getSharedPreferences("account_profile", Context.MODE_PRIVATE)
    override fun getString(key: String) = prefs.getString(key, null)
    override fun getLong(key: String) = prefs.getLong(key, 0L)
    override fun write(strings: Map<String, String?>, longs: Map<String, Long>) {
        prefs.edit().apply { strings.forEach { (k, v) -> putString(k, v) }; longs.forEach { (k, v) -> putLong(k, v) } }.apply()
    }
    override fun clear() { prefs.edit().clear().apply() }
}
/** Nickname + avatar URL (no tokens) so they are available right after a restart. Cleared on sign-out. */
class ProfileStore(private val backing: ProfileBacking) {
    constructor(context: Context) : this(PrefsBacking(context))
    fun load(): AccountProfile? {
        val name = backing.getString("name")?.takeIf { it.isNotEmpty() } ?: return null
        return AccountProfile(name, backing.getString("avatar"))
    }
    /** Milliseconds of the last successful lookup; 0 when never. */
    fun checkedAt(): Long = backing.getLong("checkedAt")
    fun save(profile: AccountProfile, now: Long = System.currentTimeMillis()) {
        backing.write(mapOf("name" to profile.displayName, "avatar" to profile.avatarUrl), mapOf("checkedAt" to now))
    }
    fun clear() { backing.clear() }
    companion object {
        const val REFRESH_AFTER_MS = 24 * 3_600_000L
        /** A lookup is due when there is no usable avatar/name yet or the last one is older than a day. */
        fun needsRefresh(saved: AccountProfile?, checkedAt: Long, now: Long): Boolean =
            saved == null || saved.displayName == PLACEHOLDER_NAME || now - checkedAt > REFRESH_AFTER_MS
        const val PLACEHOLDER_NAME = "华为账号"
    }
}
