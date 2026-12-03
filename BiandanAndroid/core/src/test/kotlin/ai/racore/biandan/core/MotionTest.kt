package ai.racore.biandan.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of the level / curve / switch parts of MotionTests.swift. */
class MotionTest {
    @Test fun effectiveLevel() {
        assertEquals(MotionLevel.FULL, MotionLevel.effective(MotionLevel.FULL, systemReduceMotion = false))
        assertEquals(MotionLevel.REDUCED, MotionLevel.effective(MotionLevel.FULL, systemReduceMotion = true))
        assertEquals(MotionLevel.REDUCED, MotionLevel.effective(MotionLevel.REDUCED, systemReduceMotion = true))
        assertEquals(MotionLevel.OFF, MotionLevel.effective(MotionLevel.OFF, systemReduceMotion = true))
    }

    @Test fun loopsAllowed() {
        assertTrue(MotionLevel.loopsAllowed(MotionLevel.FULL, lowPower = false))
        assertFalse(MotionLevel.loopsAllowed(MotionLevel.FULL, lowPower = true))
        assertFalse(MotionLevel.loopsAllowed(MotionLevel.REDUCED, lowPower = false))
        assertFalse(MotionLevel.loopsAllowed(MotionLevel.OFF, lowPower = false))
    }

    @Test fun levelOrdering() {
        assertTrue(MotionLevel.OFF.isBelow(MotionLevel.REDUCED))
        assertTrue(MotionLevel.REDUCED.isBelow(MotionLevel.FULL))
        assertFalse(MotionLevel.FULL.isBelow(MotionLevel.FULL))
        assertEquals(listOf(MotionLevel.FULL, MotionLevel.REDUCED, MotionLevel.OFF), MotionLevel.entries.toList())
    }

    @Test fun wireValuesMatchMacAndUnknownFallsBack() {
        assertEquals(listOf("full", "reduced", "off"), MotionLevel.entries.map { it.wire })
        assertEquals(MotionLevel.FULL, MotionLevel.fromWire("bogus"))
        assertEquals(MotionLevel.FULL, MotionLevel.fromWire(null))
        assertEquals(MotionLevel.OFF, MotionLevel.fromWire("off"))
        assertEquals(listOf("classic", "liquid", "stars"), PomodoroDialStyle.entries.map { it.wire })
        assertEquals(listOf("经典", "液体", "星点"), PomodoroDialStyle.entries.map { it.title })
        assertEquals(PomodoroDialStyle.LIQUID, PomodoroDialStyle.fromWire(null))
        assertEquals(PomodoroDialStyle.STARS, PomodoroDialStyle.fromWire("stars"))
    }

    @Test fun springBecomesShortEaseWhenReduced() {
        assertEquals(MotionStyle.SNAPPY, MotionStyle.SNAPPY.resolved(MotionLevel.FULL))
        assertEquals(MotionStyle.EaseOut(0.175), MotionStyle.SNAPPY.resolved(MotionLevel.REDUCED))
        assertEquals(MotionStyle.EaseOut(0.2), MotionStyle.GENTLE.resolved(MotionLevel.REDUCED))
        assertEquals(MotionStyle.EaseInOut(0.2), MotionStyle.EaseInOut(0.5).resolved(MotionLevel.REDUCED))
        assertEquals(MotionStyle.Linear(0.1), MotionStyle.Linear(0.1).resolved(MotionLevel.REDUCED))
        assertNull(MotionStyle.BOUNCY.resolved(MotionLevel.OFF))
    }

    @Test fun steadyKeepsDurationWhenReduced() {
        val s = MotionStyle.Steady(MotionStyle.EaseInOut(0.6))
        assertEquals(MotionStyle.EaseInOut(0.6), s.resolved(MotionLevel.REDUCED))
        assertEquals(MotionStyle.EaseInOut(0.6), s.resolved(MotionLevel.FULL))
        assertNull(s.resolved(MotionLevel.OFF))
    }

    @Test fun fullOnlyPlaysOnlyAtFull() {
        val s = MotionStyle.scroll(0.3)
        assertEquals(MotionStyle.EaseInOut(0.3), s.resolved(MotionLevel.FULL))
        assertNull(s.resolved(MotionLevel.REDUCED))
        assertNull(s.resolved(MotionLevel.OFF))
    }

    @Test fun defaults() {
        val m = MotionPrefs()
        assertEquals(MotionLevel.FULL, m.level)
        assertTrue(m.cardSpring); assertTrue(m.celebrate); assertTrue(m.liquidRing); assertFalse(m.pixelCat)
        assertEquals(PomodoroDialStyle.LIQUID, m.dialStyle)
        assertTrue(m.allowsLoops); assertTrue(m.allowsDecorative); assertFalse(m.isLimitedBySystem)
    }

    @Test fun switchesFollowLevel() {
        val on = MotionPrefs(pixelCat = true)
        assertTrue(on.cardSpringActive && on.celebrateActive && on.liquidRingActive && on.pixelCatActive)
        val reduced = on.copy(level = MotionLevel.REDUCED)
        assertFalse(reduced.cardSpringActive); assertFalse(reduced.allowsDecorative); assertFalse(reduced.allowsLoops)
        assertTrue(reduced.celebrateActive && reduced.liquidRingActive && reduced.pixelCatActive)
        val off = on.copy(level = MotionLevel.OFF)
        assertFalse(off.cardSpringActive || off.celebrateActive || off.liquidRingActive || off.pixelCatActive)
        assertFalse(MotionPrefs(celebrate = false).celebrateActive)
        assertNull(off.resolve(MotionStyle.GENTLE))
    }

    @Test fun systemReduceMotionLimitsLevel() {
        val m = MotionPrefs(systemReduceMotion = true)
        assertEquals(MotionLevel.REDUCED, m.effectiveLevel)
        assertTrue(m.isLimitedBySystem)
        assertFalse(m.cardSpringActive)
        assertFalse(MotionPrefs(level = MotionLevel.OFF, systemReduceMotion = true).isLimitedBySystem)
    }

    @Test fun lowPowerPausesLoopsOnly() {
        val m = MotionPrefs(lowPower = true)
        assertEquals(MotionLevel.FULL, m.effectiveLevel)
        assertFalse(m.allowsLoops)
        assertTrue(m.allowsDecorative); assertTrue(m.cardSpringActive)
    }

    @Test fun rowsLimit() {
        assertTrue(MotionRows.animates(10, 200))
        assertFalse(MotionRows.animates(201, 3))
        assertFalse(MotionRows.animates(3, 500))
    }

    @Test fun springStiffnessFromResponse() {
        assertEquals(322.27f, MotionStyle.stiffness(0.35), 0.1f)
        assertEquals(109.66f, MotionStyle.stiffness(0.60), 0.1f)
    }
}
