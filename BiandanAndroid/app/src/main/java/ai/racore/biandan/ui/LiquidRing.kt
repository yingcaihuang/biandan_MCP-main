package ai.racore.biandan.ui

import ai.racore.biandan.core.LiquidRingReaction
import ai.racore.biandan.core.LiquidWave
import ai.racore.biandan.core.MotionLevel
import ai.racore.biandan.core.MotionStyle
import ai.racore.biandan.core.ProgressPalette
import ai.racore.biandan.core.RingSample
import ai.racore.biandan.theme.OutlineColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// 完成率圆环（Swift SummaryProgressRing.swift + LiquidFill.swift）：圆弧从 12 点钟的红色起笔，沿渐变走到当前完成率的颜色；
// 圈内一层液面，高度 = 完成率。波浪平时静止，只在完成率刚变化后动几秒；正好全部完成时往外冒一圈绿光。

private fun rgb(t: Double) = Color(ProgressPalette.at(t).argb())
private val sweepStops = ProgressPalette.PALETTE.stops.map { it.first.toFloat() to Color(0xFF000000L or it.second) }.toTypedArray()

private fun wavePath(level: Float, amplitude: Double, tilt: Double, phase: Double, w: Float): Path {
    val pts = LiquidWave.surface(level.toDouble(), amplitude, tilt, phase, w.toDouble(), w.toDouble())
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts[0].first.toFloat(), pts[0].second.toFloat())
    for (i in 1 until pts.size) path.lineTo(pts[i].first.toFloat(), pts[i].second.toFloat())
    path.lineTo(w, w); path.lineTo(0f, w); path.close()
    return path
}

@Composable
fun ProgressRing(done: Int, total: Int, label: String, modifier: Modifier = Modifier, lineWidth: Dp = 7.dp) {
    val motion = LocalMotion.current
    val sample = RingSample(done, total, label)
    val ratio by animateFloatAsState(sample.ratio.toFloat(), motionSpec(MotionStyle.EaseInOut(0.35)), label = "ring")
    val liquid = motion.liquidRingActive && total > 0
    val slosh = remember { Animatable(0f) }
    var direction by remember { mutableFloatStateOf(1f) }
    var waving by remember { mutableStateOf(false) }
    val ripple = remember { Animatable(1f) }
    var last by remember { mutableStateOf(sample) }
    val latestMotion by rememberUpdatedState(motion)
    LaunchedEffect(sample) {
        val old = last
        last = sample
        if (ripple.value < 1f) ripple.snapTo(1f)
        val r = LiquidRingReaction.make(old, sample, latestMotion.effectiveLevel, latestMotion.liquidRing)
        if (r == null) { waving = false; slosh.snapTo(0f); return@LaunchedEffect }
        direction = if (r.slosh >= 0) 1f else -1f
        slosh.snapTo(abs(r.slosh).toFloat())
        waving = true
        if (r.ripple) launch { ripple.snapTo(0f); ripple.animateTo(1f, tween(700, easing = LinearOutSlowInEasing)) }
        // 等晃动的起始状态先画出来，再用 Q弹 弹簧衰减（会来回摆一两下）。
        launch { delay(16); slosh.animateTo(0f, MotionStyle.BOUNCY.spec(MotionLevel.FULL)) }
        delay(LiquidRingReaction.WAVE_MS)
        waving = false
    }
    val time = rememberMotionTime(active = waving && liquid)
    // 波浪停下时停在最后一帧，不会跳回初始相位。
    val lastT = remember { doubleArrayOf(0.0) }

    Canvas(modifier) {
        val lw = lineWidth.toPx()
        val d = size.minDimension
        val c = center
        val rr = d / 2 - lw / 2
        val tip = rgb(ratio.toDouble())
        if (liquid) {
            drawCircle(tip.copy(alpha = 0.05f), d / 2 - lw, c)
            val lr = d / 2 - lw - 1.dp.toPx()
            val w = lr * 2
            val t = time.value?.also { lastT[0] = it } ?: lastT[0]
            val s = slosh.value.toDouble()
            val dir = direction.toDouble()
            clipPath(Path().apply { addOval(Rect(c, lr)) }) {
                translate(c.x - lr, c.y - lr) {
                    drawPath(wavePath(ratio, w * 0.035 + s * w * 0.07, -s * dir * w * 0.18, t * 1.6 + 1.2, w), tip.copy(alpha = 0.20f))
                    drawPath(
                        wavePath(ratio, w * 0.03 + s * w * 0.09, s * dir * w * 0.22, -t * 2.1, w),
                        Brush.verticalGradient(listOf(tip.copy(alpha = 0.40f), tip.copy(alpha = 0.26f)), startY = 0f, endY = w),
                    )
                }
            }
        } else if (total > 0) {
            drawCircle(tip.copy(alpha = 0.10f), d / 2 - lw, c)
        }
        drawCircle(OutlineColor, rr, c, style = Stroke(lw))
        val green = rgb(1.0)
        if (ratio >= 0.999f) {
            // 满分时整圈纯绿，避免 12 点钟处红绿接缝。
            drawCircle(green, rr, c, style = Stroke(lw))
        } else if (ratio > 0f) {
            rotate(-90f, c) {
                drawArc(Brush.sweepGradient(*sweepStops, center = c), 0f, 360f * ratio, false,
                    topLeft = Offset(c.x - rr, c.y - rr), size = Size(rr * 2, rr * 2), style = Stroke(lw, cap = StrokeCap.Butt))
            }
            // 起笔圆头（红）与末端圆头（当前颜色）。
            drawCircle(rgb(0.0), lw / 2, Offset(c.x, c.y - rr))
            val ang = (-90 + 360 * ratio) * PI / 180
            drawCircle(tip, lw / 2, Offset(c.x + rr * cos(ang).toFloat(), c.y + rr * sin(ang).toFloat()))
        }
        val rp = ripple.value
        if (rp < 1f) drawCircle(green.copy(alpha = 0.75f * (1 - rp)), rr * (1 + 0.35f * rp), c, style = Stroke(lw * 0.6f))
    }
}
