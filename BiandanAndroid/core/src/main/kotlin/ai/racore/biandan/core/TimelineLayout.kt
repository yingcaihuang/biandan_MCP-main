package ai.racore.biandan.core

/** Swift: App/TimelineLayout.swift, App/TodayProgress.swift (ProgressRange), iOS/IOSTimelineCard.swift (bubble), IOSTimelinePrefs.swift. */
enum class ProgressRange(val title: String) {
    TODAY("今天"), NEXT7("近 7 天"), MONTH("本月");
    fun bounds(today: LocalDate): Pair<LocalDate, LocalDate> = when (this) {
        TODAY -> today to today
        NEXT7 -> today to today.plusDays(6)
        MONTH -> today.firstOfMonth to today.lastOfMonth
    }
}

/** A task mark on the single-day strip; start/end are 0–1 positions (0:00 → 24:00). */
class TimelineMark(
    val item: OccurrenceItem, val start: Double, val end: Double,
    var lane: Int = 0,
    /** All-day task marked at its reminder time (hollow dot). */
    val isReminder: Boolean = false,
) { val id: String get() = item.id }

class TimelineDayGroup(val index: Int, val day: LocalDate, val items: MutableList<OccurrenceItem> = ArrayList())

object TimelineLayout {
    const val MAX_LANES = 3
    /** Minimum gap of two dots in one lane, as a share of the strip (about 30 minutes). */
    const val MIN_GAP = 0.022
    val hourTicks = listOf(0, 3, 6, 9, 12, 15, 18, 21, 24)

    fun fraction(hour: Int, minute: Int): Double = ((hour * 60 + minute) / 1440.0).coerceIn(0.0, 1.0)

    fun isAllDay(o: Occurrence): Boolean = o.validStartTime.startsWith("00:00") && o.validEndTime.startsWith("23:59")

    /** Single day: timed items by start–end (cut at day edges); all-day items returned separately. */
    fun day(items: List<OccurrenceItem>, day: LocalDate): Pair<List<TimelineMark>, List<OccurrenceItem>> {
        val timed = ArrayList<TimelineMark>()
        val allDay = ArrayList<OccurrenceItem>()
        for (item in items) {
            if (item.task.undated || !item.occurrence.overlaps(day, day)) continue
            val o = item.occurrence
            val first = o.startDate ?: continue
            val last = o.endDate ?: continue
            if (isAllDay(o)) {
                val clock = if (item.task.hasTimeReminder) LocalTime.parse(item.task.remindTime) else null
                if (clock != null) {
                    val at = fraction(clock.hour, clock.minute)
                    timed += TimelineMark(item, at, at, isReminder = true)
                } else allDay += item
                continue
            }
            val start = if (first < day) 0.0 else o.startClock?.let { fraction(it.hour, it.minute) } ?: 0.0
            val end = if (last > day) 1.0 else o.endClock?.let { fraction(it.hour, it.minute) } ?: start
            if (start <= 0.0 && end >= 1.0) { allDay += item; continue }
            timed += TimelineMark(item, start, maxOf(end, start))
        }
        return assignLanes(timed) to allDay
    }

    /** Lane per start position; overflow beyond [MAX_LANES] goes to the lane that frees up first. */
    fun assignLanes(marks: List<TimelineMark>): List<TimelineMark> {
        val sorted = marks.sortedWith(compareBy({ it.start }, { it.end }, { it.id }))
        val laneEnds = ArrayList<Double>()
        for (mark in sorted) {
            val free = laneEnds.indexOfFirst { it <= mark.start }
            val lane = when {
                free >= 0 -> free
                laneEnds.size < MAX_LANES -> { laneEnds += 0.0; laneEnds.size - 1 }
                else -> laneEnds.indices.minByOrNull { laneEnds[it] } ?: 0
            }
            mark.lane = lane
            laneEnds[lane] = maxOf(mark.end, mark.start + MIN_GAP)
        }
        return sorted
    }

    /** Range: each item sits on its first day inside the range. */
    fun range(items: List<OccurrenceItem>, start: LocalDate, end: LocalDate): List<TimelineDayGroup> {
        val groups = HashMap<Int, TimelineDayGroup>()
        for (item in items) {
            if (item.task.undated || !item.occurrence.overlaps(start, end)) continue
            val first = item.occurrence.startDate ?: continue
            val day = maxOf(first, start)
            val index = start.daysTo(day)
            groups.getOrPut(index) { TimelineDayGroup(index, day) }.items += item
        }
        return groups.values.sortedBy { it.index }
    }

    /** Ticks: one per day up to 7 days; longer ranges mark the 1st/5th/10th/15th/20th/25th and the last day. */
    fun rangeTicks(start: LocalDate, end: LocalDate): List<Int> {
        val count = start.daysTo(end) + 1
        if (count <= 7) return (0 until maxOf(count, 0)).toList()
        val days = setOf(1, 5, 10, 15, 20, 25)
        return (0 until count).filter { start.plusDays(it).day in days || it == count - 1 }
    }
}

/** Bubble copy for a tapped dot (IOSTimelineBubble.row). [schedule] is the item's schedule text, built by the UI layer. */
data class TimelineBubbleRow(val title: String, val detail: String, val overdue: Boolean)
object TimelineBubble {
    fun row(item: OccurrenceItem, today: LocalDate, schedule: String): TimelineBubbleRow {
        var title = item.task.taskTitle.ifEmpty { "（无标题）" }
        if (title.length > 28) title = title.take(27) + "…"
        val overdue = item.isOverdue(today)
        return TimelineBubbleRow(title, schedule + " · " + item.status.title + if (overdue) " · 逾期" else "", overdue)
    }
}

/** Swift: iOS/IOSTimelinePrefs.swift defaults (storage is the app's concern). */
object TimelinePrefs {
    enum class Page(val key: String) { LIST("biandan.ios.timeline.list"), CALENDAR("biandan.ios.timeline.calendar"), QUADRANT("biandan.ios.timeline.quadrant") }
    const val EXPANDED_KEY = "biandan.ios.timeline.expanded"
    /** Not set yet: collapsed on small screens, expanded on large ones. */
    fun defaultExpanded(compact: Boolean): Boolean = !compact
}
