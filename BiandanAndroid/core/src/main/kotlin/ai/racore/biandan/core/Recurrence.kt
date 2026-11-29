package ai.racore.biandan.core

import kotlinx.serialization.json.JsonObject

/** Swift: Core/Recurrence.swift. */
class RecurrenceError(message: String) : Exception(message)

/** User-edited repeat rule. For non-custom modes unit/interval/dates/dayFilter must be null. */
data class RepeatRule(
    val mode: LoopSet,
    val unit: LoopUnitKind? = null,
    val interval: Int? = null,
    val dates: List<String>? = null,
    val dayFilter: DayFilter? = null,
    val durationDays: Int? = null,
) {
    data class Encoded(val loopSet: Int, val loopUnit: Int, val loopBaseNumber: Int, val loopDate: String, val duration: Int)

    fun encode(): Encoded {
        if (mode == LoopSet.NONE) throw RecurrenceError("不支持的重复模式。")
        val span = durationDays ?: 1
        if (mode != LoopSet.CUSTOM && (unit != null || interval != null || dates != null || dayFilter != null)) {
            throw RecurrenceError("单位、间隔、日期和日期筛选只适用于自定义重复。")
        }
        val unit = this.unit ?: LoopUnitKind.DAY
        val interval = this.interval ?: 1
        val selector = dayFilter ?: DayFilter.ALL
        val selected = (dates ?: emptyList()).toSet()
        if (interval !in 1..366 || span !in 1..366) throw RecurrenceError("重复间隔或持续天数无效（1–366）。")
        if ((unit != LoopUnitKind.DAY) != selected.isNotEmpty()) {
            throw RecurrenceError("按周、月、年的自定义重复必须选择日期；按天不能选日期。")
        }
        when (unit) {
            LoopUnitKind.YEAR, LoopUnitKind.LUNAR_YEAR -> for (value in selected) {
                if (!Regex("[0-9]{2}-[0-9]{2}").matches(value)) throw RecurrenceError("按年的日期使用 MM-DD。")
                val parts = value.split("-").map { it.toInt() }
                val month = parts[0]
                val day = parts[1]
                if (unit == LoopUnitKind.YEAR) {
                    if (LocalDate.of(2000, month, day) == null) throw RecurrenceError("无效的公历日期 $value。")
                } else if (!(month in 1..12 && day in 1..30)) {
                    throw RecurrenceError("无效的农历月或日 $value。")
                }
            }
            LoopUnitKind.WEEK, LoopUnitKind.MONTH, LoopUnitKind.LUNAR_MONTH -> {
                val bounds = if (unit == LoopUnitKind.WEEK) 0..6 else if (unit == LoopUnitKind.MONTH) 1..32 else 1..30
                val allowed = bounds.map { it.toString() }.toSet()
                if (!allowed.containsAll(selected)) throw RecurrenceError("所选日期超出该重复单位的范围。")
            }
            LoopUnitKind.DAY -> Unit
        }
        // Python ','.join(sorted(dates)) is lexicographic; same here.
        return Encoded(mode.rawValue, unit.rawValue + selector.rawValue * 100, interval, selected.sorted().joinToString(","), span)
    }

    companion object {
        const val MAX_OCCURRENCES = 1000

        /** Read the rule back from a task (Python view_rule). Null when not repeating. */
        fun of(task: TaskDef): RepeatRule? {
            if (task.loopSet == 0) return null
            val mode = LoopSet.fromRaw(task.loopSet) ?: LoopSet.CUSTOM
            val duration = if (task.duration == 0) 1 else task.duration
            if (mode != LoopSet.CUSTOM) return RepeatRule(mode, durationDays = duration)
            val codec = task.unit
            return RepeatRule(mode, codec.unit, if (task.loopBaseNumber == 0) 1 else task.loopBaseNumber,
                task.loopDates, codec.filter, duration)
        }
    }
}

class RecurrenceInput(
    val startTime: String,
    val endTime: String,
    val validStartTime: String,
    val validEndTime: String,
    val loopSet: Int,
    val loopUnit: Int,
    val loopBaseNumber: Int,
    val loopDate: String,
    val duration: Int,
) {
    constructor(task: TaskDef) : this(
        task.startTime ?: "", task.endTime ?: "", task.validStartTime, task.validEndTime,
        task.loopSet, task.loopUnit, task.loopBaseNumber, task.loopDate, task.duration,
    )

    constructor(start: LocalDate, end: LocalDate, validStartTime: String, validEndTime: String, rule: RepeatRule.Encoded) : this(
        start.iso, end.iso, validStartTime, validEndTime,
        rule.loopSet, rule.loopUnit, rule.loopBaseNumber, rule.loopDate, rule.duration,
    )
}

