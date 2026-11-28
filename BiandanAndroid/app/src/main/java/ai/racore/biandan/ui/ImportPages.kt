@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.data.ImportSyncer
import ai.racore.biandan.data.SecretNames
import ai.racore.biandan.network.CalDavCalendar
import ai.racore.biandan.network.CalDavClient
import ai.racore.biandan.network.CalDavException
import ai.racore.biandan.network.CalDavPreset
import ai.racore.biandan.network.CalendarText
import ai.racore.biandan.session.Mode
import ai.racore.biandan.session.Session
import ai.racore.biandan.theme.*
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface ImportScreen {
    data object Hub : ImportScreen
    data class Add(val kind: ImportKind) : ImportScreen
    data class Edit(val source: ImportSource) : ImportScreen
    data class Log(val source: ImportSource) : ImportScreen
}

private fun stamp(ms: Long?) = ms?.let { SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(it)) } ?: "还没同步"

/** 设置 › 数据 › 导入日程 (Swift IOSImportHubView): add a source, list the imported calendars with their own period, per-source actions. */
@Composable
fun ImportHubPage(st: AppState, session: Session) {
    var screen by remember { mutableStateOf<ImportScreen>(ImportScreen.Hub) }
    var tick by remember { mutableIntStateOf(0) }
    val sources by produceState<List<ImportSource>>(emptyList(), tick, session.mode, session.importRunning) { value = withContext(Dispatchers.IO) { session.importer.sources() } }
    val writable by produceState(true, session.mode, tick) { value = session.importWritable() }
    when (val s = screen) {
        ImportScreen.Hub -> HubScreen(st, session, sources, writable, onOpen = { screen = it }, refresh = { tick++ })
        is ImportScreen.Add -> AddWizard(st, session, s.kind, onClose = { screen = ImportScreen.Hub; tick++ })
        is ImportScreen.Edit -> EditScreen(st, session, s.source, onClose = { screen = ImportScreen.Hub; tick++ })
        is ImportScreen.Log -> LogScreen(session, s.source, onClose = { screen = ImportScreen.Hub })
    }
}

