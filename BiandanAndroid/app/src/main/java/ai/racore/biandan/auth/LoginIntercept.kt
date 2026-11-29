package ai.racore.biandan.auth
import ai.racore.biandan.core.CallbackMatcher
/**
 * Pure decision used by the login WebView: is this navigation the registered redirect (or the loopback URL)?
 * When it is, the WebView must not load it (the page would only consume the one-time code) and the URL goes to the controller.
 */
object LoginIntercept {
    fun callbackOrNull(url: String?): String? = url?.takeIf { CallbackMatcher.matches(it) }
}
