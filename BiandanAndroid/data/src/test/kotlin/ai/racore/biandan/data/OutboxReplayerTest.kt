package ai.racore.biandan.data
import ai.racore.biandan.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
private class MemoryOutbox(entries: List<OutboxEntity>) : OutboxStore {
    val queue = entries.mapIndexed { i, e -> e.copy(id = i + 1L) }.toMutableList()
    val mirror = LinkedHashMap<String, RawRecord>()
    override suspend fun pending() = queue.toList()
    override suspend fun remove(id: Long) { queue.removeAll { it.id == id } }
    override suspend fun markFailed(id: Long, error: String) {
        val i = queue.indexOfFirst { it.id == id }
        queue[i] = queue[i].copy(attempts = queue[i].attempts + 1, lastError = error)
    }
    override suspend fun applyRecord(record: RawRecord, replacingLocalId: String?) {
        replacingLocalId?.let { mirror.remove(it) }; mirror[record.cloudId] = record
    }
    override suspend fun removeRecord(kind: RecordKind, cloudId: String) { mirror.remove(cloudId) }
}
private class Flag(var on: Boolean) : WriteSwitch { override suspend fun isOn() = on }
class OutboxReplayerTest {
    private val now = 1L
    private fun task(title: String, extra: String = "") = buildJsonObject { put("id1", "100"); put("taskTitle", title); put("note", extra) }
    private fun updateEntry(rec: RawRecord, change: String, version: Int? = rec.version) = OutboxPayload.update(
        RecordKind.TASK, rec.cloudId, version, rec.attributes.toString(), mapOf("taskTitle" to JsonPrimitive(change)), now,
    )
    private fun title(r: RawRecord?) = r!!.attributes!!["taskTitle"]!!.jsonPrimitive.content
    @Test fun writesOffSendsNothing() = runBlocking {
        val api = FakeCloudApi(); val rec = api.seed(RecordKind.TASK, task("a"))
        val box = MemoryOutbox(listOf(updateEntry(rec, "b")))
        val before = api.calls
        val report = OutboxReplayer(api, box, Flag(false)).replay()
        assertTrue(report.writesDisabled)
        assertEquals(before, api.calls)
        assertEquals(1, box.queue.size)
    }
    @Test fun plainUpdateIsSentAndMirrored() = runBlocking {
        val api = FakeCloudApi(); val rec = api.seed(RecordKind.TASK, task("a"))
        val box = MemoryOutbox(listOf(updateEntry(rec, "b")))
        val report = OutboxReplayer(api, box, Flag(true)).replay()
        assertEquals(1, report.sent)
        assertTrue(box.queue.isEmpty())
        assertEquals("b", title(api.get(RecordKind.TASK, rec.cloudId)))
        assertEquals(2, box.mirror.getValue(rec.cloudId).version)
    }
    @Test fun conflictSameValueSkipsWrite() = runBlocking {
        val api = FakeCloudApi(); val rec = api.seed(RecordKind.TASK, task("a"))
        val entry = updateEntry(rec, "b")
        api.update(RecordKind.TASK, rec.cloudId, 1, buildJsonObject { put("taskTitle", "b") }) // another device did the same
        val box = MemoryOutbox(listOf(entry))
        val report = OutboxReplayer(api, box, Flag(true)).replay()
        assertTrue(report.conflicts.isEmpty())
        assertTrue(box.queue.isEmpty())
        assertEquals(2, api.get(RecordKind.TASK, rec.cloudId).version) // no extra write
    }
    @Test fun conflictRemoteUnrelatedChangeRetriesOnNewVersion() = runBlocking {
        val api = FakeCloudApi(); val rec = api.seed(RecordKind.TASK, task("a"))
        val entry = updateEntry(rec, "b")
        api.update(RecordKind.TASK, rec.cloudId, 1, buildJsonObject { put("note", "other device") })
        val box = MemoryOutbox(listOf(entry))
        val report = OutboxReplayer(api, box, Flag(true)).replay()
        assertEquals(1, report.sent)
        val now = api.get(RecordKind.TASK, rec.cloudId)
        assertEquals("b", title(now)); assertEquals("other device", now.attributes!!["note"]!!.jsonPrimitive.content); assertEquals(3, now.version)
    }
    @Test fun conflictRemoteChangedSameFieldCloudWins() = runBlocking {
        val api = FakeCloudApi(); val rec = api.seed(RecordKind.TASK, task("a"))
        val entry = updateEntry(rec, "mine")
        api.update(RecordKind.TASK, rec.cloudId, 1, buildJsonObject { put("taskTitle", "theirs") })
        val box = MemoryOutbox(listOf(entry))
        val report = OutboxReplayer(api, box, Flag(true)).replay()
        assertEquals(listOf("taskTitle"), report.conflicts.single().fields)
        assertTrue(box.queue.isEmpty())
        assertEquals("theirs", title(api.get(RecordKind.TASK, rec.cloudId)))
        assertEquals("theirs", title(box.mirror[rec.cloudId]))
    }
    @Test fun transientErrorKeepsEntryAndStops() = runBlocking {
        val api = FakeCloudApi(); val rec = api.seed(RecordKind.TASK, task("a"))
        val box = MemoryOutbox(listOf(
            updateEntry(rec, "b"),
            // second local edit: its base is the first edit's value, same cloud version (the mirror is not bumped locally)
            OutboxPayload.update(RecordKind.TASK, rec.cloudId, rec.version, task("b").toString(), mapOf("taskTitle" to JsonPrimitive("c")), now),
        ))
        api.failNext = CloudException("down Authorization: Bearer xyz", 503)
        val report = OutboxReplayer(api, box, Flag(true)).replay()
        assertEquals(0, report.sent)
        assertEquals(2, box.queue.size)
        assertEquals(1, box.queue[0].attempts)
        assertFalse(box.queue[0].lastError!!.contains("xyz"))
        assertNotNull(report.stoppedBy)
        // retry later succeeds in order
        val again = OutboxReplayer(api, box, Flag(true)).replay()
        assertEquals(2, again.sent)
        assertEquals("c", title(api.get(RecordKind.TASK, rec.cloudId)))
    }
    @Test fun permanentErrorDropsEntry() = runBlocking {
        val api = FakeCloudApi()
        val gone = OutboxPayload.update(RecordKind.TASK, "missing", 1, "{}", mapOf("taskTitle" to JsonPrimitive("x")), now)
        val box = MemoryOutbox(listOf(gone))
        val report = OutboxReplayer(api, box, Flag(true)).replay()
        assertEquals(1, report.dropped.size)
        assertTrue(box.queue.isEmpty())
    }
    @Test fun createReplacesLocalPlaceholder() = runBlocking {
        val api = FakeCloudApi()
        val box = MemoryOutbox(listOf(OutboxPayload.create(RecordKind.TASK, "t100", task("new"), now)))
        box.mirror["t100"] = RawRecord(RecordKind.TASK, "t100", 1, task("new"))
        val report = OutboxReplayer(api, box, Flag(true)).replay()
        assertEquals(1, report.sent)
        assertNull(box.mirror["t100"])
        assertEquals(1, box.mirror.size)
        assertEquals("new", title(api.listPage(RecordKind.TASK).records.single()))
    }
    @Test fun deleteIsIdempotent() = runBlocking {
        val api = FakeCloudApi(); val rec = api.seed(RecordKind.TASK, task("a"))
        val box = MemoryOutbox(listOf(OutboxPayload.delete(RecordKind.TASK, rec.cloudId, 1, now), OutboxPayload.delete(RecordKind.TASK, rec.cloudId, 1, now)))
        val report = OutboxReplayer(api, box, Flag(true)).replay()
        assertEquals(2, report.sent)
        assertTrue(api.listPage(RecordKind.TASK).records.isEmpty())
    }
    @Test fun policyClassification() {
        assertTrue(OutboxPolicy.isTransient(CloudException("n", isNetwork = true)))
        assertTrue(OutboxPolicy.isTransient(CloudException("x", 429)))
        assertTrue(OutboxPolicy.isTransient(CloudException("x", 500)))
        assertFalse(OutboxPolicy.isTransient(CloudException("x", 409)))
        assertFalse(OutboxPolicy.isTransient(CloudException("x", 404)))
        assertTrue(OutboxPolicy.isTransient(AuthException.RenewalUnavailable(null)))
        assertFalse(OutboxPolicy.isTransient(AuthException.ReauthorizationRequired))
    }
}
