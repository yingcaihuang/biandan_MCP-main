package ai.racore.biandan.network

import ai.racore.biandan.core.AccountProfile
import ai.racore.biandan.core.Jsons
import ai.racore.biandan.core.string
import java.util.Base64

/** Swift: AccountProfile.from(idToken:). Reads display claims only; the signature is not verified. */
object IdToken {
    fun profile(idToken: String?): AccountProfile? {
        val parts = idToken?.split('.') ?: return null
        if (parts.size < 2) return null
        val claims = try {
            Jsons.parseObject(String(Base64.getUrlDecoder().decode(parts[1].trimEnd('=')), Charsets.UTF_8))
        } catch (e: IllegalArgumentException) { null } ?: return null
        val name = listOf("display_name", "nickname", "name", "email").firstNotNullOfOrNull { k ->
            claims.string(k)?.takeIf { it.isNotEmpty() }
        } ?: return null
        return AccountProfile(name, AccountProfiles.httpsOnly(claims.string("picture")))
    }
}
