package ai.racore.biandan.core

/** Swift: Core/LunarCalendar.swift. Year bit table 1900–2100 (same as native chineseCalendar.ets / Python LUNAR_YEARS). */
object LunarCalendar {
    class Month(val year: Int, val month: Int, val isLeap: Boolean, val first: LocalDate, val days: Int)
    class LunarDay(val year: Int, val month: Int, val day: Int, val isLeap: Boolean)

    /** All lunar months in time order; a leap month shares its month number (as Python lunar_months). */
    val months: List<Month> by lazy {
        val result = ArrayList<Month>()
        var first = LocalDate.of(1900, 1, 31)!!
        for ((offset, bits) in yearBits.withIndex()) {
            val year = 1900 + offset
            val leap = bits and 15
            for (month in 1..12) {
                val days = 29 + if (bits and (0x10000 shr month) != 0) 1 else 0
                result += Month(year, month, false, first, days)
                first = first.plusDays(days)
                if (month == leap) {
                    val leapDays = 29 + if (bits and 0x10000 != 0) 1 else 0
                    result += Month(year, month, true, first, leapDays)
                    first = first.plusDays(leapDays)
                }
            }
        }
        result
    }

    private fun monthIndex(date: LocalDate): Int? {
        var low = 0
        var high = months.size - 1
        var found: Int? = null
        while (low <= high) {
            val mid = (low + high) / 2
            if (months[mid].first <= date) { found = mid; low = mid + 1 } else high = mid - 1
        }
        return found
    }

    fun lunarDay(date: LocalDate): LunarDay? {
        val index = monthIndex(date) ?: return null
        val month = months[index]
        val day = month.first.daysTo(date) + 1
        if (day > month.days) return null
        return LunarDay(month.year, month.month, day, month.isLeap)
    }

    /** Lunar-month / lunar-year recurrence dates (Python lunar_dates). */
    fun recurrenceDates(start: LocalDate, end: LocalDate, unit: LoopUnitKind, interval: Int, selected: Set<String>): List<LocalDate> {
        val anchorIndex = monthIndex(start) ?: throw RecurrenceError("日期超出农历数据范围。")
        val anchorYear = months[anchorIndex].year
        val anchor = anchorYear * 12 + months[anchorIndex].month
        val monthDays = ArrayList<Int>()
        if (unit == LoopUnitKind.LUNAR_MONTH) {
            for (value in selected) monthDays += value.toIntOrNull() ?: throw RecurrenceError("无效的农历日号 $value。")
        }
        val out = ArrayList<LocalDate>()
        for (entry in months) {
            if (entry.first > end) break
            val offset = entry.year * 12 + entry.month - anchor
            if (offset < 0) continue
            if (unit == LoopUnitKind.LUNAR_MONTH && offset % interval == 0) {
                for (day in monthDays) if (day <= entry.days) out += entry.first.plusDays(day - 1)
            }
            if (unit == LoopUnitKind.LUNAR_YEAR && (entry.year - anchorYear) % interval == 0) {
                for (day in 1..entry.days) if ("%02d-%02d".format(entry.month, day) in selected) out += entry.first.plusDays(day - 1)
            }
        }
        return out
    }

    val stems = "甲乙丙丁戊己庚辛壬癸".map { it.toString() }
    val branches = "子丑寅卯辰巳午未申酉戌亥".map { it.toString() }
    val monthNames = listOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")

    fun ganzhi(year: Int) = stems[floorMod(year - 4, 10)] + branches[floorMod(year - 4, 12)]
    fun monthName(month: Int, leap: Boolean = false) = (if (leap) "闰" else "") + (if (month in 1..12) monthNames[month - 1] else "?") + "月"

    fun dayName(day: Int): String {
        val digits = listOf("", "一", "二", "三", "四", "五", "六", "七", "八", "九")
        return when (day) {
            in 1..10 -> if (day == 10) "初十" else "初" + digits[day]
            in 11..19 -> "十" + digits[day - 10]
            20 -> "二十"
            in 21..29 -> "廿" + digits[day - 20]
            30 -> "三十"
            else -> "$day"
        }
    }

    /** e.g. 丙午十月十二. */
    fun headerText(date: LocalDate): String {
        val lunar = lunarDay(date) ?: return ""
        return ganzhi(lunar.year) + monthName(lunar.month, lunar.isLeap) + dayName(lunar.day)
    }

