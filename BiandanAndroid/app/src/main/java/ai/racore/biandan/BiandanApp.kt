package ai.racore.biandan
import ai.racore.biandan.session.Session
import ai.racore.biandan.ui.AppState
import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
        state = AppState(session.source, scope, ai.racore.biandan.data.SettingsStore(this))
    }
}