@Composable
private fun KindIcon(kind: ImportKind) {
    val label = when (kind) { ImportKind.URL -> "链"; ImportKind.CALDAV -> "DAV"; ImportKind.SYSTEM -> "历"; ImportKind.FILE -> "ics" }
    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), color = BiandanAccent, modifier = Modifier.size(44.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun HubScreen(st: AppState, session: Session, sources: List<ImportSource>, writable: Boolean, onOpen: (ImportScreen) -> Unit, refresh: () -> Unit) {
    val scope = rememberCoroutineScope()
    var menuFor by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<ImportSource?>(null) }
    PageFrame("导入日程", onBack = { st.page = Page.Settings }) {
        if (!writable) Card {
            Text("当前是只读模式", fontWeight = FontWeight.Bold, color = DangerRed, fontSize = 15.sp)
            Text("导入会在便单里新建任务。云端写入开关关闭时不会导入，也不会改动任何数据；需要时到「诊断」里开启。", fontSize = 13.sp, color = InkSecondary)
        }
        session.importNotice?.let { Card { Text(it, fontSize = 14.sp, color = InkColor) } }
        Text("添加来源", color = InkSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
        Card {
            ImportKind.entries.forEach { k ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(ImportScreen.Add(k)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    KindIcon(k)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text(k.title, fontSize = 17.sp, color = InkColor); Text(k.subtitle, fontSize = 12.sp, color = InkSecondary) }
                    Text("›", fontSize = 20.sp, color = InkSecondary)
                }
            }
        }
        Text("已导入的日历", color = InkSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
        Card {
            if (sources.isEmpty()) Text("还没有导入来源", color = InkSecondary, fontSize = 15.sp)
            sources.forEach { src ->
                val running = src.id in session.importRunning
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    KindIcon(src.kind)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(src.name, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = InkColor)
                            if (src.completed) { Spacer(Modifier.width(8.dp)); Chip("已完成") }
                            if (!src.enabled) { Spacer(Modifier.width(8.dp)); Chip("已暂停") }
                        }
                        Text(ImportSchedule.periodText(src), fontSize = 14.sp, color = BiandanAccent)
                        Text("${src.kind.title} · 分类「${st.snapshot.list(src.listId)?.displayName ?: "已删除"}」", fontSize = 13.sp, color = InkSecondary)
                        Text(if (running) "正在同步…" else stamp(src.lastSyncAt), fontSize = 13.sp, color = InkSecondary)
                        var problem by remember(src.id, src.lastSyncAt, session.importRunning) { mutableStateOf<String?>(null) }
                        LaunchedEffect(src.id, src.lastSyncAt, session.importRunning) { problem = session.importer.logs(src.id, 1).firstOrNull()?.error }
                        problem?.let { Text("上次同步失败：$it", fontSize = 13.sp, color = DangerRed) }
                    }
                    Box {
                        TextButton(onClick = { menuFor = src.id }) { Text("…", fontSize = 22.sp, color = InkColor) }
                        DropdownMenu(expanded = menuFor == src.id, onDismissRequest = { menuFor = null }) {
                            if (src.kind.syncs) DropdownMenuItem(text = { Text("立即同步") }, onClick = {
                                menuFor = null
                                scope.launch { session.importNotice = session.runImport(src.id); refresh() }
                            })
                            DropdownMenuItem(text = { Text("编辑") }, onClick = { menuFor = null; onOpen(ImportScreen.Edit(src)) })
                            DropdownMenuItem(text = { Text("同步日志") }, onClick = { menuFor = null; onOpen(ImportScreen.Log(src)) })
                            DropdownMenuItem(text = { Text("移除", color = DangerRed) }, onClick = { menuFor = null; removing = src })
                        }
                    }
                }
            }
        }
        Text("同步", color = InkSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
        Card {
            val s = st.settings
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("自动同步", fontSize = 17.sp, color = InkColor)
                    Text("打开 App 时按各来源周期补同步，并由系统每 15 分钟左右在后台检查一次（系统可能推迟）", fontSize = 12.sp, color = InkSecondary)
                }
                Switch(s.importAutoSync, { on -> st.updateSettings { it.copy(importAutoSync = on) } })
            }
            Text("新来源默认周期", fontSize = 15.sp, color = InkColor)
            val def = if (s.importDefaultIntervalMinutes > 0) ImportSyncPeriod.Every(s.importDefaultIntervalMinutes) else ImportSyncPeriod.Once
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf<ImportSyncPeriod>(ImportSyncPeriod.Every(15), ImportSyncPeriod.Every(30), ImportSyncPeriod.Every(60), ImportSyncPeriod.Every(180), ImportSyncPeriod.Every(1440), ImportSyncPeriod.Once).forEach { p ->
                    Chip(p.title, selected = def == p, onClick = { st.updateSettings { it.copy(importDefaultIntervalMinutes = if (p is ImportSyncPeriod.Every) p.minutes else 0) } })
                }
            }
            Text("每个来源可单独设置同步周期；一次性导入后不再自动同步，之后仍可手动同步。", fontSize = 12.sp, color = InkSecondary)
        }
    }
    removing?.let { src ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("移除「${src.name}」？") },
            text = { Text("已导入的任务仍保留在分类里，只是不再同步。") },
            confirmButton = { TextButton(onClick = { removing = null; scope.launch { session.secrets.remove(SecretNames.caldavPassword(src.id)); session.importer.remove(src.id); refresh() } }) { Text("移除", color = DangerRed) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun PeriodList(selected: ImportSyncPeriod?, onSelect: (ImportSyncPeriod) -> Unit) {
    Card {
        ImportSyncPeriod.choices.forEach { p ->
            Row(Modifier.fillMaxWidth().clickable { onSelect(p) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(p.title, fontSize = 17.sp, color = InkColor, modifier = Modifier.weight(1f))
                if (p == selected) Text("✓", fontSize = 18.sp, color = BiandanAccent, fontWeight = FontWeight.Bold)
            }
        }
    }
    selected?.let { Text(it.caption, fontSize = 12.sp, color = InkSecondary, modifier = Modifier.padding(start = 8.dp)) }
}

private fun defaultPeriod(st: AppState): ImportSyncPeriod =
    if (st.settings.importDefaultIntervalMinutes > 0) ImportSyncPeriod.Every(st.settings.importDefaultIntervalMinutes) else ImportSyncPeriod.Once

private enum class Step(val title: String) { Address("订阅地址"), Account("CalDAV 账户"), Calendars("选择日历"), Period("同步周期"), File("ICS 文件") }

private fun steps(kind: ImportKind) = when (kind) {
    ImportKind.URL -> listOf(Step.Address, Step.Period)
    ImportKind.CALDAV -> listOf(Step.Account, Step.Calendars, Step.Period)
    ImportKind.SYSTEM -> listOf(Step.Calendars, Step.Period)
    ImportKind.FILE -> listOf(Step.File)
}

/** Add wizard (Swift IOSImportAddSheet). The sync period is always the LAST step; a file has none. */
@Composable
private fun AddWizard(st: AppState, session: Session, kind: ImportKind, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val all = remember(kind) { steps(kind) }
    var index by remember { mutableIntStateOf(0) }
    val step = all[index]
    var address by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var period by remember { mutableStateOf<ImportSyncPeriod?>(defaultPeriod(st)) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var davCalendars by remember { mutableStateOf<List<CalDavCalendar>>(emptyList()) }
    var sysCalendars by remember { mutableStateOf<List<SystemCalendarInfo>>(emptyList()) }
    val picked = remember { mutableStateListOf<String>() }
    var fileEvents by remember { mutableStateOf<List<ImportedEvent>?>(null) }
    var fileName by remember { mutableStateOf("") }
    var skipped by remember { mutableIntStateOf(0) }
    val reader = remember { ai.racore.biandan.importer.SystemCalendarReader(ctx) }
    DisposableEffect(Unit) { onDispose { password = "" } }

    fun loadSystem() { sysCalendars = reader.calendars(); if (sysCalendars.isEmpty()) error = "没有读到日历。请确认设备「日历」应用里已登录账户。" }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) loadSystem() else error = "没有日历访问权限，请在系统设置里允许「便单」读取日历" }
    LaunchedEffect(kind) { if (kind == ImportKind.SYSTEM) { if (reader.hasPermission) loadSystem() else permission.launch(Manifest.permission.READ_CALENDAR) } }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; error = null
            try {
                val (text, label) = withContext(Dispatchers.IO) {
                    val label = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "calendar.ics"
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("读不了这个文件")
                    if (bytes.size > 20 * 1024 * 1024) throw IllegalStateException("日历文件太大（超过 20 MB），没有读取")
                    CalendarText.decode(bytes) to label
                }
                if (!text.contains("BEGIN:VCALENDAR") && !text.contains("BEGIN:VEVENT")) { error = "「$label」不是日历文件（.ics）"; return@launch }
                val today = st.today
                val result = IcsImport.parse(text, today)
                if (result.events.isEmpty()) { error = "「$label」里没有可导入的日程（导入范围：过去 ${IcsImport.PAST_DAYS} 天到未来一年）"; return@launch }
                fileEvents = result.events; skipped = result.skipped; fileName = label
                if (name.isBlank()) name = result.name ?: label.substringBeforeLast('.')
            } catch (e: Exception) { error = e.message ?: "读不了这个文件" } finally { busy = false }
        }
    }

    val isLast = index == all.size - 1
    val canNext = when (step) {
        Step.Address -> ai.racore.biandan.network.IcsSubscription().url(address) != null
        Step.Account -> CalDavClient.serverUrl(server) != null && user.isNotBlank() && password.isNotEmpty()
        Step.Calendars -> picked.isNotEmpty()
        Step.Period -> period != null
        Step.File -> fileEvents != null && name.isNotBlank()
    }
    val primary = when {
        step == Step.Account -> "连接"
        step == Step.Calendars && kind == ImportKind.CALDAV || step == Step.Address || step == Step.Calendars -> "下一步"
        kind == ImportKind.URL -> "添加订阅"
        kind == ImportKind.FILE -> "导入"
        else -> "添加（${picked.size} 个日历）"
    }

    fun finish() {
        scope.launch {
            if (!session.importWritable()) { st.toast = "只读模式，未修改任何数据"; return@launch }
            busy = true; error = null
            try {
                val c = session.importer
                val importCtx = ImportContextFactory.make(st)
                when (kind) {
                    ImportKind.URL -> {
                        val url = ai.racore.biandan.network.IcsSubscription().url(address)!!
                        val nm = name.trim().ifEmpty { url.host }
                        val s = withContext(Dispatchers.IO) { c.addSource(ImportKind.URL, nm, address.trim(), null, period!!, importCtx) }
                        session.importNotice = "已订阅「$nm」：" + session.runImport(s.id)
                    }
                    ImportKind.CALDAV -> {
                        val lines = ArrayList<String>()
                        for (cal in davCalendars.filter { it.url.toString() in picked }) {
                            val nm = caldavName(name.ifBlank { server.trim() }, cal.name)
                            val s = withContext(Dispatchers.IO) { c.addSource(ImportKind.CALDAV, nm, cal.url.toString(), user.trim(), period!!, importCtx) }
                            session.secrets.put(SecretNames.caldavPassword(s.id), password)
                            lines += "「$nm」" + session.runImport(s.id)
                        }
                        session.importNotice = lines.joinToString("；")
                    }
                    ImportKind.SYSTEM -> {
                        val lines = ArrayList<String>()
                        for (cal in sysCalendars.filter { it.id in picked }) {
                            val nm = if (cal.account.isBlank() || cal.account == cal.title) cal.title else "${cal.account}·${cal.title}"
                            val s = withContext(Dispatchers.IO) { c.addSource(ImportKind.SYSTEM, nm, cal.id, null, period!!, importCtx) }
                            lines += "「$nm」" + session.runImport(s.id)
                        }
                        session.importNotice = lines.joinToString("；")
                    }
                    ImportKind.FILE -> {
                        val out = withContext(Dispatchers.IO) { c.importFile(name.trim(), fileName, fileEvents.orEmpty(), importCtx) }
                        session.importNotice = if (out.error != null) "导入失败：${out.error}" else "已导入「${name.trim()}」：" + out.counts.summary
                    }
                }
                st.buzz()
                onClose()
            } catch (e: Exception) { error = e.message ?: "添加失败" } finally { busy = false }
        }
    }

    fun next() {
        error = null
        if (step == Step.Account) {
            scope.launch {
                busy = true
                try {
                    val url = CalDavClient.serverUrl(server)!!
                    val found = withContext(Dispatchers.IO) { CalDavClient(user.trim(), password).discover(url) }
                    davCalendars = found; picked.clear(); if (found.size == 1) picked += found[0].url.toString()
                    index++
                } catch (e: CalDavException) { error = e.message } catch (e: Exception) { error = "网络错误：连不上服务器" } finally { busy = false }
            }
        } else if (isLast) finish() else index++
    }

    PageFrame("${kind.title} · ${step.title}", onBack = { if (index > 0) index-- else onClose() }) {
        when (step) {
            Step.Address -> {
                Card {
                    OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("订阅地址") }, placeholder = { Text("webcal://… 或 https://…ics") })
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("名称（可留空）") })
                }
                Text("支持 webcal:// 和 https://。订阅是只读的，便单不会改动原日历。", fontSize = 12.sp, color = InkSecondary)
            }
            Step.Account -> {
                Card {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CalDavPreset.all.forEach { p -> Chip(p.name, selected = server == p.server && p.server.isNotEmpty(), onClick = { server = p.server; if (name.isBlank()) name = p.name.takeIf { p.id != "custom" }.orEmpty() }) }
                    }
                    OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("服务器地址") }, placeholder = { Text("https://caldav.example.com") })
                    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("用户名") })
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("密码") }, visualTransformation = PasswordVisualTransformation())
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("账户名称（用于分类名，可留空）") })
                }
                Text("密码只保存在本机钥匙串加密文件里，不写入日志。多数服务要用 App 里生成的专用密码。", fontSize = 12.sp, color = InkSecondary)
            }
            Step.Calendars -> Card {
                if (kind == ImportKind.CALDAV) davCalendars.forEach { cal -> CalendarPick(cal.name, cal.url.host, cal.url.toString() in picked) { toggle(picked, cal.url.toString()) } }
                else {
                    if (sysCalendars.isEmpty() && !reader.hasPermission) Button({ permission.launch(Manifest.permission.READ_CALENDAR) }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text("允许读取日历", color = Color.White) }
                    sysCalendars.forEach { cal -> CalendarPick(cal.title, cal.account, cal.id in picked) { toggle(picked, cal.id) } }
                }
            }
            Step.Period -> {
                Card {
                    Text(if (kind == ImportKind.CALDAV || kind == ImportKind.SYSTEM) "${picked.size} 个日历" else "订阅", color = InkSecondary, fontSize = 13.sp)
                    if (kind == ImportKind.URL) OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("名称") }, placeholder = { Text(ai.racore.biandan.network.IcsSubscription().url(address)?.host ?: "订阅日历") })
                }
                Text("同步周期", color = InkSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
                PeriodList(period) { period = it }
            }
            Step.File -> {
                Card {
                    Button({ opener.launch(arrayOf("text/calendar", "application/octet-stream", "text/plain")) }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text(if (fileEvents == null) "选择 .ics 文件" else "重新选择", color = Color.White) }
                    fileEvents?.let { ev ->
                        Text("$fileName：${ev.size} 条日程" + if (skipped > 0) "（跳过 $skipped 条）" else "", fontSize = 15.sp, color = InkColor)
                        ev.take(5).forEach { Text("· ${it.title.ifBlank { "（无标题）" }}  ${it.startDate.month}月${it.startDate.day}日" + (it.startTime?.let { t -> " ${t.shortText}" } ?: " 全天"), fontSize = 13.sp, color = InkSecondary) }
                        if (ev.size > 5) Text("…", color = InkSecondary)
                        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("分类名称") })
                    }
                }
                Text("文件只导入一次，没有同步周期。再次导入同一个文件时只补新增和修改的日程。", fontSize = 12.sp, color = InkSecondary)
            }
        }
        error?.let { Text(it, color = DangerRed, fontSize = 14.sp) }
        Button(onClick = { next() }, enabled = canNext && !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp) else Text(primary, color = Color.White)
        }
    }
}

