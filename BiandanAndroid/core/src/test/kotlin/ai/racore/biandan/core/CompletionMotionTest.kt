package ai.racore.biandan.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of the completion / liquid ring parts of MotionTests.swift. */
class CompletionMotionTest {
    @Test fun feedbackFollowsLevelAndStatus() {
        assertEquals(CompletionFeedback.FULL, CompletionFeedback.mode(MotionLevel.FULL, celebrate = true, pending = true))
        assertEquals(CompletionFeedback.QUICK, CompletionFeedback.mode(MotionLevel.REDUCED, celebrate = true, pending = true))
        assertEquals(CompletionFeedback.NONE, CompletionFeedback.mode(MotionLevel.OFF, celebrate = true, pending = true))
        assertEquals(CompletionFeedback.NONE, CompletionFeedback.mode(MotionLevel.FULL, celebrate = false, pending = true))
        // 撤销完成、恢复不播放。
        assertEquals(CompletionFeedback.NONE, CompletionFeedback.mode(MotionLevel.FULL, celebrate = true, pending = false))
        assertEquals(listOf(0L, 150L, 380L), CompletionFeedback.entries.map { it.delayMs })
    }

    @Test fun ringRatio() {
        assertEquals(0.0, RingSample(0, 0, "今天").ratio, 0.0)
        assertEquals(0.5, RingSample(2, 4, "今天").ratio, 0.0)
        assertEquals(1.0, RingSample(5, 4, "今天").ratio, 0.0)
    }

    @Test fun sloshOnlyWhenDataChangesAtFull() {
        val a = RingSample(1, 4, "今天")
        val up = LiquidRingReaction.make(a, RingSample(2, 4, "今天"), MotionLevel.FULL, true)!!
        assertEquals(0.925, up.slosh, 1e-9); assertFalse(up.ripple)
        val down = LiquidRingReaction.make(RingSample(2, 4, "今天"), a, MotionLevel.FULL, true)!!
        assertTrue(down.slosh < 0)
        assertNull(LiquidRingReaction.make(a, RingSample(2, 4, "近 7 天"), MotionLevel.FULL, true))
        assertNull(LiquidRingReaction.make(a, RingSample(2, 4, "今天"), MotionLevel.REDUCED, true))
        assertNull(LiquidRingReaction.make(a, RingSample(2, 4, "今天"), MotionLevel.FULL, false))
        assertNull(LiquidRingReaction.make(a, a, MotionLevel.FULL, true))
        assertNull(LiquidRingReaction.make(RingSample(0, 0, "今天"), RingSample(0, 0, "今天"), MotionLevel.FULL, true))
        // 小变化也至少 0.3，大变化封顶 1。
        assertEquals(0.3 + 0.01 * 2.5, LiquidRingReaction.make(RingSample(0, 100, "x"), RingSample(1, 100, "x"), MotionLevel.FULL, true)!!.slosh, 1e-9)
        assertEquals(1.0, LiquidRingReaction.make(RingSample(0, 1, "x"), RingSample(1, 1, "x"), MotionLevel.FULL, true)!!.slosh, 1e-9)
    }

    @Test fun rippleOnlyWhenTheLastOneIsDone() {
        assertTrue(LiquidRingReaction.make(RingSample(3, 4, "今天"), RingSample(4, 4, "今天"), MotionLevel.FULL, true)!!.ripple)
        // 删掉最后一项未完成的、让总数变化而全部完成，不冒圈。
        assertFalse(LiquidRingReaction.make(RingSample(3, 4, "今天"), RingSample(3, 3, "今天"), MotionLevel.FULL, true)!!.ripple)
        assertFalse(LiquidRingReaction.make(RingSample(2, 4, "今天"), RingSample(3, 4, "今天"), MotionLevel.FULL, true)!!.ripple)
    }

    @Test fun waveSurface() {
        assertTrue(LiquidWave.surface(0.0, 2.0, 0.0, 0.0, 100.0, 100.0).isEmpty())
        val half = LiquidWave.surface(0.5, 0.0, 0.0, 0.0, 100.0, 100.0)
        assertTrue(half.all { it.second == 50.0 })
        assertEquals(0.0, half.first().first, 0.0)
        assertTrue(half.last().first >= 99.0)
        // 满格时水面在顶上外面。
        assertTrue(LiquidWave.surface(1.0, 3.0, 2.0, 0.7, 100.0, 100.0).all { it.second < 0 })
        // 右边低：tilt 为正时右端 y 更大。
        val tilted = LiquidWave.surface(0.5, 0.0, 10.0, 0.0, 100.0, 100.0)
        assertTrue(tilted.last().second > tilted.first().second)
        // 不会低于底部。
        assertTrue(LiquidWave.surface(0.01, 50.0, 80.0, 0.0, 100.0, 100.0).all { it.second <= 100.0 })
    }

    @Test fun progressPaletteRedToGreen() {
        assertEquals(0xFFD93025L, ProgressPalette.at(0.0).argb())
        assertEquals(0xFFF08A24L, ProgressPalette.at(0.30).argb())
        assertEquals(0xFFF2C511L, ProgressPalette.at(0.60).argb())
        assertEquals(0xFF43A047L, ProgressPalette.at(1.0).argb())
        assertEquals(8, ProgressPalette.PALETTE.stops.size)
    }
}
