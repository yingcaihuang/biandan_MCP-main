package ai.racore.biandan.core

import java.time.Instant
import java.time.ZoneId

/** Swift: Capture/AIUsage.swift (record, pricing, CSV, formats) and App/AIUsageStats.swift (summary), reduced to what the phone shows. */
enum class AiUsageTrigger(val wire: String, val title: String) {
    FALLBACK("fallback", "规则兜底"), ALWAYS("always", "总是用 AI"), MANUAL("manual", "手动重跑"), TEST("test", "测试连接"), QUICK_ADD("quickAdd", "快速添加");
    companion object { fun fromWire(v: String): AiUsageTrigger = entries.firstOrNull { it.wire == v } ?: FALLBACK }
}

/** One AI call. Holds counts and timings only: never the request text, the reply or the key. [error] is already redacted. */
data class AiUsageRecord(
    val atMillis: Long,
    val model: String,
    val host: String,
    val trigger: AiUsageTrigger,
    val durationMs: Int = 0,
    val promptTokens: Int = 0,
    val cacheHitTokens: Int = 0,
    val cacheMissTokens: Int = 0,
    val completionTokens: Int = 0,
    val inputCharacters: Int = 0,
    val events: Int = 0,
    val success: Boolean = false,
    val error: String? = null,
    val costUsd: Double? = null,
) {
    val totalTokens: Int get() = promptTokens + completionTokens
    val seconds: Double get() = durationMs / 1000.0
    val reportsCache: Boolean get() = cacheHitTokens + cacheMissTokens > 0
}

/** DeepSeek list prices per million tokens (USD), off-peak; peak hours (UTC Mon-Fri 01-04, 06-10) cost double. */
object AiPricing {
    class Rate(val cacheHit: Double, val cacheMiss: Double, val output: Double)

    fun offPeakRate(model: String): Rate? {
        val name = model.lowercase()
        if (!name.contains("deepseek")) return null
        return if (name.contains("pro")) Rate(0.022, 0.66, 1.98) else Rate(0.003, 0.15, 0.6)
    }

    fun isPeak(atMillis: Long): Boolean {
        val t = Instant.ofEpochMilli(atMillis).atZone(java.time.ZoneOffset.UTC)
        if (t.dayOfWeek.value !in 1..5) return false
        return t.hour in 1 until 4 || t.hour in 6 until 10
    }

    fun cost(model: String, host: String, usage: AiTokenUsage, atMillis: Long): Double? {
        if (!host.lowercase().contains("deepseek")) return null
        val rate = offPeakRate(model) ?: return null
        val reported = usage.cacheHit + usage.cacheMiss > 0
        val hit = if (reported) usage.cacheHit else 0
        val miss = if (reported) usage.cacheMiss else usage.prompt
        val factor = if (isPeak(atMillis)) 2.0 else 1.0
        return (hit * rate.cacheHit + miss * rate.cacheMiss + usage.completion * rate.output) * factor / 1_000_000
    }
}

object UsageFormat {
    fun tokens(value: Int): String = when {
        value >= 100_000_000 -> "%.2f 亿".format(value / 100_000_000.0)
        value >= 10_000 -> "%.1f 万".format(value / 10_000.0)
        else -> "%,d".format(value)
    }
    fun seconds(value: Double?): String = when {
        value == null -> "—"
        value < 10 -> "%.1f 秒".format(value)
        else -> "%.0f 秒".format(value)
    }
    fun percent(value: Double?): String = if (value == null) "—" else "${Math.round(value * 100)}%"
    fun cost(value: Double?): String = when {
        value == null -> "—"
        value == 0.0 -> "$0"
        value < 0.01 -> "$%.4f".format(value)
        else -> "$%.2f".format(value)
    }
}

class UsageBucket(val start: LocalDate, var calls: Int = 0, var failures: Int = 0, var added: Int = 0, var updated: Int = 0, var removed: Int = 0)
class UsageShare(val id: String, val title: String, val count: Int)

class AiUsageSummary(
    val range: StatsRange, val start: LocalDate, val end: LocalDate, val buckets: List<UsageBucket>,
    val calls: Int, val successes: Int, val failures: Int, val promptTokens: Int, val completionTokens: Int,
    val cost: Double, val costKnown: Boolean, val events: Int, val averageSeconds: Double?, val p95Seconds: Double?,
    val models: List<UsageShare>, val triggers: List<UsageShare>, val errors: List<UsageShare>,
) {
    val totalTokens: Int get() = promptTokens + completionTokens
    val successRate: Double? get() = if (calls > 0) successes.toDouble() / calls else null
}

