package ai.racore.biandan.data

import ai.racore.biandan.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.UUID

/** A fetch or write problem whose message is already readable and free of secrets (addresses without query, no passwords). */
class ImportFailure(message: String) : Exception(message)

/** Where events come from. The app wires OkHttp (URL, CalDAV) and CalendarContract (system); tests use a fake. Never returns secrets. */
interface ImportFeed {
    /** Events inside the import window for a syncing source. Throws [ImportFailure] on problems. */
    suspend fun fetch(source: ImportSource, today: LocalDate): List<ImportedEvent>
}

class ImportContext(val today: LocalDate, val weekStart: Int, val chinaMakeup: Boolean)

/** [count] consecutive failed runs (newest first); [lastAt] when the newest of them ended, null when the last run succeeded. */
class ImportFailureState(val count: Int, val lastAt: Long?)

/** [error] null = success. [counts] is what was written even when some rows failed. */
class ImportOutcome(val counts: ImportCounts, val error: String?)

fun ImportSourceEntity.toCore(): ImportSource = ImportSource(
    id, ImportKind.fromWire(kind) ?: ImportKind.URL, name, listId, url, username,
    ImportSyncPeriod.fromCode(syncIntervalMinutes), lastSyncAt, enabled, createdAt,
)

fun ImportSource.toEntity(): ImportSourceEntity = ImportSourceEntity(
    id, kind.wire, name, address, username, listId, (period ?: ImportSyncPeriod.Manual).code, lastSyncAt, enabled, createdAt,
)

/**
 * Swift: AppModel+Import.swift. Maps external events to local tasks and keeps the uid -> task links (import_item) so a re-sync
 * updates instead of duplicating. Every write goes through [data] (the write guard decides whether it may happen); with the
 * real mirror and cloud writes off that throws [ReadOnlyModeException] and nothing is changed.
 */
