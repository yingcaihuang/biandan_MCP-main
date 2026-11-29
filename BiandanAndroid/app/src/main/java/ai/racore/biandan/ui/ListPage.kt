package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun ListPage(st: AppState) {
    if (st.view == SidebarItem.Conflicts) { ConflictPage(st); return }
    var query by rememberSaveable { mutableStateOf("") }
    val items = remember(st.snapshot, st.view, query) {
        st.itemsFor(st.view).filter { query.isBlank() || it.task.matches(query) }
    }
    // 一行一张卡片（用户偏好，平板也不用多列网格）；宽屏下居中并限制最大宽度，避免卡片过宽。
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(1),
        modifier = Modifier.fillMaxHeight().widthIn(max = ListMaxWidth).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { SearchField(query) { query = it } }
        item(span = { GridItemSpan(maxLineSpan) }) { TimelineCard(st, TimelinePrefs.Page.LIST) }
        if (query.isNotBlank()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                if (items.isEmpty()) "没有找到「${query.trim()}」相关的待办" else "找到 ${items.size} 项",
                color = InkSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        if (items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(if (query.isBlank()) Icons.Outlined.Inbox else Icons.Outlined.SearchOff, null, tint = InkSecondary, modifier = Modifier.size(40.dp))
                Text(if (query.isBlank()) "这里还没有待办" else "换个关键词试试", color = InkSecondary)
                if (query.isNotBlank()) TextButton({ query = "" }) { Text("清除搜索") }
            }
        }
        items(items, key = { it.id }) { ItemCard(st, it) }
    }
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

