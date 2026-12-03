package ai.racore.biandan.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * 循环动画用的时钟（Swift MotionTimeline）：返回秒数；不该动时为 null，画面应停在静止状态。
 * 只在「完整」档、不是省电模式、页面在前台、[active] 为 true 时走，默认每秒 30 帧。
 * 在 Canvas / drawBehind 里读 `.value`，只重画、不重组。
 */
@Composable
fun rememberMotionTime(active: Boolean = true, fps: Int = 30): State<Double?> {
    val motion = LocalMotion.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val running = motion.allowsLoops && resumed && active
    val time = remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(running, fps) {
        if (!running) { time.value = null; return@LaunchedEffect }
        val interval = 1_000_000_000L / fps.coerceAtLeast(1)
        var last = Long.MIN_VALUE / 2
        while (true) {
            withFrameNanos { now ->
                if (now - last >= interval) {
                    last = now
                    // 取一小时内的余数，Double 精度够用。
                    time.value = (now % 3_600_000_000_000L) / 1e9
                }
            }
        }
    }
    return time
}
