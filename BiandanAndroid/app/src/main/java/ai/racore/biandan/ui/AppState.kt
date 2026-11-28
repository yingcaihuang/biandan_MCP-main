package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.data.AppSettings
import ai.racore.biandan.data.DataSource
import ai.racore.biandan.data.DeleteScope
import ai.racore.biandan.data.SettingsStore
import ai.racore.biandan.shell.Tab
import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

enum class Page { None, Settings, Diagnostics }
class AppState(private val source: DataSource, private val scope: CoroutineScope, private val settingsStore: SettingsStore? = null) {
    val today: LocalDate = LocalDate.fromEpochDays(java.time.LocalDate.now().toEpochDay().toInt())
    var snapshot by mutableStateOf(DataSnapshot())
        private set
    var tab by mutableStateOf(Tab.List)
    var view: SidebarItem by mutableStateOf(SidebarItem.All)
    var detailId by mutableStateOf<String?>(null)
    /** Occurrence whose quick-action panel is open. */
    var panelId by mutableStateOf<String?>(null)
    var composing by mutableStateOf<NewTaskPreset?>(null)
    var panelOpen by mutableStateOf(false)
    var session by mutableStateOf<PomodoroSession?>(null)
        private set
    /** Bumped when an action should buzz (complete, delete); the shell turns it into haptic feedback. */
    var hapticTick by mutableIntStateOf(0)
    fun buzz() { hapticTick++ }
    var now by mutableLongStateOf(System.currentTimeMillis())
    var toast by mutableStateOf<String?>(null)
    var page by mutableStateOf(Page.None)

    var settings by mutableStateOf(AppSettings())
        private set
    /** Minute of the day, so the conflict list only recomputes when the minute changes. */
    private val nowMinute by derivedStateOf {
        java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { it.hour * 60 + it.minute }
    }
    val conflicts: List<ScheduleConflictGroup> by derivedStateOf { ScheduleConflicts.upcoming(snapshot, today, nowMinute) }
    /** Dot timeline expanded state (Swift IOSTimelinePrefs.expanded); null until the user toggles it. */
    var timelineExpanded by mutableStateOf<Boolean?>(null)
    init {
        scope.launch { source.snapshot.collect { snapshot = it } }
        settingsStore?.let { store -> scope.launch { store.settings.collect { settings = it } } }
    }
    fun createList(name: String, colorIndex: Int) = run { source.createList(name.trim(), colorIndex, System.currentTimeMillis()) }
    fun timelineEnabled(page: TimelinePrefs.Page): Boolean = when (page) {
        TimelinePrefs.Page.LIST -> settings.timelineList
        TimelinePrefs.Page.CALENDAR -> settings.timelineCalendar
        TimelinePrefs.Page.QUADRANT -> settings.timelineQuadrant
    } ?: true

    val counts: SidebarCounts get() = snapshot.counts(today, settings.weekStart)

    fun itemsFor(item: SidebarItem): List<OccurrenceItem> {
        val s = snapshot
        val raw = when (item) {
            SidebarItem.Today -> s.items(OccurrenceQuery(today, today))
            SidebarItem.Next7 -> s.items(OccurrenceQuery(today, today.plusDays(6)))
            SidebarItem.Important -> s.items(OccurrenceQuery(important = true, includeUndated = true))
            SidebarItem.Undated -> s.items(OccurrenceQuery(includeUndated = true)).filter { it.task.undated }
            SidebarItem.Collected -> s.items(OccurrenceQuery(collected = true, includeUndated = true))
            SidebarItem.Completed -> s.items(OccurrenceQuery(status = QueryStatus.COMPLETED))
            SidebarItem.Abandoned -> s.items(OccurrenceQuery(status = QueryStatus.ABANDONED, includeUndated = true))
            SidebarItem.Conflicts -> emptyList()
            is SidebarItem.List -> s.items(OccurrenceQuery(listId = item.id3, includeUndated = true))
            else -> s.items(OccurrenceQuery(includeUndated = true))
        }
        return OverdueFilter.apply(raw, item, today)
    }

    fun viewTitle(): String = when (val v = view) {
        SidebarItem.All -> "全部待办"
        is SidebarItem.List -> snapshot.list(v.id3)?.displayName ?: "分类"
        else -> v.title
    }

    fun select(item: SidebarItem) {
        when (item) {
            SidebarItem.Calendar -> tab = Tab.Calendar
            SidebarItem.Quadrant -> tab = Tab.Quadrant
            else -> { view = item; tab = Tab.List }
        }
    }

