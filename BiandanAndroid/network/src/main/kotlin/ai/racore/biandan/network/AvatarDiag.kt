package ai.racore.biandan.network

/** Redacted avatar diagnostics. Messages carry stages, status codes, key names and scheme+host only; never tokens, paths, names or ids. */
object AvatarDiag {
    @Volatile var sink: ((String) -> Unit)? = null
    fun log(msg: String) { sink?.invoke(msg) }
    fun safe(s: String): String = s.filter { it.isLetterOrDigit() || it in "_.-" }.take(40)
    /** scheme://host only; null for anything unparsable. */
    fun origin(url: String?): String? {
        val u = url?.trim()?.let { with(okhttp3.HttpUrl.Companion) { it.toHttpUrlOrNull() } } ?: return null
        return u.scheme + "://" + u.host
    }
    fun describe(e: Throwable): String = e.javaClass.simpleName + (e.message?.let { ": " + it.replace(Regex("https?://\\S+"), "<url>").replace(Regex("access_token=[^&\\s]+"), "<token>").take(80) } ?: "")
}
