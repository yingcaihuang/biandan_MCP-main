package ai.racore.biandan.data

import ai.racore.biandan.core.CreateTaskInput
import ai.racore.biandan.core.DataSnapshot
import ai.racore.biandan.core.FocusInput
import ai.racore.biandan.core.LocalDate
import ai.racore.biandan.core.LocalTime
import ai.racore.biandan.core.RepeatRule
import kotlinx.coroutines.flow.Flow

/** Swappable data boundary: Room today, a cloud-synced source later. */
interface DataSource {
    val snapshot: Flow<DataSnapshot>
    suspend fun setCompleted(occurrenceId: String, completed: Boolean, today: LocalDate)
    suspend fun abandon(occurrenceId: String)
    suspend fun addProgress(occurrenceId: String, today: LocalDate)
    suspend fun setQuadrant(taskId: String, important: Boolean, urgent: Boolean)
    suspend fun setCollected(taskId: String, collected: Boolean)
    suspend fun setList(taskId: String, listId: String)
    suspend fun reschedule(taskId: String, date: LocalDate)
    suspend fun updateText(taskId: String, title: String, remark: String)
    /** Creates the task (and its occurrences) and returns the new task id (id1). */
    suspend fun addTask(input: CreateTaskInput, nowMillis: Long): String
    suspend fun addFocus(input: FocusInput, today: LocalDate, endTime: String)
    /** Replaces the subtask list (also sets the checklist goal); [titles] empty returns to a plain count goal. */
    suspend fun setSubtasks(taskId: String, titles: List<String>)
    /** Sets the time reminder, or clears it when [date] and [clock] ("HH:mm:ss") are both null. */
    suspend fun setReminder(taskId: String, date: LocalDate?, clock: String?)
    /** Deletes occurrences (and the task with its last one) according to [scope]. Local-only records just disappear. */
    suspend fun deleteTask(taskId: String, scope: DeleteScope?, occurrenceId: String?, fromDate: LocalDate?, nowMillis: Long)
    /** Creates a list and returns its id3. */
    suspend fun createList(name: String, colorIndex: Int, nowMillis: Long): String
    /** Moves one occurrence to [date], keeping its length (repeating tasks: only this time). */
    suspend fun rescheduleOccurrence(occurrenceId: String, date: LocalDate)
    /** Sets the date window (and clock times; null = all day) of a task and every occurrence of it. Used when an imported event changed. */
    suspend fun setSchedule(taskId: String, start: LocalDate, end: LocalDate, startTime: LocalTime?, endTime: LocalTime?)
    /** Makes a non-repeating task undated. */
    suspend fun clearSchedule(taskId: String)
    /** Sets the place; [name] blank and [latitude] null clears it. Throws TaskInputException on bad input. */
    suspend fun setLocation(taskId: String, name: String?, latitude: Double?, longitude: Double?)
    /** Sets, changes or (rule null) removes the repeat rule, re-planning the open occurrences with core diffRecurrence. */
    suspend fun setRepeat(taskId: String, rule: RepeatRule?, endDate: LocalDate?, weekStart: Int, chinaMakeup: Boolean, today: LocalDate, nowMillis: Long)
}
