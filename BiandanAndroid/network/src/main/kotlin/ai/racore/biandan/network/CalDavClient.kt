package ai.racore.biandan.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

class CalDavCalendar(val url: HttpUrl, val name: String, val color: String?)

/** Common CalDAV services. The address is only a pre-fill; the user can change it. */
class CalDavPreset(val id: String, val name: String, val server: String, val hint: String) {
    companion object {
        val all = listOf(
            CalDavPreset("dingtalk", "钉钉", "https://calendar.dingtalk.com", "在钉钉日历设置里找「CalDAV 同步」，生成用户名和密码；服务器地址以那里显示的为准"),
            CalDavPreset("feishu", "飞书", "https://caldav.feishu.cn", "在飞书日历设置里找「CalDAV 同步」，生成专用密码；服务器地址以那里显示的为准"),
            CalDavPreset("wecom", "企业微信", "https://caldav.wecom.work", "在企业微信日程设置里找 CalDAV 同步；服务器地址以那里显示的为准"),
            CalDavPreset("tencent", "腾讯会议", "", "在腾讯会议的日历同步设置里复制 CalDAV 服务器地址、用户名和密码"),
            CalDavPreset("icloud", "iCloud", "https://caldav.icloud.com", "用户名是 Apple ID 邮箱，密码要在 Apple 账户页生成「App 专用密码」"),
            CalDavPreset("custom", "其他 CalDAV", "", "填写服务商提供的 CalDAV 地址；只填域名也可以，会自动查找"),
        )
    }
}

/** Texts follow Swift CalDAVError.errorDescription. None of them contains the username, password or request body. */
class CalDavException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { INVALID_ADDRESS, UNAUTHORIZED, NOT_FOUND, NO_CALENDARS, INSECURE, HTTP, MALFORMED, NETWORK }
    companion object {
        val invalidAddress get() = CalDavException(Kind.INVALID_ADDRESS, "服务器地址不对，请填写 https:// 开头的地址或域名")
        val unauthorized get() = CalDavException(Kind.UNAUTHORIZED, "用户名或密码不对。多数服务要用 App 里生成的专用密码，不是登录密码")
        val notFound get() = CalDavException(Kind.NOT_FOUND, "这个地址上没找到 CalDAV 服务，请核对服务器地址")
        val noCalendars get() = CalDavException(Kind.NO_CALENDARS, "登录成功，但这个账户下没有可导入的日历")
        val insecure get() = CalDavException(Kind.INSECURE, "服务器把请求转到了别的站点或不安全的地址，已停止，避免泄露密码")
        fun http(code: Int) = CalDavException(Kind.HTTP, "服务器返回错误（HTTP $code）")
        val malformed get() = CalDavException(Kind.MALFORMED, "服务器返回的内容看不懂，可能不是 CalDAV 服务")
        fun network(message: String) = CalDavException(Kind.NETWORK, "网络错误：$message")
    }
}

/** Minimal namespace-stripped XML tree for WebDAV multistatus replies. */
class DavNode(val name: String, val attributes: Map<String, String>) {
    var text = ""
    val children = ArrayList<DavNode>()
    fun child(name: String): DavNode? = children.firstOrNull { it.name == name }
    val trimmedText: String get() = text.trim()
}

object DavXml {
    class Response(val href: String, val props: List<DavNode>) { fun prop(name: String): DavNode? = props.firstOrNull { it.name == name } }

    fun parse(data: ByteArray): DavNode? {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        // The reply comes from a remote server: no DOCTYPE, no external entities.
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.isXIncludeAware = false }
        factory.isExpandEntityReferences = false
        return try { convert(factory.newDocumentBuilder().parse(ByteArrayInputStream(data)).documentElement) } catch (e: Exception) { null }
    }

    private fun convert(e: Element): DavNode {
        val attrs = HashMap<String, String>()
        for (i in 0 until e.attributes.length) e.attributes.item(i).let { attrs[it.localName ?: it.nodeName] = it.nodeValue }
        val node = DavNode(e.localName ?: e.nodeName.substringAfter(':'), attrs)
        val text = StringBuilder()
        var c: Node? = e.firstChild
        while (c != null) {
            when (c.nodeType) {
                Node.ELEMENT_NODE -> node.children += convert(c as Element)
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> text.append(c.nodeValue)
            }
            c = c.nextSibling
        }
        node.text = text.toString()
        return node
    }

    fun multistatus(data: ByteArray): List<Response> {
        val root = parse(data)
        if (root == null || root.name != "multistatus") throw CalDavException.malformed
        return root.children.filter { it.name == "response" }.map { response ->
            val props = ArrayList<DavNode>()
            for (propstat in response.children.filter { it.name == "propstat" }) {
                val status = propstat.child("status")?.trimmedText ?: ""
                if (status.isNotEmpty() && !status.contains(" 200")) continue
                propstat.child("prop")?.let { props += it.children }
            }
            Response(response.child("href")?.trimmedText ?: "", props)
        }
    }

    fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

