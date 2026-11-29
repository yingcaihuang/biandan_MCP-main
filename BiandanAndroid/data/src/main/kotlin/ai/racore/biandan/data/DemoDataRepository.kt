package ai.racore.biandan.data

import ai.racore.biandan.core.*
import kotlinx.serialization.json.*

/** Mirrors BiandanMac/iOS/Sources/IOSDemoData.swift (same specs, relative to today). Pure data, no I/O. */
object DemoDataRepository {
    private class Spec(
        val id: String, val title: String, val list: Int, val start: Int, val end: Int,
        val from: String = "00:00:00", val to: String = "23:59:00", val remark: String = "",
        val important: Boolean = false, val urgent: Boolean = false, val collected: Boolean = false,
        val remind: Boolean = false, val loop: Int = 0, val loopSet: Int = 0, val goal: Int = 1,
        val done: Boolean = false, val progress: Int = 0, val undated: Boolean = false,
    )

    private val specs = listOf(
        Spec(id = "d1", title = "整理季度汇报", list = 2, start = 0, end = 3, remark = "把数据补齐，周五前发出", important = true, urgent = true, remind = true),
        Spec(id = "d2", title = "预约牙医", list = 3, start = 2, end = 2, from = "15:00:00", to = "15:30:00", important = true, collected = true, remind = true),
        Spec(id = "d3", title = "每日英语打卡", list = 3, start = 0, end = 0, loop = 2, loopSet = 1),
        Spec(id = "d4", title = "跑步 5 公里", list = 5, start = 0, end = 0, loop = 2, loopSet = 1, goal = 5, progress = 2),
        Spec(id = "d5", title = "看新上映的电影", list = 4, start = 5, end = 5, from = "19:30:00", to = "22:00:00"),
        Spec(id = "d6", title = "缴纳房租", list = 6, start = 4, end = 4, important = true, urgent = true, remind = true),
        Spec(id = "d7", title = "周会准备", list = 2, start = 1, end = 1, urgent = true, loop = 1, loopSet = 1),
        Spec(id = "d8", title = "读完《人月神话》", list = 3, start = -2, end = 6, remark = "每天三十页", important = true),
        Spec(id = "d9", title = "整理照片", list = 4, start = 0, end = 0, undated = true),
        Spec(id = "d10", title = "回复客户邮件", list = 2, start = -1, end = -1, urgent = true),
        Spec(id = "d11", title = "买咖啡豆", list = 3, start = -1, end = -1, done = true),
        Spec(id = "d12", title = "游泳", list = 5, start = 3, end = 3, from = "07:00:00", to = "08:00:00", collected = true),
        Spec(id = "d14", title = "给妈妈打电话", list = 3, start = 1, end = 1, from = "20:00:00", to = "20:30:00"),
        Spec(id = "d15", title = "更新项目周报", list = 2, start = 2, end = 2),
        Spec(id = "d16", title = "整理本月账单", list = 6, start = 3, end = 3),
        Spec(id = "d20", title = "晨会", list = 2, start = -12, end = -12),
        Spec(id = "d21", title = "写周报", list = 2, start = -9, end = -9, from = "10:00:00", to = "10:30:00"),
        Spec(id = "d22", title = "健身房", list = 5, start = -7, end = -7, from = "11:00:00", to = "11:30:00"),
        Spec(id = "d23", title = "超市采购", list = 3, start = -6, end = -5),
        Spec(id = "d24", title = "交水电费", list = 6, start = -5, end = -5, from = "13:00:00", to = "13:30:00"),
        Spec(id = "d25", title = "看展", list = 4, start = -4, end = -4, from = "14:00:00", to = "14:30:00"),
        Spec(id = "d26", title = "code review", list = 2, start = -3, end = -3),
        Spec(id = "d27", title = "约朋友吃饭", list = 3, start = -3, end = -3, from = "16:00:00", to = "16:30:00"),
        Spec(id = "d28", title = "还信用卡", list = 6, start = -2, end = -2, from = "09:00:00", to = "09:30:00"),
        Spec(id = "d29", title = "瑜伽课", list = 5, start = 1, end = 1),
        Spec(id = "d30", title = "整理文档", list = 2, start = 2, end = 2, from = "11:00:00", to = "11:30:00"),
        Spec(id = "d31", title = "追剧", list = 4, start = 4, end = 4, from = "12:00:00", to = "12:30:00"),
        Spec(id = "d32", title = "取快递", list = 3, start = 5, end = 5),
        Spec(id = "d33", title = "需求评审", list = 2, start = 5, end = 5, from = "14:00:00", to = "14:30:00"),
        Spec(id = "d34", title = "给花浇水", list = 3, start = 7, end = 7, from = "15:00:00", to = "15:30:00"),
        Spec(id = "d35", title = "晨会", list = 2, start = 7, end = 7),
        Spec(id = "d36", title = "写周报", list = 2, start = 8, end = 8, from = "09:00:00", to = "09:30:00"),
        Spec(id = "d37", title = "健身房", list = 5, start = 8, end = 8, from = "10:00:00", to = "10:30:00"),
        Spec(id = "d38", title = "超市采购", list = 3, start = 10, end = 10),
        Spec(id = "d39", title = "交水电费", list = 6, start = 11, end = 11, from = "12:00:00", to = "12:30:00"),
        Spec(id = "d40", title = "看展20", list = 4, start = 12, end = 12, from = "13:00:00", to = "13:30:00"),
        Spec(id = "d41", title = "code review21", list = 2, start = 12, end = 12),
        Spec(id = "d42", title = "约朋友吃饭22", list = 3, start = 13, end = 13, from = "15:00:00", to = "15:30:00"),
        Spec(id = "d43", title = "还信用卡23", list = 6, start = 14, end = 14, from = "16:00:00", to = "16:30:00"),
        Spec(id = "d44", title = "瑜伽课24", list = 5, start = 15, end = 15),
        Spec(id = "d45", title = "整理文档25", list = 2, start = 16, end = 16, from = "10:00:00", to = "10:30:00"),
        Spec(id = "d46", title = "追剧26", list = 4, start = 17, end = 17, from = "11:00:00", to = "11:30:00"),
        Spec(id = "d47", title = "取快递27", list = 3, start = 18, end = 18),
        Spec(id = "d48", title = "需求评审28", list = 2, start = 19, end = 19, from = "13:00:00", to = "13:30:00"),
        Spec(id = "d49", title = "给花浇水29", list = 3, start = 20, end = 20, from = "14:00:00", to = "14:30:00"),
        Spec(id = "d50", title = "晨会", list = 2, start = -27, end = -27),
        Spec(id = "d51", title = "健身房", list = 5, start = -26, end = -26, from = "10:00:00", to = "10:30:00"),
        Spec(id = "d52", title = "交房租", list = 6, start = -26, end = -26),
        Spec(id = "d53", title = "看电影", list = 4, start = -24, end = -24, from = "12:00:00", to = "12:30:00"),
        Spec(id = "d54", title = "买菜", list = 3, start = -22, end = -22),
        Spec(id = "d55", title = "需求评审", list = 2, start = -22, end = -22, from = "14:00:00", to = "14:30:00"),
        Spec(id = "d56", title = "还花呗", list = 6, start = -22, end = -22),
        Spec(id = "d57", title = "跑步", list = 5, start = -21, end = -21, from = "16:00:00", to = "16:30:00"),
        Spec(id = "d58", title = "晨会", list = 2, start = -19, end = -19),
        Spec(id = "d59", title = "健身房", list = 5, start = -18, end = -18, from = "10:00:00", to = "10:30:00"),
        Spec(id = "d60", title = "交房租", list = 6, start = -18, end = -18),
        Spec(id = "d61", title = "看电影", list = 4, start = -16, end = -16, from = "12:00:00", to = "12:30:00"),
        Spec(id = "d62", title = "买菜", list = 3, start = -15, end = -15),
        Spec(id = "d63", title = "需求评审", list = 2, start = -14, end = -14, from = "14:00:00", to = "14:30:00"),
        Spec(id = "d64", title = "还花呗", list = 6, start = -14, end = -14),
        Spec(id = "d65", title = "跑步", list = 5, start = -13, end = -13, from = "16:00:00", to = "16:30:00"),
        Spec(id = "d17", title = "和牙医确认时间", list = 3, start = 2, end = 2, from = "15:15:00", to = "15:45:00"),
        Spec(id = "d18", title = "退订旧会员", list = 6, start = -3, end = -3, progress = -1),
        Spec(id = "d13", title = "季度报税", list = 6, start = 9, end = 9, important = true),
    )

