package ai.racore.biandan
import ai.racore.biandan.shell.LayoutMode
import ai.racore.biandan.shell.ShortcutAction
import ai.racore.biandan.shell.Shortcuts
import ai.racore.biandan.shell.Tab
import org.junit.Assert.*
import org.junit.Test
class AdaptiveLayoutTest {
    @Test fun widthBreakpoints() {
        assertEquals(LayoutMode.Compact, LayoutMode.resolve(411f))
        assertEquals(LayoutMode.Compact, LayoutMode.resolve(599.9f))
        assertEquals(LayoutMode.Collapsed, LayoutMode.resolve(600f))
        assertEquals(LayoutMode.Collapsed, LayoutMode.resolve(999f))
        assertEquals(LayoutMode.Pinned, LayoutMode.resolve(1000f))
        assertEquals(LayoutMode.Pinned, LayoutMode.resolve(1280f))
        assertFalse(LayoutMode.Compact.isTablet)
        assertTrue(LayoutMode.Collapsed.isTablet)
    }
    @Test fun shortcuts() {
        assertEquals(ShortcutAction.NewTask, Shortcuts.resolve('n', false))
        assertEquals(ShortcutAction.SmartAdd, Shortcuts.resolve('N', true))
        assertEquals(ShortcutAction.Search, Shortcuts.resolve('f', false))
        assertEquals(ShortcutAction.Settings, Shortcuts.resolve(',', false))
        assertEquals(ShortcutAction.Sync, Shortcuts.resolve('r', false))
        assertEquals(ShortcutAction.Goto(Tab.List), Shortcuts.resolve('1', false))
        assertEquals(ShortcutAction.Goto(Tab.Pomodoro), Shortcuts.resolve('5', false))
        assertNull(Shortcuts.resolve('6', false))
        assertNull(Shortcuts.resolve('r', true))
        assertNull(Shortcuts.resolve('x', false))
    }
}
