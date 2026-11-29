package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Saves a [LocalDate] across rotation as its epoch day. */
internal val DaySaver = androidx.compose.runtime.saveable.Saver<LocalDate, Int>(
    save = { it.daysSinceEpoch }, restore = { LocalDate.fromEpochDays(it) },
)
private enum class Scale(val label: String) { Week("周"), Month("月"), Year("年") }

private fun eventsOn(items: List<OccurrenceItem>, day: LocalDate) = items.filter { it.occurrence.overlaps(day, day) }
/** First day of the week containing [d], for a week that starts on [weekStart] (0 = Sunday). */
private fun weekStartOf(d: LocalDate, weekStart: Int) = d.plusDays(-floorMod(d.weekday - weekStart, 7))
private fun weekdayNames(weekStart: Int) = (0..6).map { LocalDate.weekdayShortNames[(it + weekStart) % 7] }
/** 休 on a weekday that became a day off, 班 on a weekend that became a workday (only when the 调休 setting is on). */
private fun makeupMark(st: AppState, d: LocalDate): String? =
    if (st.settings.chinaMakeup && d in ChinaMakeup.days) (if (d.pythonWeekday < 5) "休" else "班") else null
@Composable
private fun MakeupTag(text: String) {
    Text(text, fontSize = 8.sp, color = if (text == "休") Color(0xFF2E9E5B) else DangerRed, fontWeight = FontWeight.Bold)
}

@Composable
fun CalendarPage(st: AppState) {
    var scale by rememberSaveable { mutableStateOf(Scale.Month) }
    var anchor by rememberSaveable(stateSaver = DaySaver) { mutableStateOf(st.today) }
    val selected = st.calendarSelected ?: st.today
    val setSelected: (LocalDate) -> Unit = { st.calendarSelected = it }
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    val all = remember(st.snapshot) { st.snapshot.items(OccurrenceQuery(status = QueryStatus.ALL)).filter { !it.task.undated } }
    val title = when (scale) {
        Scale.Year -> "${anchor.year}年"
        else -> "${anchor.year}年${anchor.month}月"
    }
    fun move(dir: Int) {
        anchor = when (scale) {
            Scale.Week -> anchor.plusDays(7 * dir)
            Scale.Month -> anchor.firstOfMonth.plusMonths(dir)
            Scale.Year -> anchor.plusMonths(12 * dir)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { TimelineCard(st, TimelinePrefs.Page.CALENDAR) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ move(-1) }) { Icon(Icons.Filled.ChevronLeft, "上一页") }
            Text(title, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.clickable { anchor = st.today; setSelected(st.today) })
            IconButton({ move(1) }) { Icon(Icons.Filled.ChevronRight, "下一页") }
            Spacer(Modifier.weight(1f))
            Scale.entries.forEach { Chip(it.label, selected = it == scale, onClick = { scale = it }); Spacer(Modifier.width(4.dp)) }
        }
        when (scale) {
            Scale.Week -> WeekView(st, all, anchor, selected) { setSelected(it) }
            Scale.Month -> MonthView(st, all, anchor, selected, panelOpen, { panelOpen = !panelOpen }) { setSelected(it); panelOpen = true }
            Scale.Year -> YearView(st, all, anchor.year) { m -> anchor = LocalDate.of(anchor.year, m, 1)!!; scale = Scale.Month }
        }
    }
}

@Composable
private fun WeekView(st: AppState, all: List<OccurrenceItem>, anchor: LocalDate, selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    val start = weekStartOf(anchor, st.settings.weekStart)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (i in 0..6) {
            val d = start.plusDays(i)
            val n = eventsOn(all, d).size
            val sel = d == selected
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (sel) BiandanAccent else CardColor)
                    .clickable { onSelect(d) }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(LocalDate.weekdayShortNames[d.weekday], fontSize = 13.sp, color = if (sel) Color.White else InkSecondary)
                Text("${d.day}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else if (d == st.today) BiandanAccent else InkColor)
                Text(makeupMark(st, d) ?: LunarCalendar.cellLabel(d), fontSize = 10.sp, maxLines = 1, color = if (sel) Color.White else InkSecondary)
                Text(if (n > 0) "$n" else " ", fontSize = 12.sp, color = if (sel) Color.White else BiandanAccent)
            }
        }
    }
    val day = eventsOn(all, selected)
    Text(selected.shortTitle + " · ${day.size} 条", modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = InkSecondary)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(day, key = { it.id }) { ItemCard(st, it) }
    }
}

