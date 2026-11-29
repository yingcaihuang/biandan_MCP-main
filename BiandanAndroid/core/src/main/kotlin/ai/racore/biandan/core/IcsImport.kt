package ai.racore.biandan.core

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId

/**
 * Swift: Import/ICSImport.swift. An external event mapped to a Biandan task. Simple open-ended repeats become a repeat rule;
 * repeats with COUNT/UNTIL, exceptions or edited occurrences are expanded into one-off tasks inside the import window.
 */
data class ImportedEvent(
    /** De-duplication key: the UID, or "UID#yyyy-MM-dd" for an expanded occurrence. */
    val key: String,
    val title: String,
    val notes: String,
    val location: String,
    val latitude: Double?,
    val longitude: Double?,
    val startDate: LocalDate,
    val endDate: LocalDate,
    /** null = all day. */
    val startTime: LocalTime?,
    val endTime: LocalTime?,
    val repeatRule: RepeatRule? = null,
    /** "每周一、三". */
    val repeatText: String? = null,
    val cancelled: Boolean = false,
    val url: String = "",
) {
    val isAllDay: Boolean get() = startTime == null

    /** Content fingerprint: a re-sync compares it to decide whether the external event changed. */
    val fingerprint: String get() {
        // The first date of a repeating event moves with the import window (today - 30 days); that is not an external change.
        val dated = repeatRule == null
        val parts = listOf(
            title, notes, location, if (dated) startDate.iso else "", if (dated) endDate.iso else "", startTime?.shortText ?: "", endTime?.shortText ?: "",
            repeatText ?: "", latitude?.toString() ?: "", longitude?.toString() ?: "", if (cancelled) "x" else "",
        )
        val digest = MessageDigest.getInstance("SHA-256").digest(parts.joinToString("\u001F").toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    /** New-task input. Imported events get no time reminder (external calendars usually remind already); the remark names the source. */
    fun toInput(listId: String, sourceName: String): CreateTaskInput {
        val name = title.trim()
        val remark = ArrayList<String>()
        if (notes.isNotEmpty()) remark += notes
        if (url.isNotEmpty()) remark += url
        remark += "来自「$sourceName」"
        val input = CreateTaskInput(title = name.ifEmpty { "（无标题）" }, remark = remark.joinToString("\n"), listId = listId)
        input.startDate = startDate
        input.endDate = if (endDate < startDate) startDate else endDate
        if (startTime != null) {
            input.startTime = startTime
            input.endTime = endTime ?: QuickAddParser.defaultEnd(startTime)
        }
        val rule = repeatRule
        if (rule != null) {
            input.repeatRule = rule
            // The task needs a series end date; the repeat rule carries the length of one occurrence.
            input.endDate = QuickAddParser.seriesEnd(startDate, rule)
        }
        if (location.isNotEmpty() || latitude != null) {
            input.location = LocationInput(name = location.ifEmpty { null }, latitude = latitude, longitude = longitude, remind = null)
        }
        return input
    }
}

class IcsImportResult(val name: String?, val events: List<ImportedEvent>, val skipped: Int)

object IcsImport {
    const val PAST_DAYS = 30
    const val FUTURE_DAYS = 365
    /** Most occurrences expanded from one series. */
    const val SERIES_LIMIT = 200

    private class Group { var base: IcsRawEvent? = null; val overrides = ArrayList<IcsRawEvent>() }

    /** Parses several calendar texts (CalDAV returns one per resource) and de-duplicates by event key. */
    fun parseAll(texts: List<String>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<ImportedEvent> {
        val seen = HashSet<String>()
        val out = ArrayList<ImportedEvent>()
        for (text in texts) for (e in parse(text, today, zone).events) if (seen.add(e.key)) out += e
        return out
    }

    fun parse(text: String, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): IcsImportResult {
        val parsed = IcsCalendar.parse(text, zone)
        val from = today.plusDays(-PAST_DAYS)
        val to = today.plusDays(FUTURE_DAYS)
        val groups = LinkedHashMap<String, Group>()
        var skipped = 0
        for (event in parsed.events) {
            val start = event.start
            if (start == null) { skipped++; continue }
            val uid = event.uid.ifEmpty { "${event.summary}|${start.date.iso}|${start.time?.shortText ?: ""}" }
            val group = groups.getOrPut(uid) { Group() }
            if (event.recurrenceId != null) group.overrides += event else group.base = event
        }
        val events = ArrayList<ImportedEvent>()
        for ((uid, group) in groups) {
            val built = build(uid, group, from, to, zone)
            events += built.first
            skipped += built.second
        }
        return IcsImportResult(parsed.name, events, skipped)
    }

    private fun build(uid: String, group: Group, from: LocalDate, to: LocalDate, zone: ZoneId): Pair<List<ImportedEvent>, Int> {
        val base = group.base
        val start = base?.start
        if (base == null || start == null) {
            // Only edited single occurrences: each is a one-off event.
            val events = ArrayList<ImportedEvent>()
            var skipped = 0
            for (item in group.overrides) {
                val day = item.recurrenceId ?: item.start?.date ?: from
                val event = occurrence(item, "$uid#${day.iso}", null, zone)
                if (event != null && overlaps(event, from, to)) events += event else skipped++
            }
            return events to skipped
        }
        val rule = base.rule
        if (rule == null || rule.freq !in IcsRule.frequencies) {
            val event = occurrence(base, uid, null, zone)
            return if (event != null && overlaps(event, from, to)) listOf(event) to 0 else emptyList<ImportedEvent>() to 1
        }
        // Expressible as a Biandan repeat rule.
        val simple = group.overrides.isEmpty() && base.exdates.isEmpty() && rule.count == null && rule.until == null && !rule.unsupported
        if (simple) {
            val mapped = repeatRule(rule, start.date)
            if (mapped != null) {
                val first = occurrences(rule, start.date, from, from.plusDays(3_660), 1).firstOrNull()
                val event = first?.let { occurrence(base, uid, it, zone) }
                if (first != null && event != null) {
                    val span = first.daysTo(event.endDate) + 1
                    val withSpan = if (span > 1) mapped.copy(durationDays = span) else mapped
                    val encodes = try { withSpan.encode(); true } catch (e: RecurrenceError) { false }
                    if (encodes) return listOf(event.copy(repeatRule = withSpan, repeatText = describe(rule, start.date))) to 0
                }
            }
        }
        // Expanded into one-off tasks.
        val days = occurrences(rule, start.date, from, to, SERIES_LIMIT)
        val excluded = base.exdates.toSet()
        val replaced = HashMap<LocalDate, IcsRawEvent>()
        for (item in group.overrides) item.recurrenceId?.let { replaced[it] = item }
        val note = describe(rule, start.date) + "（按次导入）"
        val events = ArrayList<ImportedEvent>()
        for (day in days) {
            if (day in excluded) continue
            val key = "$uid#${day.iso}"
            val replacement = replaced.remove(day)
            val event = replacement?.let { occurrence(it, key, null, zone) } ?: occurrence(base, key, day, zone)
            if (event != null) events += event.copy(repeatText = note)
        }
        // Moved into range although the original day is outside it.
        for ((day, item) in replaced) {
            val event = occurrence(item, "$uid#${day.iso}", null, zone)
            if (event != null && overlaps(event, from, to)) events += event.copy(repeatText = note)
        }
        return events.sortedWith(compareBy({ it.startDate.iso }, { it.key })) to 0
    }

    /** One occurrence starting on [day] (null = the event's own start date); clock times and length follow the event. */
    private fun occurrence(raw: IcsRawEvent, key: String, day: LocalDate?, zone: ZoneId): ImportedEvent? {
        val start = raw.start ?: return null
        val first = day ?: start.date
        var endDate = first
        var endTime: LocalTime? = null
        val time = start.time
        if (time != null) {
            var seconds = 0.0
            val begin = start.instant
            val finish = raw.end?.instant
            if (begin != null && finish != null) seconds = (finish - begin) / 1000.0 else raw.duration?.let { seconds = it }
            if (seconds > 0 && begin != null) {
                val shifted = Instant.ofEpochMilli(begin).atZone(zone).plusDays(start.date.daysTo(first).toLong()).toInstant().toEpochMilli()
                IcsDate.moment(shifted + (seconds * 1000).toLong(), zone)?.let { endDate = it.date; endTime = it.time }
            }
            // No end, or an end not after the start: 30 minutes.
            val e = endTime
            if (e != null && endDate == first && e <= time) endTime = null
            if (endTime == null) { endDate = first; endTime = QuickAddParser.defaultEnd(time) }
        } else {
            // All day: DTEND is the day after the last day.
            var days = 1
            val end = raw.end
            if (end != null && end.time == null) days = maxOf(start.date.daysTo(end.date), 1)
            else raw.duration?.let { days = maxOf(Math.round(it / 86_400.0).toInt(), 1) }
            endDate = first.plusDays(days - 1)
        }
        return ImportedEvent(
            key, raw.summary, raw.notes, raw.location, raw.latitude, raw.longitude, first, endDate, time, endTime,
            cancelled = raw.status == "CANCELLED", url = raw.url,
        )
    }

    private fun overlaps(e: ImportedEvent, from: LocalDate, to: LocalDate) = e.endDate >= from && e.startDate <= to

    /** The Biandan repeat rule for an ICS rule, or null when it cannot be expressed. */
    fun repeatRule(rule: IcsRule, start: LocalDate): RepeatRule? {
        if (rule.unsupported || rule.interval > 366) return null
        when (rule.freq) {
            "DAILY" -> {
                if (rule.byDay.isNotEmpty() || rule.byMonthDay.isNotEmpty() || rule.byMonth.isNotEmpty()) return null
                return RepeatRule(LoopSet.CUSTOM, LoopUnitKind.DAY, rule.interval)
            }
            "WEEKLY" -> {
                if (rule.byMonthDay.isNotEmpty() || rule.byMonth.isNotEmpty() || !rule.byDay.all { it.ordinal == 0 }) return null
                val days = if (rule.byDay.isEmpty()) listOf(start.weekday) else rule.byDay.map { it.weekday }
                return RepeatRule(LoopSet.CUSTOM, LoopUnitKind.WEEK, rule.interval, days.distinct().sorted().map { it.toString() })
            }
            "MONTHLY" -> {
                if (rule.byDay.isNotEmpty() || rule.byMonth.isNotEmpty() || !rule.byMonthDay.all { it in 1..31 }) return null
                val days = if (rule.byMonthDay.isEmpty()) listOf(start.day) else rule.byMonthDay
                return RepeatRule(LoopSet.CUSTOM, LoopUnitKind.MONTH, rule.interval, days.distinct().sorted().map { it.toString() })
            }
            "YEARLY" -> {
                if (rule.byDay.isNotEmpty() || rule.byMonth.size > 1 || rule.byMonthDay.size > 1) return null
                val month = rule.byMonth.firstOrNull() ?: start.month
                val day = rule.byMonthDay.firstOrNull() ?: start.day
                if (month !in 1..12 || day !in 1..31) return null
                return RepeatRule(LoopSet.CUSTOM, LoopUnitKind.YEAR, rule.interval, listOf("%02d-%02d".format(month, day)))
            }
        }
        return null
    }

    /** Dates in [from, to] produced by the rule (DTSTART always counts as the first; COUNT counts from DTSTART). */
    fun occurrences(rule: IcsRule, start: LocalDate, from: LocalDate, to: LocalDate, limit: Int): List<LocalDate> {
        val result = ArrayList<LocalDate>()
        var matched = 0
        var day = start
        val last = rule.until?.let { if (it < to) it else to } ?: to
        var steps = 0
        while (day <= last && steps < 40_000) {
            steps++
            if (day == start || matches(rule, day, start)) {
                matched++
                val count = rule.count
                if (count != null && matched > count) break
                if (day >= from) {
                    result += day
                    if (result.size >= limit) break
                }
            }
            day = day.plusDays(1)
        }
        return result
    }

    private fun matches(rule: IcsRule, day: LocalDate, start: LocalDate): Boolean {
        if (rule.byMonth.isNotEmpty() && day.month !in rule.byMonth) return false
        when (rule.freq) {
            "DAILY" -> {
                if (floorMod(start.daysTo(day), rule.interval) != 0) return false
                if (rule.byDay.isNotEmpty() && rule.byDay.none { it.weekday == day.weekday }) return false
                if (rule.byMonthDay.isNotEmpty() && !monthDayMatches(rule.byMonthDay, day)) return false
                return true
            }
            "WEEKLY" -> {
                val weeks = floorDiv(monday(start).daysTo(monday(day)), 7)
                if (floorMod(weeks, rule.interval) != 0) return false
                val days = if (rule.byDay.isEmpty()) listOf(start.weekday) else rule.byDay.map { it.weekday }
                return day.weekday in days
            }
            "MONTHLY" -> {
                val months = (day.year - start.year) * 12 + day.month - start.month
                if (floorMod(months, rule.interval) != 0) return false
                return dayInMonthMatches(rule, day, start.day)
            }
            "YEARLY" -> {
                if (floorMod(day.year - start.year, rule.interval) != 0) return false
                if (rule.byMonth.isEmpty() && day.month != start.month) return false
                return dayInMonthMatches(rule, day, start.day)
            }
        }
        return false
    }

    private fun dayInMonthMatches(rule: IcsRule, day: LocalDate, defaultDay: Int): Boolean {
        if (rule.byMonthDay.isNotEmpty()) return monthDayMatches(rule.byMonthDay, day)
        if (rule.byDay.isNotEmpty()) {
            val last = LocalDate.daysIn(day.year, day.month)
            return rule.byDay.any { item ->
                if (item.weekday != day.weekday) false
                else if (item.ordinal > 0) (day.day - 1) / 7 + 1 == item.ordinal
                else if (item.ordinal < 0) (last - day.day) / 7 + 1 == -item.ordinal
                else true
            }
        }
        return day.day == defaultDay
    }

    /** BYMONTHDAY: positive = day of month, negative counts from the end of the month (-1 = last day). */
    private fun monthDayMatches(values: List<Int>, day: LocalDate): Boolean {
        val last = LocalDate.daysIn(day.year, day.month)
        return values.any { if (it > 0) it == day.day else last + it + 1 == day.day }
    }

    private fun monday(day: LocalDate): LocalDate = day.plusDays(-floorMod(day.weekday - 1, 7))

    /** "每天", "每 2 周一、三", "每月 15 日", "每年 3月8日". */
    fun describe(rule: IcsRule, start: LocalDate): String {
        fun every(unit: String) = if (rule.interval > 1) "每 ${rule.interval} $unit" else "每$unit"
        return when (rule.freq) {
            "DAILY" -> if (rule.interval > 1) "每 ${rule.interval} 天" else "每天"
            "WEEKLY" -> {
                val days = if (rule.byDay.isEmpty()) listOf(start.weekday) else rule.byDay.map { it.weekday }
                val names = days.distinct().sortedBy { floorMod(it - 1, 7) }.map { LocalDate.weekdayShortNames[it] }
                every("周") + names.joinToString("、")
            }
            "MONTHLY" -> {
                if (rule.byDay.isNotEmpty()) {
                    val parts = rule.byDay.map { item ->
                        val name = "周" + LocalDate.weekdayShortNames[item.weekday]
                        when {
                            item.ordinal < 0 -> if (item.ordinal == -1) "最后一个$name" else "倒数第 ${-item.ordinal} 个$name"
                            item.ordinal > 0 -> "第 ${item.ordinal} 个$name"
                            else -> name
                        }
                    }
                    every("月") + parts.joinToString("、")
                } else {
                    val days = if (rule.byMonthDay.isEmpty()) listOf(start.day) else rule.byMonthDay
                    every("月") + " " + days.joinToString("、") { if (it < 0) "倒数第 ${-it} 天" else "$it 日" }
                }
            }
            else -> {
                val month = rule.byMonth.firstOrNull() ?: start.month
                val day = rule.byMonthDay.firstOrNull() ?: start.day
                every("年") + " ${month}月${day}日"
            }
        }
    }
}

// ---- links and planning (Swift Import/ImportStore.swift) ----

/** "source + event key" to the local task it created. */
data class ImportLink(
    val sourceId: String,
    val key: String,
    val taskId: String,
    val fingerprint: String,
    /** First day of the external event; "missing from the feed" only counts for events still inside the import window. */
    val startDay: LocalDate?,
    /** Marked abandoned because the external event was cancelled or deleted. */
    val abandoned: Boolean,
) {
    /** The import_item.contentHash column holds fingerprint, start day and the abandoned flag: "fp|yyyy-MM-dd|0". */
    val packed: String get() = "$fingerprint|${startDay?.iso ?: ""}|${if (abandoned) 1 else 0}"

    companion object {
        fun unpack(sourceId: String, key: String, taskId: String, packed: String?): ImportLink {
            val parts = (packed ?: "").split('|')
            return ImportLink(sourceId, key, taskId, parts.getOrElse(0) { "" }, LocalDate.parse(parts.getOrNull(1)), parts.getOrNull(2) == "1")
        }
    }
}

class ImportPlan(
    val added: List<ImportedEvent> = emptyList(),
    /** Changed externally: the linked task is updated. */
    val updated: List<ImportedEvent> = emptyList(),
    val unchanged: List<ImportedEvent> = emptyList(),
    /** Still in the feed but the local task was deleted: created again. */
    val restored: List<ImportedEvent> = emptyList(),
    /** Cancelled or deleted externally: the linked task is marked abandoned. */
    val removed: List<ImportLink> = emptyList(),
)

object ImportPlanner {
    /**
     * [removeMissing]: for subscription sources, a link absent from this fetch whose start day is not before [from] counts as deleted externally.
     * [liveTasks]: task ids that still exist locally; null means all of them do.
     */
    fun plan(events: List<ImportedEvent>, links: List<ImportLink>, removeMissing: Boolean, liveTasks: Set<String>?, from: LocalDate): ImportPlan {
        fun alive(l: ImportLink) = liveTasks?.contains(l.taskId) ?: true
        val byKey = LinkedHashMap<String, ImportLink>()
        for (l in links) byKey.putIfAbsent(l.key, l)
        val added = ArrayList<ImportedEvent>(); val updated = ArrayList<ImportedEvent>(); val unchanged = ArrayList<ImportedEvent>()
        val restored = ArrayList<ImportedEvent>(); val removed = ArrayList<ImportLink>()
        val seen = HashSet<String>()
        for (event in events) {
            seen += event.key
            val link = byKey[event.key]
            if (event.cancelled) {
                if (link != null && !link.abandoned && alive(link)) removed += link
                continue
            }
            when {
                link == null -> added += event
                !alive(link) -> restored += event
                link.fingerprint == event.fingerprint && !link.abandoned -> unchanged += event
                else -> updated += event
            }
        }
        if (removeMissing) {
            removed += links.filter { l -> l.key !in seen && !l.abandoned && alive(l) && (l.startDay?.let { it >= from } ?: true) }
        }
        return ImportPlan(added, updated, unchanged, restored, removed)
    }
}

/** Result of one import or sync run (Swift ImportCounts). */
data class ImportCounts(
    val added: Int = 0, val updated: Int = 0, val removed: Int = 0, val failed: Int = 0, val restored: Int = 0, val fetched: Int = 0,
) {
    val hasChanges: Boolean get() = added + updated + removed + failed + restored > 0
    val summary: String get() {
        val parts = ArrayList<String>()
        if (added > 0) parts += "新增 $added 条"
        if (restored > 0) parts += "重建 $restored 条（便单里删掉的）"
        if (updated > 0) parts += "更新 $updated 条"
        if (removed > 0) parts += "$removed 条已取消，标记为放弃"
        if (failed > 0) parts += "$failed 条没能写入"
        return if (parts.isEmpty()) "没有变化" else parts.joinToString("，")
    }
}
