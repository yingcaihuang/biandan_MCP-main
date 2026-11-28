package ai.racore.biandan.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Swift: Core/Codecs.swift. */

/** `taskContent`: JSON string array, first = remark (or [remark, files] bundle), rest = subtasks. */
data class TaskContent(
    val remark: String = "",
    val subtasks: List<String> = emptyList(),
    val attachments: List<String> = emptyList(),
) {
    /** Compact output identical to native `JSON.stringify`. */
    fun encoded(): String {
        val first = if (attachments.isEmpty()) remark else jsonArray(listOf(remark, jsonArray(attachments)), raw = setOf(1))
        return jsonArray(listOf(first) + subtasks)
    }

    companion object {
        fun decode(raw: String): TaskContent {
            val outer = Jsons.parse(raw) as? JsonArray
            val strings = outer?.let { stringList(it) } ?: return TaskContent(remark = raw)
            val first = strings.firstOrNull() ?: ""
            val subtasks = strings.drop(1)
            val inner = Jsons.parse(first) as? JsonArray
            if (inner != null && inner.size == 2) {
                val note = (inner[0] as? JsonPrimitive)?.takeIf { it.isString }?.content
                val files = (inner[1] as? JsonArray)?.let { stringList(it) }
                if (note != null && files != null) return TaskContent(note, subtasks, files)
            }
            return TaskContent(remark = first, subtasks = subtasks)
        }

        private fun stringList(array: JsonArray): List<String>? {
            val out = ArrayList<String>()
            for (e: JsonElement in array) {
                val p = e as? JsonPrimitive ?: return null
                if (!p.isString) return null
                out += p.content
            }
            return out
        }

        fun quote(text: String): String {
            val sb = StringBuilder("\"")
            for (c in text) when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c == '\b' -> sb.append("\\b")
                c == '\u000C' -> sb.append("\\f")
                c < ' ' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
            return sb.append('"').toString()
        }

        /** Items are strings, except indexes in [raw] which are already-encoded JSON. */
        private fun jsonArray(items: List<String>, raw: Set<Int> = emptySet()): String =
            items.withIndex().joinToString(",", "[", "]") { (i, s) -> if (i in raw) s else quote(s) }
    }
}

/** `favoritesColor` = sortIndex * 100 + colorIndex. */
data class ListColor(val sortIndex: Int, val colorIndex: Int) {
    val raw: Int get() = sortIndex * 100 + colorIndex
    val hex: Int get() = palette.getOrElse(colorIndex) { palette[0] }

    companion object {
        fun fromRaw(raw: Int) = ListColor(floorDiv(raw, 100), floorMod(raw, 100))
        val palette = listOf(
            0xB9B09C,
            0xE5483A, 0xF08A24, 0xF5C518, 0x5DB65A, 0x2BB5B0, 0x4BA9E0, 0x3C64D8, 0x8E5BD6,
            0xE8928A, 0xF2B57F, 0xF2DA85, 0x9ED19A, 0x86D2CE, 0x9BCDEB, 0x93A8E8, 0xBFA3E8,
            0xB57B74, 0xBE9677, 0xC2B27E, 0x8FA889, 0x7FA3A1, 0x8BA3B5, 0x7D86A6, 0x9C8AA8,
        )
        val groupNames = listOf("鲜亮", "柔和", "莫兰迪")
        val hueNames = listOf("红", "橙", "黄", "绿", "湖蓝", "浅蓝", "深蓝", "紫")
    }
}

/** `unitTimeNumber`: count 1–99, or checklist bitmask * 100. */
sealed class TaskGoal {
    data class Count(val n: Int) : TaskGoal()
    data class Checklist(val mask: Int) : TaskGoal()

    val raw: Int get() = when (this) { is Count -> n; is Checklist -> mask * 100 }
    val isChecklist: Boolean get() = this is Checklist
    val targetCount: Int get() = when (this) { is Count -> n; is Checklist -> Integer.bitCount(mask) }
    fun includesSubtask(index: Int): Boolean = this is Checklist && index in 0 until 20 && (mask and (1 shl index)) != 0

    companion object {
        fun fromUnitTimeNumber(raw: Int?): TaskGoal {
            val value = raw ?: 1
            return if (value >= 100) Checklist(value / 100) else Count(maxOf(value, 1))
        }

        fun forSubtaskCount(n: Int): TaskGoal = if (n > 0) Checklist((1 shl n) - 1) else Count(1)
    }
}

