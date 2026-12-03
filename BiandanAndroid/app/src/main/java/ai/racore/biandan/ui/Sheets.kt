package ai.racore.biandan.ui
import ai.racore.biandan.core.*
import ai.racore.biandan.data.DeleteScope
import ai.racore.biandan.theme.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
/** A bottom sheet that refuses to close while [dirty]; closing then asks 放弃修改？ first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuardedSheet(dirty: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val isDirty by rememberUpdatedState(dirty)
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= ai.racore.biandan.shell.LayoutMode.COLLAPSED_MIN_DP
    if (wide) {
        // Tablet: a centred dialog instead of a bottom sheet (Swift: centred form sheet on iPad).
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { if (isDirty) asking = true else onClose() },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp), color = BackgroundTop, modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(0.9f).heightIn(max = 760.dp).fillMaxHeight(0.88f)) {
                Column(Modifier.fillMaxSize().padding(top = 16.dp), content = content)
            }
        }
    } else {
        val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { target ->
            if (target == SheetValue.Hidden && isDirty) { asking = true; false } else true
        })
        ModalBottomSheet(onDismissRequest = { if (isDirty) asking = true else onClose() }, sheetState = state, containerColor = BackgroundTop, content = content)
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text("放弃修改？") },
        text = { Text("已填写的内容不会保存。") },
        confirmButton = { TextButton({ asking = false; onClose() }) { Text("放弃", color = DangerRed) } },
        dismissButton = { TextButton({ asking = false }) { Text("继续编辑") } },
    )
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposeSheet(st: AppState, preset: NewTaskPreset) {
    var text by remember { mutableStateOf("") }
    var listId by remember { mutableStateOf(preset.listId) }
    var important by remember { mutableStateOf(preset.important) }
    var urgent by remember { mutableStateOf(preset.urgent) }
    var extras by remember { mutableStateOf(ComposeExtras()) }
    var pickDate by remember { mutableStateOf(false) }
    val lists = st.snapshot.lists
    val draft = remember(text, lists) { QuickAddParser.parse(text, st.today, st.weekStart(), lists.map { ListRef(it.id3, it.displayName) }) }
    val base = NewTaskPreset(listId, important, urgent, preset.date)
    val input = remember(draft, base, extras) {
        ComposeLogic.build(draft, base, extras, st.today, st.weekStart(), st.chinaMakeup())?.also {
            // chips override the parsed values, so they are applied on top of the quick-add result
            if (draft.listId == null) it.listId = listId
            if (draft.important == null) it.important = important
            if (draft.urgent == null) it.urgent = urgent
        }
    }
    val problem = input?.let { ComposeLogic.problem(it) }
    val dirty = ComposeLogic.isDirty(text, extras, preset, important, urgent, listId)
    GuardedSheet(dirty, onClose = { st.composing = null }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("新建待办", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("例如：明天下午3点开会 重要 工作") },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (draft.title.isNotEmpty()) Chip("标题：${draft.title}", selected = true)
                if (draft.dateSet) Chip(draft.date?.shortTitle ?: "无日期", selected = true)
                draft.startTime?.let { Chip(it.shortText + (draft.endTime?.let { e -> "-" + e.shortText } ?: ""), selected = true) }
                draft.repeatText?.let { Chip(it, selected = true) }
                if (draft.habit) Chip("打卡", selected = true)
            }
            SectionLabel("日期")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickDates.Choice.entries.forEach { c ->
                    val d = QuickDates.date(c, st.today)
                    val on = if (c == QuickDates.Choice.NONE) extras.undated else d != null && extras.date == d
                    Chip(c.title, selected = on, onClick = {
                        extras = if (on) extras.copy(date = null, undated = false) else extras.copy(date = d, undated = d == null)
                    })
                }
                Chip(extras.date?.takeIf { d -> QuickDates.Choice.entries.none { QuickDates.date(it, st.today) == d } }?.iso ?: "选择日期…", selected = false, onClick = { pickDate = true })
            }
            SectionLabel("分类")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // 还没有「工作」时最前面是待建的「工作」；「未分类」排最后。
                st.snapshot.newTaskChoiceLists.forEach { Chip(it.displayName, selected = st.snapshot.resolvedListId(draft.listId ?: listId) == it.id3, onClick = { listId = it.id3 }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("重要", selected = draft.important ?: important, onClick = { important = !important }, color = DangerRed)
                Chip("紧急", selected = draft.urgent ?: urgent, onClick = { urgent = !urgent }, color = DangerRed)
            }
            val start = input?.startDate
            RepeatEditor(extras.repeat, start) { extras = extras.copy(repeat = it) }
            ReminderEditor(extras.reminder, start, { extras = extras.copy(reminder = it) }, autoLabel = "默认")
            SubtaskEditor(extras.subtasks, null) { extras = extras.copy(subtasks = it) }
            PlaceEditor(extras.place) { extras = extras.copy(place = it) }
            problem?.let { Text(it, color = DangerRed, fontSize = 13.sp) }
            Button(
                onClick = { input?.let { st.addTask(it); st.composing = null } },
                enabled = input != null && problem == null, modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent),
            ) { Text("添加", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
    if (pickDate) DatePickerSheet(extras.date ?: st.today, { pickDate = false; extras = extras.copy(date = it, undated = false) }, { pickDate = false })
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemSheet(st: AppState, id: String) {
    val item = st.snapshot.item(id)
    if (item == null) { st.detailId = null; return }
    val task = item.task
    val initial = remember(id) { EditDraft.of(task) }
    var d by remember(id) { mutableStateOf(initial) }
    var deleting by remember { mutableStateOf(false) }
    var newList by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val done = item.status == OccurrenceStatus.COMPLETED
    val startClock = task.startClock?.takeUnless { it.hour == 0 && it.minute == 0 && task.endClock?.hour == 23 }
    val dirty = EditLogic.isDirty(initial, d)
    GuardedSheet(dirty, onClose = { st.detailId = null }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(d.title, { d = d.copy(title = it) }, Modifier.fillMaxWidth(), label = { Text("标题") }, singleLine = true)
            OutlinedTextField(d.remark, { d = d.copy(remark = it) }, Modifier.fillMaxWidth(), label = { Text("备注") })
            Text(scheduleText(item, st.today) + (if (task.isRepeating) "  ·  " + RuleSummary.describe(task) else ""), color = InkSecondary)
            SectionLabel("象限")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Quadrant.entries.forEach { q -> Chip(q.title, selected = d.quadrant == q, color = quadrantColor(q), onClick = { d = d.copy(important = q.isImportant, urgent = q.isUrgent) }) }
            }
            SectionLabel("分类")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                st.snapshot.choiceLists.forEach { l -> Chip(l.displayName, selected = d.listId == l.id3, onClick = { d = d.copy(listId = l.id3) }) }
                Chip("＋ 新建分类", onClick = { newList = true })
            }
            RepeatEditor(d.repeat, task.startDate.takeUnless { task.undated }) { d = d.copy(repeat = it) }
            ReminderEditor(d.reminder, task.startDate.takeUnless { task.undated }, { d = d.copy(reminder = it ?: ReminderChoice.None) })
            SubtaskEditor(d.subtasks, item.progress.takeIf { d.subtasks.isNotEmpty() }?.let { it.completedCount to it.targetCount }) { d = d.copy(subtasks = it) }
            PlaceEditor(d.place) { d = d.copy(place = it) }
            AttachmentList(task.content.attachments)
            SectionLabel("快捷操作")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (done) "恢复为待完成" else "完成", onClick = { st.toggleDone(item); st.buzz() })
                Chip(if (d.collected) "取消收藏" else "收藏", selected = d.collected, onClick = { d = d.copy(collected = !d.collected) })
                if (item.status == OccurrenceStatus.PENDING) Chip("放弃", color = DangerRed, onClick = { st.abandon(item); st.detailId = null })
                Chip("专注 25 分钟", onClick = { if (st.startFocus(25, "", item) !is PomodoroStartDecision.Blocked) st.detailId = null })
                Chip("复制标题", onClick = { clipboard.setText(AnnotatedString(task.taskTitle)); st.toast = "已复制标题" })
                Chip("删除", color = DangerRed, onClick = { deleting = true })
            }
            Button(
                onClick = {
                    val ops = EditLogic.diff(initial, d, task.startDate.takeUnless { task.undated }, startClock)
                    if (ops.isEmpty()) st.detailId = null else st.applyEdit(item, ops) { st.detailId = null }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent),
            ) { Text("保存", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
    if (deleting) DeleteDialog(st, item, onDismiss = { deleting = false }, onDeleted = { st.detailId = null })
    if (newList) ai.racore.biandan.shell.NewListDialog({ newList = false }) { name, color -> newList = false; st.createListThen(name, color) { d = d.copy(listId = it) } }
}
/** Delete confirmation. Repeating tasks ask for the scope first (this / this and later / all). */
@Composable
fun DeleteDialog(st: AppState, item: OccurrenceItem, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    fun go(scope: DeleteScope?) { st.delete(item, scope); st.buzz(); onDismiss(); onDeleted() }
    if (item.task.isRepeating) AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除重复待办") },
        text = {
            Column {
                TextButton({ go(DeleteScope.OCCURRENCE) }) { Text("只删除这一次", color = DangerRed) }
                TextButton({ go(DeleteScope.FUTURE_PENDING) }) { Text("删除这一次及以后未完成的", color = DangerRed) }
                TextButton({ go(DeleteScope.SERIES) }) { Text("删除整个系列", color = DangerRed) }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("取消") } },
    ) else AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除待办？") },
        text = { Text("删除后无法恢复。") },
        confirmButton = { TextButton({ go(null) }) { Text("删除", color = DangerRed) } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PomodoroPanel(st: AppState) {
    val s = st.session
    if (s == null) { st.panelOpen = false; return }
    var confirm by remember { mutableStateOf(false) }
    // 一打开就全部展开：面板里有小猫和大圆环，停在半展开时按钮会被挤到屏幕外。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // 平板横屏高度只有约 800dp，大圆环缩小一些，保证「继续 / 结束」一屏可见。
    val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 600
    val dialSize = if (short) 140.dp else 180.dp
    ModalBottomSheet(onDismissRequest = { st.panelOpen = false }, sheetState = sheetState, containerColor = BackgroundTop) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp).padding(bottom = 24.dp).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(s.title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (LocalMotion.current.pixelCatActive) PomodoroCatStrip(st, s, Modifier.fillMaxWidth().widthIn(max = 560.dp))
            Box(Modifier.size(dialSize), contentAlignment = Alignment.Center) {
                PomodoroDial(s.remainingFraction(st.now).toFloat(), PomodoroPalette.color(s, st.now), s.isPaused, dialSize, if (short) 10.dp else 12.dp)
                Text(PomodoroSession.clock(s.remaining(st.now)), fontSize = if (short) 32.sp else 40.sp, fontWeight = FontWeight.ExtraBold, color = if (s.isPaused) InkSecondary else InkColor)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ st.pauseOrResume() }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text(if (s.isPaused) "继续" else "暂停") }
                OutlinedButton({ confirm = true }) { Text("结束") }
                TextButton({ st.tab = ai.racore.biandan.shell.Tab.Pomodoro; st.panelOpen = false }) { Text("打开番茄钟页") }
            }
            s.link?.let { l -> TextButton({ st.panelOpen = false; st.detailId = l.occurrenceId }) { Text("查看关联事项") } }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("结束专注？") },
        text = { Text(if (s.canFinishEarly(st.now)) "提前结束会记录已专注的分钟数。" else "专注不足 1 分钟，不会记录。") },
        confirmButton = { TextButton({ confirm = false; st.finishFocus(false) }) { Text(if (s.canFinishEarly(st.now)) "提前结束并记录" else "放弃") } },
        dismissButton = { TextButton({ confirm = false }) { Text("取消") } },
    )
}

/** Shown when a start is refused because a pomodoro is already running or paused. */
@Composable
fun PomodoroBlockedDialog(st: AppState) {
    val s = st.session
    if (s == null) { st.startBlocked = false; return }
    AlertDialog(
        onDismissRequest = { st.startBlocked = false },
        title = { Text("无法开始番茄钟") },
        text = { Text(PomodoroStartGuard.blockedMessage(s.title, s.remaining(st.now), s.isPaused)) },
        confirmButton = { TextButton({ st.startBlocked = false; st.panelOpen = true }) { Text("查看当前番茄钟", color = BiandanAccent) } },
        dismissButton = { TextButton({ st.startBlocked = false }) { Text("取消") } },
        containerColor = BackgroundTop,
    )
}
