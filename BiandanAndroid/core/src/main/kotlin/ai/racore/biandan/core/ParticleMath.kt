package ai.racore.biandan.core

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// 粒子选择器的纯计算（Swift ParticleSlider.swift / QuadrantParticlePad.swift / ListParticleCloud.swift）。
// 界面在 app 模块的 ParticleSlider.kt / QuadrantParticlePad.kt / ListParticleCloud.kt。

/** 0…1 的 RGB。 */
data class Rgb(val r: Double, val g: Double, val b: Double) {
    /** 不透明的 ARGB（Compose Color(Long) 可以直接用）。 */
    fun argb(): Long {
        fun c(v: Double) = (min(max(v, 0.0), 1.0) * 255).roundToInt().toLong()
        return 0xFF000000L or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }

    companion object {
        fun of(hex: Long) = Rgb(((hex shr 16) and 0xFF) / 255.0, ((hex shr 8) and 0xFF) / 255.0, (hex and 0xFF) / 255.0)
    }
}

/** 粒子滑杆的配色：按位置（0…1）在几个颜色之间线性插值。颜色与 Mac / iOS 相同。 */
class ParticlePalette(val stops: List<Pair<Double, Long>>) {
    fun at(t: Double): Rgb {
        val x = min(max(t, 0.0), 1.0)
        val first = stops.firstOrNull() ?: return Rgb(0.0, 0.0, 0.0)
        if (stops.size == 1 || x <= first.first) return Rgb.of(first.second)
        for (i in 1 until stops.size) {
            if (x <= stops[i].first) {
                val lo = stops[i - 1]; val hi = stops[i]
                val span = hi.first - lo.first
                val f = if (span > 0) (x - lo.first) / span else 0.0
                val a = Rgb.of(lo.second); val b = Rgb.of(hi.second)
                return Rgb(a.r + (b.r - a.r) * f, a.g + (b.g - a.g) * f, a.b + (b.b - a.b) * f)
            }
        }
        return Rgb.of(stops.last().second)
    }

    companion object {
        /** 暖色：黄 → 橙 → 番茄红。番茄钟时长用。 */
        val WARM = ParticlePalette(listOf(0.0 to 0xF5B800L, 0.5 to 0xF08A24L, 1.0 to 0xE5483AL))
        /** 日期：今天黄 → 绿 → 蓝，越往后越「冷」。改期用。 */
        val DAYS = ParticlePalette(listOf(0.0 to 0xF5B800L, 0.5 to 0x5DB65AL, 1.0 to 0x4BA9E0L))
    }
}

/** 档位滑杆的位置换算。 */
object ParticleStops {
    /** 第 [index] 档在轨道上的位置（0…1）。 */
    fun position(index: Int, count: Int): Double = if (count > 1) index.toDouble() / (count - 1) else 0.5

    /** 手指在轨道上的位置（0…1）：两头各留半个滑块（[inset]）。 */
    fun trackPosition(x: Double, width: Double, inset: Double): Double {
        val usable = max(width - 2 * inset, 1.0)
        return min(max((x - inset) / usable, 0.0), 1.0)
    }

    /** 离 [position] 最近的一档。 */
    fun nearestIndex(position: Double, count: Int): Int =
        if (count <= 1) 0 else (min(max(position, 0.0), 1.0) * (count - 1)).roundToInt()

    fun clamp(index: Int, count: Int): Int = min(max(index, 0), max(count - 1, 0))
}

/** 一颗光点的固定参数：同样的序号永远得到同样的光点，不用存状态。 */
data class Mote(val x: Double, val speed: Double, val phase: Double, val size: Double, val sway: Double)

object Motes {
    fun frac(v: Double): Double = v - floor(v)

    /** Swift 里 `(0..<n).map { … rnd(k) … }` 的同一套伪随机分布。 */
    fun generate(count: Int, speedBase: Double, speedRange: Double, sizeBase: Double, sizeRange: Double): List<Mote> =
        (0 until count).map { i ->
            fun rnd(k: Double) = frac(sin(i * k) * 43758.5453)
            Mote(rnd(12.9898), speedBase + speedRange * rnd(78.233), rnd(39.3468),
                sizeBase + sizeRange * rnd(93.989).pow(2), rnd(17.135) * PI * 2)
        }

