package ai.racore.biandan.core

/** Swift: App/ScheduleConflict.swift + AppModel+Conflicts.swift. Pure computation, time injected by the caller. */
/** One occurrence's occupied span on one day, in minutes (0–1440). */
class ScheduleSlot(val item: OccurrenceItem, val day: LocalDate, val start: Int, val end: Int) {
    /** Touching spans (13:00–14:00 and 14:00–15:00) do not overlap. */
    fun overlaps(otherStart: Int, otherEnd: Int): Boolean = start < otherEnd && otherStart < end
}

/** Slots of one day that overlap in a chain (A~B and B~C puts all three in one group). */
class ScheduleConflictGroup(val day: LocalDate, val slots: List<ScheduleSlot>) {
    val id: String get() = day.iso + "|" + slots.joinToString(",") { it.item.id }
    val start: Int get() = slots.minOfOrNull { it.start } ?: 0
    val end: Int get() = slots.maxOfOrNull { it.end } ?: 0
}

class ConflictPartner(
    val item: OccurrenceItem, val day: LocalDate, val start: Int, val end: Int,
    val overlapStart: Int, val overlapEnd: Int,
) { val id: String get() = item.id + "|" + day.iso }

data class MinuteSpan(val start: Int, val end: Int)

class TimelineConflicts(
    val groups: List<ScheduleConflictGroup> = emptyList(),
    val partners: Map<String, List<ConflictPartner>> = emptyMap(),
) {
    val isEmpty: Boolean get() = groups.isEmpty()
    val days: Set<LocalDate> get() = groups.map { it.day }.toSet()
    fun isConflicting(id: String): Boolean = !partners[id].isNullOrEmpty()
    fun spans(day: LocalDate): List<MinuteSpan> = groups.filter { it.day == day }.flatMap { ScheduleConflicts.overlapSpans(it) }
}

object ScheduleConflicts {
    /** The conflict page and drawer badge look this many days ahead from today. */
    const val HORIZON_DAYS = 30

    fun minutes(time: LocalTime): Int = time.hour * 60 + time.minute
    /** An end time of 23:59 means end of day (24:00). */
    fun endMinutes(time: LocalTime): Int = if (time.hour == 23 && time.minute == 59) 1440 else minutes(time)
    fun timeText(value: Int): String = "%02d:%02d".format(value / 60, value % 60)
    fun rangeText(start: Int, end: Int): String = if (end - start <= 1) timeText(start) else timeText(start) + "–" + timeText(end)

    fun dayText(day: LocalDate, today: LocalDate): String = when (today.daysTo(day)) {
        0 -> "今天 " + day.shortTitle
        1 -> "明天 " + day.shortTitle
        2 -> "后天 " + day.shortTitle
        else -> day.shortTitle
    }

    fun shortTitle(item: OccurrenceItem): String {
        val title = item.task.taskTitle.ifEmpty { "（无标题）" }
        return if (title.length > 16) title.take(15) + "…" else title
    }

    /** Slots per day inside [from, to]. Multi-day items are cut per day; fully occupied days count as all-day (skipped). */
    fun slots(item: OccurrenceItem, from: LocalDate, to: LocalDate): List<ScheduleSlot> {
        val occurrence = item.occurrence
        if (item.status != OccurrenceStatus.PENDING || item.task.undated || TimelineLayout.isAllDay(occurrence)) return emptyList()
        val first = occurrence.startDate ?: return emptyList()
        val last = occurrence.endDate ?: return emptyList()
        val startClock = occurrence.startClock ?: return emptyList()
        val endClock = occurrence.endClock ?: return emptyList()
        if (first > last) return emptyList()
        val result = ArrayList<ScheduleSlot>()
        var day = maxOf(first, from)
        val stop = minOf(last, to)
        var guard = 0
        while (day <= stop && guard < 62) {
            guard++
            val current = day
            day = day.plusDays(1)
            var start = if (current == first) minutes(startClock) else 0
            var end = if (current == last) endMinutes(endClock) else 1440
            if (current != first && end == 0) continue
            // No duration (start = end) or end before start: count as one minute.
            if (end <= start) { end = minOf(start + 1, 1440); start = end - 1 }
            if (start == 0 && end >= 1440) continue
            result += ScheduleSlot(item, current, start, end)
        }
        return result
    }

