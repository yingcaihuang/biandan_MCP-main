package ai.racore.biandan.session
import ai.racore.biandan.BuildConfig
import ai.racore.biandan.auth.AuthController
import ai.racore.biandan.auth.KeystoreCredentialStore
import ai.racore.biandan.auth.LoginState
import ai.racore.biandan.core.*
import ai.racore.biandan.data.*
import ai.racore.biandan.importer.AppImportFeed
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
import kotlinx.coroutines.flow.first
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
    private val importMutex = Mutex()
    private val settingsStore = SettingsStore(app)
    val secrets = ai.racore.biandan.auth.KeystoreSecretStore(app)
    val importFeed = AppImportFeed(app, secrets)
    private val importers = HashMap<Boolean, ImportSyncer>()
    /** Import engine of the active database (demo or real mirror); writes go through [source], so the write guard applies. */
    val importer: ImportSyncer get() = synchronized(importers) { importers.getOrPut(mode == Mode.Real) { ImportSyncer(db().imports(), source, importFeed) } }
    /** Ids of sources syncing right now, and the last result line for the import page. */
    var importRunning by mutableStateOf<Set<String>>(emptySet()); private set
    var importNotice by mutableStateOf<String?>(null)
    private var lastImportCheck = 0L
    var mode by mutableStateOf(Mode.SignedOut); private set
    var account by mutableStateOf<String?>(null); private set
    /** https avatar URL of the signed-in account (null: show the nickname initial). Personal data: never logged. */
    var avatarUrl by mutableStateOf<String?>(null); private set
    /** Debug demo only: shows a bundled local picture so the "has avatar" state can be checked without a network. */
    var demoAvatar by mutableStateOf(false); private set
    val profileStore = ai.racore.biandan.avatar.ProfileStore(app)
    val avatars = ai.racore.biandan.avatar.AvatarCache(app)
    private val profileClient = ai.racore.biandan.network.AccountProfileClient()
    private var profileFetching = false
    var sync by mutableStateOf(SyncUi()); private set
    var lastSyncAt by mutableStateOf<Long?>(null); private set
    var lastError by mutableStateOf<String?>(null); private set
    var banner by mutableStateOf<String?>(null)
    var login by mutableStateOf<LoginState>(LoginState.Idle); private set
    val demoAllowed: Boolean get() = BuildConfig.SEED_DEMO
    init {
        if (BuildConfig.DEBUG) ai.racore.biandan.network.AvatarDiag.sink = { m ->
            android.util.Log.d("BiandanAvatar", m)
            if (m.contains("failed") || m.contains("decoded=null") || m.contains("httpsOnlyDropped=true")) lastError = "头像：" + m.take(160)
        }
        controller.onChange = { login = it }
        scope.launch { writeSwitch.enabled.collect { writesCached = it } }
        switchTo(when {
            demoAllowed && prefs.getBoolean("demo", false) -> Mode.Demo
            provider.isSignedIn -> Mode.Real
            else -> Mode.SignedOut
        })
        if (mode == Mode.Real) schedule()
        if (mode != Mode.SignedOut) scheduleImports()
        if (mode == Mode.Demo) scope.launch { seedDemoImports() }
    }
    private fun db() = if (mode == Mode.Real) realDb else demoDb
    private fun switchTo(m: Mode) {
        mode = m
        useReal.value = m == Mode.Real
        if (m == Mode.Real && account == null) {
            val saved = profileStore.load()
            account = saved?.displayName ?: "华为账号"
            avatarUrl = saved?.avatarUrl
        }
        if (m == Mode.Demo && account == null) account = "演示账号"
        if (m != Mode.Real && m != Mode.Demo) { account = null; avatarUrl = null }
        demoAvatar = demoAllowed && m == Mode.Demo && prefs.getBoolean("demoAvatar", false)
        scope.launch { lastSyncAt = withContext(Dispatchers.IO) { db().syncMeta().get(SyncMeta.LAST_SYNC_AT)?.toLongOrNull() } }
    }
    // ---- login ----
    suspend fun submitLogin(input: String) {
        val profile = controller.submit(input) ?: return
        account = profile.displayName
        avatarUrl = profile.avatarUrl
        if (profile.displayName != ai.racore.biandan.avatar.ProfileStore.PLACEHOLDER_NAME) profileStore.save(profile)
        prefs.edit().putBoolean("demo", false).apply()
        banner = null
        switchTo(Mode.Real)
        schedule()
        scheduleImports()
        scope.launch { syncNow() }
        refreshProfile(force = profile.avatarUrl == null)
    }
    fun startDemo() {
        if (!demoAllowed) return
        prefs.edit().putBoolean("demo", true).apply()
        account = "演示账号"
        switchTo(Mode.Demo)
        scheduleImports()
        scope.launch { seedDemoImports(); syncNow() }
    }
    /** Keeps the cached mirror unless [clear]. */
    fun signOut(clear: Boolean) {
        val wasReal = mode == Mode.Real
        if (wasReal) { provider.signOut(); profileStore.clear(); avatars.clear() }
        prefs.edit().putBoolean("demo", false).apply()
        WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
        WorkManager.getInstance(app).cancelUniqueWork(IMPORT_WORK_NAME)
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
        refreshProfile(force = false)
        val last = lastSyncAt
        if (last == null || System.currentTimeMillis() - last > 5 * 60_000L) scope.launch { syncNow() }
        // Foreground catch-up: each import source follows its own period (Swift syncDueImportSources on scenePhase active).
        if (System.currentTimeMillis() - lastImportCheck > 60_000L) scope.launch { syncDueImports() }
    }
    /**
     * Looks up nickname and avatar with the current token (read-only GOpen.User.getInfo) when none is saved, the avatar is
     * missing, or the last lookup is over a day old. Failures are silent and never touch sign-in or sync.
     */
    fun refreshProfile(force: Boolean) {
        if (mode != Mode.Real || profileFetching) return
        val saved = profileStore.load()
        val now = System.currentTimeMillis()
        if (!force && !ai.racore.biandan.avatar.ProfileStore.needsRefresh(saved, profileStore.checkedAt(), now) && saved?.avatarUrl != null) return
        if (!force && saved?.avatarUrl == null && now - profileStore.checkedAt() < 10 * 60_000L) return
        profileFetching = true
        scope.launch {
            try {
                val fetched = withContext(Dispatchers.IO) { profileClient.fetch(provider.accessToken()) }
                if (fetched != null && mode == Mode.Real) {
                    profileStore.save(fetched)
                    account = fetched.displayName
                    avatarUrl = fetched.avatarUrl
                } else if (mode == Mode.Real) saved?.let { profileStore.save(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = "头像资料：" + ai.racore.biandan.network.AvatarDiag.describe(e)
            } finally { profileFetching = false }
        }
    }
    private fun schedule() {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
    // ---- calendar import ----
    /** Debug demo only: example import sources and log rows (no tasks, no network) so the import and statistics pages have something to show. */
    suspend fun seedDemoImports() {
        if (!demoAllowed || mode != Mode.Demo) return
        withContext(Dispatchers.IO) {
            val dao = demoDb.imports()
            if (dao.sourceList().isNotEmpty()) return@withContext
            val now = System.currentTimeMillis(); val hour = 3_600_000L
            val sources = listOf(
                ImportSource("demo-team", ImportKind.URL, "团队日历", "1", "https://example.invalid/team.ics", null, ImportSyncPeriod.Every(30), now - 5 * 60_000L, true, now - 40 * 24 * hour),
                ImportSource("demo-feishu", ImportKind.CALDAV, "飞书·我的日历", "1", "https://example.invalid/cal/me/", "demo", ImportSyncPeriod.Every(60), now - 20 * 60_000L, true, now - 30 * 24 * hour),
                ImportSource("demo-holiday", ImportKind.URL, "2026 公共假期", "1", "https://example.invalid/holiday.ics", null, ImportSyncPeriod.Once, now - 10 * 24 * hour, true, now - 10 * 24 * hour),
            )
            sources.forEach { dao.putSource(it.toEntity()) }
            for (d in 13 downTo 0) {
                val at = now - d * 24 * hour - hour
                dao.addLog(ImportLogEntity(sourceId = "demo-team", at = at, added = if (d % 5 == 0) 3 else 0, updated = if (d % 3 == 0) 1 else 0, removed = 0, error = null))
                dao.addLog(ImportLogEntity(sourceId = "demo-feishu", at = at - hour, added = if (d % 4 == 0) 2 else 0, updated = 0, removed = if (d % 6 == 0) 1 else 0, error = if (d == 0) "网络错误：连接超时" else null))
            }
            dao.addLog(ImportLogEntity(sourceId = "demo-holiday", at = now - 10 * 24 * hour, added = 21, updated = 0, removed = 0, error = null))
        }
    }

    /** Imports create local tasks: allowed in demo mode, and on the real mirror only while the cloud write switch is on. */
    suspend fun importWritable(): Boolean = mode == Mode.Demo || (mode == Mode.Real && writeSwitch.isOn())

    private suspend fun importContext(): ImportContext {
        val s = settingsStore.settings.first()
        return ImportContext(LocalDate.fromEpochDays(java.time.LocalDate.now().toEpochDay().toInt()), s.weekStart, s.chinaMakeup)
    }

    /** Runs one source now (manual or right after adding). Returns the user-facing result line. */
    suspend fun runImport(sourceId: String): String {
        if (!importWritable()) return ReadOnlyModeException().message!!
        return importMutex.withLock { runImportLocked(sourceId) }
    }

    private suspend fun runImportLocked(sourceId: String): String {
        importRunning = importRunning + sourceId
        try {
            val out = withContext(Dispatchers.IO) { importer.sync(sourceId, importContext()) }
            return if (out.error != null) "同步失败：${out.error}" else out.counts.summary
        } finally { importRunning = importRunning - sourceId }
    }

    /** Syncs every enabled source whose own period has elapsed. Quiet when nothing is due, when auto sync is off or when writes are refused. */
    suspend fun syncDueImports() {
        lastImportCheck = System.currentTimeMillis()
        if (mode == Mode.SignedOut || !importWritable()) return
        if (!settingsStore.settings.first().importAutoSync) return
        if (!importMutex.tryLock()) return
        try {
            val now = System.currentTimeMillis()
            val sources = withContext(Dispatchers.IO) { importer.sources() }
            // 连续失败的来源按自己的周期放慢（最长 12 小时），互不影响（Swift ImportBackoff）。
            val failures = withContext(Dispatchers.IO) { sources.associate { it.id to importer.failureState(it.id) } }
            val due = ImportSchedule.dueSources(sources, now, retryAt = { s -> failures[s.id]?.let { f -> ImportSchedule.retryAt(s, f.count, f.lastAt) } })
            for (src in due) {
                runImportLocked(src.id)
                // 自动同步连续失败到 8 次：自动暂停。只在正好到 8 次时暂停一次，用户恢复后不会立刻又被停掉。
                val after = withContext(Dispatchers.IO) { importer.failureState(src.id) }
                if (after.count == ai.racore.biandan.core.ImportBackoff.PAUSE_AFTER) withContext(Dispatchers.IO) { importer.pause(src.id) }
            }
        } finally { importMutex.unlock() }
    }

    /** WorkManager can run no more often than every 15 minutes; shorter periods (none are offered) would still be capped by it. */
    private fun scheduleImports() {
        val req = PeriodicWorkRequestBuilder<ImportWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(IMPORT_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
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
    companion object { const val WORK_NAME = "biandan-sync"; const val IMPORT_WORK_NAME = "biandan-import" }
}
