package ai.racore.biandan.ui

import ai.racore.biandan.core.MotionLevel
import ai.racore.biandan.core.MotionStyle
import ai.racore.biandan.core.Motes
import ai.racore.biandan.core.ParticlePalette
import ai.racore.biandan.core.ParticleStops
import ai.racore.biandan.theme.BackgroundBottom
import ai.racore.biandan.theme.CardColor
import ai.racore.biandan.theme.InkSecondary
import ai.racore.biandan.theme.OutlineColor
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// 粒子档位滑杆（Swift ParticleSlider.swift）：米色轨道，已选部分是渐变色，里面飘着往上升的光点；
// 白色圆形滑块上写着短字（分钟数、几号）。拖动跟手，松手弹簧吸附，跨档轻震；点档位文字直接跳过去。
// 光点飘动、滑块光晕呼吸只在「完整」档、页面在前台时动（rememberMotionTime）；按下放大跟「卡片弹簧手感」。

internal fun ParticlePalette.color(t: Double, alpha: Float = 1f): Color = Color(at(t).argb()).copy(alpha = alpha.coerceIn(0f, 1f))

internal fun ParticlePalette.brush(endX: Float): Brush =
    Brush.horizontalGradient(*stops.map { it.first.toFloat() to Color(0xFF000000L or it.second) }.toTypedArray(), startX = 0f, endX = endX)

/**
 * 粒子组件共用的手势：按下就跟手，并把事件全部吃掉，外层的底部弹层、下拉菜单不会跟着拖动或滚动。
 * [onMove] 收到手指位置和组件大小；松手或手势被打断时调 [onEnd]。
 */
internal fun Modifier.particleDrag(onMove: (Offset, IntSize) -> Unit, onEnd: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        try {
            onMove(down.position, size)
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                event.changes.forEach { it.consume() }
                if (!change.pressed) break
                onMove(change.position, size)
            }
        } finally {
            onEnd()
        }
    }
}

/** 粒子滑杆上的一档：轨道下面的文字（如「明天」）和滑块上的短字（如「2」号）。 */
data class ParticleStop(val label: String, val thumb: String)

private val trackMotes = Motes.generate(42, 0.10, 0.22, 0.7, 1.1)

