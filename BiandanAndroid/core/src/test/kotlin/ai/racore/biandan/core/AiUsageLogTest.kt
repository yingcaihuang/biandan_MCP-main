package ai.racore.biandan.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AiUsageLogTest {
    private fun rec(at: Long, ok: Boolean = true) = AiUsageRecord(at, "deepseek-v4-flash", "api.deepseek.com", AiUsageTrigger.MANUAL, 1500, 10, 4, 6, 20, 99, if (ok) 3 else 0, ok, if (ok) null else "AI 响应超时", if (ok) 0.0001 else null)

    @Test fun roundTripsThroughTheFileAndKeepsTheNewest() {
        val dir = java.nio.file.Files.createTempDirectory("usage").toFile()
        val file = File(dir, "ai-usage.json")
        val log = AiUsageLog(file, limit = 3)
        for (i in 1..5) log.append(rec(i.toLong(), ok = i != 2))
        assertEquals(listOf(3L, 4L, 5L), log.all().map { it.atMillis })
        val reloaded = AiUsageLog(file, limit = 3).all()
        assertEquals(log.all(), reloaded)
        log.clear()
        assertTrue(AiUsageLog(file).all().isEmpty())
        dir.deleteRecursively()
    }

    @Test fun savedFileHoldsNoRequestOrReplyText() {
        val text = AiUsageLog.encode(listOf(rec(1)))
        assertFalse(text.contains("明天")); assertEquals(listOf(rec(1)), AiUsageLog.decode(text))
        assertTrue(AiUsageLog.decode("not json").isEmpty())
    }

    @Test fun memoryOnlyLogWorks() {
        val log = AiUsageLog(null); log.append(rec(7)); assertEquals(1, log.all().size)
    }
}
