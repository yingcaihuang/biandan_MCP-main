package ai.racore.biandan.data

import ai.racore.biandan.core.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.json.*

/** Room-backed [DataSource]. Attributes stay as raw JSON (cloud shape); business columns are denormalized copies. */
class RoomDataSource(private val db: AppDatabase) : DataSource {
    override val snapshot: Flow<DataSnapshot> = combine(
        db.favorites().all(), db.tasks().all(), db.showTasks().all(), db.tomatoes().all(),
    ) { lists, tasks, occ, focus ->
        DataSnapshot(
            lists.map { it.toRaw() }, tasks.map { it.toRaw() }, occ.map { it.toRaw() }, focus.map { it.toRaw() },
        )
    }

    suspend fun seed(records: List<RawRecord>, now: Long) {
        db.favorites().upsert(records.filter { it.kind == RecordKind.FAVORITES }.map { it.toFavorites(now) })
        db.tasks().upsert(records.filter { it.kind == RecordKind.TASK }.map { it.toTask(now) })
        db.showTasks().upsert(records.filter { it.kind == RecordKind.SHOW_TASK }.map { it.toShowTask(now) })
        db.tomatoes().upsert(records.filter { it.kind == RecordKind.TOMATO }.map { it.toTomato(now) })
    }

    suspend fun isEmpty(): Boolean = db.tasks().count() == 0

    private suspend fun patchTask(id1: String, patch: Map<String, JsonElement>) {
        val e = db.tasks().byId1(id1) ?: return
        val attrs = merge(e.rawAttributes, patch)
        db.tasks().upsert(listOf(RawRecord(RecordKind.TASK, e.cloudId, e.version, attrs).toTask(System.currentTimeMillis(), e)))
        db.outbox().add(OutboxEntity(kind = "Task", cloudId = e.cloudId, op = "update", payload = attrs.toString(), createdAt = System.currentTimeMillis()))
    }

    private suspend fun patchOccurrence(id2: String, patch: Map<String, JsonElement>) {
        val e = db.showTasks().byId2(id2) ?: return
        val attrs = merge(e.rawAttributes, patch)
        db.showTasks().upsert(listOf(RawRecord(RecordKind.SHOW_TASK, e.cloudId, e.version, attrs).toShowTask(System.currentTimeMillis(), e)))
        db.outbox().add(OutboxEntity(kind = "showTask", cloudId = e.cloudId, op = "update", payload = attrs.toString(), createdAt = System.currentTimeMillis()))
    }

    private fun merge(raw: String, patch: Map<String, JsonElement>): JsonObject =
        JsonObject((Jsons.parseObject(raw) ?: JsonObject(emptyMap())) + patch)

    private fun i(v: Int) = JsonPrimitive(v)
    private fun s(v: String) = JsonPrimitive(v)

    override suspend fun setCompleted(occurrenceId: String, completed: Boolean, today: LocalDate) {
        val e = db.showTasks().byId2(occurrenceId) ?: return
        val task = db.tasks().byId1(e.id1)?.let { TaskDef(it.toRaw()) }
        val target = maxOf(task?.goal?.targetCount ?: 1, 1)
        val stamp = today.iso + " " + java.time.LocalTime.now().withNano(0).toString().let { if (it.length == 5) "$it:00" else it }
        patchOccurrence(
            occurrenceId,
            if (completed) mapOf("isFinish" to i(1), "completedCount" to i(target), "recentFinishedTime" to s(stamp))
            else mapOf("isFinish" to i(0), "completedCount" to i(0), "recentFinishedTime" to s("")),
        )
    }

    override suspend fun abandon(occurrenceId: String) =
        patchOccurrence(occurrenceId, mapOf("isFinish" to i(0), "completedCount" to i(-1)))

    override suspend fun addProgress(occurrenceId: String, today: LocalDate) {
        val e = db.showTasks().byId2(occurrenceId) ?: return
        val task = db.tasks().byId1(e.id1)?.let { TaskDef(it.toRaw()) } ?: return
        val goal = task.goal
        if (goal !is TaskGoal.Count) return
        val current = Occurrence(e.toRaw()).completedCount.coerceAtLeast(0) + 1
        if (current >= goal.n) setCompleted(occurrenceId, true, today)
        else patchOccurrence(occurrenceId, mapOf("completedCount" to i(current)))
    }

    override suspend fun setQuadrant(taskId: String, important: Boolean, urgent: Boolean) =
        patchTask(taskId, mapOf("isImportant" to i(if (important) 1 else 0), "isUrgency" to i(if (urgent) 1 else 0)))

    override suspend fun setCollected(taskId: String, collected: Boolean) =
        patchTask(taskId, mapOf("isCollectible" to i(if (collected) 1 else 0)))

    override suspend fun setList(taskId: String, listId: String) = patchTask(taskId, mapOf("id3" to s(listId)))

    override suspend fun reschedule(taskId: String, date: LocalDate) {
        val e = db.tasks().byId1(taskId) ?: return
        val old = TaskDef(e.toRaw())
        val span = old.startDate?.daysTo(old.endDate ?: old.startDate!!) ?: 0
        val end = date.plusDays(span)
        patchTask(taskId, mapOf("startTime" to s(date.iso), "endTime" to s(end.iso), "haveNoTime" to i(0)))
        // single-occurrence reschedule: shift every pending occurrence of this task
        db.showTasksOf(taskId).forEach { patchOccurrence(it.id2, mapOf("startTime" to s(date.iso), "endTime" to s(end.iso))) }
    }

