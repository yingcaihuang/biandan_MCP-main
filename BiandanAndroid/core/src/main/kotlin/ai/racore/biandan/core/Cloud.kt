package ai.racore.biandan.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.security.SecureRandom

/**
 * Swift: Auth/OAuthFlow.swift (OAuthConfig, authorizationURL, code(fromCallback:)), Auth/TokenProvider.swift (interface only),
 * Cloud/SyncAPIClient.swift, Cloud/RetryPolicy.swift, Sync/ConflictMerge.swift.
 * Pure Kotlin. Nothing here opens a socket; the real HTTP client lives in the :network module.
 */
object OAuthConfig {
    const val AUTHORIZE_URL = "https://oauth-login.cloud.huawei.com/oauth2/v3/authorize"
    const val USER_INFO_URL = "https://account.cloud.huawei.com/rest.php?nsp_svc=GOpen.User.getInfo"
    const val TOKEN_URL = "https://oauth-login.cloud.huawei.com/oauth2/v3/token"
    const val CLIENT_ID = "5765880207852987515"
    const val REDIRECT_URI = "https://www.biandangroup.com/#/biandan_online"
    const val STATE_PREFIX = "biandan-local-v1."
    const val SCOPE = "openid profile"
    const val RENEWAL_REFRESH_URL = "https://auth.biandangroup.com/v1/refresh"
    const val RENEWAL_DEVICE_URL = "https://auth.biandangroup.com/v1/device"
    const val SYNC_BASE_URL = "https://driveapis.cloud.huawei.com.cn/sync/v1/rongqi"
}

sealed class AuthException(message: String) : Exception(message) {
    object NotSignedIn : AuthException("not signed in")
    object Denied : AuthException("authorization denied")
    class InvalidResponse(detail: String) : AuthException(detail)
    object ReauthorizationRequired : AuthException("reauthorization required")
    class RenewalUnavailable(val status: Int?) : AuthException("renewal unavailable ($status)")
}

/** One authorization attempt: verifier and state stay in memory only. */
class OAuthRequest private constructor(val verifier: String, val state: String) {
    val authorizationUrl: String
        get() = OAuthConfig.AUTHORIZE_URL + "?" + FormEncoding.encode(listOf(
            "response_type" to "code",
            "client_id" to OAuthConfig.CLIENT_ID,
            "redirect_uri" to OAuthConfig.REDIRECT_URI,
            "scope" to OAuthConfig.SCOPE,
            "state" to state,
            "code_challenge" to Pkce.challenge(verifier),
            "code_challenge_method" to "S256",
            "access_type" to "offline",
        ))

    /** Form body for the token exchange (POST OAuthConfig.TOKEN_URL). */
    fun tokenForm(code: String): String = FormEncoding.encode(listOf(
        "grant_type" to "authorization_code",
        "client_id" to OAuthConfig.CLIENT_ID,
        "redirect_uri" to OAuthConfig.REDIRECT_URI,
        "code" to code,
        "code_verifier" to verifier,
    ))

    /** Accepts a pasted callback URL (query or fragment) or a bare code; a returned state must match. */
    fun codeFromCallback(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw AuthException.InvalidResponse("empty input")
        if (!Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(trimmed)) return trimmed
        val items = mutableListOf<Pair<String, String>>()
        val withoutFragment = trimmed.substringBefore('#')
        if ('?' in withoutFragment) items += parseQuery(withoutFragment.substringAfter('?'))
        if ('#' in trimmed) {
            val fragment = trimmed.substringAfter('#')
            if ('?' in fragment) items += parseQuery(fragment.substringAfter('?'))
        }
        if (items.any { it.first == "error" }) throw AuthException.Denied
        items.firstOrNull { it.first == "state" }?.let {
            if (it.second != state || !it.second.startsWith(OAuthConfig.STATE_PREFIX)) {
                throw AuthException.InvalidResponse("state mismatch")
            }
        }
        return items.firstOrNull { it.first == "code" }?.second?.takeIf { it.isNotEmpty() }
            ?: throw AuthException.InvalidResponse("no code in callback")
    }

    companion object {
        fun create(random: SecureRandom = SecureRandom()): OAuthRequest = OAuthRequest(
            verifier = token(random, 48),
            state = OAuthConfig.STATE_PREFIX + token(random, 32),
        )
        fun withValues(verifier: String, state: String) = OAuthRequest(verifier, state)
        private fun token(random: SecureRandom, bytes: Int) = Pkce.base64Url(ByteArray(bytes).also(random::nextBytes))
        private fun parseQuery(q: String): List<Pair<String, String>> = q.split('&').filter { it.isNotEmpty() }.map {
            val k = it.substringBefore('=')
            val v = if ('=' in it) it.substringAfter('=') else ""
            java.net.URLDecoder.decode(k, "UTF-8") to java.net.URLDecoder.decode(v, "UTF-8")
        }
    }
}

