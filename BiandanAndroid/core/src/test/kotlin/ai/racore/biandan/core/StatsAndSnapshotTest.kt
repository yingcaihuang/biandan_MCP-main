package ai.racore.biandan.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun rec(kind: RecordKind, id: String, vararg attrs: Pair<String, Any>): RawRecord =
    RawRecord(kind, id, 1, JsonObject(attrs.associate { (k, v) ->
        k to when (v) { is Int -> JsonPrimitive(v); is Boolean -> JsonPrimitive(if (v) 1 else 0); else -> JsonPrimitive(v.toString()) }
    }))

/** Port of StatsTests.swift (same fixture), plus counts / OverdueFilter / DrawerModel checks (no Swift tests exist for those; expected values derived from the Swift implementation). */
class StatsAndSnapshotTest {
    private val today = LocalDate.of(2026, 11, 21)!!

    private fun task(id: String, start: String, end: String, undated: Boolean = false, repeating: Boolean = false, urgentImportant: Boolean = false) =
        rec(RecordKind.TASK, "t$id",
            "id1" to id, "taskTitle" to "任务 $id", "taskContent" to "", "id3" to "1", "startTime" to start, "endTime" to end,
            "haveNoTime" to undated, "isLoop" to repeating, "loopSet" to (if (repeating) LoopSet.DAILY.rawValue else 0),
            "isImportant" to urgentImportant, "isUrgency" to urgentImportant,
            "validStartTime" to "00:00:00", "validEndTime" to "23:59:00", "unitTimeNumber" to 1)

    private fun occ(task: String, id2: String, day: String, done: Boolean = false, end: String = day, rid: String = "o$id2") =
        rec(RecordKind.SHOW_TASK, rid,
            "id1" to task, "id2" to id2, "startTime" to day, "endTime" to end,
            "validStartTime" to "00:00:00", "validEndTime" to "23:59:00",
            "completedCount" to (if (done) 1 else 0), "isFinish" to done,
            "recentFinishedTime" to (if (done) "$day 08:00:00" else ""))

    private fun snapshot() = DataSnapshot(
        tasks = listOf(
            task("a", "2026-11-20", "2026-11-20"),
            task("b", "2026-11-18", "2026-11-18", urgentImportant = true),
            task("c", "1970-01-01", "2100-12-31", undated = true),
            task("d", "2026-11-01", "2026-11-01"),
            task("e", "2026-11-25", "2026-12-31", repeating = true),
        ),
        occurrences = listOf(
            occ("a", "a", "2026-11-20", done = true),
            occ("b", "b", "2026-11-18"),
            occ("c", "c", "1970-01-01", end = "2100-12-31"),
            occ("d", "d", "2026-11-01", done = true),
            occ("e", "e1", "2026-11-25"), occ("e", "e2", "2026-11-26"), occ("e", "e3", "2026-11-27"),
        ),
    )

    @Test fun weekSummary() {
        val s = StatsCalculator.summary(snapshot(), StatsRange.WEEK, today, 1)
        assertEquals(LocalDate.of(2026, 11, 15), s.start)
        assertEquals(7, s.buckets.size)
        assertEquals("11-01 completion is out of range", 1, s.completed)
        assertEquals(1, s.buckets[5].completed)
        assertEquals(2, s.dueTotal)
        assertEquals(1, s.dueCompleted)
        assertEquals(0.5, s.onTimeRate!!, 0.0)
        assertEquals(1, s.overdue)
        val q = s.quadrants.associate { it.quadrant to it.count }
        assertEquals(1, q[Quadrant.IMPORTANT_URGENT])
        assertEquals("several occurrences of a repeating task count once", 2, q[Quadrant.NEITHER])
        assertEquals(listOf(3), s.lists.map { it.count })
    }

    @Test fun quarterBucketsByWeek() {
        val s = StatsCalculator.summary(snapshot(), StatsRange.QUARTER, today, 1)
        assertEquals(1, s.start.weekday)
        assertTrue(s.buckets.all { it.start.weekday == 1 })
        assertEquals(2, s.buckets.sumOf { it.completed })
        assertTrue(s.buckets.last().start <= today)
    }

    @Test fun durationText() {
        assertEquals("45 分钟", StatsCalculator.durationText(45.0))
        assertEquals("2 小时", StatsCalculator.durationText(120.0))
        assertEquals("2 小时 5 分", StatsCalculator.durationText(125.6))
    }

    @Test fun countsAndOverdueFilter() {
        val snap = snapshot()
        val c = snap.counts(today, 1)
        assertEquals(2, c.completed)
        assertEquals(0, c.abandoned)
        assertEquals(5, c.allPending)
        assertEquals(1, c.undated)
        assertEquals(1, c.overdue)
        assertEquals(0, c.today)           // nothing spans 2026-11-21
        assertEquals(3, c.next7Days)       // e1..e3 fall in 11-21..11-27
        assertEquals(4, c.activePending)   // 5 pending minus 1 overdue
        assertEquals(1, c.important)
        assertEquals(0, c.activeImportant) // the only important one is overdue
        assertEquals(4, c.activeList("1"))
        val all = snap.items(OccurrenceQuery(status = QueryStatus.PENDING, includeUndated = true))
        assertEquals(5, all.size)
        assertEquals(listOf("b"), OverdueFilter.apply(all, SidebarItem.Overdue, today).map { it.id })
        assertEquals(4, OverdueFilter.apply(all, SidebarItem.All, today).size)
        assertEquals(5, OverdueFilter.apply(all, SidebarItem.Calendar, today).size)
        assertEquals(4, DrawerModel.badge(SidebarItem.All, c, 0))
        assertTrue(DrawerModel.isAlert(SidebarItem.Overdue, c.overdue))
        assertEquals(12, SidebarItem.views.size)
    }
}
