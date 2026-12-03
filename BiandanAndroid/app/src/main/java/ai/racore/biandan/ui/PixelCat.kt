package ai.racore.biandan.ui

import ai.racore.biandan.core.CatSprites
import ai.racore.biandan.core.MotionLevel
import ai.racore.biandan.core.MotionStyle
import ai.racore.biandan.core.PixelCatMood
import ai.racore.biandan.core.PixelCatPose
import ai.racore.biandan.core.PixelSprite
import ai.racore.biandan.core.PomodoroSession
import ai.racore.biandan.core.Quadrant
import ai.racore.biandan.theme.CardColor
import ai.racore.biandan.theme.InkSecondary
import ai.racore.biandan.theme.OutlineColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// 番茄钟像素小猫（Swift PixelCat.swift / PixelArt.swift）：住在「番茄钟」页顶部的小窝里，跟着计时状态变化：
// 没在计时 → 睡觉（z z z）；专注中 → 眨眼、摇尾巴；暂停 → 伸懒腰、打哈欠；计满一个番茄 → 开心地跳、冒爱心
// （计满后 1 分钟内打开也会看到）。「完整」档可以拎起来：被拎着会晃，松手掉下去压扁再弹回；点一下开心一下。
// 「精简」档、省电、页面在后台时只显示每种状态的静态图，「精简」档不能拖；「关闭」档或开关关掉时不显示（调用处判断 pixelCatActive）。

// 比 Mac 的 60pt 高一些：小猫站着时头顶在说明文字下面，不会压住字。
private val LANE_HEIGHT = 76.dp
private val CAT_PIXEL = 3.dp
private val GRASS = listOf(0.08f, 0.15f, 0.44f, 0.9f)

// K 描边 · B 身体 · L 肚子 · P 粉色（耳朵 / 腮红 / 鼻子）· E 眼睛 · W 眼睛高光（DESIGN.md「颜色」Theme.Pixel）
private val catPalette = mapOf(
    'K' to Color(0xFF5A3A1E), 'B' to Color(0xFFF5A64A), 'L' to Color(0xFFFFE6C4),
    'P' to Color(0xFFF29BB0), 'E' to Color(0xFF2B1D12), 'W' to CardColor,
)
private val heartPalette by lazy {
    mapOf('K' to Color(0xFF7A1E16), 'P' to quadrantColor(Quadrant.IMPORTANT_URGENT), 'W' to Color(0xFFF6B3A8))
}
private val grassColor = Color(0xFF5DB65A).copy(alpha = 0.55f)

private fun frac(v: Double) = v - floor(v)

/** 小窝的尺寸（px）：小猫横向能走的范围、地面高度、最多能拎多高。 */
private class CatLane(width: Float, d: Density) {
    val pixel = with(d) { CAT_PIXEL.toPx() }
    val spriteW = CatSprites.WIDTH * pixel
    val spriteH = CatSprites.HEIGHT * pixel
    /** 精灵图左边缘到猫身中心的距离（右边多出一截是尾巴）。 */
    val bodyOffset = CatSprites.BODY_CENTER_COLUMN * pixel
    val minX = bodyOffset + with(d) { 8.dp.toPx() }
    val maxX = max(minX, width - (spriteW - bodyOffset) - with(d) { 6.dp.toPx() })
    val usable = max(maxX - minX, 1f)
    val groundY = with(d) { (LANE_HEIGHT - 9.dp).toPx() }
    val maxLift = max(groundY - spriteH - with(d) { 2.dp.toPx() }, 0f)
    fun restX(fraction: Float) = minX + fraction * usable
    fun clampX(x: Float) = x.coerceIn(minX, maxX)
}

