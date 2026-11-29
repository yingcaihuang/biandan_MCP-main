package ai.racore.biandan.widget
import ai.racore.biandan.BiandanApp
import ai.racore.biandan.MainActivity
import ai.racore.biandan.core.LocalDate
import ai.racore.biandan.session.Mode
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.first

private val Ink = ColorProvider(Color(0xFF2B2118))
private val Muted = ColorProvider(Color(0xFF8A7B6B))
private val Accent = ColorProvider(Color(0xFFF08A1C))
private val Bg = ColorProvider(Color(0xFFFFF6E8))

/**
 * 今日待办 widget. Read-only: it reads the snapshot of whichever database the Session currently uses (demo vs real mirror),
 * never writes, never touches the network, and a tap on it only opens the app. Signed out shows a sign-in hint.
 */
class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as BiandanApp
        val session = app.session
        val signedOut = session.mode == Mode.SignedOut
        val today = LocalDate.fromEpochDays(java.time.LocalDate.now().toEpochDay().toInt())
        val snap = if (signedOut) null else session.source.snapshot.first()
        provideContent {
            val h = androidx.glance.LocalSize.current.height
            val limit = ((h.value - 44f) / 26f).toInt().coerceIn(1, 8)
            val model = snap?.let { TodayWidgetModel.build(it, today, limit) }
            Content(model, signedOut)
        }
    }
    @Composable
    private fun Content(model: WidgetModel?, signedOut: Boolean) {
        Column(
            GlanceModifier.fillMaxSize().background(Bg).cornerRadius(22.dp).padding(12.dp).clickable(actionStartActivity<MainActivity>()),
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("今日待办", style = TextStyle(color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight())
                if (model != null) Text("${model.total}", style = TextStyle(color = Accent, fontSize = 15.sp, fontWeight = FontWeight.Bold))
            }
            Spacer(GlanceModifier.height(6.dp))
            when {
                signedOut -> Text("请先打开便单登录", style = TextStyle(color = Muted, fontSize = 13.sp))
                model == null || model.rows.isEmpty() -> Text("今天没有待办", style = TextStyle(color = Muted, fontSize = 13.sp))
                else -> {
                    model.rows.forEach { r ->
                        Row(GlanceModifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(r.time, style = TextStyle(color = Muted, fontSize = 12.sp), modifier = GlanceModifier.width(40.dp))
                            Text(r.title, style = TextStyle(color = Ink, fontSize = 14.sp), maxLines = 1)
                        }
                    }
                    if (model.more > 0) Text("还有 ${model.more} 项", style = TextStyle(color = Muted, fontSize = 12.sp))
                }
            }
        }
    }
    companion object {
        /** Re-render every placed instance (called after a sync and after local edits). */
        suspend fun refreshAll(context: Context) {
            val ids = GlanceAppWidgetManager(context).getGlanceIds(TodayWidget::class.java)
            if (ids.isEmpty()) return
            ids.forEach { TodayWidget().update(context, it) }
        }
    }
}
class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}
