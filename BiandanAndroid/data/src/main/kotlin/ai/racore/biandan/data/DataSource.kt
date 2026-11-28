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
}
