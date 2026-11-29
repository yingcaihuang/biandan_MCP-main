package ai.racore.biandan.shell

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ai.racore.biandan.core.NewTaskPreset
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import ai.racore.biandan.ui.FabStore
import ai.racore.biandan.ui.FabPlacement
import ai.racore.biandan.ui.FabArea
import ai.racore.biandan.core.SidebarItem
import ai.racore.biandan.core.DrawerModel
import ai.racore.biandan.ui.*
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.*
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
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import kotlinx.coroutines.launch


@Composable
fun AppShell(st: AppState, session: ai.racore.biandan.session.Session) {
    val tab = st.tab
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    LaunchedEffect(st.hapticTick) { if (st.hapticTick > 0) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm) }
    LaunchedEffect(st.toast) { if (st.toast != null) { kotlinx.coroutines.delay(2500); st.toast = null } }
    val title = if (tab == Tab.List) st.viewTitle() else tab.label
    WarmBackground(Modifier.fillMaxSize()) {
        val keyScope = rememberCoroutineScope()
        val keyFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { runCatching { keyFocus.requestFocus() } }
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .onPreviewKeyEvent { e -> handleShortcut(e, st, session, keyScope) }
                .focusRequester(keyFocus).focusable(),
        ) {
            val mode = LayoutMode.resolve(maxWidth.value)
            if (mode == LayoutMode.Pinned) {
                // Wide tablet: permanent sidebar + full-width content, no detail pane.
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.width(300.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.35f))) {
                        DrawerContent(st) { st.select(it) }
                    }
                    ShellContent(st, session, title, tab, { st.tab = it }, showMenu = false, onMenu = {}, barMaxWidth = 520.dp)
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
                            DrawerContent(st) { st.select(it); scope.launch { drawer.close() } }
                        }
                    },
                ) {
                    ShellContent(st, session, title, tab, { st.tab = it }, showMenu = true, onMenu = { scope.launch { drawer.open() } }, barMaxWidth = if (mode.isTablet) 520.dp else Dp.Unspecified)
                }
            }
            when (st.page) {
                Page.Settings -> SettingsPage(st, session)
                Page.Diagnostics -> DiagnosticsPage(st, session)
                Page.Notifications -> NotificationsPage(st)
                Page.AiSettings -> AiSettingsPage(st)
                Page.ImportHub -> ImportHubPage(st, session)
                Page.Stats -> StatsPage(st, session)
                Page.None -> {}
            }
            val sync = session.sync
            if (sync.running && sync.first) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(24.dp), color = CardColor) {
                    Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = BiandanAccent)
                        Spacer(Modifier.height(16.dp))
                        Text("首次同步中", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(sync.text, color = InkSecondary, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

/** Pull down on a scrolling page to run the same sync as 设置 › 立即同步 (a no-op while signed out or already syncing). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SyncRefresh(session: ai.racore.biandan.session.Session, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = session.sync.running && !session.sync.first,
        onRefresh = { scope.launch { session.syncNow() } },
        modifier = Modifier.fillMaxSize(),
        content = { content() },
    )
}
/** Ctrl/Meta shortcuts for a hardware keyboard (tablets, foldables, ChromeOS); see [Shortcuts]. */
private fun handleShortcut(e: KeyEvent, st: AppState, session: ai.racore.biandan.session.Session, scope: kotlinx.coroutines.CoroutineScope): Boolean {
    if (e.type != KeyEventType.KeyDown || !(e.isCtrlPressed || e.isMetaPressed)) return false
    val ch = when (e.key) {
        Key.Comma -> ','
        Key.One -> '1'; Key.Two -> '2'; Key.Three -> '3'; Key.Four -> '4'; Key.Five -> '5'
        Key.N -> 'n'; Key.F -> 'f'; Key.R -> 'r'
        else -> return false
    }
    when (val a = Shortcuts.resolve(ch, e.isShiftPressed) ?: return false) {
        ShortcutAction.NewTask -> st.composing = NewTaskPreset(date = st.newTaskDate())
        ShortcutAction.SmartAdd -> st.smartAdding = true
        ShortcutAction.Search -> st.tab = Tab.List
        ShortcutAction.Settings -> st.page = Page.Settings
        ShortcutAction.Sync -> scope.launch { session.syncNow() }
        is ShortcutAction.Goto -> st.tab = a.tab
    }
    return true
}
@Composable
private fun ShellContent(
    st: AppState, session: ai.racore.biandan.session.Session, title: String, tab: Tab, onTab: (Tab) -> Unit,
    showMenu: Boolean, onMenu: () -> Unit, barMaxWidth: Dp,
) {
    Column(Modifier.fillMaxSize()) {
        TopBar(st, session, title, showMenu, onMenu)
        // Content ends above the floating bar, so nothing is visible beneath it when not scrolled.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            TabContent(st, session, tab)
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, BackgroundBottom))),
            )
            if (tab != Tab.Pomodoro) DraggableFab(st)
            if (session.sync.running && !session.sync.first) Text("同步中…", color = InkSecondary, fontSize = 12.sp, modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp))
            if (st.bannerVisible()) st.toast?.let { msg ->
                val pomodoroBanner = st.toastAnchor?.second == msg
                Surface(Modifier.align(if (pomodoroBanner) Alignment.BottomCenter else Alignment.TopCenter).padding(top = 8.dp, bottom = 16.dp), shape = RoundedCornerShape(50), color = InkColor) {
                    Text(msg, color = Color.White, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp), fontSize = 14.sp)
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            FloatingTabBar(tab, onTab, Modifier.then(if (barMaxWidth.isSpecified) Modifier.widthIn(max = barMaxWidth) else Modifier).fillMaxWidth())
        }
    }
}

