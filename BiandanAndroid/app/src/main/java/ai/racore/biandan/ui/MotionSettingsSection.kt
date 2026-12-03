package ai.racore.biandan.ui

import ai.racore.biandan.core.MotionLevel
import ai.racore.biandan.core.MotionPrefs
import ai.racore.biandan.core.PomodoroDialStyle
import ai.racore.biandan.theme.InkColor
import ai.racore.biandan.theme.InkSecondary
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 设置 › 动画（Swift IOSMotionSettingsCard）。和 Mac / iOS 同一套档位和开关。 */
@Composable
internal fun MotionSettingsSection(st: AppState) {
    val m = st.motion
    val level = m.effectiveLevel
    GroupTitle("动画")
    Card {
        ChoiceRow("动画档位", MotionLevel.entries, m.level, { it.title }) { v -> st.updateSettings { it.copy(motionLevel = v.wire) } }
        SwitchRow("卡片弹簧手感", if (level == MotionLevel.FULL) "按完成圆圈时回弹，其余卡片用弹簧补位" else "仅「完整」档", m.cardSpring,
            enabled = level == MotionLevel.FULL) { on -> st.updateSettings { it.copy(motionCardSpring = on) } }
        SwitchRow("完成时的庆祝效果", "点完成圆圈时对勾弹开、冒一圈小光点并轻震", m.celebrate,
            enabled = level != MotionLevel.OFF) { on -> st.updateSettings { it.copy(motionCelebrate = on) } }
        SwitchRow("完成率液面", "时光轴卡片的完成率圆环里显示液面", m.liquidRing,
            enabled = level != MotionLevel.OFF) { on -> st.updateSettings { it.copy(motionLiquidRing = on) } }
        SwitchRow("番茄钟像素小猫", "住在「番茄钟」页，跟着计时状态变", m.pixelCat,
            enabled = level != MotionLevel.OFF) { on -> st.updateSettings { it.copy(motionPixelCat = on) } }
        ChoiceRow("倒计时样式", PomodoroDialStyle.entries, m.dialStyle, { it.title }) { v -> st.updateSettings { it.copy(pomodoroDialStyle = v.wire) } }
        Text(motionFootnote(m), fontSize = 12.sp, color = InkSecondary)
    }
}

@Composable
private fun <T> ChoiceRow(label: String, options: List<T>, selected: T, title: (T) -> String, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 17.sp, color = InkColor)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o -> Chip(title(o), selected = o == selected, onClick = { onPick(o) }) }
        }
    }
}

private fun motionFootnote(m: MotionPrefs): String {
    val lines = mutableListOf<String>()
    if (m.isLimitedBySystem) lines += "系统关闭了动画（开发者选项或无障碍里的「移除动画」），现在按「${m.effectiveLevel.title}」显示。"
    if (m.lowPower && m.effectiveLevel == MotionLevel.FULL) lines += "省电模式下，液面、小猫这类循环动画暂停。"
    lines += when (m.effectiveLevel) {
        MotionLevel.FULL -> "「完整」：按压回弹、完成庆祝、液面和小猫都会动。"
        MotionLevel.REDUCED -> "「精简」只保留很短的淡入淡出，不回弹、不循环；液面和小猫保持静止。"
        MotionLevel.OFF -> "「关闭」后展开、切换、提示都立即完成；倒计时和时钟照常刷新。"
    }
    lines += "倒计时样式：「液体」是圆圈里的水随剩余时间慢慢流走，「星点」是一圈星点越亮越少。"
    return lines.joinToString("\n")
}
