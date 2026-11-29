package ai.racore.biandan.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File

/**
 * Swift: AIUsageLog (ai-usage.json). Records on this device only; each entry has counts, timings and the redacted error, never the
 * request text, the reply or the key. The file lives in the app's no-backup directory (the caller chooses the path).
 */
class AiUsageLog(private val file: File?, private val limit: Int = LIMIT) {
    private val records = ArrayList<AiUsageRecord>()
    private var loaded = false

    @Synchronized fun all(): List<AiUsageRecord> { load(); return records.toList() }

    @Synchronized fun append(record: AiUsageRecord) {
        load()
        records += record
        if (records.size > limit) records.subList(0, records.size - limit).clear()
        save()
    }

    @Synchronized fun clear() { load(); records.clear(); save() }

    private fun load() {
        if (loaded) return
        loaded = true
        val f = file ?: return
        if (!f.exists()) return
        records += decode(try { f.readText() } catch (e: Exception) { return })
    }

    private fun save() {
        val f = file ?: return
        try {
            f.parentFile?.mkdirs()
            val tmp = File(f.path + ".tmp")
            tmp.writeText(encode(records))
            if (!tmp.renameTo(f)) { f.writeText(encode(records)); tmp.delete() }
        } catch (e: Exception) { /* statistics are best effort */ }
    }

    companion object {
        const val LIMIT = 5000

        fun encode(list: List<AiUsageRecord>): String = JsonArray(list.map { r ->
            JsonObject(buildMap {
                put("at", JsonPrimitive(r.atMillis)); put("model", JsonPrimitive(r.model)); put("host", JsonPrimitive(r.host))
                put("trigger", JsonPrimitive(r.trigger.wire)); put("ms", JsonPrimitive(r.durationMs))
                put("prompt", JsonPrimitive(r.promptTokens)); put("hit", JsonPrimitive(r.cacheHitTokens)); put("miss", JsonPrimitive(r.cacheMissTokens))
                put("completion", JsonPrimitive(r.completionTokens)); put("chars", JsonPrimitive(r.inputCharacters)); put("events", JsonPrimitive(r.events))
                put("ok", JsonPrimitive(r.success)); r.error?.let { put("error", JsonPrimitive(it)) }; r.costUsd?.let { put("cost", JsonPrimitive(it)) }
            })
        }).toString()

        fun decode(text: String): List<AiUsageRecord> {
            val array = try { Json.parseToJsonElement(text) as? JsonArray } catch (e: Exception) { null } ?: return emptyList()
            return array.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                fun p(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }
                fun i(k: String) = p(k)?.intOrNull ?: 0
                val at = p("at")?.longOrNull ?: return@mapNotNull null
                AiUsageRecord(
                    at, p("model")?.content ?: "", p("host")?.content ?: "", AiUsageTrigger.fromWire(p("trigger")?.content ?: ""),
                    i("ms"), i("prompt"), i("hit"), i("miss"), i("completion"), i("chars"), i("events"),
                    p("ok")?.booleanOrNull ?: false, p("error")?.content, p("cost")?.doubleOrNull,
                )
            }
        }
    }
}
