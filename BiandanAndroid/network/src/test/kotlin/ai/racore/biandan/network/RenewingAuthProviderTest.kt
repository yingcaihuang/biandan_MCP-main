package ai.racore.biandan.network

import ai.racore.biandan.core.AuthException
import ai.racore.biandan.core.OAuthRequest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Loopback only. All tokens here are made-up test strings. */
class RenewingAuthProviderTest {
    private lateinit var server: MockWebServer
    private var now = 1_000_000L
    private val store = InMemoryCredentialStore(StoredCredential("test-refresh-0", null, 500L))

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.shutdown() }

    private fun provider(s: CredentialStore = store) = RenewingAuthProvider(
        s,
        TokenRenewer(HttpTransport(), server.url("/v1/refresh").toString(), server.url("/v1/device").toString()),
        clock = { now },
    )
    private fun reply(access: String, expires: Int = 3600, refresh: String? = null, grant: String? = "test-grant-1"): MockResponse {
        val parts = mutableListOf("\"access_token\":\"$access\"", "\"expires_in\":$expires")
        refresh?.let { parts += "\"refresh_token\":\"$it\"" }
        grant?.let { parts += "\"device_grant\":\"$it\"" }
        return MockResponse().setBody("{" + parts.joinToString(",") + "}")
    }

    @Test fun firstRenewalUsesDeviceThenRefreshWithGrant() {
        server.enqueue(reply("test-access-1"))
        val p = provider()
        assertEquals("test-access-1", p.accessToken())
        val first = server.takeRequest()
        assertEquals("/v1/device", first.path); assertNull(first.getHeader("Authorization"))
        assertTrue(first.body.readUtf8().contains("test-refresh-0"))
        assertEquals("test-grant-1", store.load()!!.deviceGrant)

        now += 3_600_000
        server.enqueue(reply("test-access-2"))
        assertEquals("test-access-2", p.accessToken())
        val second = server.takeRequest()
        assertEquals("/v1/refresh", second.path); assertEquals("Bearer test-grant-1", second.getHeader("Authorization"))
    }

    @Test fun refreshNeededDecisionUsesEarlyExpiry() {
        server.enqueue(reply("test-access-1", expires = 3600))
        val p = provider()
        p.accessToken()
        now += 3_539_000                      // 3600s minus min(60, 360)=60s early => valid until +3540s
        assertEquals("test-access-1", p.accessToken()); assertEquals(1, server.requestCount)
        now += 2_000                          // past the early expiry
        server.enqueue(reply("test-access-2"))
        assertEquals("test-access-2", p.accessToken()); assertEquals(2, server.requestCount)

        server.enqueue(reply("test-access-3", expires = 100))   // 10% = 10s early
        now += 3_600_000
        p.accessToken()
        now += 89_000; assertEquals("test-access-3", p.accessToken())
        assertEquals(3, server.requestCount)
    }

    @Test fun rejectedTokenForcesRenewal() {
        server.enqueue(reply("test-access-1")); server.enqueue(reply("test-access-2"))
        val p = provider()
        val t1 = p.accessToken()
        assertEquals("test-access-2", p.accessToken(rejected = t1))
        assertEquals("test-access-2", p.accessToken(rejected = t1))   // someone already renewed: no third call
        assertEquals(2, server.requestCount)
    }

    @Test fun concurrentCallersShareOneRenewal() {
        val hits = java.util.concurrent.atomic.AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                hits.incrementAndGet()
                return reply("test-access-1").setBodyDelay(300, TimeUnit.MILLISECONDS)
            }
        }
        val p = provider()
        val pool = Executors.newFixedThreadPool(8)
        val go = CountDownLatch(1)
        val futures = (1..8).map { pool.submit<String> { go.await(); p.accessToken() } }
        go.countDown()
        assertEquals(setOf("test-access-1"), futures.map { it.get(10, TimeUnit.SECONDS) }.toSet())
        pool.shutdown()
        assertEquals(1, hits.get())
    }

    @Test fun reauthorizationRequiredClearsStore() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"reauthorization_required"}"""))
        val p = provider()
        try { p.accessToken(); fail() } catch (e: AuthException.ReauthorizationRequired) { }
        assertNull(store.load()); assertFalse(p.isSignedIn)
        try { p.accessToken(); fail() } catch (e: AuthException.NotSignedIn) { }
    }

    @Test fun transientFailuresKeepCredentials() {
        for (code in listOf(401, 403, 429, 503)) {
            server.enqueue(MockResponse().setResponseCode(code).setBody("""{"error":"other"}"""))
            val p = provider()
            try { p.accessToken(); fail() } catch (e: AuthException.RenewalUnavailable) { assertEquals(code, e.status) }
            assertTrue("credentials kept after $code", store.load() != null)
        }
        val p = provider(); 
        server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_START))
        try { p.accessToken(); fail() } catch (e: AuthException.RenewalUnavailable) { assertNull(e.status) }
        assertTrue(store.load() != null)
    }

    @Test fun replyWithoutDeviceGrantIsRejected() {
        server.enqueue(reply("test-access-1", grant = null))
        try { provider().accessToken(); fail() } catch (e: AuthException.InvalidResponse) { }
    }

    @Test fun invalidTokensAreRejected() {
        assertFalse(RenewingAuthProvider.isValidToken("has space")); assertFalse(RenewingAuthProvider.isValidToken(""))
        assertFalse(RenewingAuthProvider.isValidToken(null)); assertTrue(RenewingAuthProvider.isValidToken("abc.DEF-1_2"))
        server.enqueue(reply("bad token"))
        try { provider().accessToken(); fail() } catch (e: AuthException.InvalidResponse) { }
    }

    @Test fun rotatedRefreshTokenRestartsClockAndIsSaved() {
        server.enqueue(reply("test-access-1", refresh = "test-refresh-1"))
        provider().accessToken()
        val saved = store.load()!!
        assertEquals("test-refresh-1", saved.refreshToken); assertEquals(now, saved.refreshIssuedAt)
        val oldIssued = saved.refreshIssuedAt
        now += 3_600_000
        server.enqueue(reply("test-access-2"))      // no refresh_token => keep issuedAt
        provider().also { it.accessToken() }
        assertEquals(oldIssued, store.load()!!.refreshIssuedAt)
    }

    @Test fun signInExchangeThenStatusAndSignOut() {
        server.enqueue(MockResponse().setBody(
            """{"access_token":"test-access-1","refresh_token":"test-refresh-9","expires_in":3600,"id_token":"e30.${
                java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("""{"nickname":"Tester"}""".toByteArray())
            }.sig"}"""
        ))
        val empty = InMemoryCredentialStore()
        val p = provider(empty)
        assertFalse(p.isSignedIn)
        val req = OAuthRequest.withValues("v".repeat(43), "biandan-local-v1.abc")
        val reply = OAuthTokenClient(HttpTransport(), server.url("/token").toString()).exchange(req, "test-code")
        val sent = server.takeRequest()
        assertEquals("POST", sent.method); assertTrue(sent.getHeader("Content-Type")!!.startsWith("application/x-www-form-urlencoded"))
        val form = sent.body.readUtf8()
        assertTrue(form.contains("code=test-code") && form.contains("code_verifier="))
        val profile = p.completeSignIn(reply)
        assertEquals("Tester", profile.displayName)
        assertTrue(p.isSignedIn); assertEquals("test-access-1", p.accessToken())
        assertEquals(1, server.requestCount)         // no renewal call: token is live
        val st = p.renewalStatus()
        assertEquals(now + 3_600_000 - 60_000, st.nextRenewalAt); assertEquals(now, st.refreshIssuedAt)
        p.signOut()
        assertNull(empty.load()); assertFalse(p.isSignedIn); assertNull(p.renewalStatus().nextRenewalAt)
    }

    @Test fun storedCredentialJsonRoundTripAndMaskedToString() {
        val c = StoredCredential("test-refresh", "test-grant", 42L)
        assertEquals(c, StoredCredential.fromJson(c.toJson()))
        assertTrue(c.toJson().contains("\"refresh_token\""))
        assertFalse(c.toString().contains("test-refresh"))
        assertNull(StoredCredential.fromJson("not json"))
    }
}
