package ai.racore.biandan.core

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class UsageStatsTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 3, 10)!!
    private fun at(day: Int, hour: Int = 12) = java.time.ZonedDateTime.of(2026, 3, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun rec(day: Int, ok: Boolean = true, model: String = "deepseek-v4-flash", ms: Int = 2000, error: String? = null) =
        AiUsageRecord(at(day), model, "api.deepseek.com", AiUsageTrigger.QUICK_ADD, ms, 1000, 0, 1000, 200, 50, if (ok) 2 else 0, ok, error, 0.001)

    @Test fun percentileAndFormats() {
        assertEquals(10.0, UsageStats.percentile(listOf(1.0, 2.0, 3.0, 10.0), 0.95)!!, 0.0)
        assertNull(UsageStats.percentile(emptyList(), 0.5))
        assertEquals("1.2 万", UsageFormat.tokens(12_345)); assertEquals("999", UsageFormat.tokens(999))
        assertEquals("—", UsageFormat.percent(null)); assertEquals("67%", UsageFormat.percent(2.0 / 3))
        assertEquals("$0.0004", UsageFormat.cost(0.0004)); assertEquals("$1.50", UsageFormat.cost(1.5))
    }

    @Test fun pricingOnlyForDeepSeekAndDoublesAtPeak() {
        val usage = AiTokenUsage(prompt = 1_000_000, completion = 0, cacheHit = 0, cacheMiss = 1_000_000)
        val offPeak = java.time.ZonedDateTime.of(2026, 3, 10, 16, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        val peak = java.time.ZonedDateTime.of(2026, 3, 10, 2, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        assertEquals(0.15, AiPricing.cost("deepseek-v4-flash", "api.deepseek.com", usage, offPeak)!!, 1e-9)
        assertEquals(0.30, AiPricing.cost("deepseek-v4-flash", "api.deepseek.com", usage, peak)!!, 1e-9)
        assertNull(AiPricing.cost("gpt-x", "api.openai.com", usage, offPeak))
    }

    @Test fun aiSummaryCountsInsideTheRangeOnly() {
        val s = UsageStats.ai(
            listOf(rec(10), rec(9, ok = false, error = "AI 响应超时，稍后再试"), rec(8, ms = 4000), rec(1)), StatsRange.WEEK, today, 0, zone,
        )
        assertEquals(3, s.calls); assertEquals(2, s.successes); assertEquals(1, s.failures)
        assertEquals(4, s.events); assertEquals(3600, s.totalTokens)
        assertEquals(3.0, s.averageSeconds!!, 1e-9)
        assertEquals("超时", s.errors.single().title)
        assertEquals(7, s.buckets.size)
        assertEquals(1, s.buckets.last().calls)
        assertEquals(0.003, s.cost, 1e-9)
        assertEquals(2.0 / 3, s.successRate!!, 1e-9)
    }

    @Test fun quarterRangeBucketsByWeek() {
        val s = UsageStats.ai(emptyList(), StatsRange.QUARTER, today, weekStart = 1, zone = zone)
        assertTrue(s.buckets.all { it.start.weekday == 1 })
        assertEquals(7, s.buckets[1].start.daysTo(s.buckets[2].start))
    }

    @Test fun csvEscapesAndNeverNeedsRequestText() {
        val csv = UsageStats.csv(listOf(rec(10, ok = false, error = "a,\"b\"")), zone)
        val lines = csv.split("\n")
        assertEquals(2, lines.size)
        assertTrue(lines[1].endsWith("\"a,\"\"b\"\"\""))
        assertTrue(lines[0].startsWith("时间,模型"))
    }

    @Test fun importErrorKindsAndSummary() {
        assertEquals("账户或密码不对", ImportStats.errorKind("用户名或密码不对。多数服务要用 App 里生成的专用密码"))
        assertEquals("服务器错误（HTTP 502）", ImportStats.errorKind("服务器返回错误（HTTP 502）"))
        assertEquals("地址或日历不存在", ImportStats.errorKind("这个地址上没有日历（HTTP 404）"))
        assertEquals("只读模式未写入", ImportStats.errorKind("只读模式，未修改任何数据"))
        val logs = listOf(
            ImportSyncLog("a", "工作", at(10), 3, 1, 0, null), ImportSyncLog("a", "工作", at(9), 0, 0, 0, "网络错误：超时"),
            ImportSyncLog("b", "课表", at(10), 5, 0, 2, null), ImportSyncLog("b", "课表", at(1), 9, 0, 0, null),
        )
        val s = ImportStats.summary(logs, StatsRange.WEEK, today, 0, zone)
        assertEquals(3, s.syncs); assertEquals(2, s.successes); assertEquals(1, s.failures)
        assertEquals(8, s.added); assertEquals(2, s.removed)
        assertEquals("工作", s.sources.first().name)
        assertEquals("网络错误", s.errors.single().title)
    }
}