@Composable
private fun TopBar(st: AppState, session: ai.racore.biandan.session.Session, title: String, showMenu: Boolean, onMenu: () -> Unit) {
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
        Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 1, modifier = Modifier.weight(1f))
        PomodoroChip(st)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(48.dp).clip(CircleShape).clickable { st.smartAdding = true }.semantics { contentDescription = "智能添加" }, contentAlignment = Alignment.Center) { RainbowRing(Modifier.size(36.dp)) }
        Spacer(Modifier.width(12.dp))
        ai.racore.biandan.avatar.AccountAvatar(
            session.account, session.avatarUrl, session.avatars,
            Modifier.clickable { st.page = Page.Settings }.semantics { contentDescription = "账号与设置" },
            localRes = if (session.demoAvatar) ai.racore.biandan.R.drawable.demo_avatar else null,
        )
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
private fun TabContent(st: AppState, session: ai.racore.biandan.session.Session, tab: Tab) {
    when (tab) {
        Tab.List -> SyncRefresh(session) { ListPage(st) }
        Tab.Calendar -> CalendarPage(st)
        Tab.Quadrant -> QuadrantPage(st)
        Tab.Habit -> SyncRefresh(session) { HabitPage(st) }
        Tab.Pomodoro -> PomodoroPage(st)
    }
    st.composing?.let { ComposeSheet(st, it) }
    st.detailId?.let { ItemSheet(st, it) }
    st.panelId?.let { QuickActionPanel(st, it) }
    if (st.panelOpen) PomodoroPanel(st)
    if (st.startBlocked) PomodoroBlockedDialog(st)
    if (st.smartAdding) SmartAddSheet(st)
}

@Composable
private fun DrawerContent(st: AppState, onSelect: (SidebarItem) -> Unit) {
    val snap = st.snapshot
    val nowMinutes = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
    val rows = remember(snap, st.settings.weekStart, nowMinutes) { DrawerEntries.views(snap, st.today, nowMinutes, st.settings.weekStart) }
    val lists = remember(snap, st.settings.weekStart) { DrawerEntries.lists(snap, st.today, st.settings.weekStart) }
    var newList by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp)) {
        Text("便单", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 16.dp))
        DrawerCard("视图") {
            rows.forEachIndexed { i, r ->
                val v = r.item
                DrawerRow(
                    selected = (st.tab == Tab.List && st.view == v) || (v == SidebarItem.Calendar && st.tab == Tab.Calendar) || (v == SidebarItem.Quadrant && st.tab == Tab.Quadrant),
                    onClick = { onSelect(v) },
                    lead = { Icon(iconFor(v), null, tint = if (r.alert) DangerRed else BiandanAccent, modifier = Modifier.size(26.dp)) },
                    label = v.title, labelColor = if (r.alert) DangerRed else InkColor,
                    count = r.badge, countColor = if (r.alert) DangerRed else InkSecondary, bold = r.alert,
                )
                if (i < rows.lastIndex) HorizontalDivider(color = OutlineColor)
            }
        }
        Spacer(Modifier.height(16.dp))
        DrawerCard("分类") {
            lists.forEach { r ->
                DrawerRow(
                    selected = st.tab == Tab.List && st.view == SidebarItem.List(r.list.id3),
                    onClick = { onSelect(SidebarItem.List(r.list.id3)) },
                    lead = { Box(Modifier.size(24.dp).clip(CircleShape).background(listColorOf(snap, r.list.id3))) },
                    label = r.list.displayName, labelColor = InkColor,
                    count = r.count.takeIf { it > 0 }, countColor = InkSecondary, bold = false,
                )
                HorizontalDivider(color = OutlineColor)
            }
            DrawerRow(
                selected = false, onClick = { newList = true },
                lead = { Icon(Icons.Filled.Add, null, tint = BiandanAccent, modifier = Modifier.size(24.dp)) },
                label = "新建分类", labelColor = BiandanAccent, count = null, countColor = InkSecondary, bold = false,
            )
        }
    }
    if (newList) NewListDialog(onDismiss = { newList = false }) { name, color -> st.createList(name, color); newList = false }
}
@Composable
fun NewListDialog(onDismiss: () -> Unit, onCreate: (String, Int) -> Unit) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建分类") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("分类名称") })
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ai.racore.biandan.core.ListColor.palette.forEachIndexed { i, hex ->
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF000000L or hex.toLong()))
                                .then(if (i == color) Modifier.border(3.dp, InkColor, CircleShape) else Modifier)
                                .clickable { color = i },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton({ onCreate(name, color) }, enabled = name.isNotBlank()) { Text("创建") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}
