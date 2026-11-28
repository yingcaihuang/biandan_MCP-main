package ai.racore.biandan
import ai.racore.biandan.avatar.AvatarCache
import ai.racore.biandan.avatar.ProfileStore
import ai.racore.biandan.avatar.avatarInitial
import ai.racore.biandan.core.AccountProfile
import org.junit.Assert.*
import org.junit.Test
class AvatarTest {
    @Test fun cacheKeyIsStableHashWithoutUrl() {
        val k = AvatarCache.key("https://a.example.invalid/p.png")
        assertEquals(64, k.length)
        assertEquals(k, AvatarCache.key("https://a.example.invalid/p.png"))
        assertNotEquals(k, AvatarCache.key("https://a.example.invalid/q.png"))
        assertFalse(k.contains("example"))
    }
    @Test fun onlyHttpsIsAllowed() {
        assertTrue(AvatarCache.isAllowed("https://a.example.invalid/p.png"))
        assertFalse(AvatarCache.isAllowed("http://a.example.invalid/p.png"))
        assertFalse(AvatarCache.isAllowed("file:///sdcard/p.png"))
        assertFalse(AvatarCache.isAllowed(""))
    }
    @Test fun sampleSizeKeepsAtLeastTarget() {
        assertEquals(1, AvatarCache.sampleSize(100, 100, 132))
        assertEquals(1, AvatarCache.sampleSize(200, 200, 132))
        assertEquals(2, AvatarCache.sampleSize(300, 300, 132))
        assertEquals(8, AvatarCache.sampleSize(1200, 4000, 132))
        assertEquals(1, AvatarCache.sampleSize(0, 0, 132))
    }
    @Test fun initialFallsBackToBianNotHua() {
        assertEquals("小", avatarInitial("小明"))
        assertEquals("A", avatarInitial("  Ann"))
        assertEquals("\uD842\uDFB7", avatarInitial("\uD842\uDFB7野"))
        assertEquals("便", avatarInitial(null))
        assertEquals("便", avatarInitial(" "))
    }
    @Test fun refreshRule() {
        val day = ProfileStore.REFRESH_AFTER_MS
        val ok = AccountProfile("小明", "https://a.example.invalid/p.png")
        assertTrue(ProfileStore.needsRefresh(null, 0, 1000))
        assertTrue(ProfileStore.needsRefresh(AccountProfile(ProfileStore.PLACEHOLDER_NAME), 1000, 2000))
        assertFalse(ProfileStore.needsRefresh(ok, 1000, 2000))
        assertTrue(ProfileStore.needsRefresh(ok, 1000, 1000 + day + 1))
    }
    private class Mem : ai.racore.biandan.avatar.ProfileBacking {
        val s = HashMap<String, String?>(); val l = HashMap<String, Long>()
        override fun getString(key: String) = s[key]
        override fun getLong(key: String) = l[key] ?: 0L
        override fun write(strings: Map<String, String?>, longs: Map<String, Long>) { s.putAll(strings); l.putAll(longs) }
        override fun clear() { s.clear(); l.clear() }
    }
    @Test fun profilePersistsAndClears() {
        val mem = Mem()
        ProfileStore(mem).save(AccountProfile("小明", "https://a.example.invalid/p.png"), now = 5L)
        val reopened = ProfileStore(mem)
        assertEquals(AccountProfile("小明", "https://a.example.invalid/p.png"), reopened.load())
        assertEquals(5L, reopened.checkedAt())
        reopened.save(AccountProfile("小明", null), now = 6L)
        assertNull(reopened.load()!!.avatarUrl)
        reopened.clear()
        assertNull(reopened.load()); assertEquals(0L, reopened.checkedAt())
        assertTrue(mem.s.isEmpty())
    }
    @Test fun readUpToReturnsShortBodiesInsteadOfEndOfFile() {
        // Regression: the body was read with BufferedSource.readByteArray(limit), which throws EOFException for any
        // image smaller than the limit, so no avatar was ever shown on Android.
        val src = okio.Buffer().write(ByteArray(5623) { 1 })
        assertEquals(5623, AvatarCache.readUpTo(src, AvatarCache.MAX_BYTES + 1).size)
    }
    @Test fun readUpToStopsAtTheLimit() {
        val src = okio.Buffer().write(ByteArray(30_000))
        assertTrue(AvatarCache.readUpTo(src, 9_000).size in 9_000..16_384)
    }
}
