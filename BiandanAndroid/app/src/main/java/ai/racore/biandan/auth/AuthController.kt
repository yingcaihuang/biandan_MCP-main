package ai.racore.biandan.auth
import ai.racore.biandan.core.AccountProfile
import ai.racore.biandan.core.AuthException
import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.OAuthRequest
import ai.racore.biandan.core.Redactor
import ai.racore.biandan.network.OAuthTokenClient
import ai.racore.biandan.network.RenewingAuthProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.JsonObject
/** Exchanges the authorization code for tokens (the real one is [OAuthTokenClient]). */
fun interface CodeExchanger { fun exchange(request: OAuthRequest, code: String): JsonObject }
sealed interface LoginState {
    object Idle : LoginState
    /** Waiting for the user to finish the provider page; [url] is what to open. */
    class Authorizing(val url: String) : LoginState
    object Exchanging : LoginState
    class Done(val profile: AccountProfile) : LoginState
    class Failed(val message: String) : LoginState
}
/**
 * One login attempt at a time. The verifier and state live only in this object. Every path (WebView, browser + loopback,
 * pasted link or code) ends in [submit]; the pending request is consumed on the first submit so a code is never replayed.
 */
class AuthController(
    private val provider: RenewingAuthProvider,
    private val exchanger: CodeExchanger,
    private val newRequest: () -> OAuthRequest = { OAuthRequest.create() },
) {
    @Volatile private var pending: OAuthRequest? = null
    @Volatile var state: LoginState = LoginState.Idle
        private set
    var onChange: (LoginState) -> Unit = {}
    private fun set(s: LoginState) { state = s; onChange(s) }
    /** Starts a new attempt and returns the authorization URL. */
    fun begin(): String {
        val request = newRequest()
        pending = request
        set(LoginState.Authorizing(request.authorizationUrl))
        return request.authorizationUrl
    }
    fun cancel() { pending = null; set(LoginState.Idle) }
    /** [input] is a callback URL (query or fragment) or a bare code. Returns the profile on success. */
    suspend fun submit(input: String): AccountProfile? {
        val request = pending
        if (request == null) { set(LoginState.Failed("请先点击登录按钮开始授权")); return null }
        val code = try { request.codeFromCallback(input) } catch (e: AuthException) {
            // A bad paste keeps the attempt alive so the user can correct it; a denial ends it.
            if (e is AuthException.Denied) pending = null
            set(LoginState.Failed(message(e)))
            return null
        }
        pending = null
        set(LoginState.Exchanging)
        return try {
            val reply = runInterruptible(Dispatchers.IO) { exchanger.exchange(request, code) }
            val profile = provider.completeSignIn(reply)
            set(LoginState.Done(profile))
            profile
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            set(LoginState.Failed(message(e)))
            null
        }
    }
    companion object {
        fun message(e: Throwable): String = when (e) {
            is AuthException.Denied -> "授权被取消或被拒绝"
            is AuthException.InvalidResponse -> "回调内容无效：" + Redactor.redact(e.message ?: "")
            is AuthException.RenewalUnavailable -> "续期服务暂不可用（${e.status ?: "网络"}），请稍后重试"
            is CloudException -> if (e.isNetwork) "网络不可用，请检查网络后重试" else "登录服务返回错误（${e.status ?: "?"}），请重新登录"
            else -> "登录失败：" + Redactor.redact(e.message ?: e.javaClass.simpleName)
        }
        fun real(provider: RenewingAuthProvider) = AuthController(provider, CodeExchanger { r, c -> OAuthTokenClient().exchange(r, c) })
    }
}
