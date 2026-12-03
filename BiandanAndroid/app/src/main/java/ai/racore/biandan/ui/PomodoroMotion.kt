package ai.racore.biandan.ui

import ai.racore.biandan.core.MotionLevel
import ai.racore.biandan.core.MotionStyle
import ai.racore.biandan.core.ParticlePalette
import ai.racore.biandan.core.PomodoroDialMath
import ai.racore.biandan.core.PomodoroDialStyle
import ai.racore.biandan.core.PomodoroDurationScale
import ai.racore.biandan.core.PomodoroSession
import ai.racore.biandan.core.PomodoroStars
import ai.racore.biandan.theme.BackgroundBottom
import ai.racore.biandan.theme.CardColor
import ai.racore.biandan.theme.InkColor
import ai.racore.biandan.theme.InkSecondary
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// 番茄钟倒计时圆环和时长选择（Swift PomodoroDial.swift / PomodoroDialStyles.swift / PomodoroDurationSlider.swift）。
// 样式在「设置 → 动画 → 倒计时样式」里选，默认「液体」。水位、星点亮几颗是数据，任何档位都显示；
// 只有大圆环（≥ 60dp）的波浪、星点闪烁是动画，只在「完整」档、页面在前台、没有暂停时才动。小圆环一律静止。

/** 按剩余时间分 4 段配色，每段 25%：绿 → 蓝 → 黄 → 红；暂停时灰色。 */
object PomodoroPalette {
    val phases = listOf(Color(0xFF5DB65A), Color(0xFF4BA9E0), Color(0xFFF5B800), Color(0xFFE5483A))

    fun color(s: PomodoroSession, nowMillis: Long): Color =
        if (s.isPaused) InkSecondary else phases[PomodoroSession.phase(s.remainingFraction(nowMillis))]

    fun percent(s: PomodoroSession, nowMillis: Long): Int = (s.remainingFraction(nowMillis) * 100).roundToInt()
}

/**
 * 剩余时间圆环：满圈表示刚开始，越转越少。[fraction] 是剩余比例（0…1）。
 * 剩余比例变化用 0.9 秒线性过渡，星点边界那颗是慢慢暗下去的。
 */
@Composable
fun PomodoroDial(fraction: Float, color: Color, paused: Boolean, size: Dp, stroke: Dp, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val style = motion.dialStyle
    val big = size.value >= PomodoroDialMath.BIG_DP
    val shown by animateFloatAsState(
        fraction.coerceIn(0f, 1f), motionSpec(MotionStyle.Steady(MotionStyle.Linear(0.9))), label = "pomodoroDial",
    )
    val time = rememberMotionTime(active = big && !paused && style != PomodoroDialStyle.CLASSIC)
    // 每过 1/4（颜色换一段）大圆环里的水晃一下：先晃到 1，再用 Q弹 弹簧衰减回 0。
    val slosh = remember { Animatable(0f) }
    val bouncy = motionSpec<Float>(MotionStyle.BOUNCY)
    val phase = PomodoroSession.phase(fraction.toDouble())
    val lastPhase = remember { intArrayOf(phase) }
    LaunchedEffect(phase) {
        if (phase == lastPhase[0]) return@LaunchedEffect
        lastPhase[0] = phase
        if (style == PomodoroDialStyle.LIQUID && big && !paused && motion.effectiveLevel == MotionLevel.FULL) {
            slosh.snapTo(1f)
            slosh.animateTo(0f, bouncy)
        }
    }
    Canvas(modifier.size(size)) {
        val lw = stroke.toPx()
        val t = time.value
        when (style) {
            PomodoroDialStyle.CLASSIC -> drawClassicDial(shown, color, lw)
            PomodoroDialStyle.LIQUID -> drawLiquidDial(shown, color, lw, big, t, slosh.value.toDouble())
            PomodoroDialStyle.STARS -> drawStarDial(shown, color, lw, big, t)
        }
        // 新样式的大圆环中间压着倒计时文字，不再叠暂停符号（经典样式保持原样）。
        if (paused && (style == PomodoroDialStyle.CLASSIC || !big)) drawPauseMark(color)
    }
}

