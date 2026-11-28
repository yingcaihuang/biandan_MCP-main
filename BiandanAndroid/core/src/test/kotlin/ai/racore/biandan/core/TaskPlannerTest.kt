package ai.racore.biandan.core
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

/** Pure planning of new tasks and repeat-rule diffs (Swift createTaskBody / diffRecurrence); no I/O. */
class TaskPlannerTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)!!
    private fun t(h: Int, m: Int) = LocalTime.of(h, m)!!
    private val taskId = "1700000000000000"

    private fun plan(input: CreateTaskInput) = TaskPlanner.plan(input, taskId, 1)
    private fun fails(message: String, input: CreateTaskInput) {
        try { plan(input); fail("expected: $message") } catch (e: TaskInputException) { assertEquals(message, e.message) }
    }

    @Test fun oneOffTimedTask() {
        val p = plan(CreateTaskInput("  开会 ", remark = "带电脑", important = true, startDate = d(2026, 11, 23), startTime = t(9, 0), endTime = t(10, 30),
            reminderDate = d(2026, 11, 23), reminderTime = t(8, 50)))
        val a = p.task
        assertEquals("开会", a.string("taskTitle")); assertEquals(taskId, a.string("id1"))
        assertEquals("2026-11-23", a.string("startTime")); assertEquals("09:00:00", a.string("validStartTime")); assertEquals("10:30:00", a.string("validEndTime"))
        assertEquals(1, a.int("isImportant")); assertEquals(0, a.int("isUrgency")); assertEquals(0, a.int("isLoop")); assertEquals(0, a.int("haveNoTime"))
        assertEquals(1, a.int("isRemind")); assertEquals("08:50:00", a.string("remindTime")); assertEquals(1, a.int("unitTimeNumber"))
        assertEquals(TaskContent(remark = "带电脑").encoded(), a.string("taskContent"))
        val occ = p.occurrences.single()
        assertEquals(taskId, occ.string("id2")); assertEquals(taskId, occ.string("id1"))
        assertEquals(0, occ.int("completedCount")); assertEquals("", occ.string("recentFinishedTime")); assertEquals("09:00:00", occ.string("validStartTime"))
    }

    @Test fun undatedAndAllDayDefaults() {
        val u = plan(CreateTaskInput("买菜"))
        assertEquals(1, u.task.int("haveNoTime")); assertEquals("1970-01-01", u.task.string("startTime")); assertEquals("2100-12-31", u.task.string("endTime"))
        assertEquals("00:00:00", u.task.string("remindTime")); assertEquals(0, u.task.int("isRemind"))
        val allDay = plan(CreateTaskInput("生日", startDate = d(2026, 12, 1)))
        assertEquals("2026-12-01", allDay.task.string("endTime")); assertEquals("00:00:00", allDay.task.string("validStartTime")); assertEquals("23:59:00", allDay.task.string("validEndTime"))
        assertEquals("2026-12-01", allDay.task.string("remindDate"))
    }

    @Test fun subtasksAndTargetCount() {
        assertEquals(TaskGoal.forSubtaskCount(3).raw, plan(CreateTaskInput("清单", subtasks = listOf("a", "b", "c"))).task.int("unitTimeNumber"))
        assertEquals(5, plan(CreateTaskInput("喝水", targetCount = 5)).task.int("unitTimeNumber"))
        fails("子任务和目标次数只能二选一。", CreateTaskInput("x", subtasks = listOf("a"), targetCount = 2))
        fails("目标次数应在 1–99 之间。", CreateTaskInput("x", targetCount = 100))
        fails("子任务最多 20 项，且不能为空。", CreateTaskInput("x", subtasks = listOf("a", " ")))
    }

    @Test fun validation() {
        fails("请填写任务标题。", CreateTaskInput("  "))
        fails("设置时间、提醒或重复规则时需要开始日期。", CreateTaskInput("x", startTime = t(9, 0)))
        fails("重复任务需要结束日期；习惯需要重复规则。", CreateTaskInput("x", startDate = d(2026, 11, 23), repeatRule = RepeatRule(LoopSet.DAILY)))
        fails("重复任务需要结束日期；习惯需要重复规则。", CreateTaskInput("x", startDate = d(2026, 11, 23), habit = true))
        fails("提醒日期和时刻需要一起设置。", CreateTaskInput("x", startDate = d(2026, 11, 23), reminderDate = d(2026, 11, 23)))
        fails("结束时间不能早于开始时间。", CreateTaskInput("x", startDate = d(2026, 11, 23), startTime = t(10, 0), endTime = t(9, 0)))
        try { TaskPlanner.plan(CreateTaskInput("x"), "abc", 1); fail() } catch (e: TaskInputException) { assertEquals("任务 ID 无效。", e.message) }
    }

    @Test fun dailyRepeatAndHabit() {
        val input = CreateTaskInput("喝水", startDate = d(2026, 11, 23), endDate = d(2026, 11, 25), startTime = t(9, 0), endTime = t(9, 30),
            repeatRule = RepeatRule(LoopSet.DAILY), habit = true)
        val p = plan(input)
        assertEquals(2, p.task.int("isLoop")); assertEquals(LoopSet.DAILY.rawValue, p.task.int("loopSet"))
        assertEquals(listOf("2026-11-23", "2026-11-24", "2026-11-25"), p.occurrences.map { it.string("startTime")!! })
        assertEquals(p.occurrences.map { BusinessId.occurrenceId(taskId, it.string("startTime")!!) }, p.occurrenceIds)
        assertTrue(p.occurrences.all { it.string("validStartTime") == "09:00:00" && it.int("completedCount") == 0 && it.string("id1") == taskId })
        assertEquals(1, plan(input.copy(habit = false)).task.int("isLoop"))
    }

    @Test fun workdaysWithMakeupAcrossSpringFestival2027() {
        val input = CreateTaskInput("上班", startDate = d(2027, 2, 1), endDate = d(2027, 2, 20), repeatRule = RepeatRule(LoopSet.WORKDAYS), chinaMakeup = true)
        assertEquals(listOf("2027-02-01", "2027-02-02", "2027-02-03", "2027-02-04", "2027-02-14", "2027-02-15", "2027-02-16", "2027-02-17", "2027-02-18", "2027-02-19"),
            plan(input).occurrences.map { it.string("startTime")!! })
        assertEquals(15, plan(input.copy(chinaMakeup = false)).occurrences.size)
    }

    @Test fun locationOnCreate() {
        val p = plan(CreateTaskInput("到店", startDate = d(2026, 11, 23), location = LocationInput(" 公司 ", 31.2, 121.5, remind = true)))
        assertEquals("公司", p.task.string("location")); assertEquals(31.2, p.task.double("latitude")!!, 1e-9)
        assertEquals(2, p.task.int("isRemind"))
        // location reminder keeps the time-reminder bit
        val both = plan(CreateTaskInput("x", startDate = d(2026, 11, 23), reminderDate = d(2026, 11, 23), reminderTime = t(8, 0), location = LocationInput("a", 1.0, 2.0, true)))
        assertEquals(3, both.task.int("isRemind"))
        for ((loc, msg) in listOf(
            LocationInput(remind = true) to "开启地点提醒需要实际的地图坐标。",
            LocationInput("a", 1.0, null) to "纬度和经度需要一起提供。",
            LocationInput("a", 99.0, 2.0) to "坐标超出有效范围。",
            LocationInput() to "请提供地点、坐标或提醒设置。")) fails(msg, CreateTaskInput("x", startDate = d(2026, 11, 23), location = loc))
        val cleared = TaskPlanner.locationChanges(JsonObject(mapOf("isRemind" to JsonPrimitive(3))), null, null, null, null, clear = true)
        assertEquals(1, cleared.int("isRemind")); assertEquals("", cleared.string("location"))
    }

    /** Every golden recurrence case that a RepeatRule can express: planning yields the same windows and derived ids. */
    @Test fun goldenRecurrenceCasesThroughPlanner() {
        var checked = 0
        for (c in GoldenFixture.cases("recurrence")) {
            val row = c["row"] as JsonObject
            if (c["from_date"] is JsonPrimitive && c.str("from_date") != null) continue
            val windows = c["windows"] as? kotlinx.serialization.json.JsonArray ?: continue
            if ((c["allow_empty"] as? JsonPrimitive)?.content == "true") continue
            val task = TaskDef(RawRecord(RecordKind.TASK, "g", 1, row))
            val rule = RepeatRule.of(task) ?: continue
            val encoded = try { rule.encode() } catch (e: RecurrenceError) { continue }
            if (encoded.loopSet != task.loopSet || encoded.loopUnit != task.loopUnit || encoded.loopDate != task.loopDate || encoded.duration != (if (task.duration == 0) 1 else task.duration)) continue
            val input = CreateTaskInput("golden", startDate = task.startDate, endDate = task.endDate, startTime = LocalTime.parse(task.validStartTime),
                endTime = LocalTime.parse(task.validEndTime), repeatRule = rule,
                weekStart = (c["week_start"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0, chinaMakeup = (c["china_makeup"] as? JsonPrimitive)?.content == "true")
            val plan = plan(input)
            val want = windows.map { (it as JsonObject).str("startTime")!! to (it.str("endTime")!!) }
            assertEquals(c.str("name"), want, plan.occurrences.map { it.string("startTime")!! to it.string("endTime")!! })
            assertEquals(c.str("name"), want.map { BusinessId.occurrenceId(taskId, it.first) }, plan.occurrenceIds)
            checked++
        }
        assertTrue("only $checked golden cases were expressible", checked >= 15)
    }

    // ---- diffRecurrence ----
    private fun occ(day: String, id: String, finish: Int = 0, count: Int = 0, start: String = "09:00:00") =
        RawRecord(RecordKind.SHOW_TASK, "c$id", 1, JsonObject(mapOf(
            "id1" to JsonPrimitive(taskId), "id2" to JsonPrimitive(id), "startTime" to JsonPrimitive(day), "endTime" to JsonPrimitive(day),
            "validStartTime" to JsonPrimitive(start), "validEndTime" to JsonPrimitive("10:00:00"),
            "completedCount" to JsonPrimitive(count), "isFinish" to JsonPrimitive(finish), "recentFinishedTime" to JsonPrimitive(""))))
    private fun slot(day: String, start: String = "09:00:00") = JsonObject(mapOf("startTime" to JsonPrimitive(day), "endTime" to JsonPrimitive(day),
        "validStartTime" to JsonPrimitive(start), "validEndTime" to JsonPrimitive("10:00:00")))

    @Test fun diffProtectsPastFinishedAndSyncsTheRest() {
        val cutoff = d(2026, 11, 23)
        val existing = listOf(
            occ("2026-11-20", "a"),                       // past: protected
            occ("2026-11-23", "b", finish = 1),           // finished: protected
            occ("2026-11-24", "c"),                       // kept, same time
            occ("2026-11-25", "d"),                       // time changes -> patch
            occ("2026-11-26", "e"),                       // dropped by the new rule -> prune
            occ("2026-11-27", "f", count = 2),            // in progress: protected
        )
        val target = mapOf(
            "2026-11-20" to slot("2026-11-20"), "2026-11-23" to slot("2026-11-23"),
            "2026-11-24" to slot("2026-11-24"), "2026-11-25" to slot("2026-11-25", "11:00:00"),
            "2026-11-27" to slot("2026-11-27"), "2026-11-28" to slot("2026-11-28"))
        val diff = TaskPlanner.diffRecurrence(taskId, existing, target, cutoff, undated = false)
        assertEquals(setOf("2026-11-20", "2026-11-23", "2026-11-27"), diff.protectedDays)
        assertEquals(listOf("2026-11-28"), diff.insert.map { it.string("startTime")!! })
        assertEquals(BusinessId.occurrenceId(taskId, "2026-11-28"), diff.insert.single().string("id2"))
        assertEquals(listOf("cd"), diff.patches.map { it.first.cloudId }); assertEquals("11:00:00", diff.patches.single().second.string("validStartTime"))
        assertEquals(listOf("ce"), diff.prune.map { it.cloudId })
    }

    @Test fun diffRejectsTwoPendingOnSameDayAndUndatedKeepsPast() {
        try { TaskPlanner.diffRecurrence(taskId, listOf(occ("2026-11-25", "x"), occ("2026-11-25", "y")), emptyMap(), d(2026, 11, 23), false); fail() }
        catch (e: TaskInputException) { assertEquals("有多个待完成实例在同一天，请先处理后再修改重复规则。", e.message) }
        val diff = TaskPlanner.diffRecurrence(taskId, listOf(occ("1970-01-01", "u")), mapOf("2026-11-24" to slot("2026-11-24")), d(2026, 11, 23), undated = true)
        assertTrue(diff.protectedDays.isEmpty()); assertEquals(listOf("cu"), diff.prune.map { it.cloudId }); assertEquals(1, diff.insert.size)
    }

    @Test fun taskFinishedRule() {
        assertFalse(TaskPlanner.taskFinished(emptyList()))
        assertTrue(TaskPlanner.taskFinished(listOf(occ("2026-11-23", "a", finish = 1), occ("2026-11-24", "b", count = -1))))
        assertFalse(TaskPlanner.taskFinished(listOf(occ("2026-11-23", "a", finish = 1), occ("2026-11-24", "b"))))
    }

    private fun JsonObject.string(k: String) = (this[k] as? JsonPrimitive)?.content
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.content?.toIntOrNull()
    private fun JsonObject.double(k: String) = (this[k] as? JsonPrimitive)?.content?.toDoubleOrNull()
}
