package ai.racore.biandan.core

import java.security.MessageDigest
import java.util.Base64

/** Swift: Auth/OAuthFlow.swift PKCE and Cloud/HTTPTransport.swift form encoding (pure parts only). */
object Pkce {
    fun base64Url(data: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(data)
    fun challenge(verifier: String): String = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.UTF_8)))
}

object FormEncoding {
    /** application/x-www-form-urlencoded: unreserved kept, space -> '+', everything else %XX of UTF-8 bytes. */
    fun escape(text: String): String {
        val sb = StringBuilder()
        for (b in text.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            when {
                c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
                    c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code -> sb.append(c.toChar())
                c == ' '.code -> sb.append('+')
                else -> sb.append("%%%02X".format(c))
            }
        }
        return sb.toString()
    }

    fun encode(pairs: List<Pair<String, String>>): String = pairs.joinToString("&") { escape(it.first) + "=" + escape(it.second) }
}
