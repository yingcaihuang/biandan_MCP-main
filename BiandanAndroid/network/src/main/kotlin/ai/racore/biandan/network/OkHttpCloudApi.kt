package ai.racore.biandan.network

import ai.racore.biandan.core.AuthProvider
import ai.racore.biandan.core.CloudApi
import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.CloudPage
import ai.racore.biandan.core.FormEncoding
import ai.racore.biandan.core.OAuthConfig
import ai.racore.biandan.core.RawRecord
import ai.racore.biandan.core.RecordKind
import ai.racore.biandan.core.RetryPolicy
import ai.racore.biandan.core.TodoList
import ai.racore.biandan.core.identifier
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.SecureRandom

/**
 * Swift: Cloud/SyncAPIClient.swift. Blocking; call from Dispatchers.IO (a coroutine cancel interrupts the thread).
 * Writes are refused before any token or network use unless [writesAllowed] returns true (default: never).
 */
class OkHttpCloudApi(
    private val auth: AuthProvider,
    private val transport: HttpTransport = HttpTransport(),
    private val baseUrl: String = OAuthConfig.SYNC_BASE_URL,
    private val writesAllowed: () -> Boolean = { false },
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    private val log: (String) -> Unit = {},
) : CloudApi {

    // ---- low level -----------------------------------------------------------------------------------------

    private fun request(method: String, path: String, params: List<Pair<String, String>> = emptyList(), attributes: JsonObject? = null): JsonObject {
        val headers = linkedMapOf(
            "Accept" to "application/json",
            "x-hw-sync-env" to "dataSync2DP",
            "x-hw-app-version" to APP_VERSION,
            "x-hw-trace-id" to traceId(),
        )
        var body: String? = null
        if (attributes != null) {
            headers["Content-Type"] = "application/json"
            body = JsonObject(mapOf("attributes" to attributes)).toString()
        }
        val query = if (params.isEmpty()) "" else "?" + FormEncoding.encode(params)
        val url = baseUrl + path + query
        val label = "$method $path" + if (params.any { it.first == "cursor" }) " (cursor)" else ""
        try {
            val token = auth.accessToken()
            headers["Authorization"] = "Bearer $token"
            val result = try {
                sendWithBackoff(method, url, headers, body, label)
            } catch (e: CloudException) {
                if (e.status != 401) throw e
                // Retry only this one rejected request; other writes may already have taken effect.
                log("$label -> 401, renewing token and retrying once")
                headers["Authorization"] = "Bearer " + auth.accessToken(rejected = token)
                sendWithBackoff(method, url, headers, body, label)
            }
            log("$label -> OK")
            return result
        } catch (e: Exception) {
            log("$label -> failed: ${e.javaClass.simpleName}" + ((e as? CloudException)?.status?.let { " HTTP $it" } ?: ""))
            throw e
        }
    }

    private fun sendWithBackoff(method: String, url: String, headers: Map<String, String>, body: String?, label: String): JsonObject {
        var attempt = 1
        while (true) {
            try {
                return transport.requestJson(method, url, headers, body)
            } catch (e: CloudException) {
                if (!RetryPolicy.shouldRetry(e.status, method) || attempt >= RetryPolicy.MAX_ATTEMPTS) throw e
                val wait = RetryPolicy.delaySeconds(attempt, e.retryAfter)
                log("$label -> HTTP ${e.status}, retry in ${"%.1f".format(wait)}s")
                sleeper((wait * 1000).toLong())
                attempt++
            }
        }
    }

    private fun requireWrites() {
        if (!writesAllowed()) throw CloudException("cloud writes are disabled (read-only mode)")
    }

    // ---- reads ---------------------------------------------------------------------------------------------

    override fun check() { request("GET", "/about") }

    override fun listPage(kind: RecordKind, cursor: String?, pageSize: Int): CloudPage {
        if (pageSize !in 1..100) throw CloudException("pageSize must be 1..100")
        val params = mutableListOf("fields" to LIST_FIELDS, "pageSize" to pageSize.toString())
        if (!cursor.isNullOrEmpty()) params += "cursor" to cursor
        val result = request("GET", recordPath(kind), params)
        val rows = (result["records"] ?: result["recordList"]) as? JsonArray
            ?: throw CloudException("list response has no records")
        val records = rows.map { row ->
            val rec = RawRecord.normalize(row, kind)
            // A list that returns only ids needs one detail read per row.
            if (rec.attributes == null) get(kind, rec.cloudId) else rec
        }
        val next = when (val n = result["nextCursor"]) {
            null, is JsonNull -> null
            is JsonPrimitive -> if (n.isString) n.content.ifEmpty { null } else throw CloudException("${kind.wire} returned an invalid cursor")
            else -> throw CloudException("${kind.wire} returned an invalid cursor")
        }
        return CloudPage(records, next)
    }

    override fun get(kind: RecordKind, cloudId: String): RawRecord {
        val result = request("GET", recordPath(kind, cloudId), listOf("fields" to RECORD_FIELDS))
        val row: JsonElement = result["record"]
            ?: (result["records"] as? JsonArray)?.takeIf { it.size == 1 }?.get(0)
            ?: result
        val rec = RawRecord.normalize(row, kind)
        if (rec.cloudId != cloudId || rec.version == null || rec.attributes == null) {
            throw CloudException("detail response is missing the expected id, version or attributes")
        }
        val rawVersion = (row as? JsonObject)?.get("version") as? JsonPrimitive
        if (rawVersion == null || rawVersion.isString || rawVersion.content.toIntOrNull() == null) {
            throw CloudException("detail response version is not an integer")
        }
        return rec
    }

    // ---- writes (off by default) ---------------------------------------------------------------------------

    override fun create(kind: RecordKind, attributes: JsonObject): RawRecord {
        requireWrites()
        if (attributes.isEmpty()) throw CloudException("attributes must not be empty")
        val result = request("POST", recordPath(kind), listOf("fields" to RECORD_FIELDS), attributes)
        return RawRecord.normalize(result["record"] ?: result, kind)
    }

    override fun update(kind: RecordKind, cloudId: String, baseVersion: Int, changes: JsonObject): RawRecord {
        requireWrites()
        val immutable = setOf("id1", "id2")
        if (changes.isEmpty() || changes.keys.any { it in immutable } ||
            (kind == RecordKind.FAVORITES && "id3" in changes) || (kind == RecordKind.TOMATO && "time" in changes)
        ) throw CloudException("changes must not be empty or touch identity fields")
        val current = get(kind, cloudId)
        if (current.version != baseVersion) throw CloudException("record version changed", 409)
        val merged = LinkedHashMap(current.attributes ?: JsonObject(emptyMap())).also { it.putAll(changes) }
        val result = request("PATCH", recordPath(kind, cloudId), listOf("baseversion" to baseVersion.toString()), JsonObject(merged))
        return RawRecord.normalize(result["record"] ?: result, kind)
    }

    override fun delete(kind: RecordKind, cloudId: String, baseVersion: Int) {
        requireWrites()
        val current = get(kind, cloudId)
        if (current.version != baseVersion) throw CloudException("record version changed", 409)
        if (kind == RecordKind.FAVORITES && current.attributes?.identifier("id3") == TodoList.DEFAULT_ID) {
            throw CloudException("the default list cannot be deleted")
        }
        request("DELETE", recordPath(kind, cloudId), listOf("baseversion" to baseVersion.toString()))
    }

    companion object {
        const val APP_VERSION = "16.3.0.001"
        const val RECORD_FIELDS = "kind,id,attributes,createdTime,editedTime,version"
        const val LIST_FIELDS = "nextCursor,records($RECORD_FIELDS)"
        private val random = SecureRandom()

        fun traceId(now: Long = System.currentTimeMillis()): String = "07200_02_%d_%08d".format(now, random.nextInt(100_000_000))

        /** Swift pathEscape: everything but unreserved characters is percent-encoded. */
        fun pathEscape(text: String): String = buildString {
            for (b in text.toByteArray(Charsets.UTF_8)) {
                val c = b.toInt() and 0xFF
                if (c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
                    c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code) append(c.toChar())
                else append("%%%02X".format(c))
            }
        }

        fun recordPath(kind: RecordKind, id: String? = null): String {
            val path = "/kinds/${kind.wire}/record"
            if (id == null) return path
            if (id.isEmpty() || id == "." || id == "..") throw CloudException("a valid cloud record id is required")
            return path + "/" + pathEscape(id)
        }
    }
}
