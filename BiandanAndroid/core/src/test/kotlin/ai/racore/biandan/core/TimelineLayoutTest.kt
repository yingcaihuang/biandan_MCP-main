package ai.racore.biandan.core
import ai.racore.biandan.core.TestRecords.items
import ai.racore.biandan.core.TestRecords.rows
import org.junit.Assert.*
import org.junit.Test

/** Ported from Swift TimelineLayoutTests / DayAgendaLayoutTests / IOSCalendarAggregate (today = 2026-11-21). */
class TimelineLayoutTest {
    private val today = LocalDate.of(2026, 11, 21)!!
    private fun sampleFixed(): List<OccurrenceItem> {
        val r = listOf(
            rows("1", "2026-11-21", "09:00:00", "10:30:00", done = true),
            rows("2", "2026-11-21", "09:10:00", "09:10:00"),
            rows("3", "2026-11-21", "09:20:00", "09:20:00", important = true),
            rows("4", "2026-11-21", "00:00:00", "23:59:00"),
            rows("5", "2026-11-20", "20:00:00", "08:00:00", endDay = "2026-11-21"),
            rows("6", "2026-11-24", "10:00:00", "10:00:00"),
            rows("7", "2026-11-24", "00:00:00", "23:59:00"),
            rows("8", "2026-11-27", "10:30:00", "10:30:00"),
            rows("9", "2026-11-18", "00:00:00", "23:59:00"),
        )
        return items(r)
    }

    @Test fun dayLayout() {
        val (timed, allDay) = TimelineLayout.day(sampleFixed(), today)
        assertEquals(listOf("4"), allDay.map { it.id })
        val marks = timed.associateBy { it.id }
        assertEquals(setOf("1", "2", "3", "5"), marks.keys)
        val overnight = marks.getValue("5")
        assertEquals(0.0, overnight.start, 1e-9)
        assertEquals(8.0 / 24, overnight.end, 1e-4)
        assertEquals(9.0 / 24, marks.getValue("1").start, 1e-4)
        assertEquals(setOf(0, 1, 2), listOf("1", "2", "3").map { marks.getValue(it).lane }.toSet())
        assertEquals(0, overnight.lane)
    }

    @Test fun allDayReminderIsMarked() {
        val (timed, allDay) = TimelineLayout.day(items(listOf(
            rows("r", "2026-11-21", "00:00:00", "23:59:00", remind = "19:30:00"),
            rows("a", "2026-11-21", "00:00:00", "23:59:00"))), today)
        assertEquals(listOf("a"), allDay.map { it.id })
        val mark = timed.single()
        assertEquals("r", mark.id)
        assertTrue(mark.isReminder)
        assertEquals(19.5 / 24, mark.start, 1e-4)
        assertEquals(mark.start, mark.end, 0.0)
    }

    @Test fun laneLimit() {
        val r = (0 until 5).map { rows("$it", "2026-11-21", "12:%02d:00".format(it), "12:%02d:00".format(it)) }
        val marks = TimelineLayout.day(items(r), today).first
        assertEquals(5, marks.size)
        assertTrue(marks.all { it.lane < TimelineLayout.MAX_LANES })
    }

    @Test fun rangeGroupsAndTicks() {
        val (ws, we) = ProgressRange.NEXT7.bounds(today)
        val groups = TimelineLayout.range(sampleFixed(), ws, we)
        assertEquals(listOf(0, 3, 6), groups.map { it.index })
        assertEquals(5, groups[0].items.size)
        assertEquals(listOf("6", "7"), groups[1].items.map { it.id }.sorted())
        assertEquals((0 until 7).toList(), TimelineLayout.rangeTicks(ws, we))
        val (ms, me) = ProgressRange.MONTH.bounds(today)
        assertEquals(LocalDate.of(2026, 11, 1), ms)
        assertEquals(LocalDate.of(2026, 11, 30), me)
        // Swift test uses a 30-day month range from today; here the month is 11-01..11-30 (30 days).
        assertEquals(listOf(0, 4, 9, 14, 19, 24, 29), TimelineLayout.rangeTicks(ms, me))
        assertEquals(LocalDate.of(2026, 11, 18), TimelineLayout.range(sampleFixed(), ms, me).first().day)
    }

    @Test fun rangeBoundsForToday() {
        assertEquals(today to today, ProgressRange.TODAY.bounds(today))
        assertEquals(today to LocalDate.of(2026, 11, 27), ProgressRange.NEXT7.bounds(today))
        assertEquals(listOf("今天", "近 7 天", "本月"), ProgressRange.values().map { it.title })
    }