    /** Overlapping groups per day. [now] (minutes) drops spans that already ended on the `from` day. */
    fun groups(items: List<OccurrenceItem>, from: LocalDate, to: LocalDate, now: Int? = null): List<ScheduleConflictGroup> {
        val byDay = HashMap<LocalDate, MutableList<ScheduleSlot>>()
        for (item in items) for (slot in slots(item, from, to)) {
            if (now != null && slot.day == from && slot.end <= now) continue
            byDay.getOrPut(slot.day) { ArrayList() } += slot
        }
        val result = ArrayList<ScheduleConflictGroup>()
        for (day in byDay.keys.sorted()) {
            val sorted = byDay.getValue(day).sortedWith(compareBy({ it.start }, { it.end }, { it.item.id }))
            var current = ArrayList<ScheduleSlot>()
            var currentEnd = Int.MIN_VALUE
            for (slot in sorted) {
                if (current.isNotEmpty() && slot.start < currentEnd) {
                    current += slot
                    currentEnd = maxOf(currentEnd, slot.end)
                } else {
                    if (current.size > 1) result += ScheduleConflictGroup(day, current)
                    current = arrayListOf(slot)
                    currentEnd = slot.end
                }
            }
            if (current.size > 1) result += ScheduleConflictGroup(day, current)
        }
        return result
    }

    /** Directly overlapping partners per occurrence (chain members that don't touch are not partners). */
    fun partners(groups: List<ScheduleConflictGroup>): Map<String, List<ConflictPartner>> {
        val result = LinkedHashMap<String, MutableList<ConflictPartner>>()
        for (group in groups) for (a in group.slots) for (b in group.slots) {
            if (b.item.id != a.item.id && a.overlaps(b.start, b.end)) {
                result.getOrPut(a.item.id) { ArrayList() } +=
                    ConflictPartner(b.item, b.day, b.start, b.end, maxOf(a.start, b.start), minOf(a.end, b.end))
            }
        }
        return result
    }

    /** The truly overlapping minutes in a group, pairwise overlaps merged. */
    fun overlapSpans(group: ScheduleConflictGroup): List<MinuteSpan> {
        val slots = group.slots
        val spans = ArrayList<MinuteSpan>()
        for (i in slots.indices) for (j in i + 1 until slots.size) {
            val start = maxOf(slots[i].start, slots[j].start)
            val end = minOf(slots[i].end, slots[j].end)
            if (start < end) spans += MinuteSpan(start, end)
        }
        spans.sortWith(compareBy({ it.start }, { it.end }))
        val merged = ArrayList<MinuteSpan>()
        for (span in spans) {
            val last = merged.lastOrNull()
            if (last != null && span.start <= last.end) merged[merged.size - 1] = MinuteSpan(last.start, maxOf(last.end, span.end))
            else merged += span
        }
        return merged
    }

    /** Conflicts inside [from, to] for the timeline: past days and ended spans of today don't count. */
    fun timeline(items: List<OccurrenceItem>, from: LocalDate, to: LocalDate, today: LocalDate, now: Int): TimelineConflicts {
        val first = maxOf(from, today)
        if (first > to) return TimelineConflicts()
        val groups = groups(items, first, to, if (first == today) now else null)
        return TimelineConflicts(groups, partners(groups))
    }

    fun tooltipText(partners: List<ConflictPartner>): String? {
        val first = partners.firstOrNull() ?: return null
        if (partners.size > 1) return "与「${shortTitle(first.item)}」等 ${partners.size} 项时间冲突"
        return "与「${shortTitle(first.item)}」冲突 " + rangeText(first.overlapStart, first.overlapEnd)
    }

    /** Existing items overlapping [start, end) of one day. */
    fun overlapping(day: LocalDate, start: Int, end: Int, items: List<OccurrenceItem>, excluding: String? = null): List<ScheduleSlot> {
        val stop = maxOf(end, start + 1)
        return items.filter { it.id != excluding }
            .flatMap { slots(it, day, day) }
            .filter { it.overlaps(start, stop) }
            .sortedWith(compareBy({ it.start }, { it.item.id }))
    }

    fun message(title: String, day: LocalDate, start: Int, end: Int, others: List<ScheduleSlot>, today: LocalDate): String {
        val name = if (title.length > 16) title.take(15) + "…" else title.ifEmpty { "（无标题）" }
        val first = others.firstOrNull()?.let { shortTitle(it.item) } ?: ""
        val with = if (others.size > 1) "「$first」等 ${others.size} 项" else "「$first」"
        return "「$name」（${dayText(day, today)} ${rangeText(start, maxOf(end, start + 1))}）和${with}时间重叠"
    }

    /** Conflict groups from today over [HORIZON_DAYS] days; drawer badge and the 日程冲突 page share this. */
    fun upcoming(snapshot: DataSnapshot, today: LocalDate, nowMinutes: Int): List<ScheduleConflictGroup> {
        val end = today.plusDays(HORIZON_DAYS - 1)
        return groups(snapshot.items(OccurrenceQuery(start = today, end = end)), today, end, nowMinutes)
    }
}
