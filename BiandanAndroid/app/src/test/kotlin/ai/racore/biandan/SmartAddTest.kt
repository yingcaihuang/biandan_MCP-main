package ai.racore.biandan
import ai.racore.biandan.core.*
import ai.racore.biandan.data.AppSettings
import ai.racore.biandan.data.MemorySecretStore
import ai.racore.biandan.data.SecretNames
import ai.racore.biandan.data.SettingsStore
import ai.racore.biandan.network.AiScheduleClient
import ai.racore.biandan.smartadd.*
import ai.racore.biandan.ui.AppState
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
/** Loopback only. The key is a fake test string. */
class SmartAddTest {
    @get:Rule val tmp = TemporaryFolder()
    private val today = LocalDate.of(2026, 11, 20)!!
    private val key = "sk-fake-test-key-1234567890"
    private val lists = listOf(ListRef(TodoList.DEFAULT_ID, "未分类"), ListRef("7", "工作"))
    private lateinit var server: MockWebServer
    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.shutdown() }
    private class FakeRunner(val result: () -> AiExtractionResult) : AiRunner {
        var calls = 0
        override fun extract(lines: List<CaptureLine>, today: LocalDate, lists: List<ListRef>, settings: AiExtractionSettings): AiExtractionResult { calls++; return result() }
        override fun test(settings: AiExtractionSettings, today: LocalDate) = "连接正常"
    }
    private fun ai(mode: AiExtractionMode, base: String = "https://api.example.com") = AiExtractionSettings(mode, "m", base, key)
    private val text = "明天下午3点开会 #重要\n周六上午9点在奥森公园跑步\n天气不错"
    @Test fun rulePathWorksWithoutNetworkOrRunner() {
        val r = SmartAddEngine.run(text, today, 0, lists, AiExtractionSettings.disabled, null)
        assertEquals("规则识别", r.sourceTitle)
        assertEquals(2, r.candidates.size)
        val first = r.candidates[0]
        assertEquals("2026-11-21", first.date?.iso)
        assertEquals("15:00", first.start?.shortText)
        assertTrue(first.quadrant.isImportant)
        assertEquals("09:00", r.candidates[1].start?.shortText)
        assertNull(r.note)
    }
    @Test fun fallbackModeSkipsAiWhenRulesFoundSomething() {
        val runner = FakeRunner { fail("must not be called"); AiExtractionResult(emptyList(), null) }
        val r = SmartAddEngine.run(text, today, 0, lists, ai(AiExtractionMode.FALLBACK), runner)
        assertEquals(0, runner.calls); assertEquals(2, r.candidates.size)
    }
    @Test fun alwaysModeUsesAiAndFailureFallsBackToRules() {
        val cand = ScheduleCandidate("AI 标题").also { it.date = today.plusDays(1) }
        val ok = FakeRunner { AiExtractionResult(listOf(cand), "n") }
        val r = SmartAddEngine.run(text, today, 0, lists, ai(AiExtractionMode.ALWAYS), ok)
        assertEquals(1, ok.calls); assertEquals("AI · m", r.sourceTitle); assertEquals("AI 标题", r.candidates.single().title)
        val bad = FakeRunner { throw AiExtractionException("连不上 api.example.com") }
        val f = SmartAddEngine.run(text, today, 0, lists, ai(AiExtractionMode.ALWAYS), bad)
        assertEquals("规则识别", f.sourceTitle); assertEquals(2, f.candidates.size)
        assertEquals("连不上 api.example.com，已改用本机规则", f.note); assertFalse(f.note!!.contains(key))
    }
    @Test fun aiModeWithoutKeyUsesRulesAndSaysSo() {
        val r = SmartAddEngine.run(text, today, 0, lists, AiExtractionSettings(AiExtractionMode.ALWAYS, apiKey = null), FakeRunner { fail(); AiExtractionResult(emptyList(), null) })
        assertEquals("规则识别", r.sourceTitle); assertNotNull(r.note)
    }
    private fun reply(content: String) = MockResponse().setBody(
        """{"choices":[{"message":{"content":${JsonPrimitive(content)}},"finish_reason":"stop"}],"usage":{"prompt_tokens":10,"completion_tokens":5}}""")
    @Test fun aiPathAgainstMockWebServerProducesCandidates() {
        server.enqueue(reply("""{"events":[{"title":"和客户开会","startDate":"2026-11-21","startTime":"15:00","endTime":"16:00","location":"3楼","category":"工作","important":true}]}"""))
        val client = AiScheduleClient()
        val runner = object : AiRunner {
            override fun extract(lines: List<CaptureLine>, today: LocalDate, lists: List<ListRef>, settings: AiExtractionSettings) = client.extract(lines, today, lists, settings)
            override fun test(settings: AiExtractionSettings, today: LocalDate) = client.test(settings, today)
        }
        val settings = ai(AiExtractionMode.ALWAYS, server.url("/").toString().trimEnd('/'))
        val r = SmartAddEngine.run("明天下午3点在3楼和客户开会", today, 0, lists, settings, runner)
        assertEquals("AI · m", r.sourceTitle)
        val c = r.candidates.single()
        assertEquals("和客户开会", c.title); assertEquals(CandidateCategory.Existing("7"), c.category); assertTrue(c.quadrant.isImportant)
        assertEquals("Bearer $key", server.takeRequest().getHeader("Authorization"))
    }
    @Test fun commitPlanKeepsOnlyTickedAndCreatesNewListsOnce() {
        val a = ScheduleCandidate("甲").also { it.category = CandidateCategory.New("运动", 4) }
        val b = ScheduleCandidate("乙").also { it.category = CandidateCategory.New("运动", 4) }
        val c = ScheduleCandidate("丙").also { it.include = false }
        val d = ScheduleCandidate("  ")
        val plan = SmartAddEngine.commitPlan(listOf(a, b, c, d))
        assertEquals(listOf("运动" to 4), plan.newLists); assertEquals(2, plan.tasks.size)
    }
    @Test fun disclosureOnlyMentionsSendingWhenAiIsReady() {
        assertEquals("当前只用本机规则识别，不联网。", SmartAddEngine.disclosure(AiExtractionSettings.disabled, true))
        val ready = SmartAddEngine.disclosure(ai(AiExtractionMode.ALWAYS), false)
        assertTrue(ready.contains("api.example.com")); assertFalse(ready.contains(key))
        assertFalse(SmartAddEngine.disclosure(ai(AiExtractionMode.OFF), true).contains("发送"))
    }
    @Test fun singleTodoFallback() {
        val c = SmartAddEngine.singleTodo("\n买牛奶\n还有面包")!!
        assertEquals("买牛奶", c.title); assertNull(c.date); assertNull(SmartAddEngine.singleTodo("  \n "))
    }
    @Test fun keyGoesToSecretStoreNotToSettingsFile() = runBlocking {
        val file = java.io.File(tmp.root, "s.preferences_pb")
        val store = SettingsStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO)) { file })
        val secrets = MemorySecretStore()
        val st = AppState(FakeSource().source, CoroutineScope(Dispatchers.Unconfined), store, secrets = secrets)
        st.saveAiKey("  $key ")
        store.update { it.copy(aiMode = "always", aiBaseUrl = "https://x.example", aiModel = "m2", aiDecisionEnabled = true) }
        assertEquals(key, secrets.get(SecretNames.AI_KEY)); assertTrue(st.aiKeySet)
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains(key))
        val resolved = AiConfig.resolve(store.current(), secrets.get(SecretNames.AI_KEY))
        assertEquals(AiExtractionMode.ALWAYS, resolved.mode); assertEquals("m2", resolved.model); assertEquals(key, resolved.apiKey)
        st.clearAiKey(); assertFalse(st.aiKeySet); assertNull(secrets.get(SecretNames.AI_KEY))
        assertEquals(AiExtractionSettings.DEFAULT_BASE_URL, AiConfig.resolve(AppSettings(), null).baseUrl)
    }
    @Test fun redactorStripsKeyFromLogs() {
        assertFalse(Redactor.redact("Authorization: Bearer $key failed").contains(key))
    }
}
