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
