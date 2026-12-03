package ai.racore.biandan.ui

import ai.racore.biandan.core.MotionLevel
import ai.racore.biandan.core.MotionPrefs
import ai.racore.biandan.core.MotionStyle
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.core.content.ContextCompat

/**
 * 系统里和动画有关的状态（Swift MotionSettings 的系统部分）。
 * Android 没有「减弱动态效果」开关：动画时长缩放为 0（开发者选项，或无障碍里的「移除动画」）时按「精简」处理；
 * 省电模式只停循环动画。应用退到后台时 Compose 不再出帧，循环动画自然暂停。
 */
object SystemMotion {
    fun reduceMotion(context: Context): Boolean = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

    fun lowPower(context: Context): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true

    /** 让 [state] 跟着系统变化：省电模式广播、动画时长缩放设置。在 Application.onCreate 里调一次。 */
    fun observe(context: Context, state: AppState) {
        val app = context.applicationContext
        val refresh = { state.setSystemMotion(reduceMotion(app), lowPower(app)) }
        refresh()
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) { refresh() }
        }, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        app.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { refresh() }
            },
        )
    }
}

/** 当前的动画设置（含系统状态）。MainActivity 里提供，任何界面都能读。 */
val LocalMotion = compositionLocalOf { MotionPrefs() }

/** 按档位换算成 Compose 的动画参数；不做动画时是 snap()（立即到位）。 */
fun <T> MotionStyle.spec(level: MotionLevel): FiniteAnimationSpec<T> = resolved(level)?.toSpec() ?: snap()

/** 按档位换算；不做动画时返回 null（给 animateItem 这类「null = 不动」的参数用）。 */
fun <T> MotionStyle.specOrNull(level: MotionLevel): FiniteAnimationSpec<T>? = resolved(level)?.spec(MotionLevel.FULL)

/** 按当前档位换算：新写的动画都用它，不要直接写 tween / spring。 */
@Composable
fun <T> motionSpec(style: MotionStyle): FiniteAnimationSpec<T> = style.spec(LocalMotion.current.effectiveLevel)

private fun ms(seconds: Double): Int = (seconds * 1000).toInt().coerceAtLeast(0)

private fun <T> MotionStyle.toSpec(): FiniteAnimationSpec<T> = when (this) {
    is MotionStyle.EaseInOut -> tween(ms(seconds), easing = FastOutSlowInEasing)
    is MotionStyle.EaseOut -> tween(ms(seconds), easing = LinearOutSlowInEasing)
    is MotionStyle.EaseIn -> tween(ms(seconds), easing = FastOutLinearInEasing)
    is MotionStyle.Linear -> tween(ms(seconds), easing = LinearEasing)
    is MotionStyle.Spring -> spring(dampingRatio = damping.toFloat(), stiffness = MotionStyle.stiffness(response))
    is MotionStyle.FullOnly -> inner.toSpec()
    is MotionStyle.Steady -> inner.toSpec()
}
