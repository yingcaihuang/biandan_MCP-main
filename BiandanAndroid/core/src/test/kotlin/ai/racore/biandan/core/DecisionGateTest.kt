package ai.racore.biandan.core
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

/** Ported from Swift DecisionGateTests (endpoint, request body, parsing, thresholds). Today is 2026-11-22. */
class DecisionGateTest {
    private val today = LocalDate.of(2026, 11, 22)!!

    @Test fun endpoint() {
        val full = "https://llm-abc.cn-beijing.maas.aliyuncs.com/compatible-mode/v1/systemone"
        assertEquals("https://llm-3vtt9m9ke5ezhzn0.cn-beijing.maas.aliyuncs.com/compatible-mode/v1/systemone", DecisionSettings.endpoint("llm-3vtt9m9ke5ezhzn0", DecisionRegion.BEIJING))
        assertEquals("https://llm-abc.ap-southeast-1.maas.aliyuncs.com/compatible-mode/v1/systemone", DecisionSettings.endpoint("llm-abc", DecisionRegion.SINGAPORE))
        assertEquals(full, DecisionSettings.endpoint("$full/", DecisionRegion.SINGAPORE))
        assertEquals(full, DecisionSettings.endpoint("https://llm-abc.cn-beijing.maas.aliyuncs.com/compatible-mode", DecisionRegion.BEIJING))
        assertEquals(full, DecisionSettings.endpoint("https://llm-abc.cn-beijing.maas.aliyuncs.com", DecisionRegion.BEIJING))
        assertEquals(full, DecisionSettings.endpoint("https://llm-abc.cn-beijing.maas.aliyuncs.com/compatible-mode/v1", DecisionRegion.BEIJING))
        assertNull(DecisionSettings.endpoint("", DecisionRegion.BEIJING)); assertNull(DecisionSettings.endpoint("llm abc", DecisionRegion.BEIJING))
        assertNull(DecisionSettings.endpoint("http://example.com", DecisionRegion.BEIJING))
    }

    @Test fun readyAndKey() {
        assertEquals("sk-123", DecisionSettings.normalizeKey("  Bearer sk-123 ")); assertEquals("sk-456", DecisionSettings.normalizeKey("sk-456"))
        fun s(enabled: Boolean, key: String?) = DecisionSettings(enabled, "llm-a", DecisionRegion.BEIJING, DecisionSensitivity.BALANCED, key)
        assertTrue(s(true, "sk").isReady); assertFalse(s(true, null).isReady); assertFalse(s(false, "sk").isReady)
        assertNull(s(false, null).unavailableReason); assertEquals("没填 DashScope API Key", s(true, null).unavailableReason)
        assertEquals("没填业务空间 ID", DecisionSettings(enabled = true).unavailableReason)
        assertEquals("业务空间 ID 或接口地址无效", DecisionSettings(enabled = true, workspace = "a b").unavailableReason)
    }

    @Test fun requestBody() {
        val lines = ChatTimestamp.annotate(listOf("非常重要 后天晚上，19:10 在杭州西湖区文三社区举行数字街区看 Rokid 新品"), today)
        val hints = DecisionHints.collect(lines, 1)
        assertTrue("后天" in hints.dateWords); assertTrue("19:10" in hints.timeWords); assertTrue("举行" in hints.eventWords)
        val prepared = DecisionGate.prepare(lines)
        val body = DecisionGate.body(prepared.text, today, CaptureInputSource.REGION, hints, 1, false)
        assertEquals("decision-model-preview", (body["model"] as JsonPrimitive).content)
        val state = body["state"] as JsonObject
        assertTrue((state["today"] as JsonPrimitive).content.startsWith("2026-11-22")); assertEquals("框选截图 OCR", (state["input_source"] as JsonPrimitive).content)
        assertTrue((state["text"] as JsonPrimitive).content.contains("Rokid")); assertTrue((state["task"] as JsonPrimitive).content.contains("不执行"))
        assertEquals("1", ((state["local_hints"] as JsonObject)["rule_candidates"] as JsonPrimitive).content)
        val questions = body["questions"] as JsonObject
        assertEquals(setOf("has_schedule", "clarity", "content_kind", "event_status"), questions.keys)
        assertEquals("noul", ((questions["has_schedule"] as JsonObject)["type"] as JsonPrimitive).content)
        assertEquals(5, ((questions["clarity"] as JsonObject)["criteria"] as JsonArray).size)
        assertNotNull(((questions["content_kind"] as JsonObject)["criteria"] as JsonObject)["other"])
        assertTrue(Jsons.parseObject(body.toString()) != null)
    }

