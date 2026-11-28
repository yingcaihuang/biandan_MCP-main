package ai.racore.biandan.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.concurrent.TimeUnit

/** A calendar fetch failure. The message is user-readable (Swift errorDescription) and never contains passwords, tokens or query strings. */
class CalendarFetchException(message: String) : Exception(message)

/** Decodes an .ics body: UTF-8 first, then GB18030 (some Chinese calendars export it), then Latin-1. */
object CalendarText {
    fun decode(bytes: ByteArray): String {
        for (name in listOf("UTF-8", "GB18030")) {
            val decoder = java.nio.charset.Charset.forName(name).newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            try { return decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF") } catch (e: CharacterCodingException) { /* try next */ }
        }
        return String(bytes, Charsets.ISO_8859_1)
    }
}

/** Swift: Import/ICSSubscription.swift. webcal:// or https:// .ics subscriptions, read-only. */
class IcsSubscription(
    private val client: OkHttpClient = defaultClient(),
    /** Tests run against http loopback; the app always requires https. */
    private val requireHttps: Boolean = true,
) {
    /** webcal:// , webcals:// and http:// become https://; a bare host gets https://. */
    fun url(text: String): HttpUrl? {
        var value = text.trim()
        if (value.isEmpty()) return null
        val lower = value.lowercase()
        for (prefix in listOf("webcals://", "webcal://", "http://")) if (lower.startsWith(prefix)) { value = "https://" + value.substring(prefix.length); break }
        if (!value.contains("://")) value = "https://$value"
        val url = value.toHttpUrlOrNull() ?: return null
        return if (url.isHttps && url.host.isNotEmpty()) url else null
    }

    /** Blocking; call from an IO dispatcher. Returns the iCalendar text. */
    fun fetch(url: HttpUrl): String {
        if (requireHttps && !url.isHttps) throw CalendarFetchException("订阅地址不对，请粘贴 webcal:// 或 https:// 开头的地址")
        val request = Request.Builder().url(url)
            .header("Accept", "text/calendar, text/plain;q=0.8, */*;q=0.5").header("User-Agent", "Biandan/1.0 (calendar subscription)")
            .cacheControl(okhttp3.CacheControl.FORCE_NETWORK).build()
        val response: Response = try { client.newCall(request).execute() } catch (e: InterruptedIOException) {
            if (Thread.currentThread().isInterrupted) throw e
            throw CalendarFetchException("网络错误：连接超时")
        } catch (e: IOException) { throw CalendarFetchException("网络错误：连不上 ${url.host}") }
        response.use { r ->
            if (!r.isSuccessful) throw CalendarFetchException(httpMessage(r.code))
            val body = r.body ?: throw CalendarFetchException("这个地址返回的不是日历内容（.ics）")
            val source = body.source()
            val bytes = try { source.request(MAX_BYTES + 1); if (source.buffer.size > MAX_BYTES) null else source.readByteArray() } catch (e: IOException) {
                throw CalendarFetchException("网络错误：读取中断")
            } ?: throw CalendarFetchException("日历文件太大（超过 20 MB），没有读取")
            val text = CalendarText.decode(bytes)
            if (!text.contains("BEGIN:VCALENDAR")) throw CalendarFetchException("这个地址返回的不是日历内容（.ics）")
            return text
        }
    }

    companion object {
        const val MAX_BYTES = 20L * 1024 * 1024
        fun httpMessage(code: Int): String = when (code) {
            401, 403 -> "没有权限读取这个地址（HTTP $code），订阅链接可能已失效或需要重新生成"
            404 -> "这个地址上没有日历（HTTP 404），请核对订阅地址"
            else -> "服务器返回错误（HTTP $code）"
        }
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followSslRedirects(false).cache(null)
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS).build()
    }
}
