package ai.racore.biandan.data

import ai.racore.biandan.core.TaskContent
import ai.racore.biandan.core.TaskGoal
import ai.racore.biandan.core.TaskInputException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** Swift: DeleteScope (Sync/BiandanService+Tasks.swift). */
enum class DeleteScope { OCCURRENCE, FUTURE_PENDING, SERIES }

/** The occurrence fields a delete plan needs. */
data class OccurrenceRow(val id2: String, val startTime: String, val validStartTime: String, val finished: Boolean, val completedCount: Int = 0)

class DeletePlan(val occurrenceIds: List<String>, val deleteTask: Boolean)

/** Pure planning for writes, so the rules are unit-tested without a database. */
object WritePlans {
    /**
     * Port of `planDelete`. [nowDate] / [nowClock] ("yyyy-MM-dd", "HH:mm:ss") are the cut-off of FUTURE_PENDING when [fromDate] is null.
     * The task definition goes with its last occurrence, so no invisible empty task is left behind.
     */
    fun planDelete(
        repeating: Boolean, scope: DeleteScope?, instances: List<OccurrenceRow>, occurrenceId: String?,
        fromDate: String?, nowDate: String, nowClock: String,
    ): DeletePlan {
        if (repeating && scope == null) throw TaskInputException("删除重复任务需要选择范围：仅本次、本次及之后未完成的，或整个系列。")
        if ((occurrenceId != null) != (scope == DeleteScope.OCCURRENCE) || (fromDate != null && scope != DeleteScope.FUTURE_PENDING)) {
            throw TaskInputException("「仅本次」需要指定实例；起始日期只用于「本次及之后」。")
        }
        var deleteParent = scope == null || scope == DeleteScope.SERIES || (!repeating && scope == DeleteScope.OCCURRENCE)
        var chosen = instances
        if (scope == DeleteScope.OCCURRENCE) {
            chosen = instances.filter { it.id2 == occurrenceId }
            if (chosen.isEmpty() && !repeating && instances.isNotEmpty()) throw TaskInputException("指定的实例不属于这个任务。")
        }
        if (repeating && scope == DeleteScope.OCCURRENCE && chosen.isNotEmpty() && chosen.size == instances.size) deleteParent = true
        if (scope == DeleteScope.FUTURE_PENDING) {
            val from = (fromDate ?: nowDate) to (if (fromDate != null) "00:00:00" else nowClock)
            chosen = instances.filter { !it.finished && compare(it.startTime, it.validStartTime, from) >= 0 }
            deleteParent = chosen.isNotEmpty() && chosen.size == instances.size
        }
        if (deleteParent && scope == DeleteScope.OCCURRENCE && chosen.size != instances.size) throw TaskInputException("还有其他实例，请选择删除整个系列。")
        return DeletePlan(chosen.map { it.id2 }, deleteParent)
    }

    private fun compare(date: String, clock: String, to: Pair<String, String>): Int {
        val c = date.compareTo(to.first)
        return if (c != 0) c else clock.compareTo(to.second)
    }

    /** Task-level fields after the occurrence set changed: finished only when every remaining occurrence is done or abandoned. */
    fun summaryFinished(remaining: List<OccurrenceRow>): Boolean =
        remaining.isNotEmpty() && remaining.none { !it.finished && it.completedCount >= 0 }

    /**
     * Port of `editTaskGoal` for the subtask list. Returns the changes to `taskContent` / `unitTimeNumber`.
     * With progress recorded the mode cannot switch (checklist <-> count) and existing items cannot be reordered or removed.
     */
    fun subtaskChanges(
        remark: String, oldContent: TaskContent, oldGoal: TaskGoal, titles: List<String>, hasProgress: Boolean,
    ): Map<String, JsonElement> {
        val clean = titles.map { it.trim() }
        if (clean.size > 20 || clean.any { it.isEmpty() }) throw TaskInputException("子任务最多 20 项，且不能为空。")
        if (hasProgress) {
            if (oldGoal.isChecklist != clean.isNotEmpty()) throw TaskInputException("已有进度，不能在子任务和目标次数之间切换。")
            if (clean.take(oldContent.subtasks.size) != oldContent.subtasks) throw TaskInputException("已有进度，不能调整或删除原有子任务。")
        }
        val goal = if (clean.isEmpty()) TaskGoal.Count(1) else TaskGoal.forSubtaskCount(clean.size)
        val content = if (remark.isEmpty() && clean.isEmpty() && oldContent.attachments.isEmpty()) ""
        else oldContent.copy(remark = remark, subtasks = clean).encoded()
        return mapOf("taskContent" to JsonPrimitive(content), "unitTimeNumber" to JsonPrimitive(goal.raw))
    }

    /** `isRemind` bit 1 = time reminder. A null [date]/[clock] clears only the time bit and keeps the location bit. */
    fun reminderChanges(currentFlags: Int, date: String?, clock: String?): Map<String, JsonElement> {
        if ((date == null) != (clock == null)) throw TaskInputException("提醒日期和时刻需要一起设置。")
        return if (date == null) mapOf("isRemind" to JsonPrimitive(currentFlags and 1.inv()))
        else mapOf("isRemind" to JsonPrimitive(currentFlags or 1), "remindDate" to JsonPrimitive(date), "remindTime" to JsonPrimitive(clock))
    }

    /** `favoritesColor` for a new list: next sort index after [existingRaw] values. */
    fun newListColor(existingRaw: List<Int>, colorIndex: Int): Int {
        if (colorIndex !in 0..24) throw TaskInputException("颜色索引应在 0–24 之间。")
        return ((existingRaw.maxOfOrNull { Math.floorDiv(it, 100) } ?: 0) + 1) * 100 + colorIndex
    }
}