    @Test fun timestampLinesAndPageCountersAreNotHints() {
        val lines = ChatTimestamp.annotate(listOf("func main() {}", "Line 3, Column 23"), today)
        val hints = DecisionHints.collect(lines, 0)
        assertTrue(hints.dateWords.isEmpty()); assertTrue(hints.eventWords.isEmpty())
        val ui = DecisionHints.collect(ChatTimestamp.annotate(listOf("页面：1/1 | 字数：6 | 拼写检查：打开、 | AI 校对 · 本地备份开 150%～"), today), 0)
        assertFalse(ui.dateWords.any { it.contains("/") })
        assertTrue(DecisionHints.collect(ChatTimestamp.annotate(listOf("11/18 开会"), today), 0).dateWords.contains("11/18"))
    }

    @Test fun parseResponse() {
        val json = """{"model": "decision-model-preview", "request_id": "x", "answers": {
          "has_schedule": {"type": "noul", "noul": 0.93},
          "clarity": {"type": "score", "score": 3.6, "confidence": 0.81, "legend": {"0": "a"}, "probabilities": {"0": 0.0}},
          "content_kind": {"type": "choice", "choice": "chat", "confidence": 0.9, "probabilities": {"chat": 0.9}},
          "event_status": {"type": "choice", "choice": "planned", "confidence": 0.8}
        }, "usage": {"input_tokens": 812}, "latency_ms": 61.5}"""
        val reply = DecisionGate.parse(json)
        assertEquals(0.93, reply.answers.hasSchedule, 1e-4); assertEquals(3.6, reply.answers.clarity!!, 1e-4)
        assertEquals("chat", reply.answers.kind); assertEquals("planned", reply.answers.status)
        assertEquals(812, reply.inputTokens); assertEquals(61.5, reply.serverMs!!, 1e-3)
        assertEquals("有日程 93% · 清晰度 3.6/4 · 聊天记录", reply.answers.summary)
        for (bad in listOf("{}", """{"answers": {}}""", "nope")) try { DecisionGate.parse(bad); fail(bad) } catch (e: AiExtractionException) { }
        assertEquals("有日程 10% · 已取消", DecisionAnswers(0.1, status = "cancelled").summary)
        assertEquals(1.0, DecisionGate.parse("""{"answers":{"has_schedule":{"noul":"1.7"}}}""").answers.hasSchedule, 0.0)
    }

    @Test fun verdictThresholds() {
        fun a(p: Double, c: Double?, kind: String? = null, conf: Double? = null, status: String? = null) = DecisionAnswers(p, c, null, kind, conf, status)
        fun o(v: DecisionAnswers, s: DecisionSensitivity) = DecisionGate.verdict(v, s).outcome
        val b = DecisionSensitivity.BALANCED
        assertEquals(DecisionOutcome.BLOCK, o(a(0.1, 0.5), b)); assertEquals(DecisionOutcome.PASS, o(a(0.93, 3.6), b)); assertEquals(DecisionOutcome.PASS, o(a(0.2, 1.6), b))
        assertEquals(DecisionOutcome.BLOCK, o(a(0.4, 2.5, "code", 0.9), b)); assertEquals(DecisionOutcome.PASS, o(a(0.4, 2.5, "code", 0.6), b))
        assertEquals(DecisionOutcome.PASS, o(a(0.2, 0.5), DecisionSensitivity.LOOSE)); assertEquals(DecisionOutcome.BLOCK, o(a(0.1, 0.5), DecisionSensitivity.LOOSE))
        assertEquals(DecisionOutcome.BLOCK, o(a(0.4, 1.8), DecisionSensitivity.STRICT))
        assertEquals(DecisionOutcome.BLOCK, o(a(0.45, 2.5, status = "past"), DecisionSensitivity.STRICT)); assertEquals(DecisionOutcome.PASS, o(a(0.45, 2.5, status = "past"), b))
        assertEquals(DecisionOutcome.BLOCK, o(a(0.05, null), b)); assertEquals(DecisionOutcome.PASS, o(a(0.6, null), DecisionSensitivity.STRICT))
        // floor rule: tiny probability with clarity lifted by stray times
        assertEquals(DecisionOutcome.BLOCK, o(a(0.08, 2.4), b)); assertEquals(DecisionOutcome.PASS, o(a(0.08, 3.2), b))
        assertEquals("有日程的概率只有 10%，清晰度 0.5/4", DecisionGate.verdict(a(0.1, 0.5), b).reason)
        assertEquals("有日程的概率 93%，清晰度 3.6/4，交给 AI 提取", DecisionGate.verdict(a(0.93, 3.6), b).reason)
        assertEquals(DecisionSensitivity.BALANCED, DecisionSensitivity.fromWire("zzz"))
    }

    @Test fun describeStatus() {
        assertEquals("DashScope API Key 无效或没有权限", DecisionGate.describe(401, ""))
        assertEquals("AI 决策地址不对，请检查业务空间 ID 和地域：x", DecisionGate.describe(404, "x"))
        assertEquals("AI 决策服务暂时不可用（502）", DecisionGate.describe(502, "x"))
    }
}
