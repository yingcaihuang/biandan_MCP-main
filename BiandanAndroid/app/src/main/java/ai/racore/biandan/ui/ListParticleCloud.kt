package ai.racore.biandan.ui

import ai.racore.biandan.core.ListCloudVisibility
import ai.racore.biandan.core.MotionStyle
import ai.racore.biandan.core.Motes
import ai.racore.biandan.core.TodoList
import ai.racore.biandan.theme.BackgroundBottom
import ai.racore.biandan.theme.BiandanAccent
import ai.racore.biandan.theme.CardColor
import ai.racore.biandan.theme.InkColor
import ai.racore.biandan.theme.InkSecondary
import ai.racore.biandan.theme.OutlineColor
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

// 分类色点胶囊（Swift ListParticleCloud.swift）：每个分类是一个胶囊（色点 + 名称 + 待办数），横向排、放不下就换行。
// 选中的胶囊底色换成分类色，里面飘着同色光点、外面一圈光晕、微微放大；当前分类后面打 ✓。
// 超过 11 个先收起，放「全部 N 个」；最后是虚线的「＋ 新建」。只有选中的胶囊有动画时钟。

private val chipMotes = Motes.generate(10, 0.12, 0.2, 0.6, 0.8)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListParticleCloud(
    selection: String,
    onSelect: (String) -> Unit,
    lists: List<TodoList>,
    current: String?,
    colorOf: (String) -> Color,
    modifier: Modifier = Modifier,
    countOf: (String) -> Int = { 0 },
    onNew: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    var expanded by remember { mutableStateOf(false) }
    val ids = lists.map { it.id3 }
    val byId = lists.associateBy { it.id3 }
    val (shown, hidden) = ListCloudVisibility.visible(ids, current, selection, expanded = expanded)
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shown.forEach { id ->
            byId[id]?.let { list ->
                key(id) {
                    ListChip(list.displayName, colorOf(id), id == selection, id == current, countOf(id)) {
                        if (id != selection) {
                            onSelect(id)
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    }
                }
            }
        }
        if (hidden > 0) PlainChip("全部 ${ids.size} 个", Icons.Filled.KeyboardArrowDown, dashed = false) { expanded = true }
        else if (expanded && ids.size > ListCloudVisibility.COLLAPSED_LIMIT) PlainChip("收起", Icons.Filled.KeyboardArrowUp, dashed = false) { expanded = false }
        if (onNew != null) PlainChip("新建", Icons.Filled.Add, dashed = true, onClick = onNew)
    }
}

@Composable
private fun ListChip(name: String, tint: Color, on: Boolean, isCurrent: Boolean, count: Int, onClick: () -> Unit) {
    val motion = LocalMotion.current
    val scale by animateFloatAsState(if (on && motion.cardSpringActive) 1.05f else 1f, motionSpec(MotionStyle.SNAPPY), label = "listChip")
    val time = rememberMotionTime(active = on)
    val shape = RoundedCornerShape(50)
    val label = name + (if (isCurrent) "，当前分类" else "") + (if (count > 0) "，$count 条待办" else "")
    Row(
        Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .drawBehind {
                if (on) {
                    val g = 4.dp.toPx()
                    drawRoundRect(tint.copy(alpha = 0.18f), topLeft = Offset(-g, -g), size = Size(size.width + 2 * g, size.height + 2 * g), cornerRadius = CornerRadius(size.height / 2 + g))
                }
            }
            .clip(shape)
            .background(if (on) tint.copy(alpha = 0.22f).compositeOver(CardColor) else CardColor)
            .drawBehind { if (on) drawChipMotes(tint, time.value) }
            .border(if (on) 1.5.dp else 1.dp, if (on) tint else OutlineColor, shape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { selected = on; contentDescription = label }
            .heightIn(min = 34.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(9.dp).background(tint, CircleShape).then(if (on) Modifier.border(1.5.dp, CardColor, CircleShape) else Modifier))
        Text(name, fontSize = 13.5.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = InkColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count > 0) Text("$count", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary)
        if (isCurrent) Icon(Icons.Filled.Check, null, tint = tint, modifier = Modifier.size(12.dp))
    }
}

/** 「全部 N 个」「收起」「＋ 新建」。 */
@Composable
private fun PlainChip(title: String, icon: ImageVector, dashed: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val color = if (dashed) BiandanAccent else InkSecondary
    Row(
        Modifier.clip(shape)
            .background(if (dashed) Color.Transparent else BackgroundBottom)
            .drawBehind {
                val sw = 1.dp.toPx()
                val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.5.dp.toPx())) else null
                drawRoundRect(
                    if (dashed) BiandanAccent.copy(alpha = 0.7f) else OutlineColor,
                    topLeft = Offset(sw / 2, sw / 2), size = Size(size.width - sw, size.height - sw),
                    cornerRadius = CornerRadius(size.height / 2), style = Stroke(sw, pathEffect = effect),
                )
            }
            .clickable(onClick = onClick)
            .heightIn(min = 34.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** 偶数颗用分类色，奇数颗偏白，像火星。time 为 null 时静止。 */
private fun DrawScope.drawChipMotes(tint: Color, time: Double?) {
    val w = size.width.toDouble()
    val h = size.height.toDouble()
    val s = density.toDouble()
    val t = time ?: 0.0
    chipMotes.forEachIndexed { i, m ->
        val rise = Motes.rise(m, time)
        val x = m.x * w + sin(t * 1.2 + m.sway) * 3 * s
        val y = h * (1.1 - rise * 1.2)
        val alpha = 0.8 * Motes.fade(rise) * Motes.twinkle(m, time, 8.0, i.toDouble())
        val c = if (i % 2 == 0) tint else CardColor
        drawCircle(c.copy(alpha = alpha.toFloat().coerceIn(0f, 1f)), (m.size * 1.6 * s).toFloat(), Offset(x.toFloat(), y.toFloat()))
    }
}
