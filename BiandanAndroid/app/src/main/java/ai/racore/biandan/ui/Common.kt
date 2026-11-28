package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun listColorOf(s: DataSnapshot, id3: String): Color =
    Color(0xFF000000L or (s.list(id3)?.color?.hex ?: ListColor.palette[0]).toLong())

fun quadrantColor(q: Quadrant): Color = when (q) {
    Quadrant.IMPORTANT_URGENT -> QuadrantUrgentImportant
    Quadrant.IMPORTANT_NOT_URGENT -> Color(0xFFE6B800)
    Quadrant.NOT_IMPORTANT_URGENT -> QuadrantUrgent
    Quadrant.NEITHER -> QuadrantNeither
}

private fun md(d: LocalDate) = "${d.month}月${d.day}日"
private fun rel(d: LocalDate, today: LocalDate) = when (today.daysTo(d)) { 0 -> "今天"; 1 -> "明天"; -1 -> "昨天"; else -> md(d) }

fun timeText(o: Occurrence): String {
    val all = o.validStartTime.startsWith("00:00") && o.validEndTime.startsWith("23:59")
    return if (all) "全天" else "${o.validStartTime.take(5)}-${o.validEndTime.take(5)}"
}

fun scheduleText(i: OccurrenceItem, today: LocalDate): String {
    if (i.task.undated) return "无日期"
    val s = i.occurrence.startDate ?: return ""
    val e = i.occurrence.endDate ?: s
    val suffix = (if (i.task.isRepeating) " " else "").let { timeText(i.occurrence) }
    val head = if (s == e) rel(s, today) + " " else "${md(s)} > ${md(e)}"
    val rep = if (i.task.isRepeating) "（每天）".takeIf { i.task.isHabit } ?: "（重复）" else ""
    return head + suffix + rep
}

fun dueLabel(i: OccurrenceItem, today: LocalDate): String {
    if (i.status != OccurrenceStatus.PENDING) return i.status.title
    if (i.task.undated) return ""
    val s = i.occurrence.startDate ?: return ""
    val e = i.occurrence.endDate ?: s
    return when {
        e < today -> "已逾期 ${e.daysTo(today)} 天"
        s <= today -> if (e == today || s == e) "今天" else if (today.daysTo(e) == 0) "今天" else "还有 ${today.daysTo(e)} 天"
        else -> "还有 ${today.daysTo(s)} 天"
    }
}

@Composable
fun CategoryTag(name: String, color: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(name, fontSize = 13.sp, color = InkColor.copy(alpha = 0.75f))
    }
}

@Composable
fun Chip(text: String, selected: Boolean = false, onClick: (() -> Unit)? = null, color: Color = BiandanAccent) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) color.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.7f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(text, fontSize = 14.sp, color = if (selected) color else InkColor, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) }
}

val Gap8: Dp = 8.dp
