package ai.racore.biandan.data

import ai.racore.biandan.core.*
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** In-memory Room, synthetic data, no network. Verifies local effects and the outbox rows each new write leaves behind. */
class RoomDataSourceWritesTest {
    private lateinit var db: AppDatabase
    private lateinit var ds: RoomDataSource
    private val d = LocalDate.of(2026, 3, 2)!!

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        ds = RoomDataSource(db)
    }
    @After fun close() { db.close() }

    private fun task(id1: String, loop: Int = 1) = RawRecord(RecordKind.TASK, "c$id1", 4, buildJsonObject {
        put("id1", id1); put("id3", "1"); put("taskTitle", "demo $id1"); put("taskContent", ""); put("isLoop", loop)
        put("startTime", "2026-03-01"); put("endTime", "2026-03-03"); put("unitTimeNumber", 1); put("isRemind", 2); put("isFinish", 0)
    })
    private fun occ(id1: String, id2: String, date: String, finish: Int = 0) = RawRecord(RecordKind.SHOW_TASK, "c$id2", 5, buildJsonObject {
        put("id1", id1); put("id2", id2); put("startTime", date); put("endTime", date); put("validStartTime", "09:00:00")
        put("completedCount", 0); put("isFinish", finish)
    })
    private suspend fun seedSeries() = ds.seed(listOf(task("100"), occ("100", "o1", "2026-03-01", 1), occ("100", "o2", "2026-03-02"), occ("100", "o3", "2026-03-03")), 1L)

    @Test fun createListWritesLocalRecordAndAnOutboxCreate() = runBlocking {
        ds.seed(listOf(RawRecord(RecordKind.FAVORITES, "f1", 1, buildJsonObject { put("id3", "5"); put("favoritesName", "x"); put("favoritesColor", 203) })), 1L)
        val id = ds.createList("  工作 ", 4, 1_700_000_000_000L)
        assertTrue(BusinessId.isValid(id))
        val rec = db.favorites().list().first { it.favoritesName == "工作" }
        assertEquals(id, rec.id3); assertEquals(304, rec.toRaw().attributes!!.int("favoritesColor"))
        val box = db.outbox().pending().single()
        assertEquals("favorites", box.kind); assertEquals(OutboxPayload.CREATE, box.op)
        try { ds.createList("  ", 1, 1L); fail() } catch (_: TaskInputException) {}
        assertEquals(1, db.outbox().count())
    }

    @Test fun setSubtasksAndReminderPatchTheTaskAndQueueUpdates() = runBlocking {
        ds.seed(listOf(task("100"), occ("100", "o2", "2026-03-02")), 1L) // no progress yet, so the goal mode may change
        ds.setSubtasks("100", listOf("a", "b"))
        ds.setReminder("100", d, "08:30:00")
        val def = TaskDef(db.tasks().byId1("100")!!.toRaw())
        assertEquals(listOf("a", "b"), def.content.subtasks); assertEquals(TaskGoal.forSubtaskCount(2).raw, def.unitTimeNumber)
        assertEquals(3, def.isRemind); assertEquals("08:30:00", def.remindTime)
        val rows = db.outbox().pending()
        assertEquals(2, rows.size); assertTrue(rows.all { it.op == OutboxPayload.UPDATE && it.cloudId == "c100" && it.baseVersion == 4 })
        ds.setReminder("100", null, null)
        assertEquals(2, TaskDef(db.tasks().byId1("100")!!.toRaw()).isRemind)
    }

    @Test fun subtaskModeSwitchIsRefusedOnceThereIsProgress() = runBlocking {
        seedSeries() // o1 is finished
        try { ds.setSubtasks("100", listOf("a")); fail() } catch (_: TaskInputException) {}
        assertEquals(0, db.outbox().count())
    }

    @Test fun deleteSeriesQueuesADeleteForEveryRecord() = runBlocking {
        seedSeries()
        ds.deleteTask("100", DeleteScope.SERIES, null, null, 5L)
        assertEquals(0, db.tasks().count()); assertEquals(0, db.showTasks().count())
        val rows = db.outbox().pending()
        assertEquals(4, rows.size); assertTrue(rows.all { it.op == OutboxPayload.DELETE })
        assertEquals(setOf("c100", "co1", "co2", "co3"), rows.map { it.cloudId }.toSet())
        assertEquals(setOf(4, 5), rows.mapNotNull { it.baseVersion }.toSet())
    }

    @Test fun deleteSingleOccurrenceKeepsTheTaskAndUpdatesItsSummary() = runBlocking {
        seedSeries()
        ds.deleteTask("100", DeleteScope.OCCURRENCE, "o2", null, 5L)
        assertEquals(2, db.showTasks().count()); assertEquals(1, db.tasks().count())
        assertEquals(listOf("delete"), db.outbox().pending().map { it.op })
        // o3 is still pending, so the task stays unfinished
        assertEquals(0, TaskDef(db.tasks().byId1("100")!!.toRaw()).isFinish)
        ds.deleteTask("100", DeleteScope.OCCURRENCE, "o3", null, 6L)
        assertEquals(1, TaskDef(db.tasks().byId1("100")!!.toRaw()).isFinish) // only the finished o1 is left
        assertTrue(db.outbox().pending().any { it.op == OutboxPayload.UPDATE && it.cloudId == "c100" })
    }

    @Test fun deleteFutureFromDateRemovesOnlyPendingOnOrAfterIt() = runBlocking {
        seedSeries()
        ds.deleteTask("100", DeleteScope.FUTURE_PENDING, null, d, 5L)
        assertEquals(listOf("o1"), db.showTasks().list().map { it.id2 })
        assertEquals(2, db.outbox().pending().count { it.op == OutboxPayload.DELETE })
    }

    @Test fun repeatingDeleteWithoutScopeIsRejectedAndChangesNothing() = runBlocking {
        seedSeries()
        try { ds.deleteTask("100", null, null, null, 5L); fail() } catch (_: TaskInputException) {}
        assertEquals(3, db.showTasks().count()); assertEquals(0, db.outbox().count())
    }

    @Test fun deletingALocalOnlyTaskCancelsItsQueuedCreateAndSendsNothing() = runBlocking {
        ds.addTask(CreateTaskInput(title = "demo", startDate = d), 1_700_000_000_000L)
        assertEquals(2, db.outbox().count()) // task create + its occurrence create
        val id1 = db.tasks().list().single().id1
        ds.deleteTask(id1, null, null, null, 1_700_000_001_000L)
        assertEquals(0, db.tasks().count()); assertEquals(0, db.showTasks().count()); assertEquals(0, db.outbox().count())
    }

    @Test fun realMirrorWithWritesOffKeepsTheOutboxEmpty() = runBlocking {
        seedSeries()
        val on = false
        val guarded = SwitchingDataSource(ds, ds, MutableStateFlow(true), object : WriteSwitch { override suspend fun isOn() = on })
        try { guarded.deleteTask("100", DeleteScope.SERIES, null, null, 5L); fail() } catch (_: ReadOnlyModeException) {}
        try { guarded.createList("x", 1, 5L); fail() } catch (_: ReadOnlyModeException) {}
        try { guarded.setSubtasks("100", listOf("a")); fail() } catch (_: ReadOnlyModeException) {}
        try { guarded.setReminder("100", d, "08:00:00"); fail() } catch (_: ReadOnlyModeException) {}
        assertEquals(0, db.outbox().count()); assertEquals(3, db.showTasks().count())
    }

    @Test fun importTablesStoreSourcesItemsAndLogs() = runBlocking {
        val dao = db.imports()
        dao.putSource(ImportSourceEntity("s1", "ics", "demo", "https://example.invalid/a.ics", null, "1", 0, null, true, 1L))
        dao.putItems(listOf(ImportItemEntity("s1", "uid-1", "100", "h", 1L), ImportItemEntity("s1", "uid-2", "101", null, 1L)))
        dao.addLog(ImportLogEntity(sourceId = "s1", at = 2L, added = 2, updated = 0, removed = 0, error = null))
        assertEquals(0, dao.source("s1")!!.syncIntervalMinutes)
        assertEquals(2, dao.itemCount("s1")); assertEquals("100", dao.item("s1", "uid-1")!!.taskId)
        dao.deleteItems("s1", listOf("uid-1")); assertEquals(1, dao.itemCount("s1"))
        assertEquals(1, dao.logs("s1", 10).size)
        dao.markSynced("s1", 9L); assertEquals(9L, dao.source("s1")!!.lastSyncAt)
        dao.deleteSource("s1"); assertNull(dao.source("s1"))
    }
    @Test fun addRepeatingTaskMatchesCoreExpansionAndQueuesCreates() = runBlocking {
        val rule = RepeatRule(LoopSet.DAILY)
        val input = CreateTaskInput(title = "demo", startDate = d, endDate = d.plusDays(4), repeatRule = rule)
        val expected = TaskPlanner.plan(input, "1000000000000", 1).occurrences.mapNotNull { it.string("startTime") }.sorted()
        ds.addTask(input, 1_700_000_000_000L)
        assertEquals(5, expected.size)
        assertEquals(expected, db.showTasks().list().mapNotNull { it.startTime }.sorted())
        val rows = db.outbox().pending()
        assertEquals(1 + 5, rows.size); assertEquals("Task", rows.first().kind); assertTrue(rows.all { it.op == OutboxPayload.CREATE })
    }
    @Test fun setRepeatReplansOpenOccurrencesAndKeepsFinishedOnes() = runBlocking {
        seedSeries() // o1 finished (03-01), o2 03-02, o3 03-03; task 03-01..03-03
        ds.setRepeat("100", RepeatRule(LoopSet.DAILY), d.plusDays(4), 0, false, d, 5L)
        val days = db.showTasks().list().mapNotNull { it.startTime }.sorted()
        assertEquals(listOf("2026-03-01", "2026-03-02", "2026-03-03", "2026-03-04", "2026-03-05", "2026-03-06"), days)
        assertEquals(1, db.outbox().pending().count { it.kind == "Task" && it.op == OutboxPayload.UPDATE })
        assertEquals(3, db.outbox().pending().count { it.kind == "showTask" && it.op == OutboxPayload.CREATE })
    }
    @Test fun setRepeatNullKeepsOneOpenOccurrence() = runBlocking {
        seedSeries()
        ds.setRepeat("100", null, null, 0, false, d, 5L)
        assertEquals(listOf("o1", "o2"), db.showTasks().list().map { it.id2 }.sorted())
        assertEquals(0, TaskDef(db.tasks().byId1("100")!!.toRaw()).isLoop)
    }
    @Test fun rescheduleOccurrenceMovesOnlyThatOne() = runBlocking {
        seedSeries()
        ds.rescheduleOccurrence("o2", LocalDate.of(2026, 3, 9)!!)
        assertEquals("2026-03-09", db.showTasks().byId2("o2")!!.startTime); assertEquals("2026-03-03", db.showTasks().byId2("o3")!!.startTime)
        assertEquals(listOf("showTask"), db.outbox().pending().map { it.kind })
    }
    @Test fun clearScheduleMakesTheTaskUndatedAndRejectsRepeats() = runBlocking {
        ds.seed(listOf(task("200", loop = 0), occ("200", "p1", "2026-03-02")), 1L)
        ds.clearSchedule("200")
        val def = TaskDef(db.tasks().byId1("200")!!.toRaw())
        assertTrue(def.undated); assertEquals(LocalDate.undatedStart.iso, def.startTime)
        seedSeries()
        try { ds.clearSchedule("100"); fail() } catch (_: TaskInputException) {}
    }
    @Test fun setLocationValidatesAndPatches() = runBlocking {
        ds.seed(listOf(task("300", loop = 0)), 1L)
        ds.setLocation("300", "公司", 31.2, 121.5)
        assertEquals("公司", db.tasks().byId1("300")!!.toRaw().attributes!!.string("location"))
        try { ds.setLocation("300", "x", 99.0, 0.0); fail() } catch (_: TaskInputException) {}
        ds.setLocation("300", null, null, null)
        assertEquals("", db.tasks().byId1("300")!!.toRaw().attributes!!.string("location"))
    }
    @Test fun addTaskReturnsItsIdAndAcceptsAListCreatedInTheApp() = runBlocking {
        val list = ds.createList("导入", 2, 1_700_000_000_000L) // 16-digit id, beyond Int
        val input = CreateTaskInput(title = "x", listId = list); input.startDate = d
        val id = ds.addTask(input, 1_700_000_000_500L)
        assertEquals(id, db.tasks().byId1(id)!!.id1)
        assertEquals(list, db.tasks().byId1(id)!!.id3)
        assertEquals(1, db.showTasks().byTask(id).size)
    }
    @Test fun setScheduleMovesTaskAndOccurrenceWithClockTimes() = runBlocking {
        ds.seed(listOf(task("400", loop = 0), occ("400", "q1", "2026-03-02")), 1L)
        ds.setSchedule("400", LocalDate.of(2026, 3, 5)!!, LocalDate.of(2026, 3, 5)!!, LocalTime.of(14, 0), LocalTime.of(15, 30))
        val o = db.showTasks().byId2("q1")!!.toRaw().attributes!!
        assertEquals("2026-03-05", o.string("startTime")); assertEquals("14:00:00", o.string("validStartTime")); assertEquals("15:30:00", o.string("validEndTime"))
        assertEquals("2026-03-05", TaskDef(db.tasks().byId1("400")!!.toRaw()).startTime)
        assertEquals(2, db.outbox().count())
    }
}
