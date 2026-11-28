package ai.racore.biandan.ui
import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
/**
 * The quick-action panel (Swift IOSQuickActionPanel): status, 改期, quadrant, list, pomodoro, and the bottom row
 * 收藏 / 重复规则 / 复制标题 / 删除. Every write goes through AppState and so through the write guard.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickActionPanel(st: AppState, id: String) {
    val item = st.snapshot.item(id)
    if (item == null) { st.panelId = null; return }
    val clipboard = LocalClipboardManager.current
    var deleting by remember { mutableStateOf(false) }
    var newList by remember { mutableStateOf(false) }
    val close = { st.panelId = null }
    val pending = item.status == OccurrenceStatus.PENDING
    ModalBottomSheet(onDismissRequest = { close() }, containerColor = BackgroundTop) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(item.task.taskTitle, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
            Text(scheduleText(item, st.today), color = InkSecondary, fontSize = 14.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (item.status) {
                    OccurrenceStatus.PENDING -> {
                        Chip("完成本次", color = Color4, onClick = { st.toggleDone(item); st.buzz(); close() })
                        Chip("放弃本次", color = DangerRed, onClick = { st.abandon(item); close() })
                    }
                    OccurrenceStatus.COMPLETED -> Chip("撤销完成", onClick = { st.toggleDone(item); close() })
                    else -> Chip("恢复", onClick = { st.toggleDone(item); close() })
                }
            }
            SectionLabel("改期" + if (item.task.isRepeating) "（只改这一次）" else "")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickDates.available(item, st.today).forEach { c ->
                    Chip(c.title, onClick = {
                        val date = QuickDates.date(c, st.today)
                        if (date == null) st.clearSchedule(item.task.id1) else st.rescheduleItem(item, date)
                        close()
                    })
                }
            }
            SectionLabel("移到象限")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Quadrant.entries.forEach { q -> Chip(q.title, selected = item.task.quadrant == q, color = quadrantColor(q), onClick = { st.setQuadrant(item.task.id1, q); close() }) }
            }
            SectionLabel("移到分类")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                st.snapshot.lists.forEach { l -> Chip(l.displayName, selected = item.task.id3 == l.id3, onClick = { st.setList(item.task.id1, l.id3); close() }) }
                Chip("＋ 新建分类", onClick = { newList = true })
            }
            if (pending) {
                SectionLabel("番茄钟")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 25, 45, 60).forEach { m -> Chip("$m 分钟", onClick = { st.startFocus(m, "", item); close() }) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (item.task.collected) "取消收藏" else "收藏", selected = item.task.collected, onClick = { st.toggleCollected(item); close() })
                Chip("重复规则", onClick = { st.detailId = item.id; close() })
                Chip("复制标题", onClick = { clipboard.setText(AnnotatedString(item.task.taskTitle)); st.toast = "已复制标题"; close() })
                Chip("删除", color = DangerRed, onClick = { deleting = true })
            }
        }
    }
    if (deleting) DeleteDialog(st, item, onDismiss = { deleting = false }, onDeleted = { close() })
    if (newList) ai.racore.biandan.shell.NewListDialog({ newList = false }) { name, color ->
        newList = false; st.createListThen(name, color) { st.setList(item.task.id1, it); close() }
    }
}
private val Color4 = androidx.compose.ui.graphics.Color(0xFF4CAF50)
