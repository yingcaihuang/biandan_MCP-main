package ai.racore.biandan.ui
import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
private val RangeOrder = listOf(ProgressRange.TODAY, ProgressRange.NEXT7, ProgressRange.MONTH)
private val LaneHeight = 22.dp
private val DotSize = 14.dp
/**
 * Progress ring + dot timeline (Swift IOSTimelineCard). The three settings switches decide whether the strip can be opened
 * on a page; the expanded state is shared across pages and defaults to collapsed on narrow screens.
 */
@Composable
fun TimelineCard(st: AppState, page: TimelinePrefs.Page = TimelinePrefs.Page.LIST) {
    val compact = LocalConfiguration.current.screenWidthDp < 600
    val enabled = st.timelineEnabled(page)
    val expanded = enabled && (st.timelineExpanded ?: TimelinePrefs.defaultExpanded(compact))
    var range by remember { mutableStateOf(ProgressRange.NEXT7) }
    var picked by remember { mutableStateOf<String?>(null) }
    val (start, end) = range.bounds(st.today)
    val all = remember(st.snapshot, range) { st.snapshot.items(OccurrenceQuery(start, end, QueryStatus.ALL)).filter { it.status != OccurrenceStatus.ABANDONED } }
    val done = all.count { it.status == OccurrenceStatus.COMPLETED }
    val total = all.size
    val pct = if (total == 0) 0 else done * 100 / total
    Surface(shape = RoundedCornerShape(28.dp), color = CardColor, border = BorderStroke(1.dp, OutlineColor), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth().then(if (enabled) Modifier.clickable { st.timelineExpanded = !expanded; picked = null } else Modifier),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    ProgressRing(done, total, range.title, Modifier.fillMaxSize())
                    Text("$pct%", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("你好，华为账号", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        if (total == 0) "${range.title}没有安排" else "${range.title} 共 $total 项，已完成 $done 项，还剩 ${total - done} 项",
                        color = InkSecondary, fontSize = 14.sp,
                    )
                }
                if (enabled) Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (expanded) "收起" else "展开", tint = InkSecondary)
            }
            if (expanded) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RangeOrder.forEach { r -> Chip(r.title, selected = r == range, onClick = { range = r; picked = null }) }
                }
                Spacer(Modifier.height(12.dp))
                val conflicts = remember(st.snapshot, range) {
                    ScheduleConflicts.timeline(all, start, end, st.today, java.time.LocalTime.now().let { it.hour * 60 + it.minute })
                }
                if (range == ProgressRange.TODAY) DayStrip(st, all, conflicts, picked) { picked = if (picked == it) null else it }
                else RangeStrip(st, all, start, end, conflicts, picked) { picked = if (picked == it) null else it }
                picked?.let { id -> all.firstOrNull { it.id == id } }?.let { item ->
                    Spacer(Modifier.height(8.dp))
                    Bubble(st, item)
                }
                Spacer(Modifier.height(8.dp))
                Text("完成率 = 已完成 ÷ 安排在该范围的日程，不含已放弃", color = InkSecondary, fontSize = 12.sp)
            }
        }
    }
}
@Composable
private fun Bubble(st: AppState, item: OccurrenceItem) {
    val row = TimelineBubble.row(item, st.today, scheduleText(item, st.today))
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.85f)).clickable { st.detailId = item.id }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(listColorOf(st.snapshot, item.task.id3)))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(row.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(row.detail, color = if (row.overdue) DangerRed else InkSecondary, fontSize = 13.sp)
        }
    }
}
@Composable
private fun Dot(color: Color, hollow: Boolean, conflict: Boolean, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, done: Boolean = false) {
    val ring = if (conflict) DangerRed else color
    Box(
        modifier.size(DotSize + 10.dp).clickable(onClick = onClick), // 24dp touch area around a 14dp dot
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(if (selected) DotSize + 4.dp else DotSize).clip(CircleShape)
                .background(if (hollow) Color.White else color.copy(alpha = if (done) 0.4f else 1f))
                .border(2.dp, ring, CircleShape),
        )
    }
}
@Composable
private fun DayStrip(st: AppState, items: List<OccurrenceItem>, conflicts: TimelineConflicts, picked: String?, onPick: (String) -> Unit) {
    val (marks, allDay) = remember(items) { TimelineLayout.day(items, st.today) }
    val lanes = (marks.maxOfOrNull { it.lane } ?: 0) + 1
    if (marks.isEmpty() && allDay.isEmpty()) { Text("今天没有安排", color = InkSecondary, fontSize = 14.sp); return }
    if (marks.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth().height(LaneHeight * lanes + 14.dp)) {
        val w = maxWidth
        Canvas(Modifier.fillMaxSize()) {
            TimelineLayout.hourTicks.forEach { h ->
                val x = size.width * h / 24f
                drawLine(OutlineColor, Offset(x, 0f), Offset(x, size.height - 12.dp.toPx()), 1.dp.toPx())
            }
        }
        marks.forEach { m ->
            val color = listColorOf(st.snapshot, m.item.task.id3)
            val x = w * m.start.toFloat() - (DotSize + 10.dp) / 2
            Dot(
                color, hollow = m.isReminder, done = m.item.status == OccurrenceStatus.COMPLETED, conflict = conflicts.isConflicting(m.item.id),
                selected = picked == m.item.id, onClick = { onPick(m.item.id) },
                modifier = Modifier.offset(x = x.coerceIn(0.dp, w - (DotSize + 10.dp)), y = (LaneHeight - DotSize - 10.dp) / 2 + LaneHeight * m.lane),
            )
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(0, 6, 12, 18, 24).forEach { Text("$it", fontSize = 10.sp, color = InkSecondary) }
        }
    }
    if (allDay.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text("全天", fontSize = 12.sp, color = InkSecondary)
            allDay.forEach { Dot(listColorOf(st.snapshot, it.task.id3), false, conflicts.isConflicting(it.id), picked == it.id, { onPick(it.id) }) }
        }
    }
}
@Composable
private fun RangeStrip(st: AppState, items: List<OccurrenceItem>, start: LocalDate, end: LocalDate, conflicts: TimelineConflicts, picked: String?, onPick: (String) -> Unit) {
    val groups = remember(items, start, end) { TimelineLayout.range(items, start, end) }
    val days = start.daysTo(end) + 1
    val ticks = remember(start, end) { TimelineLayout.rangeTicks(start, end) }
    if (groups.isEmpty()) { Text("${if (days == 7) "近 7 天" else "本月"}没有安排", color = InkSecondary, fontSize = 14.sp); return }
    val maxStack = groups.maxOf { it.items.size }.coerceAtMost(4)
    BoxWithConstraints(Modifier.fillMaxWidth().height(LaneHeight * maxStack + 18.dp)) {
        val colW = maxWidth / days
        val touch = DotSize + 10.dp
        groups.forEach { g ->
            g.items.take(4).forEachIndexed { row, item ->
                val cx = colW * g.index + colW / 2 - touch / 2
                Dot(
                    listColorOf(st.snapshot, item.task.id3), hollow = false, done = item.status == OccurrenceStatus.COMPLETED,
                    conflict = conflicts.isConflicting(item.id), selected = picked == item.id, onClick = { onPick(item.id) },
                    modifier = Modifier.offset(x = cx.coerceIn(0.dp, (maxWidth - touch).coerceAtLeast(0.dp)), y = (LaneHeight - touch) / 2 + LaneHeight * row),
                )
            }
        }
        ticks.forEach { i ->
            val d = start.plusDays(i)
            Text("${d.day}", fontSize = 10.sp, color = if (d == st.today) BiandanAccent else InkSecondary,
                modifier = Modifier.align(Alignment.BottomStart).offset(x = colW * i + colW / 2 - 6.dp))
        }
    }
}