/**
 * Recognizes the two callback URLs the login flow can end on: the registered web redirect (seen by the
 * WebView or pasted by the user) and the foreground loopback listener. Anything else is not ours.
 */
object CallbackMatcher {
    const val LOOPBACK_HOST = "127.0.0.1"
    const val LOOPBACK_PORT = 42681
    const val LOOPBACK_PATH = "/biandan/callback"
    private val loopback = Regex("^http://127\\.0\\.0\\.1:42681/biandan/callback(?:[?#].*)?$")
    fun matches(url: String): Boolean {
        val u = url.trim()
        if (u.startsWith(OAuthConfig.REDIRECT_URI)) {
            val rest = u.substring(OAuthConfig.REDIRECT_URI.length)
            return rest.isEmpty() || rest[0] == '?' || rest[0] == '&'
        }
        return loopback.matches(u)
    }
}
/** Account display data only; never carries tokens. */
data class AccountProfile(val displayName: String, val avatarUrl: String? = null)

/** Swift: TokenProvider. Real implementation (Keystore-backed, calls auth.biandangroup.com) is future work. */
interface AuthProvider {
    val isSignedIn: Boolean
    /** Pass the token the server rejected to force a renewal after a 401. */
    fun accessToken(rejected: String? = null): String
    fun signOut()
}

/** `code` is "reauthorization_required" for a 401 from the renewal service; `retryAfter` is in seconds (429/503). */
class CloudException(
    message: String,
    val status: Int? = null,
    val isNetwork: Boolean = false,
    val code: String? = null,
    val retryAfter: Double? = null,
) : Exception(message) {
    val isReauthorizationRequired: Boolean get() = status == 401 && code == REAUTHORIZATION_REQUIRED
    companion object { const val REAUTHORIZATION_REQUIRED = "reauthorization_required" }
}

class CloudPage(val records: List<RawRecord>, val nextCursor: String?)

/** Swift: SyncAPIClient. `version` is the cloud record version used as `baseversion`. */
interface CloudApi {
    fun check()
    fun listPage(kind: RecordKind, cursor: String? = null, pageSize: Int = 100): CloudPage
    fun get(kind: RecordKind, cloudId: String): RawRecord
    fun create(kind: RecordKind, attributes: JsonObject): RawRecord
    fun update(kind: RecordKind, cloudId: String, baseVersion: Int, changes: JsonObject): RawRecord
    fun delete(kind: RecordKind, cloudId: String, baseVersion: Int)
}

/** Swift: SyncAPIClient.listAll. Refuses incomplete data: repeated cursor or too many pages throws. */
fun CloudApi.listAll(kind: RecordKind, maxPages: Int = 200): List<RawRecord> {
    var cursor: String? = null
    val seen = HashSet<String>()
    val all = ArrayList<RawRecord>()
    repeat(maxPages) {
        val page = listPage(kind, cursor, 100)
        all += page.records
        val next = page.nextCursor ?: return all
        if (!seen.add(next)) throw CloudException("${kind.wire} cursor repeated, result incomplete")
        cursor = next
    }
    throw CloudException("${kind.wire} too many pages")
}

object RetryPolicy {
    const val MAX_ATTEMPTS = 3
    fun shouldRetry(status: Int?, method: String) = status == 429 || (status == 503 && method == "GET")
    /** Seconds to wait after the given failed attempt (1-based). */
    fun delaySeconds(attempt: Int, retryAfter: Double?): Double {
        if (retryAfter != null && retryAfter > 0) return minOf(retryAfter, 10.0)
        return 0.5 * Math.pow(2.0, (maxOf(attempt, 1) - 1).toDouble())
    }
}

/** Swift: Sync/BiandanService.swift AttributeMatch. Identity keys compare as normalized ids, numbers and bools numerically. */
object AttributeMatch {
    val identityKeys = setOf("id1", "id2", "id3", "time")
    private fun number(v: JsonElement?): Double? {
        val p = v as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        if (p.isString) return null
        p.booleanOrNull?.let { return if (it) 1.0 else 0.0 }
        return p.doubleOrNull
    }
    fun matches(actual: JsonElement?, expected: JsonElement, key: String): Boolean {
        if (key in identityKeys) return (actual?.identifierString() ?: "") == (expected.identifierString() ?: "")
        val value = actual ?: JsonNull
        val a = number(value); val b = number(expected)
        if (a != null && b != null) return a == b
        return value == expected
    }
}
/** Swift: Sync/ConflictMerge.swift. Field comparison goes through [AttributeMatch]. */
object ConflictMerge {
    const val MAX_RETRIES = 3
    data class Resolution(val remaining: JsonObject, val conflicts: List<String>)

