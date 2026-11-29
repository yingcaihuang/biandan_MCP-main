package ai.racore.biandan.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of PomodoroTests.swift. Times are epoch milliseconds. */
class PomodoroTest {
    private val t0 = 1_790_000_000_000L
    private fun at(seconds: Long) = t0 + seconds * 1000
    private fun session(link: FocusLink? = null) = PomodoroSession.create(t0, 25, "写周报", link)

    @Test fun pauseIsExcluded() {
        var v = session()
        v = v.pause(at(300))
        assertEquals(300.0, v.elapsed(at(500)), 0.0)
        v = v.resume(at(600))
        assertFalse(v.isPaused)
        assertEquals(600.0, v.elapsed(at(900)), 0.0)
        assertEquals(900.0, v.remaining(at(900)), 0.0)
        assertFalse(v.isFinished(at(1799)))
        assertTrue(v.isFinished(at(1800)))
        assertEquals(1500.0, v.elapsed(at(4000)), 0.0)
    }

    @Test fun records() {
        val link = FocusLink("o1", 3, "写周报")
        val v = session(link)
        assertEquals(FocusInput(t0, 25.0, "写周报", 1, 0, link), v.record(at(1500), true))
        assertEquals(FocusInput(t0, 10.0, "写周报", 0, 1, link), v.record(at(630), false))
        assertNull(v.record(at(59), false))
    }

    @Test fun clockText() {
        assertEquals("25:00", PomodoroSession.clock(1500.0))
        assertEquals("25:00", PomodoroSession.clock(1499.2))
        assertEquals("00:59", PomodoroSession.clock(59.0))
        assertEquals("00:00", PomodoroSession.clock(-3.0))
    }

    @Test fun phases() {
        assertEquals(0, PomodoroSession.phase(1.0))
        assertEquals(1, PomodoroSession.phase(0.75))
        assertEquals(2, PomodoroSession.phase(0.5))
        assertEquals(3, PomodoroSession.phase(0.25))
    }

    private val linkA = FocusLink("a", 1, "A")
    @Test fun guardNoSessionStarts() {
        assertEquals(PomodoroStartDecision.Start, PomodoroStartGuard.decide(null, t0, "a"))
        assertEquals(PomodoroStartDecision.Start, PomodoroStartGuard.decide(null, t0, null))
    }
    @Test fun guardSameItemShowsCurrent() {
        val running = PomodoroSession.create(t0, 25, "A", linkA)
        assertEquals(PomodoroStartDecision.ShowCurrent, PomodoroStartGuard.decide(running, at(10), "a"))
        assertEquals(PomodoroStartDecision.ShowCurrent, PomodoroStartGuard.decide(running.pause(at(5)), at(10), "a"))
    }
    @Test fun guardOtherItemBlocks() {
        val running = PomodoroSession.create(t0, 25, "A", linkA)
        assertEquals(PomodoroStartDecision.Blocked("A", 1490.0, false), PomodoroStartGuard.decide(running, at(10), "b"))
        assertEquals(PomodoroStartDecision.Blocked("A", 1495.0, true), PomodoroStartGuard.decide(running.pause(at(5)), at(100), "b"))
    }
    @Test fun guardFreeFocusBlocksItemAndFreeStart() {
        val free = PomodoroSession.create(t0, 25, "专注", null)
        assertEquals(PomodoroStartDecision.Blocked("专注", 1490.0, false), PomodoroStartGuard.decide(free, at(10), "a"))
        assertEquals(PomodoroStartDecision.Blocked("专注", 1490.0, false), PomodoroStartGuard.decide(free, at(10), null))
    }
    @Test fun guardFreeStartWhileLinkedBlocks() {
        val running = PomodoroSession.create(t0, 25, "A", linkA)
        assertEquals(PomodoroStartDecision.Blocked("A", 1490.0, false), PomodoroStartGuard.decide(running, at(10), null))
    }
    @Test fun blockedMessageText() {
        assertEquals("已有番茄钟进行中：A（剩余 24:50）。一次只能进行一个番茄钟，请先结束当前番茄钟。", PomodoroStartGuard.blockedMessage("A", 1490.0, false))
        assertEquals("已有番茄钟进行中：A（已暂停，剩余 24:55）。一次只能进行一个番茄钟，请先结束当前番茄钟。", PomodoroStartGuard.blockedMessage("A", 1495.0, true))
    }
}