private fun toggle(list: MutableList<String>, id: String) { if (id in list) list.remove(id) else list += id }
private fun caldavName(account: String, calendar: String): String {
    val a = account.trim(); val c = calendar.trim()
    return when { a.isEmpty() -> c.ifEmpty { "CalDAV 日历" }; c.isEmpty() || c == a -> a; else -> "$a·$c" }
}

@Composable
private fun CalendarPick(title: String, subtitle: String, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, { onClick() })
        Column { Text(title, fontSize = 16.sp, color = InkColor); if (subtitle.isNotBlank()) Text(subtitle, fontSize = 12.sp, color = InkSecondary) }
    }
}

/** Builds the write context from the current settings. */
internal object ImportContextFactory {
    fun make(st: AppState) = ai.racore.biandan.data.ImportContext(st.today, st.settings.weekStart, st.settings.chinaMakeup)
}

@Composable
private fun EditScreen(st: AppState, session: Session, source: ImportSource, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(source.name) }
    var listId by remember { mutableStateOf(source.listId) }
    var period by remember { mutableStateOf(source.period) }
    var address by remember { mutableStateOf(source.address) }
    var user by remember { mutableStateOf(source.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(source.enabled) }
    var move by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { password = "" } }
    PageFrame("编辑来源", onBack = onClose) {
        Card {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("名称") })
            if (source.kind == ImportKind.URL || source.kind == ImportKind.CALDAV) OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("地址") })
            if (source.kind == ImportKind.CALDAV) {
                OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("用户名") })
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("密码（留空不改）") }, visualTransformation = PasswordVisualTransformation())
            }
            if (source.kind.syncs) Row(verticalAlignment = Alignment.CenterVertically) { Text("自动同步", Modifier.weight(1f), fontSize = 16.sp, color = InkColor); Switch(enabled, { enabled = it }) }
        }
        Text("分类", color = InkSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
        Card {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                st.snapshot.lists.forEach { l -> Chip(l.displayName, selected = l.id3 == listId, onClick = { listId = l.id3 }) }
            }
            if (listId != source.listId) Row(Modifier.clickable { move = !move }, verticalAlignment = Alignment.CenterVertically) { Checkbox(move, { move = it }); Text("同时移动已导入的任务", fontSize = 14.sp, color = InkColor) }
        }
        if (source.kind.syncs) { Text("同步周期", color = InkSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp)); PeriodList(period) { period = it } }
        error?.let { Text(it, color = DangerRed, fontSize = 14.sp) }
        Button(onClick = {
            scope.launch {
                if (!session.importWritable()) { st.toast = "只读模式，未修改任何数据"; return@launch }
                try {
                    val updated = source.copy(name = name.trim().ifEmpty { source.name }, listId = listId, period = period, address = address.trim().ifEmpty { source.address }, username = user.trim().ifEmpty { null }.takeIf { source.kind == ImportKind.CALDAV }, enabled = enabled)
                    if (password.isNotEmpty()) session.secrets.put(SecretNames.caldavPassword(source.id), password)
                    withContext(Dispatchers.IO) { session.importer.update(updated, move) }
                    onClose()
                } catch (e: Exception) { error = e.message ?: "保存失败" }
            }
        }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text("保存", color = Color.White) }
    }
}