object UsageStats {
    /** The sorted value at ratio (the smallest item not below that share). */
    fun percentile(sorted: List<Double>, ratio: Double): Double? {
        if (sorted.isEmpty()) return null
        val index = Math.ceil(ratio * sorted.size).toInt() - 1
        return sorted[index.coerceIn(0, sorted.size - 1)]
    }

    /** Failure reason groups for AI calls (Swift AIUsageStats.errorKind). */
    fun aiErrorKind(message: String?): String {
        val t = message ?: ""
        return when {
            t.contains("超时") -> "超时"
            t.contains("API Key") -> "API Key 无效"
            t.contains("余额") -> "余额不足"
            t.contains("频繁") -> "请求太频繁"
            t.contains("连不上") -> "网络连接"
            t.contains("JSON") || t.contains("有效结果") -> "返回格式"
            t.contains("暂时不可用") -> "服务不可用"
            t.contains("参数") || t.contains("地址") -> "配置或参数"
            else -> "其他"
        }
    }

    private fun window(range: StatsRange, today: LocalDate, weekStart: Int): Pair<LocalDate, List<UsageBucket>> {
        var start = today.plusDays(-(range.days - 1))
        if (range.bucketDays == 7) start = start.plusDays(-floorMod(start.weekday - weekStart, 7))
        val buckets = ArrayList<UsageBucket>()
        var day = start
        while (day <= today) { buckets += UsageBucket(day); day = day.plusDays(range.bucketDays) }
        return start to buckets
    }

    private fun localDate(millis: Long, zone: ZoneId): LocalDate {
        val d = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        return LocalDate.of(d.year, d.monthValue, d.dayOfMonth) ?: LocalDate.undatedStart
    }

    private fun sortedShares(map: Map<String, Int>) = map.map { UsageShare(it.key, it.key, it.value) }
        .sortedWith(compareByDescending<UsageShare> { it.count }.thenBy { it.title })

    fun ai(all: List<AiUsageRecord>, range: StatsRange, today: LocalDate, weekStart: Int, zone: ZoneId = ZoneId.systemDefault()): AiUsageSummary {
        val (start, buckets) = window(range, today, weekStart)
        var calls = 0; var successes = 0; var failures = 0; var prompt = 0; var completion = 0; var events = 0
        var cost = 0.0; var costKnown = false
        val durations = ArrayList<Double>()
        val models = HashMap<String, Int>(); val triggers = HashMap<String, Int>(); val errors = HashMap<String, Int>()
        for (r in all) {
            val day = localDate(r.atMillis, zone)
            if (day < start || day > today) continue
            val bucket = buckets[(start.daysTo(day) / range.bucketDays).coerceIn(0, buckets.size - 1)]
            calls++; bucket.calls++
            models.merge(r.model, 1, Int::plus)
            triggers.merge(r.trigger.title, 1, Int::plus)
            if (r.success) { successes++; events += r.events; durations += r.seconds } else {
                failures++; bucket.failures++; errors.merge(aiErrorKind(r.error), 1, Int::plus)
            }
            prompt += r.promptTokens; completion += r.completionTokens
            r.costUsd?.let { cost += it; costKnown = true }
        }
        val sorted = durations.sorted()
        return AiUsageSummary(
            range, start, today, buckets, calls, successes, failures, prompt, completion, cost, costKnown, events,
            if (sorted.isEmpty()) null else sorted.sum() / sorted.size, percentile(sorted, 0.95),
            sortedShares(models), triggers.map { UsageShare(it.key, it.key, it.value) }.sortedByDescending { it.count }, sortedShares(errors),
        )
    }

    /** Export in time order with a Chinese header, quoting fields that contain a comma, quote or newline. */
    fun csv(records: List<AiUsageRecord>, zone: ZoneId = ZoneId.systemDefault()): String {
        fun esc(f: String) = if (f.any { it == ',' || it == '"' || it == '\n' }) "\"" + f.replace("\"", "\"\"") + "\"" else f
        val header = listOf("时间", "模型", "接口", "触发方式", "用时(毫秒)", "输入tokens", "缓存命中tokens", "缓存未命中tokens", "输出tokens", "总tokens", "发送字数", "识别出日程", "结果", "预估费用(美元)", "错误")
        val lines = ArrayList<String>()
        lines += header.joinToString(",")
        for (r in records.sortedBy { it.atMillis }) {
            val fields = listOf(
                Instant.ofEpochMilli(r.atMillis).atZone(zone).toOffsetDateTime().toString(), r.model, r.host, r.trigger.title,
                r.durationMs.toString(), r.promptTokens.toString(), r.cacheHitTokens.toString(), r.cacheMissTokens.toString(),
                r.completionTokens.toString(), r.totalTokens.toString(), r.inputCharacters.toString(), r.events.toString(),
                if (r.success) "成功" else "失败", r.costUsd?.let { "%.6f".format(it) } ?: "", r.error ?: "",
            )
            lines += fields.joinToString(",") { esc(it) }
        }
        return lines.joinToString("\n")
    }
}

