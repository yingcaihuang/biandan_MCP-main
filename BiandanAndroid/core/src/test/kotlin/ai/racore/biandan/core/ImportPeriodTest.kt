package ai.racore.biandan.core

import org.junit.Assert.*
import org.junit.Test

class ImportPeriodTest {
    private fun source(period: ImportSyncPeriod?, last: Long? = null, kind: ImportKind = ImportKind.URL, enabled: Boolean = true) =
        ImportSource("s", kind, "n", "1", "https://x", null, period, last, enabled, 0)
    private val min = 60_000L

    @Test fun codesRoundTripAndTitles() {
        for (p in ImportSyncPeriod.choices) assertEquals(p, ImportSyncPeriod.fromCode(p.code))
        assertEquals(listOf("仅手动", "一次性", "15 分钟", "30 分钟", "1 小时", "3 小时", "6 小时", "每天"), ImportSyncPeriod.choices.map { it.title })
        assertNull(ImportSyncPeriod.fromCode(-5))
        assertEquals("每天自动同步一次", ImportSyncPeriod.Every(1440).caption)
    }

    @Test fun eachSourceFollowsItsOwnPeriod() {
        val now = 1_000 * min
        val fast = source(ImportSyncPeriod.Every(15), last = now - 20 * min)
        val slow = source(ImportSyncPeriod.Every(180), last = now - 20 * min)
        assertTrue(ImportSchedule.isDue(fast, now)); assertFalse(ImportSchedule.isDue(slow, now))
        assertTrue(ImportSchedule.isDue(source(ImportSyncPeriod.Every(60)), now))
        assertFalse(ImportSchedule.isDue(source(ImportSyncPeriod.Manual), now))
        assertFalse(ImportSchedule.isDue(fast.copy(enabled = false), now))
        assertFalse(ImportSchedule.isDue(source(ImportSyncPeriod.Every(15), kind = ImportKind.FILE), now))
    }

    @Test fun oneOffSourcesOnlyRetryUntilTheFirstImportSucceeds() {
        val now = 1_000 * min
        assertTrue(ImportSchedule.isDue(source(ImportSyncPeriod.Once), now))
        val done = source(ImportSyncPeriod.Once, last = now - 99_999 * min)
        assertFalse(ImportSchedule.isDue(done, now))
        assertTrue(done.completed)
        assertEquals("一次性 · 已完成，不再自动同步", ImportSchedule.periodText(done))
        assertEquals("一次性 · 等待首次导入", ImportSchedule.periodText(source(ImportSyncPeriod.Once)))
    }

    @Test fun unknownPeriodFollowsTheDefault() {
        assertEquals("跟随默认（每 30 分钟）", ImportSchedule.periodText(source(null)))
        assertEquals(30, ImportSchedule.effectiveMinutes(source(null)))
        assertNull(ImportSchedule.effectiveMinutes(source(null), defaultMinutes = 0))
        assertEquals("每天", ImportSchedule.periodText(source(ImportSyncPeriod.Every(1440))))
    }

    @Test fun dueSourcesSkipsQueued() {
        val a = source(ImportSyncPeriod.Every(15)).copy(id = "a"); val b = a.copy(id = "b")
        assertEquals(listOf("b"), ImportSchedule.dueSources(listOf(a, b), 0, queued = { it == "a" }).map { it.id })
    }
}
