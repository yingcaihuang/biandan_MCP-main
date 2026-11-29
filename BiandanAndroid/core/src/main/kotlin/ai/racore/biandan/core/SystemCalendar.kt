package ai.racore.biandan.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** One occurrence from the device calendar (CalendarContract.Instances joined with Events). Times are epoch millis. */
class SystemInstance(
    val eventId: String, val title: String, val notes: String, val location: String,
    val beginMillis: Long, val endMillis: Long, val allDay: Boolean, val cancelled: Boolean,
)

class SystemCalendarInfo(val id: String, val title: String, val account: String, val colorArgb: Int?)

/**
 * Device calendars already expand repeats into single occurrences, so each one becomes a one-off event keyed "eventId#yyyy-MM-dd".
 * (The Swift EventKit importer additionally folds regular repeats back into a repeat rule; that refinement is not ported.)
 */
object SystemCalendarMapper {
    /** At most this many occurrences are imported from one calendar. */
    const val LIMIT = 500

    fun map(rows: List<SystemInstance>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<ImportedEvent> {
        val from = today.plusDays(-IcsImport.PAST_DAYS)
        val to = today.plusDays(IcsImport.FUTURE_DAYS)
        val seen = HashSet<String>()
        val out = ArrayList<ImportedEvent>()
        for (r in rows) {
            val event = convert(r, zone) ?: continue
            if (event.endDate < from || event.startDate > to) continue
            if (seen.add(event.key)) out += event
            if (out.size >= LIMIT) break
        }
        return out.sortedWith(compareBy({ it.startDate.iso }, { it.key }))
    }

    private fun convert(r: SystemInstance, zone: ZoneId): ImportedEvent? {
        if (r.eventId.isEmpty()) return null
        if (r.allDay) {
            // All-day instances are stored as UTC midnights; the end is the start of the day after the last day.
            val s = Instant.ofEpochMilli(r.beginMillis).atZone(ZoneOffset.UTC).toLocalDate()
            val e = Instant.ofEpochMilli(maxOf(r.endMillis, r.beginMillis + 86_400_000L)).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
            val start = LocalDate.of(s.year, s.monthValue, s.dayOfMonth) ?: return null
            val end = LocalDate.of(e.year, e.monthValue, e.dayOfMonth) ?: return null
            return ImportedEvent("${r.eventId}#${start.iso}", r.title, r.notes, r.location, null, null, start, if (end < start) start else end, null, null, cancelled = r.cancelled)
        }
        val start = IcsDate.moment(r.beginMillis, zone) ?: return null
        val end = IcsDate.moment(maxOf(r.endMillis, r.beginMillis), zone)
        var endDate = start.date
        var endTime: LocalTime? = null
        if (end != null && r.endMillis > r.beginMillis) { endDate = end.date; endTime = end.time }
        val startTime = start.time ?: return null
        if (endTime == null || (endDate == start.date && endTime <= startTime)) { endDate = start.date; endTime = QuickAddParser.defaultEnd(startTime) }
        return ImportedEvent("${r.eventId}#${start.date.iso}", r.title, r.notes, r.location, null, null, start.date, endDate, startTime, endTime, cancelled = r.cancelled)
    }
}