    fun resolve(base: JsonObject, latest: JsonObject, desired: JsonObject): Resolution {
        val remaining = LinkedHashMap<String, JsonElement>()
        val conflicts = ArrayList<String>()
        for ((key, value) in desired) {
            val now = latest[key]
            if (AttributeMatch.matches(now, value, key)) continue
            val old = base[key]
            val untouched = if (old != null) AttributeMatch.matches(now, old, key) else now == null || now == JsonNull
            if (untouched) remaining[key] = value else conflicts += key
        }
        return Resolution(JsonObject(remaining), conflicts.sorted())
    }

    /** Field names for conflict messages; related fields share one name. */
    fun label(key: String): String = when (key) {
        "taskTitle" -> "标题"
        "taskContent" -> "备注或子任务"
        "isImportant" -> "重要"
        "isUrgency" -> "紧急"
        "isCollectible" -> "收藏"
        "id3" -> "分类"
        "startTime", "endTime", "haveNoTime" -> "日期"
        "validStartTime", "validEndTime" -> "时刻"
        "isRemind", "remindDate", "remindTime" -> "提醒"
        "location", "latitude", "longitude" -> "地点"
        "unitTimeNumber" -> "完成目标"
        "completedCount", "isFinish", "recentFinishedTime" -> "进度"
        "isLoop", "loopSet", "loopBaseNumber", "loopUnit", "loopDate", "duration" -> "重复规则"
        "favoritesName" -> "名称"
        "favoritesColor" -> "颜色或排序"
        "goodCount", "badCount" -> "番茄数"
        "log" -> "专注标题"
        else -> key
    }

    fun message(kind: RecordKind, conflicts: List<String>): String =
        "这条${kind.title}已被其他设备修改（${conflicts.map(::label).distinct().joinToString("、")}），已以云端为准，请确认后再改。"
}

/**
 * In-memory CloudApi for tests and offline demos. Mimics versioning: create -> version 1, every update +1,
 * stale baseVersion -> 409. Never touches the network.
 */
class FakeCloudApi(private val pageSize: Int = 100) : CloudApi {
    private class Row(var attributes: JsonObject, var version: Int)
    private val tables = RecordKind.values().associateWith { LinkedHashMap<String, Row>() }
    private var nextId = 1
    /** Number of calls made; useful to assert idle behaviour. */
    var calls = 0
        private set
    /** When set, the next call throws it once (e.g. 503, 401, network). */
    var failNext: CloudException? = null

    private fun enter() {
        calls++
        failNext?.let { failNext = null; throw it }
    }
    private fun row(kind: RecordKind, id: String) = tables.getValue(kind)[id] ?: throw CloudException("not found", 404)
    private fun record(kind: RecordKind, id: String, r: Row) = RawRecord(kind, id, r.version, r.attributes)

    fun seed(kind: RecordKind, attributes: JsonObject): RawRecord {
        val id = "fake-${nextId++}"
        tables.getValue(kind)[id] = Row(attributes, 1)
        return record(kind, id, tables.getValue(kind).getValue(id))
    }

    override fun check() = enter()

    override fun listPage(kind: RecordKind, cursor: String?, pageSize: Int): CloudPage {
        enter()
        require(pageSize in 1..100) { "pageSize must be 1..100" }
        val size = minOf(pageSize, this.pageSize)
        val all = tables.getValue(kind).entries.toList()
        val start = cursor?.toIntOrNull() ?: 0
        val slice = all.drop(start).take(size)
        val end = start + slice.size
        return CloudPage(slice.map { record(kind, it.key, it.value) }, if (end < all.size) end.toString() else null)
    }

    override fun get(kind: RecordKind, cloudId: String): RawRecord { enter(); return record(kind, cloudId, row(kind, cloudId)) }

    override fun create(kind: RecordKind, attributes: JsonObject): RawRecord {
        enter()
        if (attributes.isEmpty()) throw CloudException("attributes must not be empty")
        return seed(kind, attributes)
    }

    override fun update(kind: RecordKind, cloudId: String, baseVersion: Int, changes: JsonObject): RawRecord {
        enter()
        val r = row(kind, cloudId)
        if (r.version != baseVersion) throw CloudException("version changed", 409)
        val merged = LinkedHashMap(r.attributes); merged.putAll(changes)
        r.attributes = JsonObject(merged); r.version++
        return record(kind, cloudId, r)
    }

    override fun delete(kind: RecordKind, cloudId: String, baseVersion: Int) {
        enter()
        if (row(kind, cloudId).version != baseVersion) throw CloudException("version changed", 409)
        tables.getValue(kind).remove(cloudId)
    }
}

/** Auth that never leaves memory. */
class FakeAuthProvider(signedIn: Boolean = true) : AuthProvider {
    private var counter = 0
    override var isSignedIn: Boolean = signedIn
        private set
    override fun accessToken(rejected: String?): String {
        if (!isSignedIn) throw AuthException.NotSignedIn
        return "fake-access-token-${++counter}"
    }
    override fun signOut() { isSignedIn = false }
}