data class OccurrenceWindow(val start: LocalDate, val end: LocalDate, val validStartTime: String, val validEndTime: String)

object Recurrence {
    fun windows(
        row: RecurrenceInput,
        weekStart: Int = 0,
        chinaMakeup: Boolean = false,
        fromDate: LocalDate? = null,
        allowEmpty: Boolean = false,
    ): List<OccurrenceWindow> {
        val start = LocalDate.parse(row.startTime)
        val end = LocalDate.parse(row.endTime)
        if (start == null || end == null || LocalDate.minSupported > start || start > end || end > LocalDate.maxSupported) {
            throw RecurrenceError("重复日期必须在 1900-01-31 至 2100-12-31 之间。")
        }
        if (row.loopSet == 0) throw RecurrenceError("该任务不是重复任务。")
        val mode = LoopSet.fromRaw(row.loopSet) // null = unknown mode, falls to per-day expansion like Python
        val isCustom = mode == LoopSet.CUSTOM
        val codec = LoopUnit.fromRaw(row.loopUnit)
        val unit = if (isCustom) codec.unit else null
        val interval = if (isCustom) (if (row.loopBaseNumber == 0) 1 else row.loopBaseNumber) else 1
        val selected: Set<String> = if (isCustom) row.loopDate.split(",").filter { it.isNotEmpty() }.toSet() else emptySet()
        val selector: DayFilter? = when {
            mode == LoopSet.WORKDAYS -> DayFilter.WORKDAYS
            mode == LoopSet.DAYS_OFF -> DayFilter.DAYS_OFF
            isCustom -> codec.filter
            else -> DayFilter.ALL
        }
        val durationDays = if (row.duration == 0) 1 else row.duration
        if (chinaMakeup && selector != DayFilter.ALL && !(ChinaMakeup.coverageStart <= start && end <= ChinaMakeup.coverageEnd)) {
            throw RecurrenceError("内置中国调休数据只覆盖 ${ChinaMakeup.coverageStart.year}–${ChinaMakeup.coverageEnd.year} 年，其他日期请按普通周末计算。")
        }
        if (interval < 1) throw RecurrenceError("该规则在此日期范围内不会产生任何实例。")
        val period = mode?.isPeriod ?: false
        val dates = HashSet<LocalDate>()
        for (day in candidates(start, end, mode, unit, interval, selected, weekStart)) {
            if (day > end || (!period && day < start)) continue
            if (fromDate != null && day < fromDate) continue
            var holiday = day.pythonWeekday >= 5
            if (chinaMakeup && day in ChinaMakeup.days) holiday = !holiday
            if ((selector == DayFilter.DAYS_OFF && !holiday) || (selector == DayFilter.WORKDAYS && holiday)) continue
            dates += day
            if (dates.size > RepeatRule.MAX_OCCURRENCES) {
                throw RecurrenceError("一次操作最多生成 ${RepeatRule.MAX_OCCURRENCES} 条实例，请缩短日期范围。")
            }
        }
        if (dates.isEmpty() && !allowEmpty) throw RecurrenceError("该规则在此日期范围内不会产生任何实例。")
        val result = ArrayList<OccurrenceWindow>()
        for (day in dates.sorted()) {
            val last = when (mode) {
                LoopSet.WEEKLY_PERIOD -> day.plusDays(6)
                LoopSet.MONTHLY_PERIOD -> day.lastOfMonth
                LoopSet.YEARLY_PERIOD -> LocalDate.of(day.year, 12, 31)!!
                else -> day.plusDays(durationDays - 1)
            }
            if (last > LocalDate.maxSupported) throw RecurrenceError("有实例会结束在 2100-12-31 之后。")
            val cmp = day.compareTo(last)
            if (cmp > 0 || (cmp == 0 && row.validStartTime > row.validEndTime)) {
                throw RecurrenceError("至少有一个实例的结束早于开始。")
            }
            result += OccurrenceWindow(day, last, row.validStartTime, row.validEndTime)
        }
        return result
    }