    /** 往上升的进度（0…1）；[time] 为 null 时静止在初始相位。 */
    fun rise(m: Mote, time: Double?, phaseShift: Double = 0.0): Double {
        val phase = frac(m.phase + phaseShift)
        return if (time == null) phase else frac(time * m.speed + phase)
    }

    /** 上升到顶时淡出，刚冒出来时淡入。 */
    fun fade(rise: Double): Double = sin(min(max(rise, 0.0), 1.0) * PI)

    /** 闪烁系数；静止时固定 0.85。 */
    fun twinkle(m: Mote, time: Double?, rate: Double, offset: Double = 0.0): Double =
        if (time == null) 0.85 else 0.65 + 0.35 * sin(time * (2 + m.speed * rate) + m.sway + offset)
}

data class PadRect(val x: Double, val y: Double, val width: Double, val height: Double) {
    val midX: Double get() = x + width / 2
    val midY: Double get() = y + height / 2
}

/** 四象限粒子面板的布局：上排重要、下排不重要，左列紧急、右列不紧急，和四象限页一致。 */
object QuadrantPadLayout {
    const val GAP = 6.0

    fun cell(q: Quadrant): Pair<Int, Int> = (if (q.isImportant) 0 else 1) to (if (q.isUrgent) 0 else 1)

    fun rect(q: Quadrant, width: Double, height: Double, gap: Double = GAP): PadRect {
        val w = max((width - gap) / 2, 0.0); val h = max((height - gap) / 2, 0.0)
        val (row, col) = cell(q)
        return PadRect(col * (w + gap), row * (h + gap), w, h)
    }

    /** 手指所在的象限：按中线分成四块（落在缝里也算最近的那块）。 */
    fun quadrantAt(x: Double, y: Double, width: Double, height: Double): Quadrant =
        Quadrant.of(important = y < height / 2, urgent = x < width / 2)

    /** 无障碍调节时的顺序。 */
    val order = listOf(Quadrant.IMPORTANT_URGENT, Quadrant.IMPORTANT_NOT_URGENT, Quadrant.NOT_IMPORTANT_URGENT, Quadrant.NEITHER)
}

/** 分类多时先显示哪些：按原顺序取前 limit 个，任务当前的分类和正在选的分类一定显示；其余收进「全部 N 个」。 */
object ListCloudVisibility {
    const val COLLAPSED_LIMIT = 11

    fun visible(ids: List<String>, current: String?, selection: String, limit: Int = COLLAPSED_LIMIT, expanded: Boolean): Pair<List<String>, Int> {
        if (expanded || ids.size <= limit) return ids to 0
        val keep = ids.take(max(limit, 0)).toMutableSet()
        current?.let { keep += it }
        keep += selection
        val shown = ids.filter { it in keep }
        return shown to (ids.size - shown.size)
    }
}

/** 改期滑杆的一档：今天 / 明天 / 下周一。滑块上写几号。 */
data class RescheduleStop(val label: String, val date: LocalDate) {
    val thumb: String get() = "${date.day}"
    /** 确认按钮：「改到明天（12月2日）」。 */
    val confirmTitle: String get() = "改到$label（${date.month}月${date.day}日）"
}

object RescheduleStops {
    /** 今天、明天、下周一；周日时下周一就是明天，只留一档。 */
    fun stops(today: LocalDate): List<RescheduleStop> {
        val monday = today.plusDays(((1 - today.weekday + 6) % 7) + 1)
        val all = listOf(RescheduleStop("今天", today), RescheduleStop("明天", today.plusDays(1)), RescheduleStop("下周一", monday))
        return all.distinctBy { it.date }
    }

    /** 任务当前日期在哪一档（标小点、选到它时按钮变灰）；不在档位上时 null。 */
    fun marked(stops: List<RescheduleStop>, current: LocalDate?): Int? = stops.indexOfFirst { it.date == current }.takeIf { it >= 0 }

    /** 打开时先停在哪一档：明天；任务本来就在明天时停在今天。 */
    fun initial(stops: List<RescheduleStop>, current: LocalDate?): Int {
        val tomorrow = stops.indexOfFirst { it.label == "明天" }.takeIf { it >= 0 } ?: 0
        return if (stops.getOrNull(tomorrow)?.date == current) 0 else tomorrow
    }
}
