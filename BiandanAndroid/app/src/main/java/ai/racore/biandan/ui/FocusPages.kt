package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Ring(fraction: Float, color: Color, modifier: Modifier, strokeDp: Float = 10f) {
    Canvas(modifier) {
        val w = strokeDp.dp.toPx()
        drawArc(OutlineColor, 0f, 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
        drawArc(color, -90f, 360f * fraction, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** Header chip: countdown that is visible on every tab while a session runs. */
@Composable
fun PomodoroChip(st: AppState) {
    val s = st.session ?: return
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(CardColor).clickable { st.panelOpen = true }.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ring(s.progress(st.now).toFloat(), if (s.isPaused) InkSecondary else BiandanAccent, Modifier.size(22.dp), 3f)
        Spacer(Modifier.width(6.dp))
        Text(PomodoroSession.clock(s.remaining(st.now)), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (s.isPaused) InkSecondary else InkColor)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PomodoroPage(st: AppState) {
    val s = st.session
    var minutes by rememberSaveable { mutableIntStateOf(25) }
    var title by rememberSaveable { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    val linked = st.focusLinkId?.let { id -> st.itemsFor(SidebarItem.All).firstOrNull { it.id == id } }
    if (picking) FocusLinkPicker(st, { picking = false }) { st.focusLinkId = it?.id; picking = false }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
            if (s == null) {
                Ring(0f, BiandanAccent, Modifier.fillMaxSize(), 14f)
                Text("%02d:00".format(minutes), fontSize = 48.sp, fontWeight = FontWeight.ExtraBold)
            } else {
                Ring(s.progress(st.now).toFloat(), if (s.isPaused) InkSecondary else BiandanAccent, Modifier.fillMaxSize(), 14f)
                Text(PomodoroSession.clock(s.remaining(st.now)), fontSize = 48.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        if (s == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PomodoroSession.presets.forEach { Chip("$it 分钟", selected = it == minutes, onClick = { minutes = it }) } }
            Row(
                Modifier.fillMaxWidth().widthIn(max = 520.dp).clip(RoundedCornerShape(16.dp)).background(CardColor).clickable { picking = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("关联事项", color = InkSecondary, fontSize = 14.sp)
                Spacer(Modifier.width(12.dp))
                Text(linked?.task?.taskTitle ?: "自由专注（不关联）", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (linked != null) TextButton({ st.focusLinkId = null }) { Text("清除", color = BiandanAccent) }
            }
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().widthIn(max = 520.dp), singleLine = true, label = { Text("专注内容（可选）") })
            Button({ if (st.startFocus(minutes, title, linked) is PomodoroStartDecision.Start) st.focusLinkId = null }, Modifier.height(52.dp).widthIn(min = 200.dp), colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text("开始专注", fontSize = 17.sp) }
        } else {
            Text(s.title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ st.pauseOrResume() }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text(if (s.isPaused) "继续" else "暂停") }
                OutlinedButton({ st.panelOpen = true }) { Text("结束") }
            }
        }
        val today = st.snapshot.focusBetween(st.today, st.today)
        Text("今天 ${today.sumOf { it.goodCount }} 个番茄 · ${today.sumOf { it.minutes }.toInt()} 分钟", color = InkSecondary)
    }
}

@Composable
fun HabitPage(st: AppState) {
    // One card per habit task (Swift HabitStats.summaries), not one per daily occurrence.
    val habits = remember(st.snapshot) {
        HabitStats.summaries(st.snapshot.items(OccurrenceQuery(habit = true, status = QueryStatus.ALL, includeUndated = true)), st.today)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (habits.isEmpty()) item { Text("还没有打卡事项", color = InkSecondary) }
        items(habits, key = { it.id }) { h ->
            val color = listColorOf(st.snapshot, h.task.id3)
            Surface(shape = RoundedCornerShape(28.dp), color = CardColor, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(h.task.taskTitle, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${h.streakTitle} ${h.streak}", color = InkSecondary, fontSize = 14.sp)
                            Text("最长 ${h.best} · 共 ${h.total} 次", color = InkSecondary, fontSize = 12.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        h.recentDots(st.today, HabitSummary.DOT_DAYS).forEach { dot ->
                            Box(
                                Modifier.size(14.dp).clip(CircleShape).background(if (dot.checked) color else OutlineColor)
                                    .then(if (dot.isToday) Modifier.border(2.dp, BiandanAccent, CircleShape) else Modifier),
                            )
                        }
                    }
                    val cur = h.current
                    if (cur == null) Text("今天无需打卡 · 共打卡 ${h.total} 次", color = InkSecondary)
                    else {
                        val done = cur.status == OccurrenceStatus.COMPLETED
                        Button(
                            onClick = { if (cur.progress.targetCount > 1 && !done) st.progress(cur) else st.toggleDone(cur) },
                            colors = ButtonDefaults.buttonColors(containerColor = if (done) color else BiandanAccent),
                        ) { Text(if (done) "今日已打卡" else if (cur.progress.targetCount > 1) "打卡 ${cur.progress.completedCount}/${cur.progress.targetCount}" else "今日打卡", color = Color.White) }
                    }
                }
            }
        }
    }
}

enum class FocusLinkScope(val label: String) { Today("今天"), Next7("近 7 天"), CurrentView("当前视图"), CalendarDay("日历所选"), All("全部待办") }

/** 可关联的事项：只含待办中的，按标题搜索（忽略大小写）。 */
fun linkableItems(items: List<OccurrenceItem>, query: String): List<OccurrenceItem> {
    val q = query.trim()
    return items.filter { it.status == OccurrenceStatus.PENDING && (q.isEmpty() || it.task.taskTitle.contains(q, ignoreCase = true)) }
}

/** 番茄钟关联事项选择：按范围筛选并搜索，按开始日期分组。 */
@Composable
fun FocusLinkPicker(st: AppState, onDismiss: () -> Unit, onPick: (OccurrenceItem?) -> Unit) {
    var scope by remember { mutableStateOf(FocusLinkScope.Today) }
    var query by remember { mutableStateOf("") }
    val source = when (scope) {
        FocusLinkScope.Today -> st.itemsFor(SidebarItem.Today)
        FocusLinkScope.Next7 -> st.itemsFor(SidebarItem.Next7)
        FocusLinkScope.CurrentView -> st.itemsFor(st.view)
        FocusLinkScope.CalendarDay -> { val d = st.calendarSelected ?: st.today; st.snapshot.items(OccurrenceQuery(d, d)) }
        FocusLinkScope.All -> st.itemsFor(SidebarItem.All)
    }
    val items = linkableItems(source, query)
    val groups = items.groupBy { it.occurrence.startDate?.takeUnless { _ -> it.task.undated } }.toList().sortedWith(compareBy(nullsLast()) { it.first })
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BackgroundTop,
        title = { Text("选择关联事项") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FocusLinkScope.entries.forEach { sc -> Chip(if (sc == FocusLinkScope.CalendarDay) "日历所选 ${(st.calendarSelected ?: st.today).shortTitle}" else sc.label, selected = sc == scope, onClick = { scope = sc }) }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("搜索标题") })
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (items.isEmpty()) item { Text("没有可关联的待办", color = InkSecondary, modifier = Modifier.padding(vertical = 12.dp)) }
                    groups.forEach { (day, list) ->
                        item { Text(day?.shortTitle ?: "无日期", color = InkSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)) }
                        items(list, key = { it.id }) { it2 ->
                            Row(Modifier.fillMaxWidth().clickable { onPick(it2) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(listColorOf(st.snapshot, it2.task.id3)))
                                Spacer(Modifier.width(10.dp))
                                Text(it2.task.taskTitle, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onPick(null) }) { Text("自由专注", color = BiandanAccent) } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}
