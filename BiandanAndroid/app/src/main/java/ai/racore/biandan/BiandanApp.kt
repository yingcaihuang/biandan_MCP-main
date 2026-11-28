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
        state = AppState(session.source, scope, ai.racore.biandan.data.SettingsStore(this), ai.racore.biandan.data.PomodoroStateStore(this), ai.racore.biandan.notify.FocusController(this))
        scope.launch { state.restoreFocus() }
        // Re-arm the next reminder whenever the data changes (edits, sync).
        val reminders = ai.racore.biandan.notify.ReminderScheduler(ai.racore.biandan.notify.AndroidAlarmGateway(this))
        scope.launch(Dispatchers.Default) {
            session.source.snapshot.collect { snap -> reminders.reschedule(snap.items(ai.racore.biandan.core.OccurrenceQuery(includeUndated = true)), System.currentTimeMillis()) }
        }
    }
}
