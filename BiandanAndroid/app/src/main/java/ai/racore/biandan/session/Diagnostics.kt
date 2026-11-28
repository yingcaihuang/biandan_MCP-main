package ai.racore.biandan.session
import ai.racore.biandan.core.RecordKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
/** Everything the diagnostics page and the exported log may show. No tokens, no ids, no task titles or content. */
class DiagnosticsInfo(
    val mode: Mode,
    val account: String?,
    val appVersion: String,
    val lastSyncAt: Long?,
    val pulled: Map<RecordKind, Int>,
    val local: Map<RecordKind, Int>,
    val outboxPending: Int,
    val lastError: String?,
    val lastErrorAt: Long?,
    val writesEnabled: Boolean,
    val reloginDays: Int?,
    val workState: String,
)
enum class Mode { SignedOut, Real, Demo }
object DiagnosticsText {
    private fun time(ms: Long?) = ms?.let { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(it)) } ?: "无"
    fun kind(k: RecordKind) = when (k) { RecordKind.TASK -> "待办"; RecordKind.SHOW_TASK -> "日程实例"; RecordKind.FAVORITES -> "分类"; RecordKind.TOMATO -> "专注记录" }
    fun render(i: DiagnosticsInfo): String = buildString {
        appendLine("便单 Android 诊断（已脱敏）")
        appendLine("版本: ${i.appVersion}")
        appendLine("模式: ${when (i.mode) { Mode.SignedOut -> "未登录"; Mode.Real -> "真实账号（只读镜像）"; Mode.Demo -> "演示模式" }}")
        appendLine("云端写入开关: ${if (i.writesEnabled) "开" else "关"}")
        appendLine("最近同步: ${time(i.lastSyncAt)}")
        appendLine("需重新登录前剩余天数: ${i.reloginDays ?: "未知"}")
        appendLine("后台同步: ${i.workState}")
        appendLine("待上传修改: ${i.outboxPending}")
        for (k in RecordKind.values()) appendLine("${kind(k)}: 云端拉取 ${i.pulled[k] ?: "-"}，本机 ${i.local[k] ?: "-"}")
        appendLine("最近错误: ${i.lastError ?: "无"}${i.lastErrorAt?.let { "（${time(it)}）" } ?: ""}")
    }
}
