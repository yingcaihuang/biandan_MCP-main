package ai.racore.biandan.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 新建默认分类（Swift TodoList.defaultTaskListID）和导入失败退避（Swift ImportBackoff / ImportSchedule.retryInterval）。 */
class DefaultListAndBackoffTest {
    @Test fun defaultListPrefersWork() {
        val withWork = listOf(ListRef(TodoList.DEFAULT_ID, "未分类"), ListRef("7", "工作"), ListRef("8", "生活"))
        assertEquals("7", TodoList.defaultTaskListId(withWork))
        val noWork = listOf(ListRef(TodoList.DEFAULT_ID, "未分类"), ListRef("8", "生活"))
        assertEquals("n:工作", TodoList.defaultTaskListId(noWork))
        // 只认名字正好是「工作」的分类，「工作日」不算。
        assertEquals("n:工作", TodoList.defaultTaskListId(listOf(ListRef("9", "工作日"))))
    }

    @Test fun pendingIds() {
        assertEquals("工作", TodoList.pendingName("n:工作"))
        assertNull(TodoList.pendingName("7")); assertNull(TodoList.pendingName("n: "))
        val p = TodoList.pending("工作")
        assertTrue(p.isPending); assertEquals("工作", p.displayName); assertEquals(7, TodoList.pendingColorIndex("工作"))
        assertFalse(TodoList("7", "工作", 7).isPending)
        assertTrue(TodoList.pendingColorIndex("随便什么") in 0..9)
    }

    @Test fun aiCategoryReplacesPendingDefault() {
        val c = ScheduleCandidate("开会").apply { date = LocalDate.of(2026, 12, 2)!!; category = CandidateCategory.Existing("8") }
        val draft = QuickAddParser.parse("开会", LocalDate.of(2026, 12, 1)!!)
        val pending = QuickAddAi.merge(c, draft, NewTaskPreset(listId = "n:工作"), "开会")!!
        assertEquals("8", pending.listId)
        val c2 = ScheduleCandidate("开会").apply { date = LocalDate.of(2026, 12, 2)!!; category = CandidateCategory.Existing("8") }
        val pinned = QuickAddAi.merge(c2, draft, NewTaskPreset(listId = "42"), "开会")!!
        assertEquals("42", pinned.listId)
    }

    @Test fun backoffDelays() {
        assertNull(ImportBackoff.delayMinutes(2, 30))
        assertEquals(60, ImportBackoff.delayMinutes(3, 30))
        assertEquals(120, ImportBackoff.delayMinutes(4, 30))
        assertEquals(10, ImportBackoff.delayMinutes(3, 0))
        assertEquals(12 * 60, ImportBackoff.delayMinutes(20, 1440))
        assertFalse(ImportBackoff.shouldPause(7)); assertTrue(ImportBackoff.shouldPause(8))
    }

    @Test fun failuresCountFromNewestLogs() {
        assertEquals(2, ImportBackoff.consecutiveFailures(listOf("超时", "404", null, "超时")))
        assertEquals(0, ImportBackoff.consecutiveFailures(listOf(null, "超时")))
        // 部分写入失败说明拉取成功，打断连续失败。
        assertEquals(1, ImportBackoff.consecutiveFailures(listOf("超时", ImportBackoff.partialMessage(3), "超时")))
        assertEquals("3 条没能写入", ImportBackoff.partialMessage(3))
    }

    @Test fun retryAtFollowsEachSourcesPeriod() {
        val min = 60_000L
        val src = ImportSource("s", ImportKind.URL, "n", "1", "https://x", null, ImportSyncPeriod.Every(30), 0, true, 0)
        assertNull(ImportSchedule.retryAt(src, 2, 1000))
        assertEquals(1000 + 60 * min, ImportSchedule.retryAt(src, 3, 1000))
        val once = src.copy(period = ImportSyncPeriod.Once, lastSyncAt = null)
        assertEquals(30, ImportSchedule.retryInterval(once))
        assertEquals(0, ImportSchedule.retryInterval(src.copy(period = ImportSyncPeriod.Manual)))
        // 退避期内不自动同步，过了再同步。
        val now = 100 * min
        val due = src.copy(lastSyncAt = 0)
        assertTrue(ImportSchedule.isDue(due, now))
        assertFalse(ImportSchedule.isDue(due, now, retryAt = now + min))
        assertTrue(ImportSchedule.isDue(due, now, retryAt = now - min))
        assertEquals(emptyList<String>(), ImportSchedule.dueSources(listOf(due), now, retryAt = { now + min }).map { it.id })
    }
}
