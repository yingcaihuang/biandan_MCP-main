package ai.racore.biandan.data
import ai.racore.biandan.core.AuthException
import ai.racore.biandan.core.CloudApi
import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.ConflictMerge
import ai.racore.biandan.core.RawRecord
import ai.racore.biandan.core.RecordKind
import ai.racore.biandan.core.Redactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.JsonObject
/** Swift: Sync/Outbox.swift OutboxPolicy. Only failures that may succeed later keep an entry queued. */
object OutboxPolicy {
    fun isTransient(e: Throwable): Boolean = when (e) {
        is CloudException -> e.isNetwork || e.status.let { it == 408 || it == 429 || (it != null && it >= 500) }
        is AuthException.RenewalUnavailable -> e.status.let { it == null || it == 429 || it >= 500 }
        else -> false
    }
}
/** Queue access used by [OutboxReplayer]. */
interface OutboxStore {
    suspend fun pending(): List<OutboxEntity>
    suspend fun remove(id: Long)
    suspend fun markFailed(id: Long, error: String)
    /** Stores a cloud record in the mirror; [replacingLocalId] is the placeholder id of a just-created record. */
    suspend fun applyRecord(record: RawRecord, replacingLocalId: String?)
    suspend fun removeRecord(kind: RecordKind, cloudId: String)
}
class RoomOutboxStore(private val db: AppDatabase, private val clock: () -> Long = System::currentTimeMillis) : OutboxStore {
    private val sync = RoomSyncStore(db)
    override suspend fun pending() = db.outbox().pending()
    override suspend fun remove(id: Long) = db.outbox().delete(id)
    override suspend fun markFailed(id: Long, error: String) = db.outbox().markFailed(id, error)
    override suspend fun applyRecord(record: RawRecord, replacingLocalId: String?) {
        if (replacingLocalId != null && replacingLocalId != record.cloudId) sync.removeRecord(record.kind, replacingLocalId)
        sync.applyRecord(record, clock())
    }
    override suspend fun removeRecord(kind: RecordKind, cloudId: String) = sync.removeRecord(kind, cloudId)
}
class ReplayConflict(val kind: RecordKind, val cloudId: String, val fields: List<String>)
class ReplayDrop(val kind: RecordKind, val cloudId: String, val reason: String)
class ReplayReport(
    val sent: Int,
    val conflicts: List<ReplayConflict>,
    val dropped: List<ReplayDrop>,
    val remaining: Int,
    /** Why replay stopped early (a transient or auth failure), already redacted. */
    val stoppedBy: String?,
    /** True when the write switch is off: nothing was sent and nothing was touched. */
    val writesDisabled: Boolean,
)
/**
 * Replays queued edits in order. Sends nothing unless [writes] says yes; the real [CloudApi] additionally refuses writes
 * on its own. 409: three-way merge through [ConflictMerge], the cloud wins on fields another device changed.
 */
class OutboxReplayer(
    private val api: CloudApi,
    private val store: OutboxStore,
    private val writes: WriteSwitch,
) {
    suspend fun replay(): ReplayReport {
        if (!writes.isOn()) return ReplayReport(0, emptyList(), emptyList(), store.pending().size, null, true)
        var sent = 0
        val conflicts = ArrayList<ReplayConflict>()
        val dropped = ArrayList<ReplayDrop>()
        var stoppedBy: String? = null
        for (entry in store.pending()) {
            val kind = RecordKind.values().firstOrNull { it.wire == entry.kind }
            if (kind == null) { dropped += ReplayDrop(RecordKind.TASK, entry.cloudId, "unknown kind"); store.remove(entry.id); continue }
            try {
                send(entry, kind, conflicts)
                sent++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = Redactor.redact(e.message ?: e.javaClass.simpleName)
                val keep = OutboxPolicy.isTransient(e) || e is AuthException
                if (keep) { store.markFailed(entry.id, msg); stoppedBy = msg; break }
                dropped += ReplayDrop(kind, entry.cloudId, msg)
                store.remove(entry.id)
            }
        }
        return ReplayReport(sent, conflicts, dropped, store.pending().size, stoppedBy, false)
    }
    private suspend fun <T> io(block: () -> T): T = runInterruptible(Dispatchers.IO, block = block)
    private suspend fun send(e: OutboxEntity, kind: RecordKind, conflicts: MutableList<ReplayConflict>) {
        when (e.op) {
            OutboxPayload.CREATE -> {
                val record = io { api.create(kind, OutboxPayload.parseAttributes(e.payload)) }
                store.applyRecord(record, e.cloudId)
                store.remove(e.id)
            }
            OutboxPayload.UPDATE -> update(e, kind, conflicts)
            OutboxPayload.DELETE -> delete(e, kind)
            else -> throw CloudException("unknown op ${e.op}")
        }
    }
    private suspend fun update(e: OutboxEntity, kind: RecordKind, conflicts: MutableList<ReplayConflict>) {
        val parsed = OutboxPayload.parseUpdate(e.payload)
        var changes = parsed.changes
        var base = e.baseVersion ?: io { api.get(kind, e.cloudId) }.version ?: throw CloudException("record has no version")
        for (attempt in 0..ConflictMerge.MAX_RETRIES) {
            try {
                val record = io { api.update(kind, e.cloudId, base, changes) }
                store.applyRecord(record, null)
                store.remove(e.id)
                return
            } catch (ce: CloudException) {
                if (ce.status != 409 || attempt == ConflictMerge.MAX_RETRIES) throw ce
                val latest = io { api.get(kind, e.cloudId) }
                val resolution = ConflictMerge.resolve(parsed.base, latest.attributes ?: JsonObject(emptyMap()), changes)
                if (resolution.conflicts.isNotEmpty()) conflicts += ReplayConflict(kind, e.cloudId, resolution.conflicts)
                if (resolution.remaining.isEmpty()) {
                    store.applyRecord(latest, null)
                    store.remove(e.id)
                    return
                }
                changes = resolution.remaining
                base = latest.version ?: throw ce
            }
        }
    }
    private suspend fun delete(e: OutboxEntity, kind: RecordKind) {
        var base = e.baseVersion ?: io { api.get(kind, e.cloudId) }.version ?: throw CloudException("record has no version")
        for (attempt in 0..ConflictMerge.MAX_RETRIES) {
            try {
                io { api.delete(kind, e.cloudId, base) }
                break
            } catch (ce: CloudException) {
                if (ce.status == 404) break
                if (ce.status != 409 || attempt == ConflictMerge.MAX_RETRIES) throw ce
                base = io { api.get(kind, e.cloudId) }.version ?: throw ce
            }
        }
        store.removeRecord(kind, e.cloudId)
        store.remove(e.id)
    }
}
