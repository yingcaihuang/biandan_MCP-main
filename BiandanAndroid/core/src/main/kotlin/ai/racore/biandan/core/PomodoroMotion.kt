package ai.racore.biandan.core

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// 番茄钟时长滑杆、倒计时样式、像素小猫的纯计算（Swift PomodoroDurationSlider.swift / PomodoroDialStyles.swift /
// PixelArt.swift / PixelCat.swift）。界面在 app 模块的 PomodoroMotion.kt / PixelCat.kt。

/** 分钟数和滑杆位置之间的换算。四档等距：15 / 25 / 45 / 60。 */
object PomodoroDurationScale {
    val stops: List<Int> get() = PomodoroSession.presets
    /** 新的默认时长（Mac / iOS 1.5.0 起从 25 改为 15）。 */
    const val DEFAULT_MINUTES = 15
    val range = 5..180

    /** 不在档位上的时长按相邻两档线性插值，超出范围贴边。 */
    fun position(minutes: Int): Double {
        val s = stops
        if (s.size < 2) return 0.0
        if (minutes <= s.first()) return 0.0
        if (minutes >= s.last()) return 1.0
        val segments = (s.size - 1).toDouble()
        for (i in 0 until s.size - 1) {
            if (minutes < s[i + 1]) return (i + (minutes - s[i]).toDouble() / (s[i + 1] - s[i])) / segments
        }
        return 1.0
    }

    fun nearestIndex(position: Double): Int = (min(max(position, 0.0), 1.0) * (stops.size - 1)).roundToInt()

    /** 正好在哪一档上；不在档位上返回 null。 */
    fun index(minutes: Int): Int? = stops.indexOf(minutes).takeIf { it >= 0 }

    /** 「其他时长」微调：5 分钟一档，限制在 5…180。 */
    fun stepped(minutes: Int, delta: Int): Int = (minutes + delta * 5).coerceIn(range.first, range.last)

    fun caption(minutes: Int): String = when {
        minutes < 20 -> "短冲刺，适合处理小事"
        minutes < 35 -> "经典番茄"
        minutes < 50 -> "深度专注"
        else -> "长时间沉浸"
    }
}

object PomodoroDialMath {
    /** 至少这么大（dp）才算「大圆环」：有波浪、闪烁、晃动；更小的静止显示。 */
    const val BIG_DP = 60f

    /** 液体的水位：剩余 100% 时水面在圆圈 88% 高的地方，波浪看得清。 */
    fun visualLevel(fraction: Double): Double {
        val f = min(max(fraction, 0.0), 1.0)
        return if (f <= 0) 0.0 else 0.06 + 0.82 * f
    }
}

/** 星点圆环：从 12 点钟方向顺时针排。 */
object PomodoroStars {
    /** 大圆环 48 颗，小圆环 12 颗。 */
    fun count(big: Boolean): Int = if (big) 48 else 12

    /** 第 [index] 颗的亮度（0…1）：剩余比例覆盖到的全亮，边界上那颗按比例半亮。 */
    fun brightness(index: Int, count: Int, fraction: Double): Double {
        val filled = min(max(fraction, 0.0), 1.0) * count
        return min(max(filled - index, 0.0), 1.0)
    }

    /** 最前面那颗还亮着的星；全部熄灭时为 null。 */
    fun tipIndex(count: Int, fraction: Double): Int? {
        val filled = min(max(fraction, 0.0), 1.0) * count
        if (filled <= 0.0001) return null
        return min(ceil(filled).toInt() - 1, count - 1)
    }
}

// ---- 像素小猫 ----

/** 像素图：每个字符一种颜色，"." 透明。 */
data class PixelSprite(val rows: List<String>) {
    val width: Int get() = rows.firstOrNull()?.length ?: 0
    val height: Int get() = rows.size

    fun at(x: Int, y: Int): Char = if (y in rows.indices && x in 0 until rows[y].length) rows[y][x] else '.'

    /** 覆盖指定格子（换眼睛、张嘴等）。 */
    fun setting(cells: List<Triple<Int, Int, Char>>): PixelSprite {
        val grid = rows.map { it.toCharArray() }
        for ((x, y, c) in cells) if (y in grid.indices && x in grid[y].indices) grid[y][x] = c
        return PixelSprite(grid.map { String(it) })
    }

    /** 填充一组格子，并给周围的透明格子自动描边（画尾巴用）。 */
    fun addingOutlined(cells: List<Pair<Int, Int>>, fill: Char, outline: Char): PixelSprite {
        val grid = rows.map { it.toCharArray() }
        fun ok(x: Int, y: Int) = y in grid.indices && x in grid[y].indices
        for ((x, y) in cells) if (ok(x, y)) grid[y][x] = fill
        for ((x, y) in cells) for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            val nx = x + dx; val ny = y + dy
            if (ok(nx, ny) && grid[ny][nx] == '.') grid[ny][nx] = outline
        }
        return PixelSprite(grid.map { String(it) })
    }

    companion object {
        fun of(lines: List<String>, width: Int? = null): PixelSprite {
            val w = width ?: (lines.maxOfOrNull { it.length } ?: 0)
            return PixelSprite(lines.map { it.padEnd(w, '.') })
        }
    }
}

enum class CatEyes { OPEN, CLOSED, HAPPY }

object CatSprites {
    const val WIDTH = 22
    const val HEIGHT = 14
    /** 猫身占 0…15 列，右边多出的列留给尾巴。 */
    const val BODY_CENTER_COLUMN = 8

