package ai.racore.biandan.ui
import ai.racore.biandan.session.DiagnosticsInfo
import ai.racore.biandan.session.DiagnosticsText
import ai.racore.biandan.session.Mode
import ai.racore.biandan.session.Session
import ai.racore.biandan.theme.*
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PageFrame(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onBack)
    WarmBackground(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("‹ 返回", color = InkColor, fontSize = 17.sp) }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
@Composable
internal fun Card(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = CardColor.copy(alpha = 0.92f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}
@Composable
internal fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = InkSecondary, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(value, color = InkColor, fontSize = 15.sp)
    }
}
private fun fmt(ms: Long?) = ms?.let { SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(it)) } ?: "尚未同步"

@Composable
fun SettingsPage(st: AppState, session: Session) {
    var confirmClear by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PageFrame("设置", onBack = { st.page = Page.None }) {
        Card {
            Text(session.account ?: "未登录", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = InkColor)
            Text(if (session.mode == Mode.Demo) "演示模式（本地假数据）" else "华为账号 · 只读同步", color = InkSecondary, fontSize = 14.sp)
            Line("最近同步", fmt(session.lastSyncAt))
            session.lastError?.let { Text("最近错误：$it", color = DangerRed, fontSize = 13.sp) }
            Button(onClick = { st.page = Page.None; scope.launch { session.syncNow() } }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text("立即同步", color = Color.White) }
        }
        Card {
            Row(Modifier.fillMaxWidth().clickable { st.page = Page.Notifications }.padding(vertical = 6.dp)) {
                Text("通知与提醒", fontSize = 18.sp, color = InkColor, modifier = Modifier.weight(1f))
                Text("›", fontSize = 18.sp, color = InkSecondary)
            }
            Row(Modifier.fillMaxWidth().clickable { st.page = Page.Diagnostics }.padding(vertical = 6.dp)) {
                Text("诊断", fontSize = 18.sp, color = InkColor, modifier = Modifier.weight(1f))
                Text("›", fontSize = 18.sp, color = InkSecondary)
            }
        }
        Card {
            OutlinedButton(onClick = { st.page = Page.None; session.signOut(clear = false) }, modifier = Modifier.fillMaxWidth()) { Text("退出登录（保留缓存）", color = InkColor) }
            OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth()) { Text("退出并清除本机数据", color = DangerRed) }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("清除本机数据？") },
        text = { Text("只删除本机的缓存副本，云端数据不受影响。") },
        confirmButton = { TextButton(onClick = { confirmClear = false; st.page = Page.None; session.signOut(clear = true) }) { Text("退出并清除", color = DangerRed) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
    )
}

@Composable
fun DiagnosticsPage(st: AppState, session: Session) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val info by produceState<DiagnosticsInfo?>(null, tick, session.lastSyncAt, session.mode) { value = session.diagnostics() }
    var confirmWrites by remember { mutableStateOf(false) }
    PageFrame("诊断", onBack = { st.page = Page.Settings }) {
        val i = info
        if (i == null) { Text("读取中…", color = InkSecondary); return@PageFrame }
        Card {
            Line("登录状态", when (i.mode) { Mode.Real -> "已登录"; Mode.Demo -> "演示模式"; Mode.SignedOut -> "未登录" })
            Line("账号昵称", i.account ?: "无")
            Line("版本", i.appVersion)
            Line("最近同步", fmt(i.lastSyncAt))
            Line("需重新登录前", i.reloginDays?.let { "约 $it 天" } ?: "未知")
            Line("后台同步", i.workState)
            if (session.sync.running) Line("同步中", session.sync.text)
        }
        Card {
            Text("数据条数（云端拉取 / 本机）", color = InkSecondary, fontSize = 14.sp)
            ai.racore.biandan.core.RecordKind.values().forEach { k -> Line(DiagnosticsText.kind(k), "${i.pulled[k] ?: "-"} / ${i.local[k] ?: "-"}") }
            Line("待上传修改", "${i.outboxPending}")
        }
        Card {
            Text("最近错误", color = InkSecondary, fontSize = 14.sp)
            Text(i.lastError ?: "无", color = if (i.lastError != null) DangerRed else InkColor, fontSize = 14.sp)
        }
        Card {
            Text("高级", color = InkSecondary, fontSize = 14.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("允许写入云端", fontSize = 17.sp, color = InkColor)
                    Text("默认关闭。开启后本机修改才会上传，会修改真实云端数据。", fontSize = 12.sp, color = InkSecondary)
                }
                Switch(checked = i.writesEnabled, onCheckedChange = { on -> if (on) confirmWrites = true else scope.launch { session.setWrites(false); tick++ } })
            }
        }
        Button(onClick = { scope.launch { session.syncNow(); tick++ } }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent), modifier = Modifier.fillMaxWidth()) { Text("立即同步", color = Color.White) }
        OutlinedButton(onClick = {
            val file = File(File(ctx.cacheDir, "diagnostics").apply { mkdirs() }, "biandan-diagnostics.txt")
            file.writeText(DiagnosticsText.render(i))
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.diagnostics", file)
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "导出脱敏诊断日志"))
        }, modifier = Modifier.fillMaxWidth()) { Text("导出脱敏诊断日志", color = InkColor) }
    }
    if (confirmWrites) AlertDialog(
        onDismissRequest = { confirmWrites = false },
        title = { Text("允许写入云端？") },
        text = { Text("将修改你的真实云端数据。仅在确认要测试写入时开启。") },
        confirmButton = { TextButton(onClick = { confirmWrites = false; scope.launch { session.setWrites(true); tick++ } }) { Text("开启", color = DangerRed) } },
        dismissButton = { TextButton(onClick = { confirmWrites = false }) { Text("取消") } },
    )
}
