package ai.racore.biandan.smartadd
import ai.racore.biandan.core.*
import ai.racore.biandan.data.AppSettings
/** Network side of the AI path; the app wires :network's AiScheduleClient, tests pass a fake. Blocking. */
interface AiRunner {
    fun extract(lines: List<CaptureLine>, today: LocalDate, lists: List<ListRef>, settings: AiExtractionSettings): AiExtractionResult
    fun test(settings: AiExtractionSettings, today: LocalDate): String
}
/** AI settings from the plain preferences plus the key from the Keystore store (the key is never part of [AppSettings]). */
object AiConfig {
    fun resolve(s: AppSettings, key: String?): AiExtractionSettings = AiExtractionSettings(
        mode = AiExtractionMode.fromWire(s.aiMode),
        model = s.aiModel.ifBlank { AiExtractionSettings.MODELS.first().first },
        baseUrl = s.aiBaseUrl.ifBlank { AiExtractionSettings.DEFAULT_BASE_URL },
        apiKey = key?.trim()?.ifEmpty { null },
    )
}
class SmartAddResult(val candidates: List<ScheduleCandidate>, val sourceTitle: String, val note: String?)
/** Smart add without UI (Swift IOSSmartAddEngine): recognition (rules or AI), the single-todo fallback and the commit plan. */
object SmartAddEngine {
    fun engineTitle(ai: AiExtractionSettings): String = when {
        !ai.isReady -> "规则识别"
        ai.mode == AiExtractionMode.ALWAYS -> "AI · ${ai.model}"
        else -> "规则识别 · 找不到时 AI · ${ai.model}"
    }
    /** Privacy copy: text is only said to be sent when the AI path can actually run (and the decision gate only then). */
    fun disclosure(ai: AiExtractionSettings, decisionEnabled: Boolean): String {
        if (!ai.isReady) return "当前只用本机规则识别，不联网。"
        val base = "AI 识别会把这段文字发送到 ${AiScheduleExtractor.host(ai)}（不含截图）；仅规则识别时不联网。"
        return if (decisionEnabled) "$base 已开启 AI 决策开关，但本版本尚未接入决策模型，不会额外发送文字。" else base
    }
    /** Local rules: every line that carries a date or a time becomes a candidate (parsed relative to the line's message date). */
    fun rules(lines: List<CaptureLine>, today: LocalDate, weekStart: Int, lists: List<ListRef>): List<ScheduleCandidate> {
        val out = ArrayList<ScheduleCandidate>()
        for (line in lines) {
            val text = line.text.trim()
            if (line.isTimestamp || text.isEmpty()) continue
            val draft = QuickAddParser.parse(text, line.messageDate, weekStart, lists)
            val date = draft.date ?: if (draft.startTime != null) line.messageDate else null
            if (draft.title.isEmpty() || (date == null && draft.startTime == null)) continue
            val c = ScheduleCandidate(draft.title)
            c.date = date
            c.start = draft.startTime
            c.end = draft.endTime
            c.quadrant = Quadrant.of(draft.important == true, draft.urgent == true)
            draft.listId?.let { c.category = CandidateCategory.Existing(it) }
            c.review(today, initial = true)
            out += c
        }
        return out
    }
    fun run(text: String, today: LocalDate, weekStart: Int, lists: List<ListRef>, ai: AiExtractionSettings, runner: AiRunner?): SmartAddResult {
        val lines = ChatTimestamp.annotate(text.split('\n', '\r'), today)
        val local = rules(lines, today, weekStart, lists)
        if (ai.mode == AiExtractionMode.OFF) return SmartAddResult(local, "规则识别", null)
        if (!ai.isReady || runner == null) return SmartAddResult(local, "规则识别", "已开启 AI 识别但还没填 API Key，用的是本机规则")
        if (ai.mode == AiExtractionMode.FALLBACK && local.isNotEmpty()) return SmartAddResult(local, "规则识别", null)
        return try {
            val found = runner.extract(lines, today, lists, ai)
            val cands = AiScheduleExtractor.applyCategories(found.candidates, lists, TodoList.DEFAULT_ID, allowNew = false)
            cands.forEach { it.review(today, initial = true) }
            SmartAddResult(cands, "AI · ${ai.model}", found.note)
        } catch (e: AiExtractionException) {
            SmartAddResult(local, "规则识别", e.message?.let { "$it，已改用本机规则" })
        }
    }
    /** Fallback when nothing was recognized: the first non-empty line as an undated todo. */
    fun singleTodo(text: String): ScheduleCandidate? {
        val first = text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        val c = ScheduleCandidate(first.take(60))
        c.source = if (text.trim() == first) "" else text.trim().take(300)
        c.note = "没识别出日期，添加后是无日期任务"
        return c
    }
    class PlannedTask(val candidate: ScheduleCandidate, val newListName: String?)
    class CommitPlan(val newLists: List<Pair<String, Int>>, val tasks: List<PlannedTask>)
    /** Only ticked candidates with a title; only [CandidateCategory.New] creates lists (once per name). */
    fun commitPlan(candidates: List<ScheduleCandidate>): CommitPlan {
        val newLists = ArrayList<Pair<String, Int>>()
        val tasks = ArrayList<PlannedTask>()
        for (c in candidates) {
            if (!c.include || c.title.trim().isEmpty()) continue
            var newName: String? = null
            val cat = c.category
            if (cat is CandidateCategory.New) {
                val name = cat.name.trim()
                if (name.isNotEmpty()) { newName = name; if (newLists.none { it.first == name }) newLists += name to cat.colorIndex }
            }
            tasks += PlannedTask(c, newName)
        }
        return CommitPlan(newLists, tasks)
    }
}
