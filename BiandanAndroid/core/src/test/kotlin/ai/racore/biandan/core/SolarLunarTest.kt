package ai.racore.biandan.core
import org.junit.Assert.*
import org.junit.Test

/** Solar terms ported from Swift IOSHelpersTests.testSolarTerms; lunar festival/label cases use known calendar dates. */
class SolarLunarTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)!!

    @Test fun solarTerms() {
        assertEquals("小雪", SolarTerms.name(d(2026, 11, 22)))
        assertEquals("冬至", SolarTerms.name(d(2026, 12, 22)))
        assertEquals("立冬", SolarTerms.name(d(2026, 11, 7)))
        assertEquals("立春", SolarTerms.name(d(2026, 2, 4)))
        assertEquals("雨水", SolarTerms.name(d(2026, 2, 18)))
        assertEquals("春分", SolarTerms.name(d(2026, 3, 20)))
        assertEquals("秋分", SolarTerms.name(d(2026, 9, 23)))
        assertEquals("立春", SolarTerms.name(d(2025, 2, 3)))
        assertEquals("冬至", SolarTerms.name(d(2024, 12, 21)))
        assertEquals("冬至", SolarTerms.name(d(2027, 12, 22)))
        assertNull(SolarTerms.name(d(2026, 11, 23)))
        assertNull(SolarTerms.name(d(1999, 11, 22)))
        for (year in 2024..2027) assertEquals(24, (1..12).sumOf { SolarTerms.days(year, it).size })
        val y = SolarTerms.year(2026)
        assertEquals(24, y.size)
        assertEquals(y.map { it.first }, y.map { it.first }.sorted())
    }

    @Test fun lunarHeaderAndText() {
        assertEquals("丙午十月十三", LunarCalendar.headerText(d(2026, 11, 21)))
        // 11-22 is 小雪: the term wins over the lunar day name.
        assertEquals("小雪", LunarCalendar.lunarText(d(2026, 11, 22)))
        // The 1st of a lunar month shows the month name: 2026-11-09 is 十月初一.
        assertEquals("十月", LunarCalendar.lunarText(d(2026, 11, 9)))
        assertEquals("", LunarCalendar.lunarText(d(1899, 1, 1)))
    }

    @Test fun festivals() {
        assertEquals("春节", LunarCalendar.festival(d(2026, 2, 17)))
        assertEquals("除夕", LunarCalendar.festival(d(2026, 2, 16)))
        assertEquals("除夕", LunarCalendar.festival(d(2025, 1, 28)))
        assertEquals("元宵", LunarCalendar.festival(d(2026, 3, 3)))
        assertEquals("端午", LunarCalendar.festival(d(2026, 6, 19)))
        assertEquals("中秋", LunarCalendar.festival(d(2026, 9, 25)))
        assertEquals("重阳", LunarCalendar.festival(d(2026, 10, 18)))
        assertEquals("元旦", LunarCalendar.festival(d(2026, 1, 1)))
        assertEquals("劳动节", LunarCalendar.festival(d(2026, 5, 1)))
        assertEquals("国庆节", LunarCalendar.festival(d(2026, 10, 1)))
        assertNull(LunarCalendar.festival(d(2026, 11, 21)))
    }

    @Test fun cellLabelPriority() {
        assertEquals("春节", LunarCalendar.cellLabel(d(2026, 2, 17)))      // festival
        assertEquals("小雪", LunarCalendar.cellLabel(d(2026, 11, 22)))     // term
        assertEquals("十月", LunarCalendar.cellLabel(d(2026, 11, 9)))     // 1st of lunar month
        assertEquals(LunarCalendar.dayName(13), LunarCalendar.cellLabel(d(2026, 11, 21)))
    }
}
