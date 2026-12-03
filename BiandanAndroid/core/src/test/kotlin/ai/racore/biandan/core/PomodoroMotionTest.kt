package ai.racore.biandan.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of the pomodoro duration / dial / pixel cat parts of MotionTests.swift. */
class PomodoroMotionTest {
    @Test fun durationScale() {
        val s = PomodoroDurationScale
        assertEquals(0.0, s.position(15), 0.0); assertEquals(1.0 / 3, s.position(25), 1e-9)
        assertEquals(2.0 / 3, s.position(45), 1e-9); assertEquals(1.0, s.position(60), 0.0)
        assertEquals(0.0, s.position(5), 0.0); assertEquals(1.0, s.position(120), 0.0)
        assertEquals(0.5, s.position(35), 1e-9)
        assertEquals(1, s.nearestIndex(0.4)); assertEquals(3, s.nearestIndex(9.0))
        assertEquals(2, s.index(45)); assertNull(s.index(30))
        assertEquals(20, s.stepped(15, 1)); assertEquals(5, s.stepped(5, -1)); assertEquals(180, s.stepped(180, 1))
        assertEquals("短冲刺，适合处理小事", s.caption(15)); assertEquals("经典番茄", s.caption(25))
        assertEquals("深度专注", s.caption(45)); assertEquals("长时间沉浸", s.caption(60))
        assertEquals(15, s.DEFAULT_MINUTES)
    }

    @Test fun liquidLevel() {
        assertEquals(0.0, PomodoroDialMath.visualLevel(0.0), 0.0)
        assertEquals(0.88, PomodoroDialMath.visualLevel(1.0), 1e-9)
        assertEquals(0.47, PomodoroDialMath.visualLevel(0.5), 1e-9)
    }

    @Test fun stars() {
        assertEquals(48, PomodoroStars.count(true)); assertEquals(12, PomodoroStars.count(false))
        assertEquals(1.0, PomodoroStars.brightness(0, 12, 0.5), 0.0)
        assertEquals(0.0, PomodoroStars.brightness(6, 12, 0.5), 0.0)
        assertEquals(0.5, PomodoroStars.brightness(5, 12, 5.5 / 12), 1e-9)
        assertEquals(5, PomodoroStars.tipIndex(12, 0.5)); assertEquals(11, PomodoroStars.tipIndex(12, 1.0))
        assertNull(PomodoroStars.tipIndex(12, 0.0))
    }

    @Test fun catSprites() {
        val f = CatSprites.frame(CatEyes.OPEN, tailUp = true, mouthOpen = false)
        assertEquals(CatSprites.WIDTH, f.width); assertEquals(CatSprites.HEIGHT, f.height)
        assertTrue(f.rows.all { it.length == CatSprites.WIDTH })
        assertEquals('B', f.at(17, 8)); assertEquals('K', f.at(16, 8))
        assertEquals('K', CatSprites.frame(CatEyes.CLOSED, false, false).at(3, 6))
        assertEquals('K', CatSprites.frame(CatEyes.OPEN, false, true).at(7, 8))
        assertEquals('B', CatSprites.frame(CatEyes.HAPPY, false, false).at(3, 6))
        assertEquals(7, CatSprites.heart.width)
    }

    @Test fun catMoodAndPose() {
        val s = PomodoroSession.create(0, 25, "", null)
        assertEquals(PixelCatMood.SLEEPING, PixelCatMood.make(null, false))
        assertEquals(PixelCatMood.FOCUSING, PixelCatMood.make(s, false))
        assertEquals(PixelCatMood.STRETCHING, PixelCatMood.make(s.pause(1000), false))
        assertEquals(PixelCatMood.CHEERING, PixelCatMood.make(null, true))
        assertEquals(PixelCatPose(CatEyes.CLOSED, false, true, stretch = 1.0), PixelCatPose.make(PixelCatMood.STRETCHING, 9.0, animated = false))
        assertEquals(1.0, PixelCatPose.make(PixelCatMood.STRETCHING, 1.5, animated = true).stretch, 0.0)
        assertEquals(0.0, PixelCatPose.make(PixelCatMood.STRETCHING, 0.0, animated = true).stretch, 0.0)
        assertTrue(PixelCatPose.make(PixelCatMood.CHEERING, 0.175, animated = true).hop > 4.9)
        assertEquals(0.0, PixelCatPose.make(PixelCatMood.CHEERING, 0.5, animated = true).hop, 0.0)
    }
}
