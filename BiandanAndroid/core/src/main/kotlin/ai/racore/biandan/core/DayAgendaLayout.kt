package ai.racore.biandan.core

/** Swift: App/DayAgendaLayout.swift, Views/CalendarDayTimeline.swift DayAgendaMetrics, iOS/IOSCalendarAggregate.swift. */
class DayAgendaBlock(
    val item: OccurrenceItem, val start: Int, val end: Int,
    var column: Int = 0, var columns: Int = 1,
    var continuesBefore: Boolean = false, var continuesAfter: Boolean = false,
) {
    val id: String get() = item.id
    /** Drawn end: very short blocks get at least [DayAgendaLayout.MIN_MINUTES]. */
    val displayEnd: Int get() = DayAgendaLayout.displayEnd(start, end)
}

data class ColumnSlot(val column: Int, val columns: Int)

object DayAgendaLayout {
    const val MIN_MINUTES = 30
    const val DEFAULT_FIRST_HOUR = 8
    const val DEFAULT_LAST_HOUR = 18

    fun minutes(clock: LocalTime): Int = (clock.hour * 60 + clock.minute).let { if (it >= 1439) 1440 else it }
    fun displayEnd(start: Int, end: Int): Int = minOf(maxOf(end, start + MIN_MINUTES), 1440)

    /** Timed items as blocks; items without a concrete time (all-day or spanning the whole day) are returned separately. */
    fun layout(items: List<OccurrenceItem>, day: LocalDate): Pair<List<DayAgendaBlock>, List<OccurrenceItem>> {
        val timed = ArrayList<DayAgendaBlock>()
        val allDay = ArrayList<OccurrenceItem>()
        for (item in items) {
            if (item.task.undated || !item.occurrence.overlaps(day, day)) continue
            val o = item.occurrence
            val first = o.startDate ?: continue
            val last = o.endDate ?: continue
            if (TimelineLayout.isAllDay(o)) { allDay += item; continue }
            val before = first < day
            val after = last > day
            val start = if (before) 0 else o.startClock?.let(::minutes) ?: 0
            var end = if (after) 1440 else o.endClock?.let(::minutes) ?: start
            if (start <= 0 && end >= 1440) { allDay += item; continue }
            end = maxOf(end, start)
            timed += DayAgendaBlock(item, minOf(start, 1439), end, continuesBefore = before, continuesAfter = after)
        }
        val placed = columns(timed.map { it.start to it.end })
        for (i in timed.indices) { timed[i].column = placed[i].column; timed[i].columns = placed[i].columns }
        return timed.sortedWith(compareBy({ it.start }, { it.column }, { it.id })) to allDay
    }

    /** Overlapping spans share a cluster side by side; each takes the leftmost free column. Result follows input order. */
    fun columns(spans: List<Pair<Int, Int>>): List<ColumnSlot> {
        val order = spans.indices.sortedWith { a, b ->
            val x = spans[a]; val y = spans[b]
            when {
                x.first != y.first -> x.first.compareTo(y.first)
                x.second != y.second -> y.second.compareTo(x.second)
                else -> a.compareTo(b)
            }
        }
        val column = IntArray(spans.size)
        val width = IntArray(spans.size) { 1 }
        var cluster = ArrayList<Int>()
        var columnEnds = ArrayList<Int>()
        var clusterEnd = Int.MIN_VALUE
        for (index in order) {
            val span = spans[index]
            val end = displayEnd(span.first, span.second)
            if (cluster.isNotEmpty() && span.first >= clusterEnd) {
                for (m in cluster) width[m] = columnEnds.size
                cluster = ArrayList(); columnEnds = ArrayList(); clusterEnd = Int.MIN_VALUE
            }
            val free = columnEnds.indexOfFirst { it <= span.first }
            if (free >= 0) { column[index] = free; columnEnds[free] = end }
            else { column[index] = columnEnds.size; columnEnds += end }
            cluster += index
            clusterEnd = maxOf(clusterEnd, end)
        }
        for (m in cluster) width[m] = maxOf(columnEnds.size, 1)
        return spans.indices.map { ColumnSlot(column[it], width[it]) }
    }

