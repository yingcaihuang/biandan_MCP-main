package ai.racore.biandan.core

/** Swift: App/QuickAddParser.swift (+ NewTaskPreset, CreateTaskInput, ReminderPolicy.fillDefault). */

data class QuickAddDraft(
    var title: String = "",
    var dateSet: Boolean = false,
    var date: LocalDate? = null,
    var important: Boolean? = null,
    var urgent: Boolean? = null,
    var startTime: LocalTime? = null,
    /** Only set when a range was written (15:30-16:30); otherwise start + 30 minutes. */
    var endTime: LocalTime? = null,
    var listId: String? = null,
    var repeatRule: RepeatRule? = null,
    var repeatText: String? = null,
    var habit: Boolean = false,
    var today: LocalDate? = null,
)

data class NewTaskPreset(
    var listId: String = TodoList.DEFAULT_ID,
    var important: Boolean = false,
    var urgent: Boolean = false,
    var date: LocalDate? = null,
)

data class CreateTaskInput(
    var title: String,
    var remark: String = "",
    var listId: String = TodoList.DEFAULT_ID,
    var important: Boolean = false,
    var urgent: Boolean = false,
    var startDate: LocalDate? = null,
    var endDate: LocalDate? = null,
    var startTime: LocalTime? = null,
    var endTime: LocalTime? = null,
    var reminderDate: LocalDate? = null,
    var reminderTime: LocalTime? = null,
    var repeatRule: RepeatRule? = null,
    var habit: Boolean = false,
    /** Checklist items (max 20). Mutually exclusive with [targetCount]. */
    var subtasks: List<String> = emptyList(),
    var targetCount: Int? = null,
    var location: LocationInput? = null,
    var weekStart: Int = 0,
    var chinaMakeup: Boolean = false,
)

/** Swift: LocationInput. Coordinates are WGS/GCJ as stored by the cloud; [remind] turns on the location reminder flag. */
data class LocationInput(val name: String? = null, val latitude: Double? = null, val longitude: Double? = null, val remind: Boolean? = null)

data class ListRef(val id: String, val name: String)

object QuickAddParser {
    sealed class RepeatSpec {
        object Daily : RepeatSpec()
        object Workdays : RepeatSpec()
        /** dates == null: derived from the start date (week -> weekday, month -> day, year -> MM-DD). */
        data class Custom(val unit: LoopUnitKind, val interval: Int, val dates: List<String>?) : RepeatSpec()
    }

    data class TimeRange(val start: LocalTime, val end: LocalTime?)

    private class Groups(val captures: List<String>, val rest: String)

    private val allDayTime = LocalTime.of(9, 0)!!

