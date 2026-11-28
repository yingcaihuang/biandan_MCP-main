package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun ListPage(st: AppState) {
    var query by remember { mutableStateOf("") }
    val items = remember(st.snapshot, st.view, query) {
        st.itemsFor(st.view).filter { query.isBlank() || it.task.matches(query) }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(340.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { SearchField(query) { query = it } }
        item(span = { GridItemSpan(maxLineSpan) }) { TimelineCard(st) }
        if (items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("这里还没有待办", color = InkSecondary, modifier = Modifier.padding(24.dp))
        }
        items(items, key = { it.id }) { ItemCard(st, it) }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(CardColor).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = InkSecondary)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("搜索待办", color = InkSecondary.copy(alpha = 0.6f), fontSize = 18.sp)
            BasicTextField(value, onChange, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp, color = InkColor))
        }
    }
}

/** Collapsible progress card (greeting + completion ring). Dot timeline is deferred. */
@Composable
fun TimelineCard(st: AppState) {
    var expanded by remember { mutableStateOf(false) }
    var range by remember { mutableIntStateOf(1) }
    val (start, end) = when (range) {
        0 -> st.today to st.today
        1 -> st.today to st.today.plusDays(6)
        else -> st.today.firstOfMonth to st.today.lastOfMonth
    }
    val label = listOf("今天", "近 7 天", "本月")[range]
    val all = remember(st.snapshot, range) { st.snapshot.items(OccurrenceQuery(start, end, QueryStatus.ALL)) }
    val done = all.count { it.status == OccurrenceStatus.COMPLETED }
    val total = all.count { it.status != OccurrenceStatus.ABANDONED }
    val pct = if (total == 0) 0 else done * 100 / total
    Surface(shape = RoundedCornerShape(28.dp), color = CardColor, border = BorderStroke(1.dp, OutlineColor), modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 7.dp.toPx()
                        drawArc(OutlineColor, 0f, 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
                        drawArc(BiandanAccent, -90f, 360f * pct / 100f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Text("$pct%", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("你好，华为账号", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("$label 共 $total 项，已完成 $done 项，还剩 ${total - done} 项", color = InkSecondary, fontSize = 14.sp)
                }
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = InkSecondary)
            }
            if (expanded) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("今天", "近 7 天", "本月").forEachIndexed { i, t -> Chip(t, selected = i == range, onClick = { range = i }) }
                }
                Spacer(Modifier.height(8.dp))
                Text("完成率 = 已完成 ÷ 安排在该范围的日程，不含已放弃", color = InkSecondary, fontSize = 12.sp)
            }
        }
    }
}

private val ActionWidth = 64.dp
private const val ActionCount = 3

@Composable
fun ItemCard(st: AppState, item: OccurrenceItem) {
    val density = LocalDensity.current
    val maxPx = with(density) { (ActionWidth * ActionCount).toPx() }
    var offset by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val animated by animateFloatAsState(if (dragging) offset else offset, label = "swipe")
    val target = if (dragging) offset else animated
    Box(Modifier.fillMaxWidth()) {
        // actions revealed by a left swipe
        Row(Modifier.matchParentSize().padding(vertical = 2.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            SwipeAction(Icons.Filled.Check, "完成", Color(0xFF4CAF50)) { st.toggleDone(item); offset = 0f }
            SwipeAction(if (item.task.collected) Icons.Filled.Star else Icons.Outlined.StarOutline, "收藏", Color(0xFFF5A623)) { st.toggleCollected(item); offset = 0f }
            SwipeAction(Icons.Filled.MoreHoriz, "更多", InkSecondary) { st.detailId = item.id; offset = 0f }
        }
        Surface(
            shape = RoundedCornerShape(28.dp), color = CardColor, border = BorderStroke(1.dp, OutlineColor),
            modifier = Modifier.fillMaxWidth().offset { IntOffset(target.roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { d -> offset = (offset + d).coerceIn(-maxPx, 0f) },
                    onDragStarted = { dragging = true },
                    onDragStopped = { dragging = false; offset = if (offset < -maxPx / 2) -maxPx else 0f },
                )
                .clickable { if (offset != 0f) offset = 0f else st.detailId = item.id },
        ) { CardBody(st, item) }
    }
}

@Composable
private fun SwipeAction(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Column(
        Modifier.width(ActionWidth).fillMaxHeight().clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = tint)
        }
        Text(label, fontSize = 12.sp, color = InkSecondary)
    }
}

@Composable
private fun CardBody(st: AppState, item: OccurrenceItem) {
    val s = st.snapshot
    val color = listColorOf(s, item.task.id3)
    val done = item.status == OccurrenceStatus.COMPLETED
    val overdue = item.isOverdue(st.today)
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier.padding(top = 2.dp).size(30.dp).clip(CircleShape)
                    .background(if (done) color else Color.Transparent)
                    .then(Modifier.clickable { if (item.progress.targetCount > 1 && !done) st.progress(item) else st.toggleDone(item) }),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) { drawCircle(color, style = Stroke(2.5.dp.toPx())) }
                if (done) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row {
                    Text(
                        item.task.taskTitle, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (done) InkSecondary else InkColor,
                        textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                        modifier = Modifier.weight(1f),
                    )
                    Text(dueLabel(item, st.today), color = if (overdue) DangerRed else InkSecondary, fontSize = 14.sp)
                }
                Spacer(Modifier.height(4.dp))
                FlowRowCompat {
                    if (item.task.important) Icon(Icons.Filled.PriorityHigh, null, tint = DangerRed, modifier = Modifier.size(18.dp))
                    if (item.task.hasTimeReminder) Icon(Icons.Filled.Notifications, null, tint = InkSecondary, modifier = Modifier.size(16.dp))
                    Text(scheduleText(item, st.today), color = InkSecondary, fontSize = 14.sp)
                    // category is always visible
                    CategoryTag(s.list(item.task.id3)?.displayName ?: "未分类", color)
                }
                val remark = item.task.content.remark
                if (remark.isNotEmpty()) Text(remark, color = InkSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (item.progress.targetCount > 1) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { item.progress.fraction.toFloat() }, color = color, trackColor = OutlineColor,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            RoundIcon(Icons.Outlined.CalendarMonth, "改期到明天", BiandanAccent) { st.reschedule(item.task.id1, st.today.plusDays(1)) }
            Box {
                RoundIcon(Icons.Outlined.FolderOpen, "分类", InkSecondary) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    s.lists.forEach { l ->
                        DropdownMenuItem(
                            text = { Text(l.displayName) },
                            leadingIcon = { Box(Modifier.size(14.dp).clip(CircleShape).background(listColorOf(s, l.id3))) },
                            onClick = { st.setList(item.task.id1, l.id3); menu = false },
                        )
                    }
                }
            }
            RoundIcon(if (item.task.collected) Icons.Filled.Star else Icons.Outlined.StarOutline, "收藏", if (item.task.collected) Color(0xFFF5A623) else InkSecondary) { st.toggleCollected(item) }
            RoundIcon(Icons.Filled.MoreHoriz, "更多", InkSecondary) { st.detailId = item.id }
        }
    }
}

@Composable
private fun FlowRowCompat(content: @Composable () -> Unit) {
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
fun RoundIcon(icon: ImageVector, desc: String, tint: Color, onClick: () -> Unit) {
    Box(Modifier.padding(start = 8.dp).size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.8f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp))
    }
}
