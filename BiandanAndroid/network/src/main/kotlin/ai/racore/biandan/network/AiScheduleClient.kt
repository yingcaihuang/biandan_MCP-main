package ai.racore.biandan.network

import ai.racore.biandan.core.AiCompletion
import ai.racore.biandan.core.AiExtractionException
import ai.racore.biandan.core.AiExtractionResult
import ai.racore.biandan.core.AiExtractionSettings
import ai.racore.biandan.core.AiScheduleExtractor
import ai.racore.biandan.core.CaptureLine
import ai.racore.biandan.core.ChatTimestamp
import ai.racore.biandan.core.ListRef
import ai.racore.biandan.core.LocalDate
import ai.racore.biandan.core.Jsons
import ai.racore.biandan.core.Redactor
import ai.racore.biandan.core.SceneCategories
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.CacheControl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/**
 * OpenAI-compatible chat-completions client for schedule extraction (Swift AIScheduleExtractor.complete).
 * Base URL, model and key come from [AiExtractionSettings]; the key is only ever put in the Authorization header.
 * Blocking: call from Dispatchers.IO. Errors are [AiExtractionException] whose text never contains the key,
 * the request, or an unfiltered response body. [log] receives redacted one-liners without user text.
 */
class AiScheduleClient(
    private val client: OkHttpClient = defaultClient(),
    private val log: (String) -> Unit = {},
) {
    /** Sends [user] with the fixed system prompt and returns the reply text, truncation flag and token usage. */
    fun complete(user: String, settings: AiExtractionSettings): AiCompletion {
        val key = settings.apiKey
        if (key.isNullOrEmpty()) throw AiExtractionException("还没有填写 API Key")
        val url = AiScheduleExtractor.endpoint(settings)
        val host = AiScheduleExtractor.host(settings)
        val body = AiScheduleExtractor.requestBody(user, settings).toString()
        val request = try {
            Request.Builder().url(url)
                .header("Content-Type", "application/json").header("Authorization", "Bearer $key")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .post(body.toRequestBody("application/json".toMediaType())).build()
        } catch (e: IllegalArgumentException) {
            throw AiExtractionException("接口地址无效：" + settings.baseUrl.trim().let { Redactor.stripQuery(it) })
        }
        val response = try {
            client.newCall(request).execute()
        } catch (e: InterruptedIOException) {
            if (Thread.currentThread().isInterrupted) throw e
            throw AiExtractionException("AI 响应超时，稍后再试")
        } catch (e: IOException) {
            // The exception text can carry the URL; only the configured host is shown.
            throw AiExtractionException("连不上 $host")
        }
        response.use { r ->
            val text = try { r.body?.string().orEmpty() } catch (e: InterruptedIOException) {
                if (Thread.currentThread().isInterrupted) throw e
                throw AiExtractionException("AI 响应超时，稍后再试")
            } catch (e: IOException) { throw AiExtractionException("连不上 $host") }
            val json = Jsons.parseObject(text)
            if (r.code != 200) {
                val detail = ((json?.get("error") as? JsonObject)?.get("message") as? JsonPrimitive)?.takeIf { it.isString }?.content ?: ""
                log("ai status=${r.code}")
                throw AiExtractionException(AiScheduleExtractor.describe(r.code, AiScheduleExtractor.scrub(detail, key)))
            }
            return AiScheduleExtractor.parseCompletion(json ?: throw AiExtractionException("AI 没有返回有效结果"))
        }
    }

    /** Full extraction: prompt, call, parse. [lists] gives the AI its category choices. */
    fun extract(lines: List<CaptureLine>, today: LocalDate, lists: List<ListRef>, settings: AiExtractionSettings): AiExtractionResult {
        val built = AiScheduleExtractor.prompt(lines, today, SceneCategories.promptCategories(lists))
        val completion = complete(built.text, settings)
        log("ai ok tokens=${completion.usage.total}")
        return AiScheduleExtractor.result(built, completion, today)
    }

    /** Settings "test connection": one fixed sentence through the full path. */
    fun test(settings: AiExtractionSettings, today: LocalDate): String {
        val result = extract(ChatTimestamp.annotate(listOf("明天下午3点在3楼开会，大概1小时"), today), today, emptyList(), settings)
        val first = result.candidates.firstOrNull() ?: return "连接正常，但测试句没有识别出日程"
        val whenText = listOfNotNull(first.date?.iso, first.start?.shortText, first.end?.let { "– " + it.shortText }).joinToString(" ")
        return "连接正常：${settings.model} 识别出「${first.title}」$whenText"
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).cache(null)
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).callTimeout(75, TimeUnit.SECONDS)
            .build()
    }
}
