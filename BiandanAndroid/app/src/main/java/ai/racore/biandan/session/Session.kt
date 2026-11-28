package ai.racore.biandan.session
import ai.racore.biandan.BuildConfig
import ai.racore.biandan.auth.AuthController
import ai.racore.biandan.auth.KeystoreCredentialStore
import ai.racore.biandan.auth.LoginState
import ai.racore.biandan.core.*
import ai.racore.biandan.data.*
import ai.racore.biandan.network.OkHttpCloudApi
import ai.racore.biandan.network.RenewingAuthProvider
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit
/** Progress shown while a sync runs; `first` is true for the very first pull of an account. */
class SyncUi(val running: Boolean = false, val first: Boolean = false, val text: String = "")
/**
 * Owns accounts, databases and sync. Real mode reads the cloud and mirrors it into biandan-real.db; demo mode (debug builds
 * only) pulls from an in-process FakeCloudApi into biandan-demo.db. Nothing here ever sends a write to the real cloud
 * unless the persisted allowCloudWrites flag is on.
 */
class Session(private val app: Application, private val scope: CoroutineScope) {
    private val prefs = app.getSharedPreferences("session", Application.MODE_PRIVATE)
    val demoDb = AppDatabase.open(app, AppDatabase.DEMO_NAME)
    val realDb = AppDatabase.open(app, AppDatabase.REAL_NAME)
    val writeSwitch = DataStoreWriteSwitch(app)
    @Volatile private var writesCached = false
    private val provider = RenewingAuthProvider(KeystoreCredentialStore(app))
    val controller = AuthController.real(provider)
    private val realApi = OkHttpCloudApi(provider, writesAllowed = { writesCached })
    private val fakeApi: FakeCloudApi by lazy {
        FakeCloudApi().also { api ->
            for (r in DemoDataRepository.records(LocalDate.fromEpochDays(java.time.LocalDate.now().toEpochDay().toInt()))) r.attributes?.let { api.seed(r.kind, it) }
        }
    }
    private val useReal = MutableStateFlow(false)
    val source: DataSource = SwitchingDataSource(RoomDataSource(demoDb), RoomDataSource(realDb), useReal, writeSwitch)
    private val mutex = Mutex()
    var mode by mutableStateOf(Mode.SignedOut); private set
    var account by mutableStateOf<String?>(null); private set
    var sync by mutableStateOf(SyncUi()); private set
    var lastSyncAt by mutableStateOf<Long?>(null); private set
    var lastError by mutableStateOf<String?>(null); private set
    var banner by mutableStateOf<String?>(null)
    var login by mutableStateOf<LoginState>(LoginState.Idle); private set
    val demoAllowed: Boolean get() = BuildConfig.SEED_DEMO
    init {
        controller.onChange = { login = it }
        scope.launch { writeSwitch.enabled.collect { writesCached = it } }
        switchTo(when {
            demoAllowed && prefs.getBoolean("demo", false) -> Mode.Demo
            provider.isSignedIn -> Mode.Real
            else -> Mode.SignedOut
        })
        if (mode == Mode.Real) schedule()
    }
    private fun db() = if (mode == Mode.Real) realDb else demoDb
    private fun switchTo(m: Mode) {
        mode = m
        useReal.value = m == Mode.Real
        if (m == Mode.Real && account == null) account = "华为账号"
        if (m == Mode.Demo && account == null) account = "演示账号"
        if (m != Mode.Real && m != Mode.Demo) account = null
        scope.launch { lastSyncAt = withContext(Dispatchers.IO) { db().syncMeta().get(SyncMeta.LAST_SYNC_AT)?.toLongOrNull() } }
    }
    // ---- login ----
    suspend fun submitLogin(input: String) {
        val profile = controller.submit(input) ?: return
        account = profile.displayName
        prefs.edit().putBoolean("demo", false).apply()
        banner = null
        switchTo(Mode.Real)
        schedule()
        scope.launch { syncNow() }
    }
    fun startDemo() {
        if (!demoAllowed) return
        prefs.edit().putBoolean("demo", true).apply()
        account = "演示账号"
        switchTo(Mode.Demo)
        scope.launch { syncNow() }
    }
    /** Keeps the cached mirror unless [clear]. */
    fun signOut(clear: Boolean) {
        val wasReal = mode == Mode.Real
        if (wasReal) provider.signOut()
        prefs.edit().putBoolean("demo", false).apply()
        WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
        switchTo(Mode.SignedOut)
        controller.cancel()
        if (clear) scope.launch(Dispatchers.IO) { (if (wasReal) realDb else demoDb).clearAllTables(); lastSyncAt = null }
    }
    // ---- sync ----
    suspend fun syncNow() {
        val m = mode
        if (m == Mode.SignedOut) return
        if (!mutex.tryLock()) return
        try {
            val db = if (m == Mode.Real) realDb else demoDb
            val api: CloudApi = if (m == Mode.Real) realApi else fakeApi
            val first = withContext(Dispatchers.IO) { db.syncMeta().get(SyncMeta.LAST_SYNC_AT) } == null
            sync = SyncUi(true, first, "正在连接…")
            try {
                if (m == Mode.Real && writeSwitch.isOn()) OutboxReplayer(api, RoomOutboxStore(db), writeSwitch).replay()
                val report = SyncEngine(api, RoomSyncStore(db)).pull { p ->
                    val kind = p.kind?.let { DiagnosticsText.kind(it) }
                    sync = SyncUi(true, first, when (p.stage) {
                        SyncStage.FETCHING -> "正在拉取$kind…"
                        SyncStage.FETCHED -> "已拉取$kind ${p.count} 条"
                        SyncStage.APPLYING -> "正在写入本机…"
                        SyncStage.DONE -> "完成"
                    })
                }
                lastSyncAt = report.finishedAt
                lastError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = Redactor.redact(e.message ?: e.javaClass.simpleName)
                if (m == Mode.Real && (e is AuthException.ReauthorizationRequired || e is AuthException.NotSignedIn)) {
                    banner = "登录已过期，请重新登录（本机缓存已保留）"
                    WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
                    switchTo(Mode.SignedOut)
                }
            } finally { sync = SyncUi() }
        } finally { mutex.unlock() }
    }
    /** Foreground resume: pull again when the last sync is older than 5 minutes (Swift SyncThrottle idea). */
    fun onResume() {
        if (mode == Mode.SignedOut) return
        val last = lastSyncAt
        if (last == null || System.currentTimeMillis() - last > 5 * 60_000L) scope.launch { syncNow() }
    }
    private fun schedule() {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
    suspend fun setWrites(on: Boolean) { writeSwitch.set(on); writesCached = on }
    suspend fun diagnostics(): DiagnosticsInfo = withContext(Dispatchers.IO) {
        val db = db()
        val meta = db.syncMeta().all().associate { it.key to it.value }
        val work = try {
            WorkManager.getInstance(app).getWorkInfosForUniqueWork(WORK_NAME).get().firstOrNull()?.state?.name ?: "未排队"
        } catch (e: Exception) { "未知" }
        DiagnosticsInfo(
            mode = mode, account = account, appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE})",
            lastSyncAt = meta[SyncMeta.LAST_SYNC_AT]?.toLongOrNull(),
            pulled = RecordKind.values().mapNotNull { k -> meta[SyncMeta.count(k)]?.toIntOrNull()?.let { k to it } }.toMap(),
            local = mapOf(RecordKind.TASK to db.tasks().count(), RecordKind.SHOW_TASK to db.showTasks().count(),
                RecordKind.FAVORITES to db.favorites().count(), RecordKind.TOMATO to db.tomatoes().count()),
            outboxPending = db.outbox().count(),
            lastError = meta[SyncMeta.LAST_ERROR], lastErrorAt = meta[SyncMeta.LAST_ERROR_AT]?.toLongOrNull(),
            writesEnabled = writeSwitch.isOn(),
            reloginDays = if (mode == Mode.Real) provider.renewalStatus().daysUntilRelogin(System.currentTimeMillis()) else null,
            workState = if (mode == Mode.Real) work else "未启用",
        )
    }
    companion object { const val WORK_NAME = "biandan-sync" }
}