@Composable
private fun LogScreen(session: Session, source: ImportSource, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val logs by produceState<List<ai.racore.biandan.data.ImportLogEntity>>(emptyList(), tick) { value = withContext(Dispatchers.IO) { session.importer.logs(source.id, 100) } }
    PageFrame("同步日志 · ${source.name}", onBack = onClose) {
        Card {
            if (logs.isEmpty()) Text("还没有同步记录", color = InkSecondary)
            logs.forEach { l ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row { Text(stamp(l.at), fontSize = 14.sp, color = InkColor, modifier = Modifier.weight(1f)); Text(if (l.error == null) "成功" else "失败", fontSize = 14.sp, color = if (l.error == null) InkColor else DangerRed) }
                    Text(if (l.error == null) ImportCounts(added = l.added, updated = l.updated, removed = l.removed).summary else l.error!!, fontSize = 13.sp, color = if (l.error == null) InkSecondary else DangerRed)
                }
            }
        }
        if (logs.isNotEmpty()) OutlinedButton({ scope.launch { withContext(Dispatchers.IO) { session.importer.clearLogs(source.id) }; tick++ } }, Modifier.fillMaxWidth()) { Text("清空日志", color = DangerRed) }
        Text("日志里不含密码、订阅地址和任务内容。", fontSize = 12.sp, color = InkSecondary)
    }
}