    // ---- mutations ----
    private fun run(block: suspend () -> Unit) {
        scope.launch {
            try { block() }
            catch (e: ai.racore.biandan.data.ReadOnlyModeException) { toast = e.message }
            catch (e: TaskInputException) { toast = e.message }
            catch (e: RecurrenceError) { toast = e.message }
        }
    }
    fun toggleDone(i: OccurrenceItem) = run { source.setCompleted(i.id, i.status != OccurrenceStatus.COMPLETED, today) }
    fun abandon(i: OccurrenceItem) = run { source.abandon(i.id) }
    fun progress(i: OccurrenceItem) = run { source.addProgress(i.id, today) }
    fun setQuadrant(taskId: String, q: Quadrant) = run { source.setQuadrant(taskId, q.isImportant, q.isUrgent) }
    fun toggleCollected(i: OccurrenceItem) = run { source.setCollected(i.task.id1, !i.task.collected) }
    fun setList(taskId: String, listId: String) = run { source.setList(taskId, listId) }
    fun reschedule(taskId: String, date: LocalDate) = run { source.reschedule(taskId, date) }
    fun updateText(taskId: String, title: String, remark: String) = run { source.updateText(taskId, title, remark) }
    fun addTask(input: CreateTaskInput) = run { source.addTask(input, System.currentTimeMillis()) }
    /** Moves just this occurrence of a repeating task, or the whole task when it does not repeat. */
    fun rescheduleItem(i: OccurrenceItem, date: LocalDate) = run {
        if (i.task.isRepeating) source.rescheduleOccurrence(i.id, date) else source.reschedule(i.task.id1, date)
    }
    fun clearSchedule(taskId: String) = run { source.clearSchedule(taskId) }
    fun delete(i: OccurrenceItem, scope: DeleteScope?) = run {
        source.deleteTask(i.task.id1, scope, i.id, i.occurrence.startDate, System.currentTimeMillis())
    }
    /** Creates a list and then runs [after] with its id (used by 新建分类 in the move-to-list menus). */
    fun createListThen(name: String, colorIndex: Int, after: (String) -> Unit) = run { after(source.createList(name.trim(), colorIndex, System.currentTimeMillis())) }
    /** Applies the edit sheet's changes in order; stops at the first refusal (the toast shows why). */
    fun applyEdit(i: OccurrenceItem, ops: List<EditOp>, onDone: () -> Unit) {
        val id = i.task.id1
        run {
            for (op in ops) when (op) {
                is EditOp.Text -> source.updateText(id, op.title, op.remark)
                is EditOp.SetQuadrant -> source.setQuadrant(id, op.important, op.urgent)
                is EditOp.SetList -> source.setList(id, op.listId)
                is EditOp.SetCollected -> source.setCollected(id, op.collected)
                is EditOp.Subtasks -> source.setSubtasks(id, op.titles)
                is EditOp.Reminder -> source.setReminder(id, op.date, op.clock)
                is EditOp.Repeat -> source.setRepeat(id, op.rule, op.endDate, settings.weekStart, settings.chinaMakeup, today, System.currentTimeMillis())
                is EditOp.Location -> source.setLocation(id, op.place.name, op.place.latitude, op.place.longitude)
            }
            onDone()
        }
    }
    fun weekStart(): Int = settings.weekStart
    fun chinaMakeup(): Boolean = settings.chinaMakeup

    // ---- pomodoro ----
    fun startFocus(minutes: Int, title: String, item: OccurrenceItem?) {
        val link = item?.let { FocusLink(it.id, it.task.id3.toIntOrNull() ?: 1, it.task.taskTitle) }
        val t = System.currentTimeMillis()
        now = t
        session = PomodoroSession.create(t, minutes, title.ifBlank { item?.task?.taskTitle ?: "专注" }, link)
        toast = "已开始 $minutes 分钟专注"
    }
    fun pauseOrResume() {
        val s = session ?: return
        val t = System.currentTimeMillis()
        session = if (s.isPaused) s.resume(t) else s.pause(t)
    }
    fun finishFocus(completed: Boolean) {
        val s = session ?: return
        val t = System.currentTimeMillis()
        session = null
        panelOpen = false
        val rec = s.record(t, completed) ?: return
        val end = "%s %s".format(today.iso, java.time.LocalTime.now().withNano(0).toString().let { if (it.length == 5) "$it:00" else it })
        run { source.addFocus(rec, today, end) }
    }
    fun tick() {
        now = System.currentTimeMillis()
        val s = session ?: return
        if (!s.isPaused && s.isFinished(now)) finishFocus(true)
    }
}
