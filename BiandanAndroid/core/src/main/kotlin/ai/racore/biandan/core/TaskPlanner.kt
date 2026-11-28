package ai.racore.biandan.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A user-facing validation error from planning a write (Swift ServiceError messages). */
class TaskInputException(message: String) : Exception(message)

/** The records a new task produces: one `Task` row plus its `showTask` occurrences. Nothing is written here. */
class TaskPlan(val taskId: String, val task: JsonObject, val occurrences: List<JsonObject>) {
    val occurrenceIds: List<String> get() = occurrences.mapNotNull { it.string("id2") }
}

/** Impact of changing a repeat rule (Swift RecurrencePlan). */
data class RecurrencePlan(val fromDate: LocalDate, val created: Int, val rescheduled: Int, val removed: Int, val protectedDates: Int)

/** Existing occurrences compared with the new rule (Swift RecurrenceDiff). */
class RecurrenceDiff(
    val insert: List<JsonObject>,
    val patches: List<Pair<RawRecord, JsonObject>>,
    val prune: List<RawRecord>,
    val protectedDays: Set<String>,
)

/**
 * Swift: Sync/BiandanService+Tasks.swift (createTaskBody, newOccurrence), BiandanService.swift (dateWindow, locationChanges),
 * BiandanService+Recurrence.swift (diffRecurrence). Pure: IDs, list value and the clock come from the caller.
 */
object TaskPlanner {
    fun clockText(time: LocalTime): String = "%02d:%02d:00".format(time.hour, time.minute)

    private fun n(v: Int): JsonElement = JsonPrimitive(v)
    private fun s(v: String): JsonElement = JsonPrimitive(v)

    /** Python `date_window`: default 00:00:00 to 23:59:00; end before start is an error. */
    fun dateWindow(start: LocalDate, end: LocalDate?, startTime: LocalTime?, endTime: LocalTime?): JsonObject {
        val last = end ?: start
        val first = startTime?.let(::clockText) ?: "00:00:00"
        val final = endTime?.let(::clockText) ?: "23:59:00"
        if (compareValuesBy(start.iso to first, last.iso to final, { it.first }, { it.second }) > 0) {
            throw TaskInputException("结束时间不能早于开始时间。")
        }
        return JsonObject(mapOf("startTime" to s(start.iso), "endTime" to s(last.iso), "validStartTime" to s(first), "validEndTime" to s(final)))
    }

    fun windowAttributes(w: OccurrenceWindow): JsonObject = JsonObject(mapOf(
        "startTime" to s(w.start.iso), "endTime" to s(w.end.iso), "validStartTime" to s(w.validStartTime), "validEndTime" to s(w.validEndTime)))

    fun ruleAttributes(e: RepeatRule.Encoded): JsonObject = JsonObject(mapOf(
        "loopSet" to n(e.loopSet), "loopUnit" to n(e.loopUnit), "loopBaseNumber" to n(e.loopBaseNumber),
        "loopDate" to s(e.loopDate), "duration" to n(e.duration)))

    /** One occurrence row for a window. Repeating tasks derive id2 from task id + start date; one-off tasks reuse the task id. */
    fun newOccurrence(taskId: String, window: JsonObject, repeating: Boolean): JsonObject {
        val start = window.string("startTime") ?: ""
        return JsonObject(window + mapOf(
            "id1" to s(taskId),
            "id2" to s(if (repeating) BusinessId.occurrenceId(taskId, start) else taskId),
            "completedCount" to n(0), "recentFinishedTime" to s(""), "isFinish" to n(0)))
    }

