package ai.racore.biandan.core

import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow

// 动效统一入口（Swift App/Motion.swift）。档位、系统「移除动画」、省电模式都在这里换算成「要不要动、动多久」。
// 新写的动画不要直接写 tween / spring / infiniteRepeatable，先经过 MotionStyle.resolved(档位)。

/** 设置 › 动画 里的三个档位。存储值与 Mac / iOS 相同：full / reduced / off。 */
enum class MotionLevel(val wire: String, val title: String, private val rank: Int) {
    FULL("full", "完整", 2),
    REDUCED("reduced", "精简", 1),
    OFF("off", "关闭", 0);

    fun isBelow(other: MotionLevel): Boolean = rank < other.rank
    fun atMost(other: MotionLevel): MotionLevel = if (rank <= other.rank) this else other

    companion object {
        fun fromWire(value: String?): MotionLevel = entries.firstOrNull { it.wire == value } ?: FULL

        /** 最终生效的档位：系统关了动画（动画时长缩放为 0）时最多按「精简」。 */
        fun effective(preferred: MotionLevel, systemReduceMotion: Boolean): MotionLevel =
            if (systemReduceMotion) preferred.atMost(REDUCED) else preferred

        /** 循环动画只在「完整」档、且不是省电模式时运行。 */
        fun loopsAllowed(effective: MotionLevel, lowPower: Boolean): Boolean = effective == FULL && !lowPower
    }
}

/** 番茄钟倒计时样式（Swift PomodoroDialStyle），默认液体。不受档位限制：「精简」「关闭」档静止显示。 */
enum class PomodoroDialStyle(val wire: String, val title: String) {
    CLASSIC("classic", "经典"),
    LIQUID("liquid", "液体"),
    STARS("stars", "星点");

    companion object {
        fun fromWire(value: String?): PomodoroDialStyle = entries.firstOrNull { it.wire == value } ?: LIQUID
    }
}

/** 动画曲线。按档位换算：「关闭」一律不动；「精简」时长不超过 0.2 秒、弹簧改成 easeOut。 */
sealed class MotionStyle {
    data class EaseInOut(val seconds: Double) : MotionStyle()
    data class EaseOut(val seconds: Double) : MotionStyle()
    data class EaseIn(val seconds: Double) : MotionStyle()
    data class Linear(val seconds: Double) : MotionStyle()
    /** response（秒）、damping（阻尼比，1 不回弹）与 SwiftUI 的 spring(response:dampingFraction:) 同义。 */
    data class Spring(val response: Double, val damping: Double) : MotionStyle()
    /** 只在「完整」档播放：滚动定位、抖动提示这类位移明显的动画。 */
    data class FullOnly(val inner: MotionStyle) : MotionStyle()
    /** 「精简」档也保持原样：进度、倒计时这类跟着数据走的平滑过渡；「关闭」时才去掉。 */
    data class Steady(val inner: MotionStyle) : MotionStyle()

    /** 在指定档位下实际使用的曲线；null 表示不做动画。 */
    fun resolved(level: MotionLevel): MotionStyle? = when (this) {
        is FullOnly -> if (level == MotionLevel.FULL) inner.resolved(MotionLevel.FULL) else null
        is Steady -> if (level == MotionLevel.OFF) null else inner.resolved(MotionLevel.FULL)
        else -> when (level) {
            MotionLevel.OFF -> null
            MotionLevel.FULL -> this
            MotionLevel.REDUCED -> when (this) {
                is EaseInOut -> EaseInOut(min(seconds, REDUCED_MAX_SECONDS))
                is EaseOut -> EaseOut(min(seconds, REDUCED_MAX_SECONDS))
                is EaseIn -> EaseIn(min(seconds, REDUCED_MAX_SECONDS))
                is Linear -> Linear(min(seconds, REDUCED_MAX_SECONDS))
                is Spring -> EaseOut(min(response * 0.5, REDUCED_MAX_SECONDS))
                else -> null
            }
        }
    }

    companion object {
        /** 「精简」档的最长时长。 */
        const val REDUCED_MAX_SECONDS = 0.2

        // 全项目统一的三档弹簧，与 Mac / iOS 相同。
        /** 灵动：按压、小元素。 */
        val SNAPPY: MotionStyle = Spring(0.35, 0.60)
        /** 柔和：面板展开、卡片移位。 */
        val GENTLE: MotionStyle = Spring(0.60, 0.88)
        /** Q弹：庆祝、小猫。 */
        val BOUNCY: MotionStyle = Spring(0.50, 0.42)

        /** 滚动定位：「精简」档直接跳过去。 */
        fun scroll(seconds: Double): MotionStyle = FullOnly(EaseInOut(seconds))

        /** SwiftUI 的 response（一次振荡的周期，秒）换成 Compose 的 stiffness：k = (2π / response)²。 */
        fun stiffness(response: Double): Float = (2 * PI / response).pow(2).toFloat()
    }
}

/** 列表行的增减动画（Swift MotionRows）。 */
object MotionRows {
    /** 列表超过这么多行时，插入和移除不做动画（本地可能有几千条任务）。 */
    const val LIMIT = 200

    /** 变化前后都不超过上限才做动画：展开 / 收起一大段「已完成」时不会一次动几百行。 */
    fun animates(previous: Int, current: Int): Boolean = maxOf(previous, current) <= LIMIT
}

/** 用户的动画设置加上系统状态，换算出各个效果是否生效（Swift MotionSettings 的换算部分）。 */
data class MotionPrefs(
    val level: MotionLevel = MotionLevel.FULL,
    /** 按完成圆圈回弹、卡片弹簧补位。 */
    val cardSpring: Boolean = true,
    /** 完成时的庆祝效果。 */
    val celebrate: Boolean = true,
    /** 完成率圆环里的液面。 */
    val liquidRing: Boolean = true,
    /** 番茄钟像素小猫，默认关。 */
    val pixelCat: Boolean = false,
    val dialStyle: PomodoroDialStyle = PomodoroDialStyle.LIQUID,
    /** 系统关了动画（动画时长缩放为 0）。 */
    val systemReduceMotion: Boolean = false,
    /** 省电模式。 */
    val lowPower: Boolean = false,
) {
    val effectiveLevel: MotionLevel get() = MotionLevel.effective(level, systemReduceMotion)
    /** 系统设置把档位压低了（设置页说明用）。 */
    val isLimitedBySystem: Boolean get() = effectiveLevel.isBelow(level)
    /** 循环动画是否运行（另外还要页面在前台）。 */
    val allowsLoops: Boolean get() = MotionLevel.loopsAllowed(effectiveLevel, lowPower)
    /** 装饰性的一次性效果只在「完整」档播放。 */
    val allowsDecorative: Boolean get() = effectiveLevel == MotionLevel.FULL
    val cardSpringActive: Boolean get() = effectiveLevel == MotionLevel.FULL && cardSpring
    /** 庆祝效果：「精简」档只保留淡入淡出版本。 */
    val celebrateActive: Boolean get() = effectiveLevel != MotionLevel.OFF && celebrate
    /** 液面：「精简」档静止显示。 */
    val liquidRingActive: Boolean get() = effectiveLevel != MotionLevel.OFF && liquidRing
    /** 小猫：「精简」档显示静态图。 */
    val pixelCatActive: Boolean get() = effectiveLevel != MotionLevel.OFF && pixelCat

    /** 按当前档位换算一条曲线；null 表示不做动画。 */
    fun resolve(style: MotionStyle): MotionStyle? = style.resolved(effectiveLevel)
}