    @Test fun bubbleRowAndPrefs() {
        val item = sampleFixed().first { it.id == "9" }
        val row = TimelineBubble.row(item, today, "11月18日 周三")
        assertTrue(row.overdue)
        assertEquals("任务9", row.title)
        assertEquals("11月18日 周三 · 待完成 · 逾期", row.detail)
        assertFalse(TimelinePrefs.defaultExpanded(compact = true))
        assertTrue(TimelinePrefs.defaultExpanded(compact = false))
        assertEquals("biandan.ios.timeline.calendar", TimelinePrefs.Page.CALENDAR.key)
    }

    // ---- DayAgendaLayout ----
    @Test fun overlappingSideBySide() {
        val r = DayAgendaLayout.columns(listOf(780 to 900, 870 to 930, 960 to 1005))
        assertEquals(listOf(0, 1, 0), r.map { it.column })
        assertEquals(listOf(2, 2, 1), r.map { it.columns })
    }

    @Test fun freedColumnIsReused() {
        val r = DayAgendaLayout.columns(listOf(600 to 720, 600 to 630, 660 to 690))
        assertEquals(listOf(0, 1, 1), r.map { it.column })
        assertEquals(listOf(2, 2, 2), r.map { it.columns })
    }

    @Test fun shortBlocksStillOverlap() {
        assertEquals(listOf(2, 2), DayAgendaLayout.columns(listOf(600 to 600, 615 to 630)).map { it.columns })
    }

    @Test fun hourRange() {
        assertEquals(8 until 18, DayAgendaLayout.hourRange(emptyList(), null))
        assertEquals(8 until 19, DayAgendaLayout.hourRange(listOf(780 to 900, 1050 to 1110), null))
        assertEquals(8 until 20, DayAgendaLayout.hourRange(listOf(780 to 900), 1153))
        assertEquals(7 until 18, DayAgendaLayout.hourRange(listOf(420 to 450), null))
        assertEquals(8 until 24, DayAgendaLayout.hourRange(listOf(1260 to 1440), null))
    }

    @Test fun metrics() {
        val hours = 8 until 18
        assertEquals(DayAgendaMetrics.INSET, DayAgendaMetrics.y(480, hours), 1e-3f)
        assertEquals(DayAgendaMetrics.INSET + 67.5f, DayAgendaMetrics.y(570, hours), 1e-3f)
        assertEquals(10 * 45 + DayAgendaMetrics.INSET * 2, DayAgendaMetrics.height(hours), 1e-3f)
        val split = DayAgendaMetrics.horizontal(1, 2, 120f, cascade = false)
        val cascade = DayAgendaMetrics.horizontal(1, 2, 120f, cascade = true)
        assertTrue(split.second < 60)
        assertTrue(cascade.second > 100)
        assertEquals(16f, cascade.first, 1e-3f)
        assertEquals(113f, DayAgendaMetrics.horizontal(0, 1, 120f, cascade = true).second, 1e-3f)
    }

    @Test fun minutesAndLayout() {
        assertEquals(810, DayAgendaLayout.minutes(LocalTime.of(13, 30)!!))
        assertEquals(1440, DayAgendaLayout.minutes(LocalTime.of(23, 59)!!))
        val (blocks, allDay) = DayAgendaLayout.layout(sampleFixed().filter { it.occurrence.overlaps(today, today) }, today)
        assertEquals(listOf("4"), allDay.map { it.id })
        val night = blocks.first { it.id == "5" }
        assertTrue(night.continuesBefore); assertFalse(night.continuesAfter)
        assertEquals(0, night.start); assertEquals(480, night.end)
        assertEquals(DayAgendaLayout.displayEnd(night.start, night.end), night.displayEnd)
        assertEquals(blocks.map { it.start }, blocks.map { it.start }.sorted())
    }

    // ---- CalendarAggregate ----
    @Test fun calendarAggregate() {
        val its = sampleFixed()
        val idx = CalendarAggregate.index(its, LocalDate.of(2026, 11, 20)!!, LocalDate.of(2026, 11, 22)!!)
        assertEquals(setOf("5"), idx.getValue(LocalDate.of(2026, 11, 20)!!).map { it.id }.toSet())
        val ordered = CalendarAggregate.ordered(idx.getValue(today))
        assertEquals("1", ordered.last().id) // completed goes last
        val (shown, more) = CalendarAggregate.split(idx.getValue(today), 2)
        assertEquals(2, shown.size); assertEquals(idx.getValue(today).size - 2, more)
        assertEquals(listOf(0, 1, 2, 2, 3), listOf(0, 1, 2, 3, 9).map { CalendarAggregate.heat(it) })
        assertEquals(3, CalendarAggregate.titleLimit(100f, false))
        assertEquals(5, CalendarAggregate.titleLimit(105f, true))
        assertEquals(0, CalendarAggregate.titleLimit(20f, true))
        assertTrue(CalendarAggregate.index(its, today, today.plusDays(-1)).isEmpty())
    }
}
