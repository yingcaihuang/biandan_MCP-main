package ai.racore.biandan.core

/** Swift: Import/ImportPeriod.swift. Per-source sync period; the stored code is manual = 0, once = -1, every(n) = n minutes. */
sealed class ImportSyncPeriod {
    /** Only "立即同步". */
    data object Manual : ImportSyncPeriod()
    /** Imported once, then never synced automatically (a manual sync is still possible). */
    data object Once : ImportSyncPeriod()
    data class Every(val minutes: Int) : ImportSyncPeriod()

    val code: Int get() = when (this) { Manual -> 0; Once -> -1; is Every -> minutes }
    val title: String get() = when (this) { Manual -> "仅手动"; Once -> "一次性"; is Every -> minutesTitle(minutes) }
    val caption: String get() = when (this) {
        Manual -> "不会自动同步，需要时点「立即同步」"
        Once -> "导入一次后不再自动同步；之后仍可手动同步"
        is Every -> if (minutes == 1440) "每天自动同步一次" else "每 ${minutesTitle(minutes)}自动同步一次"
    }

    companion object {
        fun fromCode(code: Int): ImportSyncPeriod? = when {
            code == 0 -> Manual
            code == -1 -> Once
            code > 0 -> Every(code)
            else -> null
        }
        /** "15 分钟", "3 小时", "每天". */
        fun minutesTitle(minutes: Int): String = when {
            minutes == 1440 -> "每天"
            minutes % 60 == 0 -> "${minutes / 60} 小时"
            else -> "$minutes 分钟"
        }
        val choices: List<ImportSyncPeriod> = listOf(Manual, Once, Every(15), Every(30), Every(60), Every(180), Every(360), Every(1440))
    }
}

enum class ImportKind(val wire: String, val title: String, val subtitle: String) {
    URL("url", "URL 订阅", "webcal:// 或 https:// 的 .ics 地址，按周期自动更新"),
    CALDAV("caldav", "CalDAV", "钉钉、飞书、iCloud 等 CalDAV 服务，密码存在本机钥匙串"),
    SYSTEM("system", "系统日历", "读取这台设备「日历」应用里已有账户的日历"),
    FILE("file", "ICS 文件", "从文件里选一个 .ics，只导入一次");

    /** Subscriptions sync on a schedule; a file is imported once. */
    val syncs: Boolean get() = this != FILE

    companion object { fun fromWire(value: String): ImportKind? = entries.firstOrNull { it.wire == value } }
}

/** One imported calendar source (Swift ImportSource). [address]: subscription URL, CalDAV calendar URL, system calendar id or file name. */
data class ImportSource(
    val id: String,
    val kind: ImportKind,
    val name: String,
    val listId: String,
    val address: String,
    val username: String? = null,
    /** null only for rows with an unknown stored code: they follow the default period. */
    val period: ImportSyncPeriod? = ImportSyncPeriod.Every(DEFAULT_MINUTES),
    val lastSyncAt: Long? = null,
    val enabled: Boolean = true,
    val createdAt: Long = 0,
) {
    /** A one-off source whose first import succeeded. */
    val completed: Boolean get() = kind.syncs && period == ImportSyncPeriod.Once && lastSyncAt != null

    companion object {
        const val DEFAULT_MINUTES = 30
        val defaultPeriod: ImportSyncPeriod = ImportSyncPeriod.Every(DEFAULT_MINUTES)
    }
}

/**
 * 连续失败后的降频与暂停（Swift ImportLog.swift ImportBackoff）。失败次数从本机同步日志里数：最近连续几条是拉取失败。
 * 「N 条没能写入」不算失败：日历已经拿到了，只是个别条目写不进去，不该放慢整个来源。
 */
object ImportBackoff {
    /** 连续失败到这个次数起，自动同步按倍数放慢。 */
    const val SLOW_DOWN_AFTER = 3
    /** 连续失败到这个次数，自动暂停这个来源（只在自动同步里判断，手动同步的失败不会触发暂停）。 */
    const val PAUSE_AFTER = 8
    const val MAX_DELAY_MINUTES = 12 * 60
    private const val PARTIAL_SUFFIX = " 条没能写入"

    /** 部分条目写入失败时日志里的说明。 */
    fun partialMessage(failed: Int): String = "$failed$PARTIAL_SUFFIX"

    /** 这条日志是不是一次失败的同步（部分写入失败不算）。 */
    fun isFailure(error: String?): Boolean = error != null && !error.endsWith(PARTIAL_SUFFIX)

