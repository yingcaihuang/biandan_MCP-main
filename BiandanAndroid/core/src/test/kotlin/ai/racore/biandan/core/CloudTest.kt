package ai.racore.biandan.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.net.URLDecoder

private fun obj(vararg p: Pair<String, Any>) = JsonObject(p.associate { (k, v) ->
    k to (if (v is Int) JsonPrimitive(v) else JsonPrimitive(v as String))
})

class OAuthRequestTest {
    private val req = OAuthRequest.withValues("v".repeat(43), "biandan-local-v1.abc")

    @Test fun authorizationUrlHasRequiredParameters() {
        val url = req.authorizationUrl
        assertTrue(url.startsWith(OAuthConfig.AUTHORIZE_URL + "?"))
        val q = url.substringAfter('?').split('&').associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }
        assertEquals("code", q["response_type"]); assertEquals(OAuthConfig.CLIENT_ID, q["client_id"])
        assertEquals(OAuthConfig.REDIRECT_URI, q["redirect_uri"]); assertEquals("openid profile", q["scope"])
        assertEquals("biandan-local-v1.abc", q["state"]); assertEquals("S256", q["code_challenge_method"])
        assertEquals(Pkce.challenge(req.verifier), q["code_challenge"]); assertEquals("offline", q["access_type"])
    }

    @Test fun createdRequestUsesStatePrefixAndLengths() {
        val r = OAuthRequest.create()
        assertTrue(r.state.startsWith(OAuthConfig.STATE_PREFIX))
        assertEquals(64, r.verifier.length)               // 48 bytes -> 64 base64url chars
        assertEquals(43, r.state.removePrefix(OAuthConfig.STATE_PREFIX).length) // 32 bytes -> 43 chars
    }

    @Test fun tokenFormContainsVerifierAndCode() {
        val form = req.tokenForm("C+1")
        assertTrue(form.contains("grant_type=authorization_code"))
        assertTrue(form.contains("code=C%2B1"))
        assertTrue(form.contains("code_verifier=" + req.verifier))
    }

    @Test fun callbackParsing() {
        assertEquals("abc", req.codeFromCallback(" abc "))
        assertEquals("X1", req.codeFromCallback("https://www.biandangroup.com/#/biandan_online?code=X1&state=biandan-local-v1.abc"))
        assertEquals("X2", req.codeFromCallback("http://127.0.0.1:42681/biandan/callback?code=X2&state=biandan-local-v1.abc"))
        try { req.codeFromCallback("https://x/?code=X&state=other"); fail() } catch (e: AuthException.InvalidResponse) { }
        try { req.codeFromCallback("https://x/?error=access_denied"); fail() } catch (e: AuthException.Denied) { }
        try { req.codeFromCallback("https://x/?state=biandan-local-v1.abc"); fail() } catch (e: AuthException.InvalidResponse) { }
    }
}

class RetryAndMergeTest {
    @Test fun retryPolicy() {
        assertTrue(RetryPolicy.shouldRetry(429, "POST")); assertTrue(RetryPolicy.shouldRetry(503, "GET"))
        assertFalse(RetryPolicy.shouldRetry(503, "POST")); assertFalse(RetryPolicy.shouldRetry(409, "GET"))
        assertEquals(0.5, RetryPolicy.delaySeconds(1, null), 0.0); assertEquals(2.0, RetryPolicy.delaySeconds(3, null), 0.0)
        assertEquals(10.0, RetryPolicy.delaySeconds(1, 99.0), 0.0); assertEquals(3.0, RetryPolicy.delaySeconds(1, 3.0), 0.0)
    }

    @Test fun conflictMerge() {
        val base = obj("taskTitle" to "a", "isImportant" to 0, "id3" to "1")
        val latest = obj("taskTitle" to "a", "isImportant" to 1, "id3" to "2")
        val desired = obj("taskTitle" to "b", "isImportant" to 1, "id3" to "3")
        val r = ConflictMerge.resolve(base, latest, desired)
        assertEquals(setOf("taskTitle"), r.remaining.keys)   // untouched remotely -> keep ours
        assertEquals(listOf("id3"), r.conflicts)             // remote changed to another value -> conflict
    }
}

class FakeCloudTest {
    @Test fun versioningAndConflict() {
        val api = FakeCloudApi()
        val rec = api.create(RecordKind.FAVORITES, obj("id3" to "7", "favoritesName" to "A"))
        assertEquals(1, rec.version)
        val updated = api.update(RecordKind.FAVORITES, rec.cloudId, 1, obj("favoritesName" to "B"))
        assertEquals(2, updated.version)
        assertEquals("7", updated.attributes!!.identifier("id3"))
        try { api.update(RecordKind.FAVORITES, rec.cloudId, 1, obj("favoritesName" to "C")); fail() }
        catch (e: CloudException) { assertEquals(409, e.status) }
        api.delete(RecordKind.FAVORITES, rec.cloudId, 2)
        assertTrue(api.listAll(RecordKind.FAVORITES).isEmpty())
    }

