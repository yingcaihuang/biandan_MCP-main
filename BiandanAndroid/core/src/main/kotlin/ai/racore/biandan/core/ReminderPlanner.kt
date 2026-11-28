package ai.racore.biandan.core
import java.time.ZoneId
/** One local reminder alarm: [atMillis] is the epoch time at which occurrence [occurrenceId] should notify. */
data class ReminderTrigger(val occurrenceId: String, val taskId: String, val atMillis: Long)
/**
 * Which pending occurrences should ring and when. A repeating task keeps one remind clock and uses each occurrence's own start day;
 * a one-off task uses its stored remind date. Time and zone are injected by the caller.
 */
object ReminderPlanner {
    fun triggers(items: List<OccurrenceItem>, zone: ZoneId): List<ReminderTrigger> = items.mapNotNull { trigger(it, zone) }.sortedBy { it.atMillis }
    private fun trigger(item: OccurrenceItem, zone: ZoneId): ReminderTrigger? {
        val task = item.task
        if (item.status != OccurrenceStatus.PENDING || task.undated || !task.hasTimeReminder) return null
        val day = (if (task.isRepeating) item.occurrence.startDate else LocalDate.parse(task.remindDate) ?: item.occurrence.startDate) ?: return null
        val clock = runCatching { java.time.LocalTime.parse(task.remindTime ?: return null) }.getOrNull() ?: return null
        val at = java.time.LocalDate.ofEpochDay(day.daysSinceEpoch.toLong()).atTime(clock).atZone(zone).toInstant().toEpochMilli()
        return ReminderTrigger(item.id, task.id1, at)
    }
    /** The earliest trigger strictly after [afterMillis]. */
    fun next(items: List<OccurrenceItem>, afterMillis: Long, zone: ZoneId): ReminderTrigger? = triggers(items, zone).firstOrNull { it.atMillis > afterMillis }
    /** Triggers in (fromExclusive, toInclusive]. */
    fun due(items: List<OccurrenceItem>, fromExclusive: Long, toInclusive: Long, zone: ZoneId): List<ReminderTrigger> =
        triggers(items, zone).filter { it.atMillis > fromExclusive && it.atMillis <= toInclusive }
}
