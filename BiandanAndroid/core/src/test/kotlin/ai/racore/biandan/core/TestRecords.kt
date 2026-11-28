package ai.racore.biandan.core
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Shared builders for timeline/conflict tests (ported from the Swift test helpers). */
object TestRecords {
    fun raw(kind: RecordKind, id: String, vararg attrs: Pair<String, Any>) =
        RawRecord(kind, id, 1, JsonObject(attrs.associate { (k, v) -> k to if (v is Int) JsonPrimitive(v) else JsonPrimitive(v.toString()) }))

    fun rows(id: String, day: String, start: String, end: String, endDay: String? = null, done: Boolean = false,
             important: Boolean = false, remind: String? = null): Pair<RawRecord, RawRecord> {
        val last = endDay ?: day
        val taskAttrs = mutableListOf<Pair<String, Any>>(
            "id1" to id, "taskTitle" to "任务$id", "taskContent" to "", "id3" to 1, "startTime" to day, "endTime" to last,
            "haveNoTime" to 0, "isImportant" to (if (important) 1 else 0), "validStartTime" to start, "validEndTime" to end, "unitTimeNumber" to 1)
        if (remind != null) { taskAttrs += "isRemind" to 1; taskAttrs += "remindTime" to remind }
        val task = raw(RecordKind.TASK, "t$id", *taskAttrs.toTypedArray())
        val occ = raw(RecordKind.SHOW_TASK, "o$id", "id1" to id, "id2" to id, "startTime" to day, "endTime" to last,
            "validStartTime" to start, "validEndTime" to end, "completedCount" to (if (done) 1 else 0), "isFinish" to (if (done) 1 else 0),
            "recentFinishedTime" to (if (done) "$day 09:00:00" else ""))
        return task to occ
    }

    fun items(rows: List<Pair<RawRecord, RawRecord>>): List<OccurrenceItem> =
        DataSnapshot(tasks = rows.map { it.first }, occurrences = rows.map { it.second }).items(OccurrenceQuery(status = QueryStatus.ALL))

    fun item(id: String, day: String, start: String, end: String, endDay: String? = null, done: Boolean = false) =
        items(listOf(rows(id, day, start, end, endDay, done))).single()
}
