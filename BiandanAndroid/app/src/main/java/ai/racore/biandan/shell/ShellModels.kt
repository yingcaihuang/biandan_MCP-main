package ai.racore.biandan.shell

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

enum class Tab(val label: String, val icon: ImageVector) {
    List("清单", Icons.Outlined.Checklist),
    Calendar("日历", Icons.Outlined.CalendarMonth),
    Quadrant("四象限", Icons.Outlined.GridView),
    Habit("打卡", Icons.Outlined.Verified),
    Pomodoro("番茄钟", Icons.Outlined.Timer),
}

/** Placeholder counts; real counts arrive with the domain core (M2/M3). */
data class ViewItem(val id: String, val label: String, val icon: ImageVector, val count: Int?, val danger: Boolean = false)

val DrawerViews = listOf(
    ViewItem("overdue", "逾期", Icons.Outlined.Schedule, 26, danger = true),
    ViewItem("today", "今天", Icons.Outlined.WbSunny, 4),
    ViewItem("week", "近 7 天", Icons.Outlined.EventAvailable, 18),
    ViewItem("all", "全部待办", Icons.Outlined.Inbox, 36),
    ViewItem("important", "重要待办", Icons.Outlined.PriorityHigh, 5),
    ViewItem("quadrant", "四象限", Icons.Outlined.GridView, null),
    ViewItem("calendar", "日历", Icons.Outlined.CalendarMonth, null),
    ViewItem("conflict", "日程冲突", Icons.Outlined.EventBusy, 1, danger = true),
    ViewItem("nodate", "无日期", Icons.Outlined.Cached, 1),
    ViewItem("favorite", "收藏", Icons.Outlined.StarOutline, 2),
    ViewItem("done", "已完成", Icons.Outlined.CheckCircleOutline, 1),
    ViewItem("dropped", "已放弃", Icons.Outlined.Block, 1),
)

data class CategoryItem(val label: String, val color: Color, val count: Int?)

val DrawerCategories = listOf(
    CategoryItem("未分类", Color(0xFFBDB5A3), null),
    CategoryItem("工作", Color(0xFFE5483F), 10),
    CategoryItem("生活", Color(0xFFFF8A1F), 11),
    CategoryItem("运动", Color(0xFF6BB35F), 8),
    CategoryItem("学习", Color(0xFF3B82F6), 7),
)
