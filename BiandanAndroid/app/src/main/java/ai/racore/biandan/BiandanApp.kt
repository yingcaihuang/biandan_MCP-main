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
        state = AppState(session.source, scope, ai.racore.biandan.data.SettingsStore(this), ai.racore.biandan.data.PomodoroStateStore(this), ai.racore.biandan.notify.FocusController(this),
            secrets = ai.racore.biandan.auth.KeystoreSecretStore(this), aiRunner = NetworkAiRunner())
        scope.launch { state.restoreFocus() }
        // Re-arm the next reminder whenever the data changes (edits, sync).
        val reminders = ai.racore.biandan.notify.ReminderScheduler(ai.racore.biandan.notify.AndroidAlarmGateway(this))
        scope.launch(Dispatchers.Default) {
            session.source.snapshot.collect { snap -> reminders.reschedule(snap.items(ai.racore.biandan.core.OccurrenceQuery(includeUndated = true)), System.currentTimeMillis()) }
        }
    }
}

/** :network AiScheduleClient behind the app's [ai.racore.biandan.smartadd.AiRunner]. Never logs request text or the key. */
private class NetworkAiRunner(private val client: ai.racore.biandan.network.AiScheduleClient = ai.racore.biandan.network.AiScheduleClient()) : ai.racore.biandan.smartadd.AiRunner {
    override fun extract(lines: List<ai.racore.biandan.core.CaptureLine>, today: ai.racore.biandan.core.LocalDate, lists: List<ai.racore.biandan.core.ListRef>, settings: ai.racore.biandan.core.AiExtractionSettings) =
        client.extract(lines, today, lists, settings)
    override fun test(settings: ai.racore.biandan.core.AiExtractionSettings, today: ai.racore.biandan.core.LocalDate) = client.test(settings, today)
}