    /** Swift `locationChanges` for create (row = the new task) and edit. */
    fun locationChanges(row: JsonObject, name: String?, latitude: Double?, longitude: Double?, remind: Boolean?, clear: Boolean): JsonObject {
        val flags = row.int("isRemind") ?: 0
        if (clear) {
            if (name != null || latitude != null || longitude != null || remind != null) throw TaskInputException("清除地点时不能同时设置地点或提醒。")
            return JsonObject(mapOf("location" to s(""), "latitude" to n(-1), "longitude" to n(-1), "isRemind" to n(flags and 2.inv())))
        }
        if (name == null && latitude == null && longitude == null && remind == null) throw TaskInputException("请提供地点、坐标或提醒设置。")
        if ((latitude == null) != (longitude == null)) throw TaskInputException("纬度和经度需要一起提供。")
        val changes = LinkedHashMap<String, JsonElement>()
        if (name != null) changes["location"] = s(name.trim())
        if (latitude != null && longitude != null) {
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) throw TaskInputException("坐标超出有效范围。")
            changes["latitude"] = JsonPrimitive(latitude); changes["longitude"] = JsonPrimitive(longitude)
        }
        if (remind != null) {
            val lat = latitude ?: row.double("latitude")
            val lon = longitude ?: row.double("longitude")
            if (remind && (lat == null || lon == null || (lat == -1.0 && lon == -1.0))) throw TaskInputException("开启地点提醒需要实际的地图坐标。")
            changes["isRemind"] = n(if (remind) flags or 2 else flags and 2.inv())
        } else if (latitude == -1.0 && longitude == -1.0) {
            changes["isRemind"] = n(flags and 2.inv())
        }
        return JsonObject(changes)
    }

    /**
     * Swift `createTaskBody` without I/O: validates [input], builds the task row and the occurrence rows (one per
     * repeat date for repeating tasks, otherwise one). [taskId] must be a valid business id; [listValue] is the
     * checked category id. A repeat rule requires an end date; a habit requires a rule.
     */
    fun plan(input: CreateTaskInput, taskId: String, listValue: Long): TaskPlan {
        val title = input.title.trim()
        if (title.isEmpty()) throw TaskInputException("请填写任务标题。")
        val subtasks = input.subtasks.map { it.trim() }
        if (subtasks.size > 20 || subtasks.any { it.isEmpty() }) throw TaskInputException("子任务最多 20 项，且不能为空。")
        val undated = input.startDate == null
        if (undated && (input.endDate != null || input.startTime != null || input.endTime != null || input.reminderTime != null || input.repeatRule != null)) {
            throw TaskInputException("设置时间、提醒或重复规则时需要开始日期。")
        }
        if ((input.repeatRule != null && input.endDate == null) || (input.habit && input.repeatRule == null)) {
            throw TaskInputException("重复任务需要结束日期；习惯需要重复规则。")
        }
        if ((input.reminderDate == null) != (input.reminderTime == null)) throw TaskInputException("提醒日期和时刻需要一起设置。")
        if (subtasks.isNotEmpty() && input.targetCount != null) throw TaskInputException("子任务和目标次数只能二选一。")
        input.targetCount?.let { if (it !in 1..99) throw TaskInputException("目标次数应在 1–99 之间。") }
        val start = input.startDate ?: LocalDate.undatedStart
        val end = if (undated) LocalDate.maxSupported else (input.endDate ?: start)
        val window = dateWindow(start, end, input.startTime, input.endTime)
        if (!BusinessId.isValid(taskId)) throw TaskInputException("任务 ID 无效。")
        val goal = if (subtasks.isEmpty()) (input.targetCount ?: 1) else TaskGoal.forSubtaskCount(subtasks.size).raw
        val task = LinkedHashMap<String, JsonElement>(window)
        task.putAll(mapOf(
            "id1" to s(taskId), "taskTitle" to s(title),
            "taskContent" to s(TaskContent(remark = input.remark, subtasks = subtasks).encoded()),
            "id3" to JsonPrimitive(listValue), "isCollectible" to n(0),
            "isImportant" to n(if (input.important) 1 else 0), "isUrgency" to n(if (input.urgent) 1 else 0),
            "isLoop" to n(0), "haveNoTime" to n(if (undated) 1 else 0), "unitTimeNumber" to n(goal),
            "loopSet" to n(0), "loopBaseNumber" to n(1), "loopUnit" to n(0), "loopDate" to s(""), "duration" to n(0),
            "isRemind" to n(if (input.reminderTime != null) 1 else 0),
            "remindDate" to s((input.reminderDate ?: start).iso),
            "remindTime" to s(input.reminderTime?.let(::clockText) ?: "00:00:00"),
            "isFinish" to n(0), "latitude" to n(-1), "longitude" to n(-1), "location" to s("")))
        input.location?.let { loc ->
            task.putAll(locationChanges(JsonObject(task), loc.name, loc.latitude, loc.longitude, loc.remind, clear = false))
        }
        var windows = listOf(window)
        val rule = input.repeatRule
        if (rule != null) {
            val encoded = rule.encode()
            task.putAll(ruleAttributes(encoded))
            task["isLoop"] = n(if (input.habit) 2 else 1)
            val recurrence = RecurrenceInput(start, end, window.string("validStartTime") ?: "00:00:00", window.string("validEndTime") ?: "23:59:00", encoded)
            windows = Recurrence.windows(recurrence, weekStart = input.weekStart, chinaMakeup = input.chinaMakeup).map(::windowAttributes)
        }
        val occurrences = windows.map { newOccurrence(taskId, it, rule != null) }
        return TaskPlan(taskId, JsonObject(task), occurrences)
    }

    private fun JsonObject.truthy(key: String): Boolean = this[key]?.isTruthy() == true

    /**
     * Swift `diffRecurrence`: finished, in-progress, abandoned and (for dated tasks) past occurrences are protected;
     * the rest are inserted, rescheduled or removed to match [target] (keyed by start date ISO).
     */
    fun diffRecurrence(taskId: String, existing: List<RawRecord>, target: Map<String, JsonObject>, cutoff: LocalDate, undated: Boolean): RecurrenceDiff {
        val remaining = LinkedHashMap(target)
        val planned = HashMap<String, RawRecord>()
        val protectedDays = HashSet<String>()
        for (entry in existing) {
            val fields = entry.attributes ?: JsonObject(emptyMap())
            val day = fields.string("startTime") ?: ""
            if (fields.truthy("isFinish") || fields.truthy("completedCount") || (day < cutoff.iso && !undated)) {
                protectedDays += day
            } else {
                if (day in planned) throw TaskInputException("有多个待完成实例在同一天，请先处理后再修改重复规则。")
                planned[day] = entry
            }
        }
        for (day in protectedDays) remaining.remove(day)
        val days = remaining.keys.sorted()
        val insert = days.filter { it !in planned }.mapNotNull { remaining[it] }.map { newOccurrence(taskId, it, repeating = true) }
        val prune = planned.keys.sorted().filter { it !in remaining }.mapNotNull { planned[it] }
        val patches = ArrayList<Pair<RawRecord, JsonObject>>()
        for (day in days) {
            val record = planned[day] ?: continue
            val slot = remaining[day] ?: continue
            val current = record.attributes ?: JsonObject(emptyMap())
            if (slot.any { (k, v) -> !AttributeMatch.matches(current[k], v, k) }) patches += record to slot
        }
        return RecurrenceDiff(insert, patches, prune, protectedDays)
    }

    /** Swift reconcile_task: the task is finished when every occurrence is finished or abandoned. */
    fun taskFinished(instances: List<RawRecord>): Boolean = instances.isNotEmpty() && instances.none { row ->
        val a = row.attributes ?: JsonObject(emptyMap())
        !a.truthy("isFinish") && (a.int("completedCount") ?: 0) >= 0
    }
}
