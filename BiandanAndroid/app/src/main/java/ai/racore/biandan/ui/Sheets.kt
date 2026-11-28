package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ComposeSheet(st: AppState, preset: NewTaskPreset) {
    var text by remember { mutableStateOf("") }
    var listId by remember { mutableStateOf(preset.listId) }
    var important by remember { mutableStateOf(preset.important) }
    var urgent by remember { mutableStateOf(preset.urgent) }
    val lists = st.snapshot.lists
    val draft = remember(text, lists) { QuickAddParser.parse(text, st.today, 0, lists.map { ListRef(it.id3, it.displayName) }) }
    ModalBottomSheet(onDismissRequest = { st.composing = null }, containerColor = BackgroundTop) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("新建待办", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("例如：明天下午3点开会 重要 工作") },
            )
            // live QuickAdd preview
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (draft.title.isNotEmpty()) Chip("标题：${draft.title}", selected = true)
                if (draft.dateSet) Chip(draft.date?.shortTitle ?: "无日期", selected = true)
                draft.startTime?.let { Chip(it.shortText + (draft.endTime?.let { e -> "-" + e.shortText } ?: ""), selected = true) }
                draft.repeatText?.let { Chip(it, selected = true) }
                if (draft.habit) Chip("打卡", selected = true)
                if (draft.important == true) Chip("重要", selected = true, color = DangerRed)
                if (draft.urgent == true) Chip("紧急", selected = true, color = DangerRed)
                draft.listId?.let { id -> Chip(st.snapshot.list(id)?.displayName ?: id, selected = true) }
            }
            Text("分类", color = InkSecondary, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                lists.forEach { Chip(it.displayName, selected = (draft.listId ?: listId) == it.id3, onClick = { listId = it.id3 }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("重要", selected = draft.important ?: important, onClick = { important = !important }, color = DangerRed)
                Chip("紧急", selected = draft.urgent ?: urgent, onClick = { urgent = !urgent }, color = DangerRed)
            }
            Button(
                onClick = {
                    QuickAddParser.input(draft, NewTaskPreset(listId, important, urgent, preset.date))?.let { st.addTask(it); st.composing = null }
                },
                enabled = draft.title.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent),
            ) { Text("添加", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ItemSheet(st: AppState, id: String) {
    val item = st.snapshot.item(id)
    if (item == null) { st.detailId = null; return }
    var title by remember(id) { mutableStateOf(item.task.taskTitle) }
    var remark by remember(id) { mutableStateOf(item.task.content.remark) }
    val done = item.status == OccurrenceStatus.COMPLETED
    ModalBottomSheet(onDismissRequest = { st.detailId = null }, containerColor = BackgroundTop) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("标题") }, singleLine = true)
            OutlinedTextField(remark, { remark = it }, Modifier.fillMaxWidth(), label = { Text("备注") })
            Text(scheduleText(item, st.today), color = InkSecondary)
            Text("象限", color = InkSecondary, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Quadrant.entries.forEach { q -> Chip(q.title, selected = item.task.quadrant == q, color = quadrantColor(q), onClick = { st.setQuadrant(item.task.id1, q) }) }
            }
            Text("分类", color = InkSecondary, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                st.snapshot.lists.forEach { l -> Chip(l.displayName, selected = item.task.id3 == l.id3, onClick = { st.setList(item.task.id1, l.id3) }) }
            }
            Text("快捷操作", color = InkSecondary, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (done) "恢复为待完成" else "完成", onClick = { st.toggleDone(item) })
                Chip(if (item.task.collected) "取消收藏" else "收藏", onClick = { st.toggleCollected(item) })
                Chip("改到明天", onClick = { st.reschedule(item.task.id1, st.today.plusDays(1)) })
                Chip("改到今天", onClick = { st.reschedule(item.task.id1, st.today) })
                if (item.status == OccurrenceStatus.PENDING) Chip("放弃", color = DangerRed, onClick = { st.abandon(item); st.detailId = null })
                Chip("专注 25 分钟", onClick = { st.startFocus(25, "", item); st.detailId = null })
            }
            Button(
                onClick = { st.updateText(item.task.id1, title.trim().ifEmpty { item.task.taskTitle }, remark); st.detailId = null },
                modifier = Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent),
            ) { Text("保存", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PomodoroPanel(st: AppState) {
    val s = st.session
    if (s == null) { st.panelOpen = false; return }
    var confirm by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = { st.panelOpen = false }, containerColor = BackgroundTop) {
        Column(Modifier.fillMaxWidth().padding(20.dp).padding(bottom = 24.dp).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(s.title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(PomodoroSession.clock(s.remaining(st.now)), fontSize = 52.sp, fontWeight = FontWeight.ExtraBold, color = if (s.isPaused) InkSecondary else BiandanAccent)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ st.pauseOrResume() }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text(if (s.isPaused) "继续" else "暂停") }
                OutlinedButton({ confirm = true }) { Text("结束") }
                TextButton({ st.tab = ai.racore.biandan.shell.Tab.Pomodoro; st.panelOpen = false }) { Text("打开番茄钟页") }
            }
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
