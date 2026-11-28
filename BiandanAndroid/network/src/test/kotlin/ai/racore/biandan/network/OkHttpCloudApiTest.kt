package ai.racore.biandan.network

import ai.racore.biandan.core.AuthException
import ai.racore.biandan.core.AuthProvider
import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.RecordKind
import ai.racore.biandan.core.listAll
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Loopback only: MockWebServer never leaves 127.0.0.1. */
class OkHttpCloudApiTest {
    private lateinit var server: MockWebServer
    private val sleeps = mutableListOf<Long>()
    private val logs = mutableListOf<String>()

    private class StubAuth : AuthProvider {
        val rejectedArgs = mutableListOf<String?>()
        private var n = 0
        override val isSignedIn = true
        override fun accessToken(rejected: String?): String { rejectedArgs += rejected; return "test-token-${++n}" }
        override fun signOut() {}
    }
    private val auth = StubAuth()

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.shutdown() }

    private fun api(writes: Boolean = false, a: AuthProvider = auth) = OkHttpCloudApi(
        a, HttpTransport(), server.url("/sync/v1/rongqi").toString().trimEnd('/'),
        writesAllowed = { writes }, sleeper = { sleeps += it }, log = { logs += it },
    )
    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code).setBody(body)
    private val page = """{"records":[{"id":"r1","version":1,"attributes":{"id1":"1","taskTitle":"x"}}]}"""

    @Test fun listPageSendsHeadersAndNormalizes() {
        server.enqueue(json(page))
        val p = api().listPage(RecordKind.TASK, null, 100)
        assertEquals("r1", p.records[0].cloudId); assertNull(p.nextCursor)
        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertTrue(req.path!!.startsWith("/sync/v1/rongqi/kinds/Task/record?"))
        assertTrue(req.path!!.contains("pageSize=100"))
        assertEquals("Bearer test-token-1", req.getHeader("Authorization"))
        assertEquals("dataSync2DP", req.getHeader("x-hw-sync-env"))
        assertTrue(req.getHeader("x-hw-trace-id")!!.startsWith("07200_02_"))
    }

    @Test fun acceptsRecordListShape() {
        server.enqueue(json("""{"recordList":[{"recordID":5,"fields":{"id1":{"value":"9"}},"version":2}],"nextCursor":"c2"}"""))
        val p = api().listPage(RecordKind.TASK)
        assertEquals("5", p.records[0].cloudId); assertEquals("c2", p.nextCursor)
    }

    @Test fun retriesOn429WithRetryAfter() {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "2"))
        server.enqueue(json(page))
        api().listPage(RecordKind.TASK)
        assertEquals(2, server.requestCount); assertEquals(listOf(2000L), sleeps)
    }

    @Test fun retriesGet503ThenGivesUpAfterThreeAttempts() {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(503)) }
        try { api().listPage(RecordKind.TASK); fail() } catch (e: CloudException) { assertEquals(503, e.status) }
        assertEquals(3, server.requestCount); assertEquals(listOf(500L, 1000L), sleeps)
    }

    @Test fun post503IsNotRetried() {
        server.enqueue(MockResponse().setResponseCode(503))
        try { api(writes = true).create(RecordKind.TASK, JsonObject(mapOf("id1" to JsonPrimitive("1")))); fail() }
        catch (e: CloudException) { assertEquals(503, e.status) }
        assertEquals(1, server.requestCount)
    }

    @Test fun post429IsRetried() {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(json("""{"id":"n1","version":1,"attributes":{"id1":"1"}}"""))
        val r = api(writes = true).create(RecordKind.TASK, JsonObject(mapOf("id1" to JsonPrimitive("1"))))
        assertEquals("n1", r.cloudId); assertEquals(2, server.requestCount)
    }

    @Test fun unauthorizedForcesOneRenewalAndRetriesOnce() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(json(page))
        api().listPage(RecordKind.TASK)
        assertEquals(listOf<String?>(null, "test-token-1"), auth.rejectedArgs)
        assertEquals("Bearer test-token-1", server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer test-token-2", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun secondUnauthorizedPropagates() {
        server.enqueue(MockResponse().setResponseCode(401)); server.enqueue(MockResponse().setResponseCode(401))
        try { api().listPage(RecordKind.TASK); fail() } catch (e: CloudException) { assertEquals(401, e.status) }
        assertEquals(2, server.requestCount)
    }

    @Test fun writesRefusedWhenFlagOff_noNetworkNoToken() {
        val a = api(writes = false)
        val attrs = JsonObject(mapOf("taskTitle" to JsonPrimitive("t")))
        for (call in listOf<() -> Unit>(
            { a.create(RecordKind.TASK, attrs) }, { a.update(RecordKind.TASK, "r1", 1, attrs) }, { a.delete(RecordKind.TASK, "r1", 1) },
        )) { try { call(); fail() } catch (e: CloudException) { assertTrue(e.message!!.contains("disabled")) } }
        assertEquals(0, server.requestCount); assertTrue(auth.rejectedArgs.isEmpty())
    }

    @Test fun updateReadsFirstThenPatchesMergedWithBaseVersion() {
        server.enqueue(json("""{"id":"r1","version":4,"attributes":{"id1":"1","taskTitle":"old","isImportant":0}}"""))
        server.enqueue(json("""{"id":"r1","version":5,"attributes":{"id1":"1","taskTitle":"new","isImportant":0}}"""))
        val r = api(writes = true).update(RecordKind.TASK, "r1", 4, JsonObject(mapOf("taskTitle" to JsonPrimitive("new"))))
        assertEquals(5, r.version)
        server.takeRequest()
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method); assertTrue(patch.path!!.endsWith("/kinds/Task/record/r1?baseversion=4"))
        assertTrue(patch.body.readUtf8().contains("\"isImportant\":0"))
    }

    @Test fun updateWithStaleVersionIs409WithoutPatch() {
        server.enqueue(json("""{"id":"r1","version":6,"attributes":{"id1":"1"}}"""))
        try { api(writes = true).update(RecordKind.TASK, "r1", 4, JsonObject(mapOf("taskTitle" to JsonPrimitive("n")))); fail() }
        catch (e: CloudException) { assertEquals(409, e.status) }
        assertEquals(1, server.requestCount)
    }

    @Test fun listAllFollowsCursorsAndAbortsOnRepeat() {
        server.enqueue(json("""{"records":[{"id":"a","version":1,"attributes":{"id1":"1"}}],"nextCursor":"c1"}"""))
        server.enqueue(json("""{"records":[{"id":"b","version":1,"attributes":{"id1":"2"}}]}"""))
        assertEquals(listOf("a", "b"), api().listAll(RecordKind.TASK).map { it.cloudId })
        assertTrue(server.takeRequest().path!!.let { !it.contains("cursor=") })
        assertTrue(server.takeRequest().path!!.contains("cursor=c1"))

        server.enqueue(json("""{"records":[],"nextCursor":"same"}"""))
        server.enqueue(json("""{"records":[],"nextCursor":"same"}"""))
        try { api().listAll(RecordKind.TASK); fail() } catch (e: CloudException) { assertTrue(e.message!!.contains("cursor repeated")) }
    }

    @Test fun listWithoutAttributesReadsDetail() {
        server.enqueue(json("""{"records":[{"id":"r9"}]}"""))
        server.enqueue(json("""{"id":"r9","version":3,"attributes":{"id1":"9"}}"""))
        val p = api().listPage(RecordKind.TASK)
        assertEquals(3, p.records[0].version)
    }

    @Test fun redirectsAreNotFollowed() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/elsewhere"))
        try { api().check(); fail() } catch (e: CloudException) { assertEquals(302, e.status) }
        assertEquals(1, server.requestCount)
    }

    @Test fun errorBodiesAreFailuresAndLogsCarryNoSecrets() {
        server.enqueue(json("""{"error":"boom"}"""))
        try { api().check(); fail() } catch (e: CloudException) { }
        server.enqueue(json(page))
        api().listPage(RecordKind.TASK, "secret-cursor-value")
        val all = logs.joinToString("\n")
        assertTrue(!all.contains("test-token") && !all.contains("secret-cursor-value") && !all.contains("Bearer"))
    }

    @Test fun networkFailureIsFlagged() {
        val dead = OkHttpCloudApi(auth, HttpTransport(), "http://127.0.0.1:1/x")
        try { dead.check(); fail() } catch (e: CloudException) { assertTrue(e.isNetwork) }
    }

    @Test fun renewalErrorsPropagateFromAuth() {
        val failing = object : AuthProvider {
            override val isSignedIn = false
            override fun accessToken(rejected: String?): String = throw AuthException.NotSignedIn
            override fun signOut() {}
        }
        try { api(a = failing).check(); fail() } catch (e: AuthException.NotSignedIn) { }
        assertEquals(0, server.requestCount)
    }
}
