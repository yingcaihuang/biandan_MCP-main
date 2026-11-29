package ai.racore.biandan.network

import ai.racore.biandan.core.HolidayParseException
import ai.racore.biandan.core.HolidaySource
import ai.racore.biandan.core.HolidayUpdater
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Swift: HolidayUpdater.fetch. Reads the holiday-cn year file over HTTPS. 404 means "not published yet" (null);
 * any other non-200, an oversized body or a transport error throws. [urlFor] is injectable for loopback tests.
 */
class OkHttpHolidaySource(
    private val client: OkHttpClient = HttpTransport.defaultClient(),
    private val urlFor: (Int) -> String = HolidayUpdater::sourceUrl,
) : HolidaySource {
    override fun fetch(year: Int): String? {
        val request = Request.Builder().url(urlFor(year)).cacheControl(okhttp3.CacheControl.FORCE_NETWORK).build()
        val response = try { client.newCall(request).execute() } catch (e: IOException) {
            throw IOException("调休数据服务无法连接或超时")
        }
        response.use { r ->
            if (r.code == 404) return null
            if (r.code != 200) throw HolidayParseException("调休数据服务返回 HTTP ${r.code}")
            val source = r.body?.source() ?: throw HolidayParseException("调休数据格式不对")
            try {
                source.request(HolidayUpdater.MAX_BYTES.toLong() + 1)
                if (source.buffer.size > HolidayUpdater.MAX_BYTES) throw HolidayParseException("调休数据过大")
                return source.readUtf8()
            } catch (e: IOException) {
                throw IOException("调休数据连接中断")
            }
        }
    }
}
