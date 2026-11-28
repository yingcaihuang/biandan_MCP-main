package ai.racore.biandan.notify
import ai.racore.biandan.core.LocalDate
import ai.racore.biandan.data.DataSource
import ai.racore.biandan.data.ReadOnlyModeException
enum class ActionOutcome { DONE, ABANDONED, SNOOZED, REFUSED, UNKNOWN }
/** Notification buttons. Writes go through [source] (the guarded SwitchingDataSource), so a read-only mirror refuses them. */
class ReminderActions(private val source: DataSource, private val scheduler: ReminderScheduler) {
    suspend fun handle(action: String, occurrenceId: String, today: LocalDate, nowMillis: Long): Pair<ActionOutcome, String?> = try {
        when (action) {
            ReminderReceiver.ACTION_DONE -> { source.setCompleted(occurrenceId, true, today); ActionOutcome.DONE to null }
            ReminderReceiver.ACTION_ABANDON -> { source.abandon(occurrenceId); ActionOutcome.ABANDONED to null }
            ReminderReceiver.ACTION_SNOOZE -> { scheduler.snooze(occurrenceId, nowMillis); ActionOutcome.SNOOZED to null }
            else -> ActionOutcome.UNKNOWN to null
        }
    } catch (e: ReadOnlyModeException) { ActionOutcome.REFUSED to e.message }
}
