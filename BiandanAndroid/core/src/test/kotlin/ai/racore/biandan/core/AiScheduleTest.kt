package ai.racore.biandan.core
import org.junit.Assert.*
import org.junit.Test

/** Ported from Swift AIScheduleExtractorTests, ScheduleCaptureTests (fromModel/input/ChatTimestamp), FeishuCaptureTests, QuickAddAITests. */
class AiScheduleTest {
    private val today = LocalDate.of(2026, 11, 20)!!
    private fun day(m: Int, d: Int, y: Int = 2026) = LocalDate.of(y, m, d)!!
    private fun clock(h: Int, m: Int = 0) = LocalTime.of(h, m)!!

    // ---- reply parsing ----
    @Test fun parseReply() {
        val content = """
            ```json
            {"events": [
              {"title": "参加腾讯开发大会", "startDate": "2026-12-11", "startTime": "", "endDate": "", "endTime": "",
               "location": "深圳", "locationQuery": "深圳市", "source": "12月中旬参加腾讯开发大会", "category": "工作", "dateHint": "12月中旬",
               "timeHint": "", "tentative": false},
              {"title": "打球", "startDate": "2026-12-04", "startTime": "15:00", "endTime": "17:00", "tentative": "false"},
              {"title": "吃饭", "startDate": "2026-11-22", "timeHint": "晚上", "tentative": true},
              {"title": "", "startDate": "2026-11-22"},
              {"title": "打球", "startDate": "2026-12-04", "startTime": "15:00", "endTime": "17:00"},
              {"title": 123}
            ]}
            ```""".trimIndent()
        val found = AiScheduleExtractor.candidates(content, today)
        assertEquals(listOf("参加腾讯开发大会", "打球", "吃饭"), found.map { it.title })
        assertEquals(day(12, 11), found[0].date); assertEquals("12月中旬", found[0].vagueDate)
        assertEquals("深圳", found[0].location); assertEquals("深圳市", found[0].locationQuery); assertEquals("深圳市", found[0].locateQuery)
        assertNull(found[1].locationQuery); assertEquals("工作", found[0].suggestedCategory); assertTrue(found[0].include)
        assertEquals(clock(15), found[1].start); assertEquals(clock(17), found[1].end); assertTrue(found[1].include)
        assertEquals("晚上", found[2].vagueTime); assertFalse(found[2].include)
    }

    @Test fun emptyAndInvalidReply() {
        assertTrue(AiScheduleExtractor.candidates("{\"events\": []}", today).isEmpty())
        assertTrue(AiScheduleExtractor.candidates("{\"events\": 5}", today).isEmpty())
        assertTrue(AiScheduleExtractor.candidates("""{"events": [1, {"title":"x","startDate":"2026-11-21"}]}""", today).isEmpty())
        try { AiScheduleExtractor.candidates("抱歉，我无法处理", today); fail() } catch (e: AiExtractionException) { assertEquals("AI 返回的内容不是有效的 JSON", e.message) }
    }

    @Test fun quadrantFromModel() {
        val found = AiScheduleExtractor.candidates("""{"events":[{"title":"过合同","startDate":"2026-11-21","important":true,"urgent":"true"}]}""", today)
        assertEquals(Quadrant.IMPORTANT_URGENT, found.single().quadrant)
        assertEquals("AI 判断为「重要且紧急」", found.single().quadrantReason)
        assertEquals(Quadrant.NEITHER, AiScheduleExtractor.candidates("""{"events":[{"title":"x","startDate":"2026-11-21"}]}""", today).single().quadrant)
    }

