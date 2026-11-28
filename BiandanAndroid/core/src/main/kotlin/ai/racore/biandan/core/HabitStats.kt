package ai.racore.biandan.core
/** Swift: App/HabitStats.swift HabitSummary. One per habit task (id1), however many occurrences it has. */
class HabitSummary(
    val task: TaskDef,
    /** The occurrence covering today (pending first); null when today needs no check-in. */
    val current: OccurrenceItem?,
    val checkedDays: Set<LocalDate>,
    val streak: Int,
    val best: Int,
    val unit: String,
    /** Completed occurrences, newest first. */
    val records: List<OccurrenceItem>,
) {
    val id: String get() = task.id1
    val total: Int get() = records.size
    val checkedToday: Boolean get() = current?.status == OccurrenceStatus.COMPLETED
    val needsCheckIn: Boolean get() = current?.status == OccurrenceStatus.PENDING
    /** 「连续天数」「连续周数」「连续次数」… */
    val streakTitle: String get() = "连续" + unit + "数"
    /** Recent check-in dots, oldest first, ending with today (iOS habit card shows 14). */
    fun recentDots(today: LocalDate, days: Int = DOT_DAYS): List<HabitDot> =
        (days - 1 downTo 0).map { offset -> today.plusDays(-offset).let { HabitDot(it, it in checkedDays, offset == 0) } }
    companion object { const val DOT_DAYS = 14 }
}
data class HabitDot(val day: LocalDate, val checked: Boolean, val isToday: Boolean)
object HabitStats {
    fun summaries(items: List<OccurrenceItem>, today: LocalDate): List<HabitSummary> =
        items.filter { it.task.isHabit }.groupBy { it.task.id1 }.values.map { rows ->
            val task = rows.first().task
            val records = rows.filter { it.status == OccurrenceStatus.COMPLETED }.sortedByDescending { it.occurrence.completedAt ?: "" }
            val current = rows.filter { it.occurrence.overlaps(today, today) }.minByOrNull { rank(it) }
            val (streak, best) = streaks(rows, today)
            HabitSummary(task, current, records.mapNotNull { it.occurrence.completedDate }.toSet(), streak, best, unit(task), records)
        }.sortedWith(compareBy<HabitSummary>({ !it.needsCheckIn }, { it.task.taskTitle }, { it.task.id1 }))
    private fun rank(i: OccurrenceItem) = when (i.status) { OccurrenceStatus.PENDING -> 0; OccurrenceStatus.COMPLETED -> 1; OccurrenceStatus.ABANDONED -> 2 }
    /** Scheduled occurrences up to today; a completed one counts, today's still-open one is skipped, anything else breaks the run. */
    fun streaks(rows: List<OccurrenceItem>, today: LocalDate): Pair<Int, Int> {
        val scheduled = rows.filter { !it.task.undated && (it.occurrence.startDate?.let { d -> d <= today } ?: false) }
            .sortedWith(compareBy({ it.occurrence.startDate ?: LocalDate.minSupported }, { it.id }))
        fun open(i: OccurrenceItem) = i.status == OccurrenceStatus.PENDING && i.occurrence.overlaps(today, today)
        var best = 0; var run = 0
        for (i in scheduled) {
            if (i.status == OccurrenceStatus.COMPLETED) { run++; best = maxOf(best, run) } else if (!open(i)) run = 0
        }
        var current = 0
        for (i in scheduled.asReversed()) {
            if (i.status == OccurrenceStatus.COMPLETED) current++ else if (!open(i)) break
        }
        return current to best
    }
    fun unit(task: TaskDef): String = when (LoopSet.fromRaw(task.loopSet)) {
        LoopSet.DAILY -> "天"
        LoopSet.WEEKLY_PERIOD -> "周"
        LoopSet.MONTHLY_PERIOD -> "月"
        LoopSet.YEARLY_PERIOD -> "年"
        LoopSet.CUSTOM -> if (task.loopBaseNumber > 1 || task.unit.filterRaw != 0 || task.loopDates.size > 1) "次" else when (task.unit.unit) {
            LoopUnitKind.DAY -> "天"; LoopUnitKind.WEEK -> "周"; LoopUnitKind.MONTH, LoopUnitKind.LUNAR_MONTH -> "月"
            LoopUnitKind.YEAR, LoopUnitKind.LUNAR_YEAR -> "年"; null -> "次"
        }
        else -> "次"
    }
}
