package ai.racore.biandan.ui

import ai.racore.biandan.core.MotionStyle
import ai.racore.biandan.core.OccurrenceItem
import ai.racore.biandan.core.ParticlePalette
import ai.racore.biandan.core.PomodoroSession
import ai.racore.biandan.core.RescheduleStops
import ai.racore.biandan.theme.BackgroundBottom
import ai.racore.biandan.theme.BiandanAccent
import ai.racore.biandan.theme.CardColor
import ai.racore.biandan.theme.InkColor
import ai.racore.biandan.theme.InkSecondary
import ai.racore.biandan.theme.OutlineColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 改期 / 象限 / 分类 / 番茄钟 四个选择块（Swift IOSRowPickers.swift）：先选，再点确认按钮。
// 待办行图标的弹出（PickerPopover）和「更多」面板的分段共用。选到任务当前的日期 / 象限 / 分类时按钮变灰。

/** 「更多」面板的分段，记在 AppState.panelSegment 里，下次打开停在上次的分段。 */
enum class PanelSegment(val title: String) { Reschedule("改期"), Quadrant("象限"), Category("分类"), Focus("番茄钟") }

/** 待办行图标弹出的选择块外框（放在 DropdownMenu 里）。 */
@Composable
fun PickerPopover(content: @Composable () -> Unit) {
    Box(Modifier.width(300.dp).padding(horizontal = 16.dp, vertical = 8.dp)) { content() }
}

@Composable
fun ConfirmButton(title: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent, disabledContainerColor = OutlineColor),
    ) { Text(title, color = if (enabled) Color.White else InkSecondary, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/** 分段切换：一次只显示一个区。 */
@Composable
fun <T> SegmentBar(options: List<T>, selected: T, title: (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(BackgroundBottom).padding(3.dp)) {
        options.forEach { o ->
            val on = o == selected
            val bg by animateColorAsState(if (on) CardColor else Color.Transparent, motionSpec(MotionStyle.SNAPPY), label = "segment")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).background(bg)
                    .clickable(role = Role.Tab) { onPick(o) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(title(o), fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) InkColor else InkSecondary)
            }
        }
    }
}

@Composable
fun RescheduleChooser(st: AppState, item: OccurrenceItem, onDone: () -> Unit) {
    val stops = remember(st.today) { RescheduleStops.stops(st.today) }
    val currentDate = if (item.task.undated) null else item.occurrence.startDate
    var sel by remember(item.id) { mutableIntStateOf(RescheduleStops.initial(stops, currentDate)) }
    var pickDate by remember { mutableStateOf(false) }
    val stop = stops[sel.coerceIn(0, stops.size - 1)]
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (item.task.isRepeating) Text("重复任务只改这一次", fontSize = 12.sp, color = InkSecondary)
        ParticleStopSlider(
            sel, { sel = it }, stops.map { ParticleStop(it.label, it.thumb) },
            palette = ParticlePalette.DAYS, marked = RescheduleStops.marked(stops, currentDate), description = "改期",
        )
        ConfirmButton(stop.confirmTitle, enabled = stop.date != currentDate) { st.rescheduleItem(item, stop.date); onDone() }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton({ pickDate = true }) { Text("选日期…", color = BiandanAccent) }
            if (!item.task.isRepeating && !item.task.undated) TextButton({ st.clearSchedule(item.task.id1); onDone() }) { Text("无日期", color = InkSecondary) }
        }
    }
    if (pickDate) DatePickerSheet(currentDate ?: st.today, { d -> pickDate = false; st.rescheduleItem(item, d); onDone() }, { pickDate = false })
}

@Composable
fun QuadrantChooser(st: AppState, item: OccurrenceItem, onDone: () -> Unit) {
    val current = item.task.quadrant
    var sel by remember(item.id) { mutableStateOf(current) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        QuadrantParticlePad(sel, { sel = it }, current = current)
        ConfirmButton("移到「${sel.title}」", enabled = sel != current) { st.setQuadrant(item.task.id1, sel); onDone() }
    }
}

@Composable
fun ListChooser(st: AppState, item: OccurrenceItem, onDone: () -> Unit) {
    val snapshot = st.snapshot
    // 「未分类」排到最后，和 Mac / iOS 一致。
    val lists = remember(snapshot) { snapshot.lists.sortedBy { it.isDefault } }
    val counts = remember(snapshot) { st.counts }
    val current = item.task.id3
    var sel by remember(item.id) { mutableStateOf(current) }
    var newList by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ListParticleCloud(
            sel, { sel = it }, lists, current = current, colorOf = { listColorOf(snapshot, it) },
            countOf = { counts.perList[it] ?: 0 }, onNew = { newList = true },
        )
        val name = lists.firstOrNull { it.id3 == sel }?.displayName ?: ""
        ConfirmButton("移到「$name」", enabled = sel != current) { st.setList(item.task.id1, sel); onDone() }
    }
    if (newList) ai.racore.biandan.shell.NewListDialog({ newList = false }) { name, color ->
        newList = false
        st.createListThen(name, color) { st.setList(item.task.id1, it); onDone() }
    }
}

/** 番茄钟：时长滑杆（15 / 25 / 45 / 60）加「其他时长」5 分钟微调，默认 15 分钟。 */
@Composable
fun FocusChooser(st: AppState, item: OccurrenceItem, onDone: () -> Unit) {
    var minutes by remember { mutableIntStateOf(ai.racore.biandan.core.PomodoroDurationScale.DEFAULT_MINUTES) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PomodoroDurationPicker(minutes, { minutes = it })
        ConfirmButton("开始 $minutes 分钟专注") { st.startFocus(minutes, "", item); onDone() }
    }
}
