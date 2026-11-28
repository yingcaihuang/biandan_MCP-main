package ai.racore.biandan.core
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test
/** Reproduces the 打卡 bug: a daily habit has one occurrence per day and the page used to show one card per occurrence. */
class HabitStatsTest {
    private val today = LocalDate.of(2026, 11, 21)!!
    private fun rec(kind: RecordKind, id: String, vararg attrs: Pair<String, Any>) =
        RawRecord(kind, id, 1, JsonObject(attrs.associate { (k, v) -> k to if (v is Int) JsonPrimitive(v) else JsonPrimitive(v.toString()) }))
    private fun habit(id: String) = rec(RecordKind.TASK, "t$id", "id1" to id, "taskTitle" to "习惯 $id", "id3" to "1",
        "startTime" to "2026-11-01", "endTime" to "2026-12-31", "isLoop" to 2, "loopSet" to LoopSet.DAILY.rawValue, "unitTimeNumber" to 1)
    private fun day(task: String, d: Int, done: Boolean) = String.format("2026-11-%02d", d).let { iso ->
        rec(RecordKind.SHOW_TASK, "o$task$d", "id1" to task, "id2" to "$task-$d", "startTime" to iso, "endTime" to iso,
            "completedCount" to (if (done) 1 else 0), "isFinish" to (if (done) 1 else 0), "recentFinishedTime" to (if (done) "$iso 08:00:00" else ""))
    }
    private fun snapshot(): DataSnapshot {
        // Habit h: days 1..21, done on 1..5, missed 6, done 7..20, today (21) still open. Habit g: one future day only.
        val occ = (1..21).map { day("h", it, done = it != 6 && it != 21) } + day("g", 25, false)
        return DataSnapshot(tasks = listOf(habit("h"), habit("g")), occurrences = occ)
    }
    private fun summaries() = HabitStats.summaries(snapshot().items(OccurrenceQuery(habit = true, status = QueryStatus.ALL, includeUndated = true)), today)

    @Test fun oneSummaryPerHabitTask() {
        val s = summaries()
        assertEquals(listOf("h", "g"), s.map { it.id })
    }
    @Test fun streakSkipsTodaysOpenOccurrenceAndBreaksOnMiss() {
        val h = summaries().first { it.id == "h" }
        assertEquals(14, h.streak)
        assertEquals(14, h.best)
        assertEquals(19, h.total)
        assertTrue(h.needsCheckIn)
        assertEquals("天", h.unit)
        assertEquals("h-21", h.current?.id)
    }
    @Test fun habitWithoutTodayOccurrenceNeedsNoCheckIn() {
        val g = summaries().first { it.id == "g" }
        assertNull(g.current)
        assertFalse(g.needsCheckIn)
        assertEquals(0, g.streak)
    }
    @Test fun quadrantScopeHidesPastPendingOccurrences() {
        // Same rule as Swift quadrantItems: the 全部待办 scope drops overdue items (they live in 逾期).
        val all = snapshot().items(OccurrenceQuery(includeUndated = true))
        val shown = OverdueFilter.apply(all, SidebarItem.All, today)
        assertEquals(listOf("h-21", "g-25"), shown.map { it.id })
    }
}
