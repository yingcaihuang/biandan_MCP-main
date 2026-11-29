package ai.racore.biandan
import ai.racore.biandan.auth.AuthController
import ai.racore.biandan.auth.CodeExchanger
import ai.racore.biandan.auth.LoginIntercept
import ai.racore.biandan.auth.LoginState
import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.OAuthRequest
import ai.racore.biandan.core.RecordKind
import ai.racore.biandan.network.InMemoryCredentialStore
import ai.racore.biandan.network.RenewingAuthProvider
import ai.racore.biandan.session.DiagnosticsInfo
import ai.racore.biandan.session.DiagnosticsText
import ai.racore.biandan.session.Mode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class LoginInterceptTest {
    @Test fun registeredRedirectIsIntercepted() {
        assertNotNull(LoginIntercept.callbackOrNull("https://www.biandangroup.com/#/biandan_online?code=abc&state=biandan-local-v1.x"))
    }
    @Test fun loopbackIsIntercepted() {
        assertNotNull(LoginIntercept.callbackOrNull("http://127.0.0.1:42681/biandan/callback?code=abc"))
    }
    @Test fun otherPagesAreNot() {
        assertNull(LoginIntercept.callbackOrNull("https://oauth-login.cloud.huawei.com/oauth2/v3/authorize?x=1"))
        assertNull(LoginIntercept.callbackOrNull("https://www.biandangroup.com/#/other"))
        assertNull(LoginIntercept.callbackOrNull("http://127.0.0.1:9999/biandan/callback"))
        assertNull(LoginIntercept.callbackOrNull(null))
    }
}

class AuthControllerTest {
    private val state = "biandan-local-v1.teststate"
    private fun reply() = JsonObject(mapOf(
        "access_token" to JsonPrimitive("fake-access"), "refresh_token" to JsonPrimitive("fake-refresh"),
        "device_grant" to JsonPrimitive("fake-grant"), "expires_in" to JsonPrimitive(3600),
    ))
    private fun controller(store: InMemoryCredentialStore, ex: CodeExchanger) =
        AuthController(RenewingAuthProvider(store), ex) { OAuthRequest.withValues("fake-verifier", state) }

    @Test fun successStoresCredentialAndReportsDone() = runBlocking {
        val store = InMemoryCredentialStore()
        var seenCode: String? = null
        val c = controller(store) { _, code -> seenCode = code; reply() }
        c.begin()
        assertNotNull(c.submit("https://www.biandangroup.com/#/biandan_online?code=thecode&state=$state"))
        assertEquals("thecode", seenCode)
        assertTrue(c.state is LoginState.Done)
        assertEquals(1, store.saves)
    }
    @Test fun pendingRequestIsConsumedSoCodeCannotBeReplayed() = runBlocking {
        var calls = 0
        val c = controller(InMemoryCredentialStore()) { _, _ -> calls++; reply() }
        c.begin()
        c.submit("barecode")
        assertNull(c.submit("barecode"))
        assertEquals(1, calls)
        assertTrue(c.state is LoginState.Failed)
    }
    @Test fun submitWithoutBeginFails() = runBlocking {
        val c = controller(InMemoryCredentialStore()) { _, _ -> reply() }
        assertNull(c.submit("code"))
        assertTrue(c.state is LoginState.Failed)
    }
    @Test fun stateMismatchKeepsAttemptAndDoesNotExchange() = runBlocking {
        var calls = 0
        val c = controller(InMemoryCredentialStore()) { _, _ -> calls++; reply() }
        c.begin()
        assertNull(c.submit("https://www.biandangroup.com/#/biandan_online?code=x&state=biandan-local-v1.other"))
        assertEquals(0, calls)
        assertNotNull(c.submit("goodcode")) // the user can correct the paste
    }
    @Test fun deniedEndsAttempt() = runBlocking {
        val c = controller(InMemoryCredentialStore()) { _, _ -> reply() }
        c.begin()
        assertNull(c.submit("https://www.biandangroup.com/#/biandan_online?error=access_denied"))
        assertNull(c.submit("goodcode"))
    }
    @Test fun exchangeFailureLeavesNoCredential() = runBlocking {
        val store = InMemoryCredentialStore()
        val c = controller(store) { _, _ -> throw CloudException("down", isNetwork = true) }
        c.begin()
        assertNull(c.submit("goodcode"))
        assertNull(store.load())
        assertTrue((c.state as LoginState.Failed).message.contains("网络"))
    }
}

class DiagnosticsTextTest {
    @Test fun rendersCountsAndNoSecrets() {
        val text = DiagnosticsText.render(DiagnosticsInfo(
            Mode.Real, "某昵称", "0.1.0 (debug)", 1_700_000_000_000, mapOf(RecordKind.TASK to 12), mapOf(RecordKind.TASK to 12),
            0, "HTTP 503", 1_700_000_000_000, false, 150, "ENQUEUED",
        ))
        assertTrue(text.contains("待办: 云端拉取 12，本机 12"))
        assertTrue(text.contains("云端写入开关: 关"))
        assertFalse(text.contains("某昵称"))
        assertFalse(text.contains("token", ignoreCase = true))
    }
}
