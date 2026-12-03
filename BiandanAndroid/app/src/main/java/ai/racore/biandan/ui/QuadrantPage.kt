package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import kotlin.math.roundToInt

/**
 * Long-press a row to pick it up, drag over another quadrant, release to move it (sets isImportant/isUrgency).
 * A plain tap opens the detail sheet, so the tap menu cannot fight with dragging (spec: ios-fixes-and-smart-add.md §4).
 */
@Composable
fun QuadrantPage(st: AppState) {
    // Same scope as Swift quadrantItems (全部待办): overdue occurrences live in 逾期, so past pending repeats do not pile up here.
    var scope by remember { mutableStateOf<ProgressRange?>(null) }
    val items = remember(st.snapshot, scope) {
        val query = scope?.bounds(st.today)?.let { (a, b) -> OccurrenceQuery(a, b) } ?: OccurrenceQuery(includeUndated = true)
        OverdueFilter.apply(st.snapshot.items(query), SidebarItem.All, st.today)
    }
    val bounds = remember { mutableStateMapOf<Quadrant, Rect>() }
    var pageOrigin by remember { mutableStateOf(Offset.Zero) }
    var dragItem by remember { mutableStateOf<OccurrenceItem?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    val hover = if (dragItem == null) null else bounds.entries.firstOrNull { it.value.contains(pointer) }?.key
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(hover) { if (hover != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    val order = listOf(
        listOf(Quadrant.IMPORTANT_URGENT, Quadrant.IMPORTANT_NOT_URGENT),
        listOf(Quadrant.NOT_IMPORTANT_URGENT, Quadrant.NEITHER),
    )
    Box(Modifier.fillMaxSize().onGloballyPositioned { pageOrigin = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TimelineCard(st, TimelinePrefs.Page.QUADRANT)
            ScopeMenu(scope) { scope = it }
            order.forEach { row ->
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { q ->
                        QuadrantCell(
                            st, q, items.filter { it.task.quadrant == q }, hover == q, dragItem?.id,
                            onBounds = { bounds[q] = it },
                            onStart = { item, p -> dragItem = item; pointer = p; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                            onMove = { pointer += it },
                            onEnd = {
                                val item = dragItem
                                val target = bounds.entries.firstOrNull { it.value.contains(pointer) }?.key
                                dragItem = null
                                if (item != null && target != null && target != item.task.quadrant) {
                                    st.setQuadrant(item.task.id1, target)
                                    st.toast = "已移到「${target.title}」"
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },
                            onCancel = { dragItem = null },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
        dragItem?.let { item ->
            val local = pointer - pageOrigin
            val w = with(LocalDensity.current) { 80.dp.toPx() }
            Surface(
                shape = RoundedCornerShape(16.dp), color = CardColor,
                border = BorderStroke(2.dp, quadrantColor(item.task.quadrant)),
                modifier = Modifier.offset { IntOffset((local.x - w).roundToInt(), (local.y - 40).roundToInt()) }
                    .width(180.dp).scale(1.05f).shadow(12.dp, RoundedCornerShape(16.dp)),
            ) { Text(item.task.taskTitle, Modifier.padding(12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) }
        }
    }
}

/** Scope of the quadrants: all pending, or only what is scheduled today / in 7 days / this month. */
@Composable
private fun ScopeMenu(scope: ProgressRange?, onPick: (ProgressRange?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Chip("范围：" + (scope?.title ?: "全部待办"), selected = scope != null, onClick = { open = true })
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text("全部待办") }, onClick = { onPick(null); open = false })
            ProgressRange.entries.forEach { r -> DropdownMenuItem(text = { Text(r.title) }, onClick = { onPick(r); open = false }) }
        }
    }
}
@Composable
private fun QuadrantCell(
    st: AppState, q: Quadrant, list: List<OccurrenceItem>, hovered: Boolean, draggingId: String?,
    onBounds: (Rect) -> Unit, onStart: (OccurrenceItem, Offset) -> Unit, onMove: (Offset) -> Unit,
    onEnd: () -> Unit, onCancel: () -> Unit, modifier: Modifier,
) {
    val color = quadrantColor(q)
    val scale by animateFloatAsState(if (hovered) 1.03f else 1f, label = "hover")
    Column(
        modifier.scale(scale).onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .clip(RoundedCornerShape(24.dp))
            .background(color.copy(alpha = if (hovered) 0.18f else 0.10f))
            .then(Modifier.border2(if (hovered) 4.dp else 2.dp, color, RoundedCornerShape(24.dp)))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(q.title + "  " + list.size, color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.Add, "添加", tint = color, modifier = Modifier.size(24.dp).clickable {
                st.composing = st.newTaskPreset(date = st.today, important = q.isImportant, urgent = q.isUrgent)
            })
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list, key = { it.id }) { item ->
                QuadrantRow(st, item, item.id == draggingId, onStart, onMove, onEnd, onCancel)
            }
        }
    }
}

private fun Modifier.border2(w: androidx.compose.ui.unit.Dp, c: Color, s: androidx.compose.ui.graphics.Shape) =
    this.then(Modifier.border(w, c, s))

@Composable
private fun QuadrantRow(
    st: AppState, item: OccurrenceItem, lifted: Boolean,
    onStart: (OccurrenceItem, Offset) -> Unit, onMove: (Offset) -> Unit, onEnd: () -> Unit, onCancel: () -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val dot = listColorOf(st.snapshot, item.task.id3)
    Row(
        Modifier.fillMaxWidth().alpha(if (lifted) 0.35f else 1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.85f))
            .onGloballyPositioned { origin = it.positionInRoot() }
            .clickable { st.detailId = item.id }
            .pointerInput(item.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { onStart(item, origin + it) },
                    onDrag = { change, delta -> change.consume(); onMove(delta) },
                    onDragEnd = onEnd, onDragCancel = onCancel,
                )
            }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(6.dp))
        Text(item.task.taskTitle, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
        if (st.session?.link?.occurrenceId == item.id) Text("专注中", color = BiandanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 4.dp))
        if (item.task.hasTimeReminder) Icon(Icons.Filled.Notifications, null, tint = InkSecondary, modifier = Modifier.size(14.dp))
        Icon(Icons.Filled.MoreHoriz, "更多", tint = InkSecondary, modifier = Modifier.padding(start = 4.dp).size(24.dp).clip(CircleShape).clickable { st.panelId = item.id })
    }
}