    fun parse(text: String, today: LocalDate, weekStart: Int = 0, lists: List<ListRef> = emptyList()): QuickAddDraft {
        val draft = QuickAddDraft(today = today)
        val words = ArrayList<String>()
        var spec: RepeatSpec? = null
        val tokens = text.split(' ', '\u3000', '\t').filter { it.isNotEmpty() }
        fun setTime(range: TimeRange) { draft.startTime = range.start; draft.endTime = range.end }
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            index++
            when (token) {
                "无日期" -> { draft.dateSet = true; draft.date = null; continue }
                "#重要", "＃重要" -> { draft.important = true; continue }
                "#紧急", "＃紧急" -> { draft.urgent = true; continue }
                "#习惯", "＃习惯" -> { draft.habit = true; continue }
            }
            val first = token.first()
            if (first == '@' || first == '＠' || first == '#' || first == '＃') {
                val id = matchList(token.drop(1), lists)
                if (id != null) { draft.listId = id; continue }
            }
            val rep = repeatToken(token)
            if (rep != null) {
                spec = rep.first
                rep.second?.let(::setTime)
                continue
            }
            val found = dateToken(token, today, weekStart)
            if (found != null) {
                if (found.rest.isEmpty()) { draft.dateSet = true; draft.date = found.date; continue }
                val range = time(found.rest, found.period)
                if (range != null) { draft.dateSet = true; draft.date = found.date; setTime(range); continue }
                val lead = leadingTime(found.rest, found.period)
                if (lead != null) {
                    draft.dateSet = true; draft.date = found.date; setTime(lead.first); words += lead.second; continue
                }
                if (isRelativeDay(token) && !found.rest.startsWith("的")) {
                    draft.dateSet = true; draft.date = found.date; words += found.rest; continue
                }
            }
            time(token, null)?.let { setTime(it); continue }
            if (periods.any { token.startsWith(it.first) }) {
                val lead = leadingTime(token, null)
                if (lead != null) { setTime(lead.first); words += lead.second; continue }
            }
            val kind = periodKind(token)
            if (kind != null && index < tokens.size) {
                val range = time(tokens[index], kind)
                if (range != null) { setTime(range); index++; continue }
            }
            words += token
        }
        if (draft.habit && spec == null) spec = RepeatSpec.Daily
        if (spec != null) {
            val resolved = resolveRepeat(spec, if (draft.dateSet) draft.date else null, today)
            draft.dateSet = true
            draft.date = resolved.start
            draft.repeatRule = resolved.rule
            draft.repeatText = resolved.text
        }
        draft.title = words.joinToString(" ")
        return draft
    }

    /** Fill defaults from the preset; null when the title is empty. */
    fun input(draft: QuickAddDraft, preset: NewTaskPreset): CreateTaskInput? {
        if (draft.title.isEmpty()) return null
        val input = CreateTaskInput(title = draft.title)
        input.listId = draft.listId ?: preset.listId
        input.important = draft.important ?: preset.important
        input.urgent = draft.urgent ?: preset.urgent
        var date = if (draft.dateSet) draft.date else preset.date
        if (date == null && (draft.startTime != null || draft.repeatRule != null)) date = draft.today
        input.startDate = date
        input.endDate = date
        if (date == null) return input
        draft.startTime?.let { start ->
            input.startTime = start
            input.endTime = draft.endTime ?: defaultEnd(start)
            input.reminderDate = date
            input.reminderTime = start
        }
        draft.repeatRule?.let { rule ->
            input.repeatRule = rule
            input.habit = draft.habit
            input.endDate = seriesEnd(date, rule)
        }
        // ReminderPolicy.fillDefault: no time written -> remind at 09:00 on the start day.
        if (input.reminderDate == null && input.reminderTime == null) {
            input.reminderDate = date
            input.reminderTime = input.startTime ?: allDayTime
        }
        return input
    }

    fun seriesEnd(start: LocalDate, rule: RepeatRule): LocalDate {
        val days = when (rule.unit) {
            LoopUnitKind.MONTH, LoopUnitKind.LUNAR_MONTH -> 730
            LoopUnitKind.YEAR, LoopUnitKind.LUNAR_YEAR -> 3652
            else -> 364
        }
        val end = start.plusDays(days)
        return if (end > LocalDate.maxSupported) LocalDate.maxSupported else end
    }

    fun defaultEnd(start: LocalTime): LocalTime {
        val total = minOf(start.hour * 60 + start.minute + 30, 23 * 60 + 59)
        return LocalTime.of(total / 60, total % 60) ?: start
    }

    // ---- dates

    private val relativeWords = listOf(
        Triple("大后天", 3, null), Triple("后天", 2, null), Triple("明天", 1, null), Triple("今天", 0, null),
        Triple("今晚", 0, "pm"), Triple("明晚", 1, "pm"), Triple("今早", 0, "am"), Triple("明早", 1, "am"),
    )

    private val weekdayIndex = mapOf('日' to 0, '天' to 0, '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6)

    class DateHit(val date: LocalDate, val period: String?, val rest: String)

    fun dateToken(s: String, today: LocalDate, weekStart: Int): DateHit? {
        for ((word, offset, period) in relativeWords) {
            if (s.startsWith(word)) return DateHit(today.plusDays(offset), period, s.drop(word.length))
        }
        groups("(下下|下|本|这)?(?:周|星期|礼拜)([一二三四五六日天])", s)?.let { m ->
            val target = weekdayIndex[m.captures[1].first()] ?: return@let
            val weekBegin = today.plusDays(-floorMod(today.weekday - weekStart, 7))
            val inWeek = floorMod(target - weekStart, 7)
            val date = when (m.captures[0]) {
                "下" -> weekBegin.plusDays(7 + inWeek)
                "下下" -> weekBegin.plusDays(14 + inWeek)
                "本", "这" -> weekBegin.plusDays(inWeek)
                else -> today.plusDays(floorMod(target - today.weekday, 7)) // nearest such day, today included
            }
            return DateHit(date, null, m.rest)
        }
        groups("(\\d{4})-(\\d{1,2})-(\\d{1,2})", s)?.let { m ->
            val date = LocalDate.of(m.captures[0].toInt(), m.captures[1].toInt(), m.captures[2].toInt()) ?: return null
            return DateHit(date, null, m.rest)
        }
        (groups("(\\d{1,2})月(\\d{1,2})[日号]?", s) ?: groups("(\\d{1,2})/(\\d{1,2})", s))?.let { m ->
            val date = upcoming(m.captures[0].toInt(), m.captures[1].toInt(), today) ?: return null
            return DateHit(date, null, m.rest)
        }
        groups("(\\d{1,2})[日号]", s)?.let { m ->
            val date = upcomingDay(m.captures[0].toInt(), today) ?: return null
            return DateHit(date, null, m.rest)
        }
        return null
    }

    /** This year's date; next year if already past. */
    private fun upcoming(month: Int, day: Int, today: LocalDate): LocalDate? {
        LocalDate.of(today.year, month, day)?.let { if (it >= today) return it }
        return LocalDate.of(today.year + 1, month, day)
    }

    /** This month's day; rolls forward when past or absent. */
    private fun upcomingDay(day: Int, today: LocalDate): LocalDate? {
        for (offset in 0 until 3) {
            val index = today.year * 12 + today.month - 1 + offset
            val date = LocalDate.of(floorDiv(index, 12), floorMod(index, 12) + 1, day)
            if (date != null && date >= today) return date
        }
        return null
    }

    // ---- clock

    private val periods = listOf(
        "凌晨" to "am", "早上" to "am", "早晨" to "am", "上午" to "am",
        "中午" to "noon", "下午" to "pm", "傍晚" to "pm", "晚上" to "pm",
    )

    private const val NUM = "(\\d{1,2}|[零一二两三四五六七八九十]{1,3})"

    private fun periodKind(token: String): String? = periods.firstOrNull { it.first == token }?.second

    /** Whole text is a time or a time range. */
    fun time(text: String, period: String?): TimeRange? {
        val first = clock(text, period) ?: return null
        if (first.rest.isEmpty()) return TimeRange(first.time, null)
        val separator = groups("[-~～到至—]", first.rest) ?: return null
        val second = clock(separator.rest, first.period) ?: return null
        if (second.rest.isNotEmpty() || second.time <= first.time) return null
        return TimeRange(first.time, second.time)
    }

    /** Time (or range) at the start followed by title text; null when nothing is left over. */
    fun leadingTime(text: String, period: String?): Pair<TimeRange, String>? {
        val first = clock(text, period) ?: return null
        val separator = groups("[-~～到至—]", first.rest)
        if (separator != null) {
            val second = clock(separator.rest, first.period)
            if (second != null && second.time > first.time && second.rest.isNotEmpty()) {
                return TimeRange(first.time, second.time) to second.rest
            }
        }
        if (first.rest.isEmpty()) return null
        return TimeRange(first.time, null) to first.rest
    }

    private fun isRelativeDay(token: String) = relativeWords.any { token.startsWith(it.first) }

    private class ClockHit(val time: LocalTime, val period: String?, val rest: String)

    /** One leading time: 15:30, 下午3点, 3点半, 十点一刻. Unqualified 1点–5点 mean afternoon. */
    private fun clock(text: String, inherited: String?): ClockHit? {
        var body = text
        var period = inherited
        periods.firstOrNull { body.startsWith(it.first) }?.let { period = it.second; body = body.drop(it.first.length) }
        var hour: Int
        var minute = 0
        val rest: String
        var spoken = false
        val hm = groups("(\\d{1,2})[:：](\\d{2})", body)
        val h0 = hm?.captures?.get(0)?.toInt()
        val m0 = hm?.captures?.get(1)?.toInt()
        if (hm != null && h0 != null && m0 != null) {
            hour = h0; minute = m0; rest = hm.rest
        } else {
            val m = groups("$NUM[点时](半|一刻|三刻|${NUM}分?)?", body) ?: return null
            hour = number(m.captures[0]) ?: return null
            spoken = true
            rest = m.rest
            minute = when (m.captures[1]) {
                "" -> 0
                "半" -> 30
                "一刻" -> 15
                "三刻" -> 45
                else -> number(m.captures[2]) ?: return null
            }
        }
        when (period) {
            "pm" -> if (hour < 12) hour += 12
            "noon" -> if (hour < 6) hour += 12
            null -> if (spoken && hour in 1..5) hour += 12
        }
        val time = LocalTime.of(hour, minute) ?: return null
        return ClockHit(time, period, rest)
    }

    // ---- repeat

    /** Repeat phrase, optionally followed by a time ("每周一8点"). */
    fun repeatToken(s: String): Pair<RepeatSpec, TimeRange?>? {
        val spec: RepeatSpec
        var rest: String
        val workdays = groups("(?:每个?)?工作日", s)
        val weekend = groups("每周末", s)
        val daily = groups("天天", s)
        val every = groups("每(\\d{1,3}|[两二三四五六七八九十]{1,3})?个?(天|日|周|星期|礼拜|月|年)", s)
        if (workdays != null) { spec = RepeatSpec.Workdays; rest = workdays.rest }
        else if (weekend != null) { spec = RepeatSpec.Custom(LoopUnitKind.WEEK, 1, listOf("6", "0")); rest = weekend.rest }
        else if (daily != null) { spec = RepeatSpec.Daily; rest = daily.rest }
        else if (every != null) {
            val interval = (if (every.captures[0].isEmpty()) 1 else number(every.captures[0])) ?: return null
            if (interval !in 1..366) return null
            rest = every.rest
            when (every.captures[1]) {
                "天", "日" -> spec = if (interval == 1) RepeatSpec.Daily else RepeatSpec.Custom(LoopUnitKind.DAY, interval, null)
                "月" -> {
                    val last = groups("(?:最后一天|月底|底)", rest)
                    val dayList = groups("([\\d、,，和]+)[日号]", rest)
                    if (last != null) {
                        spec = RepeatSpec.Custom(LoopUnitKind.MONTH, interval, listOf("32")); rest = last.rest
                    } else if (dayList != null) {
                        val days = dayList.captures[0].split(Regex("[^0-9]")).filter { it.isNotEmpty() }.map { it.toInt() }
                        if (days.isEmpty() || !days.all { it in 1..31 }) return null
                        spec = RepeatSpec.Custom(LoopUnitKind.MONTH, interval, unique(days.map { it.toString() })); rest = dayList.rest
                    } else spec = RepeatSpec.Custom(LoopUnitKind.MONTH, interval, null)
                }
                "年" -> {
                    val d = groups("(\\d{1,2})月(\\d{1,2})[日号]?", rest)
                    if (d != null) {
                        val mo = d.captures[0].toInt()
                        val day = d.captures[1].toInt()
                        if (LocalDate.of(2024, mo, day) == null) return null
                        spec = RepeatSpec.Custom(LoopUnitKind.YEAR, interval, listOf("%02d-%02d".format(mo, day))); rest = d.rest
                    } else spec = RepeatSpec.Custom(LoopUnitKind.YEAR, interval, null)
                }
                else -> { // 周 / 星期 / 礼拜
                    val d = groups("([一二三四五六日天、,，和]+)", rest)
                    if (d != null) {
                        val days = d.captures[0].mapNotNull { weekdayIndex[it] }.map { it.toString() }
                        if (days.isEmpty()) return null
                        spec = RepeatSpec.Custom(LoopUnitKind.WEEK, interval, unique(days)); rest = d.rest
                    } else spec = RepeatSpec.Custom(LoopUnitKind.WEEK, interval, null)
                }
            }
        } else return null
        if (rest.isEmpty()) return spec to null
        val range = time(rest, null) ?: return null
        return spec to range
    }

    class Resolved(val start: LocalDate, val rule: RepeatRule, val text: String)

    /** Fix the start date and rule. Without an explicit date, start at the nearest matching day from today. */
    fun resolveRepeat(spec: RepeatSpec, explicit: LocalDate?, today: LocalDate): Resolved = when (spec) {
        RepeatSpec.Daily -> Resolved(explicit ?: today, RepeatRule(LoopSet.DAILY, durationDays = 1), "每天")
        RepeatSpec.Workdays -> Resolved(explicit ?: today, RepeatRule(LoopSet.WORKDAYS, durationDays = 1), "工作日")
        is RepeatSpec.Custom -> {
            var start = explicit ?: today
            val given = spec.dates
            if (explicit == null && !given.isNullOrEmpty()) {
                start = (0 until 400).map { today.plusDays(it) }.firstOrNull { matches(it, spec.unit, given) } ?: today
            }
            val dates = if (!given.isNullOrEmpty()) given else when (spec.unit) {
                LoopUnitKind.WEEK -> listOf(start.weekday.toString())
                LoopUnitKind.MONTH -> listOf(start.day.toString())
                LoopUnitKind.YEAR -> listOf("%02d-%02d".format(start.month, start.day))
                else -> emptyList()
            }
            val rule = RepeatRule(LoopSet.CUSTOM, spec.unit, spec.interval, dates, DayFilter.ALL, 1)
            Resolved(start, rule, repeatText(spec.unit, spec.interval, dates))
        }
    }

    private fun matches(day: LocalDate, unit: LoopUnitKind, dates: List<String>): Boolean = when (unit) {
        LoopUnitKind.WEEK -> day.weekday.toString() in dates
        LoopUnitKind.MONTH -> day.day.toString() in dates || ("32" in dates && day == day.lastOfMonth)
        LoopUnitKind.YEAR -> "%02d-%02d".format(day.month, day.day) in dates
        else -> true
    }

    fun repeatText(unit: LoopUnitKind, interval: Int, dates: List<String>): String {
        val every = if (interval == 1) "每" else "每$interval"
        return when (unit) {
            LoopUnitKind.WEEK -> {
                val names = dates.mapNotNull { it.toIntOrNull() }.sortedBy { floorMod(it - 1, 7) } // Monday first
                    .map { LocalDate.weekdayShortNames[floorMod(it, 7)] }
                every + "周" + names.joinToString("、")
            }
            LoopUnitKind.MONTH -> {
                val days = dates.mapNotNull { it.toIntOrNull() }.sorted().map { if (it == 32) "最后一天" else "${it}日" }
                every + "月" + days.joinToString("、")
            }
            LoopUnitKind.YEAR -> {
                val days = dates.mapNotNull { t ->
                    val parts = t.split("-").mapNotNull { it.toIntOrNull() }
                    if (parts.size == 2) "${parts[0]}月${parts[1]}日" else null
                }
                every + "年" + days.joinToString("、")
            }
            else -> if (interval == 1) "每天" else "每${interval}天"
        }
    }

    // ---- helpers

    /** @list: exact name (case-insensitive), then unique prefix. */
    fun matchList(name: String, lists: List<ListRef>): String? {
        val key = name.lowercase()
        if (key.isEmpty()) return null
        lists.firstOrNull { it.name.lowercase() == key }?.let { return it.id }
        val prefixed = lists.filter { it.name.lowercase().startsWith(key) }
        return if (prefixed.size == 1) prefixed[0].id else null
    }

    /** Arabic digits or Chinese numerals 1–99 (十, 十五, 二十三, 两). */
    fun number(text: String): Int? {
        text.toIntOrNull()?.let { return it }
        val digits = mapOf('零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9)
        if (text.isEmpty()) return null
        val ten = text.indexOf('十')
        if (ten >= 0) {
            val head = text.substring(0, ten)
            val tail = text.substring(ten + 1)
            val tens = if (head.isEmpty()) 1 else if (head.length == 1) digits[head[0]] else null
            val ones = if (tail.isEmpty()) 0 else if (tail.length == 1) digits[tail[0]] else null
            if (tens == null || ones == null) return null
            return tens * 10 + ones
        }
        return if (text.length == 1) digits[text[0]] else null
    }

    private fun unique(values: List<String>): List<String> = values.distinct()

    /** Match [pattern] at the start; captures that did not participate are "". */
    private fun groups(pattern: String, text: String): Groups? {
        val m = Regex("^(?:$pattern)").find(text) ?: return null
        val captures = m.groups.drop(1).map { it?.value ?: "" }
        return Groups(captures, text.substring(m.value.length))
    }
}
