package ai.racore.biandan.data
import ai.racore.biandan.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
private class MemoryStore : SyncStore {
    var applied: Map<RecordKind, List<RawRecord>>? = null
    var meta = mutableMapOf<String, String>()
    override suspend fun apply(batches: Map<RecordKind, List<RawRecord>>, now: Long, meta: Map<String, String>): Map<RecordKind, Int> {
        applied = batches; this.meta.putAll(meta); return batches.mapValues { 0 }
    }
    override suspend fun putMeta(values: Map<String, String>) { meta.putAll(values) }
}
class SyncEngineTest {
    private fun golden(): List<JsonObject> {
        val f = File("../core/src/test/resources/golden.json")
        assertTrue("golden missing: ${f.absolutePath}", f.exists())
        return Json.parseToJsonElement(f.readText()).jsonObject["content_decode"]!!.jsonArray.map { it.jsonObject }
    }
    private fun seeded(): FakeCloudApi {
        val api = FakeCloudApi(pageSize = 2)
        api.seed(RecordKind.FAVORITES, buildJsonObject { put("id3", "7"); put("favoritesName", "工作") })
        golden().forEachIndexed { i, c ->
            api.seed(RecordKind.TASK, buildJsonObject {
                put("id1", "20260101000000$i"); put("id3", "7"); put("taskTitle", "t$i"); put("taskContent", c["raw"]!!.jsonPrimitive.content)
            })
        }
        api.seed(RecordKind.SHOW_TASK, buildJsonObject { put("id1", "202601010000000"); put("id2", "o1"); put("startTime", "2026-01-01") })
        api.seed(RecordKind.TOMATO, buildJsonObject { put("time", "1700000000"); put("date", "2026-01-01") })
        return api
    }
    @Test fun pullsInOrderWithProgressAndMeta() = runBlocking {
        val store = MemoryStore()
        val events = mutableListOf<SyncProgress>()
        val report = SyncEngine(seeded(), store, clock = { 42L }).pull { events += it }
        val fetching = events.filter { it.stage == SyncStage.FETCHING }.map { it.kind }
        assertEquals(listOf(RecordKind.FAVORITES, RecordKind.TASK, RecordKind.SHOW_TASK, RecordKind.TOMATO), fetching)
        assertEquals(SyncStage.DONE, events.last().stage)
        assertEquals(golden().size, report.pulled.getValue(RecordKind.TASK))
        assertEquals("42", store.meta[SyncMeta.LAST_SYNC_AT])
        assertEquals(golden().size.toString(), store.meta[SyncMeta.count(RecordKind.TASK)])
    }
    @Test fun failedPullAppliesNothingAndRecordsRedactedError() = runBlocking {
        val api = seeded()
        val store = MemoryStore()
        // second kind fails: fail on the 2nd call
        val failing = object : CloudApi by api {
            var n = 0
            override fun listPage(kind: RecordKind, cursor: String?, pageSize: Int): CloudPage {
                if (kind == RecordKind.TASK) throw CloudException("boom Authorization: Bearer abc.def.ghi", 503)
                return api.listPage(kind, cursor, pageSize)
            }
        }
        try { SyncEngine(failing, store).pull(); fail("expected failure") } catch (e: CloudException) { assertEquals(503, e.status) }
        assertNull(store.applied)
        val err = store.meta[SyncMeta.LAST_ERROR]!!
        assertFalse(err, err.contains("abc.def.ghi"))
    }
    @Test fun cancellationInterruptsAndAppliesNothing() = runBlocking {
        val store = MemoryStore()
        val entered = CountDownLatch(1)
        val blocking = object : CloudApi by FakeCloudApi() {
            override fun listPage(kind: RecordKind, cursor: String?, pageSize: Int): CloudPage {
                entered.countDown()
                Thread.sleep(10_000)
                return CloudPage(emptyList(), null)
            }
        }
        val job = async(Dispatchers.Default) { SyncEngine(blocking, store).pull() }
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        withTimeout(5_000) { job.cancelAndJoin() }
        assertTrue(job.isCancelled)
        assertNull(store.applied)
    }
    /** Golden content_decode fixtures travel FakeCloudApi -> entities -> RawRecord unchanged and still decode. */
    @Test fun goldenContentSurvivesMapping() = runBlocking {
        val store = MemoryStore()
        SyncEngine(seeded(), store).pull()
        val records = store.applied!!.getValue(RecordKind.TASK)
        val cases = golden()
        assertEquals(cases.size, records.size)
        for ((c, r) in cases.zip(records)) {
            val entity = r.toTask(1L)
            assertEquals("Task", r.kind.wire)
            val back = entity.toRaw()
            val raw = c["raw"]!!.jsonPrimitive.content
            assertEquals(raw, back.attributes!!["taskContent"]!!.jsonPrimitive.content)
            val d = TaskContent.decode(raw)
            assertEquals(raw, c["remark"]!!.jsonPrimitive.content, d.remark)
            assertEquals(r.attributes!!["id1"]!!.jsonPrimitive.content, entity.id1)
            assertEquals("7", entity.id3)
            assertEquals(r.version, entity.version)
        }
    }
}