    /** Candidate dates (Python generate_dates), keeping JS `setDate` overflow behaviour. */
    fun candidates(
        start: LocalDate, end: LocalDate, mode: LoopSet?, unit: LoopUnitKind?,
        interval: Int, selected: Set<String>, weekStart: Int,
    ): List<LocalDate> {
        val out = ArrayList<LocalDate>()
        val total = start.daysTo(end)
        if (mode == LoopSet.EBBINGHAUS) {
            val offsets = ArrayList(listOf(0, 1, 2, 4, 6, 14))
            if (total >= 29) offsets += (29..total step 15).toList()
            for (offset in offsets) if (offset <= total) out += start.plusDays(offset)
        } else if (mode == LoopSet.WEEKLY_PERIOD || unit == LoopUnitKind.WEEK) {
            val sunday = start.weekday
            // Custom weekly has no modulo in Python, so the offset can be -1.
            val offset = if (mode == LoopSet.WEEKLY_PERIOD) floorMod(sunday - weekStart, 7) else sunday - weekStart
            val first = start.plusDays(-offset)
            val span = first.daysTo(end)
            if (span >= 0) {
                for (delta in 0..span step 7 * interval) {
                    val week = first.plusDays(delta)
                    if (mode == LoopSet.WEEKLY_PERIOD) out += week
                    else for (day in 0 until 7) if (floorMod(day + weekStart, 7).toString() in selected) out += week.plusDays(day)
                }
            }
        } else if (mode == LoopSet.MONTHLY_PERIOD || unit == LoopUnitKind.MONTH) {
            val firstIndex = start.year * 12 + start.month - 1
            val lastIndex = end.year * 12 + end.month - 1
            for (index in firstIndex..lastIndex step interval) {
                val first = LocalDate.of(floorDiv(index, 12), floorMod(index, 12) + 1, 1)!!
                if (mode == LoopSet.MONTHLY_PERIOD) out += first
                else for (value in selected) {
                    val day = value.toIntOrNull() ?: throw RecurrenceError("无效的日号 $value。")
                    val actual = if (day == 32) LocalDate.daysIn(first.year, first.month) else day
                    // Past the month end rolls into the next month, like JS Date.setDate.
                    out += first.plusDays(actual - 1)
                }
            }
        } else if (mode == LoopSet.YEARLY_PERIOD || unit == LoopUnitKind.YEAR) {
            for (year in start.year..end.year step interval) {
                if (mode == LoopSet.YEARLY_PERIOD) out += LocalDate.of(year, 1, 1)!!
                else for (value in selected) {
                    val parts = value.split("-").mapNotNull { it.toIntOrNull() }
                    if (parts.size != 2 || parts[0] !in 1..12) throw RecurrenceError("无效的年度日期 $value。")
                    LocalDate.of(year, parts[0], parts[1])?.let { out += it }
                }
            }
        } else if (unit == LoopUnitKind.LUNAR_MONTH || unit == LoopUnitKind.LUNAR_YEAR) {
            out += LunarCalendar.recurrenceDates(start, end, unit, interval, selected)
        } else if (total >= 0) {
            for (offset in 0..total step interval) out += start.plusDays(offset)
        }
        return out
    }
}

/** Chinese summary of a task's repeat rule (list and card display). */
object RuleSummary {
    fun describe(task: TaskDef): String {
        val rule = RepeatRule.of(task) ?: return "不重复"
        var text: String
        if (rule.mode == LoopSet.CUSTOM) {
            val interval = rule.interval ?: 1
            val unit = rule.unit
            val every = "每" + (if (interval == 1) "" else "$interval") + (unit?.title ?: "?")
            val picked = (rule.dates ?: emptyList()).sortedWith(compareBy({ it.toIntOrNull() ?: 0 }, { it }))
            text = when (unit) {
                LoopUnitKind.WEEK -> every + " " + picked.mapNotNull { it.toIntOrNull() }.joinToString("、") { LocalDate.weekdayShortNames[floorMod(it, 7)] }
                LoopUnitKind.MONTH -> every + " " + picked.joinToString("、") { if (it == "32") "月末" else "${it}日" }
                LoopUnitKind.LUNAR_MONTH -> every + " " + picked.mapNotNull { it.toIntOrNull() }.joinToString("、") { LunarCalendar.dayName(it) }
                LoopUnitKind.YEAR, LoopUnitKind.LUNAR_YEAR -> every + " " + picked.joinToString("、")
                else -> every
            }
            val filter = rule.dayFilter
            if (filter != null && filter != DayFilter.ALL) text += "（${filter.title}）"
        } else {
            text = rule.mode.title
        }
        val days = rule.durationDays
        if (days != null && days > 1 && !rule.mode.isPeriod) text += " · 持续${days}天"
        return text
    }
}