    /** Hours the axis shows: first until last (ticks first…last); widened by items and now. */
    fun hourRange(spans: List<Pair<Int, Int>>, now: Int?): IntRange {
        var first = DEFAULT_FIRST_HOUR
        var last = DEFAULT_LAST_HOUR
        for (s in spans) {
            first = minOf(first, s.first / 60)
            last = maxOf(last, (displayEnd(s.first, s.second) + 59) / 60)
        }
        if (now != null) { first = minOf(first, now / 60); last = maxOf(last, now / 60 + 1) }
        first = first.coerceIn(0, 23)
        last = last.coerceIn(first + 1, 24)
        return first until last
    }
}

/** Geometry in dp for the day/week time axis. */
object DayAgendaMetrics {
    const val HOUR_HEIGHT = 45f
    const val GUTTER = 52f
    const val INSET = 8f
    const val MIN_BLOCK_HEIGHT = 18f
    fun y(minute: Int, hours: IntRange): Float = INSET + (minute - hours.first * 60).toFloat() / 60 * HOUR_HEIGHT
    fun height(hours: IntRange): Float = (hours.last - hours.first + 1) * HOUR_HEIGHT + INSET * 2
    /** Block x/width in a column. Week columns are narrow: [cascade] overlaps blocks with an indent instead of splitting. */
    fun horizontal(column: Int, columns: Int, width: Float, cascade: Boolean): Pair<Float, Float> {
        val area = maxOf(width - 4, 20f)
        val count = maxOf(columns, 1)
        if (cascade && count > 1) {
            val indent = minOf(14f, area * 0.18f)
            return (2 + indent * column) to maxOf(area - indent * column, 16f)
        }
        val columnWidth = area / count
        return (2 + column * columnWidth) to maxOf(columnWidth - 3, 16f)
    }
}

/** Month/year calendar aggregation (iOS IOSCalendarAggregate). */
object CalendarAggregate {
    /** Date → items covering it; each item's range is clipped to [from, to]. */
    fun index(items: List<OccurrenceItem>, from: LocalDate, to: LocalDate): Map<LocalDate, List<OccurrenceItem>> {
        if (from > to) return emptyMap()
        val result = HashMap<LocalDate, MutableList<OccurrenceItem>>()
        for (item in items) {
            val s = item.occurrence.startDate ?: continue
            val e = item.occurrence.endDate ?: s
            var day = maxOf(s, from)
            val last = minOf(e, to)
            while (day <= last) { result.getOrPut(day) { ArrayList() } += item; day = day.plusDays(1) }
        }
        return result.mapValues { ordered(it.value) }
    }
    /** Pending first, then start time, then title. */
    fun ordered(items: List<OccurrenceItem>): List<OccurrenceItem> = items.sortedWith(
        compareBy({ it.status != OccurrenceStatus.PENDING }, { it.occurrence.validStartTime }, { it.task.taskTitle }))
    fun split(items: List<OccurrenceItem>, limit: Int): Pair<List<OccurrenceItem>, Int> {
        val list = ordered(items)
        val n = maxOf(0, minOf(limit, list.size))
        return list.take(n) to (list.size - n)
    }
    /** 0 / 1 / 2–3 / 4+ → 0..3. */
    fun heat(count: Int): Int = when { count < 1 -> 0; count == 1 -> 1; count <= 3 -> 2; else -> 3 }
    /** Title rows per month cell from cell height (dp) and screen width class. */
    fun titleLimit(cellHeight: Float, regular: Boolean): Int = maxOf(0, minOf(((cellHeight - 26) / 15).toInt(), if (regular) 6 else 3))
}
