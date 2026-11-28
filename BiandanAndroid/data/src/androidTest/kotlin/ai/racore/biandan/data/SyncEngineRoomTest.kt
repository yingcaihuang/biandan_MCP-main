package ai.racore.biandan.data
import ai.racore.biandan.core.*
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
/** Real Room (in memory) with FakeCloudApi: no network involved. */
class SyncEngineRoomTest {
    private lateinit var db: AppDatabase
    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
    }
    @After fun close() { db.close() }
    private fun task(i: Int) = buildJsonObject { put("id1", "100$i"); put("id3", "1"); put("taskTitle", "t$i") }
    private fun api(n: Int): FakeCloudApi = FakeCloudApi(pageSize = 2).also { a ->
        a.seed(RecordKind.FAVORITES, buildJsonObject { put("id3", "1"); put("favoritesName", "未分类") })
        repeat(n) { a.seed(RecordKind.TASK, task(it)) }
        a.seed(RecordKind.TOMATO, buildJsonObject { put("time", "1700000000"); put("date", "2026-01-01") })
    }
    @Test fun pullFillsTablesAndMeta() = runBlocking {
        val report = SyncEngine(api(5), RoomSyncStore(db), clock = { 1000L }).pull()
        assertEquals(5, db.tasks().count()); assertEquals(1, db.favorites().count()); assertEquals(1, db.tomatoes().count()); assertEquals(0, db.showTasks().count())
        assertEquals(5, report.pulled.getValue(RecordKind.TASK))
        assertEquals("1000", db.syncMeta().get(SyncMeta.LAST_SYNC_AT))
        assertEquals("5", db.syncMeta().get(SyncMeta.count(RecordKind.TASK)))
        assertEquals(1000L, db.tasks().list().first().syncedAt)
    }
    @Test fun secondPullDeletesRowsMissingFromCloudAndKeepsCreatedTime() = runBlocking {
        SyncEngine(api(4), RoomSyncStore(db), clock = { 1L }).pull() // tasks fake-2..fake-5
        // cloud now has only fake-2 and fake-3 as tasks and no tomato
        val smaller = FakeCloudApi().also {
            it.seed(RecordKind.FAVORITES, buildJsonObject { put("id3", "1"); put("favoritesName", "未分类") })
            repeat(2) { i -> it.seed(RecordKind.TASK, task(i)) }
        }
        val report = SyncEngine(smaller, RoomSyncStore(db), clock = { 2L }).pull()
        assertEquals(listOf("fake-2", "fake-3"), db.tasks().list().map { it.cloudId }.sorted())
        assertEquals(2, report.deleted.getValue(RecordKind.TASK))
        assertEquals(1, report.deleted.getValue(RecordKind.TOMATO))
        assertEquals(0, db.tomatoes().count())
        assertEquals(1L, db.tasks().byCloudId("fake-2")!!.createdTime)
        assertEquals(2L, db.tasks().byCloudId("fake-2")!!.syncedAt)
        assertEquals("2", db.syncMeta().get(SyncMeta.deleted(RecordKind.TASK)))
    }
    @Test fun failedPullLeavesTablesUnchanged() = runBlocking {
        SyncEngine(api(3), RoomSyncStore(db), clock = { 1L }).pull()
        val before = db.tasks().list().sortedBy { it.cloudId }
        val good = api(6)
        val failing = object : CloudApi by good {
            override fun listPage(kind: RecordKind, cursor: String?, pageSize: Int): CloudPage {
                if (kind == RecordKind.TOMATO) throw CloudException("503", 503)
                return good.listPage(kind, cursor, pageSize)
            }
        }
        try { SyncEngine(failing, RoomSyncStore(db), clock = { 2L }).pull(); fail("expected failure") } catch (e: CloudException) { assertEquals(503, e.status) }
        assertEquals(before, db.tasks().list().sortedBy { it.cloudId })
        assertEquals("1", db.syncMeta().get(SyncMeta.LAST_SYNC_AT))
        assertNotNull(db.syncMeta().get(SyncMeta.LAST_ERROR))
    }
    @Test fun applyRollsBackWhenTransactionFails() = runBlocking {
        SyncEngine(api(3), RoomSyncStore(db), clock = { 1L }).pull()
        val before = db.tasks().list().sortedBy { it.cloudId }
        // a record without an id cannot be stored as primary key text? force failure with a null-unsafe batch via a throwing list
        val bad = object : AbstractList<RawRecord>() {
            override val size = 2
            override fun get(index: Int): RawRecord = if (index == 0) RawRecord(RecordKind.TASK, "zzz", 1, task(1)) else throw IllegalStateException("mid-apply failure")
        }
        try { RoomSyncStore(db).apply(mapOf(RecordKind.TASK to bad), 5L, emptyMap()); fail() } catch (_: IllegalStateException) {}
        assertEquals(before, db.tasks().list().sortedBy { it.cloudId })
    }
    @Test fun outboxStoreRoundTrip() = runBlocking {
        db.outbox().add(OutboxPayload.create(RecordKind.TASK, "t1", task(1), 1L))
        val e = db.outbox().pending().single()
        db.outbox().markFailed(e.id, "boom")
        assertEquals(1, db.outbox().pending().single().attempts)
        assertEquals("boom", db.outbox().pending().single().lastError)
        assertNull(db.outbox().pending().single().baseVersion)
        db.outbox().delete(e.id)
        assertEquals(0, db.outbox().count())
    }
}
