package ai.racore.biandan

import ai.racore.biandan.ui.InlineAction
import ai.racore.biandan.ui.InlineActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineActionsTest {
    @Test fun wideShowsAll() = assertEquals(InlineAction.entries.toSet(), InlineActions.layout(400f, true))
    @Test fun noFocusWhenNotPending() = assertFalse(InlineAction.Focus in InlineActions.layout(400f, false))
    @Test fun narrowHidesQuadrantFirst() {
        val s = InlineActions.layout(283f, true)
        assertFalse(InlineAction.Quadrant in s)
        assertTrue(InlineAction.Reschedule in s && InlineAction.Focus in s)
    }
    @Test fun veryNarrowKeepsNothingOptional() = assertTrue(InlineActions.layout(100f, true).isEmpty())
}
