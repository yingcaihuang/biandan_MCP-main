package ai.racore.biandan.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ports of the `QuickAddParser.input` / `number` assertions in QuickAddParsingTests and QuickAddTests. */
class QuickAddInputTest {
    private val today = LocalDate.of(2026, 11, 20)!!
    private fun clock(h: Int, m: Int = 0) = LocalTime.of(h, m)!!
    private fun parse(text: String) = QuickAddParser.parse(text, today, 1, listOf(ListRef("7", "工作"), ListRef("8", "生活")))

    @Test fun repeatInputUsesSeriesEndAndDefaultReminder() {
        val input = QuickAddParser.input(parse("健身 每周一三五8点"), NewTaskPreset())!!
        assertEquals(today, input.startDate)
        assertEquals(today.plusDays(364), input.endDate)
        assertEquals(clock(8), input.startTime)
        assertEquals(clock(8, 30), input.endTime)
        assertEquals(today, input.reminderDate)
        assertEquals(clock(8), input.reminderTime)
    }

    @Test fun timeWithoutDateUsesToday() {
        val input = QuickAddParser.input(parse("开会 无日期 23:45"), NewTaskPreset())!!
        assertEquals(today, input.startDate)
        assertEquals("default 30 minutes, capped at the day end", clock(23, 59), input.endTime)
    }

    @Test fun inputUsesPresetDefaults() {
        val preset = NewTaskPreset(listId = "42", date = today, urgent = true)
        val plain = QuickAddParser.input(QuickAddParser.parse("买菜", today), preset)!!
        assertEquals("42", plain.listId)
        assertEquals(today, plain.startDate)
        assertEquals(today, plain.endDate)
        assertTrue(plain.urgent)
        assertFalse(plain.important)
        val undated = QuickAddParser.input(QuickAddParser.parse("买菜 无日期", today), preset)!!
        assertNull(undated.startDate)
        assertNull(QuickAddParser.input(QuickAddParser.parse("  明天 ", today), preset))
    }

    @Test fun undatedTaskGetsNoReminder() {
        val input = QuickAddParser.input(QuickAddParser.parse("买菜", today), NewTaskPreset())!!
        assertNull(input.startDate)
        assertNull(input.reminderDate)
    }

    @Test fun dateOnlyGetsNineAmReminder() {
        val input = QuickAddParser.input(QuickAddParser.parse("买菜 明天", today), NewTaskPreset())!!
        assertEquals(today.plusDays(1), input.reminderDate)
        assertEquals(clock(9), input.reminderTime)
    }

    @Test fun chineseNumbers() {
        assertEquals(10, QuickAddParser.number("十"))
        assertEquals(15, QuickAddParser.number("十五"))
        assertEquals(23, QuickAddParser.number("二十三"))
        assertEquals(2, QuickAddParser.number("两"))
        assertNull(QuickAddParser.number("百"))
        assertNotNull(QuickAddParser.number("12"))
    }
}
