package ai.racore.biandan.core

/** Swift: Core/LocalDate.swift. Calendar-free date arithmetic on day numbers. */
fun floorMod(value: Int, divisor: Int): Int = Math.floorMod(value, divisor)
fun floorDiv(value: Int, divisor: Int): Int = Math.floorDiv(value, divisor)

class LocalDate private constructor(val year: Int, val month: Int, val day: Int) : Comparable<LocalDate> {
    companion object {
        val weekdayNames = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")
        val weekdayShortNames = listOf("日", "一", "二", "三", "四", "五", "六")
        val minSupported = LocalDate(1900, 1, 31)
        val maxSupported = LocalDate(2100, 12, 31)
        val undatedStart = LocalDate(1970, 1, 1)

        fun of(year: Int, month: Int, day: Int): LocalDate? {
            if (month !in 1..12 || day < 1 || day > daysIn(year, month)) return null
            return LocalDate(year, month, day)
        }

        /** Strict `YYYY-MM-DD` only. */
        fun parse(iso: String?): LocalDate? {
            if (iso == null || iso.length != 10) return null
            val parts = iso.split("-")
            if (parts.size != 3 || parts[0].length != 4 || parts[1].length != 2 || parts[2].length != 2) return null
            if (!parts.all { p -> p.all { it in '0'..'9' } }) return null
            return of(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
        }

        fun fromEpochDays(daysSinceEpoch: Int): LocalDate {
            val z = daysSinceEpoch + 719_468
            val era = (if (z >= 0) z else z - 146_096) / 146_097
            val doe = z - era * 146_097
            val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
            val y = yoe + era * 400
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = doy - (153 * mp + 2) / 5 + 1
            val m = if (mp < 10) mp + 3 else mp - 9
            return LocalDate(y + if (m <= 2) 1 else 0, m, d)
        }

        fun isLeap(year: Int) = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0

        fun daysIn(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeap(year)) 29 else 28
            else -> 0
        }
    }

    val daysSinceEpoch: Int
        get() {
            val y = if (month <= 2) year - 1 else year
            val era = (if (y >= 0) y else y - 399) / 400
            val yoe = y - era * 400
            val doy = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146_097 + doe - 719_468
        }

    fun plusDays(days: Int): LocalDate = fromEpochDays(daysSinceEpoch + days)

    fun plusMonths(months: Int): LocalDate {
        val index = year * 12 + (month - 1) + months
        val newYear = floorDiv(index, 12)
        val newMonth = floorMod(index, 12) + 1
        return LocalDate(newYear, newMonth, minOf(day, daysIn(newYear, newMonth)))
    }

    fun daysTo(other: LocalDate): Int = other.daysSinceEpoch - daysSinceEpoch

    /** 0 = Sunday … 6 = Saturday. */
    val weekday: Int get() = floorMod(daysSinceEpoch + 4, 7)

    /** Python `date.weekday()`: 0 = Monday … 6 = Sunday. */
    val pythonWeekday: Int get() = floorMod(weekday + 6, 7)

    val firstOfMonth: LocalDate get() = LocalDate(year, month, 1)
    val lastOfMonth: LocalDate get() = LocalDate(year, month, daysIn(year, month))
    val iso: String get() = "%04d-%02d-%02d".format(year, month, day)
    val shortTitle: String get() = "${month}月${day}日 ${weekdayNames[weekday]}"

    override fun compareTo(other: LocalDate): Int =
        compareValuesBy(this, other, { it.year }, { it.month }, { it.day })

    override fun equals(other: Any?) = other is LocalDate && year == other.year && month == other.month && day == other.day
    override fun hashCode() = (year * 31 + month) * 31 + day
    override fun toString() = iso
}

/** Swift LocalTime: `HH:mm:ss` clock value. */
class LocalTime private constructor(val hour: Int, val minute: Int, val second: Int) : Comparable<LocalTime> {
    companion object {
        val startOfDay = LocalTime(0, 0, 0)
        val endOfDay = LocalTime(23, 59, 59)

        fun of(hour: Int, minute: Int, second: Int = 0): LocalTime? {
            if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
            return LocalTime(hour, minute, second)
        }

        /** Accepts `HH:mm` or `HH:mm:ss`. */
        fun parse(text: String?): LocalTime? {
            if (text == null) return null
            val parts = text.split(":")
            if (parts.size !in 2..3 || !parts.all { it.length == 2 && it.all(Char::isDigit) }) return null
            return of(parts[0].toInt(), parts[1].toInt(), if (parts.size == 3) parts[2].toInt() else 0)
        }
    }

    val text: String get() = "%02d:%02d:%02d".format(hour, minute, second)
    val shortText: String get() = "%02d:%02d".format(hour, minute)

    override fun compareTo(other: LocalTime): Int =
        compareValuesBy(this, other, { it.hour }, { it.minute }, { it.second })

    override fun equals(other: Any?) = other is LocalTime && hour == other.hour && minute == other.minute && second == other.second
    override fun hashCode() = (hour * 60 + minute) * 60 + second
    override fun toString() = text
}
