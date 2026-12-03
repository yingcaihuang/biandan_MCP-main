package ai.racore.biandan.ui

import ai.racore.biandan.core.CompletionFeedback
import ai.racore.biandan.core.MotionLevel
import ai.racore.biandan.core.MotionStyle
import ai.racore.biandan.core.OccurrenceItem
import ai.racore.biandan.core.OccurrenceStatus
import ai.racore.biandan.theme.BiandanAccent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// 待办卡片的完成圆圈（Swift IOSCompletionCircle.swift）：按下缩小再弹回（「卡片弹簧手感」）；
// 点完成时圆点和对勾从小弹到正常大小，「完整」档还冒一圈小光点、轻震，停一下再真正完成。
// 撤销完成、恢复不播放；滑动操作、「更多」面板、同步带来的变化不走这里。

private val burstAngles = (0 until 8).map { (it * 45 + 22.5) * PI / 180 }

@Composable
fun CompletionCircle(st: AppState, item: OccurrenceItem, tint: Color, modifier: Modifier = Modifier, size: Dp = 30.dp) {
    val motion = LocalMotion.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val done = item.status == OccurrenceStatus.COMPLETED
    val latest by rememberUpdatedState(item)
    var completing by remember(item.id) { mutableStateOf(false) }
    var filling by remember(item.id) { mutableStateOf(false) }
    val fill = remember(item.id) { Animatable(0f) }
    /** 小光点的进度；1 = 播完（透明）。 */
    val burst = remember(item.id) { Animatable(1f) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && motion.cardSpringActive) 0.78f else 1f, motionSpec(MotionStyle.SNAPPY), label = "circlePress")

    // 状态真的变了（完成成功）就收起；写入失败、状态没变时由下面的兜底收起。
    LaunchedEffect(item.status) {
        if (completing || filling) { completing = false; filling = false; fill.snapTo(0f); burst.snapTo(1f) }
    }

    fun tap() {
        if (completing) return
        val cur = latest
        val curDone = cur.status == OccurrenceStatus.COMPLETED
        if (cur.progress.targetCount > 1 && !curDone) { st.progress(cur); return }
        val feedback = CompletionFeedback.mode(motion.effectiveLevel, motion.celebrate, cur.status == OccurrenceStatus.PENDING)
        if (feedback == CompletionFeedback.NONE) {
            st.toggleDone(cur); if (!curDone) st.buzz(); return
        }
        completing = true; filling = true
        scope.launch {
            if (feedback == CompletionFeedback.FULL) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                fill.snapTo(0.2f)
                launch { burst.snapTo(0f); burst.animateTo(1f, tween(450, easing = LinearOutSlowInEasing)) }
                launch { fill.animateTo(1f, MotionStyle.BOUNCY.spec(MotionLevel.FULL)) }
            } else {
                fill.snapTo(1f)
            }
            delay(feedback.delayMs)
            st.toggleDone(latest)
            if (feedback == CompletionFeedback.QUICK) st.buzz()
            delay(CompletionFeedback.FALLBACK_MS)
            completing = false; filling = false; fill.snapTo(0f); burst.snapTo(1f)
        }
    }

    Box(
        modifier.size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .semantics { contentDescription = if (done) "标记为未完成" else "标记为完成"; role = Role.Button }
            .clickable(interaction, indication = null) { tap() }
            .drawBehind {
                val d = this.size.minDimension
                val r = d / 2
                val sw = 2.5.dp.toPx()
                if (done) drawCircle(tint, r) else drawCircle(tint, r - sw / 2, style = Stroke(sw))
                if (!done && filling) drawCircle(tint, r * fill.value.coerceAtLeast(0f))
                val b = burst.value
                if (b < 1f) {
                    val a = 1f - b
                    drawCircle(tint.copy(alpha = 0.7f * a), r * (1 + b), style = Stroke(1.5.dp.toPx()))
                    val dist = d * (0.6f + 0.55f * b)
                    val len = d * (0.31f - 0.15f * b)
                    burstAngles.forEachIndexed { i, ang ->
                        val dir = Offset(sin(ang).toFloat(), -cos(ang).toFloat())
                        val color = if (i % 2 == 0) tint else BiandanAccent
                        drawLine(color.copy(alpha = a), center + dir * (dist - len / 2), center + dir * (dist + len / 2), d * 0.12f, StrokeCap.Round)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (done) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
        else if (filling) Icon(
            Icons.Filled.Check, null, tint = Color.White,
            modifier = Modifier.size(size * 0.6f).graphicsLayer { val f = fill.value; scaleX = f; scaleY = f },
        )
    }
}