class ImportSyncer(
    private val dao: ImportDao,
    private val data: DataSource,
    private val feed: ImportFeed,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var lastStamp = 0L
    /** Business ids are microsecond stamps of the millisecond clock; consecutive creates must never share one. */
    private fun stamp(): Long { lastStamp = maxOf(clock(), lastStamp + 1); return lastStamp }

    suspend fun sources(): List<ImportSource> = dao.sourceList().map { it.toCore() }

    /** Finds the category by id, then by name; creates it when missing. */
    suspend fun ensureList(name: String, preferred: String?): String {
        val snapshot = data.snapshot.first()
        if (preferred != null && preferred.isNotEmpty() && snapshot.list(preferred) != null) return preferred
        snapshot.lists.firstOrNull { it.displayName == name && !it.isDefault }?.let { return it.id3 }
        return data.createList(name, Math.floorMod(name.hashCode(), 10), stamp())
    }

    /** Adds a subscription-style source (URL, CalDAV calendar or system calendar) and syncs it once. */
    suspend fun addSource(kind: ImportKind, name: String, address: String, username: String?, period: ImportSyncPeriod, ctx: ImportContext): ImportSource {
        val existing = dao.sourceList().map { it.toCore() }.firstOrNull { it.kind == kind && it.address == address }
        if (existing != null) return existing
        val list = ensureList(name, null)
        val source = ImportSource(UUID.randomUUID().toString(), kind, name, list, address, username, period, null, true, clock())
        dao.putSource(source.toEntity())
        return source
    }

    /** One run for a stored source: fetch, plan, write, log. Never throws except on cancellation. */
    suspend fun sync(sourceId: String, ctx: ImportContext): ImportOutcome {
        val source = dao.source(sourceId)?.toCore() ?: return ImportOutcome(ImportCounts(), "来源已被移除")
        if (!source.kind.syncs) return ImportOutcome(ImportCounts(), null)
        return try {
            val events = feed.fetch(source, ctx.today)
            // Nothing fetched is never treated as "everything deleted externally" (a server hiccup must not abandon a whole list).
            val counts = apply(source, events, removeMissing = events.isNotEmpty(), ctx)
            finish(source, counts, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            finish(source, ImportCounts(), readable(e))
        }
    }

    /** Imports parsed events of a file (preview already confirmed). A file source is never re-synced. */
    suspend fun importFile(name: String, fileName: String, events: List<ImportedEvent>, ctx: ImportContext): ImportOutcome {
        val existing = dao.sourceList().map { it.toCore() }.firstOrNull { it.kind == ImportKind.FILE && it.address == fileName }
        return try {
            val list = ensureList(existing?.name ?: name, existing?.listId)
            val source = (existing ?: ImportSource(UUID.randomUUID().toString(), ImportKind.FILE, name, list, fileName, null, ImportSyncPeriod.Once, null, true, clock()))
                .copy(listId = list)
            dao.putSource(source.toEntity())
            finish(source, apply(source, events, removeMissing = false, ctx), null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ImportOutcome(ImportCounts(), readable(e))
        }
    }

    private fun readable(e: Exception): String = Redactor.redact(e.message ?: e.javaClass.simpleName)

    private suspend fun finish(source: ImportSource, counts: ImportCounts, error: String?): ImportOutcome {
        val now = clock()
        val problem = error ?: if (counts.failed > 0) ImportBackoff.partialMessage(counts.failed) else null
        dao.addLog(ImportLogEntity(sourceId = source.id, at = now, added = counts.added + counts.restored, updated = counts.updated, removed = counts.removed, error = problem))
        if (error == null && dao.source(source.id) != null) dao.markSynced(source.id, now)
        return ImportOutcome(counts, problem)
    }

    private suspend fun links(sourceId: String): List<ImportLink> =
        dao.items(sourceId).map { ImportLink.unpack(sourceId, it.externalUid, it.taskId, it.contentHash) }

    private suspend fun save(sourceId: String, event: ImportedEvent, taskId: String, abandoned: Boolean = false) {
        val link = ImportLink(sourceId, event.key, taskId, event.fingerprint, event.startDate, abandoned)
        dao.putItems(listOf(ImportItemEntity(sourceId, event.key, taskId, link.packed, clock())))
    }

    private fun visible(snapshot: DataSnapshot, taskId: String) = snapshot.tasks[taskId] != null && snapshot.occurrencesOfTask(taskId).isNotEmpty()

    suspend fun apply(source: ImportSource, events: List<ImportedEvent>, removeMissing: Boolean, ctx: ImportContext): ImportCounts {
        val links = links(source.id)
        val before = data.snapshot.first()
        val live = links.map { it.taskId }.filter { visible(before, it) }.toSet()
        val plan = ImportPlanner.plan(events, links, removeMissing, live, ctx.today.plusDays(-IcsImport.PAST_DAYS))
        val listId = ensureList(source.name, source.listId)
        if (listId != source.listId) dao.putSource(source.copy(listId = listId).toEntity())
        val byKey = links.associateBy { it.key }
        var added = 0; var updated = 0; var removed = 0; var failed = 0; var restored = 0

        suspend fun create(event: ImportedEvent): String? = try {
            val input = event.toInput(listId, source.name)
            input.weekStart = ctx.weekStart
            input.chinaMakeup = ctx.chinaMakeup
            data.addTask(input, stamp())
        } catch (e: ReadOnlyModeException) {
            throw e
        } catch (e: TaskInputException) { null } catch (e: RecurrenceError) { null }

        for (event in plan.added) {
            val id = create(event)
            if (id != null) { save(source.id, event, id); added++ } else failed++
        }
        for (event in plan.restored) {
            val id = create(event)
            if (id != null) { save(source.id, event, id); restored++ } else failed++
        }
        for (event in plan.updated) {
            val link = byKey[event.key] ?: continue
            applyChange(event, link.taskId, source.name, ctx)
            save(source.id, event, link.taskId)
            updated++
        }
        for (link in plan.removed) {
            abandon(link.taskId, ctx)
            dao.putItems(listOf(ImportItemEntity(source.id, link.key, link.taskId, link.copy(abandoned = true).packed, clock())))
            removed++
        }
        return ImportCounts(added, updated, removed, failed, restored, events.size)
    }

    /** Externally changed: title and remark; for a one-off task also the date and clock (an earlier abandon is undone), plus the place. */
    private suspend fun applyChange(event: ImportedEvent, taskId: String, sourceName: String, ctx: ImportContext) {
        val input = event.toInput("1", sourceName)
        data.updateText(taskId, input.title, input.remark)
        val snapshot = data.snapshot.first()
        val task = snapshot.tasks[taskId]
        if (task != null && !task.isRepeating && event.repeatRule == null) {
            val occurrence = snapshot.occurrencesOfTask(taskId).firstOrNull()
            if (occurrence != null && occurrence.status == OccurrenceStatus.ABANDONED) data.setCompleted(occurrence.id2, false, ctx.today)
            try { data.setSchedule(taskId, event.startDate, maxOf(event.endDate, event.startDate), event.startTime, event.endTime) } catch (e: TaskInputException) { /* keep the old window */ }
        }
        if (event.location.isNotEmpty() || event.latitude != null) {
            try { data.setLocation(taskId, event.location, event.latitude, event.longitude) } catch (e: TaskInputException) { /* keep the old place */ }
        }
    }

    /** Cancelled or deleted externally: open occurrences become abandoned (a repeating task: today and later only, at most 60). */
    private suspend fun abandon(taskId: String, ctx: ImportContext) {
        val snapshot = data.snapshot.first()
        val task = snapshot.tasks[taskId] ?: return
        var count = 0
        for (o in snapshot.occurrencesOfTask(taskId)) {
            if (o.status != OccurrenceStatus.PENDING) continue
            val start = o.startDate
            if (task.isRepeating && start != null && start < ctx.today) continue
            data.abandon(o.id2)
            if (++count >= 60) break
        }
    }

    /** Removes the source and its links; imported tasks stay. The sync log is kept for the statistics. */
    suspend fun remove(sourceId: String) {
        dao.clearItems(sourceId)
        dao.deleteSource(sourceId)
    }

    /** Changes name, period, address or category. When [moveTasks] the tasks created from this source follow the new category. */
    suspend fun update(source: ImportSource, moveTasks: Boolean) {
        val old = dao.source(source.id)?.toCore()
        dao.putSource(source.toEntity())
        if (moveTasks && old != null && old.listId != source.listId) {
            for (item in dao.items(source.id)) data.setList(item.taskId, source.listId)
        }
    }

    suspend fun logs(sourceId: String, limit: Int = 100): List<ImportLogEntity> = dao.logs(sourceId, limit)

    /** 最近连续失败几次、最后一次失败在什么时候（从本机同步日志里数，见 ImportBackoff）。 */
    suspend fun failureState(sourceId: String): ImportFailureState {
        val recent = dao.logs(sourceId, ImportBackoff.PAUSE_AFTER + 12)
        val n = ImportBackoff.consecutiveFailures(recent.map { it.error })
        return ImportFailureState(n, if (n > 0) recent.first().at else null)
    }

    /** 连续失败太多次：停掉这个来源的自动同步（列表里显示「已暂停」，编辑里打开「自动同步」即可恢复，仍可手动同步）。 */
    suspend fun pause(sourceId: String) {
        val s = dao.source(sourceId)?.toCore() ?: return
        if (s.enabled) dao.putSource(s.copy(enabled = false).toEntity())
    }
    suspend fun clearLogs(sourceId: String) = dao.clearLogs(sourceId)
}