data class OccurrenceProgress(val completedCount: Int, val targetCount: Int, val completedSubtaskIndices: List<Int>) {
    val fraction: Double get() = if (targetCount > 0) minOf(completedCount.toDouble() / targetCount, 1.0) else 0.0

    companion object {
        fun of(rawCount: Int, goal: TaskGoal): OccurrenceProgress {
            val progress = maxOf(rawCount, 0)
            return when (goal) {
                is TaskGoal.Count -> OccurrenceProgress(progress, goal.n, emptyList())
                is TaskGoal.Checklist -> {
                    val bits = progress / 100
                    OccurrenceProgress(Integer.bitCount(bits), Integer.bitCount(goal.mask),
                        (0 until 20).filter { bits and (1 shl it) != 0 })
                }
            }
        }
    }
}

/** `isRemind`: bit 0 time reminder, bit 1 location reminder. */
data class RemindFlags(val rawValue: Int) {
    val time: Boolean get() = rawValue and 1 != 0
    val location: Boolean get() = rawValue and 2 != 0
}

enum class LoopKind(val title: String) {
    ONCE("不重复"), REPEATING("重复"), HABIT("习惯");

    companion object {
        fun fromRaw(raw: Int) = if (raw >= 2) HABIT else if (raw == 1) REPEATING else ONCE
    }
}

enum class LoopSet(val modeName: String, val title: String) {
    NONE("none", "仅一次"), CUSTOM("custom", "自定义"), WORKDAYS("workdays", "工作日"), DAYS_OFF("days_off", "休息日"),
    DAILY("daily", "每天"), EBBINGHAUS("ebbinghaus", "艾宾浩斯"), WEEKLY_PERIOD("weekly_period", "每周"),
    MONTHLY_PERIOD("monthly_period", "每月"), YEARLY_PERIOD("yearly_period", "每年");

    val rawValue: Int get() = ordinal
    val isPeriod: Boolean get() = this == WEEKLY_PERIOD || this == MONTHLY_PERIOD || this == YEARLY_PERIOD

    companion object {
        fun fromRaw(raw: Int): LoopSet? = entries.getOrNull(raw)
    }
}

enum class LoopUnitKind(val modeName: String, val title: String) {
    DAY("day", "天"), WEEK("week", "周"), MONTH("month", "月"), YEAR("year", "年"),
    LUNAR_MONTH("lunar_month", "农历月"), LUNAR_YEAR("lunar_year", "农历年");

    val rawValue: Int get() = ordinal

    companion object {
        fun fromRaw(raw: Int): LoopUnitKind? = entries.getOrNull(raw)
    }
}

enum class DayFilter(val modeName: String, val title: String) {
    ALL("all", "全部"), DAYS_OFF("days_off", "只保留休息日"), WORKDAYS("workdays", "只保留工作日");

    val rawValue: Int get() = ordinal

    companion object {
        fun fromRaw(raw: Int): DayFilter? = entries.getOrNull(raw)
    }
}

/** `loopUnit` = unit + 100 * filter. Unknown codes read as null. */
data class LoopUnit(val unitRaw: Int, val filterRaw: Int) {
    val unit: LoopUnitKind? get() = LoopUnitKind.fromRaw(unitRaw)
    val filter: DayFilter? get() = DayFilter.fromRaw(filterRaw)
    val raw: Int get() = unitRaw + filterRaw * 100

    companion object {
        fun fromRaw(raw: Int) = LoopUnit(floorMod(raw, 100), floorDiv(raw, 100))
        fun of(unit: LoopUnitKind, filter: DayFilter) = LoopUnit(unit.rawValue, filter.rawValue)
    }
}

/** tomato.log: empty, legacy plain text, or a JSON object. */
class FocusLog(raw: String?) {
    val obj: JsonObject
    val plainText: String?

    init {
        val text = raw ?: ""
        val parsed = Jsons.parseObject(text)
        if (parsed != null) { obj = parsed; plainText = null } else { obj = JsonObject(emptyMap()); plainText = text.ifEmpty { null } }
    }

    val eventId: String? get() = obj.identifier("eventId")?.takeIf { it != "-1" }
    val eventTitle: String get() = obj.string("eventTitle") ?: ""
    val eventType: Int? get() = obj.int("eventType")
    val endTime: String? get() = obj.string("endTime") ?: plainText
}
