package ai.racore.biandan.data
import ai.racore.biandan.core.CloudApi
import ai.racore.biandan.core.RawRecord
import ai.racore.biandan.core.RecordKind
import ai.racore.biandan.core.Redactor
import ai.racore.biandan.core.listAll
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
/** Swift: Sync/SyncEngine.swift. Full pull, all-or-nothing: nothing is written until every kind has been fetched. */
object SyncMeta {
    const val LAST_SYNC_AT = "lastSyncAt"
    const val LAST_ERROR = "lastError"
    const val LAST_ERROR_AT = "lastErrorAt"
    fun count(kind: RecordKind) = "count.${kind.wire}"
    fun deleted(kind: RecordKind) = "deleted.${kind.wire}"
}
enum class SyncStage { FETCHING, FETCHED, APPLYING, DONE }
data class SyncProgress(val kind: RecordKind?, val stage: SyncStage, val count: Int = 0)
class SyncReport(val pulled: Map<RecordKind, Int>, val deleted: Map<RecordKind, Int>, val finishedAt: Long)
/** Persistence side of a pull. [apply] must be atomic: on failure no table may change. */
interface SyncStore {
    suspend fun apply(batches: Map<RecordKind, List<RawRecord>>, now: Long, meta: Map<String, String>): Map<RecordKind, Int>
    suspend fun putMeta(values: Map<String, String>)
}
class SyncEngine(
    private val api: CloudApi,
    private val store: SyncStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    companion object { val ORDER = listOf(RecordKind.FAVORITES, RecordKind.TASK, RecordKind.SHOW_TASK, RecordKind.TOMATO) }
    /** Cancelling the coroutine interrupts the blocking HTTP call and leaves the tables untouched. */
    suspend fun pull(onProgress: (SyncProgress) -> Unit = {}): SyncReport {
        val fetched = LinkedHashMap<RecordKind, List<RawRecord>>()
        try {
            for (kind in ORDER) {
                currentCoroutineContext().ensureActive()
                onProgress(SyncProgress(kind, SyncStage.FETCHING))
                val records = runInterruptible(Dispatchers.IO) { api.listAll(kind) }
                fetched[kind] = records
                onProgress(SyncProgress(kind, SyncStage.FETCHED, records.size))
            }
            currentCoroutineContext().ensureActive()
            onProgress(SyncProgress(null, SyncStage.APPLYING))
            val now = clock()
            val meta = LinkedHashMap<String, String>()
            meta[SyncMeta.LAST_SYNC_AT] = now.toString()
            for ((kind, records) in fetched) meta[SyncMeta.count(kind)] = records.size.toString()
            val deleted = store.apply(fetched, now, meta)
            onProgress(SyncProgress(null, SyncStage.DONE))
            return SyncReport(fetched.mapValues { it.value.size }, deleted, now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching {
                store.putMeta(mapOf(SyncMeta.LAST_ERROR to Redactor.redact(e.message ?: e.javaClass.simpleName), SyncMeta.LAST_ERROR_AT to clock().toString()))
            }
            throw e
        }
    }
}
class RoomSyncStore(private val db: AppDatabase) : SyncStore {
    override suspend fun apply(batches: Map<RecordKind, List<RawRecord>>, now: Long, meta: Map<String, String>): Map<RecordKind, Int> =
        db.withTransaction {
            val deleted = LinkedHashMap<RecordKind, Int>()
            for ((kind, records) in batches) deleted[kind] = applyKind(kind, records, now)
            val all = meta.toMutableMap()
            for ((kind, n) in deleted) all[SyncMeta.deleted(kind)] = n.toString()
            db.syncMeta().put(all.map { SyncMetaEntity(it.key, it.value) })
            db.syncMeta().remove(SyncMeta.LAST_ERROR)
            db.syncMeta().remove(SyncMeta.LAST_ERROR_AT)
            deleted
        }
    override suspend fun putMeta(values: Map<String, String>) = db.syncMeta().put(values.map { SyncMetaEntity(it.key, it.value) })
    private suspend fun applyKind(kind: RecordKind, records: List<RawRecord>, now: Long): Int {
        val ids = records.map { it.cloudId }.toSet()
        return when (kind) {
            RecordKind.TASK -> {
                val old = db.tasks().list().associateBy { it.cloudId }
                db.tasks().upsert(records.map { it.toTask(now, old[it.cloudId]).copy(syncedAt = now) })
                (old.keys - ids).chunked(500).onEach { db.tasks().delete(it) }.sumOf { it.size }
            }
            RecordKind.SHOW_TASK -> {
                val old = db.showTasks().list().associateBy { it.cloudId }
                db.showTasks().upsert(records.map { it.toShowTask(now, old[it.cloudId]).copy(syncedAt = now) })
                (old.keys - ids).chunked(500).onEach { db.showTasks().delete(it) }.sumOf { it.size }
            }
            RecordKind.FAVORITES -> {
                val old = db.favorites().list().associateBy { it.cloudId }
                db.favorites().upsert(records.map { it.toFavorites(now).copy(createdTime = old[it.cloudId]?.createdTime ?: now, syncedAt = now) })
                (old.keys - ids).chunked(500).onEach { db.favorites().delete(it) }.sumOf { it.size }
            }
            RecordKind.TOMATO -> {
                val old = db.tomatoes().list().associateBy { it.cloudId }
                db.tomatoes().upsert(records.map { it.toTomato(now).copy(createdTime = old[it.cloudId]?.createdTime ?: now, syncedAt = now) })
                (old.keys - ids).chunked(500).onEach { db.tomatoes().delete(it) }.sumOf { it.size }
            }
        }
    }
    /** Writes one cloud record into the mirror (after a successful replay). */
    suspend fun applyRecord(record: RawRecord, now: Long) {
        when (record.kind) {
            RecordKind.TASK -> db.tasks().upsert(listOf(record.toTask(now, db.tasks().byCloudId(record.cloudId)).copy(syncedAt = now)))
            RecordKind.SHOW_TASK -> db.showTasks().upsert(listOf(record.toShowTask(now, db.showTasks().byCloudId(record.cloudId)).copy(syncedAt = now)))
            RecordKind.FAVORITES -> db.favorites().upsert(listOf(record.toFavorites(now).copy(syncedAt = now)))
            RecordKind.TOMATO -> db.tomatoes().upsert(listOf(record.toTomato(now).copy(syncedAt = now)))
        }
    }
    suspend fun removeRecord(kind: RecordKind, cloudId: String) {
        when (kind) {
            RecordKind.TASK -> db.tasks().delete(listOf(cloudId))
            RecordKind.SHOW_TASK -> db.showTasks().delete(listOf(cloudId))
            RecordKind.FAVORITES -> db.favorites().delete(listOf(cloudId))
            RecordKind.TOMATO -> db.tomatoes().delete(listOf(cloudId))
        }
    }
}
