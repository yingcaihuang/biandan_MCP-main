package ai.racore.biandan.shell

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector

enum class Tab(val label: String, val icon: ImageVector) {
    List("清单", Icons.Outlined.Checklist),
    Calendar("日历", Icons.Outlined.CalendarMonth),
    Quadrant("四象限", Icons.Outlined.GridView),
    Habit("打卡", Icons.Outlined.Verified),
    Pomodoro("番茄钟", Icons.Outlined.Timer),
}