    override suspend fun updateText(taskId: String, title: String, remark: String) {
        val e = db.tasks().byId1(taskId) ?: return
        val old = TaskDef(e.toRaw()).content
        val content = old.copy(remark = remark).encoded()
        patchTask(taskId, mapOf("taskTitle" to s(title), "taskContent" to s(if (remark.isEmpty() && old.subtasks.isEmpty()) "" else content)))
    }

    override suspend fun addTask(input: CreateTaskInput, nowMillis: Long) {
        val id1 = BusinessId.generate(nowMillis)
        val start = input.startDate
        val end = input.endDate ?: start
        val from = input.startTime?.text ?: "00:00:00"
        val to = input.endTime?.text ?: "23:59:00"
        val content = if (input.remark.isEmpty()) "" else TaskContent(remark = input.remark).encoded()
        val task = buildJsonObject {
            put("id1", id1); put("taskTitle", input.title); put("taskContent", content); put("id3", input.listId)
            put("isImportant", if (input.important) 1 else 0); put("isUrgency", if (input.urgent) 1 else 0)
            put("isCollectible", 0); put("startTime", (start ?: LocalDate.undatedStart).iso); put("endTime", (end ?: LocalDate.undatedStart).iso)
            put("haveNoTime", if (start == null) 1 else 0); put("unitTimeNumber", 1)
            put("validStartTime", from); put("validEndTime", to)
            put("isRemind", if (input.reminderDate != null) 1 else 0); put("isFinish", 0)
            put("isLoop", if (input.habit) 2 else 0)
        }
        db.tasks().upsert(listOf(RawRecord(RecordKind.TASK, "t$id1", 1, task).toTask(nowMillis)))
        val id2 = BusinessId.occurrenceId(id1, (start ?: LocalDate.undatedStart).iso)
        val occ = buildJsonObject {
            put("id1", id1); put("id2", id2)
            put("startTime", (start ?: LocalDate.undatedStart).iso); put("endTime", (end ?: LocalDate.undatedStart).iso)
            put("validStartTime", from); put("validEndTime", to); put("completedCount", 0); put("isFinish", 0); put("recentFinishedTime", "")
        }
        db.showTasks().upsert(listOf(RawRecord(RecordKind.SHOW_TASK, "o$id1", 1, occ).toShowTask(nowMillis)))
        db.outbox().add(OutboxEntity(kind = "Task", cloudId = "t$id1", op = "create", payload = task.toString(), createdAt = nowMillis))
    }

    override suspend fun addFocus(input: FocusInput, today: LocalDate, endTime: String) {
        val time = FocusCodec.identifier(input.startedAtMillis)
        val attrs = buildJsonObject {
            put("time", time); put("date", today.iso); put("goodCount", input.goodCount); put("badCount", input.badCount)
            put("minutes", input.minutes); put("log", FocusCodec.createLog(input.title, input.link, endTime))
        }
        db.tomatoes().upsert(listOf(RawRecord(RecordKind.TOMATO, "f$time", 1, attrs).toTomato(input.startedAtMillis)))
    }
}

private suspend fun AppDatabase.showTasksOf(id1: String): List<ShowTaskEntity> =
    showTasks().byTask(id1)

// ---- entity <-> RawRecord ----
private fun attrs(raw: String): JsonObject = Jsons.parseObject(raw) ?: JsonObject(emptyMap())

fun TaskEntity.toRaw() = RawRecord(RecordKind.TASK, cloudId, version, attrs(rawAttributes))
fun ShowTaskEntity.toRaw() = RawRecord(RecordKind.SHOW_TASK, cloudId, version, attrs(rawAttributes))
fun FavoritesEntity.toRaw() = RawRecord(RecordKind.FAVORITES, cloudId, version, attrs(rawAttributes))
fun TomatoEntity.toRaw() = RawRecord(RecordKind.TOMATO, cloudId, version, attrs(rawAttributes))

private fun RawRecord.a(): JsonObject = attributes ?: JsonObject(emptyMap())
fun RawRecord.toTask(now: Long, old: TaskEntity? = null) = TaskEntity(
    cloudId, version, old?.createdTime ?: now, now, old?.syncedAt, a().toString(),
    a().identifier("id1") ?: "", a().identifier("id3") ?: "1", a().string("taskTitle") ?: "",
)
fun RawRecord.toShowTask(now: Long, old: ShowTaskEntity? = null) = ShowTaskEntity(
    cloudId, version, old?.createdTime ?: now, now, old?.syncedAt, a().toString(),
    a().identifier("id2") ?: "", a().identifier("id1") ?: "", a().string("startTime"),
)
fun RawRecord.toFavorites(now: Long) = FavoritesEntity(
    cloudId, version, now, now, null, a().toString(), a().identifier("id3") ?: "", a().string("favoritesName") ?: "",
)
fun RawRecord.toTomato(now: Long) = TomatoEntity(
    cloudId, version, now, now, null, a().toString(), a().identifier("time") ?: "", a().string("date") ?: "",
)
