package ai.racore.biandan.network

import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.Jsons
import ai.racore.biandan.core.isTruthy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/**
 * Swift: Cloud/HTTPTransport.swift. No redirects (3xx is a failure), no cache, no cookies, JSON in and out.
 * Errors carry a status, the `reauthorization_required` code and Retry-After; messages never contain URLs or bodies.
 */
class HttpTransport(private val client: OkHttpClient = defaultClient(), private val diag: ((String) -> Unit)? = null) {

    fun requestJson(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        contentType: String = "application/json",
    ): JsonObject {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        builder.cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
        val requestBody = body?.toRequestBody(contentType.toMediaType())
            ?: if (method == "POST" || method == "PATCH" || method == "PUT") ByteArray(0).toRequestBody(null) else null
        builder.method(method, requestBody)
        val response = try {
            client.newCall(builder.build()).execute()
        } catch (e: InterruptedIOException) {
            if (Thread.currentThread().isInterrupted) throw e  // caller cancelled; timeouts are network errors
            throw CloudException("$method: cannot reach the service or timed out", isNetwork = true)
        } catch (e: IOException) {
            throw CloudException("$method: cannot reach the service or timed out", isNetwork = true)
        }
        response.use { r ->
            val text = try { r.body?.string().orEmpty() } catch (e: IOException) {
                throw CloudException("$method: connection dropped", isNetwork = true)
            }
            diag?.invoke("http status=${r.code}")
            if (r.code !in 200..299) {
                var code: String? = null
                if (r.code == 401) {
                    val failure = Jsons.parseObject(text.take(4096))
                    if (failure?.get("error")?.jsonPrimitive?.contentOrNull == CloudException.REAUTHORIZATION_REQUIRED) {
                        code = CloudException.REAUTHORIZATION_REQUIRED
                    }
                }
                val retry = r.header("Retry-After")?.trim()?.toDoubleOrNull()
                throw CloudException("$method failed, HTTP ${r.code}", status = r.code, code = code, retryAfter = retry)
            }
            if (text.isEmpty()) return JsonObject(emptyMap())
            val obj = Jsons.parseObject(text) ?: throw CloudException("the service returned invalid JSON")
            diag?.invoke("json keys=" + obj.keys.sorted().joinToString(",") { AvatarDiag.safe(it) })
            if (obj["errors"]?.isTruthy() == true || obj["error"]?.isTruthy() == true) {
                throw CloudException("the service returned an error or an unexpected response")
            }
            return obj
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .cache(null)
            .cookieJar(CookieJar.NO_COOKIES)
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
