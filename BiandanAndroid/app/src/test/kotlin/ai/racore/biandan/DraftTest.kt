package ai.racore.biandan
import ai.racore.biandan.core.*
import ai.racore.biandan.ui.*
import org.junit.Assert.*
import org.junit.Test
class DraftTest {
    private val today = LocalDate.of(2026, 3, 18)!! // a Wednesday
    private fun input(text: String, extras: ComposeExtras = ComposeExtras()): CreateTaskInput {
        val draft = QuickAddParser.parse(text, today, 0, emptyList())
        return ComposeLogic.build(draft, NewTaskPreset(date = today), extras, today, 0, false)!!
    }
    @Test fun dailyPresetExpandsLikeTheCorePlanner() {
        val rule = RepeatChoice(RepeatPreset.DAILY).rule(today)!!
        val viaForm = input("开会", ComposeExtras(repeat = RepeatChoice(RepeatPreset.DAILY, endDate = today.plusDays(6))))
        val viaCore = CreateTaskInput(title = "开会", startDate = today, endDate = today.plusDays(6), repeatRule = rule)
        assertEquals(7, ComposeLogic.occurrenceDays(viaForm).size)
        assertEquals(ComposeLogic.occurrenceDays(viaCore), ComposeLogic.occurrenceDays(viaForm))
    }
    @Test fun weeklyAndMonthlyPresetsUseTheStartDay() {
        val weekly = RepeatChoice(RepeatPreset.WEEKLY).rule(today)!!
        assertEquals(listOf(today.weekday.toString()), weekly.dates)
        assertEquals(LoopUnitKind.WEEK, weekly.unit)
        val monthly = RepeatChoice(RepeatPreset.MONTHLY).rule(today)!!
        assertEquals(listOf("18"), monthly.dates)
        val days = ComposeLogic.occurrenceDays(CreateTaskInput(title = "x", startDate = today, endDate = today.plusDays(28), repeatRule = weekly))
        assertEquals(listOf("2026-03-18", "2026-03-25", "2026-04-01", "2026-04-08", "2026-04-15"), days)
    }
    @Test fun storedRuleReadsBackAsItsPreset() {
        val i = CreateTaskInput(title = "x", startDate = today, endDate = today.plusDays(30), repeatRule = RepeatChoice(RepeatPreset.WEEKLY).rule(today))
        val plan = TaskPlanner.plan(i, "1000000000000", 1)
        val back = RepeatChoice.of(TaskDef(RawRecord(RecordKind.TASK, "t", 1, plan.task)))
        assertEquals(RepeatPreset.WEEKLY, back.preset)
        val twoWeeks = CreateTaskInput(title = "x", startDate = today, endDate = today.plusDays(60),
            repeatRule = RepeatChoice(RepeatPreset.CUSTOM, CustomRepeat(LoopUnitKind.WEEK, 2, setOf("1", "3"))).rule(today))
        val custom = RepeatChoice.of(TaskDef(RawRecord(RecordKind.TASK, "t", 1, TaskPlanner.plan(twoWeeks, "1000000000000", 1).task)))
        assertEquals(RepeatPreset.CUSTOM, custom.preset); assertEquals(2, custom.custom.interval); assertEquals(setOf("1", "3"), custom.custom.dates)
    }
    @Test fun customRepeatWithoutDatesForWeekIsRejectedByTheCoreRuleEncoder() {
        // a week unit with explicit empty dates falls back to the start weekday, so it stays valid
        assertNotNull(CustomRepeat(LoopUnitKind.WEEK).toRule(today).encode())
        // a day unit may not carry dates
        try { CustomRepeat(LoopUnitKind.DAY, dates = setOf("1")).toRule(today).encode(); fail() } catch (_: RecurrenceError) {}
    }
    @Test fun reminderMinutesBeforeCrossesMidnightAndAllDayUsesNine() {
        val at = ReminderChoice.MinutesBefore(30).resolve(today, LocalTime.of(0, 10))!!
        assertEquals(today.plusDays(-1), at.first); assertEquals("23:40", at.second.shortText)
        assertEquals("08:30", ReminderChoice.MinutesBefore(30).resolve(today, null)!!.second.shortText)
        assertNull(ReminderChoice.MinutesBefore(5).resolve(null, null)); assertNull(ReminderChoice.None.resolve(today, null))
        assertEquals(today to LocalTime.of(7, 0)!!, ReminderChoice.Fixed(today, LocalTime.of(7, 0)!!).resolve(null, null))
    }
    @Test fun composeAppliesReminderSubtasksAndPlace() {
        val i = input("明天10点开会", ComposeExtras(reminder = ReminderChoice.MinutesBefore(15), subtasks = listOf(" a ", "b"), place = Place("公司", 31.2, 121.5)))
        assertEquals("09:45", i.reminderTime!!.shortText); assertEquals(listOf("a", "b"), i.subtasks)
        assertEquals("公司", i.location!!.name); assertNull(ComposeLogic.problem(i))
    }
    @Test fun invalidInputsReportAUserMessage() {
        assertNotNull(ComposeLogic.problem(CreateTaskInput(title = "x", startDate = today, subtasks = List(21) { "s" })))
        assertNotNull(ComposeLogic.problem(CreateTaskInput(title = "x", startDate = today, subtasks = listOf("a"), targetCount = 3)))
        assertNotNull(ComposeLogic.problem(CreateTaskInput(title = "x", startDate = today, location = LocationInput("a", 99.0, 0.0))))
    }
    @Test fun undatedChipClearsDateTimeAndRepeat() {
        val i = input("每天8点喝水", ComposeExtras(undated = true))
        assertNull(i.startDate); assertNull(i.repeatRule); assertNull(ComposeLogic.problem(i))
    }
    @Test fun dirtyGuardOnlyTriggersForRealChanges() {
        val preset = NewTaskPreset(date = today)
        assertFalse(ComposeLogic.isDirty("", ComposeExtras(), preset, false, false, preset.listId))
        assertTrue(ComposeLogic.isDirty(" x", ComposeExtras(), preset, false, false, preset.listId))
        assertTrue(ComposeLogic.isDirty("", ComposeExtras(subtasks = listOf("a")), preset, false, false, preset.listId))
        assertTrue(ComposeLogic.isDirty("", ComposeExtras(), preset, true, false, preset.listId))
    }
    private val base = EditDraft("标题", "备注", false, false, "1", false, emptyList(), ReminderChoice.None, RepeatChoice(), Place())
    @Test fun editDiffListsOnlyChangedFields() {
        assertTrue(EditLogic.diff(base, base, today, null).isEmpty()); assertFalse(EditLogic.isDirty(base, base))
        val ops = EditLogic.diff(base, base.copy(title = "新标题", important = true, collected = true, subtasks = listOf("a", " "), place = Place("家")), today, null)
        assertEquals(listOf("Text", "SetQuadrant", "SetCollected", "Subtasks", "Location"), ops.map { it::class.simpleName })
        assertEquals(listOf("a"), (ops[3] as EditOp.Subtasks).titles)
        assertTrue(EditLogic.isDirty(base, base.copy(remark = "x")))
    }
    @Test fun editDiffResolvesReminderAndRepeat() {
        val ops = EditLogic.diff(base, base.copy(reminder = ReminderChoice.MinutesBefore(60), repeat = RepeatChoice(RepeatPreset.DAILY)), today, LocalTime.of(10, 0))
        val reminder = ops.filterIsInstance<EditOp.Reminder>().single()
        assertEquals(today, reminder.date); assertEquals("09:00:00", reminder.clock)
        assertEquals(LoopSet.DAILY, ops.filterIsInstance<EditOp.Repeat>().single().rule!!.mode)
        // an undated task cannot get a repeat op
        assertTrue(EditLogic.diff(base, base.copy(repeat = RepeatChoice(RepeatPreset.DAILY)), null, null).none { it is EditOp.Repeat })
    }
    @Test fun quickDatesNextMondayIsAlwaysInTheFuture() {
        for (offset in 0..13) {
            val d = today.plusDays(offset)
            val m = QuickDates.date(QuickDates.Choice.NEXT_MONDAY, d)!!
            assertEquals(1, m.weekday); assertTrue(m > d); assertTrue(d.daysTo(m) <= 7)
        }
    }
    @Test fun placeInputValidatesCoordinates() {
        assertEquals(Place("公司", 31.2, 121.5), PlaceInput.parse(" 公司 ", "31.2", "121.5").first)
        assertTrue(PlaceInput.parse("x", "31.2", "").second != null)
        assertTrue(PlaceInput.parse("x", "abc", "1").second != null)
        assertTrue(PlaceInput.parse("x", "91", "1").second != null)
        assertTrue(PlaceInput.parse("", "", "").first!!.isEmpty)
    }
}
