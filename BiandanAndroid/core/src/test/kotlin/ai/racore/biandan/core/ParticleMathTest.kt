package ai.racore.biandan.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of the layout / palette parts of MotionTests.swift. */
class ParticleMathTest {
    private fun day(y: Int, m: Int, d: Int) = LocalDate.fromEpochDays(java.time.LocalDate.of(y, m, d).toEpochDay().toInt())

    @Test fun paletteInterpolatesAndClamps() {
        val p = ParticlePalette.WARM
        assertEquals(0xFFF5B800L, p.at(0.0).argb())
        assertEquals(0xFFE5483AL, p.at(1.0).argb())
        assertEquals(0xFFF5B800L, p.at(-3.0).argb())
        assertEquals(0xFFE5483AL, p.at(9.0).argb())
        assertEquals(0xFFF08A24L, p.at(0.5).argb())
        assertEquals((245 + 240) / 2.0 / 255.0, p.at(0.25).r, 0.002)
        assertEquals(0xFF4BA9E0L, ParticlePalette.DAYS.at(1.0).argb())
    }

    @Test fun stopPositions() {
        assertEquals(0.0, ParticleStops.position(0, 3), 0.0)
        assertEquals(0.5, ParticleStops.position(1, 3), 0.0)
        assertEquals(1.0, ParticleStops.position(2, 3), 0.0)
        assertEquals(0.5, ParticleStops.position(0, 1), 0.0)
        assertEquals(0.0, ParticleStops.trackPosition(20.0, 300.0, 20.0), 0.0)
        assertEquals(0.5, ParticleStops.trackPosition(150.0, 300.0, 20.0), 0.0)
        assertEquals(1.0, ParticleStops.trackPosition(500.0, 300.0, 20.0), 0.0)
        assertEquals(1, ParticleStops.nearestIndex(0.74, 3))
        assertEquals(2, ParticleStops.nearestIndex(0.76, 3))
        assertEquals(0, ParticleStops.nearestIndex(0.9, 1))
        assertEquals(2, ParticleStops.clamp(7, 3)); assertEquals(0, ParticleStops.clamp(-1, 3))
    }

    @Test fun motesAreStableAndInRange() {
        val a = Motes.generate(42, 0.10, 0.22, 0.7, 1.1)
        assertEquals(a, Motes.generate(42, 0.10, 0.22, 0.7, 1.1))
        assertTrue(a.all { it.x in 0.0..1.0 && it.speed in 0.10..0.32 && it.size in 0.7..1.8 })
        val m = a[5]
        assertEquals(m.phase, Motes.rise(m, null), 0.0)
        assertEquals(0.85, Motes.twinkle(m, null, 6.0), 0.0)
        assertEquals(0.0, Motes.fade(0.0), 1e-9); assertEquals(1.0, Motes.fade(0.5), 1e-9)
    }

    @Test fun quadrantPadLayout() {
        val r = QuadrantPadLayout.rect(Quadrant.IMPORTANT_URGENT, 200.0, 100.0)
        assertEquals(PadRect(0.0, 0.0, 97.0, 47.0), r)
        assertEquals(PadRect(103.0, 0.0, 97.0, 47.0), QuadrantPadLayout.rect(Quadrant.IMPORTANT_NOT_URGENT, 200.0, 100.0))
        assertEquals(PadRect(0.0, 53.0, 97.0, 47.0), QuadrantPadLayout.rect(Quadrant.NOT_IMPORTANT_URGENT, 200.0, 100.0))
        assertEquals(PadRect(103.0, 53.0, 97.0, 47.0), QuadrantPadLayout.rect(Quadrant.NEITHER, 200.0, 100.0))
        assertEquals(Quadrant.IMPORTANT_URGENT, QuadrantPadLayout.quadrantAt(10.0, 10.0, 200.0, 100.0))
        assertEquals(Quadrant.IMPORTANT_NOT_URGENT, QuadrantPadLayout.quadrantAt(150.0, 10.0, 200.0, 100.0))
        assertEquals(Quadrant.NOT_IMPORTANT_URGENT, QuadrantPadLayout.quadrantAt(10.0, 80.0, 200.0, 100.0))
        assertEquals(Quadrant.NEITHER, QuadrantPadLayout.quadrantAt(150.0, 80.0, 200.0, 100.0))
        assertEquals(Quadrant.entries.toSet(), QuadrantPadLayout.order.toSet())
    }

    @Test fun listCloudCollapses() {
        val ids = ('a'..'m').map { it.toString() }
        val (shown, hidden) = ListCloudVisibility.visible(ids, current = "m", selection = "a", expanded = false)
        assertEquals(ids.take(11) + "m", shown); assertEquals(1, hidden)
        val (shown2, hidden2) = ListCloudVisibility.visible(ids, current = null, selection = "l", expanded = false)
        assertEquals(ids.take(12), shown2); assertEquals(1, hidden2)
        assertEquals(ids to 0, ListCloudVisibility.visible(ids, "m", "a", expanded = true))
        assertEquals(ids.take(5) to 0, ListCloudVisibility.visible(ids.take(5), null, "a", expanded = false))
    }

    @Test fun rescheduleStops() {
        val tue = day(2026, 12, 1)
        val s = RescheduleStops.stops(tue)
        assertEquals(listOf("今天", "明天", "下周一"), s.map { it.label })
        assertEquals(listOf("1", "2", "7"), s.map { it.thumb })
        assertEquals("改到明天（12月2日）", s[1].confirmTitle)
        assertEquals(1, RescheduleStops.initial(s, tue))
        assertEquals(0, RescheduleStops.initial(s, day(2026, 12, 2)))
        assertEquals(2, RescheduleStops.marked(s, day(2026, 12, 7)))
        assertNull(RescheduleStops.marked(s, null))
        // 周日：下周一就是明天，只留两档。
        val sun = RescheduleStops.stops(day(2026, 12, 6))
        assertEquals(listOf("今天", "明天"), sun.map { it.label })
    }
}
