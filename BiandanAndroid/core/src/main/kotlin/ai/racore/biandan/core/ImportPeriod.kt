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

/** Per-source scheduling decisions (Swift ImportSchedule); pure so it can be tested. */
object ImportSchedule {
    fun effectiveMinutes(source: ImportSource, defaultMinutes: Int = ImportSource.DEFAULT_MINUTES): Int? = when (val p = source.period) {
        ImportSyncPeriod.Manual, ImportSyncPeriod.Once -> null
        is ImportSyncPeriod.Every -> p.minutes
        null -> if (defaultMinutes > 0) defaultMinutes else null
    }

    /** True when the source should sync automatically now. A one-off source only retries while its first import has not succeeded. */
    fun isDue(source: ImportSource, nowMillis: Long, defaultMinutes: Int = ImportSource.DEFAULT_MINUTES): Boolean {
        if (!source.kind.syncs || !source.enabled) return false
        if (source.period == ImportSyncPeriod.Once) return source.lastSyncAt == null
        val minutes = effectiveMinutes(source, defaultMinutes) ?: return false
        val last = source.lastSyncAt ?: return true
        return nowMillis - last >= minutes * 60_000L
    }

    fun dueSources(sources: List<ImportSource>, nowMillis: Long, defaultMinutes: Int = ImportSource.DEFAULT_MINUTES, queued: (String) -> Boolean = { false }): List<ImportSource> =
        sources.filter { !queued(it.id) && isDue(it, nowMillis, defaultMinutes) }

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