    private val yearBits: List<Int> = listOf(
        0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2,
        0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977,
        0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970,
        0x06566, 0x0d4a0, 0x0ea50, 0x06e95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
        0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557,
        0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0,
        0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0,
        0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6,
        0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570,
        0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x05ac0, 0x0ab60, 0x096d5, 0x092e0,
        0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5,
        0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
        0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530,
        0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45,
        0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0,
        0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0,
        0x0a2e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4,
        0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0,
        0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d160,
        0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a2d0, 0x0d150, 0x0f252,
        0x0d520,
    )
}

/**
 * China statutory-holiday makeup days (2024–2027, built in). A listed day flips "is rest day":
 * weekday off, or weekend workday. Swift also supports remote-supplemented years (HolidayUpdater); not ported yet.
 */
object ChinaMakeup {
    const val FIRST_YEAR = 2024
    const val LAST_YEAR = 2027
    val coverageStart: LocalDate = LocalDate.of(FIRST_YEAR, 1, 1)!!
    val coverageEnd: LocalDate = LocalDate.of(LAST_YEAR, 12, 31)!!
    val days: Set<LocalDate> by lazy { raw.map { (y, m, d) -> LocalDate.of(y, m, d)!! }.toSet() }

    private val raw: List<Triple<Int, Int, Int>> = listOf(
        Triple(2024, 1, 1), Triple(2024, 2, 4), Triple(2024, 2, 12),
        Triple(2024, 2, 13), Triple(2024, 2, 14), Triple(2024, 2, 15),
        Triple(2024, 2, 16), Triple(2024, 2, 18), Triple(2024, 4, 4),
        Triple(2024, 4, 5), Triple(2024, 4, 7), Triple(2024, 4, 28),
        Triple(2024, 5, 1), Triple(2024, 5, 2), Triple(2024, 5, 3),
        Triple(2024, 5, 11), Triple(2024, 6, 10), Triple(2024, 9, 14),
        Triple(2024, 9, 16), Triple(2024, 9, 17), Triple(2024, 9, 29),
        Triple(2024, 10, 1), Triple(2024, 10, 2), Triple(2024, 10, 3),
        Triple(2024, 10, 4), Triple(2024, 10, 7), Triple(2024, 10, 12),
        Triple(2025, 1, 1), Triple(2025, 1, 26), Triple(2025, 1, 28),
        Triple(2025, 1, 29), Triple(2025, 1, 30), Triple(2025, 1, 31),
        Triple(2025, 2, 3), Triple(2025, 2, 4), Triple(2025, 2, 8),
        Triple(2025, 4, 4), Triple(2025, 4, 27), Triple(2025, 5, 1),
        Triple(2025, 5, 2), Triple(2025, 5, 5), Triple(2025, 6, 2),
        Triple(2025, 9, 28), Triple(2025, 10, 1), Triple(2025, 10, 2),
        Triple(2025, 10, 3), Triple(2025, 10, 6), Triple(2025, 10, 7),
        Triple(2025, 10, 8), Triple(2025, 10, 11), Triple(2026, 1, 1),
        Triple(2026, 1, 2), Triple(2026, 1, 4), Triple(2026, 2, 14),
        Triple(2026, 2, 16), Triple(2026, 2, 17), Triple(2026, 2, 18),
        Triple(2026, 2, 19), Triple(2026, 2, 20), Triple(2026, 2, 23),
        Triple(2026, 2, 28), Triple(2026, 4, 6), Triple(2026, 5, 1),
        Triple(2026, 5, 4), Triple(2026, 5, 5), Triple(2026, 5, 9),
        Triple(2026, 6, 19), Triple(2026, 9, 20), Triple(2026, 9, 25),
        Triple(2026, 10, 1), Triple(2026, 10, 2), Triple(2026, 10, 5),
        Triple(2026, 10, 6), Triple(2026, 10, 7), Triple(2026, 10, 10),
        Triple(2027, 1, 1), Triple(2027, 1, 31), Triple(2027, 2, 5),
        Triple(2027, 2, 8), Triple(2027, 2, 9), Triple(2027, 2, 10),
        Triple(2027, 2, 11), Triple(2027, 2, 12), Triple(2027, 2, 14),
        Triple(2027, 4, 5), Triple(2027, 5, 3), Triple(2027, 5, 4),
        Triple(2027, 5, 5), Triple(2027, 5, 8), Triple(2027, 6, 9),
        Triple(2027, 9, 15), Triple(2027, 9, 26), Triple(2027, 10, 1),
        Triple(2027, 10, 4), Triple(2027, 10, 5), Triple(2027, 10, 6),
        Triple(2027, 10, 7), Triple(2027, 10, 9)
    )
}
