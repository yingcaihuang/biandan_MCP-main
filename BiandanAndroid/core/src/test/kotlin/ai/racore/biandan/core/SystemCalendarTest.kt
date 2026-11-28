package ai.racore.biandan.core

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class SystemCalendarTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 3, 10)!!
    private fun ms(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0, z: ZoneId = zone) = ZonedDateTime.of(y, m, d, h, min, 0, 0, z).toInstant().toEpochMilli()
    private fun row(id: String, begin: Long, end: Long, allDay: Boolean = false, cancelled: Boolean = false, title: String = "t") = SystemInstance(id, title, "", "", begin, end, allDay, cancelled)

    @Test fun timedInstanceBecomesAOneOffEventKeyedByDay() {
        val e = SystemCalendarMapper.map(listOf(row("7", ms(2026, 3, 12, 9), ms(2026, 3, 12, 10, 30))), today, zone).single()
        assertEquals("7#2026-03-12", e.key)
        assertEquals("09:00", e.startTime!!.shortText); assertEquals("10:30", e.endTime!!.shortText)
        assertNull(e.repeatRule)
    }

    @Test fun missingOrNotLaterEndDefaultsToThirtyMinutes() {
        val e = SystemCalendarMapper.map(listOf(row("7", ms(2026, 3, 12, 9), ms(2026, 3, 12, 9))), today, zone).single()
        assertEquals("09:30", e.endTime!!.shortText)
    }

    @Test fun allDayUsesUtcMidnightsAndExclusiveEnd() {
        val begin = ms(2026, 3, 12, z = ZoneOffset.UTC); val end = ms(2026, 3, 14, z = ZoneOffset.UTC)
        val e = SystemCalendarMapper.map(listOf(row("a", begin, end, allDay = true)), today, zone).single()
        assertTrue(e.isAllDay)
        assertEquals("2026-03-12", e.startDate.iso); assertEquals("2026-03-13", e.endDate.iso)
        val one = SystemCalendarMapper.map(listOf(row("b", begin, begin, allDay = true)), today, zone).single()
        assertEquals(one.startDate, one.endDate)
    }

    @Test fun repeatedEventsGetOneEventPerDayAndOutOfWindowIsDropped() {
        val rows = listOf(row("r", ms(2026, 3, 11, 8), ms(2026, 3, 11, 9)), row("r", ms(2026, 3, 18, 8), ms(2026, 3, 18, 9)), row("old", ms(2025, 1, 1, 8), ms(2025, 1, 1, 9)), row("", ms(2026, 3, 11), ms(2026, 3, 11)))
        assertEquals(listOf("r#2026-03-11", "r#2026-03-18"), SystemCalendarMapper.map(rows, today, zone).map { it.key })
    }

    @Test fun cancelledFlagIsKeptAndCapIsApplied() {
        assertTrue(SystemCalendarMapper.map(listOf(row("c", ms(2026, 3, 12, 9), ms(2026, 3, 12, 10), cancelled = true)), today, zone).single().cancelled)
        val many = (0 until 600).map { row("e$it", ms(2026, 3, 12, 9), ms(2026, 3, 12, 10)) }
        assertEquals(SystemCalendarMapper.LIMIT, SystemCalendarMapper.map(many, today, zone).size)
    }
}
