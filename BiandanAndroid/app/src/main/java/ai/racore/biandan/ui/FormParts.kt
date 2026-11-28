package ai.racore.biandan.ui
import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SectionLabel(text: String) = Text(text, color = InkSecondary, fontSize = 13.sp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerSheet(initial: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = (initial ?: LocalDate.fromEpochDays(java.time.LocalDate.now().toEpochDay().toInt())).daysSinceEpoch * 86_400_000L)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ state.selectedDateMillis?.let { onPick(LocalDate.fromEpochDays(Math.floorDiv(it, 86_400_000L).toInt())) } }) { Text("确定") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    ) { DatePicker(state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialogBox(initial: LocalTime?, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initial?.hour ?: 9, initial?.minute ?: 0, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ LocalTime.of(state.hour, state.minute)?.let(onPick) }) { Text("确定") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
        text = { TimePicker(state) },
    )
}

/** 提醒: none / on time / N minutes before / fixed date and time. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderEditor(choice: ReminderChoice?, startDate: LocalDate?, onChange: (ReminderChoice?) -> Unit, autoLabel: String? = null) {
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf<LocalDate?>(null) }
    SectionLabel("提醒")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (autoLabel != null) Chip(autoLabel, selected = choice == null, onClick = { onChange(null) })
        Chip("不提醒", selected = choice == ReminderChoice.None, onClick = { onChange(ReminderChoice.None) })
        ReminderChoice.minuteOptions.forEach { m ->
            Chip(ReminderChoice.label(m), selected = choice == ReminderChoice.MinutesBefore(m), onClick = { onChange(ReminderChoice.MinutesBefore(m)) })
        }
        Chip(
            (choice as? ReminderChoice.Fixed)?.let { "${it.date.iso} ${it.time.shortText}" } ?: "指定时间…",
            selected = choice is ReminderChoice.Fixed, onClick = { pickDate = true },
        )
    }
    if (startDate == null && choice is ReminderChoice.MinutesBefore) Text("无日期的待办没有提醒时间。", color = InkSecondary, fontSize = 12.sp)
    if (pickDate) DatePickerSheet((choice as? ReminderChoice.Fixed)?.date ?: startDate, { pickDate = false; pickTime = it }, { pickDate = false })
    pickTime?.let { d ->
        TimePickerDialogBox((choice as? ReminderChoice.Fixed)?.time, { t -> onChange(ReminderChoice.Fixed(d, t)); pickTime = null }, { pickTime = null })
    }
}

/** 重复 presets plus the custom editor. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepeatEditor(choice: RepeatChoice, startDate: LocalDate?, onChange: (RepeatChoice) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    SectionLabel("重复")
    if (startDate == null) { Text("设置日期后才能重复。", color = InkSecondary, fontSize = 13.sp); return }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RepeatPreset.entries.forEach { p ->
            Chip(p.title, selected = choice.preset == p, onClick = { if (p == RepeatPreset.CUSTOM) custom = true else onChange(choice.copy(preset = p)) })
        }
    }
    if (choice.preset != RepeatPreset.NONE) {
        val rule = try { choice.rule(startDate) } catch (_: Exception) { null }
        if (rule != null) {
            val preview = CreateTaskInput(title = "x", startDate = startDate, endDate = choice.endDate ?: QuickAddParser.seriesEnd(startDate, rule), repeatRule = rule)
            val days = ComposeLogic.occurrenceDays(preview)
            Text("共 ${days.size} 次" + (days.lastOrNull()?.let { "，到 $it" } ?: ""), color = InkSecondary, fontSize = 13.sp)
        }
        Chip("结束日期：" + (choice.endDate?.iso ?: "自动"), onClick = { pickEnd = true })
    }
    if (custom) CustomRepeatDialog(choice.custom, startDate, { c -> custom = false; onChange(choice.copy(preset = RepeatPreset.CUSTOM, custom = c)) }, { custom = false })
    if (pickEnd) DatePickerSheet(choice.endDate ?: startDate, { pickEnd = false; onChange(choice.copy(endDate = it)) }, { pickEnd = false })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomRepeatDialog(initial: CustomRepeat, start: LocalDate, onDone: (CustomRepeat) -> Unit, onDismiss: () -> Unit) {
    var c by remember { mutableStateOf(initial) }
    val error = remember(c) { try { c.toRule(start).encode(); null } catch (e: RecurrenceError) { e.message } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义重复") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("每")
                    OutlinedTextField(c.interval.toString(), { t -> t.filter(Char::isDigit).toIntOrNull()?.let { c = c.copy(interval = it) } }, Modifier.width(80.dp), singleLine = true)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LoopUnitKind.entries.forEach { u -> Chip(u.title, selected = c.unit == u, onClick = { c = c.copy(unit = u, dates = emptySet()) }) }
                }
                when (c.unit) {
                    LoopUnitKind.WEEK -> DateChips(listOf(1, 2, 3, 4, 5, 6, 0).map { it.toString() to "周" + LocalDate.weekdayShortNames[it] }, c.dates) { c = c.copy(dates = it) }
                    LoopUnitKind.MONTH -> DateChips((1..31).map { it.toString() to "$it" } + ("32" to "月末"), c.dates) { c = c.copy(dates = it) }
                    LoopUnitKind.LUNAR_MONTH -> DateChips((1..30).map { it.toString() to LunarCalendar.dayName(it) }, c.dates) { c = c.copy(dates = it) }
                    LoopUnitKind.YEAR -> Text("按开始日期每年重复。", color = InkSecondary, fontSize = 13.sp)
                    LoopUnitKind.LUNAR_YEAR -> Text("农历年请在快速输入里写，例如「每年农历八月十五」。", color = InkSecondary, fontSize = 13.sp)
                    LoopUnitKind.DAY -> Unit
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayFilter.entries.forEach { f -> Chip(f.title, selected = c.filter == f, onClick = { c = c.copy(filter = f) }) }
                }
                error?.let { Text(it, color = DangerRed, fontSize = 13.sp) }
            }
        },
        confirmButton = { TextButton({ onDone(c) }, enabled = error == null) { Text("确定") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DateChips(options: List<Pair<String, String>>, picked: Set<String>, onChange: (Set<String>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (code, label) -> Chip(label, selected = code in picked, onClick = { onChange(if (code in picked) picked - code else picked + code) }) }
    }
}

/** 子任务: add / remove. [progress] is read-only (done count of the occurrence being edited). */
@Composable
fun SubtaskEditor(titles: List<String>, progress: Pair<Int, Int>?, onChange: (List<String>) -> Unit) {
    var next by remember { mutableStateOf("") }
    SectionLabel("子任务" + (progress?.let { "  ${it.first}/${it.second}" } ?: ""))
    titles.forEachIndexed { index, title ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f))
            IconButton({ onChange(titles.filterIndexed { i, _ -> i != index }) }) { Icon(Icons.Filled.Close, "删除子任务") }
        }
    }
    if (titles.size < 20) Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(next, { next = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("添加子任务") })
        IconButton({ if (next.isNotBlank()) { onChange(titles + next.trim()); next = "" } }) { Icon(Icons.Filled.Add, "添加子任务") }
    }
}

@Composable
fun PlaceEditor(place: Place, onChange: (Place) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SectionLabel("地点")
    Chip(if (place.isEmpty) "添加地点…" else place.name.ifEmpty { "${place.latitude}, ${place.longitude}" }, selected = !place.isEmpty, onClick = { open = !open })
    if (open) LocationPickers.default.Content(place) { onChange(it); open = false }
}

/** Attachment names exist on synced tasks; they are shown but cannot be changed here. */
@Composable
fun AttachmentList(names: List<String>) {
    if (names.isEmpty()) return
    SectionLabel("附件（只读）")
    names.forEach { Text("· $it", fontSize = 14.sp) }
}
