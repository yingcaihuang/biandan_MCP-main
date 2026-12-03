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
 * The quick-action panel (Swift IOSQuickActionPanel): status, then one segment at a time
 * 改期 | 象限 | 分类 | 番茄钟 (particle pickers, remembered in AppState.panelSegment), and the bottom row
 * 收藏 / 重复规则 / 复制标题 / 删除. Every write goes through AppState and so through the write guard.
 * The pickers swallow their own drags, so dragging a slider never drags the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickActionPanel(st: AppState, id: String) {
    val item = st.snapshot.item(id)
    if (item == null) { st.panelId = null; return }
    val clipboard = LocalClipboardManager.current
    var deleting by remember { mutableStateOf(false) }
    val close = { st.panelId = null }
    val pending = item.status == OccurrenceStatus.PENDING
    // 已完成、已放弃的任务没有改期和番茄钟。
    val segments = PanelSegment.entries.filter { pending || (it != PanelSegment.Reschedule && it != PanelSegment.Focus) }
    val segment = st.panelSegment.takeIf { it in segments } ?: segments.first()
    // 直接全部展开：半展开时确认按钮会落在屏幕外。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { close() }, sheetState = sheetState, containerColor = BackgroundTop) {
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
            SegmentBar(segments, segment, { it.title }) { st.panelSegment = it }
            when (segment) {
                PanelSegment.Reschedule -> RescheduleChooser(st, item) { close() }
                PanelSegment.Quadrant -> QuadrantChooser(st, item) { close() }
                PanelSegment.Category -> ListChooser(st, item) { close() }
                PanelSegment.Focus -> FocusChooser(st, item) { close() }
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
}
private val Color4 = androidx.compose.ui.graphics.Color(0xFF4CAF50)