@Composable
fun PomodoroCatStrip(st: AppState, session: PomodoroSession?, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val full = motion.effectiveLevel == MotionLevel.FULL
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    /** 小猫在小窝里的横向位置（0…1），宽度变了也不会跑出去。 */
    var xFraction by remember { mutableFloatStateOf(0.72f) }
    var dragging by remember { mutableStateOf(false) }
    var dragDx by remember { mutableFloatStateOf(0f) }
    var velocity by remember { mutableFloatStateOf(0f) }
    /** 被拎起的高度（px，往上为正）。 */
    var liftPx by remember { mutableFloatStateOf(0f) }
    /** 落地压扁（1 为正常）。 */
    val squash = remember { Animatable(1f) }
    var cheering by remember { mutableStateOf(false) }
    val cheerGen = remember { intArrayOf(0) }
    val time = rememberMotionTime(fps = 12)
    val mood = PixelCatMood.make(session, cheering)
    val swing by animateFloatAsState(
        if (dragging) (-velocity / 35f).coerceIn(-25f, 25f) else 0f, motionSpec(MotionStyle.SNAPPY), label = "catSwing",
    )
    val latestFull by rememberUpdatedState(full)
    val latestBouncy by rememberUpdatedState(motionSpec<Float>(MotionStyle.BOUNCY))

    fun cheer(seconds: Double, buzz: Boolean) {
        val g = ++cheerGen[0]
        cheering = true
        if (buzz) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch {
            delay((seconds * 1000).toLong())
            if (g == cheerGen[0]) cheering = false
        }
    }

    /** 松手：0.18 秒落回地面，先快速压扁，再用 Q弹 弹簧弹回。 */
    fun land(fallDp: Float) {
        scope.launch {
            animate(liftPx, 0f, animationSpec = tween(180, easing = FastOutLinearInEasing)) { v, _ -> liftPx = v }
            squash.snapTo(1f - min(0.28f, fallDp / 120f))
            if (fallDp > 20f) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            squash.animateTo(1f, latestBouncy)
        }
    }

    // 刚计满一个番茄（1 分钟内）打开番茄钟页，或者正看着时计满，都开心一下。
    LaunchedEffect(st.lastPomodoroCompletedAt) {
        val at = st.lastPomodoroCompletedAt ?: return@LaunchedEffect
        if (System.currentTimeMillis() - at < 60_000) cheer(4.0, false)
    }

    val shape = RoundedCornerShape(10.dp)
    Box(
        // 不裁剪：跳起时耳朵、冒出的爱心可以探出小窝上边。
        modifier.height(LANE_HEIGHT).background(CardColor, shape).border(1.dp, OutlineColor, shape)
            // 整行只报一次说明（里面那行字不再单独读出），点按 = 逗小猫。
            .clearAndSetSemantics {
                contentDescription = mood.caption
                onClick("逗小猫") { cheer(1.4, true); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val lane = CatLane(size.width.toFloat(), this)
                    val left = lane.clampX(lane.restX(xFraction)) - lane.bodyOffset
                    val slack = 8.dp.toPx()
                    val hit = Rect(left - slack, lane.groundY - liftPx - lane.spriteH - slack, left + lane.spriteW + slack, lane.groundY + slack)
                    if (!hit.contains(down.position)) return@awaitEachGesture
                    // 按在小猫身上：事件全部吃掉，外面的页面不会跟着滚动。
                    down.consume()
                    var dragged = false
                    var up = false
                    var last = down.position
                    var lastT = down.uptimeMillis
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            event.changes.forEach { it.consume() }
                            if (!change.pressed) { up = true; break }
                            val d = change.position - down.position
                            if (!dragged && latestFull && d.getDistance() > viewConfiguration.touchSlop) {
                                dragged = true
                                dragging = true
                            }
                            if (dragged) {
                                val dt = (change.uptimeMillis - lastT).coerceAtLeast(1L)
                                velocity = (change.position.x - last.x) / dt * 1000f / density
                                last = change.position
                                lastT = change.uptimeMillis
                                dragDx = d.x
                                liftPx = min(lane.maxLift, max(0f, -d.y) + 6.dp.toPx())
                            }
                        }
                    } finally {
                        if (dragged) {
                            val final = lane.clampX(lane.restX(xFraction) + dragDx)
                            xFraction = (final - lane.minX) / lane.usable
                            dragDx = 0f
                            velocity = 0f
                            dragging = false
                            land(liftPx / density)
                        }
                    }
                    if (up && !dragged) cheer(1.4, true)
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val lane = CatLane(size.width, this)
            val p = lane.pixel
            val t = time.value
            val running = t != null
            val pose = if (dragging) PixelCatPose.lifted else PixelCatPose.make(mood, t ?: 0.0, running)
            val g = lane.groundY
            // 地面和几簇小草。
            drawRect(OutlineColor, Offset(0f, g), Size(size.width, 1.dp.toPx()))
            for (f in GRASS) {
                val x = size.width * f
                drawRect(grassColor, Offset(x - p / 2, g - 2 * p), Size(p, 2 * p))
                drawRect(grassColor, Offset(x + p / 2, g - p), Size(p, p))
            }
            val bodyX = lane.clampX(lane.restX(xFraction) + if (dragging) dragDx else 0f)
            // 影子：拎得越高越小越淡。
            val shadow = max(0.4f, 1f - liftPx / 40.dp.toPx())
            val sw = 13 * p * shadow
            val sh = 2 * p * shadow
            drawOval(catPalette.getValue('K').copy(alpha = 0.16f * shadow), Offset(bodyX - sw / 2, g - sh / 2), Size(sw, sh))

            val footY = g - liftPx - pose.hop.toFloat() * p
            val left = bodyX - lane.bodyOffset
            val top = footY - lane.spriteH
            val sx = ((1 + 0.14 * pose.stretch) * (2 - squash.value)).toFloat()
            val sy = ((1 - 0.12 * pose.stretch) * squash.value * pose.breath).toFloat()
            // 被拎着时绕后颈晃；伸懒腰、呼吸、压扁以脚底中心为锚点。
            rotate(swing, Offset(bodyX, top)) {
                scale(sx, sy, Offset(bodyX, footY)) {
                    drawSprite(CatSprites.frame(pose.eyes, pose.tailUp, pose.mouthOpen), catPalette, Offset(left, top), p)
                }
            }
            if (!dragging && mood == PixelCatMood.SLEEPING) drawSnore(measurer, t, bodyX + 4 * p, top, p)
            if (!dragging && mood == PixelCatMood.CHEERING) {
                val q = if (t != null) frac(t / 1.2) else 0.3
                val hp = p * 0.8f
                val heart = CatSprites.heart
                val cy = top - 2 * p - q.toFloat() * 6 * p
                drawSprite(
                    heart, heartPalette, Offset(bodyX - heart.width * hp / 2, cy - heart.height * hp / 2), hp,
                    alpha = if (t != null) (1 - q * q).toFloat() else 1f,
                )
            }
        }
        Text(
            if (dragging) "被拎起来了！" else mood.caption, fontSize = 11.sp, color = InkSecondary,
            modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}

/** 把像素图画成方块；多画一点点，避免方块之间出现细缝。 */
private fun DrawScope.drawSprite(sprite: PixelSprite, palette: Map<Char, Color>, topLeft: Offset, pixel: Float, alpha: Float = 1f) {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0f) return
    val seam = 0.6f
    sprite.rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, ch ->
            if (ch != '.') palette[ch]?.let {
                drawRect(it, Offset(topLeft.x + x * pixel, topLeft.y + y * pixel), Size(pixel + seam, pixel + seam), alpha = a)
            }
        }
    }
}

/** 睡觉冒出的 z：会动时三个 z 依次往右上飘、变大、淡出；静止时一个「z z」。 */
private fun DrawScope.drawSnore(measurer: TextMeasurer, t: Double?, x: Float, topY: Float, p: Float) {
    if (t != null) {
        for (i in 0 until 3) {
            val q = frac(t * 0.3 + i / 3.0)
            val layout = measurer.measure("z", TextStyle(fontSize = (8 + 5 * q).sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace))
            val cx = x + q.toFloat() * 5 * p
            val cy = topY + 2 * p - q.toFloat() * 6 * p
            drawText(
                layout, color = InkSecondary,
                topLeft = Offset(cx - layout.size.width / 2f, cy - layout.size.height / 2f),
                alpha = sin(q * PI).toFloat().coerceIn(0f, 1f),
            )
        }
    } else {
        val layout = measurer.measure("z z", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace))
        drawText(layout, color = InkSecondary, topLeft = Offset(x + 3 * p - layout.size.width / 2f, topY - p - layout.size.height / 2f))
    }
}
