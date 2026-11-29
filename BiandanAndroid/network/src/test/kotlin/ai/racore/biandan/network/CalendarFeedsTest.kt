package ai.racore.biandan.network

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.Base64

/** Loopback MockWebServer only: no real calendar server, no real credentials. */
class CalendarFeedsTest {
    private lateinit var server: MockWebServer
    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.shutdown() }

    private val ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:a\r\nSUMMARY:周会\r\nDTSTART:20260305T020000Z\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
    private fun subscription() = IcsSubscription(requireHttps = false)

    // ---- URL subscription ----
    @Test fun normalizesAddresses() {
        val s = IcsSubscription()
        assertEquals("https://example.com/a.ics", s.url("webcal://example.com/a.ics")!!.toString())
        assertEquals("https://example.com/a.ics", s.url(" webcals://example.com/a.ics ")!!.toString())
        assertEquals("https://example.com/a.ics", s.url("http://example.com/a.ics")!!.toString())
        assertEquals("https://example.com/", s.url("example.com")!!.toString())
        assertNull(s.url("")); assertNull(s.url("ftp://x/y"))
    }

    @Test fun fetchesCalendarText() {
        server.enqueue(MockResponse().setBody(ics))
        assertEquals(ics, subscription().fetch(server.url("/cal.ics")))
        val req = server.takeRequest()
        assertEquals("/cal.ics", req.path)
        assertTrue(req.getHeader("Accept")!!.contains("text/calendar"))
        assertNull(req.getHeader("Authorization"))
    }

    @Test fun decodesGb18030AndStripsBom() {
        val gb = ("BEGIN:VCALENDAR\r\nSUMMARY:测试日程\r\nEND:VCALENDAR").toByteArray(charset("GB18030"))
        server.enqueue(MockResponse().setBody(okio.Buffer().write(gb)))
        assertTrue(subscription().fetch(server.url("/g.ics")).contains("测试日程"))
        assertEquals("abc", CalendarText.decode("\uFEFFabc".toByteArray(Charsets.UTF_8)))
    }

    @Test fun mapsFailuresToReadableMessages() {
        server.enqueue(MockResponse().setResponseCode(404))
        assertTrue(assertThrows(CalendarFetchException::class.java) { subscription().fetch(server.url("/x")) }.message!!.contains("HTTP 404"))
        server.enqueue(MockResponse().setResponseCode(403))
        assertTrue(assertThrows(CalendarFetchException::class.java) { subscription().fetch(server.url("/x")) }.message!!.contains("已失效"))
        server.enqueue(MockResponse().setResponseCode(500))
        assertTrue(assertThrows(CalendarFetchException::class.java) { subscription().fetch(server.url("/x")) }.message!!.contains("HTTP 500"))
        server.enqueue(MockResponse().setBody("<html>not a calendar</html>"))
        assertTrue(assertThrows(CalendarFetchException::class.java) { subscription().fetch(server.url("/x")) }.message!!.contains("不是日历"))
    }

    @Test fun errorMessagesNeverContainTheQueryString() {
        server.enqueue(MockResponse().setResponseCode(401))
        val e = assertThrows(CalendarFetchException::class.java) { subscription().fetch(server.url("/x?token=SECRET123")) }
        assertFalse(e.message!!.contains("SECRET123"))
    }

    @Test fun refusesPlainHttpInTheApp() {
        assertThrows(CalendarFetchException::class.java) { IcsSubscription().fetch(server.url("/x")) }
        assertEquals(0, server.requestCount)
    }

    // ---- CalDAV ----
    private val user = "demo-user"
    private val pass = "demo-pass-DO-NOT-LOG"
    private fun caldav() = CalDavClient(user, pass, requireHttps = false)
    private fun multistatus(vararg responses: String) = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/">${responses.joinToString("")}</d:multistatus>"""
    private fun response(href: String, props: String, status: String = "HTTP/1.1 200 OK") = "<d:response><d:href>$href</d:href><d:propstat><d:prop>$props</d:prop><d:status>$status</d:status></d:propstat></d:response>"

    private val calendarsXml = multistatus(
        response("/cal/me/", "<d:resourcetype><d:collection/></d:resourcetype><d:displayname>Home</d:displayname>"),
        response("/cal/me/work/", "<d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:displayname>工作</d:displayname><a:calendar-color>#FF8800</a:calendar-color><c:supported-calendar-component-set><c:comp name=\"VEVENT\"/></c:supported-calendar-component-set>"),
        response("/cal/me/tasks/", "<d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:displayname>待办</d:displayname><c:supported-calendar-component-set><c:comp name=\"VTODO\"/></c:supported-calendar-component-set>"),
        response("/cal/me/plain/", "<d:resourcetype><d:collection/><c:calendar/></d:resourcetype>"),
    )

    private class Router(val handler: (RecordedRequest) -> MockResponse) : Dispatcher() { override fun dispatch(request: RecordedRequest) = handler(request) }

    @Test fun discoversCalendarsThroughPrincipalAndHome() {
        server.dispatcher = Router { r ->
            val body = r.body.readUtf8()
            when {
                r.path == "/.well-known/caldav" -> MockResponse().setResponseCode(301).setHeader("Location", "/dav/")
                r.path == "/dav/" && body.contains("current-user-principal") -> MockResponse().setResponseCode(207).setBody(multistatus(response("/dav/", "<d:current-user-principal><d:href>/principals/me/</d:href></d:current-user-principal>")))
                r.path == "/principals/me/" -> MockResponse().setResponseCode(207).setBody(multistatus(response("/principals/me/", "<c:calendar-home-set><d:href>/cal/me/</d:href></c:calendar-home-set>")))
                r.path == "/cal/me/" -> MockResponse().setResponseCode(207).setBody(calendarsXml)
                else -> MockResponse().setResponseCode(404)
            }
        }
        val found = caldav().discover(server.url("/"))
        assertEquals(listOf("工作", "plain"), found.map { it.name })
        assertEquals("#FF8800", found[0].color)
        assertTrue(found[0].url.toString().endsWith("/cal/me/work/"))
        // Basic auth was sent with every request, and it carries the credentials only as the header value.
        val first = server.takeRequest()
        assertEquals("Basic " + Base64.getEncoder().encodeToString("$user:$pass".toByteArray()), first.getHeader("Authorization"))
        assertEquals("PROPFIND", first.method)
    }

    @Test fun wrongPasswordIsReportedWithoutLeakingIt() {
        server.dispatcher = Router { MockResponse().setResponseCode(401) }
        val e = assertThrows(CalDavException::class.java) { caldav().discover(server.url("/")) }
        assertEquals(CalDavException.Kind.UNAUTHORIZED, e.kind)
        assertFalse(e.message!!.contains(pass)); assertFalse(e.message!!.contains(user))
    }

    @Test fun noCalendarsAndNotFound() {
        server.dispatcher = Router { r -> if (r.path!!.startsWith("/empty")) MockResponse().setResponseCode(207).setBody(multistatus(response("/empty/", "<d:resourcetype><d:collection/></d:resourcetype>"))) else MockResponse().setResponseCode(404) }
        assertEquals(CalDavException.Kind.NO_CALENDARS, assertThrows(CalDavException::class.java) { caldav().discover(server.url("/empty/")) }.kind)
        assertEquals(CalDavException.Kind.NOT_FOUND, assertThrows(CalDavException::class.java) { caldav().discover(server.url("/nothing/")) }.kind)
    }

    @Test fun neverFollowsARedirectToAnotherSite() {
        server.dispatcher = Router { MockResponse().setResponseCode(302).setHeader("Location", "http://evil.example.net/steal") }
        val e = assertThrows(CalDavException::class.java) { caldav().principalUrl(server.url("/dav/")) }
        assertEquals(CalDavException.Kind.INSECURE, e.kind)
        assertEquals(1, server.requestCount)
    }

    @Test fun readsEventsWithTimeRangeAndMultigetFallback() {
        val ev1 = "BEGIN:VCALENDAR\nBEGIN:VEVENT\nUID:1\nDTSTART:20260305T020000Z\nSUMMARY:一\nEND:VEVENT\nEND:VCALENDAR"
        val ev2 = "BEGIN:VCALENDAR\nBEGIN:VEVENT\nUID:2\nDTSTART:20260306T020000Z\nSUMMARY:二\nEND:VEVENT\nEND:VCALENDAR"
        val bodies = ArrayList<String>()
        server.dispatcher = Router { r ->
            val body = r.body.readUtf8(); bodies += body
            when {
                body.contains("calendar-query") -> MockResponse().setResponseCode(207).setBody(multistatus(
                    response("/cal/1.ics", "<d:getetag>\"1\"</d:getetag><c:calendar-data>${DavXml.escape(ev1)}</c:calendar-data>"),
                    response("/cal/2.ics", "<d:getetag>\"2\"</d:getetag>"),
                ))
                body.contains("calendar-multiget") -> MockResponse().setResponseCode(207).setBody(multistatus(response("/cal/2.ics", "<c:calendar-data>${DavXml.escape(ev2)}</c:calendar-data>")))
                else -> MockResponse().setResponseCode(404)
            }
        }
        val now = java.time.ZonedDateTime.of(2026, 3, 10, 12, 0, 0, 0, java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val texts = caldav().events(server.url("/cal/"), 30, 365, now)
        assertEquals(2, texts.size)
        assertTrue(bodies[0].contains("""start="20260208T000000Z""""))
        assertTrue(bodies[0].contains("""end="20270311T000000Z""""))
        assertTrue(bodies[1].contains("<d:href>/cal/2.ics</d:href>"))
        assertEquals("REPORT", server.takeRequest().method)
    }

    @Test fun retriesWithoutTimeRangeWhenTheServerRejectsIt() {
        var calls = 0
        server.dispatcher = Router { r ->
            calls++
            val body = r.body.readUtf8()
            if (body.contains("time-range")) MockResponse().setResponseCode(400)
            else MockResponse().setResponseCode(207).setBody(multistatus(response("/cal/1.ics", "<c:calendar-data>BEGIN:VCALENDAR\nEND:VCALENDAR</c:calendar-data>")))
        }
        assertEquals(1, caldav().events(server.url("/cal/"), 30, 365).size)
        assertEquals(2, calls)
    }

    @Test fun rejectsDoctypeAndNonMultistatusBodies() {
        assertNull(DavXml.parse("""<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><d:multistatus xmlns:d="DAV:">&e;</d:multistatus>""".toByteArray()))
        assertThrows(CalDavException::class.java) { DavXml.multistatus("<html/>".toByteArray()) }
        assertThrows(CalDavException::class.java) { DavXml.multistatus("not xml".toByteArray()) }
    }

    @Test fun serverUrlsAndSites() {
        assertEquals("https://caldav.feishu.cn/", CalDavClient.serverUrl("caldav.feishu.cn")!!.toString())
        assertEquals("https://x.example/", CalDavClient.serverUrl("caldav://x.example")!!.toString())
        assertNull(CalDavClient.serverUrl("http://x.example")); assertNull(CalDavClient.serverUrl(""))
        assertTrue(CalDavClient.sameSite("p01-caldav.icloud.com", "caldav.icloud.com"))
        assertTrue(CalDavClient.sameSite("a.example.com.cn", "b.example.com.cn"))
        assertFalse(CalDavClient.sameSite("a.example.com", "a.evil.net"))
        assertEquals("20260208T000000Z", CalDavClient.utcDay(java.time.ZonedDateTime.of(2026, 2, 8, 23, 0, 0, 0, java.time.ZoneOffset.UTC).toInstant().toEpochMilli()))
    }
}
