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
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().widthIn(max = 520.dp), singleLine = true, label = { Text("专注内容（可选）") })
            Button({ st.startFocus(minutes, title, null) }, Modifier.height(52.dp).widthIn(min = 200.dp), colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text("开始专注", fontSize = 17.sp) }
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
