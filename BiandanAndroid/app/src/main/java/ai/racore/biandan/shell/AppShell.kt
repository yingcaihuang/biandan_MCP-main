package ai.racore.biandan.shell

import ai.racore.biandan.theme.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val TabletBreakpoint = 600.dp

@Composable
fun AppShell() {
    var tab by remember { mutableStateOf(Tab.List) }
    var viewId by remember { mutableStateOf("all") }
    val title = DrawerViews.firstOrNull { it.id == viewId }?.label ?: "清单"
    WarmBackground(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            if (maxWidth >= TabletBreakpoint) {
                // Tablet: permanent sidebar + full-width content, no detail pane.
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.width(300.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.35f))) {
                        DrawerContent(viewId) { viewId = it }
                    }
                    ShellContent(title, tab, { tab = it }, showMenu = false, onMenu = {}, barMaxWidth = 520.dp)
                }
            } else {
                val drawer = rememberDrawerState(DrawerValue.Closed)
                val scope = rememberCoroutineScope()
                ModalNavigationDrawer(
                    drawerState = drawer,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = BackgroundBottom,
                            modifier = Modifier.width(320.dp),
                        ) {
                            DrawerContent(viewId) { viewId = it; scope.launch { drawer.close() } }
                        }
                    },
                ) {
                    ShellContent(title, tab, { tab = it }, showMenu = true, onMenu = { scope.launch { drawer.open() } }, barMaxWidth = Dp.Unspecified)
                }
            }
        }
    }
}

@Composable
private fun ShellContent(
    title: String, tab: Tab, onTab: (Tab) -> Unit,
    showMenu: Boolean, onMenu: () -> Unit, barMaxWidth: Dp,
) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title, showMenu, onMenu)
        // Content ends above the floating bar, so nothing is visible beneath it when not scrolled.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PlaceholderPage(tab)
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, BackgroundBottom))),
            )
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            FloatingTabBar(tab, onTab, Modifier.then(if (barMaxWidth.isSpecified) Modifier.widthIn(max = barMaxWidth) else Modifier).fillMaxWidth())
        }
    }
}

@Composable
private fun TopBar(title: String, showMenu: Boolean, onMenu: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showMenu) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(CardColor).clickable(onClick = onMenu),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Menu, contentDescription = "菜单", tint = InkColor) }
            Spacer(Modifier.width(12.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
        RainbowRing(Modifier.size(36.dp))
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFFF5B800), Color(0xFFF08A1C)))),
            contentAlignment = Alignment.Center,
        ) { Text("华", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp) }
    }
}

@Composable
private fun RainbowRing(modifier: Modifier) {
    Canvas(modifier) {
        val w = 6.dp.toPx()
        drawCircle(
            brush = Brush.sweepGradient(
                listOf(Color(0xFFFF5E5E), Color(0xFFFFB020), Color(0xFF4CD964), Color(0xFF3B9DFF), Color(0xFFB05CFF), Color(0xFFFF5E5E)),
                center = Offset(size.width / 2, size.height / 2),
            ),
            radius = (size.minDimension - w) / 2,
            style = Stroke(w),
        )
    }
}

@Composable
private fun FloatingTabBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier) {
    GlassSurface(RoundedCornerShape(36.dp), modifier.height(68.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { t ->
                val on = t == selected
                val tint = if (on) BiandanAccent else InkSecondary
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp)).clickable { onSelect(t) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(t.icon, contentDescription = t.label, tint = tint, modifier = Modifier.size(26.dp))
                    Text(t.label, color = tint, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun PlaceholderPage(tab: Tab) {
    val samples = listOf("读完《人月神话》", "整理季度汇报", "每日英语打卡", "跑步 5 公里", "购买生日礼物", "预约体检", "周末家庭聚餐")
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("${tab.label}（占位页）", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
        }
        items(samples) { s ->
            Surface(
                shape = RoundedCornerShape(28.dp), color = CardColor,
                border = BorderStroke(1.dp, OutlineColor), modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                    Text(s, style = MaterialTheme.typography.titleMedium)
                    Text("占位内容，M3 接入真实数据", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun DrawerContent(selectedView: String, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp)) {
        Text("便单", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 16.dp))
        DrawerCard("视图") {
            DrawerViews.forEachIndexed { i, v ->
                val color = if (v.danger) DangerRed else InkColor
                DrawerRow(
                    selected = v.id == selectedView,
                    onClick = { onSelect(v.id) },
                    lead = { Icon(v.icon, null, tint = if (v.danger) DangerRed else BiandanAccent, modifier = Modifier.size(26.dp)) },
                    label = v.label, labelColor = color,
                    count = v.count, countColor = if (v.danger) DangerRed else InkSecondary, bold = v.danger,
                )
                if (i < DrawerViews.lastIndex) HorizontalDivider(color = OutlineColor)
            }
        }
        Spacer(Modifier.height(16.dp))
        DrawerCard("分类") {
            DrawerCategories.forEachIndexed { i, c ->
                DrawerRow(
                    selected = false, onClick = { },
                    lead = { Box(Modifier.size(24.dp).clip(CircleShape).background(c.color)) },
                    label = c.label, labelColor = InkColor, count = c.count, countColor = InkSecondary, bold = false,
                )
                if (i < DrawerCategories.lastIndex) HorizontalDivider(color = OutlineColor)
            }
        }
    }
}

@Composable
private fun DrawerCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = CardColor.copy(alpha = 0.9f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(vertical = 6.dp))
            content()
        }
    }
}

@Composable
private fun DrawerRow(
    selected: Boolean, onClick: () -> Unit, lead: @Composable () -> Unit,
    label: String, labelColor: Color, count: Int?, countColor: Color, bold: Boolean,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (selected) BiandanAccent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lead()
        Spacer(Modifier.width(14.dp))
        Text(label, color = labelColor, fontSize = 20.sp, modifier = Modifier.weight(1f))
        if (count != null) Text("$count", color = countColor, fontSize = 17.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    }
}
