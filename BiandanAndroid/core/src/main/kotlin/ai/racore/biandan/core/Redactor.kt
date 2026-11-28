package ai.racore.biandan.core

/**
 * Masks secrets before anything is logged or exported: bearer tokens, JWTs, secret-bearing fields
 * (JSON, form or query style), and drops the query string of URLs. Never log without passing text through here.
 */
object Redactor {
    private const val MASK = "***"
    private val keys = "access_token|refresh_token|id_token|device_grant|code_verifier|code|state|client_secret|password|" +
        "authorization|userId|user_id|openId|open_id|unionId|union_id|sub|cursor"
    private val bearer = Regex("(?i)\\b(Bearer|Basic)\\s+[^\\s\"',;]+")
    private val authHeader = Regex("(?i)(Authorization\\s*[:=]\\s*)(?:(?:Bearer|Basic)\\s+)?[^\\s\"',;]+")
    private val jsonField = Regex("(?i)(\"(?:$keys)\"\\s*:\\s*)(\"[^\"]*\"|[^,}\\s]+)")
    private val formField = Regex("(?i)([?&#;\\s]|^)((?:$keys)=)[^&#\\s\"']*")
    private val jwt = Regex("\\beyJ[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]*")
    private val urlQuery = Regex("(https?://[^\\s\"'<>?#]*)\\?[^\\s\"'<>#]*")

    /** `scheme://host/path` without query or fragment. */
    fun stripQuery(url: String): String = url.substringBefore('#').substringBefore('?')

    fun redact(text: String): String {
        var t = text
        t = authHeader.replace(t) { it.groupValues[1] + MASK }
        t = bearer.replace(t) { it.groupValues[1] + " " + MASK }
        t = jwt.replace(t, MASK)
        t = jsonField.replace(t) { it.groupValues[1] + "\"" + MASK + "\"" }
        t = urlQuery.replace(t) { it.groupValues[1] + "?" + MASK }
        t = formField.replace(t) { it.groupValues[1] + it.groupValues[2] + MASK }
        return t
    }
}