@Composable
fun ParticleStopSlider(
    selection: Int,
    onSelect: (Int) -> Unit,
    stops: List<ParticleStop>,
    modifier: Modifier = Modifier,
    palette: ParticlePalette = ParticlePalette.WARM,
    trackHeight: Dp = 44.dp,
    /** 标记一档（如任务当前的日期）：文字下面多一个小点。 */
    marked: Int? = null,
    description: String = "选择",
    /** 不在任何一档上时（如番茄钟「其他时长」调出的 30 分钟），滑块停在这个位置（0…1）；点任一档文字都会吸过去。 */
    restPosition: Double? = null,
) {
    val motion = LocalMotion.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val count = stops.size
    val current = ParticleStops.clamp(selection, count)
    var dragPos by remember { mutableStateOf<Float?>(null) }
    val snapSpec = motionSpec<Float>(MotionStyle.SNAPPY)
    val follow: FiniteAnimationSpec<Float> =
        if (motion.effectiveLevel == MotionLevel.OFF) snap() else spring(dampingRatio = 0.86f, stiffness = MotionStyle.stiffness(0.15))
    val target = dragPos ?: (restPosition ?: ParticleStops.position(current, count)).toFloat()
    val position by animateFloatAsState(target, if (dragPos != null) follow else snapSpec, label = "particleSlider")
    val pressScale by animateFloatAsState(if (dragPos != null && motion.cardSpringActive) 1.12f else 1f, snapSpec, label = "particleThumb")
    val time = rememberMotionTime()
    var widthPx by remember { mutableIntStateOf(0) }
    val latestCurrent by rememberUpdatedState(current)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestCount by rememberUpdatedState(count)
    // 拖动中认定的当前档：跨档时才回调和轻震，不等外面重组。
    val dragIndex = remember { intArrayOf(-1) }

    fun pick(index: Int) {
        if (count == 0) return
        val i = ParticleStops.clamp(index, count)
        if (i == current && restPosition == null) return
        onSelect(i)
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    val tint = palette.color(position.toDouble())
    Column(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = description
            stateDescription = stops.getOrNull(current)?.label ?: ""
            if (count > 1) {
                progressBarRangeInfo = ProgressBarRangeInfo(current.toFloat(), 0f..(count - 1).toFloat(), steps = (count - 2).coerceAtLeast(0))
                setProgress { v -> pick(v.roundToInt()); true }
            }
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(trackHeight).onSizeChanged { widthPx = it.width }
                .particleDrag(onMove = { p, size ->
                    val n = latestCount
                    if (n > 1) {
                        val pos = ParticleStops.trackPosition(p.x.toDouble(), size.width.toDouble(), size.height / 2.0)
                        dragPos = pos.toFloat()
                        if (dragIndex[0] < 0) dragIndex[0] = latestCurrent
                        val idx = ParticleStops.nearestIndex(pos, n)
                        if (idx != dragIndex[0]) {
                            dragIndex[0] = idx
                            latestOnSelect(idx)
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    }
                }, onEnd = { dragPos = null; dragIndex[0] = -1 }),
        ) {
            Canvas(Modifier.matchParentSize()) { drawParticleTrack(position, count, palette, time.value) }
            val hPx = with(density) { trackHeight.toPx() }
            val d = trackHeight - 6.dp
            val dPx = with(density) { d.toPx() }
            val inset = hPx / 2
            val thumbX = inset + position.coerceIn(0f, 1f) * max(widthPx - 2 * inset, 0f)
            val text = stops.getOrNull(current)?.thumb ?: ""
            val fontSize = with(density) { (d * (if (text.length > 2) 0.3f else 0.4f)).toSp() }
            Box(
                Modifier.offset { IntOffset((thumbX - dPx / 2).roundToInt(), ((hPx - dPx) / 2).roundToInt()) }
                    .size(d)
                    .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                    .shadow(3.dp, CircleShape)
                    .background(CardColor, CircleShape)
                    .border(2.5.dp, tint, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(text, color = tint, fontWeight = FontWeight.Black, maxLines = 1, fontSize = fontSize)
            }
        }
        val insetPx = with(density) { (trackHeight / 2).roundToPx() }
        Layout(
            content = {
                stops.forEachIndexed { i, s ->
                    val on = i == current
                    val scale by animateFloatAsState(if (on) 1.08f else 1f, snapSpec, label = "stopLabel")
                    Column(
                        Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { pick(i) }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            s.label, fontSize = 13.sp, maxLines = 1,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            color = if (on) palette.color(ParticleStops.position(i, count)) else InkSecondary,
                        )
                        Box(Modifier.size(4.dp).alpha(if (i == marked) 1f else 0f).background(InkSecondary, CircleShape))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(Constraints()) }
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placeables.sumOf { it.width } + 2 * insetPx
            val usable = (width - 2 * insetPx).coerceAtLeast(0)
            val height = placeables.maxOfOrNull { it.height } ?: 0
            layout(width, height) {
                placeables.forEachIndexed { i, p ->
                    val center = insetPx + ParticleStops.position(i, count) * usable
                    p.placeRelative((center - p.width / 2.0).roundToInt().coerceIn(0, (width - p.width).coerceAtLeast(0)), 0)
                }
            }
        }
    }
}

/** 轨道：米色底、已选部分渐变、光点、刻度点、滑块光晕。time 为 null 时静止。 */
private fun DrawScope.drawParticleTrack(position: Float, count: Int, palette: ParticlePalette, time: Double?) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val inset = h / 2
    val p = position.coerceIn(0f, 1f)
    val usable = max(w - 2 * inset, 0f)
    val thumbX = inset + p * usable
    val corner = CornerRadius(h / 2)
    val capsule = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, corner)) }
    val scale = h / 40f
    val t = time ?: 0.0
    clipPath(capsule) {
        drawRect(BackgroundBottom)
        drawRect(palette.brush(w), size = Size(min(thumbX + inset, w), h), alpha = 0.32f)
        val active = 0.5 + 0.5 * p
        trackMotes.forEachIndexed { i, m ->
            val rise = Motes.rise(m, time)
            val x = (m.x * w + sin(t * 1.3 + m.sway) * 3 * scale).toFloat()
            val y = (h * (1.1 - rise * 1.2)).toFloat()
            val near = max(0f, 1f - abs(x - thumbX) / (h * 1.6f))
            val fade = Motes.fade(rise)
            if (x <= thumbX && i.toDouble() / trackMotes.size < active) {
                val alpha = min(1.0, (0.45 + 0.45 * p) * Motes.twinkle(m, time, 6.0) * fade + near * 0.35).toFloat()
                val r = (m.size * scale * (1 + 0.7 * near)).toFloat()
                // 靠近滑块的光点偏白，像火星。
                val c = if (near > 0.6f) CardColor else palette.color(x / w.toDouble())
                drawCircle(c.copy(alpha = alpha.coerceIn(0f, 1f)), r, Offset(x, y))
            } else {
                drawCircle(InkSecondary.copy(alpha = (0.22 * fade).toFloat().coerceIn(0f, 1f)), (m.size * scale * 0.7).toFloat(), Offset(x, y))
            }
        }
    }
    drawRoundRect(OutlineColor, cornerRadius = corner, style = Stroke(1.dp.toPx()))
    if (count > 1) for (i in 0 until count) {
        val x = inset + ParticleStops.position(i, count).toFloat() * usable
        drawCircle(if (x <= thumbX + 0.5f) CardColor.copy(alpha = 0.95f) else InkSecondary.copy(alpha = 0.6f), 2.dp.toPx(), Offset(x, h / 2))
    }
    val breathe = time?.let { 0.55 + 0.2 * sin(it * 2.4) } ?: 0.6
    val glowR = (h - 6.dp.toPx()) * 0.95f
    val tint = palette.color(p.toDouble())
    val center = Offset(thumbX, h / 2)
    drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = (0.45 * breathe).toFloat()), Color.Transparent), center = center, radius = glowR), glowR, center)
}
