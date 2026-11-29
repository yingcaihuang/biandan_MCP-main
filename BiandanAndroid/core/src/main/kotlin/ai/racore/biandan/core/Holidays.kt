package ai.racore.biandan.core

/**
 * Swift: Core/LunarCalendar.swift ChinaMakeup. China statutory-holiday makeup days: a listed day flips "is rest day"
 * (weekday off, or weekend workday). 2024–2027 are built in (2024–2026 from holidayChecker.ets; 2027 per 国办发明电〔2026〕10号).
 * Later years come from [HolidayUpdater] and only count when contiguous with the built-in last year.
 */
object ChinaMakeup {
    const val FIRST_YEAR = 2024
    const val BUILTIN_LAST_YEAR = 2027
    val coverageStart: LocalDate = LocalDate.of(FIRST_YEAR, 1, 1)!!
    val coverageEnd: LocalDate get() = LocalDate.of(lastYear, 12, 31)!!

    /** Flip days shipped in the app. */
    val builtinDays: Set<LocalDate> by lazy { raw.map { (y, m, d) -> LocalDate.of(y, m, d)!! }.toSet() }

    private val lock = Any()
    private val remote = HashMap<Int, Set<LocalDate>>()
    private var current: Pair<Set<LocalDate>, Int>? = null

    /** Last covered year (built in + remote). */
    val lastYear: Int get() = snapshot().second
    val days: Set<LocalDate> get() = snapshot().first

    private fun snapshot(): Pair<Set<LocalDate>, Int> = synchronized(lock) { current ?: rebuild() }

    /** Installs remote years (only years after the built-in range); returns the new last covered year. */
    fun install(years: Map<Int, Set<LocalDate>>): Int = synchronized(lock) {
        for ((year, dates) in years) if (year > BUILTIN_LAST_YEAR) remote[year] = dates.filter { it.year == year }.toSet()
        rebuild().second
    }

    /** Drops remote years (tests). */
    fun resetRemote() = synchronized(lock) { remote.clear(); current = null }

    private fun rebuild(): Pair<Set<LocalDate>, Int> {
        val days = HashSet(builtinDays)
        var last = BUILTIN_LAST_YEAR
        while (true) { days += remote[last + 1] ?: break; last++ }
        return (days as Set<LocalDate> to last).also { current = it }
    }

    /** Flip days from an official schedule: off on a weekday, or work on a weekend. */
    fun flipDays(year: Int, entries: List<Pair<LocalDate, Boolean>>): Set<LocalDate> =
        entries.filter { (date, isOff) -> date.year == year && (if (isOff) date.pythonWeekday < 5 else date.pythonWeekday >= 5) }
            .map { it.first }.toSet()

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
