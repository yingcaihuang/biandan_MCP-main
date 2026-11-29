package ai.racore.biandan.network
import ai.racore.biandan.core.ChinaMakeup
import ai.racore.biandan.core.HolidayOutcome
import ai.racore.biandan.core.HolidayParseException
import ai.racore.biandan.core.HolidayUpdater
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Loopback only. */
class OkHttpHolidaySourceTest {
    private lateinit var server: MockWebServer
    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.shutdown(); ChinaMakeup.resetRemote() }
    private fun source() = OkHttpHolidaySource(urlFor = { server.url("/$it.json").toString() })

    @Test fun fetchesBodyAndMapsNotFoundToNull() {
        server.enqueue(MockResponse().setBody("""{"year":2028}"""))
        assertEquals("""{"year":2028}""", source().fetch(2028))
        assertEquals("/2028.json", server.takeRequest().path)
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(source().fetch(2029))
    }

    @Test fun otherStatusAndOversizedBodyFail() {
        server.enqueue(MockResponse().setResponseCode(500))
        val e = assertThrows(HolidayParseException::class.java) { source().fetch(2028) }
        assertEquals("调休数据服务返回 HTTP 500", e.message)
        server.enqueue(MockResponse().setBody("x".repeat(HolidayUpdater.MAX_BYTES + 10)))
        assertThrows(HolidayParseException::class.java) { source().fetch(2028) }
    }

    @Test fun redirectIsNotFollowed() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/elsewhere").toString()))
        assertThrows(HolidayParseException::class.java) { source().fetch(2028) }
        assertEquals(1, server.requestCount)
    }

    @Test fun updaterEndToEndOverLoopback() {
        server.enqueue(MockResponse().setBody("""{"year":2028,"days":[{"date":"2028-01-29","isOffDay":false}]}"""))
        val out = HolidayUpdater.checkForUpdates(source(), currentYear = 2027, nowMillis = 1L)
        assertEquals(HolidayOutcome.Updated(2028, listOf(2028)), out)
    }

    @Test fun unreachableHostFailsWithoutDetails() {
        val url = server.url("/x").toString()
        server.shutdown()
        val src = OkHttpHolidaySource(urlFor = { url })
        val e = assertThrows(java.io.IOException::class.java) { src.fetch(2028) }
        assertFalse(e.message!!.contains("127.0.0.1"))
        server = MockWebServer().apply { start() }
    }
}
