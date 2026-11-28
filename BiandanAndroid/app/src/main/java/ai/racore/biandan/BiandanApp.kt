package ai.racore.biandan

import ai.racore.biandan.core.LocalDate
import ai.racore.biandan.data.AppDatabase
import ai.racore.biandan.data.DemoDataRepository
import ai.racore.biandan.data.RoomDataSource
import ai.racore.biandan.ui.AppState
import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Hand-written DI: one database, one data source, one UI state holder. */
class BiandanApp : Application() {
    lateinit var state: AppState
        private set

    override fun onCreate() {
        super.onCreate()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val source = RoomDataSource(AppDatabase.open(this))
        state = AppState(source, scope)
        // Debug builds seed demo data into an empty database (BuildConfig flag, no env var).
        if (BuildConfig.SEED_DEMO) scope.launch(Dispatchers.IO) {
            if (source.isEmpty()) source.seed(DemoDataRepository.records(state.today), System.currentTimeMillis())
        }
    }
}