/** 单列列表在宽屏上的最大宽度（与 iPad 单列一致的思路）。 */
internal val ListMaxWidth = 820.dp
private val ActionWidth = 64.dp
private const val LeftActionCount = 3 // revealed by swiping left: 删除 / 收藏 / 更多
@Composable
fun ItemCard(st: AppState, item: OccurrenceItem) {
    val density = LocalDensity.current
    val pending = item.status == OccurrenceStatus.PENDING
    val leftMax = with(density) { (ActionWidth * LeftActionCount).toPx() }
    val rightMax = with(density) { (ActionWidth * if (pending) 2 else 1).toPx() } // revealed by swiping right: 完成 (+ 放弃)
    var offset by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val animated by animateFloatAsState(offset, label = "swipe")
    val target = if (dragging) offset else animated
    Box(Modifier.fillMaxWidth()) {
        if (offset > 0f) Row(Modifier.matchParentSize().padding(vertical = 2.dp), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
            SwipeAction(Icons.Filled.Check, if (item.status == OccurrenceStatus.COMPLETED) "撤销" else "完成", Color(0xFF4CAF50)) { st.toggleDone(item); st.buzz(); offset = 0f }
            if (pending) SwipeAction(Icons.Filled.Block, "放弃", InkSecondary) { st.abandon(item); offset = 0f }
        }
        if (offset < 0f) Row(Modifier.matchParentSize().padding(vertical = 2.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            SwipeAction(Icons.Filled.Delete, "删除", DangerRed) { deleting = true; offset = 0f }
            SwipeAction(if (item.task.collected) Icons.Filled.Star else Icons.Outlined.StarOutline, "收藏", Color(0xFFF5A623)) { st.toggleCollected(item); offset = 0f }
            SwipeAction(Icons.Filled.MoreHoriz, "更多", InkSecondary) { st.panelId = item.id; offset = 0f }
        }
        Surface(
            shape = RoundedCornerShape(28.dp), color = CardColor, border = BorderStroke(1.dp, OutlineColor),
            modifier = Modifier.fillMaxWidth().offset { IntOffset(target.roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { d -> offset = (offset + d).coerceIn(-leftMax, rightMax) },
                    onDragStarted = { dragging = true },
                    onDragStopped = { dragging = false; offset = if (offset < -leftMax / 2) -leftMax else if (offset > rightMax / 2) rightMax else 0f },
                )
                .clickable { if (offset != 0f) offset = 0f else st.detailId = item.id },
        ) { CardBody(st, item) }
    }
    if (deleting) DeleteDialog(st, item, onDismiss = { deleting = false }, onDeleted = {})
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
    var dates by remember { mutableStateOf(false) }
    var quads by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf(false) }
    var deleteAsk by remember { mutableStateOf(false) }
    DisposableEffect(item.id) { st.visibleAnchors.add(item.id); onDispose { st.visibleAnchors.remove(item.id) } }
    val anchored = st.anchoredHere(item.id)
    Box {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier.padding(top = 2.dp).size(30.dp).clip(CircleShape)
                    .background(if (done) color else Color.Transparent)
                    .semantics { contentDescription = if (done) "标记为未完成" else "标记为完成" }
                    .then(Modifier.clickable { if (item.progress.targetCount > 1 && !done) st.progress(item) else { st.toggleDone(item); if (!done) st.buzz() } }),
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
                    if (st.session?.link?.occurrenceId == item.id) Text("专注中", color = BiandanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 6.dp))
                    Text(dueLabel(item, st.today), color = if (overdue) DangerRed else InkSecondary, fontSize = 14.sp)
                }
                Spacer(Modifier.height(4.dp))
                FlowRowCompat {
                    if (item.task.important) Icon(Icons.Filled.PriorityHigh, "重要", tint = DangerRed, modifier = Modifier.size(18.dp))
                    if (item.task.hasTimeReminder) Icon(Icons.Filled.Notifications, "有提醒", tint = InkSecondary, modifier = Modifier.size(16.dp))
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
        // iOS 行内顺序：改期、分类、收藏、象限、番茄钟、删除、更多；放不下时按 象限→改期→分类→收藏→番茄钟 收进「更多」面板，删除与更多不收。
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val canFocus = item.status == OccurrenceStatus.PENDING
            val shown = InlineActions.layout(maxWidth.value, canFocus)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (InlineAction.Reschedule in shown) Box {
                    RoundIcon(Icons.Outlined.CalendarMonth, "改期", if (item.task.undated) InkSecondary else BiandanAccent) { dates = true }
                    DropdownMenu(dates, { dates = false }) {
                        QuickDates.available(item, st.today).forEach { c ->
                            DropdownMenuItem(
                                text = { Text(c.title + if (item.task.isRepeating) "（只改这一次）" else "") },
                                onClick = {
                                    val date = QuickDates.date(c, st.today)
                                    if (date == null) st.clearSchedule(item.task.id1) else st.rescheduleItem(item, date)
                                    dates = false
                                },
                            )
                        }
                    }
                }
                if (InlineAction.Category in shown) Box {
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
                if (InlineAction.Star in shown) RoundIcon(if (item.task.collected) Icons.Filled.Star else Icons.Outlined.StarOutline, "收藏", if (item.task.collected) Color(0xFFF5A623) else InkSecondary) { st.toggleCollected(item) }
                // 移到象限：图标用当前象限的颜色，点开选四个象限之一（与快捷操作面板同一个 setQuadrant，受写入开关约束）。
                if (InlineAction.Quadrant in shown) Box {
                    val current = item.task.quadrant
                    RoundIcon(Icons.Outlined.GridView, "移到象限：${current.title}", quadrantColor(current)) { quads = true }
                    DropdownMenu(quads, { quads = false }) {
                        Quadrant.entries.forEach { q ->
                            DropdownMenuItem(
                                text = { Text(q.title, fontWeight = if (q == current) FontWeight.SemiBold else FontWeight.Normal) },
                                leadingIcon = { Box(Modifier.size(14.dp).clip(CircleShape).background(quadrantColor(q))) },
                                trailingIcon = { if (q == current) Icon(Icons.Filled.Check, null, tint = BiandanAccent) },
                                onClick = { if (q != current) st.setQuadrant(item.task.id1, q); quads = false },
                            )
                        }
                    }
                }
                // 番茄钟：没有计时 → 选 15/25/45/60；就是这一项 → 打开面板；别的 → 守卫弹冲突提示。
                if (InlineAction.Focus in shown) Box {
                    val mine = st.session?.link?.occurrenceId == item.id
                    RoundIcon(Icons.Outlined.Timer, "番茄钟", if (mine) BiandanAccent else InkSecondary) {
                        if (st.session == null) focus = true else st.startFocus(25, "", item)
                    }
                    DropdownMenu(focus, { focus = false }) {
                        PomodoroSession.presets.forEach { m -> DropdownMenuItem(text = { Text("$m 分钟") }, onClick = { focus = false; st.startFocus(m, "", item) }) }
                    }
                }
                Spacer(Modifier.width(4.dp))
                RoundIcon(Icons.Outlined.Delete, "删除", DangerRed) { deleteAsk = true }
                RoundIcon(Icons.Filled.MoreHoriz, "更多", InkSecondary) { st.panelId = item.id }
            }
        }
    }
    // 启动提示：贴在该卡片下沿内侧（盖住操作栏，不盖标题），卡片加橙色描边。
    if (anchored) {
        Box(Modifier.matchParentSize().border(1.5.dp, BiandanAccent, RoundedCornerShape(28.dp)))
        Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), shape = RoundedCornerShape(50), color = InkColor) {
            Text(st.toast ?: "", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 14.sp)
        }
    }
    }
    if (deleteAsk) DeleteDialog(st, item, onDismiss = { deleteAsk = false }, onDeleted = {})
}
@Composable
private fun FlowRowCompat(content: @Composable () -> Unit) {
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
fun RoundIcon(icon: ImageVector, desc: String, tint: Color, onClick: () -> Unit) {
    Box(Modifier.padding(start = 4.dp).size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.8f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(20.dp))
    }
}
