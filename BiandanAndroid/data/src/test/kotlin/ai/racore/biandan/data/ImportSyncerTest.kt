package ai.racore.biandan.data

import ai.racore.biandan.core.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

/** In-memory ImportDao (the Room one is exercised on a device). */
private class MemoryImportDao : ImportDao {
    val sources = LinkedHashMap<String, ImportSourceEntity>()
    val items = LinkedHashMap<Pair<String, String>, ImportItemEntity>()
    val logRows = ArrayList<ImportLogEntity>()
    override fun sources(): Flow<List<ImportSourceEntity>> = MutableStateFlow(sources.values.toList())
    override suspend fun sourceList() = sources.values.toList()
    override suspend fun source(id: String) = sources[id]
    override suspend fun putSource(item: ImportSourceEntity) { sources[item.id] = item }
    override suspend fun markSynced(id: String, at: Long) { sources[id]?.let { sources[id] = it.copy(lastSyncAt = at) } }
    override suspend fun deleteSource(id: String) { sources.remove(id) }
    override suspend fun items(sourceId: String) = items.values.filter { it.sourceId == sourceId }
    override suspend fun item(sourceId: String, uid: String) = items[sourceId to uid]
    override suspend fun itemCount(sourceId: String) = items(sourceId).size
    override suspend fun putItems(items: List<ImportItemEntity>) { items.forEach { this.items[it.sourceId to it.externalUid] = it } }
    override suspend fun deleteItems(sourceId: String, uids: List<String>) { uids.forEach { items.remove(sourceId to it) } }
    override suspend fun clearItems(sourceId: String) { items.keys.removeAll { it.first == sourceId } }
    override suspend fun addLog(item: ImportLogEntity) { logRows += item.copy(id = logRows.size + 1L) }
    override suspend fun logs(sourceId: String, limit: Int) = logRows.filter { it.sourceId == sourceId }.reversed().take(limit)
    override suspend fun clearLogs(sourceId: String) { logRows.removeAll { it.sourceId == sourceId } }
}

/** A tiny in-memory DataSource: real TaskPlanner output, so the snapshot behaves like the Room one. */
private class MemoryData : DataSource {
    val lists = ArrayList<RawRecord>()
    val tasks = ArrayList<RawRecord>()
    val occ = ArrayList<RawRecord>()
    val calls = ArrayList<String>()
    private val state = MutableStateFlow(0)
    override val snapshot: Flow<DataSnapshot> = state.map { DataSnapshot(lists, tasks, occ, emptyList()) }
    private fun bump() { state.value++ }
    private fun patch(list: ArrayList<RawRecord>, match: (RawRecord) -> Boolean, changes: Map<String, kotlinx.serialization.json.JsonElement>) {
        val i = list.indexOfFirst(match)
        if (i >= 0) list[i] = RawRecord(list[i].kind, list[i].cloudId, list[i].version, JsonObject((list[i].attributes ?: JsonObject(emptyMap())) + changes))
        bump()
    }
    override suspend fun addTask(input: CreateTaskInput, nowMillis: Long): String {
        val id = BusinessId.generate(nowMillis)
        val plan = TaskPlanner.plan(input, id, input.listId.toLong())
        tasks += RawRecord(RecordKind.TASK, "t$id", 1, plan.task)
        plan.occurrences.forEach { occ += RawRecord(RecordKind.SHOW_TASK, "o" + (it.identifier("id2") ?: ""), 1, it) }
        calls += "addTask"; bump()
        return id
    }
    override suspend fun createList(name: String, colorIndex: Int, nowMillis: Long): String {
        val id = BusinessId.generate(nowMillis)
        lists += RawRecord(RecordKind.FAVORITES, "l$id", 1, JsonObject(mapOf("id3" to JsonPrimitive(id.toLong()), "favoritesName" to JsonPrimitive(name), "favoritesColor" to JsonPrimitive(0))))
        calls += "createList"; bump()
        return id
    }
    override suspend fun abandon(occurrenceId: String) { calls += "abandon"; patch(occ, { it.businessId == occurrenceId }, mapOf("isFinish" to JsonPrimitive(0), "completedCount" to JsonPrimitive(-1))) }
    override suspend fun updateText(taskId: String, title: String, remark: String) { calls += "updateText:$title"; patch(tasks, { it.businessId == taskId }, mapOf("taskTitle" to JsonPrimitive(title))) }
    override suspend fun setSchedule(taskId: String, start: LocalDate, end: LocalDate, startTime: LocalTime?, endTime: LocalTime?) { calls += "setSchedule:${start.iso}" }
    override suspend fun setCompleted(occurrenceId: String, completed: Boolean, today: LocalDate) { calls += "setCompleted:$completed" }
    override suspend fun setList(taskId: String, listId: String) { calls += "setList:$listId" }
    override suspend fun setLocation(taskId: String, name: String?, latitude: Double?, longitude: Double?) { calls += "setLocation" }
    override suspend fun deleteTask(taskId: String, scope: DeleteScope?, occurrenceId: String?, fromDate: LocalDate?, nowMillis: Long) {
        tasks.removeAll { it.businessId == taskId }; occ.removeAll { it.attributes?.identifier("id1") == taskId }; bump()
    }
    override suspend fun addProgress(occurrenceId: String, today: LocalDate) = Unit
    override suspend fun setQuadrant(taskId: String, important: Boolean, urgent: Boolean) = Unit
    override suspend fun setCollected(taskId: String, collected: Boolean) = Unit
    override suspend fun reschedule(taskId: String, date: LocalDate) = Unit
    override suspend fun addFocus(input: FocusInput, today: LocalDate, endTime: String) = Unit
    override suspend fun setSubtasks(taskId: String, titles: List<String>) = Unit
    override suspend fun setReminder(taskId: String, date: LocalDate?, clock: String?) = Unit
    override suspend fun rescheduleOccurrence(occurrenceId: String, date: LocalDate) = Unit
    override suspend fun clearSchedule(taskId: String) = Unit
    override suspend fun setRepeat(taskId: String, rule: RepeatRule?, endDate: LocalDate?, weekStart: Int, chinaMakeup: Boolean, today: LocalDate, nowMillis: Long) = Unit
}

