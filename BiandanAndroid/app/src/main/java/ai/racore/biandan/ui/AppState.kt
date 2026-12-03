package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.data.AppSettings
import ai.racore.biandan.data.DataSource
import ai.racore.biandan.data.DeleteScope
import ai.racore.biandan.data.PomodoroStateStore
import ai.racore.biandan.data.SecretNames
import ai.racore.biandan.data.SecretStore
import ai.racore.biandan.data.SettingsStore
import ai.racore.biandan.smartadd.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ai.racore.biandan.shell.Tab
import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

enum class Page { None, Settings, Diagnostics, Notifications, AiSettings, ImportHub, Stats }
/** Platform callbacks for a running pomodoro (service, notification, vibration). Absent in unit tests. */
interface FocusHooks {
    fun changed(session: PomodoroSession)
    fun ended(session: PomodoroSession, completed: Boolean)
}
class AppState(
    private val source: DataSource, private val scope: CoroutineScope, private val settingsStore: SettingsStore? = null,
    private val focusStore: PomodoroStateStore? = null, var focusHooks: FocusHooks? = null,
    private val secrets: SecretStore? = null, private val aiRunner: AiRunner? = null,
    private val aiUsageLog: AiUsageLog? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val today: LocalDate = LocalDate.fromEpochDays(java.time.LocalDate.now().toEpochDay().toInt())
    var snapshot by mutableStateOf(DataSnapshot())
        private set
    var tab by mutableStateOf(Tab.List)
    var view: SidebarItem by mutableStateOf(SidebarItem.All)
    var detailId by mutableStateOf<String?>(null)
    /** Occurrence whose quick-action panel is open. */
    var panelId by mutableStateOf<String?>(null)
    /** 「更多」面板上次停在哪个分段（改期 / 象限 / 分类 / 番茄钟）。 */
    var panelSegment by mutableStateOf(PanelSegment.Reschedule)
    var composing by mutableStateOf<NewTaskPreset?>(null)
    var panelOpen by mutableStateOf(false)
    /** 设置里恢复「+」默认位置后加一，让悬浮按钮重新读取。 */
    var fabResetTick by mutableStateOf(0)
    /** 日历页选中的日期；新建待办和番茄钟关联事项筛选都跟随它。 */
    var calendarSelected by mutableStateOf<LocalDate?>(null)
    /** 番茄钟页预选的关联事项 id（null = 自由专注）。 */
    var focusLinkId by mutableStateOf<String?>(null)
    /** 新建待办的默认日期：日历页取所选日，其余取今天。 */
    fun newTaskDate(): LocalDate = if (tab == Tab.Calendar) (calendarSelected ?: today) else today
    /** True while the "one pomodoro at a time" dialog is shown. */
    var startBlocked by mutableStateOf(false)
    /** 最近一次计满一个番茄的时间（epoch 毫秒）：番茄钟页的像素小猫据此开心一下（1 分钟内打开也算）。 */
    var lastPomodoroCompletedAt by mutableStateOf<Long?>(null)
    var session by mutableStateOf<PomodoroSession?>(null)
        private set
    /** Bumped when an action should buzz (complete, delete); the shell turns it into haptic feedback. */
    var hapticTick by mutableIntStateOf(0)
    fun buzz() { hapticTick++ }
    var now by mutableLongStateOf(System.currentTimeMillis())
    var toast by mutableStateOf<String?>(null)
    /** 番茄钟启动提示贴着的条目：(条目 id, 提示文字)。文字与当前 toast 一致时才生效。 */
    var toastAnchor by mutableStateOf<Pair<String, String>?>(null)
    /** 当前在屏幕上的、可显示锚定提示的条目 id。 */
    val visibleAnchors = mutableStateListOf<String>()
    /** 提示是否应显示在 [id] 这张卡片上。 */
    fun anchoredHere(id: String): Boolean = toast != null && toastAnchor == (id to toast)
    /** 全局横幅是否要显示：没有锚点，或锚点条目当前不可见。 */
    fun bannerVisible(): Boolean = toast != null && (toastAnchor?.let { it.second != toast || it.first !in visibleAnchors } ?: true)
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
    /** Smart add screen open. */
    var smartAdding by mutableStateOf(false)
    /** True when an AI key is stored in the Keystore (the key itself is never held in UI state). */
    var aiKeySet by mutableStateOf(false)
        private set
    init {
        aiKeySet = secrets?.get(SecretNames.AI_KEY).isNullOrEmpty().not()
        scope.launch { source.snapshot.collect { snapshot = it } }
        settingsStore?.let { store -> scope.launch { store.settings.collect { settings = it } } }
    }
    fun updateSettings(change: (AppSettings) -> AppSettings) { settingsStore?.let { store -> scope.launch { store.update(change) } } }

    // ---- 动画 ----
    /** 系统关了动画（动画时长缩放为 0）。由 SystemMotion 更新。 */
    var systemReduceMotion by mutableStateOf(false)
        private set
    /** 省电模式。由 SystemMotion 更新。 */
    var lowPowerMode by mutableStateOf(false)
        private set
    fun setSystemMotion(reduce: Boolean, lowPower: Boolean) {
        if (reduce != systemReduceMotion) systemReduceMotion = reduce
        if (lowPower != lowPowerMode) lowPowerMode = lowPower
    }
    /** 动画设置加系统状态（设置 › 动画）。 */
    val motion: MotionPrefs get() = MotionPrefs(
        level = MotionLevel.fromWire(settings.motionLevel),
        cardSpring = settings.motionCardSpring,
        celebrate = settings.motionCelebrate,
        liquidRing = settings.motionLiquidRing,
        pixelCat = settings.motionPixelCat,
        dialStyle = PomodoroDialStyle.fromWire(settings.pomodoroDialStyle),
        systemReduceMotion = systemReduceMotion,
        lowPower = lowPowerMode,
    )
    /** Local AI call records for 统计 › AI 识别 (counts and timings only). */
    fun aiUsageRecords(): List<AiUsageRecord> = aiUsageLog?.all() ?: emptyList()

    // ---- smart add / AI ----
    fun aiSettings(): AiExtractionSettings = AiConfig.resolve(settings, secrets?.get(SecretNames.AI_KEY))
    fun saveAiKey(key: String) {
        val k = key.trim()
        if (k.isEmpty()) return
        secrets?.put(SecretNames.AI_KEY, k)
        aiKeySet = true
    }
    fun clearAiKey() { secrets?.remove(SecretNames.AI_KEY); aiKeySet = false }
    suspend fun recognize(text: String): SmartAddResult {
        val ai = aiSettings()
        val lists = snapshot.lists.map { ListRef(it.id3, it.displayName) }
        return withContext(Dispatchers.IO) { SmartAddEngine.run(text, today, settings.weekStart, lists, ai, aiRunner) }
    }
    /** Settings "test connection": a user-readable line, never the key or the response body. */
    suspend fun testAi(): String {
        val ai = aiSettings()
        val runner = aiRunner ?: return "AI 不可用"
        if (ai.apiKey.isNullOrEmpty()) return "还没有填写 API Key"
        return withContext(Dispatchers.IO) {
            try { runner.test(ai, today) } catch (e: AiExtractionException) { e.message ?: "连接失败" }
        }
    }
    /** Creates the missing lists (reusing same-named ones), then the ticked tasks. Calls [onDone] with how many were added. */
    fun commitSmartAdd(candidates: List<ScheduleCandidate>, onDone: (Int) -> Unit) {
        scope.launch {
            var added = 0
            try {
                val plan = SmartAddEngine.commitPlan(candidates)
                val made = HashMap<String, String>()
                for ((name, color) in plan.newLists) {
                    val existing = snapshot.lists.firstOrNull { it.displayName == name && !it.isDefault }?.id3
                    made[name] = existing ?: source.createList(name, color, System.currentTimeMillis())
                }
                for (t in plan.tasks) {
                    val c = t.candidate.category
                    val listId = when (c) { is CandidateCategory.Existing -> c.id; is CandidateCategory.New -> made[t.newListName] ?: TodoList.DEFAULT_ID }
                    val input = t.candidate.toInput(listId) ?: continue
                    input.weekStart = settings.weekStart
                    source.addTask(input, System.currentTimeMillis())
                    added++
                }
            } catch (e: ai.racore.biandan.data.ReadOnlyModeException) { toast = e.message }
            catch (e: TaskInputException) { toast = e.message }
            catch (e: RecurrenceError) { toast = e.message }
            if (added > 0) { toast = "已添加 $added 条"; buzz() }
            onDone(added)
        }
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
    fun addTask(input: CreateTaskInput) = run {
        input.listId = ensureListId(input.listId)
        source.addTask(input, System.currentTimeMillis())
    }
    /** 待建分类（「n:工作」）→ 真实分类：有同名分类就用它，没有就新建一个（不切换侧栏）。普通 ID 原样返回。 */
    private suspend fun ensureListId(id: String): String {
        val name = TodoList.pendingName(id) ?: return id
        snapshot.lists.firstOrNull { !it.isDefault && it.displayName == name }?.let { return it.id3 }
        return source.createList(name, TodoList.pendingColorIndex(name), System.currentTimeMillis())
    }
    /** 新建待办的预设：在某个分类里新建就放进那个分类，否则默认「工作」（还没有时是待建的「n:工作」，添加时才新建）。 */
    fun newTaskPreset(date: LocalDate? = newTaskDate(), important: Boolean = false, urgent: Boolean = false): NewTaskPreset {
        val v = view
        val list = if (tab == Tab.List && v is SidebarItem.List && snapshot.list(v.id3) != null) v.id3 else snapshot.defaultTaskListId
        return NewTaskPreset(list, important, urgent, date)
    }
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
    private var ticker: kotlinx.coroutines.Job? = null
    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch { while (session != null) { kotlinx.coroutines.delay(1000); tick() } }
    }
    private fun persist(s: PomodoroSession?) {
        val store = focusStore ?: return
        scope.launch { if (s == null) store.clear() else store.save(s) }
    }
    /** Process-death recovery: reload the saved session; one that ran out while we were dead is recorded as completed. */
    suspend fun restoreFocus() {
        val saved = focusStore?.load() ?: return
        if (session != null) return
        session = saved
        now = clock()
        if (!saved.isPaused && saved.isFinished(now)) finishFocus(true) else { startTicker(); focusHooks?.changed(saved) }
    }
    /** Re-arms the foreground service while the app is visible (a restored session has no service yet). */
    fun resumeFocusService() { session?.let { focusHooks?.changed(it) } }
    /** Single entry for starting a pomodoro: starts, opens the panel for the same item, or raises [startBlocked]. */
    fun startFocus(minutes: Int, title: String, item: OccurrenceItem?): PomodoroStartDecision {
        val t0 = clock()
        val decision = PomodoroStartGuard.decide(session, t0, item?.id)
        when (decision) {
            PomodoroStartDecision.Start -> beginFocus(minutes, title, item)
            PomodoroStartDecision.ShowCurrent -> { now = t0; panelOpen = true }
            is PomodoroStartDecision.Blocked -> { now = t0; startBlocked = true; buzz() }
        }
        return decision
    }
    private fun beginFocus(minutes: Int, title: String, item: OccurrenceItem?) {
        val link = item?.let { FocusLink(it.id, it.task.id3.toIntOrNull() ?: 1, it.task.taskTitle) }
        val t = clock()
        now = t
        val s = PomodoroSession.create(t, minutes, title.ifBlank { item?.task?.taskTitle ?: "专注" }, link)
        session = s
        persist(s)
        val msg = "已开始 $minutes 分钟专注"
        toast = msg
        toastAnchor = item?.let { it.id to msg }
        buzz()
        startTicker()
        focusHooks?.changed(s)
    }
    fun pauseOrResume() {
        val s = session ?: return
        val t = clock()
        now = t
        val n = if (s.isPaused) s.resume(t) else s.pause(t)
        session = n
        persist(n)
        buzz()
        focusHooks?.changed(n)
    }
    fun finishFocus(completed: Boolean) {
        val s = session ?: return
        val t = clock()
        session = null
        panelOpen = false
        persist(null)
        focusHooks?.ended(s, completed)
        if (completed) { toast = "专注完成"; lastPomodoroCompletedAt = t; buzz() }
        val rec = s.record(t, completed) ?: return
        val end = "%s %s".format(today.iso, java.time.LocalTime.now().withNano(0).toString().let { if (it.length == 5) "$it:00" else it })
        run { source.addFocus(rec, today, end) }
    }
    fun tick() {
        now = clock()
        val s = session ?: return
        if (!s.isPaused && s.isFinished(now)) finishFocus(true)
    }
}
