package ai.racore.biandan.data
import ai.racore.biandan.core.CreateTaskInput
import ai.racore.biandan.core.DataSnapshot
import ai.racore.biandan.core.FocusInput
import ai.racore.biandan.core.LocalDate
import ai.racore.biandan.core.LocalTime
import ai.racore.biandan.core.RepeatRule
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
/** The `allowCloudWrites` flag. Off by default; while off nothing is ever sent to the cloud and the real mirror refuses edits. */
interface WriteSwitch { suspend fun isOn(): Boolean }
object WritesOff : WriteSwitch { override suspend fun isOn() = false }
private val Context.writeStore: DataStore<Preferences> by preferencesDataStore(name = "biandan_flags")
class DataStoreWriteSwitch(private val context: Context) : WriteSwitch {
    private val key = booleanPreferencesKey("allowCloudWrites")
    val enabled: Flow<Boolean> = context.writeStore.data.map { it[key] ?: false }
    override suspend fun isOn(): Boolean = enabled.first()
    suspend fun set(on: Boolean) { context.writeStore.edit { it[key] = on } }
}
/** Thrown (and shown as 只读模式，未修改任何数据) when an edit is attempted on the real mirror while writes are off. */
class ReadOnlyModeException : Exception("只读模式，未修改任何数据")
/**
 * Routes to the demo database when signed out and to the real mirror when signed in. On the real mirror every mutation
 * is refused unless [writes] is on, because the next full pull would silently overwrite a local-only edit.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SwitchingDataSource(
    private val demo: DataSource,
    private val real: DataSource,
    private val useReal: StateFlow<Boolean>,
    private val writes: WriteSwitch,
) : DataSource {
    override val snapshot: Flow<DataSnapshot> = useReal.flatMapLatest { if (it) real.snapshot else demo.snapshot }
    private suspend fun target(): DataSource {
        if (!useReal.value) return demo
        if (!writes.isOn()) throw ReadOnlyModeException()
        return real
    }
    override suspend fun setCompleted(occurrenceId: String, completed: Boolean, today: LocalDate) = target().setCompleted(occurrenceId, completed, today)
    override suspend fun abandon(occurrenceId: String) = target().abandon(occurrenceId)
    override suspend fun addProgress(occurrenceId: String, today: LocalDate) = target().addProgress(occurrenceId, today)
    override suspend fun setQuadrant(taskId: String, important: Boolean, urgent: Boolean) = target().setQuadrant(taskId, important, urgent)
    override suspend fun setCollected(taskId: String, collected: Boolean) = target().setCollected(taskId, collected)
    override suspend fun setList(taskId: String, listId: String) = target().setList(taskId, listId)
    override suspend fun reschedule(taskId: String, date: LocalDate) = target().reschedule(taskId, date)
    override suspend fun updateText(taskId: String, title: String, remark: String) = target().updateText(taskId, title, remark)
    override suspend fun addTask(input: CreateTaskInput, nowMillis: Long) = target().addTask(input, nowMillis)
    override suspend fun addFocus(input: FocusInput, today: LocalDate, endTime: String) = target().addFocus(input, today, endTime)
    override suspend fun setSubtasks(taskId: String, titles: List<String>) = target().setSubtasks(taskId, titles)
    override suspend fun setReminder(taskId: String, date: LocalDate?, clock: String?) = target().setReminder(taskId, date, clock)
    override suspend fun deleteTask(taskId: String, scope: DeleteScope?, occurrenceId: String?, fromDate: LocalDate?, nowMillis: Long) =
        target().deleteTask(taskId, scope, occurrenceId, fromDate, nowMillis)
    override suspend fun createList(name: String, colorIndex: Int, nowMillis: Long): String = target().createList(name, colorIndex, nowMillis)
    override suspend fun rescheduleOccurrence(occurrenceId: String, date: LocalDate) = target().rescheduleOccurrence(occurrenceId, date)
    override suspend fun setSchedule(taskId: String, start: LocalDate, end: LocalDate, startTime: LocalTime?, endTime: LocalTime?) = target().setSchedule(taskId, start, end, startTime, endTime)
    override suspend fun clearSchedule(taskId: String) = target().clearSchedule(taskId)
    override suspend fun setLocation(taskId: String, name: String?, latitude: Double?, longitude: Double?) = target().setLocation(taskId, name, latitude, longitude)
    override suspend fun setRepeat(taskId: String, rule: RepeatRule?, endDate: LocalDate?, weekStart: Int, chinaMakeup: Boolean, today: LocalDate, nowMillis: Long) =
        target().setRepeat(taskId, rule, endDate, weekStart, chinaMakeup, today, nowMillis)
}
