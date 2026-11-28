package ai.racore.biandan.ui
import ai.racore.biandan.core.*
import ai.racore.biandan.smartadd.SmartAddEngine
import ai.racore.biandan.smartadd.SmartAddResult
import ai.racore.biandan.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
private enum class Stage { Input, Loading, Result }
/** Two-step smart add (Swift IOSSmartAddView): paste/type text -> rules or AI -> editable candidates -> one batch add. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartAddSheet(st: AppState) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var stage by remember { mutableStateOf(Stage.Input) }
    var text by remember { mutableStateOf("") }
    val candidates = remember { mutableStateListOf<ScheduleCandidate>() }
    var rev by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<SmartAddResult?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val ai = st.aiSettings()
    val included = candidates.count { it.include && it.title.trim().isNotEmpty() }
    fun recognize() {
        if (text.isBlank() || stage == Stage.Loading) return
        failure = null
        stage = Stage.Loading
        scope.launch {
            val r = st.recognize(text)
            result = r
            candidates.clear(); candidates.addAll(r.candidates)
            if (r.candidates.isEmpty()) {
                failure = (r.note?.let { "$it。" } ?: "") + "没有识别出日程。可以改写文字再试，或把这段文字作为一条待办添加。"
                stage = Stage.Input
            } else stage = Stage.Result
        }
    }
    GuardedSheet(dirty = text.isNotBlank() && !adding, onClose = { st.smartAdding = false }) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("智能添加", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                if (stage == Stage.Result) TextButton({ stage = Stage.Input }) { Text("重新输入", color = BiandanAccent) }
            }
            if (stage != Stage.Result) {
                OutlinedTextField(
                    text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 140.dp), enabled = stage != Stage.Loading,
                    placeholder = { Text("粘贴或输入一段文字，例如聊天记录、通知、邮件内容。") },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton({ clipboard.getText()?.text?.takeIf { it.isNotEmpty() }?.let { text = if (text.isEmpty()) it else text + "\n" + it } }, enabled = stage != Stage.Loading) { Text("粘贴", color = InkColor) }
                    Spacer(Modifier.weight(1f))
                    Button({ recognize() }, enabled = text.isNotBlank() && stage != Stage.Loading, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) {
                        if (stage == Stage.Loading) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(if (stage == Stage.Loading) "识别中…" else "识别")
                    }
                }
                Chip(SmartAddEngine.engineTitle(ai), selected = true)
                if (st.settings.aiMode != "off" && !st.aiKeySet) {
                    TextButton({ st.smartAdding = false; st.page = Page.AiSettings }) { Text("已开启 AI 识别但还没填 API Key，去设置", color = BiandanAccent, fontSize = 13.sp) }
                }
                Text(SmartAddEngine.disclosure(ai, st.settings.aiDecisionEnabled), color = InkSecondary, fontSize = 13.sp)
                failure?.let { f ->
                    Text(f, color = DangerRed, fontSize = 13.sp)
                    SmartAddEngine.singleTodo(text)?.let { single ->
                        TextButton({ candidates.clear(); candidates.add(single); result = SmartAddResult(listOf(single), "单条待办", null); failure = null; stage = Stage.Result }) {
                            Text("按一条待办添加", color = BiandanAccent)
                        }
                    }
                }
            } else {
                result?.let { r ->
                    Text("${r.sourceTitle} · 识别出 ${candidates.size} 条", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    r.note?.let { Text(it, color = InkSecondary, fontSize = 13.sp) }
                }
                candidates.forEach { c -> key(c) { CandidateCard(st, c, rev) { rev++ } } }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (stage == Stage.Result) {
            Button(
                onClick = { adding = true; st.commitSmartAdd(candidates.toList()) { n -> adding = false; if (n > 0) st.smartAdding = false } },
                enabled = included > 0 && !adding,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(52.dp).navigationBarsPadding(),
                colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent),
            ) { Text(if (adding) "添加中…" else "添加 $included 条", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        } else Spacer(Modifier.navigationBarsPadding().height(12.dp))
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateCard(st: AppState, c: ScheduleCandidate, rev: Int, changed: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") rev
    var title by remember { mutableStateOf(c.title) }
    var location by remember { mutableStateOf(c.location) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var catMenu by remember { mutableStateOf(false) }
    val lists = st.snapshot.lists
    val cat = c.category
    val catName = when (cat) {
        is CandidateCategory.Existing -> lists.firstOrNull { it.id3 == cat.id }?.displayName ?: "未分类"
        is CandidateCategory.New -> "新建「${cat.name}」"
    }
    Surface(shape = RoundedCornerShape(18.dp), color = CardColor.copy(alpha = 0.92f), modifier = Modifier.fillMaxWidth().alpha(if (c.include) 1f else 0.55f)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(c.include, { c.include = it; changed() }, colors = CheckboxDefaults.colors(checkedColor = BiandanAccent))
                OutlinedTextField(title, { title = it; c.title = it; changed() }, Modifier.weight(1f), singleLine = true, label = { Text("标题") })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(c.date?.let { it.shortTitle } ?: "设置日期", selected = c.date != null, onClick = { pickDate = true })
                if (c.date != null) {
                    Chip(c.start?.let { it.shortText + (c.end?.let { e -> "–" + e.shortText } ?: "") } ?: "加时间", selected = c.start != null, onClick = { pickTime = true })
                    Chip("清除日期", onClick = { c.date = null; c.endDate = null; c.start = null; c.end = null; c.review(st.today); changed() })
                    if (c.start != null) Chip("清除时间", onClick = { c.start = null; c.end = null; changed() })
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Quadrant.entries.forEach { q -> Chip(q.title, selected = c.quadrant == q, color = quadrantColor(q), onClick = { c.quadrant = q; c.quadrantReason = null; changed() }) }
            }
            Box {
                Chip("分类：$catName", onClick = { catMenu = true })
                DropdownMenu(catMenu, { catMenu = false }) {
                    lists.forEach { l -> DropdownMenuItem({ Text(l.displayName) }, { c.category = CandidateCategory.Existing(l.id3); c.categoryReason = null; catMenu = false; changed() }) }
                    if (cat is CandidateCategory.New) DropdownMenuItem({ Text("新建「${cat.name}」") }, { catMenu = false })
                }
            }
            OutlinedTextField(location, { location = it; c.location = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("地点（可选）") })
            c.categoryReason?.let { Text(it, color = InkSecondary, fontSize = 13.sp) }
            c.vagueTime?.let { Text("原文只说了「$it」，可以补上具体时刻", color = InkSecondary, fontSize = 13.sp) }
            c.note?.let { Text(it, color = BiandanAccent, fontSize = 13.sp) }
        }
    }
    if (pickDate) DatePickerSheet(c.date ?: st.today, { d ->
        pickDate = false; c.date = d
        c.endDate?.let { e -> if (e <= d) c.endDate = null }
        c.review(st.today); changed()
    }, { pickDate = false })
    if (pickTime) TimePickerDialogBox(c.start, { t -> pickTime = false; c.start = t; c.vagueTime = null; changed() }, { pickTime = false })
}
