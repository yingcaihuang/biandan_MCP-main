package ai.racore.biandan.core

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

/** Ported from the Swift ICS import behaviour (ICSParser / ICSImport / ImportPlanner). Offline, fixed zone and "today". */
class IcsImportTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 3, 1)!!
    private fun cal(vararg events: String) = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nX-WR-CALNAME:工作\r\n" + events.joinToString("") + "END:VCALENDAR\r\n"
    private fun ev(vararg lines: String) = "BEGIN:VEVENT\r\n" + lines.joinToString("") { it + "\r\n" } + "END:VEVENT\r\n"
    private fun parse(text: String) = IcsImport.parse(text, today, zone)

    @Test fun unfoldsLinesAndQuotesInParams() {
        assertEquals(listOf("SUMMARY:Hello world", "X:1"), IcsText.unfold("SUMMARY:Hello\r\n  world\r\nX:1\r\n"))
        val p = IcsText.property("DTSTART;TZID=\"A:B\";VALUE=DATE-TIME:20260301T090000")!!
        assertEquals("DTSTART", p.name)
        assertEquals("A:B", p.params["TZID"])
        assertEquals("20260301T090000", p.value)
        assertEquals("a\nb,c;d\\", IcsText.unescape("a\\nb\\,c\\;d\\\\"))
    }

    @Test fun convertsUtcAndZonedTimesToTheDeviceZone() {
        val utc = IcsDate.parse("20260310T060000Z", emptyMap(), zone)!!
        assertEquals(LocalDate.of(2026, 3, 10), utc.date)
        assertEquals("14:00", utc.time!!.shortText)
        val ny = IcsDate.parse("20260310T090000", mapOf("TZID" to "America/New_York"), zone)!!
        // New York is UTC-4 on 2026-03-10 (DST began 03-08): 13:00 UTC = 21:00 in Shanghai.
        assertEquals("21:00", ny.time!!.shortText)
        val windows = IcsDate.parse("20260310T090000", mapOf("TZID" to "China Standard Time"), zone)!!
        assertEquals("09:00", windows.time!!.shortText)
        val day = IcsDate.parse("20260310", mapOf("VALUE" to "DATE"), zone)!!
        assertNull(day.time)
    }

    @Test fun parsesDurations() {
        assertEquals(5400.0, IcsDate.duration("PT1H30M")!!, 0.0)
        assertEquals(86_400.0, IcsDate.duration("P1D")!!, 0.0)
        assertEquals(604_800.0, IcsDate.duration("P1W")!!, 0.0)
        assertEquals(-900.0, IcsDate.duration("-PT15M")!!, 0.0)
        assertNull(IcsDate.duration("garbage"))
    }

    @Test fun timedEventUsesEndOrDefaultsToThirtyMinutes() {
        val r = parse(cal(
            ev("UID:a", "SUMMARY:周会", "DTSTART:20260305T020000Z", "DTEND:20260305T033000Z", "LOCATION:3楼\\, 会议室"),
            ev("UID:b", "SUMMARY:无结束", "DTSTART;TZID=Asia/Shanghai:20260306T100000"),
        ))
        assertEquals("工作", r.name)
        val a = r.events.first { it.key == "a" }
        assertEquals("10:00", a.startTime!!.shortText); assertEquals("11:30", a.endTime!!.shortText)
        assertEquals("3楼, 会议室", a.location)
        val b = r.events.first { it.key == "b" }
        assertEquals("10:30", b.endTime!!.shortText)
    }

    @Test fun allDayEndIsExclusive() {
        val r = parse(cal(ev("UID:d", "SUMMARY:出差", "DTSTART;VALUE=DATE:20260305", "DTEND;VALUE=DATE:20260307")))
        val e = r.events.single()
        assertTrue(e.isAllDay)
        assertEquals("2026-03-05", e.startDate.iso); assertEquals("2026-03-06", e.endDate.iso)
    }

    @Test fun ignoresAlarmsAndCountsEventsWithoutStart() {
        val r = parse(cal(
            ev("UID:a", "SUMMARY:x", "DTSTART:20260305T020000Z", "BEGIN:VALARM", "TRIGGER:-PT15M", "SUMMARY:alarm text", "END:VALARM"),
            ev("UID:nostart", "SUMMARY:y"),
        ))
        assertEquals("x", r.events.single().title)
        assertEquals(1, r.skipped)
    }

    @Test fun openEndedWeeklyRuleBecomesABiandanRepeatRule() {
        val r = parse(cal(ev("UID:w", "SUMMARY:例会", "DTSTART;TZID=Asia/Shanghai:20260302T093000", "RRULE:FREQ=WEEKLY;BYDAY=MO,WE")))
        val e = r.events.single()
        assertEquals("w", e.key)
        val rule = e.repeatRule!!
        assertEquals(LoopSet.CUSTOM, rule.mode); assertEquals(LoopUnitKind.WEEK, rule.unit)
        assertEquals(listOf("1", "3"), rule.dates)
        assertEquals("每周一、三", e.repeatText)
        // The first occurrence is moved into the window, not generated from years ago.
        assertTrue(e.startDate >= today.plusDays(-IcsImport.PAST_DAYS))
        assertEquals(e.startDate.iso, e.toInput("1", "工作").startDate!!.iso)
        assertNotNull(e.toInput("1", "工作").endDate)
    }

    @Test fun countedRuleIsExpandedToOneOffEventsWithExceptions() {
        val r = parse(cal(
            ev("UID:c", "SUMMARY:课", "DTSTART;TZID=Asia/Shanghai:20260302T080000", "RRULE:FREQ=DAILY;COUNT=5", "EXDATE;TZID=Asia/Shanghai:20260304T080000"),
            ev("UID:c", "SUMMARY:课（改）", "DTSTART;TZID=Asia/Shanghai:20260305T150000", "RECURRENCE-ID;TZID=Asia/Shanghai:20260305T080000"),
        ))
        assertEquals(listOf("c#2026-03-02", "c#2026-03-03", "c#2026-03-05", "c#2026-03-06"), r.events.map { it.key })
        assertTrue(r.events.all { it.repeatRule == null })
        assertEquals("课（改）", r.events[2].title)
        assertEquals("15:00", r.events[2].startTime!!.shortText)
        assertEquals("每天（按次导入）", r.events[0].repeatText)
    }

    @Test fun monthlyNthWeekdayIsExpanded() {
        val r = parse(cal(ev("UID:m", "SUMMARY:复盘", "DTSTART;TZID=Asia/Shanghai:20260312T140000", "RRULE:FREQ=MONTHLY;BYDAY=2TH;COUNT=3")))
        assertEquals(listOf("m#2026-03-12", "m#2026-04-09", "m#2026-05-14"), r.events.map { it.key })
    }

    @Test fun cancelledAndOutOfWindowEvents() {
        val r = parse(cal(
            ev("UID:x", "SUMMARY:取消", "DTSTART:20260305T020000Z", "STATUS:CANCELLED"),
            ev("UID:old", "SUMMARY:很久以前", "DTSTART:20200101T020000Z"),
        ))
        assertTrue(r.events.single().cancelled)
        assertEquals(1, r.skipped)
    }

    @Test fun fingerprintIgnoresTheMovingStartOfRepeatingEvents() {
        val base = ImportedEvent("k", "a", "", "", null, null, LocalDate.of(2026, 3, 5)!!, LocalDate.of(2026, 3, 5)!!, LocalTime.of(9, 0), LocalTime.of(10, 0))
        val repeat = base.copy(repeatRule = RepeatRule(LoopSet.CUSTOM, LoopUnitKind.DAY, 1), repeatText = "每天")
        assertEquals(repeat.fingerprint, repeat.copy(startDate = LocalDate.of(2026, 3, 9)!!, endDate = LocalDate.of(2026, 3, 9)!!).fingerprint)
        assertNotEquals(base.fingerprint, base.copy(startDate = LocalDate.of(2026, 3, 9)!!).fingerprint)
        assertNotEquals(base.fingerprint, base.copy(title = "b").fingerprint)
        assertEquals(24, base.fingerprint.length)
    }

    // ---- planner ----
    private fun event(key: String, title: String = key, day: Int = 10, cancelled: Boolean = false) =
        ImportedEvent(key, title, "", "", null, null, LocalDate.of(2026, 3, day)!!, LocalDate.of(2026, 3, day)!!, null, null, cancelled = cancelled)
    private fun link(e: ImportedEvent, task: String, abandoned: Boolean = false, fp: String = e.fingerprint) = ImportLink("s", e.key, task, fp, e.startDate, abandoned)

    @Test fun plannerSortsEventsIntoBuckets() {
        val same = event("same"); val changed = event("chg"); val gone = event("gone", day = 12); val cancelled = event("can", cancelled = true); val dead = event("dead")
        val links = listOf(link(same, "t1"), link(changed, "t2", fp = "old"), link(gone, "t3"), link(cancelled, "t4"), link(dead, "t5"))
        val plan = ImportPlanner.plan(
            listOf(same, changed, cancelled, dead, event("new")), links, removeMissing = true, liveTasks = setOf("t1", "t2", "t3", "t4"), from = LocalDate.of(2026, 3, 1)!!,
        )
        assertEquals(listOf("new"), plan.added.map { it.key })
        assertEquals(listOf("chg"), plan.updated.map { it.key })
        assertEquals(listOf("same"), plan.unchanged.map { it.key })
        assertEquals(listOf("dead"), plan.restored.map { it.key })
        assertEquals(listOf("t4", "t3"), plan.removed.map { it.taskId })
    }

    @Test fun missingEventsBeforeTheWindowAreNotRemoved() {
        val aged = event("aged", day = 2)
        val plan = ImportPlanner.plan(emptyList(), listOf(link(aged, "t")), removeMissing = true, liveTasks = null, from = LocalDate.of(2026, 3, 5)!!)
        assertTrue(plan.removed.isEmpty())
        val none = ImportPlanner.plan(emptyList(), listOf(link(event("x"), "t")), removeMissing = false, liveTasks = null, from = LocalDate.of(2026, 3, 5)!!)
        assertTrue(none.removed.isEmpty())
    }

    @Test fun linkPackingRoundTrips() {
        val l = ImportLink("s", "k#2026-03-10", "t9", "abc123", LocalDate.of(2026, 3, 10), true)
        assertEquals(l, ImportLink.unpack("s", "k#2026-03-10", "t9", l.packed))
        assertEquals(ImportLink("s", "k", "t", "", null, false), ImportLink.unpack("s", "k", "t", null))
    }

    @Test fun countsSummary() {
        assertEquals("没有变化", ImportCounts().summary)
        assertEquals("新增 2 条，更新 1 条，3 条已取消，标记为放弃", ImportCounts(added = 2, updated = 1, removed = 3).summary)
    }
}
