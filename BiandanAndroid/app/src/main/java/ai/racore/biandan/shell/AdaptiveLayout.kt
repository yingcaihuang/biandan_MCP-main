package ai.racore.biandan.shell
/** Window-width driven layout (Swift IOSLayoutMode): phone, tablet with a collapsed sidebar, tablet with a permanent sidebar. */
enum class LayoutMode {
    Compact, Collapsed, Pinned;
    val isTablet: Boolean get() = this != Compact
    companion object {
        const val COLLAPSED_MIN_DP = 600
        const val PINNED_MIN_DP = 1000
        fun resolve(widthDp: Float): LayoutMode = when {
            widthDp < COLLAPSED_MIN_DP -> Compact
            widthDp >= PINNED_MIN_DP -> Pinned
            else -> Collapsed
        }
    }
}
/** Hardware keyboard shortcuts (Ctrl/Meta + key), same table as Swift IOSShortcut. */
sealed interface ShortcutAction {
    data object NewTask : ShortcutAction
    data object SmartAdd : ShortcutAction
    data object Search : ShortcutAction
    data object Settings : ShortcutAction
    data object Sync : ShortcutAction
    data class Goto(val tab: Tab) : ShortcutAction
}
object Shortcuts {
    /** ⌘1–5 / Ctrl+1–5 follow the tab order. */
    fun resolve(key: Char, shift: Boolean): ShortcutAction? = when (key.lowercaseChar()) {
        'n' -> if (shift) ShortcutAction.SmartAdd else ShortcutAction.NewTask
        'f' -> if (shift) null else ShortcutAction.Search
        ',' -> if (shift) null else ShortcutAction.Settings
        'r' -> if (shift) null else ShortcutAction.Sync
        in '1'..'5' -> if (shift) null else ShortcutAction.Goto(Tab.entries[key - '1'])
        else -> null
    }
}
