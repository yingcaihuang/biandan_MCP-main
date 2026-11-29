package ai.racore.biandan.core

/** Swift: iOS/IOSHelpers.swift SolarTerm. 24 solar terms by the 寿星 formula (21st century; checked against 2024–2027). */
object SolarTerms {
    private class Term(val name: String, val month: Int, val c: Double)
    private val terms = listOf(
        Term("小寒", 1, 5.4055), Term("大寒", 1, 20.12), Term("立春", 2, 3.87), Term("雨水", 2, 18.73),
        Term("惊蛰", 3, 5.63), Term("春分", 3, 20.646), Term("清明", 4, 4.81), Term("谷雨", 4, 20.1),
        Term("立夏", 5, 5.52), Term("小满", 5, 21.04), Term("芒种", 6, 5.678), Term("夏至", 6, 21.37),
        Term("小暑", 7, 7.108), Term("大暑", 7, 22.83), Term("立秋", 8, 7.5), Term("处暑", 8, 23.13),
        Term("白露", 9, 7.646), Term("秋分", 9, 23.042), Term("寒露", 10, 8.318), Term("霜降", 10, 23.438),
        Term("立冬", 11, 7.438), Term("小雪", 11, 22.36), Term("大雪", 12, 7.18), Term("冬至", 12, 21.94),
    )

    /** The two solar terms of a month with their day numbers. */
    fun days(year: Int, month: Int): List<Pair<String, Int>> {
        val y = year % 100
        return terms.filter { it.month == month }.map { term ->
            // 小寒, 大寒, 立春, 雨水 use the previous year's leap count.
            val leaps = if (month <= 2) (y - 1) / 4 else y / 4
            var day = (y * 0.2422 + term.c).toInt() - leaps
            // Known exception of the formula: 2026 雨水 is Feb 18.
            if (year == 2026 && term.name == "雨水") day -= 1
            term.name to day
        }
    }

    /** Name when [date] is a solar term day; only meaningful for 2001–2100. */
    fun name(date: LocalDate): String? {
        if (date.year !in 2001..2100) return null
        return days(date.year, date.month).firstOrNull { it.second == date.day }?.first
    }

    /** All 24 terms of a year in date order. */
    fun year(year: Int): List<Pair<LocalDate, String>> =
        (1..12).flatMap { m -> days(year, m).mapNotNull { (n, d) -> LocalDate.of(year, m, d)?.let { it to n } } }
}