    private fun b(v: Boolean) = if (v) 1 else 0

    fun records(today: LocalDate): List<RawRecord> {
        val out = ArrayList<RawRecord>()
        val names = listOf(1 to "未分类", 2 to "工作", 3 to "生活", 4 to "娱乐", 5 to "运动", 6 to "财务")
        for ((id, name) in names) {
            out += RawRecord(RecordKind.FAVORITES, "l$id", 1, buildJsonObject {
                put("id3", "$id"); put("favoritesName", name); put("favoritesColor", id * 100 + (id - 1))
            })
        }
        for (s in specs) {
            val start = today.plusDays(s.start).iso
            val end = today.plusDays(s.end).iso
            out += RawRecord(RecordKind.TASK, "t${s.id}", 1, buildJsonObject {
                put("id1", s.id); put("taskTitle", s.title)
                put("taskContent", if (s.remark.isEmpty()) "" else TaskContent(remark = s.remark).encoded())
                put("id3", "${s.list}"); put("isImportant", b(s.important)); put("isUrgency", b(s.urgent))
                put("isCollectible", b(s.collected)); put("startTime", start); put("endTime", end)
                put("isLoop", s.loop); put("loopSet", s.loopSet); put("loopBaseNumber", 1); put("loopUnit", 0)
                put("haveNoTime", b(s.undated)); put("unitTimeNumber", s.goal)
                put("validStartTime", s.from); put("validEndTime", s.to)
                put("isRemind", b(s.remind)); put("isFinish", 0)
            })
            out += RawRecord(RecordKind.SHOW_TASK, "o${s.id}", 1, buildJsonObject {
                put("id1", s.id); put("id2", "o" + s.id); put("startTime", start); put("endTime", end)
                put("validStartTime", s.from); put("validEndTime", s.to)
                put("completedCount", if (s.done) maxOf(s.goal, 1) else s.progress); put("isFinish", b(s.done))
                put("recentFinishedTime", if (s.done) "$start 08:00:00" else "")
            })
        }
        fun focus(offset: Int, hour: Int, good: Int, bad: Int, minutes: Double): RawRecord {
            val day = today.plusDays(offset)
            val stamp = (day.daysSinceEpoch.toLong() * 86400 + hour * 3600) * 1000
            return RawRecord(RecordKind.TOMATO, "f$stamp", 1, buildJsonObject {
                put("time", "$stamp"); put("date", day.iso); put("goodCount", good); put("badCount", bad)
                put("minutes", minutes); put("log", "")
            })
        }
        out += focus(0, 9, 2, 0, 50.0); out += focus(0, 14, 1, 1, 25.0); out += focus(-1, 10, 3, 0, 75.0)
        return out
    }

    fun snapshot(today: LocalDate): DataSnapshot {
        val r = records(today)
        fun of(k: RecordKind) = r.filter { it.kind == k }
        return DataSnapshot(of(RecordKind.FAVORITES), of(RecordKind.TASK), of(RecordKind.SHOW_TASK), of(RecordKind.TOMATO))
    }
}
