package ai.racore.biandan.network
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class AvatarDiagTest {
    @Test fun originKeepsOnlySchemeAndHost() {
        assertEquals("https://img.example.invalid", AvatarDiag.origin("https://img.example.invalid/a/b.png?token=x"))
        assertNull(AvatarDiag.origin("not a url"))
        assertNull(AvatarDiag.origin(null))
    }
    @Test fun describeStripsUrlsAndTokens() {
        val d = AvatarDiag.describe(java.io.IOException("failed https://h.example.invalid/p?q=1 access_token=SECRET&x=1"))
        assertFalse(d.contains("h.example.invalid")); assertFalse(d.contains("SECRET"))
    }
    @Test fun fetchLogsOnlyKeyNamesAndOrigin() {
        MockWebServer().use { s ->
            s.enqueue(MockResponse().setBody("""{"displayName":"Zed Person","headPictureURL":"http://img.example.invalid/x.png"}"""))
            s.start()
            val logs = mutableListOf<String>()
            AvatarDiag.sink = { logs += it }
            try {
                val p = AccountProfileClient(url = s.url("/rest.php").toString(), transport = HttpTransport(diag = { AvatarDiag.log("getInfo $it") })).fetch("TOK")
                assertNull(p!!.avatarUrl)  // http avatar is dropped
            } finally { AvatarDiag.sink = null }
            val all = logs.joinToString("\n")
            assertTrue(all.contains("httpsOnlyDropped=true")); assertTrue(all.contains("keys=displayName,headPictureURL"))
            assertFalse(all.contains("Zed")); assertFalse(all.contains("TOK")); assertFalse(all.contains("x.png"))
        }
    }
}
