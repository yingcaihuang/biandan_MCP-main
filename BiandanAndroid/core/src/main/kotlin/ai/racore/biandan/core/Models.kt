package ai.racore.biandan.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Swift: Core/Models.swift. Records carry only business attributes; transport metadata arrives with the data module (M3). */
enum class RecordKind(val wire: String, val businessKey: String) {
    TASK("Task", "id1"), SHOW_TASK("showTask", "id2"), FAVORITES("favorites", "id3"), TOMATO("tomato", "time");
    /** Swift: RecordKind.title (Sync/SyncEngine.swift), used in conflict messages. */
    val title: String get() = when (this) { TASK -> "待办定义"; SHOW_TASK -> "执行实例"; FAVORITES -> "分类"; TOMATO -> "专注记录" }
    companion object {
        /** Pull order: lists and tasks before occurrences and focus records. */
        val pullOrder: List<RecordKind> = listOf(FAVORITES, TASK, SHOW_TASK, TOMATO)
    }
}

class RawRecord(
    val kind: RecordKind,
    val cloudId: String,
    val version: Int? = null,
    val attributes: JsonObject? = null,
    val createdTime: String? = null,
    val editedTime: String? = null,
) {
    /** Business key value (id1 / id2 / id3 / time), normalized to decimal text. */
    val businessId: String? get() = attributes?.identifier(kind.businessKey)

    companion object {
        /**
         * Swift: RawRecord.normalize. Accepts `recordID`/`id` and `attributes` or `fields` (with `{value}` wrappers).
         * The cloud id stays a string when it arrives as one.
         */
        fun normalize(row: JsonElement, kind: RecordKind): RawRecord {
            val obj = row as? JsonObject ?: throw CloudException("unexpected record shape")
            val rawId = obj["recordID"]?.takeIf { it !is JsonNull } ?: obj["id"]
            val ident = rawId?.identifierString() ?: (rawId as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (ident.isNullOrEmpty()) throw CloudException("record has no id")
            val attributes: JsonObject? = when {
                obj["attributes"] is JsonObject -> obj["attributes"] as JsonObject
                obj["fields"] is JsonObject -> JsonObject((obj["fields"] as JsonObject).mapValues { (_, item) ->
                    (item as? JsonObject)?.get("value") ?: item
                })
                else -> null
            }
            val cloudId = (rawId as? JsonPrimitive)?.takeIf { it.isString }?.content ?: ident
            return RawRecord(kind, cloudId, obj.int("version"), attributes,
                obj["createdTime"]?.let { it.stringValue() ?: it.displayText() }, obj["editedTime"]?.let { it.stringValue() ?: it.displayText() })
        }
    }
}

class TodoList(val id3: String, val favoritesName: String, val favoritesColor: Int) {
    constructor(record: RawRecord) : this(
        record.attributes?.identifier("id3") ?: "",
        record.attributes?.string("favoritesName") ?: "",
        record.attributes?.int("favoritesColor") ?: 0,
    )

    val color: ListColor get() = ListColor.fromRaw(favoritesColor)
    val isDefault: Boolean get() = id3 == DEFAULT_ID

    /** Default list is always shown as 未分类. */
    val displayName: String get() = if (isDefault) "未分类" else favoritesName.ifEmpty { "未命名" }
    /** 待建分类（「n:工作」）：只在内存里，添加待办时才真正新建。 */
    val isPending: Boolean get() = pendingName(id3) != null

    companion object {
        const val DEFAULT_ID = "1"
        val synthesizedDefault = TodoList(DEFAULT_ID, "未分类", 0)

        // 新建时的默认分类（Swift Models.swift「新建时的默认分类」）：新建待办默认放进「工作」，不再默认「未分类」
        // （顺手一点就落进未分类，用户容易选错）。还没有「工作」时用待建 ID「n:工作」占位：界面照常显示「工作」，
        // 添加时 AppState.addTask 先按名字找同名分类，找不到才新建。「n:」开头的 ID 不会写进云端。
        // 数据层（CreateTaskInput / NewTaskPreset 的默认值）仍是「未分类」，只有界面入口用这条规则。
        const val PREFERRED_NAME = "工作"
        const val PENDING_PREFIX = "n:"
        fun pendingId(name: String): String = PENDING_PREFIX + name
        /** 待建分类的名字；普通分类 ID 返回 null。 */
        fun pendingName(id: String): String? =
            if (!id.startsWith(PENDING_PREFIX)) null else id.removePrefix(PENDING_PREFIX).trim().ifEmpty { null }
        val preferredPendingId: String get() = pendingId(PREFERRED_NAME)
        /** 新建分类的颜色：内置情景（「工作」等）用情景色，其余按名字散列。 */
        fun pendingColorIndex(name: String): Int =
            SceneCategories.scenes.firstOrNull { it.name == name }?.colorIndex ?: (((name.hashCode() % 10) + 10) % 10)
        fun pending(name: String): TodoList = TodoList(pendingId(name), name, pendingColorIndex(name))
        /** 默认分类：已有「工作」就用它，否则是待建的「n:工作」。 */
        fun defaultTaskListId(lists: List<ListRef>): String =
            lists.firstOrNull { it.id != DEFAULT_ID && it.name == PREFERRED_NAME }?.id ?: preferredPendingId
    }
}

enum class Quadrant(val title: String) {
    IMPORTANT_URGENT("重要且紧急"), IMPORTANT_NOT_URGENT("重要但不紧急"),
    NOT_IMPORTANT_URGENT("不重要但紧急"), NEITHER("不重要且不紧急");

    val isImportant: Boolean get() = this == IMPORTANT_URGENT || this == IMPORTANT_NOT_URGENT
    val isUrgent: Boolean get() = this == IMPORTANT_URGENT || this == NOT_IMPORTANT_URGENT

    companion object {
        fun of(important: Boolean, urgent: Boolean) = when {
            important && urgent -> IMPORTANT_URGENT
            important -> IMPORTANT_NOT_URGENT
            urgent -> NOT_IMPORTANT_URGENT
            else -> NEITHER
        }
    }
}

class TaskDef(record: RawRecord) {
    private val a: JsonObject = record.attributes ?: JsonObject(emptyMap())
    val id1: String = a.identifier("id1") ?: ""
    val taskTitle: String = a.string("taskTitle") ?: ""
    val taskContent: String = a.string("taskContent") ?: ""
    val id3: String = (a.identifier("id3") ?: TodoList.DEFAULT_ID).let { if ((it.toLongOrNull() ?: 1L) <= 1L) TodoList.DEFAULT_ID else it }
    val isCollectible: Int = a.int("isCollectible") ?: 0
    val isImportant: Int = a.int("isImportant") ?: 0
    val isUrgency: Int = a.int("isUrgency") ?: 0
    val startTime: String? = a.string("startTime")
    val endTime: String? = a.string("endTime")
    val isLoop: Int = a.int("isLoop") ?: 0
    val haveNoTime: Int = a.int("haveNoTime") ?: 0
    val unitTimeNumber: Int = a.int("unitTimeNumber") ?: 1
    val validStartTime: String = a.string("validStartTime") ?: "00:00:00"
    val validEndTime: String = a.string("validEndTime") ?: "23:59:59"
    val loopSet: Int = a.int("loopSet") ?: 0
    val loopBaseNumber: Int = a.int("loopBaseNumber") ?: 1
    val loopUnit: Int = a.int("loopUnit") ?: 0
    val loopDate: String = a.string("loopDate") ?: ""
    val duration: Int = a.int("duration") ?: 0
    val isRemind: Int = a.int("isRemind") ?: 0
    val remindDate: String? = a.string("remindDate")
    val remindTime: String? = a.string("remindTime")
    val isFinish: Int = a.int("isFinish") ?: 0
    val latitude: Double = a.double("latitude") ?: -1.0
    val longitude: Double = a.double("longitude") ?: -1.0
    val location: String = a.string("location") ?: ""

    val content: TaskContent get() = TaskContent.decode(taskContent)
    val goal: TaskGoal get() = TaskGoal.fromUnitTimeNumber(unitTimeNumber)
    val remindFlags: RemindFlags get() = RemindFlags(isRemind)
    val loopKind: LoopKind get() = LoopKind.fromRaw(isLoop)
    val unit: LoopUnit get() = LoopUnit.fromRaw(loopUnit)
    val loopDates: List<String> get() = loopDate.split(",").filter { it.isNotEmpty() }
    val important: Boolean get() = isImportant != 0
    val urgent: Boolean get() = isUrgency != 0
    val collected: Boolean get() = isCollectible != 0
    val completed: Boolean get() = isFinish != 0
    val undated: Boolean get() = haveNoTime != 0
    val isHabit: Boolean get() = isLoop >= 2
    val isRepeating: Boolean get() = isLoop != 0 || loopSet != 0
    val quadrant: Quadrant get() = Quadrant.of(important, urgent)
    val startDate: LocalDate? get() = LocalDate.parse(startTime)
    val endDate: LocalDate? get() = LocalDate.parse(endTime)
    val startClock: LocalTime? get() = LocalTime.parse(validStartTime)
    val endClock: LocalTime? get() = LocalTime.parse(validEndTime)
    val hasTimeReminder: Boolean get() = remindFlags.time
    val hasLocationReminder: Boolean get() = remindFlags.location
    val hasCoordinate: Boolean get() = !(latitude == -1.0 && longitude == -1.0)
    val hasLocation: Boolean get() = location.isNotEmpty() || hasCoordinate || hasLocationReminder

    fun matches(query: String): Boolean {
        val needle = query.trim(' ', '\t').lowercase()
        if (needle.isEmpty()) return true
        val decoded = content
        return (listOf(taskTitle, decoded.remark) + decoded.subtasks).any { it.lowercase().contains(needle) }
    }
}

enum class OccurrenceStatus(val wire: String, val title: String) {
    PENDING("pending", "待完成"), COMPLETED("completed", "已完成"), ABANDONED("abandoned", "已放弃")
}

class Occurrence(record: RawRecord) {
    private val a: JsonObject = record.attributes ?: JsonObject(emptyMap())
    val id2: String = a.identifier("id2") ?: ""
    val id1: String = a.identifier("id1") ?: ""
    val startTime: String? = a.string("startTime")
    val endTime: String? = a.string("endTime")
    val validStartTime: String = a.string("validStartTime") ?: "00:00:00"
    val validEndTime: String = a.string("validEndTime") ?: "23:59:59"
    val completedCount: Int = a.int("completedCount") ?: 0
    val recentFinishedTime: String = a.string("recentFinishedTime") ?: ""
    val isFinish: Int = a.int("isFinish") ?: 0

    /** Completed wins; otherwise `completedCount < 0` means abandoned. */
    val status: OccurrenceStatus
        get() = if (isFinish != 0) OccurrenceStatus.COMPLETED
        else if (completedCount < 0) OccurrenceStatus.ABANDONED else OccurrenceStatus.PENDING

    val completedAt: String? get() = if (status == OccurrenceStatus.COMPLETED && recentFinishedTime.isNotEmpty()) recentFinishedTime else null
    val completedDate: LocalDate? get() = completedAt?.let { LocalDate.parse(it.take(10)) }
    val startDate: LocalDate? get() = LocalDate.parse(startTime)
    val endDate: LocalDate? get() = LocalDate.parse(endTime)
    val startClock: LocalTime? get() = LocalTime.parse(validStartTime)
    val endClock: LocalTime? get() = LocalTime.parse(validEndTime)

    fun progress(goal: TaskGoal) = OccurrenceProgress.of(completedCount, goal)

    fun overlaps(start: LocalDate, end: LocalDate): Boolean {
        val first = startDate ?: return false
        val last = endDate ?: return false
        return first <= end && last >= start
    }
}

class FocusRecord(record: RawRecord) {
    private val a: JsonObject = record.attributes ?: JsonObject(emptyMap())
    val time: String = a.identifier("time") ?: ""
    val date: String = a.string("date") ?: ""
    val goodCount: Int = a.int("goodCount") ?: 0
    val badCount: Int = a.int("badCount") ?: 0
    val minutes: Double = a.double("minutes") ?: 0.0
    val log: String = a.string("log") ?: ""

    val parsedLog: FocusLog get() = FocusLog(log)
    val localDate: LocalDate? get() = LocalDate.parse(date)

    /** `time` is the start time in epoch milliseconds. */
    val startedAtMillis: Long? get() = time.toLongOrNull()
}
