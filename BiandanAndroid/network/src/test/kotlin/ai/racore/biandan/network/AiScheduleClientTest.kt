package ai.racore.biandan.network
import ai.racore.biandan.core.AiExtractionException
import ai.racore.biandan.core.AiExtractionMode
import ai.racore.biandan.core.AiExtractionSettings
import ai.racore.biandan.core.ChatTimestamp
import ai.racore.biandan.core.ListRef
import ai.racore.biandan.core.LocalDate
import ai.racore.biandan.core.Jsons
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Loopback only: MockWebServer never leaves 127.0.0.1. The key below is a fake test string. */
class AiScheduleClientTest {
    private lateinit var server: MockWebServer
    private val logs = mutableListOf<String>()
    private val key = "sk-fake-test-key-1234567890"
    private val today = LocalDate.of(2026, 11, 20)!!
    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.shutdown() }
    private fun settings(base: String = server.url("/").toString().trimEnd('/')) =
        AiExtractionSettings(AiExtractionMode.ALWAYS, "test-model", base, key)
    private fun client(c: OkHttpClient = AiScheduleClient.defaultClient()) = AiScheduleClient(c) { logs += it }
    private fun reply(content: String, finish: String = "stop") = MockResponse().setBody(
        Jsons.parseObject("""{"choices":[{"message":{"content":""}, "finish_reason":"$finish"}],"usage":{"prompt_tokens":100,"completion_tokens":20}}""")!!.let {
            // content needs JSON string escaping
            """{"choices":[{"message":{"content":${kotlinx.serialization.json.JsonPrimitive(content)}},"finish_reason":"$finish"}],"usage":{"prompt_tokens":100,"completion_tokens":20}}"""
        })

    private val events = """{"events":[{"title":"和客户开会","startDate":"2026-11-21","startTime":"15:00","endTime":"16:00","location":"3楼","category":"工作","important":true}]}"""

    @Test fun extractSendsRequestAndParsesCandidates() {
        server.enqueue(reply(events))
        val lines = ChatTimestamp.annotate(listOf("明天下午3点在3楼和客户开会"), today)
        val result = client().extract(lines, today, listOf(ListRef("7", "工作")), settings())
        val c = result.candidates.single()
        assertEquals("和客户开会", c.title); assertEquals("2026-11-21", c.date!!.iso); assertEquals("工作", c.suggestedCategory)
        assertNull(result.note)
        val req = server.takeRequest()
        assertEquals("POST", req.method); assertEquals("/chat/completions", req.path)
        assertEquals("Bearer $key", req.getHeader("Authorization"))
        val body = Jsons.parseObject(req.body.readUtf8())!!
        assertEquals("\"test-model\"", body["model"].toString())
        assertFalse(body.containsKey("thinking"))   // loopback host is not deepseek
        val messages = body["messages"].toString()
        assertTrue(messages.contains("明天下午3点在3楼和客户开会")); assertTrue(messages.contains("可选分类：工作"))
        assertFalse(logs.joinToString().contains(key)); assertFalse(logs.joinToString().contains("客户"))
    }

    @Test fun truncatedOutputAddsNote() {
        server.enqueue(reply(events, finish = "length"))
        val r = client().extract(ChatTimestamp.annotate(listOf("x"), today), today, emptyList(), settings())
        assertEquals("AI 输出过长被截断，可能漏掉了部分日程", r.note)
    }

    @Test fun statusErrorsAreMappedAndKeyIsNotLeaked() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Incorrect API key provided: $key"}}"""))
        try { client().complete("hi", settings()); fail() } catch (e: AiExtractionException) {
            assertEquals("API Key 无效或已失效，请在设置里检查", e.message); assertFalse(e.message!!.contains(key))
        }
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"bad field near $key and Authorization: Bearer $key"}}"""))
        try { client().complete("hi", settings()); fail() } catch (e: AiExtractionException) {
            assertTrue(e.message!!.startsWith("请求参数有误：")); assertFalse(e.message!!.contains(key)); assertFalse(e.message!!.contains("Bearer"))
        }
        server.enqueue(MockResponse().setResponseCode(429)); server.enqueue(MockResponse().setResponseCode(503)); server.enqueue(MockResponse().setResponseCode(402))
        for (want in listOf("请求太频繁，稍后再试", "AI 服务暂时不可用（503），稍后再试", "AI 账户余额不足，请到服务商充值"))
            try { client().complete("hi", settings()); fail() } catch (e: AiExtractionException) { assertEquals(want, e.message) }
        assertFalse(logs.joinToString().contains(key))
    }

    @Test fun badBodiesAndSettings() {
        server.enqueue(MockResponse().setBody("not json"))
        try { client().complete("hi", settings()); fail() } catch (e: AiExtractionException) { assertEquals("AI 没有返回有效结果", e.message) }
        server.enqueue(MockResponse().setBody("""{"choices":[]}"""))
        try { client().complete("hi", settings()); fail() } catch (e: AiExtractionException) { assertEquals("AI 没有返回有效结果", e.message) }
        try { client().complete("hi", settings().copy(apiKey = null)); fail() } catch (e: AiExtractionException) { assertEquals("还没有填写 API Key", e.message) }
        try { client().complete("hi", settings("ftp://x")); fail() } catch (e: AiExtractionException) { assertEquals("接口地址无效：ftp://x", e.message) }
        assertEquals(0, server.requestCount - 2)
    }

    @Test fun redirectIsNotFollowedAndUnreachableShowsHostOnly() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/other").toString()))
        try { client().complete("hi", settings()); fail() } catch (e: AiExtractionException) { assertTrue(e.message!!.startsWith("AI 请求失败（302）")) }
        assertEquals(1, server.requestCount)
        val base = server.url("/").toString().trimEnd('/')
        server.shutdown()
        try { client().complete("hi", settings(base)); fail() } catch (e: AiExtractionException) {
            assertTrue(e.message!!, e.message!!.startsWith("连不上 localhost")); assertFalse(e.message!!.contains(key)); assertFalse(e.message!!.contains("/chat"))
        }
        server = MockWebServer().apply { start() }
    }

    @Test fun timeoutGivesFriendlyMessage() {
        server.enqueue(MockResponse().setBody("{}").setBodyDelay(3, TimeUnit.SECONDS))
        val fast = AiScheduleClient.defaultClient().newBuilder().readTimeout(300, TimeUnit.MILLISECONDS).build()
        try { client(fast).complete("hi", settings()); fail() } catch (e: AiExtractionException) { assertEquals("AI 响应超时，稍后再试", e.message) }
    }

    @Test fun testConnectionSentence() {
        server.enqueue(reply("""{"events":[{"title":"开会","startDate":"2026-11-21","startTime":"15:00","endTime":"16:00"}]}"""))
        assertEquals("连接正常：test-model 识别出「开会」2026-11-21 15:00 – 16:00", client().test(settings(), today))
        server.enqueue(reply("""{"events":[]}"""))
        assertEquals("连接正常，但测试句没有识别出日程", client().test(settings(), today))
    }
}
