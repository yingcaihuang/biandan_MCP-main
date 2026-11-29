package ai.racore.biandan.ui

enum class InlineAction { Reschedule, Category, Star, Quadrant, Focus }

/** 清单卡片行内图标的收纳规则（对应 iOS IOSQuickActionRules.inlineLayout）：删除与更多永远显示，其余放不下时按固定顺序收进「更多」。 */
object InlineActions {
    const val SlotDp = 40f
    const val DeleteGapDp = 4f
    private val hideOrder = listOf(InlineAction.Quadrant, InlineAction.Reschedule, InlineAction.Category, InlineAction.Star, InlineAction.Focus)

    fun layout(widthDp: Float, canFocus: Boolean): Set<InlineAction> {
        val shown = InlineAction.entries.filter { canFocus || it != InlineAction.Focus }.toMutableSet()
        // 删除 + 更多 + 间隙
        fun needed() = (shown.size + 2) * SlotDp + DeleteGapDp
        for (a in hideOrder) { if (needed() <= widthDp) break; shown.remove(a) }
        return shown
    }
}
