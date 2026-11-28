package ai.racore.biandan.data
import ai.racore.biandan.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
private class Recorder : DataSource {
    var calls = 0
    override val snapshot = emptyFlow<DataSnapshot>()
    override suspend fun setCompleted(occurrenceId: String, completed: Boolean, today: LocalDate) { calls++ }
    override suspend fun abandon(occurrenceId: String) { calls++ }
    override suspend fun addProgress(occurrenceId: String, today: LocalDate) { calls++ }
    override suspend fun setQuadrant(taskId: String, important: Boolean, urgent: Boolean) { calls++ }
    override suspend fun setCollected(taskId: String, collected: Boolean) { calls++ }
    override suspend fun setList(taskId: String, listId: String) { calls++ }
    override suspend fun reschedule(taskId: String, date: LocalDate) { calls++ }
    override suspend fun updateText(taskId: String, title: String, remark: String) { calls++ }
    override suspend fun addTask(input: CreateTaskInput, nowMillis: Long): String { calls++; return "t" }
    override suspend fun setSchedule(taskId: String, start: LocalDate, end: LocalDate, startTime: LocalTime?, endTime: LocalTime?) { calls++ }
    override suspend fun addFocus(input: FocusInput, today: LocalDate, endTime: String) { calls++ }
    override suspend fun setSubtasks(taskId: String, titles: List<String>) { calls++ }
    override suspend fun setReminder(taskId: String, date: LocalDate?, clock: String?) { calls++ }
    override suspend fun deleteTask(taskId: String, scope: DeleteScope?, occurrenceId: String?, fromDate: LocalDate?, nowMillis: Long) { calls++ }
    override suspend fun createList(name: String, colorIndex: Int, nowMillis: Long): String { calls++; return "1" }
    override suspend fun rescheduleOccurrence(occurrenceId: String, date: LocalDate) { calls++ }
    override suspend fun clearSchedule(taskId: String) { calls++ }
    override suspend fun setLocation(taskId: String, name: String?, latitude: Double?, longitude: Double?) { calls++ }
    override suspend fun setRepeat(taskId: String, rule: RepeatRule?, endDate: LocalDate?, weekStart: Int, chinaMakeup: Boolean, today: LocalDate, nowMillis: Long) { calls++ }
}
class WriteGuardTest {
    @Test fun composeAndQuickActionWritesAreRefusedWhenFlagOff() = runBlocking {
        val real = Recorder()
        val s = SwitchingDataSource(Recorder(), real, MutableStateFlow(true), flag)
        val d = LocalDate.of(2026, 1, 1)!!
        val rule = RepeatRule(LoopSet.DAILY)
        listOf<suspend () -> Unit>(
            { s.rescheduleOccurrence("o", d) }, { s.clearSchedule("1") }, { s.setLocation("1", "x", 1.0, 2.0) },
            { s.setRepeat("1", rule, null, 0, false, d, 0L) }, { s.addTask(CreateTaskInput(title = "x"), 0L) },
        ).forEach { call -> try { call(); fail() } catch (_: ReadOnlyModeException) {} }
        assertEquals(0, real.calls)
        on = true
        s.setRepeat("1", rule, null, 0, false, d, 0L); s.clearSchedule("1")
        assertEquals(2, real.calls)
    }
    private var on = false
    private val flag = object : WriteSwitch { override suspend fun isOn() = on }
    @Test fun realMirrorRefusesEditsWhenFlagOff() = runBlocking {
        val demo = Recorder(); val real = Recorder()
        val s = SwitchingDataSource(demo, real, MutableStateFlow(true), flag)
        try { s.setQuadrant("1", true, true); fail("expected refusal") } catch (e: ReadOnlyModeException) { assertEquals("只读模式，未修改任何数据", e.message) }
        try { s.setCompleted("o", true, LocalDate.of(2026, 1, 1)!!); fail() } catch (_: ReadOnlyModeException) {}
        try { s.addFocus(FocusInput(0L, 25.0, "t", 0, 0, null), LocalDate.of(2026, 1, 1)!!, "10:00:00"); fail() } catch (_: ReadOnlyModeException) {}
        assertEquals(0, real.calls); assertEquals(0, demo.calls)
    }
    @Test fun newWriteOpsAreRefusedWhenFlagOffAndReachRealOnlyWhenOn() = runBlocking {
        val real = Recorder()
        val s = SwitchingDataSource(Recorder(), real, MutableStateFlow(true), flag)
        val d = LocalDate.of(2026, 1, 1)!!
        suspend fun all() {
            s.setSubtasks("1", listOf("a")); s.setReminder("1", d, "09:00:00"); s.deleteTask("1", DeleteScope.SERIES, null, null, 0L); s.createList("x", 1, 0L)
        }
        try { all(); fail() } catch (_: ReadOnlyModeException) {}
        try { s.createList("x", 1, 0L); fail() } catch (_: ReadOnlyModeException) {}
        try { s.deleteTask("1", null, null, null, 0L); fail() } catch (_: ReadOnlyModeException) {}
        assertEquals(0, real.calls)
        on = true
        all()
        assertEquals(4, real.calls)
    }
    @Test fun realMirrorAllowsEditsWhenFlagOn() = runBlocking {
        on = true
        val real = Recorder()
        SwitchingDataSource(Recorder(), real, MutableStateFlow(true), flag).setCollected("1", true)
        assertEquals(1, real.calls)
    }
    @Test fun demoStaysEditableAndFlagDefaultsOff() = runBlocking {
        val demo = Recorder(); val real = Recorder()
        SwitchingDataSource(demo, real, MutableStateFlow(false), flag).setCollected("1", true)
        assertEquals(1, demo.calls); assertEquals(0, real.calls)
        assertFalse(WritesOff.isOn())
    }
}
