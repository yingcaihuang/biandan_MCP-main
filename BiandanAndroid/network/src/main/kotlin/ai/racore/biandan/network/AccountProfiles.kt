package ai.racore.biandan.network
import ai.racore.biandan.core.AccountProfile
import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.OAuthConfig
import ai.racore.biandan.core.string
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
/** Swift: AccountProfile.from(userInfo:) and AccountAvatar's https-only rule. */
object AccountProfiles {
    /** Only absolute https URLs with a host are kept; anything else is treated as "no avatar". */
    fun httpsOnly(url: String?): String? {
        val text = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parsed = text.toHttpUrlOrNull() ?: return null
        return if (parsed.isHttps) text else null
    }
    /** GOpen.User.getInfo reply: displayName and headPictureURL. Null without a display name. */
    fun fromUserInfo(reply: JsonObject): AccountProfile? {
        val name = reply.string("displayName")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return AccountProfile(name, httpsOnly(reply.string("headPictureURL")))
    }
}
/** Swift: AccountProfileFetcher. A read-only query; the token travels in the form body and is never logged. */
class AccountProfileClient(
    private val transport: HttpTransport = HttpTransport(diag = { AvatarDiag.log("getInfo $it") }),
    private val url: String = OAuthConfig.USER_INFO_URL,
) {
    /** Returns null when the account has no display name. Throws [CloudException] on transport or status errors. */
    fun fetch(accessToken: String): AccountProfile? {
        val form = "access_token=" + java.net.URLEncoder.encode(accessToken, "UTF-8") + "&getNickName=1"
        AvatarDiag.log("getInfo start")
        val reply = try {
            transport.requestJson("POST", url, mapOf("Accept" to "application/json"), form, "application/x-www-form-urlencoded")
        } catch (e: Exception) {
            AvatarDiag.log("getInfo failed " + AvatarDiag.describe(e))
            throw e
        }
        val raw = reply.string("headPictureURL")
        val kept = AccountProfiles.httpsOnly(raw)
        AvatarDiag.log("getInfo hasDisplayName=${reply.containsKey("displayName")} hasHeadPictureURL=${reply.containsKey("headPictureURL")} " +
            "origin=${AvatarDiag.origin(raw)} httpsOnlyDropped=${raw != null && kept == null}")
        return AccountProfiles.fromUserInfo(reply)
    }
}