    /** 最近连续失败了几次；[errorsNewestFirst] 是日志的 error 字段，最新的在前。 */
    fun consecutiveFailures(errorsNewestFirst: List<String?>): Int = errorsNewestFirst.takeWhile { isFailure(it) }.size

    /** 连续失败 [failures] 次后，距下次自动重试的分钟数；null 表示按正常间隔。 */
    fun delayMinutes(failures: Int, interval: Int): Int? {
        if (failures < SLOW_DOWN_AFTER) return null
        val base = maxOf(interval, 5)
        val exponent = minOf(failures - SLOW_DOWN_AFTER + 1, 10)
        return minOf(base.toLong() * (1L shl exponent), MAX_DELAY_MINUTES.toLong()).toInt()
    }

    fun shouldPause(failures: Int): Boolean = failures >= PAUSE_AFTER
}

/** Per-source scheduling decisions (Swift ImportSchedule); pure so it can be tested. */
object ImportSchedule {
    fun effectiveMinutes(source: ImportSource, defaultMinutes: Int = ImportSource.DEFAULT_MINUTES): Int? = when (val p = source.period) {
        ImportSyncPeriod.Manual, ImportSyncPeriod.Once -> null
        is ImportSyncPeriod.Every -> p.minutes
        null -> if (defaultMinutes > 0) defaultMinutes else null
    }

    /**
     * True when the source should sync automatically now. A one-off source only retries while its first import has not succeeded.
     * [retryAt]: end of the failure back-off ([retryAt] below); until then the source is skipped.
     */
    fun isDue(source: ImportSource, nowMillis: Long, defaultMinutes: Int = ImportSource.DEFAULT_MINUTES, retryAt: Long? = null): Boolean {
        if (!source.kind.syncs || !source.enabled) return false
        if (retryAt != null && retryAt > nowMillis) return false
        if (source.period == ImportSyncPeriod.Once) return source.lastSyncAt == null
        val minutes = effectiveMinutes(source, defaultMinutes) ?: return false
        val last = source.lastSyncAt ?: return true
        return nowMillis - last >= minutes * 60_000L
    }

    fun dueSources(
        sources: List<ImportSource>, nowMillis: Long, defaultMinutes: Int = ImportSource.DEFAULT_MINUTES,
        queued: (String) -> Boolean = { false }, retryAt: (ImportSource) -> Long? = { null },
    ): List<ImportSource> =
        sources.filter { !queued(it.id) && isDue(it, nowMillis, defaultMinutes, retryAt(it)) }

    /** 失败退避的基础间隔（分钟）：周期来源用自己的周期；一次性来源首次导入失败按 30 分钟；仅手动返回 0（退避取最小 5 分钟）。 */
    fun retryInterval(source: ImportSource, defaultMinutes: Int = ImportSource.DEFAULT_MINUTES): Int =
        if (source.period == ImportSyncPeriod.Once) 30 else effectiveMinutes(source, defaultMinutes) ?: 0

    /** 连续失败 [failures] 次、最后一次失败在 [lastFailureAt] 时，下次自动同步不早于这个时间；null 表示按正常周期。 */
    fun retryAt(source: ImportSource, failures: Int, lastFailureAt: Long?, defaultMinutes: Int = ImportSource.DEFAULT_MINUTES): Long? {
        val at = lastFailureAt ?: return null
        val delay = ImportBackoff.delayMinutes(failures, retryInterval(source, defaultMinutes)) ?: return null
        return at + delay * 60_000L
    }

    /** Period text shown in the source row. */
    fun periodText(source: ImportSource, defaultMinutes: Int = ImportSource.DEFAULT_MINUTES): String {
        if (!source.kind.syncs) return "文件导入 · 不自动同步"
        return when (val p = source.period) {
            ImportSyncPeriod.Manual -> "仅手动"
            ImportSyncPeriod.Once -> if (source.lastSyncAt != null) "一次性 · 已完成，不再自动同步" else "一次性 · 等待首次导入"
            is ImportSyncPeriod.Every -> if (p.minutes == 1440) "每天" else "每 ${ImportSyncPeriod.minutesTitle(p.minutes)}"
            null -> {
                val base = if (defaultMinutes > 0) "每 ${ImportSyncPeriod.minutesTitle(defaultMinutes)}" else "仅手动"
                if (defaultMinutes == 1440) "跟随默认（每天）" else "跟随默认（$base）"
            }
        }
    }
}