private class FakeFeed : ImportFeed {
    var events: List<ImportedEvent> = emptyList()
    var failure: String? = null
    override suspend fun fetch(source: ImportSource, today: LocalDate): List<ImportedEvent> {
        failure?.let { throw ImportFailure(it) }
        return events
    }
}

class ImportSyncerTest {
    private val today = LocalDate.of(2026, 3, 10)!!
    private val ctx = ImportContext(today, 0, false)
    private fun ev(key: String, title: String = key, day: Int = 12) =
        ImportedEvent(key, title, "", "", null, null, LocalDate.of(2026, 3, day)!!, LocalDate.of(2026, 3, day)!!, LocalTime.of(9, 0), LocalTime.of(10, 0))

    private class Rig(val demo: MemoryData = MemoryData(), val real: MemoryData = MemoryData(), useReal: Boolean = false, writesOn: Boolean = false) {
        val dao = MemoryImportDao()
        val feed = FakeFeed()
        var now = 1_700_000_000_000L
        val data: DataSource = SwitchingDataSource(demo, real, MutableStateFlow(useReal), object : WriteSwitch { override suspend fun isOn() = writesOn })
        val syncer = ImportSyncer(dao, data, feed) { now }
        suspend fun add(period: ImportSyncPeriod = ImportSyncPeriod.Every(30)) =
            syncer.addSource(ImportKind.URL, "工作日历", "https://example.test/a.ics", null, period, ImportContext(LocalDate.of(2026, 3, 10)!!, 0, false))
    }

    @Test fun firstSyncCreatesLocalTasksAndLinksThem() = runBlocking {
        val r = Rig()
        r.feed.events = listOf(ev("a"), ev("b"), ev("c"))
        val s = r.add()
        val out = r.syncer.sync(s.id, ctx)
        assertNull(out.error)
        assertEquals(3, out.counts.added)
        assertEquals(3, r.demo.tasks.size)
        assertEquals(3, r.demo.tasks.mapNotNull { it.businessId }.toSet().size) // same clock millisecond, still distinct ids
        assertEquals(1, r.demo.lists.size); assertEquals("工作日历", r.demo.lists.single().attributes!!.string("favoritesName"))
        assertEquals(3, r.dao.items(s.id).size)
        assertNotNull(r.dao.source(s.id)!!.lastSyncAt)
        val log = r.dao.logs(s.id, 10).single()
        assertEquals(3, log.added); assertNull(log.error)
    }

    @Test fun secondSyncOfTheSameFeedChangesNothing() = runBlocking {
        val r = Rig(); r.feed.events = listOf(ev("a"), ev("b"))
        val s = r.add(); r.syncer.sync(s.id, ctx)
        val again = r.syncer.sync(s.id, ctx)
        assertFalse(again.counts.hasChanges)
        assertEquals(2, r.demo.tasks.size); assertEquals(2, r.demo.occ.size)
    }

    @Test fun externalChangeUpdatesTitleAndSchedule() = runBlocking {
        val r = Rig(); r.feed.events = listOf(ev("a", "旧标题", day = 12))
        val s = r.add(); r.syncer.sync(s.id, ctx)
        r.feed.events = listOf(ev("a", "新标题", day = 13))
        val out = r.syncer.sync(s.id, ctx)
        assertEquals(1, out.counts.updated)
        assertTrue("updateText:新标题" in r.demo.calls)
        assertTrue("setSchedule:2026-03-13" in r.demo.calls)
        assertEquals(1, r.demo.tasks.size)
    }

    @Test fun eventsRemovedExternallyAreAbandonedOnce() = runBlocking {
        val r = Rig(); r.feed.events = listOf(ev("a"), ev("b"))
        val s = r.add(); r.syncer.sync(s.id, ctx)
        r.feed.events = listOf(ev("a"))
        assertEquals(1, r.syncer.sync(s.id, ctx).counts.removed)
        assertEquals(1, r.demo.calls.count { it == "abandon" })
        assertEquals(0, r.syncer.sync(s.id, ctx).counts.removed)
        assertEquals(1, r.demo.calls.count { it == "abandon" })
    }

