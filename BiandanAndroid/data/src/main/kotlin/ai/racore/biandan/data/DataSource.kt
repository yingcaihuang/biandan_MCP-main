package ai.racore.biandan.data

import ai.racore.biandan.core.CreateTaskInput
import ai.racore.biandan.core.DataSnapshot
import ai.racore.biandan.core.FocusInput
import ai.racore.biandan.core.LocalDate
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
    suspend fun addTask(input: CreateTaskInput, nowMillis: Long)
    suspend fun addFocus(input: FocusInput, today: LocalDate, endTime: String)
    /** Replaces the subtask list (also sets the checklist goal); [titles] empty returns to a plain count goal. */
    suspend fun setSubtasks(taskId: String, titles: List<String>)
    /** Sets the time reminder, or clears it when [date] and [clock] ("HH:mm:ss") are both null. */
    suspend fun setReminder(taskId: String, date: LocalDate?, clock: String?)
    /** Deletes occurrences (and the task with its last one) according to [scope]. Local-only records just disappear. */
    suspend fun deleteTask(taskId: String, scope: DeleteScope?, occurrenceId: String?, fromDate: LocalDate?, nowMillis: Long)
    /** Creates a list and returns its id3. */
    suspend fun createList(name: String, colorIndex: Int, nowMillis: Long): String
}
