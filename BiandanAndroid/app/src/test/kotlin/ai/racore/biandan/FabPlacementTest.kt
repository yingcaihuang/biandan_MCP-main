package ai.racore.biandan

import ai.racore.biandan.ui.FabArea
import ai.racore.biandan.ui.FabPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FabPlacementTest {
    @Test fun defaultIsBottomRight() { assertFalse(FabPlacement.Default.left); assertEquals(1f, FabPlacement.Default.ratio, 0f) }
    @Test fun roundTrip() = assertEquals(FabPlacement(true, 0.4f), FabPlacement.parse(FabPlacement(true, 0.4f).serialize()))
    @Test fun parseIsTolerant() {
        assertEquals(FabPlacement.Default, FabPlacement.parse(null))
        assertEquals(FabPlacement.Default, FabPlacement.parse("garbage"))
        assertEquals(FabPlacement.Default, FabPlacement.parse("up:0.5"))
        assertEquals(FabPlacement.Default, FabPlacement.parse("left:abc"))
        assertEquals(FabPlacement(true, 1f), FabPlacement.parse("left:9"))
        assertEquals(FabPlacement(false, 0f), FabPlacement.parse("right:-3"))
    }
    @Test fun defaultCenterIsBottomRightWithMargin() {
        val p = FabPlacement.Default
        assertEquals(1000f - 20f - 30f, FabArea.centerX(p, 1000f, 60f, 20f), 0.01f)
        assertEquals(800f - 20f - 30f, FabArea.centerY(p, 800f, 60f, 8f, 20f), 0.01f)
    }
    @Test fun topRatioStopsBelowTopInset() = assertEquals(8f + 30f, FabArea.centerY(FabPlacement(true, 0f), 800f, 60f, 8f, 20f), 0.01f)
    @Test fun snapPicksNearerEdgeAndKeepsHeight() {
        val s = FabArea.snap(300f, 400f, 1000f, 800f, 60f, 8f, 20f)
        assertTrue(s.left)
        assertEquals(FabArea.centerY(s, 800f, 60f, 8f, 20f), 400f, 0.5f)
        assertFalse(FabArea.snap(700f, 400f, 1000f, 800f, 60f, 8f, 20f).left)
    }
    @Test fun snapClampsOutsideRange() {
        assertEquals(0f, FabArea.snap(10f, -500f, 1000f, 800f, 60f, 8f, 20f).ratio, 0f)
        assertEquals(1f, FabArea.snap(10f, 5000f, 1000f, 800f, 60f, 8f, 20f).ratio, 0f)
    }
    @Test fun tinyAreaDegradesGracefully() = assertEquals(1f, FabArea.snap(10f, 10f, 1000f, 50f, 60f, 8f, 20f).ratio, 0f)
}