    // K 描边 · B 身体 · L 肚子 · P 粉色 · E 眼睛 · W 眼睛高光
    val base = PixelSprite.of(listOf(
        "..K..........K..",
        ".KPK........KPK.",
        ".KPBK......KBPK.",
        ".KBBBKKKKKKBBBK.",
        "KBBBBBBBBBBBBBBK",
        "KBBEWBBBBBBEWBBK",
        "KBBEEBBBBBBEEBBK",
        "KBPBBBBPPBBBBPBK",
        ".KBBBBBBBBBBBBK.",
        ".KBBLLLLLLLLBBK.",
        ".KBLLLLLLLLLLBK.",
        ".KBBLLLLLLLLBBK.",
        ".KBBKBBKKBBKBBK.",
        "..KK.KK..KK.KK..",
    ), WIDTH)

    val tailUp = listOf(15 to 10, 16 to 10, 17 to 9, 17 to 8, 17 to 7, 18 to 6)
    val tailDown = listOf(15 to 11, 16 to 11, 17 to 11, 18 to 11, 19 to 10, 20 to 9)
    private val eyeColumns = listOf(3, 4, 11, 12)
    private fun cells(xs: List<Int>, y: Int, c: Char) = xs.map { Triple(it, y, c) }

    private val frames = HashMap<Triple<CatEyes, Boolean, Boolean>, PixelSprite>()

    /** 一共 3 × 2 × 2 = 12 种画面，第一次用到时生成，之后直接取。 */
    fun frame(eyes: CatEyes, tailUp: Boolean, mouthOpen: Boolean): PixelSprite = synchronized(frames) {
        frames.getOrPut(Triple(eyes, tailUp, mouthOpen)) { make(eyes, tailUp, mouthOpen) }
    }

    private fun make(eyes: CatEyes, up: Boolean, mouthOpen: Boolean): PixelSprite {
        var s = base.addingOutlined(if (up) tailUp else tailDown, 'B', 'K')
        s = when (eyes) {
            CatEyes.OPEN -> s
            CatEyes.CLOSED -> s.setting(cells(eyeColumns, 5, 'B') + cells(eyeColumns, 6, 'K'))
            CatEyes.HAPPY -> s.setting(cells(eyeColumns, 5, 'K') + cells(eyeColumns, 6, 'B') + cells(listOf(2, 5, 10, 13), 6, 'K'))
        }
        if (mouthOpen) s = s.setting(listOf(Triple(7, 8, 'K'), Triple(8, 8, 'K')))
        return s
    }

    val heart = PixelSprite.of(listOf(
        ".KK.KK.",
        "KPPKPPK",
        "KPWPPPK",
        ".KPPPK.",
        "..KPK..",
        "...K...",
    ))
}

enum class PixelCatMood(val caption: String) {
    SLEEPING("小猫在睡觉，开始专注就会醒"),
    FOCUSING("小猫陪你专注中"),
    STRETCHING("暂停了，小猫伸个懒腰"),
    CHEERING("完成一个番茄！");

    companion object {
        fun make(session: PomodoroSession?, cheering: Boolean): PixelCatMood = when {
            cheering -> CHEERING
            session == null -> SLEEPING
            session.isPaused -> STRETCHING
            else -> FOCUSING
        }
    }
}

/** 小猫某一时刻的样子。hop 跳起的格数；stretch 伸懒腰程度（0…1）；breath 呼吸缩放。 */
data class PixelCatPose(
    val eyes: CatEyes, val tailUp: Boolean, val mouthOpen: Boolean,
    val hop: Double = 0.0, val stretch: Double = 0.0, val breath: Double = 1.0,
) {
    companion object {
        private fun frac(v: Double) = v - floor(v)

        /** [animated] 为 false 时返回这种状态的静态图（「精简」档、省电、页面在后台）。 */
        fun make(mood: PixelCatMood, t: Double, animated: Boolean): PixelCatPose {
            if (!animated) return when (mood) {
                PixelCatMood.SLEEPING -> PixelCatPose(CatEyes.CLOSED, false, false)
                PixelCatMood.FOCUSING -> PixelCatPose(CatEyes.OPEN, true, false)
                PixelCatMood.STRETCHING -> PixelCatPose(CatEyes.CLOSED, false, true, stretch = 1.0)
                PixelCatMood.CHEERING -> PixelCatPose(CatEyes.HAPPY, true, true)
            }
            return when (mood) {
                PixelCatMood.SLEEPING -> PixelCatPose(CatEyes.CLOSED, false, false, breath = 1 + 0.04 * sin(t * 1.4))
                PixelCatMood.FOCUSING -> {
                    val blink = frac(t / 3.7) < 0.05
                    val tail = floor(t * 1.6).toLong() % 2 == 0L
                    PixelCatPose(if (blink) CatEyes.CLOSED else CatEyes.OPEN, tail, false, breath = 1 + 0.02 * sin(t * 3))
                }
                PixelCatMood.STRETCHING -> {
                    // 3 秒一个循环：慢慢伸长 → 停一下打哈欠 → 缩回来 → 歇一会儿。
                    val p = frac(t / 3)
                    val s = when { p < 0.4 -> p / 0.4; p < 0.6 -> 1.0; else -> max(0.0, 1 - (p - 0.6) / 0.3) }
                    PixelCatPose(CatEyes.CLOSED, s > 0.5, s > 0.85, stretch = s)
                }
                PixelCatMood.CHEERING -> {
                    val p = frac(t / 0.7)
                    val hop = if (p < 0.5) sin(p / 0.5 * PI) * 5 else 0.0
                    PixelCatPose(CatEyes.HAPPY, floor(t * 6).toLong() % 2 == 0L, hop > 2, hop = hop)
                }
            }
        }

        /** 被拎起来时：眼睛睁大、嘴张开。 */
        val lifted = PixelCatPose(CatEyes.OPEN, false, true)
    }
}