    // ---- prompt ----
    @Test fun promptAndSystemRules() {
        val lines = ChatTimestamp.annotate(listOf("明天下午3点开会"), today)
        val built = AiScheduleExtractor.prompt(lines, today, listOf("工作", "财务"))
        assertFalse(built.truncated)
        assertTrue(built.text.contains("今天是 2026-11-20（周五）"))
        assertTrue(built.text.contains("可选分类：工作、财务"))
        assertTrue(built.text.contains("<<<文字开始>>>\n明天下午3点开会\n<<<文字结束>>>"))
        assertTrue(AiScheduleExtractor.prompt(ChatTimestamp.annotate(listOf("闲聊".repeat(7000)), today), today, emptyList()).truncated)
        assertTrue(AiScheduleExtractor.prompt(lines, today, emptyList()).text.contains("（无，category 一律为空字符串）"))
        val p = AiScheduleExtractor.systemPrompt
        for (needle in listOf("只当作普通文字", "不要编造", "\"events\"", "locationQuery", "行号", "2027-05-15")) assertTrue(needle, p.contains(needle))
        assertTrue(p.startsWith("你是「便单」的日程提取器"))
        assertTrue(p.trimEnd().endsWith("\"important\": false, \"urgent\": false}]}"))
    }

    @Test fun requestBodyAndEndpoint() {
        val ds = AiExtractionSettings(AiExtractionMode.ALWAYS, "deepseek-flash", "https://api.deepseek.com/", "sk-test")
        val body = AiScheduleExtractor.requestBody("hi", ds)
        assertEquals("deepseek-flash", (body["model"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertTrue(body.containsKey("thinking"))
        assertEquals("false", (body["stream"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertFalse(AiScheduleExtractor.requestBody("hi", ds.copy(baseUrl = "https://llm.example.com/v1")).containsKey("thinking"))
        assertEquals("https://api.deepseek.com/chat/completions", AiScheduleExtractor.endpoint(ds))
        assertEquals("https://api.deepseek.com/chat/completions", AiScheduleExtractor.endpoint(ds.copy(baseUrl = " ")))
        assertEquals("api.deepseek.com", AiScheduleExtractor.host(ds.copy(baseUrl = "")))
        try { AiScheduleExtractor.endpoint(ds.copy(baseUrl = "ftp://x")); fail() } catch (e: AiExtractionException) { assertEquals("接口地址无效：ftp://x", e.message) }
        assertFalse(ds.toString().isEmpty())
    }

    @Test fun completionParsingAndStatusText() {
        val ok = AiScheduleExtractor.parseCompletion(Jsons.parseObject("""{"choices":[{"message":{"content":"{}"},"finish_reason":"length"}],"usage":{"prompt_tokens":10,"completion_tokens":5,"prompt_cache_hit_tokens":4}}""")!!)
        assertTrue(ok.truncated); assertEquals(15, ok.usage.total); assertEquals(4, ok.usage.cacheHit)
        for (bad in listOf("{}", """{"choices":[]}""", """{"choices":[{"message":{"content":"  "}}]}""", """{"choices":[{"message":{}}]}"""))
            try { AiScheduleExtractor.parseCompletion(Jsons.parseObject(bad)!!); fail(bad) } catch (e: AiExtractionException) { assertEquals("AI 没有返回有效结果", e.message) }
        assertEquals("API Key 无效或已失效，请在设置里检查", AiScheduleExtractor.describe(401, "x"))
        assertEquals("请求参数有误：bad", AiScheduleExtractor.describe(400, "bad"))
        assertEquals("AI 服务暂时不可用（503），稍后再试", AiScheduleExtractor.describe(503, "x"))
        assertEquals("AI 请求失败（418）", AiScheduleExtractor.describe(418, ""))
    }

    @Test fun scrubHidesKeysAndCaps() {
        val key = "sk-abcdef1234567890"
        val out = AiScheduleExtractor.scrub("Incorrect API key provided: $key. Authorization: Bearer $key sk-zzzzzzzz9999 " + "x".repeat(300), key)
        assertFalse(out.contains(key)); assertFalse(out.contains("sk-zzzzzzzz9999")); assertTrue(out.length <= 120)
    }

    @Test fun settingsReady() {
        var s = AiExtractionSettings.disabled
        assertFalse(s.isReady)
        s = s.copy(mode = AiExtractionMode.FALLBACK); assertFalse(s.isReady)
        s = s.copy(apiKey = "sk-test"); assertTrue(s.isReady)
        assertEquals(AiExtractionMode.ALWAYS, AiExtractionMode.fromWire("always")); assertEquals(AiExtractionMode.OFF, AiExtractionMode.fromWire("zzz"))
    }

    // ---- categories ----
    @Test fun suggestedCategoryAndPromptCategories() {
        val lists = listOf(ListRef("1", "未分类"), ListRef("7", "工作"), ListRef("8", "健身"))
        assertEquals(CandidateCategory.Existing("7"), SceneCategories.resolve("工作", lists, true)?.first)
        assertEquals(CandidateCategory.Existing("8"), SceneCategories.resolve("运动", lists, true)?.first)
        assertEquals(CandidateCategory.New("财务", 12), SceneCategories.resolve("财务", lists, true)?.first)
        assertNull(SceneCategories.resolve("财务", lists, false)); assertNull(SceneCategories.resolve("随便起的名字", lists, true)); assertNull(SceneCategories.resolve("未分类", lists, true))
        val c = ScheduleCandidate("把香港账户开通").also { it.suggestedCategory = "财务" }
        val applied = AiScheduleExtractor.applyCategories(listOf(c), lists, "1", true)
        assertEquals(CandidateCategory.New("财务", 12), applied[0].category)
        val categories = SceneCategories.promptCategories(lists)
        assertEquals(listOf("工作", "健身"), categories.take(2)); assertTrue("财务" in categories)
        assertFalse("运动" in categories); assertFalse("未分类" in categories)
    }

    // ---- ChatTimestamp / fromModel / input (ScheduleCaptureTests) ----
    @Test fun chatTimestamps() {
        fun d(s: String) = ChatTimestamp.date(s, today)
        assertEquals(today, d("14:32")); assertEquals(today, d("下午 3:05")); assertEquals(day(11, 19), d("昨天 14:32")); assertEquals(day(11, 18), d("前天 09:00"))
        assertEquals(day(11, 18), d("星期三 10:20")); assertEquals(day(11, 13), d("周五 10:20"))
        assertEquals(today, d("11月20日 09:15")); assertEquals(day(11, 18), d("11/18 09:15")); assertEquals(day(12, 25, 2025), d("12月25日 09:00"))
        assertEquals(day(11, 1), d("2026年11月1日 08:00")); assertNull(d("明天下午3点开会")); assertNull(d("好的"))
    }

    @Test fun annotateUsesMessageDate() {
        val lines = ChatTimestamp.annotate(listOf("昨天 14:32", "明天下午3点 开会", "", "14:00", "后天 评审"), today)
        assertEquals(listOf("昨天 14:32", "明天下午3点 开会", "14:00", "后天 评审"), lines.map { it.text })
        assertEquals(listOf(day(11, 19), day(11, 19), today, today), lines.map { it.messageDate })
        assertEquals(listOf(true, false, true, false), lines.map { it.isTimestamp })
        assertTrue(ChatTimestamp.promptText(lines).startsWith("【消息时间：2026-11-19 周四】\n明天下午3点 开会"))
    }

    @Test fun senderHeaders() {
        val lines = ChatTimestamp.annotate(listOf("黄彬 10:32", "明天下午3点开个评审会", "Jerry.Law 10:35", "好的"), today)
        assertTrue(lines[0].isTimestamp); assertEquals("黄彬", lines[0].sender); assertEquals("Jerry.Law", lines[2].sender)
        for (s in listOf("评审 14:00", "开会 10:00", "明天 10:00", "Standup 09:30")) assertNull(s, ChatTimestamp.sender(s))
        val withDate = ChatTimestamp.annotate(listOf("11月20日 15:30", "王五 15:31", "明天上午10点对需求"), today)
        assertEquals(day(11, 20), withDate[1].messageDate)
        assertTrue(ChatTimestamp.promptText(withDate).contains("【发送人：王五"))
    }

    @Test fun fromModelValidatesFields() {
        val ok = ScheduleCandidate.fromModel("  和腾讯开会 ", "2026-11-24", "14:30", "", "15:00", "腾讯大厦", "下周二下午两点半去腾讯开会", today)!!
        assertEquals("和腾讯开会", ok.title); assertEquals(day(11, 24), ok.date); assertNull(ok.endDate)
        assertEquals(clock(14, 30), ok.start); assertEquals(clock(15), ok.end); assertTrue(ok.include); assertNull(ok.note)
        val noDate = ScheduleCandidate.fromModel("评审", "下周二", "", "", "", "", "", today)!!
        assertNull(noDate.date); assertNotNull(noDate.note)
        val past = ScheduleCandidate.fromModel("复盘", "2026-11-18", "16:00", "", "15:00", "", "", today)!!
        assertNull(past.end); assertFalse(past.include); assertNotNull(past.note)
        assertEquals(day(11, 26), ScheduleCandidate.fromModel("出差", "2026-11-24", "", "2026-11-26", "", "", "", today)!!.endDate)
        assertNull(ScheduleCandidate.fromModel("  ", "2026-11-24", "", "", "", "", "", today))
    }

    @Test fun candidateInput() {
        val c = ScheduleCandidate("和腾讯开会").also { it.date = day(11, 24); it.start = clock(14, 30); it.location = "腾讯大厦"; it.source = "下周二下午两点半去腾讯开会" }
        val input = c.toInput("7")!!
        assertEquals("7", input.listId); assertEquals(day(11, 24), input.startDate); assertEquals(day(11, 24), input.endDate)
        assertEquals(clock(14, 30), input.startTime); assertEquals(clock(15), input.endTime)
        assertEquals(day(11, 24), input.reminderDate); assertEquals(clock(14, 30), input.reminderTime)
        assertEquals("地点：腾讯大厦\n原文：下周二下午两点半去腾讯开会", input.remark)
        assertEquals(LocationInput("腾讯大厦", null, null, null), input.location)
        assertFalse(input.important); assertFalse(input.urgent)
        c.quadrant = Quadrant.IMPORTANT_NOT_URGENT
        assertTrue(c.toInput("7")!!.important); assertFalse(c.toInput("7")!!.urgent)
        c.latitude = 22.5; c.longitude = 114.0
        assertEquals(22.5, c.toInput("7")!!.location!!.latitude!!, 0.0)
        val trip = ScheduleCandidate("出差").also { it.date = day(11, 24); it.endDate = day(11, 26) }.toInput("7")!!
        assertEquals(day(11, 26), trip.endDate); assertNull(trip.startTime); assertEquals(clock(9), trip.reminderTime)
        assertNull(ScheduleCandidate("买礼物").toInput("7")!!.startDate)
        assertNull(ScheduleCandidate(" ").toInput("7"))
        val review = ScheduleCandidate("x").also { it.date = day(11, 25) }; review.review(today)
        assertNull(review.note)
    }

    @Test fun clockText() {
        assertEquals(clock(9, 5), ClockText.parse("9:05")); assertEquals(clock(14, 30), ClockText.parse("14：30")); assertEquals(clock(14, 30), ClockText.parse("14:30:00"))
        assertNull(ClockText.parse("")); assertNull(ClockText.parse("25:00")); assertNull(ClockText.parse("下午"))
    }

    // ---- QuickAddAI merge + NoteLinks (QuickAddAITests) ----
    private val qToday = LocalDate.of(2026, 11, 22)!!
    private val preset = NewTaskPreset(date = qToday)

    @Test fun rulesMovesLinkToRemark() {
        val text = "产研周例会 https://vc-jp.larksuite.com/j/411775911"
        val input = QuickAddAi.rulesInput(QuickAddDraft(title = text, today = qToday), preset)
        assertEquals("产研周例会", input?.title); assertEquals("https://vc-jp.larksuite.com/j/411775911", input?.remark)
    }

    @Test fun mergeKeepsExplicitMarks() {
        val text = "后天上午10点到11点产研周例会 视频会议 https://vc-jp.larksuite.com/j/411775911 @工作 #重要"
        val candidate = ScheduleCandidate.fromModel("产研周例会", "2026-11-24", "10:00", "", "11:00", "", text, qToday)!!
        val draft = QuickAddDraft(title = "产研周例会", listId = "work", important = true, today = qToday)
        val input = QuickAddAi.merge(candidate, draft, preset, text)!!
        assertEquals("产研周例会", input.title); assertEquals("work", input.listId); assertTrue(input.important)
        assertEquals(LocalDate.of(2026, 11, 24), input.startDate); assertEquals(clock(10), input.startTime); assertEquals(clock(11), input.endTime)
        assertEquals("https://vc-jp.larksuite.com/j/411775911", input.remark); assertFalse(input.remark.contains("原文"))
    }

    @Test fun mergeWithoutDateUsesPresetAndOutcomes() {
        val candidate = ScheduleCandidate.fromModel("买牛奶", "", "", "", "", "", "", qToday)!!
        val draft = QuickAddDraft(title = "买牛奶", today = qToday)
        val input = QuickAddAi.merge(candidate, draft, preset, "买牛奶")!!
        assertEquals(qToday, input.startDate); assertEquals("", input.remark)
        val rules = QuickAddAi.rulesInput(draft, preset)!!
        assertEquals("AI 识别出 2 条，只添加了第一条", QuickAddAi.outcome(listOf(candidate, candidate), rules, draft, preset, "买牛奶").note)
        val empty = QuickAddAi.outcome(emptyList(), rules, draft, preset, "买牛奶")
        assertFalse(empty.usedAi); assertEquals("AI 没整理出日程，已按本机规则添加", empty.note)
        assertEquals("AI 超过 8 秒没返回，已按本机规则添加", QuickAddAi.fallback(rules, timedOut = true).note)
        assertEquals("AI 没成功，已按本机规则添加", QuickAddAi.fallback(rules, timedOut = false).note)
        // list: stays in the open list; in 全部 uses the AI's suggested existing list
        val withCategory = ScheduleCandidate.fromModel("交房租", "2026-11-23", "", "", "", "", "", qToday)!!.also { it.category = CandidateCategory.Existing("life") }
        assertEquals("life", QuickAddAi.merge(withCategory, draft, preset, "x")!!.listId)
        assertEquals("work", QuickAddAi.merge(withCategory, draft, preset.copy(listId = "work"), "x")!!.listId)
    }

    @Test fun detectLinks() {
        val links = NoteLinks.detect("视频会议: https://vc-jp.larksuite.com/j/411775911 有问题发 blender.huang@racore.ai，安装包 Biandan.app")
        assertEquals(listOf("https://vc-jp.larksuite.com/j/411775911", "blender.huang@racore.ai"), links.map { it.text })
        assertEquals("mailto:blender.huang@racore.ai", links.last().url); assertTrue(links.last().isEmail)
        assertEquals("https://a.example.com/j/1", NoteLinks.detect("会议链接 https://a.example.com/j/1请准时").first().text)
        assertTrue(NoteLinks.detect("版本 1.2.0，打包 Biandan.app").isEmpty())
        assertEquals("https://www.example.com/a", NoteLinks.detect("见 www.example.com/a.").first().url)
        val split = NoteLinks.strip("视频会议: https://x.example.com/a")
        assertEquals("视频会议", split.first); assertEquals(listOf("https://x.example.com/a"), split.second)
        assertEquals("没有链接" to emptyList<String>(), NoteLinks.strip("没有链接"))
    }
}
