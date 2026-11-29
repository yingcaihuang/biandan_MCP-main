package ai.racore.biandan
import ai.racore.biandan.core.*
import ai.racore.biandan.data.ReadOnlyModeException
import ai.racore.biandan.notify.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneOffset
class FakeAlarms(var exact: Boolean) : AlarmGateway {
    val sets = mutableListOf<Triple<Int, Long, Boolean>>()
    val cancelled = mutableListOf<Int>()
    override fun canScheduleExact() = exact
    override fun set(slot: Int, atMillis: Long, exact: Boolean, extra: String?) { sets += Triple(slot, atMillis, exact) }
    override fun cancel(slot: Int) { cancelled += slot }
}
class ReminderTests {
    private val day = "2026-03-18"
    private fun at(clock: String) = java.time.LocalDate.parse(day).atTime(java.time.LocalTime.parse(clock)).atZone(ZoneOffset.UTC).toInstant().toEpochMilli()
    private val items = TestHelpers.items(
        TestHelpers.row("1", day, "09:00:00", "10:00:00", "08:30:00"),
        TestHelpers.row("2", day, "13:00:00", "14:00:00", "12:00:00"),
    )
    @Test fun exactPathUsesExactAlarmForTheNextReminder() {
        val g = FakeAlarms(exact = true)
        assertEquals(ScheduleMode.EXACT, ReminderScheduler(g) { ZoneOffset.UTC }.reschedule(items, at("08:00:00")))
        assertEquals(Triple(ReminderScheduler.SLOT_NEXT, at("08:30:00"), true), g.sets.single())
    }
    @Test fun inexactPathWhenExactAlarmsAreNotAllowed() {
        val g = FakeAlarms(exact = false)
        assertEquals(ScheduleMode.INEXACT, ReminderScheduler(g) { ZoneOffset.UTC }.reschedule(items, at("08:31:00")))
        assertEquals(Triple(ReminderScheduler.SLOT_NEXT, at("12:00:00"), false), g.sets.single())
    }
    @Test fun noFutureReminderCancelsTheAlarm() {
        val g = FakeAlarms(true)
        assertEquals(ScheduleMode.NONE, ReminderScheduler(g) { ZoneOffset.UTC }.reschedule(items, at("12:00:00")))
        assertTrue(g.sets.isEmpty()); assertEquals(listOf(ReminderScheduler.SLOT_NEXT), g.cancelled)
    }
    @Test fun snoozeRingsTenMinutesLaterInItsOwnSlot() {
        val g = FakeAlarms(true)
        val at = ReminderScheduler(g).snooze("o9", 1_000_000L)
        assertEquals(1_000_000L + 600_000L, at)
        assertEquals(ReminderScheduler.snoozeSlot("o9"), g.sets.single().first)
        assertNotEquals(ReminderScheduler.SLOT_NEXT, g.sets.single().first)
    }
    private val today = LocalDate.of(2026, 3, 18)!!
    @Test fun doneAndAbandonGoThroughTheSource() = runBlocking {
        val f = FakeSource()
        val a = ReminderActions(f.source, ReminderScheduler(FakeAlarms(true)))
        assertEquals(ActionOutcome.DONE, a.handle(ReminderReceiver.ACTION_DONE, "o1", today, 0).first)
        assertEquals(ActionOutcome.ABANDONED, a.handle(ReminderReceiver.ACTION_ABANDON, "o1", today, 0).first)
        assertEquals(listOf("setCompleted", "abandon"), f.calls)
        assertEquals("o1", f.args[0][0]); assertEquals(true, f.args[0][1])
    }
    @Test fun snoozeNeverWrites() = runBlocking {
        val f = FakeSource()
        assertEquals(ActionOutcome.SNOOZED, ReminderActions(f.source, ReminderScheduler(FakeAlarms(true))).handle(ReminderReceiver.ACTION_SNOOZE, "o1", today, 5).first)
        assertTrue(f.calls.isEmpty())
    }
    @Test fun readOnlyRefusalIsReportedNotThrown() = runBlocking {
        val refusing = object : ai.racore.biandan.data.DataSource by FakeSource().source {
            override suspend fun setCompleted(occurrenceId: String, completed: Boolean, today: LocalDate) { throw ReadOnlyModeException() }
        }
        val (outcome, message) = ReminderActions(refusing, ReminderScheduler(FakeAlarms(true))).handle(ReminderReceiver.ACTION_DONE, "o1", today, 0)
        assertEquals(ActionOutcome.REFUSED, outcome); assertNotNull(message)
    }
}
object TestHelpers {
    fun row(id: String, day: String, start: String, end: String, remind: String): Pair<RawRecord, RawRecord> {
        fun raw(kind: RecordKind, rid: String, vararg attrs: Pair<String, Any>) = RawRecord(kind, rid, 1,
            kotlinx.serialization.json.JsonObject(attrs.associate { (k, v) -> k to if (v is Int) kotlinx.serialization.json.JsonPrimitive(v) else kotlinx.serialization.json.JsonPrimitive(v.toString()) }))
        val t = raw(RecordKind.TASK, "t$id", "id1" to id, "taskTitle" to "T$id", "taskContent" to "", "id3" to 1, "startTime" to day, "endTime" to day, "haveNoTime" to 0,
            "validStartTime" to start, "validEndTime" to end, "unitTimeNumber" to 1, "isRemind" to 1, "remindTime" to remind)
        val o = raw(RecordKind.SHOW_TASK, "o$id", "id1" to id, "id2" to id, "startTime" to day, "endTime" to day, "validStartTime" to start, "validEndTime" to end, "completedCount" to 0, "isFinish" to 0)
        return t to o
    }
    fun items(vararg rows: Pair<RawRecord, RawRecord>): List<OccurrenceItem> =
        DataSnapshot(tasks = rows.map { it.first }, occurrences = rows.map { it.second }).items(OccurrenceQuery(status = QueryStatus.ALL))
}