private fun DrawScope.drawClassicDial(f: Float, color: Color, lw: Float) {
    val inset = lw / 2
    val arc = Size(size.width - lw, size.height - lw)
    drawArc(color.copy(alpha = 0.22f), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(lw))
    drawArc(color, -90f, 360f * f, false, Offset(inset, inset), arc, style = Stroke(lw, cap = StrokeCap.Round))
}

private fun DrawScope.drawPauseMark(color: Color) {
    val h = size.minDimension * 0.34f
    val bw = h * 0.3f
    val gap = h * 0.24f
    val y = center.y - h / 2
    drawRoundRect(color, Offset(center.x - gap / 2 - bw, y), Size(bw, h), CornerRadius(bw / 3))
    drawRoundRect(color, Offset(center.x + gap / 2, y), Size(bw, h), CornerRadius(bw / 3))
}

/** 一条水面波浪；[surfaceOnly] 时只要水面那条线（画高光用）。 */
private fun wavePath(box: Rect, level: Double, amplitude: Double, tilt: Double, phase: Double, frequency: Double, surfaceOnly: Boolean = false): Path {
    val path = Path()
    val baseY = box.bottom - box.height * level
    val steps = 48
    for (i in 0..steps) {
        val fx = i.toDouble() / steps
        val x = (box.left + box.width * fx).toFloat()
        val y = (baseY + amplitude * sin(fx * 2 * PI * frequency + phase) + tilt * (fx - 0.5)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    if (!surfaceOnly) {
        path.lineTo(box.right, box.bottom)
        path.lineTo(box.left, box.bottom)
        path.close()
    }
    return path
}

/** 液体：圆圈里的水随剩余时间慢慢流走。大圆环平时左右轻轻摇，每过 1/4 再额外晃一下（[slosh]）。 */
private fun DrawScope.drawLiquidDial(f: Float, color: Color, lw: Float, big: Boolean, time: Double?, slosh: Double) {
    val w = size.minDimension
    val ringW = if (big) lw * 0.45f else max(1.dp.toPx(), lw * 0.55f)
    val inset = if (big) lw * 0.9f else max(1.5.dp.toPx(), lw * 0.7f)
    drawCircle(color.copy(alpha = if (big) 0.35f else 0.5f), radius = w / 2 - ringW / 2, style = Stroke(ringW))
    val r = w / 2 - inset
    if (r <= 0f) return
    drawCircle(color.copy(alpha = 0.07f), r)
    val level = PomodoroDialMath.visualLevel(f.toDouble())
    if (level <= 0.0) return
    val box = Rect(center.x - r, center.y - r, center.x + r, center.y + r)
    val clip = Path().apply { addOval(box) }
    val t = time ?: 0.0
    val W = w.toDouble()
    val sway = if (big) sin(t * 0.9) * W * 0.05 else 0.0
    val frontAmp = if (big) W * 0.045 + slosh * W * 0.07 else W * 0.06
    val frontTilt = if (big) sway + slosh * W * 0.16 else 0.0
    val frontPhase = if (big) -t * 2.3 else 0.6
    val frontFreq = if (big) 1.25 else 1.0
    clipPath(clip) {
        if (big) {
            // 后层：波长更长、往反方向摇，和前层错开，看起来有纵深。
            drawPath(wavePath(box, level + 0.015, W * 0.04 + slosh * W * 0.06, -sway * 0.7 - slosh * W * 0.14, t * 1.7 + 1.1, 0.85), color.copy(alpha = 0.24f))
        }
        // 小圆环里水是唯一的信息，颜色深一些；大圆环上面压着倒计时文字，浅一些。
        drawPath(
            wavePath(box, level, frontAmp, frontTilt, frontPhase, frontFreq),
            Brush.verticalGradient(
                listOf(color.copy(alpha = if (big) 0.55f else 0.85f), color.copy(alpha = if (big) 0.32f else 0.6f)),
                startY = box.top, endY = box.bottom,
            ),
        )
        if (big) {
            // 水面高光：沿前层波浪描一条亮线。
            drawPath(
                wavePath(box, level, frontAmp, frontTilt, frontPhase, frontFreq, surfaceOnly = true),
                CardColor.copy(alpha = 0.75f),
                style = Stroke(max(1.2.dp.toPx(), lw * 0.22f), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/** 星点：一圈星点从 12 点钟方向顺时针排，剩余越少亮着的越少；最前面那颗更大、发光，大圆环里亮着的星会轻轻闪。 */
private fun DrawScope.drawStarDial(f: Float, color: Color, lw: Float, big: Boolean, time: Double?) {
    val count = PomodoroStars.count(big)
    val fraction = f.toDouble()
    val tip = PomodoroStars.tipIndex(count, fraction)
    val radius = size.minDimension / 2 - lw / 2
    val dot = lw * 0.42f
    for (i in 0 until count) {
        val a = (-90 + 360 * (i + 0.5) / count) * PI / 180
        val p = Offset(center.x + radius * cos(a).toFloat(), center.y + radius * sin(a).toFloat())
        // 熄灭的星：淡淡的小点，看得出整圈有多长。
        drawCircle(color.copy(alpha = 0.18f), dot * 0.65f, p)
        val b = PomodoroStars.brightness(i, count, fraction)
        if (b <= 0.0) continue
        var alpha = b
        if (time != null) alpha *= 0.7 + 0.3 * sin(time * (1.6 + (i % 5) * 0.37) + i * 1.3)
        val isTip = i == tip
        val r = dot * (if (isTip) (if (big) 1.7f else 1.35f) else 1f)
        if (isTip && big) {
            val pulse = time?.let { 0.75 + 0.25 * sin(it * 3.2) } ?: 1.0
            val g = r * 2.2f + lw * 0.8f
            drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = (0.55 * b * pulse).toFloat().coerceIn(0f, 1f)), Color.Transparent), center = p, radius = g),
                g, p,
            )
        }
        drawCircle(color.copy(alpha = alpha.toFloat().coerceIn(0f, 1f)), r, p)
        if (isTip && big) {
            // 十字星芒。
            val length = r * (time?.let { 2.2 + 0.6 * sin(it * 3.2) } ?: 2.5).toFloat()
            val c = CardColor.copy(alpha = (0.9 * b).toFloat().coerceIn(0f, 1f))
            val sw = max(1.dp.toPx(), lw * 0.12f)
            drawLine(c, Offset(p.x - length, p.y), Offset(p.x + length, p.y), sw)
            drawLine(c, Offset(p.x, p.y - length), Offset(p.x, p.y + length), sw)
        }
    }
}

// ---- 时长选择 ----

/**
 * 时长选择：大号分钟数 + 一句说明 + 暖色粒子滑杆（15 / 25 / 45 / 60）+「其他时长」微调（5 分钟一档，5…180）。
 * 不在档位上的时长，滑块停在相邻两档之间。番茄钟页和「更多 → 番茄钟」共用。
 */
@Composable
fun PomodoroDurationPicker(minutes: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, trackHeight: Dp = 44.dp) {
    val scale = PomodoroDurationScale
    val stops = scale.stops
    val exact = scale.index(minutes)
    val pos = scale.position(minutes)
    val sel = exact ?: scale.nearestIndex(pos)
    val tint = ParticlePalette.WARM.color(pos)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$minutes", fontSize = 34.sp, fontWeight = FontWeight.Black, color = InkColor, modifier = Modifier.alignByBaseline())
            Spacer(Modifier.width(4.dp))
            Text("分钟", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary, modifier = Modifier.alignByBaseline())
            Spacer(Modifier.weight(1f))
            Text(scale.caption(minutes), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = tint, modifier = Modifier.alignByBaseline())
        }
        ParticleStopSlider(
            sel, { onChange(stops[it]) },
            stops.mapIndexed { i, m -> ParticleStop("$m 分", if (i == sel) "$minutes" else "$m") },
            palette = ParticlePalette.WARM, trackHeight = trackHeight, description = "专注时长",
            restPosition = if (exact == null) pos else null,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("其他时长（5 分钟一档）", fontSize = 12.sp, color = InkSecondary, modifier = Modifier.weight(1f))
            StepButton("−", "减少 5 分钟", minutes > scale.range.first) { onChange(scale.stepped(minutes, -1)) }
            StepButton("+", "增加 5 分钟", minutes < scale.range.last) { onChange(scale.stepped(minutes, 1)) }
        }
    }
}

@Composable
private fun StepButton(text: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(BackgroundBottom)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = InkColor)
    }
}
