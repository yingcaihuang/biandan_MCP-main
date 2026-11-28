package ai.racore.biandan.avatar
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
/** Downloads https avatars with OkHttp, decodes them down to the display size and caches them in memory and under cacheDir. */
class AvatarCache(context: Context, private val client: OkHttpClient = ai.racore.biandan.network.HttpTransport.defaultClient()) {
    private val dir = File(context.cacheDir, "avatars")
    private val memory = object : LruCache<String, Bitmap>(8) {}
    fun load(url: String, targetPx: Int): Bitmap? {
        if (!isAllowed(url)) return null
        val key = key(url)
        memory.get("$key@$targetPx")?.let { return it }
        val file = File(dir, key)
        val bytes = try {
            if (file.isFile) file.readBytes() else download(url)?.also { dir.mkdirs(); file.writeBytes(it) }
        } catch (e: Exception) { ai.racore.biandan.network.AvatarDiag.log("image failed " + ai.racore.biandan.network.AvatarDiag.describe(e)); null } ?: return null
        val bitmap = decode(bytes, targetPx)
        ai.racore.biandan.network.AvatarDiag.log("image bytes=${bytes.size} decoded=${bitmap?.let { "${it.width}x${it.height}" } ?: "null"}")
        if (bitmap == null) { file.delete(); return null }
        memory.put("$key@$targetPx", bitmap)
        return bitmap
    }
    fun clear() { memory.evictAll(); dir.deleteRecursively() }
    private fun download(url: String): ByteArray? {
        client.newCall(Request.Builder().url(url).header("Accept", "image/*").build()).execute().use { r ->
            val chain = generateSequence(r) { it.priorResponse }.toList().reversed().joinToString(" -> ") { "${it.code} ${ai.racore.biandan.network.AvatarDiag.origin(it.request.url.toString())}" }
            ai.racore.biandan.network.AvatarDiag.log("image http chain=$chain type=${r.header("Content-Type")} location=${ai.racore.biandan.network.AvatarDiag.origin(r.header("Location"))} len=${r.body?.contentLength()}")
            if (!r.isSuccessful) return null
            val body = r.body ?: return null
            if (body.contentLength() > MAX_BYTES) return null
            val data = readUpTo(body.source(), MAX_BYTES + 1)
            return data.takeIf { it.size <= MAX_BYTES }
        }
    }
    companion object {
    /** At most [limit] bytes. (A BufferedSource.readByteArray(Long) extension would be shadowed by the member that demands exactly that many.) */
    fun readUpTo(source: okio.BufferedSource, limit: Long): ByteArray {
        val buf = okio.Buffer()
        while (buf.size < limit && source.read(buf, 8192) != -1L) { }
        return buf.readByteArray()
    }
        const val MAX_BYTES = 4L * 1024 * 1024
        fun isAllowed(url: String) = ai.racore.biandan.network.AccountProfiles.httpsOnly(url) != null
        /** File name for the disk cache: SHA-256 of the URL, so the URL itself never appears on disk. */
        fun key(url: String): String = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        /** Power-of-two subsampling so the decoded image is still at least [target] on its short side. */
        fun sampleSize(width: Int, height: Int, target: Int): Int {
            if (width <= 0 || height <= 0 || target <= 0) return 1
            var s = 1
            val short = minOf(width, height)
            while (short / (s * 2) >= target) s *= 2
            return s
        }
        fun decode(bytes: ByteArray, targetPx: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0) return null
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, targetPx) }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }
    }
}