    @Test fun paginationAndFailure() {
        val api = FakeCloudApi(pageSize = 2)
        repeat(5) { api.seed(RecordKind.TASK, obj("id1" to "$it")) }
        assertEquals(5, api.listAll(RecordKind.TASK).size)
        api.failNext = CloudException("busy", 503)
        try { api.check(); fail() } catch (e: CloudException) { assertEquals(503, e.status) }
        api.check()
    }

    @Test fun fakeAuth() {
        val auth = FakeAuthProvider()
        assertTrue(auth.accessToken() != auth.accessToken())
        auth.signOut()
        try { auth.accessToken(); fail() } catch (e: AuthException.NotSignedIn) { }
    }

    /** Source scan: no socket/URL/OkHttp use in core, and huawei hosts appear only in Cloud.kt (config constants). */
    @Test fun noNetworkPaths() {
        val root = File("src/main/kotlin")
        val offenders = root.walkTopDown().filter { it.extension == "kt" }.filter { f ->
            val t = f.readText()
            Regex("java\\.net\\.(Socket|URL\\b|HttpURLConnection)|okhttp|ServerSocket").containsMatchIn(t)
        }.map { it.name }.toList()
        assertEquals(emptyList<String>(), offenders)
        val hostFiles = root.walkTopDown().filter { it.extension == "kt" && it.readText().contains("huawei") }.map { it.name }.toList()
        assertEquals(listOf("Cloud.kt"), hostFiles)
    }
}

class CallbackTest {
    private val req = OAuthRequest.withValues("v".repeat(43), "biandan-local-v1.abc")
    private val redirect = OAuthConfig.REDIRECT_URI

    @Test fun matcherAcceptsRedirectAndLoopback() {
        assertTrue(CallbackMatcher.matches("$redirect?code=X&state=s"))
        assertTrue(CallbackMatcher.matches(redirect))
        assertTrue(CallbackMatcher.matches("http://127.0.0.1:42681/biandan/callback?code=X"))
        assertTrue(CallbackMatcher.matches("http://127.0.0.1:42681/biandan/callback"))
    }
    @Test fun matcherRejectsOtherHostsPathsAndPorts() {
        assertFalse(CallbackMatcher.matches("https://www.biandangroup.com/#/other?code=X"))
        assertFalse(CallbackMatcher.matches("https://www.biandangroup.com.evil.example/#/biandan_online?code=X"))
        assertFalse(CallbackMatcher.matches("${redirect}_evil?code=X"))
        assertFalse(CallbackMatcher.matches("http://localhost:42681/biandan/callback?code=X"))
        assertFalse(CallbackMatcher.matches("http://127.0.0.1.evil.example:42681/biandan/callback?code=X"))
        assertFalse(CallbackMatcher.matches("http://127.0.0.1:42682/biandan/callback?code=X"))
        assertFalse(CallbackMatcher.matches("http://127.0.0.1:42681/other?code=X"))
        assertFalse(CallbackMatcher.matches("https://127.0.0.1:42681/biandan/callback?code=X"))
    }
    @Test fun hashFragmentCallback() {
        assertEquals("X1", req.codeFromCallback("$redirect?code=X1&state=biandan-local-v1.abc"))
        assertEquals("a b+c", req.codeFromCallback("$redirect?code=a%20b%2Bc"))
    }
    @Test fun errorCallbackIsDenied() {
        try { req.codeFromCallback("$redirect?error=access_denied&state=biandan-local-v1.abc"); fail() } catch (e: AuthException.Denied) { }
    }
    @Test fun stateMismatchAndForeignPrefix() {
        try { req.codeFromCallback("$redirect?code=X&state=biandan-local-v1.zzz"); fail() } catch (e: AuthException.InvalidResponse) { }
        val foreign = OAuthRequest.withValues("v".repeat(43), "other.abc")
        try { foreign.codeFromCallback("$redirect?code=X&state=other.abc"); fail() } catch (e: AuthException.InvalidResponse) { }
    }
    @Test fun missingCode() {
        try { req.codeFromCallback("$redirect?state=biandan-local-v1.abc"); fail() } catch (e: AuthException.InvalidResponse) { }
        try { req.codeFromCallback("$redirect?code=&state=biandan-local-v1.abc"); fail() } catch (e: AuthException.InvalidResponse) { }
        try { req.codeFromCallback("  "); fail() } catch (e: AuthException.InvalidResponse) { }
    }
    @Test fun loopbackCallback() {
        assertEquals("L1", req.codeFromCallback("http://127.0.0.1:42681/biandan/callback?code=L1&state=biandan-local-v1.abc"))
    }
}

