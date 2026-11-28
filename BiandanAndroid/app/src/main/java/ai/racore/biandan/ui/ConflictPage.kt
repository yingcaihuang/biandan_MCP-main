package ai.racore.biandan.ui
import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
/** 日程冲突: overlapping timed items in the next days, grouped per day (Swift AppModel+Conflicts). Same source as the drawer badge. */
@Composable
fun ConflictPage(st: AppState) {
    val groups = st.conflicts
    // 一行一张卡片（用户偏好，平板也不用多列网格）；宽屏下居中并限制最大宽度，避免卡片过宽。
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(1),
        modifier = Modifier.fillMaxHeight().widthIn(max = ListMaxWidth).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                if (groups.isEmpty()) "未来 ${ScheduleConflicts.HORIZON_DAYS} 天没有时间重叠的日程" else "未来 ${ScheduleConflicts.HORIZON_DAYS} 天有 ${groups.size} 处时间重叠",
                color = InkSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
        items(groups, key = { it.id }) { g -> ConflictCard(st, g) }
    }
    }
}
@Composable
private fun ConflictCard(st: AppState, g: ScheduleConflictGroup) {
    Surface(shape = RoundedCornerShape(28.dp), color = CardColor, border = BorderStroke(1.dp, OutlineColor), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ScheduleConflicts.dayText(g.day, st.today), fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                Text(ScheduleConflicts.rangeText(g.start, g.end), color = DangerRed, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            g.slots.forEach { slot ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color_White).clickable { st.detailId = slot.item.id }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(listColorOf(st.snapshot, slot.item.task.id3)))
                    Spacer(Modifier.width(10.dp))
                    Text(ScheduleConflicts.shortTitle(slot.item), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text(ScheduleConflicts.rangeText(slot.start, slot.end), color = InkSecondary, fontSize = 13.sp)
                }
            }
        }
    }
}
private val Color_White = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f)
