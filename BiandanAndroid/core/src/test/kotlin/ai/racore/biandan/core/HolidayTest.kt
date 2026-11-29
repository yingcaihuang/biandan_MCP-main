package ai.racore.biandan.core
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

/** Ported from Swift HolidayTests; the HTTP source is a fake, no network. */
class HolidayTest {
    @After fun reset() { ChinaMakeup.resetRemote() }
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)!!

    @Test fun builtin2027() {
        assertEquals(2027, ChinaMakeup.lastYear)
        assertEquals(d(2027, 12, 31), ChinaMakeup.coverageEnd)
        assertEquals(23, ChinaMakeup.builtinDays.count { it.year == 2027 })
        assertTrue(d(2027, 2, 14) in ChinaMakeup.days)
        assertTrue(d(2027, 6, 9) in ChinaMakeup.days)
        assertFalse(d(2027, 2, 6) in ChinaMakeup.days)
    }

    private val sample = """
        {"year": 2028, "papers": ["https://www.gov.cn/x.htm", "https://evil.example/y"],
         "days": [
           {"name": "元旦", "date": "2028-01-01", "isOffDay": true},
           {"name": "元旦", "date": "2028-01-02", "isOffDay": true},
           {"name": "春节", "date": "2028-01-29", "isOffDay": false},
           {"name": "春节", "date": "2028-01-31", "isOffDay": false}
         ]}""".trimIndent()

    @Test fun parseHolidayCN() {
        val cached = HolidayUpdater.parse(sample, 2028, 1L)
        assertEquals(listOf("2028-01-29"), cached.days)
        assertEquals(listOf("https://www.gov.cn/x.htm"), cached.papers)
        assertThrows(HolidayParseException::class.java) { HolidayUpdater.parse(sample, 2029, 1L) }
        assertThrows(HolidayParseException::class.java) { HolidayUpdater.parse("""{"year":2028,"days":[]}""", 2028, 1L) }
        assertThrows(HolidayParseException::class.java) { HolidayUpdater.parse("not json", 2028, 1L) }
        assertThrows(HolidayParseException::class.java) {
            HolidayUpdater.parse("""{"year":2028,"days":[{"date":"2029-01-01","isOffDay":true}]}""", 2028, 1L)
        }
    }

    @Test fun flipDaysMatchesBuiltin2026() {
        val off = listOf("2026-01-01", "2026-01-02", "2026-01-03", "2026-02-15", "2026-02-16", "2026-02-17", "2026-02-18",
            "2026-02-19", "2026-02-20", "2026-02-21", "2026-02-22", "2026-02-23", "2026-04-04", "2026-04-05",
            "2026-04-06", "2026-05-01", "2026-05-02", "2026-05-03", "2026-05-04", "2026-05-05", "2026-06-19",
            "2026-06-20", "2026-06-21", "2026-09-25", "2026-09-26", "2026-09-27", "2026-10-01", "2026-10-02",
            "2026-10-03", "2026-10-04", "2026-10-05", "2026-10-06", "2026-10-07")
        val work = listOf("2026-01-04", "2026-02-14", "2026-02-28", "2026-05-09", "2026-09-20", "2026-10-10")
        val entries = off.map { LocalDate.parse(it)!! to true } + work.map { LocalDate.parse(it)!! to false }
        assertEquals(ChinaMakeup.builtinDays.filter { it.year == 2026 }.toSet(), ChinaMakeup.flipDays(2026, entries))
    }

    @Test fun remoteYearsMustBeContiguous() {
        assertEquals(2027, ChinaMakeup.install(mapOf(2029 to setOf(d(2029, 1, 1)))))
        assertFalse(d(2029, 1, 1) in ChinaMakeup.days)
        assertEquals(2029, ChinaMakeup.install(mapOf(2028 to setOf(d(2028, 1, 29)))))
        assertTrue(d(2029, 1, 1) in ChinaMakeup.days)
        assertEquals(2029, ChinaMakeup.install(mapOf(2027 to setOf(d(2027, 3, 3)))))
        assertFalse(d(2027, 3, 3) in ChinaMakeup.days)
        ChinaMakeup.resetRemote()
        assertEquals(2027, ChinaMakeup.lastYear)
    }

    @Test fun workdaysAcrossSpringFestival2027() {
        val task = TaskDef(RawRecord(RecordKind.TASK, "t", 1, kotlinx.serialization.json.JsonObject(mapOf(
            "duration" to kotlinx.serialization.json.JsonPrimitive(1), "startTime" to kotlinx.serialization.json.JsonPrimitive("2027-02-01"),
            "endTime" to kotlinx.serialization.json.JsonPrimitive("2027-02-20"), "loopBaseNumber" to kotlinx.serialization.json.JsonPrimitive(1),
            "loopDate" to kotlinx.serialization.json.JsonPrimitive(""), "loopSet" to kotlinx.serialization.json.JsonPrimitive(LoopSet.WORKDAYS.rawValue),
            "loopUnit" to kotlinx.serialization.json.JsonPrimitive(0), "validStartTime" to kotlinx.serialization.json.JsonPrimitive("09:00:00"),
            "validEndTime" to kotlinx.serialization.json.JsonPrimitive("10:00:00")))))
        val withMakeup = Recurrence.windows(RecurrenceInput(task), chinaMakeup = true).map { it.start.iso }
        assertEquals(listOf("2027-02-01", "2027-02-02", "2027-02-03", "2027-02-04", "2027-02-14",
            "2027-02-15", "2027-02-16", "2027-02-17", "2027-02-18", "2027-02-19"), withMakeup)
        assertEquals(15, Recurrence.windows(RecurrenceInput(task), chinaMakeup = false).size)
    }

    private class FakeSource(val years: Map<Int, String?>, val fail: Boolean = false) : HolidaySource {
        val asked = ArrayList<Int>()
        override fun fetch(year: Int): String? { asked += year; if (fail) throw java.io.IOException("offline"); return years[year] }
    }
    private fun yearJson(year: Int) = """{"year":$year,"days":[{"date":"$year-01-01","isOffDay":true},{"date":"$year-02-04","isOffDay":false}]}"""

    @Test fun updaterFillsUpToNextYearAndSaves() {
        val saved = ArrayList<CachedHolidayYear>()
        val source = FakeSource(mapOf(2028 to yearJson(2028), 2029 to yearJson(2029), 2030 to yearJson(2030)))
        val out = HolidayUpdater.checkForUpdates(source, currentYear = 2028, nowMillis = 5L) { saved += it }
        assertEquals(HolidayOutcome.Updated(2029, listOf(2028, 2029)), out)
        assertEquals(listOf(2028, 2029), source.asked)
        assertEquals(listOf(2028, 2029), saved.map { it.year })
        assertEquals(2029, ChinaMakeup.lastYear)
        // Already covered: no more requests.
        assertEquals(HolidayOutcome.UpToDate(2029), HolidayUpdater.checkForUpdates(source, 2028, 6L))
        assertEquals(2, source.asked.size)
    }

    @Test fun updaterStopsOnNotPublishedAndReportsFailures() {
        assertEquals(HolidayOutcome.NotPublished(2028), HolidayUpdater.checkForUpdates(FakeSource(emptyMap()), 2027, 1L))
        assertEquals(2027, ChinaMakeup.lastYear)
        val partial = FakeSource(mapOf(2028 to yearJson(2028)))
        assertEquals(HolidayOutcome.Updated(2028, listOf(2028)), HolidayUpdater.checkForUpdates(partial, 2028, 1L))
        ChinaMakeup.resetRemote()
        assertTrue(HolidayUpdater.checkForUpdates(FakeSource(emptyMap(), fail = true), 2027, 1L) is HolidayOutcome.Failed)
        assertTrue(HolidayUpdater.checkForUpdates(FakeSource(mapOf(2028 to "garbage")), 2027, 1L) is HolidayOutcome.Failed)
        assertEquals(2027, ChinaMakeup.lastYear)
    }

    @Test fun cacheInstall() {
        val cached = CachedHolidayYear(2028, listOf("2028-01-29"), emptyList(), 0L)
        assertEquals(2028, HolidayUpdater.install(listOf(cached)))
        assertTrue(d(2028, 1, 29) in ChinaMakeup.days)
        assertEquals("https://raw.githubusercontent.com/NateScarlet/holiday-cn/master/2028.json", HolidayUpdater.sourceUrl(2028))
    }
}