/**
 * Swift: Import/CalDAVClient.swift. Discovery (/.well-known/caldav, current-user-principal, calendar-home-set) and time-range
 * reads, read-only. Redirects are followed here, only to https on the same site, so credentials never reach another server.
 * Blocking: call from an IO dispatcher. The Authorization header is built per request and never logged.
 */
class CalDavClient(
    private val username: String,
    private val password: String,
    private val client: OkHttpClient = defaultClient(),
    /** Tests use http loopback; the app always requires https. */
    private val requireHttps: Boolean = true,
) {
    fun discover(server: HttpUrl): List<CalDavCalendar> {
        val root = server.resolve("/") ?: server
        val wellKnown = server.resolve("/.well-known/caldav") ?: server
        val hasPath = server.encodedPath.length > 1
        val starts = if (hasPath) listOf(server, wellKnown) else listOf(wellKnown, root)
        var last: CalDavException = CalDavException.notFound
        for (start in starts) {
            try {
                val principal = principalUrl(start) ?: start
                val home = calendarHome(principal) ?: principal
                val found = calendars(home)
                if (found.isNotEmpty()) return found
                last = CalDavException.noCalendars
            } catch (e: CalDavException) {
                if (e.kind == CalDavException.Kind.UNAUTHORIZED || e.kind == CalDavException.Kind.INSECURE) throw e
                if (last.kind != CalDavException.Kind.NO_CALENDARS) last = e
            }
        }
        // The address may itself be a calendar or a calendar home.
        if (hasPath) runCatching { calendars(server) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        throw last
    }

    fun principalUrl(url: HttpUrl): HttpUrl? { val (data, final) = dav("PROPFIND", url, "0", propfind("<d:current-user-principal/>")); return firstHref("current-user-principal", data, final) }
    fun calendarHome(principal: HttpUrl): HttpUrl? { val (data, final) = dav("PROPFIND", principal, "0", propfind("<c:calendar-home-set/>")); return firstHref("calendar-home-set", data, final) }
    fun calendars(home: HttpUrl): List<CalDavCalendar> {
        val (data, final) = dav("PROPFIND", home, "1", propfind("<d:resourcetype/><d:displayname/><c:supported-calendar-component-set/><a:calendar-color/>"))
        return parseCalendars(data, final)
    }

    /** The iCalendar text of every event resource in [calendar] inside the window. */
    fun events(calendar: HttpUrl, pastDays: Int, futureDays: Int, now: Long = System.currentTimeMillis()): List<String> {
        val start = utcDay(now - pastDays * 86_400_000L)
        val end = utcDay(now + (futureDays + 1) * 86_400_000L)
        val reply = try { dav("REPORT", calendar, "1", calendarQuery(start, end)) } catch (e: CalDavException) {
            // Some servers reject time-range filtering: fetch everything, the import window filters later.
            if (e.kind == CalDavException.Kind.HTTP) dav("REPORT", calendar, "1", calendarQuery(null, null)) else throw e
        }
        val parsed = parseCalendarData(reply.first)
        val texts = ArrayList(parsed.first)
        if (parsed.second.isNotEmpty()) texts += multiget(calendar, parsed.second, reply.second)
        return texts
    }

    private fun multiget(calendar: HttpUrl, hrefs: List<String>, base: HttpUrl): List<String> {
        val texts = ArrayList<String>()
        for (batch in hrefs.take(1000).chunked(100)) {
            val list = batch.joinToString("") { "<d:href>${DavXml.escape(it)}</d:href>" }
            val body = """<?xml version="1.0" encoding="utf-8"?><c:calendar-multiget xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav"><d:prop><d:getetag/><c:calendar-data/></d:prop>$list</c:calendar-multiget>"""
            texts += parseCalendarData(dav("REPORT", calendar, "1", body).first).first
        }
        return texts
    }

    private fun propfind(props: String) =
        """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/"><d:prop>$props</d:prop></d:propfind>"""

    private fun calendarQuery(start: String?, end: String?): String {
        val range = if (start != null) """<c:time-range start="$start" end="${end ?: start}"/>""" else ""
        return """<?xml version="1.0" encoding="utf-8"?><c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav"><d:prop><d:getetag/><c:calendar-data/></d:prop><c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VEVENT">$range</c:comp-filter></c:comp-filter></c:filter></c:calendar-query>"""
    }

    /** Sends the request and follows up to 5 redirects; returns the body and the final URL (relative hrefs resolve against it). */
    private fun dav(method: String, url: HttpUrl, depth: String, body: String): Pair<ByteArray, HttpUrl> {
        val origin = url.host
        var target = url
        val auth = "Basic " + Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
        repeat(6) {
            if (requireHttps && !target.isHttps) throw CalDavException.insecure
            val request = Request.Builder().url(target)
                .method(method, body.toRequestBody("application/xml; charset=utf-8".toMediaType()))
                .header("Depth", depth).header("User-Agent", "Biandan/1.0 (CalDAV import)").header("Authorization", auth)
                .cacheControl(okhttp3.CacheControl.FORCE_NETWORK).build()
            val response = try { client.newCall(request).execute() } catch (e: InterruptedIOException) {
                if (Thread.currentThread().isInterrupted) throw e
                throw CalDavException.network("连接超时")
            } catch (e: IOException) { throw CalDavException.network("连不上 ${target.host}") }
            response.use { r ->
                when (r.code) {
                    in 200..299 -> {
                        val bytes = try {
                            val source = r.body?.source()
                            if (source == null) ByteArray(0) else { source.request(MAX_BYTES + 1); if (source.buffer.size > MAX_BYTES) throw CalDavException.malformed; source.readByteArray() }
                        } catch (e: IOException) { throw CalDavException.network("读取中断") }
                        return bytes to target
                    }
                    301, 302, 303, 307, 308 -> {
                        val next = r.header("Location")?.let { target.resolve(it) } ?: throw CalDavException.malformed
                        if (!next.isHttps && requireHttps || !sameSite(origin, next.host)) throw CalDavException.insecure
                        target = next
                    }
                    401, 403 -> throw CalDavException.unauthorized
                    404 -> throw CalDavException.notFound
                    else -> throw CalDavException.http(r.code)
                }
            }
        }
        throw CalDavException.http(310)
    }

    companion object {
        const val MAX_BYTES = 40L * 1024 * 1024

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).cache(null)
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS).build()

        /** "caldav.feishu.cn" becomes "https://caldav.feishu.cn". Only https is accepted unless [allowHttp] (tests). */
        fun serverUrl(text: String, allowHttp: Boolean = false): HttpUrl? {
            var value = text.trim()
            if (value.isEmpty()) return null
            if (value.lowercase().startsWith("caldav://")) value = "https://" + value.substring("caldav://".length)
            if (!value.contains("://")) value = "https://$value"
            val url = value.toHttpUrlOrNull() ?: return null
            return if (url.isHttps || allowHttp) url else null
        }

        /** Same host, or the same registrable domain (p01-caldav.icloud.com and caldav.icloud.com). */
        fun sameSite(first: String, second: String): Boolean {
            val a = first.lowercase(); val b = second.lowercase()
            if (a == b) return a.isNotEmpty()
            fun site(host: String): String {
                val labels = host.split('.')
                if (labels.size < 2) return host
                val secondLevel = listOf("com", "net", "org", "gov", "edu", "co", "ac")
                if (labels.size >= 3 && labels.last().length == 2 && labels[labels.size - 2] in secondLevel) return labels.takeLast(3).joinToString(".")
                return labels.takeLast(2).joinToString(".")
            }
            return a.isNotEmpty() && site(a) == site(b)
        }

        fun utcDay(millis: Long): String {
            val d = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC)
            return "%04d%02d%02dT000000Z".format(d.year, d.monthValue, d.dayOfMonth)
        }

        private fun firstHref(property: String, data: ByteArray, base: HttpUrl): HttpUrl? {
            for (r in DavXml.multistatus(data)) {
                val href = r.prop(property)?.child("href")?.trimmedText
                if (!href.isNullOrEmpty()) return base.resolve(href)
            }
            return null
        }

        fun parseCalendars(data: ByteArray, base: HttpUrl): List<CalDavCalendar> {
            val result = ArrayList<CalDavCalendar>(); val seen = HashSet<String>()
            for (r in DavXml.multistatus(data)) {
                if (r.prop("resourcetype")?.child("calendar") == null) continue
                val url = base.resolve(r.href) ?: continue
                // A list that declares its components but has no VEVENT (tasks only) is not imported.
                val components = r.prop("supported-calendar-component-set")
                if (components != null && components.children.isNotEmpty() && components.children.none { (it.attributes["name"] ?: "").uppercase() == "VEVENT" }) continue
                if (!seen.add(url.toString())) continue
                val display = r.prop("displayname")?.trimmedText ?: ""
                val last = url.pathSegments.lastOrNull { it.isNotEmpty() } ?: ""
                val color = r.prop("calendar-color")?.trimmedText ?: ""
                result += CalDavCalendar(url, display.ifEmpty { last.ifEmpty { "日历" } }, color.ifEmpty { null })
            }
            return result
        }

        /** (texts with event data, hrefs of .ics resources that came without data and need a multiget). */
        fun parseCalendarData(data: ByteArray): Pair<List<String>, List<String>> {
            val texts = ArrayList<String>(); val missing = ArrayList<String>()
            for (r in DavXml.multistatus(data)) {
                val text = r.prop("calendar-data")?.text
                if (text != null && text.contains("BEGIN:VCALENDAR")) texts += text
                else if (r.href.lowercase().endsWith(".ics")) missing += r.href
            }
            return texts to missing
        }
    }
}
