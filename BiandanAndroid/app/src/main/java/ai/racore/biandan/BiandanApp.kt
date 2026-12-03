package ai.racore.biandan
import ai.racore.biandan.session.Session
import ai.racore.biandan.ui.AppState
import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
/** Hand-written DI: session (accounts, databases, sync) and one UI state holder. Release builds never seed data. */
class BiandanApp : Application() {
    lateinit var session: Session
        private set
    lateinit var state: AppState
        private set
    override fun onCreate() {
        super.onCreate()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        session = Session(this, scope)
        ai.racore.biandan.notify.Notifier.createChannels(this)
        val usage = ai.racore.biandan.core.AiUsageLog(java.io.File(noBackupFilesDir, "ai-usage.json"))
        if (BuildConfig.SEED_DEMO && usage.all().isEmpty() && session.mode == ai.racore.biandan.session.Mode.Demo) {
            // Debug demo only: synthetic call records so 统计 › AI 识别 has numbers (no text, no key).
            val now = System.currentTimeMillis()
            for (d in 0 until 20) usage.append(ai.racore.biandan.core.AiUsageRecord(
                now - d * 86_400_000L - 3_600_000L, "deepseek-v4-flash", "api.deepseek.com", ai.racore.biandan.core.AiUsageTrigger.QUICK_ADD,
                1200 + d * 90, 900 + d * 20, 300, 600 + d * 20, 180 + d * 5, 220, if (d % 7 == 3) 0 else 1 + d % 3, d % 7 != 3,
                if (d % 7 == 3) "AI 响应超时，稍后再试" else null, 0.0003 + d * 0.00001))
        }
        state = AppState(session.source, scope, ai.racore.biandan.data.SettingsStore(this), ai.racore.biandan.data.PomodoroStateStore(this), ai.racore.biandan.notify.FocusController(this),
            secrets = ai.racore.biandan.auth.KeystoreSecretStore(this), aiRunner = NetworkAiRunner(usage), aiUsageLog = usage)
        ai.racore.biandan.ui.SystemMotion.observe(this, state)
        scope.launch { state.restoreFocus() }
        // Re-arm the next reminder whenever the data changes (edits, sync).
        val reminders = ai.racore.biandan.notify.ReminderScheduler(ai.racore.biandan.notify.AndroidAlarmGateway(this))
        scope.launch(Dispatchers.Default) {
            session.source.snapshot.collect { snap ->
                reminders.reschedule(snap.items(ai.racore.biandan.core.OccurrenceQuery(includeUndated = true)), System.currentTimeMillis())
                // Placed 今日待办 widgets follow the same data (sync and local edits); no-op when none is placed.
                runCatching { ai.racore.biandan.widget.TodayWidget.refreshAll(this@BiandanApp) }
            }
        }
    }
}

/** :network AiScheduleClient behind the app's [ai.racore.biandan.smartadd.AiRunner]. Never logs request text or the key; each call leaves one usage record (counts and timings only). */
private class NetworkAiRunner(
    private val usage: ai.racore.biandan.core.AiUsageLog,
    private val client: ai.racore.biandan.network.AiScheduleClient = ai.racore.biandan.network.AiScheduleClient(),
) : ai.racore.biandan.smartadd.AiRunner {
    private fun record(settings: ai.racore.biandan.core.AiExtractionSettings, trigger: ai.racore.biandan.core.AiUsageTrigger, started: Long,
                       tokens: ai.racore.biandan.core.AiTokenUsage, chars: Int, events: Int, error: String?) {
        val host = ai.racore.biandan.core.AiScheduleExtractor.host(settings)
        usage.append(ai.racore.biandan.core.AiUsageRecord(
            started, settings.model, host, trigger, (System.currentTimeMillis() - started).toInt().coerceAtLeast(0),
            tokens.prompt, tokens.cacheHit, tokens.cacheMiss, tokens.completion, chars, events, error == null,
            error?.let { ai.racore.biandan.core.Redactor.redact(it) },
            if (error == null) ai.racore.biandan.core.AiPricing.cost(settings.model, host, tokens, started) else null,
        ))
    }
    override fun extract(lines: List<ai.racore.biandan.core.CaptureLine>, today: ai.racore.biandan.core.LocalDate, lists: List<ai.racore.biandan.core.ListRef>, settings: ai.racore.biandan.core.AiExtractionSettings): ai.racore.biandan.core.AiExtractionResult {
        val started = System.currentTimeMillis()
        val trigger = if (settings.mode == ai.racore.biandan.core.AiExtractionMode.ALWAYS) ai.racore.biandan.core.AiUsageTrigger.ALWAYS else ai.racore.biandan.core.AiUsageTrigger.FALLBACK
        try {
            val result = client.extract(lines, today, lists, settings)
            record(settings, trigger, started, result.usage, result.inputCharacters, result.candidates.size, null)
            return result
        } catch (e: ai.racore.biandan.core.AiExtractionException) {
            record(settings, trigger, started, ai.racore.biandan.core.AiTokenUsage(), 0, 0, e.message ?: "失败")
            throw e
        }
    }
    override fun test(settings: ai.racore.biandan.core.AiExtractionSettings, today: ai.racore.biandan.core.LocalDate): String {
        val started = System.currentTimeMillis()
        try {
            return client.test(settings, today).also { record(settings, ai.racore.biandan.core.AiUsageTrigger.TEST, started, ai.racore.biandan.core.AiTokenUsage(), 0, 0, null) }
        } catch (e: ai.racore.biandan.core.AiExtractionException) {
            record(settings, ai.racore.biandan.core.AiUsageTrigger.TEST, started, ai.racore.biandan.core.AiTokenUsage(), 0, 0, e.message ?: "失败"); throw e
        }
    }
}
