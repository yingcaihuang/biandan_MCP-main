package ai.racore.biandan.core
import ai.racore.biandan.core.TestRecords.item
import org.junit.Assert.*
import org.junit.Test

/** Ported from Swift ScheduleConflictTests (today = 2026-11-21). */
class ScheduleConflictTest {
    private val today = LocalDate.of(2026, 11, 21)!!
    private val end = today.plusDays(29)
    private fun d(day: Int) = LocalDate.of(2026, 11, day)!!

    @Test fun overlapAndTouching() {
        val items = listOf(
            item("a", "2026-11-23", "10:00:00", "11:00:00"),
            item("b", "2026-11-23", "10:30:00", "11:30:00"),
            item("c", "2026-11-23", "11:30:00", "12:00:00"),
            item("d", "2026-11-24", "10:00:00", "11:00:00"),
        )
        val groups = ScheduleConflicts.groups(items, today, end)
        assertEquals(1, groups.size)
        assertEquals(d(23), groups[0].day)
        assertEquals(listOf("a", "b"), groups[0].slots.map { it.item.id })
        assertEquals("10:00–11:30", ScheduleConflicts.rangeText(groups[0].start, groups[0].end))
    }

    @Test fun chainGroupsTogether() {
        val items = listOf(
            item("a", "2026-11-23", "09:00:00", "10:00:00"),
            item("b", "2026-11-23", "09:30:00", "10:30:00"),
            item("c", "2026-11-23", "10:15:00", "11:00:00"),
        )
        assertEquals(listOf(3), ScheduleConflicts.groups(items, today, end).map { it.slots.size })
    }

    @Test fun partnersOnlyDirectOverlap() {
        val items = listOf(
            item("a", "2026-11-23", "09:00:00", "10:00:00"),
            item("b", "2026-11-23", "09:30:00", "10:30:00"),
            item("c", "2026-11-23", "10:15:00", "11:00:00"),
        )
        val index = ScheduleConflicts.partners(ScheduleConflicts.groups(items, today, end))
        assertEquals(listOf("b"), index["a"]?.map { it.item.id })
        assertEquals(listOf("a", "c"), index["b"]?.map { it.item.id }?.sorted())
        assertEquals(listOf("b"), index["c"]?.map { it.item.id })
        val bc = index["b"]!!.first { it.item.id == "c" }
        assertEquals(10 * 60 + 15, bc.overlapStart)
        assertEquals(10 * 60 + 30, bc.overlapEnd)
        assertNull(index["x"])
    }

    @Test fun ignoresAllDayCompletedAndPast() {
        val items = listOf(
            item("allday", "2026-11-23", "00:00:00", "23:59:00"),
            item("done", "2026-11-23", "10:00:00", "11:00:00", done = true),
            item("x", "2026-11-23", "10:30:00", "11:30:00"),
            item("p1", "2026-11-21", "09:00:00", "10:00:00"),
            item("p2", "2026-11-21", "09:30:00", "10:30:00"),
            item("n1", "2026-11-21", "11:30:00", "12:30:00"),
            item("n2", "2026-11-21", "12:00:00", "13:00:00"),
        )
        val groups = ScheduleConflicts.groups(items, today, end, now = 12 * 60)
        assertEquals(1, groups.size)
        assertEquals(listOf("n1", "n2"), groups[0].slots.map { it.item.id })
    }

    @Test fun multiDaySpan() {
        val items = listOf(
            item("trip", "2026-11-22", "22:00:00", "02:00:00", endDay = "2026-11-23"),
            item("call", "2026-11-23", "01:00:00", "01:30:00"),
        )
        val groups = ScheduleConflicts.groups(items, today, end)
        assertEquals(1, groups.size)
        assertEquals(d(23), groups[0].day)
        assertEquals(0, groups[0].start)
    }

    @Test fun overlappingNewSlotAndMessage() {
        val day = d(24)
        val items = listOf(
            item("meeting", "2026-11-24", "10:00:00", "10:30:00"),
            item("later", "2026-11-24", "14:00:00", "15:00:00"),
        )
        val found = ScheduleConflicts.overlapping(day, 10 * 60 + 15, 10 * 60 + 45, items)
        assertEquals(listOf("meeting"), found.map { it.item.id })
        assertTrue(ScheduleConflicts.overlapping(day, 10 * 60 + 30, 11 * 60, items).isEmpty())
        assertTrue(ScheduleConflicts.overlapping(day, 600, 630, items, excluding = "meeting").isEmpty())
        assertEquals("「跟腾讯开会」（11月24日 周二 10:15–10:45）和「任务meeting」时间重叠",
            ScheduleConflicts.message("跟腾讯开会", day, 615, 645, found, today))
    }

    @Test fun timelineDropsPastDaysAndSpansMerge() {
        val items = listOf(
            item("a", "2026-11-23", "09:00:00", "10:00:00"),
            item("b", "2026-11-23", "09:30:00", "10:30:00"),
            item("c", "2026-11-23", "10:15:00", "11:00:00"),
            item("old1", "2026-11-19", "09:00:00", "10:00:00"),
            item("old2", "2026-11-19", "09:30:00", "10:30:00"),
        )
        val t = ScheduleConflicts.timeline(items, d(19), d(25), today, now = 0)
        assertEquals(setOf(d(23)), t.days)
        assertTrue(t.isConflicting("b"))
        assertFalse(t.isConflicting("old1"))
        assertEquals(listOf(MinuteSpan(570, 600), MinuteSpan(615, 630)), t.spans(d(23)))
        assertEquals("与「任务a」等 2 项时间冲突", ScheduleConflicts.tooltipText(t.partners.getValue("b")))
        assertEquals("与「任务b」冲突 09:30–10:00", ScheduleConflicts.tooltipText(t.partners.getValue("a")))
        assertTrue(ScheduleConflicts.timeline(items, d(19), d(20), today, 0).isEmpty)
    }

    @Test fun dayTextAndNoDurationItem() {
        assertEquals("今天 11月21日 周六", ScheduleConflicts.dayText(today, today))
        assertEquals("后天 11月23日 周一", ScheduleConflicts.dayText(d(23), today))
        // Start = end counts as one minute.
        val slot = ScheduleConflicts.slots(item("z", "2026-11-23", "10:00:00", "10:00:00"), today, end).single()
        assertEquals(600, slot.start); assertEquals(601, slot.end)
        assertEquals("10:00", ScheduleConflicts.rangeText(slot.start, slot.end))
    }

    @Test fun upcomingFeedsDrawerCount() {
        val rows = listOf(
            TestRecords.rows("a", "2026-11-23", "10:00:00", "11:00:00"),
            TestRecords.rows("b", "2026-11-23", "10:30:00", "11:30:00"),
            TestRecords.rows("far", "2026-12-30", "10:00:00", "11:00:00"),
            TestRecords.rows("far2", "2026-12-30", "10:00:00", "11:00:00"),
        )
        val snap = DataSnapshot(tasks = rows.map { it.first }, occurrences = rows.map { it.second })
        val groups = ScheduleConflicts.upcoming(snap, today, 0)
        assertEquals(1, groups.size) // 12-30 is beyond the 30-day horizon
        assertEquals(1, DrawerModel.badge(SidebarItem.Conflicts, snap.counts(today), groups.size))
        assertTrue(DrawerModel.isAlert(SidebarItem.Conflicts, groups.size))
    }
}
