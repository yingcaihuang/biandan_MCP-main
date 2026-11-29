package ai.racore.biandan.core
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset
class ReminderPlannerTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private fun at(day: String, clock: String) = java.time.LocalDate.parse(day).atTime(java.time.LocalTime.parse(clock)).atZone(utc).toInstant().toEpochMilli()
    private val items = TestRecords.items(listOf(
        TestRecords.rows("1", "2026-03-18", "09:00:00", "10:00:00", remind = "08:30:00"),
        TestRecords.rows("2", "2026-03-18", "13:00:00", "14:00:00", remind = "12:00:00"),
        TestRecords.rows("3", "2026-03-18", "15:00:00", "16:00:00"),
        TestRecords.rows("4", "2026-03-18", "17:00:00", "18:00:00", done = true, remind = "16:30:00"),
    ))
    @Test fun onlyPendingTimedRemindersAreScheduledInOrder() {
        val t = ReminderPlanner.triggers(items, utc)
        assertEquals(listOf("1", "2"), t.map { it.occurrenceId })
        assertEquals(at("2026-03-18", "08:30:00"), t[0].atMillis)
    }
    @Test fun nextIsStrictlyAfterTheGivenTime() {
        assertEquals("1", ReminderPlanner.next(items, at("2026-03-18", "08:00:00"), utc)?.occurrenceId)
        assertEquals("2", ReminderPlanner.next(items, at("2026-03-18", "08:30:00"), utc)?.occurrenceId)
        assertNull(ReminderPlanner.next(items, at("2026-03-18", "12:00:00"), utc))
    }
    @Test fun dueWindowIsExclusiveInclusive() {
        val from = at("2026-03-18", "08:30:00")
        val to = at("2026-03-18", "12:00:00")
        assertEquals(listOf("2"), ReminderPlanner.due(items, from, to, utc).map { it.occurrenceId })
        assertEquals(listOf("1", "2"), ReminderPlanner.due(items, from - 1, to, utc).map { it.occurrenceId })
    }
    @Test fun zoneShiftsTheInstant() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertEquals(at("2026-03-18", "08:30:00") - 9 * 3_600_000L, ReminderPlanner.triggers(items, tokyo).first().atMillis)
    }
}