class NormalizeAndMatchTest {
    private fun json(s: String) = Jsons.parse(s)!!
    @Test fun normalizeRecordsShapes() {
        val a = RawRecord.normalize(json("""{"id":"123456789012345678","version":3,"attributes":{"id1":7}}"""), RecordKind.TASK)
        assertEquals("123456789012345678", a.cloudId); assertEquals(3, a.version); assertEquals("7", a.attributes!!.identifier("id1"))
        val b = RawRecord.normalize(json("""{"recordID":42,"fields":{"id3":{"value":"9"},"favoritesName":"x"}}"""), RecordKind.FAVORITES)
        assertEquals("42", b.cloudId); assertEquals(null, b.version)
        assertEquals("9", b.attributes!!.string("id3")); assertEquals("x", b.attributes!!.string("favoritesName"))
        val c = RawRecord.normalize(json("""{"id":"only"}"""), RecordKind.TOMATO)
        assertEquals(null, c.attributes)
        try { RawRecord.normalize(json("""{"attributes":{}}"""), RecordKind.TASK); fail() } catch (e: CloudException) { }
        try { RawRecord.normalize(json("[1]"), RecordKind.TASK); fail() } catch (e: CloudException) { }
    }
    @Test fun attributeMatchTolerance() {
        assertTrue(AttributeMatch.matches(JsonPrimitive("7"), JsonPrimitive(7), "id1"))
        assertTrue(AttributeMatch.matches(JsonPrimitive(1), JsonPrimitive(true), "isImportant"))
        assertTrue(AttributeMatch.matches(JsonPrimitive(1.0), JsonPrimitive(1), "isUrgency"))
        assertFalse(AttributeMatch.matches(JsonPrimitive("1"), JsonPrimitive(1), "isUrgency"))
        assertFalse(AttributeMatch.matches(null, JsonPrimitive("a"), "taskTitle"))
        assertTrue(AttributeMatch.matches(JsonPrimitive("a"), JsonPrimitive("a"), "taskTitle"))
    }
    @Test fun mergeSkipsNumericallyEqualValues() {
        val r = ConflictMerge.resolve(obj("isImportant" to 0), obj("isImportant" to 1), obj("isImportant" to 1))
        assertTrue(r.remaining.isEmpty()); assertTrue(r.conflicts.isEmpty())
    }
}

class RenewalStatusTest {
    private val day = 86_400_000L
    private fun jwt(payload: String) = "e30." + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray()) + ".sig"
    @Test fun reloginUsesEarlierLimit() {
        val issued = 1_000_000_000_000L
        val refreshOnly = RenewalStatus(refreshIssuedAt = issued)
        assertEquals(issued + 180 * day, refreshOnly.reloginBy)
        assertEquals(RenewalStatus.Limit.REFRESH_ESTIMATE, refreshOnly.reloginLimit!!.limit)
        val earlier = RenewalStatus(refreshIssuedAt = issued, deviceGrantExpiry = issued + 10 * day)
        assertEquals(RenewalStatus.Limit.DEVICE_GRANT, earlier.reloginLimit!!.limit)
        assertEquals(null, RenewalStatus().reloginBy)
        assertEquals(10, earlier.daysUntilRelogin(issued, java.time.ZoneOffset.UTC))
        assertEquals(-1, earlier.daysUntilRelogin(issued + 11 * day, java.time.ZoneOffset.UTC))
    }
    @Test fun jwtExpiry() {
        assertEquals(1_700_000_000_000L, RenewalStatus.jwtExpiry(jwt("""{"exp":1700000000}""")))
        assertEquals(null, RenewalStatus.jwtExpiry("opaque-token"))
        assertEquals(null, RenewalStatus.jwtExpiry(jwt("""{"sub":"x"}""")))
        assertEquals(null, RenewalStatus.jwtExpiry(null))
    }
}

class RedactorTest {
    @Test fun masksSecrets() {
        val out = Redactor.redact(
            "Authorization: Bearer abc.def-123 GET https://h.example/p/record/9?cursor=ZZ&fields=a body " +
                """{"access_token":"AT1","refresh_token":"RT1","expires_in":3600} code=CODE1&state=S1 eyJhbGciOi.eyJzdWIiOiIx.sig"""
        )
        for (secret in listOf("abc.def", "AT1", "RT1", "CODE1", "S1", "ZZ", "eyJhbGciOi", "fields=a")) assertFalse(secret + " leaked: " + out, out.contains(secret))
        assertTrue(out.contains("expires_in"))
        assertTrue(out.contains("https://h.example/p/record/9"))
    }
    @Test fun stripQuery() {
        assertEquals("https://h.example/a", Redactor.stripQuery("https://h.example/a?code=1#x"))
    }
}