@Composable
private fun ColumnScope.MonthView(
    st: AppState, all: List<OccurrenceItem>, anchor: LocalDate, selected: LocalDate,
    panelOpen: Boolean, onTogglePanel: () -> Unit, onSelect: (LocalDate) -> Unit,
) {
    val first = anchor.firstOfMonth
    val gridStart = weekStartOf(first, st.settings.weekStart)
    val rows = 6
    val byDay = remember(all, anchor, st.settings.weekStart) { CalendarAggregate.index(all, gridStart, gridStart.plusDays(rows * 7 - 1)) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        weekdayNames(st.settings.weekStart).forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, color = InkSecondary, fontSize = 13.sp) }
    }
    // The grid takes the remaining height; events are drawn inside the day cells.
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        val cellH = maxHeight / rows
        val barH = 15.dp
        val bars = (((cellH - (if (cellH >= 56.dp) 34.dp else 24.dp)) / barH).toInt()).coerceIn(0, 4)
        Column(Modifier.fillMaxSize()) {
            for (r in 0 until rows) Row(Modifier.weight(1f).fillMaxWidth()) {
                for (c in 0..6) {
                    val d = gridStart.plusDays(r * 7 + c)
                    val list = byDay[d].orEmpty()
                    val inMonth = d.month == first.month
                    Column(
                        Modifier.weight(1f).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (d == selected) BiandanAccent.copy(alpha = 0.14f) else CardColor.copy(alpha = if (inMonth) 0.9f else 0.4f))
                            .clickable { onSelect(d) }.padding(2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(20.dp).clip(CircleShape).background(if (d == st.today) BiandanAccent else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) { Text("${d.day}", fontSize = 11.sp, color = if (d == st.today) Color.White else if (inMonth) InkColor else InkSecondary.copy(alpha = 0.5f)) }
                            makeupMark(st, d)?.let { MakeupTag(it) }
                        }
                        if (cellH >= 56.dp) Text(LunarCalendar.cellLabel(d), fontSize = 8.sp, maxLines = 1, color = InkSecondary.copy(alpha = if (inMonth) 1f else 0.5f))
                        val shown = if (list.size > bars && bars > 0) bars - 1 else bars
                        CalendarAggregate.split(list, shown).first.forEach { e ->
                            val col = listColorOf(st.snapshot, e.task.id3)
                            Text(
                                e.task.taskTitle, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Clip, color = InkColor,
                                modifier = Modifier.padding(top = 1.dp).fillMaxWidth().height(barH - 1.dp).clip(RoundedCornerShape(3.dp)).background(col.copy(alpha = 0.3f)).padding(horizontal = 2.dp),
                            )
                        }
                        if (list.size > shown) Text(if (bars == 0) "${list.size}" else "+${list.size - shown}", fontSize = 9.sp, color = InkSecondary)
                    }
                }
            }
        }
    }
    DayPanel(st, all, selected, panelOpen, onTogglePanel)
}

@Composable
private fun DayPanel(st: AppState, all: List<OccurrenceItem>, day: LocalDate, open: Boolean, onToggle: () -> Unit) {
    val list = eventsOn(all, day)
    Surface(shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), color = CardColor, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().height(44.dp).clickable(onClick = onToggle).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${day.shortTitle} · ${list.size} 条", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess, null, tint = InkSecondary)
            }
            if (open) LazyColumn(Modifier.heightIn(max = 300.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { CompactRow(st, it) }
            }
        }
    }
}

@Composable
fun CompactRow(st: AppState, item: OccurrenceItem) {
    val color = listColorOf(st.snapshot, item.task.id3)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.7f)).clickable { st.detailId = item.id }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(10.dp))
        Text(item.task.taskTitle, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
        Text(timeText(item.occurrence), color = InkSecondary, fontSize = 13.sp)
    }
}

@Composable
private fun YearView(st: AppState, all: List<OccurrenceItem>, year: Int, onMonth: (Int) -> Unit) {
    val counts = remember(all, year) {
        val m = HashMap<LocalDate, Int>()
        val ys = LocalDate.of(year, 1, 1)!!; val ye = LocalDate.of(year, 12, 31)!!
        for (e in all) {
            var d = maxOf(e.occurrence.startDate ?: continue, ys)
            val last = minOf(e.occurrence.endDate ?: continue, ye)
            while (d <= last) { m[d] = (m[d] ?: 0) + 1; d = d.plusDays(1) }
        }
        m
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (row in 0..3) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (col in 0..2) {
                val month = row * 3 + col + 1
                MiniMonth(st, year, month, counts, Modifier.weight(1f)) { onMonth(month) }
            }
        }
    }
}

@Composable
private fun MiniMonth(st: AppState, year: Int, month: Int, counts: Map<LocalDate, Int>, modifier: Modifier, onClick: () -> Unit) {
    val first = LocalDate.of(year, month, 1)!!
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(CardColor).clickable(onClick = onClick).padding(8.dp)) {
        Text("${month}月", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (first.year == st.today.year && month == st.today.month) BiandanAccent else InkColor)
        for (r in 0 until 6) Row(Modifier.fillMaxWidth()) {
            for (c in 0..6) {
                val d = weekStartOf(first, st.settings.weekStart).plusDays(r * 7 + c)
                val n = if (d.month == month) counts[d] ?: 0 else -1
                val bg = when (CalendarAggregate.heat(n)) { 0 -> Color.Transparent; 1 -> BiandanAccent.copy(alpha = 0.2f); 2 -> BiandanAccent.copy(alpha = 0.45f); else -> BiandanAccent.copy(alpha = 0.8f) }
                Box(Modifier.weight(1f).height(17.dp).padding(1.dp).clip(RoundedCornerShape(4.dp)).background(bg).then(if (d == st.today) Modifier.border(1.dp, BiandanAccent, RoundedCornerShape(4.dp)) else Modifier), contentAlignment = Alignment.Center) {
                    if (n >= 0) Text("${d.day}", fontSize = 8.sp, color = InkColor)
                }
            }
        }
    }
}