private fun iconFor(v: SidebarItem) = when (v) {
    SidebarItem.Overdue -> Icons.Outlined.Schedule
    SidebarItem.Today -> Icons.Outlined.WbSunny
    SidebarItem.Next7 -> Icons.Outlined.EventAvailable
    SidebarItem.All -> Icons.Outlined.Inbox
    SidebarItem.Important -> Icons.Outlined.PriorityHigh
    SidebarItem.Quadrant -> Icons.Outlined.GridView
    SidebarItem.Calendar -> Icons.Outlined.CalendarMonth
    SidebarItem.Conflicts -> Icons.Outlined.EventBusy
    SidebarItem.Undated -> Icons.Outlined.Cached
    SidebarItem.Collected -> Icons.Outlined.StarOutline
    SidebarItem.Completed -> Icons.Outlined.CheckCircleOutline
    else -> Icons.Outlined.Block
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

/** 可拖动的悬浮「+」：拖动超过触摸阈值才算拖动，松手吸附到更近的左/右边，位置以相对比例保存。 */
@Composable
private fun BoxWithConstraintsScope.DraggableFab(st: AppState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    var placement by remember { mutableStateOf(FabStore.load(context)) }
    LaunchedEffect(st.fabResetTick) { placement = FabStore.load(context) }
    val sizePx = with(density) { 60.dp.toPx() }
    val marginPx = with(density) { 20.dp.toPx() }
    val topPx = with(density) { 8.dp.toPx() }
    val w = with(density) { maxWidth.toPx() }
    val h = with(density) { maxHeight.toPx() }
    var drag by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    val cx = drag?.x ?: FabArea.centerX(placement, w, sizePx, marginPx)
    val cy = drag?.y ?: FabArea.centerY(placement, h, sizePx, topPx, marginPx)
    Box(
        Modifier.offset { androidx.compose.ui.unit.IntOffset((cx - sizePx / 2).toInt(), (cy - sizePx / 2).toInt()) }
            .size(60.dp).graphicsLayer { val k = if (drag != null) 1.1f else 1f; scaleX = k; scaleY = k }
            .clip(CircleShape).background(BiandanAccent)
            .pointerInput(Unit) { detectTapGestures { st.composing = NewTaskPreset(date = st.newTaskDate()) } }
            .pointerInput(w, h) {
                detectDragGestures(
                    onDragStart = { drag = androidx.compose.ui.geometry.Offset(FabArea.centerX(placement, w, sizePx, marginPx), FabArea.centerY(placement, h, sizePx, topPx, marginPx)); st.buzz() },
                    onDragEnd = {
                        drag?.let { d -> placement = FabArea.snap(d.x, d.y, w, h, sizePx, topPx, marginPx); FabStore.save(context, placement) }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                ) { change, amount -> change.consume(); drag = drag?.let { it + amount } }
            }
            .semantics { contentDescription = "添加"; customActions = listOf(
                CustomAccessibilityAction("移到左侧") { placement = placement.copy(left = true); FabStore.save(context, placement); true },
                CustomAccessibilityAction("移到右侧") { placement = placement.copy(left = false); FabStore.save(context, placement); true },
            ) },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
}
