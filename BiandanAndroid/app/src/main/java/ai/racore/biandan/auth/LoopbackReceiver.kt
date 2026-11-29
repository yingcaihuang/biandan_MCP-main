package ai.racore.biandan.auth
import ai.racore.biandan.core.CallbackMatcher
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
/**
 * Second login path: while the app is in the foreground and the user is in the browser, listen on 127.0.0.1:42681 for the
 * redirect. Only a request to the exact path with a loopback Host header is accepted; the state check happens later in
 * [AuthController.submit]. [close] must be called when the screen goes away.
 */
class LoopbackReceiver {
    @Volatile private var server: ServerSocket? = null
    /** Blocks until a matching request arrives, [timeoutMs] passes (returns null) or [close] is called (returns null). */
    fun await(timeoutMs: Int = 180_000): String? {
        val s = try { ServerSocket(CallbackMatcher.LOOPBACK_PORT, 4, InetAddress.getByName(CallbackMatcher.LOOPBACK_HOST)) } catch (e: Exception) { return null }
        server = s
        s.soTimeout = 1000
        val deadline = System.currentTimeMillis() + timeoutMs
        try {
            while (!s.isClosed && System.currentTimeMillis() < deadline) {
                val socket = try { s.accept() } catch (e: SocketTimeoutException) { continue } catch (e: Exception) { return null }
                socket.use {
                    it.soTimeout = 3000
                    val reader = it.getInputStream().bufferedReader()
                    val line = reader.readLine() ?: return@use
                    val headers = generateSequence { reader.readLine() }.takeWhile { h -> h.isNotEmpty() }.toList()
                    val host = headers.firstOrNull { h -> h.startsWith("Host:", true) }?.substringAfter(':')?.trim()
                    val parts = line.split(' ')
                    val url = "http://${CallbackMatcher.LOOPBACK_HOST}:${CallbackMatcher.LOOPBACK_PORT}" + (parts.getOrNull(1) ?: "")
                    val ok = parts.getOrNull(0) == "GET" && host == "${CallbackMatcher.LOOPBACK_HOST}:${CallbackMatcher.LOOPBACK_PORT}" && CallbackMatcher.matches(url)
                    val body = if (ok) "<html><body>可以回到便单了。</body></html>" else "not found"
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    it.getOutputStream().apply {
                        write("HTTP/1.1 ${if (ok) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(bytes); flush()
                    }
                    if (ok) return url
                }
            }
        } finally { s.close(); server = null }
        return null
    }
    fun close() { try { server?.close() } catch (_: Exception) { } }
}
