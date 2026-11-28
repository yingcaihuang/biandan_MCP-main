package ai.racore.biandan.ui
import ai.racore.biandan.notify.AndroidAlarmGateway
import ai.racore.biandan.notify.Notifier
import ai.racore.biandan.theme.*
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
@Composable
fun NotificationsPage(st: AppState) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    // Permission state changes outside the app (system settings), so re-read it whenever the page resumes.
    DisposableEffect(ctx) {
        val lifecycle = (ctx as? androidx.activity.ComponentActivity)?.lifecycle
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle?.addObserver(obs)
        onDispose { lifecycle?.removeObserver(obs) }
    }
    val allowed = remember(tick) { Notifier.canPost(ctx) }
    val exact = remember(tick) { AndroidAlarmGateway(ctx).canScheduleExact() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    PageFrame("通知与提醒", onBack = { st.page = Page.Settings }) {
        Card {
            Line("通知权限", if (allowed) "已允许" else "未允许")
            if (!allowed) {
                Text("没有通知权限时，待办提醒和番茄钟结束提醒都不会显示。", color = InkSecondary, fontSize = 13.sp)
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text("允许通知", color = Color.White) }
            }
            Line("精确闹钟", if (exact) "已允许" else "未允许（提醒可能延迟几分钟）")
            if (!exact && Build.VERSION.SDK_INT >= 31) OutlinedButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
            }) { Text("去设置精确闹钟", color = InkColor) }
            Button(onClick = {
                Notifier.createChannels(ctx)
                if (Notifier.canPost(ctx)) { Notifier.post(ctx, Notifier.ID_TEST, Notifier.test(ctx)); st.toast = "已发送测试通知" } else st.toast = "请先允许通知权限"
            }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text("发送测试通知", color = Color.White) }
        }
        Card {
            Text("后台运行（华为 / 荣耀 / 小米等）", fontSize = 17.sp, color = InkColor)
            Text("这些系统会在锁屏后冻结后台应用，提醒就不会准时响。请这样设置：", color = InkSecondary, fontSize = 13.sp)
            Text("1. 设置 › 电池 › 启动管理，找到「变单」，关闭自动管理，打开自启动、关联启动、后台活动。\n2. 设置 › 电池 › 忽略电池优化，把「变单」设为不优化。\n3. 在最近任务里给「变单」加锁，避免被一键清理。", color = InkColor, fontSize = 14.sp)
            OutlinedButton(onClick = {
                try { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                catch (_: Exception) { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
            }) { Text("打开电池优化设置", color = InkColor) }
        }
    }
}