/** One calendar-import run (a row of import_log). [error] is already redacted; null means success. */
class ImportSyncLog(val sourceId: String, val sourceName: String, val atMillis: Long, val added: Int, val updated: Int, val removed: Int, val error: String?) {
    val ok: Boolean get() = error == null
}

class ImportSourceStat(val id: String, val name: String, val syncs: Int, val failures: Int, val added: Int)

class ImportSyncSummary(
    val range: StatsRange, val start: LocalDate, val end: LocalDate, val buckets: List<UsageBucket>,
    val syncs: Int, val successes: Int, val failures: Int, val added: Int, val updated: Int, val removed: Int,
    val sources: List<ImportSourceStat>, val errors: List<UsageShare>,
) {
    val successRate: Double? get() = if (syncs > 0) successes.toDouble() / syncs else null
}

object ImportStats {
    /** Failure reason groups for import runs (Swift ImportSyncStats.errorKind, first sentence only). */
    fun errorKind(message: String): String {
        val first = message.split("；").first()
        Regex("""HTTP \d{3}""").find(first)?.let { m -> if (!first.contains("HTTP 404")) return "服务器错误（${m.value}）" }
        return when {
            first.contains("用户名或密码") -> "账户或密码不对"
            first.contains("日历访问权限") || first.contains("没有权限") -> "没有权限"
            first.contains("钥匙串") || first.contains("找不到这个日历的密码") -> "密码丢失"
            first.contains("网络错误") -> "网络错误"
            first.contains("没找到 CalDAV") || first.contains("HTTP 404") || first.contains("已经不存在") -> "地址或日历不存在"
            first.contains("别的站点") -> "重定向被拦截"
            first.contains("看不懂") || first.contains("不是日历") || first.contains("太大") -> "返回内容无法读取"
            first.contains("只读模式") -> "只读模式未写入"
            first.contains("分类") -> "便单写入失败"
            else -> "其他"
        }
    }

    fun summary(logs: List<ImportSyncLog>, range: StatsRange, today: LocalDate, weekStart: Int, zone: ZoneId = ZoneId.systemDefault()): ImportSyncSummary {
        var start = today.plusDays(-(range.days - 1))
        if (range.bucketDays == 7) start = start.plusDays(-floorMod(start.weekday - weekStart, 7))
        val buckets = ArrayList<UsageBucket>()
        var day = start
        while (day <= today) { buckets += UsageBucket(day); day = day.plusDays(range.bucketDays) }
        var syncs = 0; var ok = 0; var bad = 0; var added = 0; var updated = 0; var removed = 0
        val sources = LinkedHashMap<String, IntArray>(); val names = HashMap<String, String>(); val errors = HashMap<String, Int>()
        for (l in logs) {
            val d = Instant.ofEpochMilli(l.atMillis).atZone(zone).toLocalDate().let { LocalDate.of(it.year, it.monthValue, it.dayOfMonth) } ?: continue
            if (d < start || d > today) continue
            val b = buckets[(start.daysTo(d) / range.bucketDays).coerceIn(0, buckets.size - 1)]
            syncs++; b.calls++
            val row = sources.getOrPut(l.sourceId) { IntArray(3) }
            names[l.sourceId] = l.sourceName
            row[0]++
            if (l.ok) ok++ else { bad++; b.failures++; row[1]++; errors.merge(errorKind(l.error ?: ""), 1, Int::plus) }
            added += l.added; updated += l.updated; removed += l.removed
            b.added += l.added; b.updated += l.updated; b.removed += l.removed; row[2] += l.added
        }
        return ImportSyncSummary(
            range, start, today, buckets, syncs, ok, bad, added, updated, removed,
            sources.map { (id, r) -> ImportSourceStat(id, names[id] ?: id, r[0], r[1], r[2]) }.sortedWith(compareByDescending<ImportSourceStat> { it.syncs }.thenBy { it.name }),
            errors.map { UsageShare(it.key, it.key, it.value) }.sortedWith(compareByDescending<UsageShare> { it.count }.thenBy { it.title }),
        )
    }
}
