package ai.racore.biandan.ui

import ai.racore.biandan.core.MotionLevel
import ai.racore.biandan.core.MotionStyle
import ai.racore.biandan.core.Motes
import ai.racore.biandan.core.PadRect
import ai.racore.biandan.core.Quadrant
import ai.racore.biandan.core.QuadrantPadLayout
import ai.racore.biandan.theme.CardColor
import ai.racore.biandan.theme.InkColor
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// 四象限粒子面板（Swift QuadrantParticlePad.swift）：2×2 色块，排列和四象限页一致；每块飘着自己颜色的光点，
// 选中的那块更亮、更多、微微放大；发光滑块可以拖到别的象限（跨过中线时轻震），松手弹簧吸到那一块中间；点一下也能选。
// 不用 BoxWithConstraints：下拉菜单会量内容的固有宽度，SubcomposeLayout 不支持。

private val padMotes = Motes.generate(16, 0.08, 0.16, 0.8, 1.2)

@Composable
fun QuadrantParticlePad(
    selection: Quadrant,
    onSelect: (Quadrant) -> Unit,
    /** 任务当前所在的象限，打 ✓；批量操作时传 null。 */
    current: Quadrant?,
    modifier: Modifier = Modifier,
    height: Dp = 170.dp,
) {
    val motion = LocalMotion.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val time = rememberMotionTime()
    var size by remember { mutableStateOf(IntSize.Zero) }
    var drag by remember { mutableStateOf<Offset?>(null) }
    val latestSel by rememberUpdatedState(selection)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val dragQuadrant = remember { arrayOfNulls<Quadrant>(1) }
    val snapOffset = motionSpec<Offset>(MotionStyle.SNAPPY)
    val follow: FiniteAnimationSpec<Offset> =
        if (motion.effectiveLevel == MotionLevel.OFF) snap() else spring(dampingRatio = 0.86f, stiffness = MotionStyle.stiffness(0.15))
    val gap = with(density) { 6.dp.toPx() }
    val margin = with(density) { 14.dp.toPx() }
    val w = size.width.toFloat()
    val h = size.height.toFloat()
    val selRect = QuadrantPadLayout.rect(selection, w.toDouble(), h.toDouble(), gap.toDouble())
    val target = drag?.let { Offset(it.x.coerceIn(margin, max(margin, w - margin)), it.y.coerceIn(margin, max(margin, h - margin))) }
        ?: Offset(selRect.midX.toFloat(), selRect.midY.toFloat())
    val thumbPos by animateOffsetAsState(target, if (drag != null) follow else snapOffset, label = "padThumb")
    val thumbScale by animateFloatAsState(if (drag != null && motion.cardSpringActive) 1.15f else 1f, motionSpec(MotionStyle.SNAPPY), label = "padPress")

    fun pick(q: Quadrant) {
        if (q == selection) return
        onSelect(q)
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    Box(
        // 四周留 4dp：选中的格子放大 3% 时不贴边、不出界。
        modifier.fillMaxWidth().height(height).padding(4.dp).onSizeChanged { size = it }
            .semantics(mergeDescendants = true) {
                contentDescription = "移到象限"
                stateDescription = selection.title
                customActions = QuadrantPadLayout.order.map { q -> CustomAccessibilityAction("选「${q.title}」") { pick(q); true } }
            }
            .particleDrag(onMove = { p, s ->
                drag = p
                val q = QuadrantPadLayout.quadrantAt(p.x.toDouble(), p.y.toDouble(), s.width.toDouble(), s.height.toDouble())
                val last = dragQuadrant[0] ?: latestSel
                dragQuadrant[0] = q
                if (q != last) {
                    latestOnSelect(q)
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
            }, onEnd = { drag = null; dragQuadrant[0] = null }),
    ) {
        if (size != IntSize.Zero) {
            QuadrantPadLayout.order.forEach { q ->
                val r = QuadrantPadLayout.rect(q, w.toDouble(), h.toDouble(), gap.toDouble())
                PadCell(q, q == selection, q == current, r, time, motion.cardSpringActive)
            }
            val tint = quadrantColor(selection)
            val d = 28.dp
            val dPx = with(density) { d.toPx() }
            Canvas(Modifier.matchParentSize()) {
                val breathe = time.value?.let { 0.55 + 0.2 * sin(it * 2.4) } ?: 0.6
                val r = dPx * 0.9f
                drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = (0.5 * breathe).toFloat()), Color.Transparent), center = thumbPos, radius = r), r, thumbPos)
            }
            Box(
                Modifier.offset { IntOffset((thumbPos.x - dPx / 2).roundToInt(), (thumbPos.y - dPx / 2).roundToInt()) }
                    .size(d)
                    .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale }
                    .shadow(3.dp, CircleShape)
                    .background(CardColor, CircleShape)
                    .border(2.5.dp, tint, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(10.dp).background(tint, CircleShape)) }
        }
    }
}

@Composable
private fun PadCell(q: Quadrant, selected: Boolean, isCurrent: Boolean, r: PadRect, time: State<Double?>, spring: Boolean) {
    val density = LocalDensity.current
    val tint = quadrantColor(q)
    val scale by animateFloatAsState(if (selected && spring) 1.03f else 1f, motionSpec(MotionStyle.SNAPPY), label = "padCell")
    val shape = RoundedCornerShape(12.dp)
    val wDp = with(density) { r.width.toFloat().toDp() }
    val hDp = with(density) { r.height.toFloat().toDp() }
    Box(
        Modifier.offset { IntOffset(r.x.roundToInt(), r.y.roundToInt()) }
            .size(wDp, hDp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(CardColor)
            .background(tint.copy(alpha = if (selected) 0.24f else 0.09f))
            .drawBehind { drawPadMotes(tint, selected, q.ordinal, time.value) }
            .border(if (selected) 2.dp else 1.dp, tint.copy(alpha = if (selected) 1f else 0.45f), shape),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                q.title, fontSize = 13.sp, maxLines = 1,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) tint else InkColor.copy(alpha = 0.8f),
            )
            if (isCurrent) {
                Spacer(Modifier.width(3.dp))
                Icon(Icons.Filled.Check, "当前象限", tint = tint, modifier = Modifier.size(12.dp))
            }
        }
    }
}

/** 选中的象限 16 颗、亮；其余 6 颗、淡。time 为 null 时静止。 */
private fun DrawScope.drawPadMotes(tint: Color, selected: Boolean, seed: Int, time: Double?) {
    val w = size.width.toDouble()
    val h = size.height.toDouble()
    val s = density.toDouble()
    val t = time ?: 0.0
    padMotes.take(if (selected) padMotes.size else 6).forEachIndexed { i, m ->
        // 每个象限错开一点，看起来不是同一套。
        val rise = Motes.rise(m, time, seed * 0.27)
        val x = Motes.frac(m.x + seed * 0.31) * w + sin(t * 1.1 + m.sway) * 4 * s
        val y = h * (1.05 - rise * 1.1)
        val alpha = (if (selected) 0.85 else 0.35) * Motes.fade(rise) * Motes.twinkle(m, time, 8.0, i.toDouble())
        val r = m.size * (if (selected) 1.7 else 1.1) * s
        drawCircle(tint.copy(alpha = alpha.toFloat().coerceIn(0f, 1f)), r.toFloat(), Offset(x.toFloat(), y.toFloat()))
    }
}
