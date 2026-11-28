package ai.racore.biandan.network
import ai.racore.biandan.core.CloudException
import ai.racore.biandan.core.Jsons
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.Base64
/** Made-up data only; MockWebServer on loopback. */
class AccountProfilesTest {
    private lateinit var server: MockWebServer
    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.shutdown() }
    private fun jwt(claims: String) = "h." + Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toByteArray()) + ".s"
    @Test fun idTokenReadsNameAndHttpsPicture() {
        val p = IdToken.profile(jwt("""{"nickname":"小明","picture":"https://img.example.invalid/a.png"}"""))!!
        assertEquals("小明", p.displayName)
        assertEquals("https://img.example.invalid/a.png", p.avatarUrl)
    }
    @Test fun idTokenRejectsNonHttpsAndFallsBackAcrossNameClaims() {
        val p = IdToken.profile(jwt("""{"display_name":"","name":"Ann","picture":"http://img.example.invalid/a.png"}"""))!!
        assertEquals("Ann", p.displayName)
        assertNull(p.avatarUrl)
        assertNull(IdToken.profile(jwt("""{"picture":"https://img.example.invalid/a.png"}""")))
        assertNull(IdToken.profile("not-a-jwt"))
        assertNull(IdToken.profile(null))
    }
    @Test fun userInfoParsing() {
        fun parse(s: String) = AccountProfiles.fromUserInfo(Jsons.parseObject(s)!!)
        assertEquals("Bo", parse("""{"displayName":" Bo ","headPictureURL":"https://x.example.invalid/p.jpg"}""")!!.displayName)
        assertNull(parse("""{"displayName":"Bo","headPictureURL":""}""")!!.avatarUrl)
        assertNull(parse("""{"displayName":"Bo","headPictureURL":"ftp://x/p"}""")!!.avatarUrl)
        assertNull(parse("""{"displayName":"Bo","headPictureURL":"javascript:alert(1)"}""")!!.avatarUrl)
        assertNull(parse("""{"displayName":"Bo"}""")!!.avatarUrl)
        assertNull(parse("""{"displayName":"  ","headPictureURL":"https://x.example.invalid/p.jpg"}"""))
        assertNull(parse("""{}"""))
    }
    @Test fun clientPostsFormWithTokenAndParsesReply() {
        server.enqueue(MockResponse().setBody("""{"displayName":"Cy","headPictureURL":"https://x.example.invalid/c.png"}"""))
        val p = AccountProfileClient(url = server.url("/rest.php?nsp_svc=GOpen.User.getInfo").toString()).fetch("tok+en/1")!!
        assertEquals("Cy", p.displayName)
        val r = server.takeRequest()
        assertEquals("POST", r.method)
        assertEquals("/rest.php?nsp_svc=GOpen.User.getInfo", r.path)
        assertEquals("access_token=tok%2Ben%2F1&getNickName=1", r.body.readUtf8())
        assertTrue(r.getHeader("Content-Type")!!.startsWith("application/x-www-form-urlencoded"))
    }
    @Test fun clientFailureThrowsWithoutLeakingToken() {
        server.enqueue(MockResponse().setResponseCode(503))
        val e = assertThrows(CloudException::class.java) { AccountProfileClient(url = server.url("/x").toString()).fetch("secret-token") }
        assertFalse(e.message!!.contains("secret-token"))
        server.enqueue(MockResponse().setBody("""{"error":"1101"}"""))
        assertThrows(CloudException::class.java) { AccountProfileClient(url = server.url("/x").toString()).fetch("t") }
    }
}
