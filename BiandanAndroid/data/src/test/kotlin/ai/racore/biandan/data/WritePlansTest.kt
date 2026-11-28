package ai.racore.biandan.data

import ai.racore.biandan.core.TaskContent
import ai.racore.biandan.core.TaskGoal
import ai.racore.biandan.core.TaskInputException
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class WritePlansTest {
    private fun row(id: String, date: String, finished: Boolean = false, clock: String = "09:00:00", count: Int = 0) =
        OccurrenceRow(id, date, clock, finished, count)
    private val series = listOf(row("a", "2026-03-01", true), row("b", "2026-03-02"), row("c", "2026-03-03"))
    private fun plan(repeating: Boolean, scope: DeleteScope?, rows: List<OccurrenceRow> = series, occ: String? = null, from: String? = null) =
        WritePlans.planDelete(repeating, scope, rows, occ, from, "2026-03-02", "12:00:00")

    @Test fun seriesDeletesEverythingAndTheTask() {
        val p = plan(true, DeleteScope.SERIES)
        assertEquals(listOf("a", "b", "c"), p.occurrenceIds); assertTrue(p.deleteTask)
    }
    @Test fun singleTaskWithoutScopeDeletesTaskAndItsOccurrence() {
        val p = plan(false, null, listOf(row("x", "2026-03-01")))
        assertEquals(listOf("x"), p.occurrenceIds); assertTrue(p.deleteTask)
    }
    @Test fun repeatingTaskNeedsAScope() {
        try { plan(true, null); fail() } catch (e: TaskInputException) { assertTrue(e.message!!.contains("范围")) }
    }
    @Test fun occurrenceScopeKeepsTheTaskWhenOthersRemain() {
        val p = plan(true, DeleteScope.OCCURRENCE, occ = "b")
        assertEquals(listOf("b"), p.occurrenceIds); assertFalse(p.deleteTask)
    }
    @Test fun deletingTheLastOccurrenceOfARepeatingTaskDeletesTheTask() {
        val p = plan(true, DeleteScope.OCCURRENCE, listOf(row("z", "2026-03-01")), occ = "z")
        assertTrue(p.deleteTask)
    }
    @Test fun occurrenceScopeRequiresAnOccurrenceAndViceVersa() {
        try { plan(true, DeleteScope.OCCURRENCE); fail() } catch (_: TaskInputException) {}
        try { plan(true, DeleteScope.SERIES, occ = "a"); fail() } catch (_: TaskInputException) {}
        try { plan(true, DeleteScope.SERIES, from = "2026-03-01"); fail() } catch (_: TaskInputException) {}
    }
    @Test fun futurePendingSkipsFinishedAndPastAndKeepsTheTaskWhenSomethingRemains() {
        val p = plan(true, DeleteScope.FUTURE_PENDING)
        // now = 2026-03-02 12:00; b starts 03-02 09:00 (past), c is the only future one
        assertEquals(listOf("c"), p.occurrenceIds); assertFalse(p.deleteTask)
    }
    @Test fun futurePendingFromDateUsesMidnightAndDeletesTheTaskWhenAllGo() {
        val p = plan(true, DeleteScope.FUTURE_PENDING, listOf(row("b", "2026-03-02"), row("c", "2026-03-03")), from = "2026-03-02")
        assertEquals(listOf("b", "c"), p.occurrenceIds); assertTrue(p.deleteTask)
    }
    @Test fun futurePendingWithNothingPendingDeletesNothing() {
        val p = plan(true, DeleteScope.FUTURE_PENDING, listOf(row("a", "2026-03-01", true)), from = "2026-03-01")
        assertTrue(p.occurrenceIds.isEmpty()); assertFalse(p.deleteTask)
    }
    @Test fun occurrenceFromAnotherTaskIsRejectedForSingleTasks() {
        try { plan(false, DeleteScope.OCCURRENCE, listOf(row("x", "2026-03-01")), occ = "nope"); fail() } catch (_: TaskInputException) {}
    }
    @Test fun summaryFinishedWhenNothingPendingRemains() {
        assertTrue(WritePlans.summaryFinished(listOf(row("a", "d", true), row("b", "d", false, count = -1))))
        assertFalse(WritePlans.summaryFinished(listOf(row("a", "d", true), row("b", "d"))))
        assertFalse(WritePlans.summaryFinished(emptyList()))
    }

    @Test fun subtasksSetChecklistGoalAndContent() {
        val c = WritePlans.subtaskChanges("note", TaskContent("note"), TaskGoal.Count(1), listOf(" a ", "b"), false)
        assertEquals(TaskContent("note", listOf("a", "b")).encoded(), (c["taskContent"] as JsonPrimitive).content)
        assertEquals(TaskGoal.forSubtaskCount(2).raw, (c["unitTimeNumber"] as JsonPrimitive).content.toInt())
    }
    @Test fun clearingSubtasksReturnsToCountGoalAndEmptyContent() {
        val c = WritePlans.subtaskChanges("", TaskContent("", listOf("a")), TaskGoal.forSubtaskCount(1), emptyList(), false)
        assertEquals("", (c["taskContent"] as JsonPrimitive).content)
        assertEquals(1, (c["unitTimeNumber"] as JsonPrimitive).content.toInt())
    }
    @Test fun subtaskLimitsAndProgressRules() {
        try { WritePlans.subtaskChanges("", TaskContent(), TaskGoal.Count(1), listOf(""), false); fail() } catch (_: TaskInputException) {}
        try { WritePlans.subtaskChanges("", TaskContent(), TaskGoal.Count(1), List(21) { "x" }, false); fail() } catch (_: TaskInputException) {}
        val old = TaskContent("", listOf("a", "b"))
        try { WritePlans.subtaskChanges("", old, TaskGoal.forSubtaskCount(2), emptyList(), true); fail() } catch (_: TaskInputException) {}
        try { WritePlans.subtaskChanges("", old, TaskGoal.forSubtaskCount(2), listOf("b", "a"), true); fail() } catch (_: TaskInputException) {}
        assertNotNull(WritePlans.subtaskChanges("", old, TaskGoal.forSubtaskCount(2), listOf("a", "b", "c"), true))
    }

    @Test fun reminderSetAndClearKeepLocationBit() {
        val set = WritePlans.reminderChanges(2, "2026-03-05", "08:30:00")
        assertEquals(3, (set["isRemind"] as JsonPrimitive).content.toInt())
        assertEquals("08:30:00", (set["remindTime"] as JsonPrimitive).content)
        val clear = WritePlans.reminderChanges(3, null, null)
        assertEquals(2, (clear["isRemind"] as JsonPrimitive).content.toInt()); assertEquals(1, clear.size)
        try { WritePlans.reminderChanges(0, "2026-03-05", null); fail() } catch (_: TaskInputException) {}
    }

    @Test fun newListColorUsesNextSortIndex() {
        assertEquals(103, WritePlans.newListColor(emptyList(), 3))
        assertEquals(405, WritePlans.newListColor(listOf(0, 203, 305), 5))
        try { WritePlans.newListColor(emptyList(), 25); fail() } catch (_: TaskInputException) {}
    }
}