    @Test fun anEmptyFetchNeverAbandonsEverything() = runBlocking {
        val r = Rig(); r.feed.events = listOf(ev("a"))
        val s = r.add(); r.syncer.sync(s.id, ctx)
        r.feed.events = emptyList()
        assertEquals(0, r.syncer.sync(s.id, ctx).counts.removed)
        assertEquals(0, r.demo.calls.count { it == "abandon" })
    }

    @Test fun aTaskDeletedLocallyIsCreatedAgain() = runBlocking {
        val r = Rig(); r.feed.events = listOf(ev("a"))
        val s = r.add(); r.syncer.sync(s.id, ctx)
        r.demo.deleteTask(r.demo.tasks.single().businessId!!, null, null, null, 0)
        val out = r.syncer.sync(s.id, ctx)
        assertEquals(1, out.counts.restored)
        assertEquals(1, r.demo.tasks.size)
    }

    @Test fun feedFailureIsLoggedAndKeepsTheLastSyncTime() = runBlocking {
        val r = Rig(); r.feed.events = listOf(ev("a"))
        val s = r.add(); r.syncer.sync(s.id, ctx)
        val before = r.dao.source(s.id)!!.lastSyncAt
        r.now += 3_600_000
        r.feed.failure = "网络错误：连不上服务器"
        val out = r.syncer.sync(s.id, ctx)
        assertEquals("网络错误：连不上服务器", out.error)
        assertEquals(before, r.dao.source(s.id)!!.lastSyncAt)
        assertEquals("网络错误：连不上服务器", r.dao.logs(s.id, 1).single().error)
        assertEquals(1, r.demo.tasks.size)
    }

    @Test fun realMirrorWithCloudWritesOffIsRefusedWithoutAnyWrite() = runBlocking {
        val r = Rig(useReal = true, writesOn = false)
        r.feed.events = listOf(ev("a"), ev("b"))
        // Sources are plain local metadata; the category is only resolved (and created) on the first write.
        val s = ImportSource("s1", ImportKind.URL, "工作日历", "", "https://example.test/a.ics", null, ImportSyncPeriod.Every(30), null, true, 1)
        r.dao.putSource(s.toEntity())
        val out = r.syncer.sync(s.id, ctx)
        assertEquals("只读模式，未修改任何数据", out.error)
        assertTrue(r.real.calls.isEmpty()); assertTrue(r.demo.calls.isEmpty())
        assertEquals(0, r.dao.items(s.id).size)
        assertNull(r.dao.source(s.id)!!.lastSyncAt)
        assertEquals("只读模式，未修改任何数据", r.dao.logs(s.id, 1).single().error)
    }

    @Test fun realMirrorWithTheSwitchOnWritesToTheRealSource() = runBlocking {
        val r = Rig(useReal = true, writesOn = true); r.feed.events = listOf(ev("a"))
        val s = r.add(); r.syncer.sync(s.id, ctx)
        assertEquals(1, r.real.tasks.size); assertTrue(r.demo.tasks.isEmpty())
    }

    @Test fun fileImportIsOneShotAndReimportingDoesNotDuplicate() = runBlocking {
        val r = Rig()
        val first = r.syncer.importFile("课表", "kebiao.ics", listOf(ev("a"), ev("b")), ctx)
        assertEquals(2, first.counts.added)
        val second = r.syncer.importFile("课表", "kebiao.ics", listOf(ev("a"), ev("b"), ev("c")), ctx)
        assertEquals(1, second.counts.added)
        assertEquals(3, r.demo.tasks.size)
        assertEquals(1, r.dao.sources.size)
        assertEquals(ImportKind.FILE.wire, r.dao.sources.values.single().kind)
        assertEquals(ImportSyncPeriod.Once, r.dao.sources.values.single().toCore().period)
    }

    @Test fun removingASourceKeepsImportedTasksAndDropsLinks() = runBlocking {
        val r = Rig(); r.feed.events = listOf(ev("a"))
        val s = r.add(); r.syncer.sync(s.id, ctx)
        r.syncer.remove(s.id)
        assertTrue(r.dao.sources.isEmpty()); assertEquals(0, r.dao.items.size)
        assertEquals(1, r.demo.tasks.size)
    }

    @Test fun movingCategoryMovesLinkedTasks() = runBlocking {
        val r = Rig(); r.feed.events = listOf(ev("a"), ev("b"))
        val s = r.add(); r.syncer.sync(s.id, ctx)
        r.syncer.update(s.copy(listId = "42"), moveTasks = true)
        assertEquals(2, r.demo.calls.count { it == "setList:42" })
    }

    @Test fun entityMappingKeepsThePeriodCode() {
        val s = ImportSource("i", ImportKind.CALDAV, "n", "1", "https://x/cal", "me", ImportSyncPeriod.Once, 5L, true, 1L)
        val e = s.toEntity()
        assertEquals(-1, e.syncIntervalMinutes)
        assertEquals(s, e.toCore())
        assertNull(e.copy(syncIntervalMinutes = -9).toCore().period)
    }
}

