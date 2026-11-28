package ai.racore.biandan.notify
import ai.racore.biandan.core.OccurrenceItem
import ai.racore.biandan.core.ReminderPlanner
import java.time.ZoneId
/** What the platform alarm service can do; the Android implementation wraps AlarmManager, tests use a fake. */
interface AlarmGateway {
    fun canScheduleExact(): Boolean
    fun set(slot: Int, atMillis: Long, exact: Boolean, extra: String?)
    fun cancel(slot: Int)
}
enum class ScheduleMode { NONE, EXACT, INEXACT }
/**
 * Keeps one alarm armed for the next pending reminder. When it fires the receiver posts what is due and calls [reschedule] again,
 * so a single slot is enough and nothing stale can ring after a task is completed or moved.
 */
class ReminderScheduler(private val gateway: AlarmGateway, private val zone: () -> ZoneId = { ZoneId.systemDefault() }) {
    fun reschedule(items: List<OccurrenceItem>, nowMillis: Long): ScheduleMode {
        val next = ReminderPlanner.next(items, nowMillis, zone())
        if (next == null) { gateway.cancel(SLOT_NEXT); return ScheduleMode.NONE }
        val exact = gateway.canScheduleExact()
        gateway.set(SLOT_NEXT, next.atMillis, exact, null)
        return if (exact) ScheduleMode.EXACT else ScheduleMode.INEXACT
    }
    /** 稍后: ring this occurrence again after [delayMillis]. One slot per occurrence. */
    fun snooze(occurrenceId: String, nowMillis: Long, delayMillis: Long = SNOOZE_MILLIS): Long {
        val at = nowMillis + delayMillis
        gateway.set(snoozeSlot(occurrenceId), at, gateway.canScheduleExact(), occurrenceId)
        return at
    }
    companion object {
        const val SLOT_NEXT = 1
        const val SNOOZE_MILLIS = 10 * 60_000L
        fun snoozeSlot(occurrenceId: String) = 100 + (occurrenceId.hashCode() and 0xFFFFF)
    }
}
