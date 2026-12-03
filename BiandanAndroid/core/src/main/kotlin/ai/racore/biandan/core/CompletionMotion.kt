package ai.racore.biandan.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// 完成反馈与完成率液面的纯计算（Swift CompletionEffects.swift / LiquidFill.swift）。
// 只有「点完成圆圈」会播放：批量、滑动操作、「更多」面板、撤销、同步都直接改状态。

/** 点完成圆圈时播放哪种反馈。 */
enum class CompletionFeedback(
    /** 画完对勾后等多久再真正完成（毫秒）。 */
    val delayMs: Long,
) {
    /** 不播放：直接完成（庆祝效果关掉、「关闭」档、或者这次是撤销完成 / 恢复）。 */
    NONE(0),
    /** 「精简」档：圆点立即出现，停 0.15 秒再完成。 */
    QUICK(150),
    /** 「完整」档：圆点弹开 + 一圈小光点 + 轻震，停 0.38 秒再完成。 */
    FULL(380);

    companion object {
        fun mode(level: MotionLevel, celebrate: Boolean, pending: Boolean): CompletionFeedback {
            if (!celebrate || !pending) return NONE
            return when (level) {
                MotionLevel.FULL -> FULL
                MotionLevel.REDUCED -> QUICK
                MotionLevel.OFF -> NONE
            }
        }

        /** 兜底：完成后这么久状态还没变（例如写入被拦下），收起反馈，不再播放第二次。 */
        const val FALLBACK_MS = 1500L
    }
}

/** 圆环某一时刻的数据。label 是统计范围（「今天」「近 7 天」），用来区分「数据变了」和「换了统计范围」。 */
data class RingSample(val done: Int, val total: Int, val label: String) {
    val ratio: Double get() = if (total <= 0) 0.0 else min(1.0, max(0.0, done.toDouble() / total))
}

/** 完成率变化时液面怎么反应。 */
object LiquidRingReaction {
    /** [slosh] 晃动强度（-1…1），正数上涨、负数下降；[ripple] 这次刚好全部完成，圆环往外冒一圈。 */
    data class Result(val slosh: Double, val ripple: Boolean)

    /**
     * 返回 null 表示不晃，液面直接平滑升降：切换了统计范围、不是「完整」档、液面开关关着、完成率没变。
     * 只有「完成了一项、正好全部完成」才冒圈；新建任务、撤销、同步带来的总数变化不算。
     */
    fun make(old: RingSample, new: RingSample, level: MotionLevel, enabled: Boolean): Result? {
        if (!enabled || level != MotionLevel.FULL || old.label != new.label) return null
        if (new.total <= 0 && old.total <= 0) return null
        val delta = new.ratio - old.ratio
        if (abs(delta) <= 0.0001) return null
        val strength = min(1.0, 0.3 + abs(delta) * 2.5)
        val ripple = new.total == old.total && new.done > old.done && new.total > 0 && new.done == new.total
        return Result(if (delta > 0) strength else -strength, ripple)
    }

    /** 晃动之后波浪再动几秒就停，空闲时不占 CPU。 */
    const val WAVE_MS = 2600L
}

/** 正弦波液面（Swift LiquidWave）。坐标以左上角为原点，y 向下。 */
object LiquidWave {
    /**
     * 水面上一串点（x, y）。[level] 0…1；[amplitude] 波高；[tilt] 左右两端高度差（正数右边低）。
     * 满格时把水面推到顶上外面，波谷不会露缝；快见底时波浪收小，不会露出底部。液面为 0 时返回空。
     */
    fun surface(
        level: Double, amplitude: Double, tilt: Double, phase: Double,
        width: Double, height: Double, frequency: Double = 1.2, step: Double = 1.5,
    ): List<Pair<Double, Double>> {
        val lv = min(max(level, 0.0), 1.0)
        if (lv <= 0.001 || width <= 0) return emptyList()
        val overflow = if (lv >= 0.999) amplitude + abs(tilt) + 1 else 0.0
        val top = height - lv * height - overflow
        val amp = amplitude * min(1.0, lv * 8)
        val points = ArrayList<Pair<Double, Double>>()
        var x = 0.0
        while (x <= width + 0.5) {
            val rel = x / width
            val y = min(top + sin(rel * PI * 2 * frequency + phase) * amp + (rel - 0.5) * tilt, height)
            points += x to y
            x += step
        }
        return points
    }
}

/** 完成率圆环的颜色：红 → 橙 → 金黄 → 绿，8 个色点与 Mac / iOS 的 ProgressPalette.swift 相同。 */
object ProgressPalette {
    val PALETTE = ParticlePalette(listOf(
        0.00 to 0xD93025L, // 红
        0.15 to 0xE8562EL, // 红橙
        0.30 to 0xF08A24L, // 橙
        0.45 to 0xF5A800L, // 琥珀
        0.60 to 0xF2C511L, // 金黄
        0.75 to 0xB5C832L, // 黄绿
        0.88 to 0x7DBE48L, // 浅绿
        1.00 to 0x43A047L, // 绿
    ))
    fun at(ratio: Double): Rgb = PALETTE.at(ratio)
}
