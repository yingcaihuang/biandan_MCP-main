package ai.racore.biandan.core

/** Swift: App/Stats.swift. */
enum class StatsRange(val days: Int, val title: String) {
    WEEK(7, "近 7 天"), MONTH(30, "近 30 天"), QUARTER(90, "近 90 天");

    /** Longer than a month aggregates by week. */
    val bucketDays: Int get() = if (this == QUARTER) 7 else 1
}

class StatsBucket(val start: LocalDate, var completed: Int = 0, var focusMinutes: Double = 0.0)
data class StatsQuadrantRow(val quadrant: Quadrant, val count: Int)
data class StatsListRow(val id: String, val name: String, val count: Int)

class StatsSummary(
    val range: StatsRange,
    val start: LocalDate,
    val end: LocalDate,
    val buckets: List<StatsBucket>,
    val completed: Int,
    val dueTotal: Int,
    val dueCompleted: Int,
    val dueAbandoned: Int,
    val overdue: Int,
    val focusMinutes: Double,
    val focusCount: Int,
    val quadrants: List<StatsQuadrantRow>,
    val lists: List<StatsListRow>,
) {
    val days: Int get() = start.daysTo(end) + 1
    val onTimeRate: Double? get() = if (dueTotal == 0) null else dueCompleted.toDouble() / dueTotal
    val dailyAverage: Double get() = if (days > 0) completed.toDouble() / days else 0.0
}

object StatsCalculator {
    const val LIST_LIMIT = 8

    fun summary(snapshot: DataSnapshot, range: StatsRange, today: LocalDate, weekStart: Int): StatsSummary {
        val end = today
        var start = today.plusDays(-(range.days - 1))
        // Weekly buckets start at the first day of that week so each bar is exactly one week.
        if (range.bucketDays == 7) start = start.plusDays(-floorMod(start.weekday - weekStart, 7))
        val buckets = ArrayList<StatsBucket>()
        var day = start
        while (day <= end) { buckets += StatsBucket(day); day = day.plusDays(range.bucketDays) }
        fun bucketIndex(v: LocalDate): Int? = if (v < start || v > end) null else start.daysTo(v) / range.bucketDays

        val items = snapshot.items(OccurrenceQuery(status = QueryStatus.ALL, includeUndated = true))
        var completed = 0
        for (item in items) {
            val done = item.occurrence.completedDate ?: continue
            val index = bucketIndex(done) ?: continue
            buckets[index].completed++
            completed++
        }
        val focus = snapshot.focusBetween(start, end)
        var focusMinutes = 0.0
        for (r in focus) {
            focusMinutes += r.minutes
            val index = r.localDate?.let(::bucketIndex) ?: continue
            buckets[index].focusMinutes += r.minutes
        }
        val due = items.filter { item ->
            if (item.task.undated) return@filter false
            val last = item.occurrence.endDate ?: item.occurrence.startDate ?: return@filter false
            last >= start && last <= end
        }
        val pending = items.filter { it.status == OccurrenceStatus.PENDING }
        val overdue = pending.count { it.isOverdue(today) }
        val quadrants = Quadrant.entries.map { q ->
            StatsQuadrantRow(q, pending.filter { it.task.quadrant == q }.map { it.task.id1 }.toSet().size)
        }
        val lists = pending.groupBy { it.task.id3 }.map { (id, rows) ->
            StatsListRow(id, snapshot.list(id)?.displayName ?: "未分类", rows.map { it.task.id1 }.toSet().size)
        }.sortedWith(compareByDescending<StatsListRow> { it.count }.thenBy { it.name })
        return StatsSummary(
            range, start, end, buckets, completed, due.size,
            due.count { it.status == OccurrenceStatus.COMPLETED }, due.count { it.status == OccurrenceStatus.ABANDONED },
            overdue, focusMinutes, focus.size, quadrants, lists.take(LIST_LIMIT),
        )
    }

    /** "2 小时 5 分", "45 分钟". */
    fun durationText(minutes: Double): String {
        val total = minutes.toInt()
        if (total < 60) return "$total 分钟"
        return if (total % 60 == 0) "${total / 60} 小时" else "${total / 60} 小时 ${total % 60} 分"
    }
}
