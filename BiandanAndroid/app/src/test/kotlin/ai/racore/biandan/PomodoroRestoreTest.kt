package ai.racore.biandan
import ai.racore.biandan.core.PomodoroSession
import ai.racore.biandan.data.PomodoroStateStore
import ai.racore.biandan.ui.AppState
import ai.racore.biandan.ui.FocusHooks
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
class PomodoroRestoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private fun store() = PomodoroStateStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO)) { java.io.File(tmp.root, "p.preferences_pb") })
    private class Hooks : FocusHooks {
        val events = mutableListOf<String>()
        override fun changed(session: PomodoroSession) { events += "changed" }
        override fun ended(session: PomodoroSession, completed: Boolean) { events += "ended:$completed" }
    }
    private fun waitFor(cond: () -> Boolean) { val end = System.currentTimeMillis() + 3000; while (!cond() && System.currentTimeMillis() < end) Thread.sleep(10) }
    @Test fun runningSessionSurvivesProcessDeathAndKeepsCountingDown() = runBlocking {
        val st = store()
        var t = 1_000_000L
        val first = AppState(FakeSource().source, scope, null, st, Hooks()) { t }
        first.startFocus(25, "写周报", null)
        waitFor { runBlocking { st.load() } != null }
        // New process: a fresh AppState reads the same store.
        t += 5 * 60_000L
        val hooks = Hooks()
        val second = AppState(FakeSource().source, scope, null, st, hooks) { t }
        second.restoreFocus()
        val s = second.session!!
        assertEquals(25, s.plannedMinutes); assertEquals("写周报", s.title)
        assertEquals(20 * 60.0, s.remaining(t), 0.5)
        assertEquals(listOf("changed"), hooks.events)
        second.finishFocus(false)
    }
    @Test fun pausedStateIsRestoredPaused() = runBlocking {
        val st = store()
        var t = 2_000_000L
        val a = AppState(FakeSource().source, scope, null, st, null) { t }
        a.startFocus(25, "x", null); t += 120_000; a.pauseOrResume()
        waitFor { runBlocking { st.load()?.isPaused } == true }
        t += 600_000
        val b = AppState(FakeSource().source, scope, null, st, null) { t }
        b.restoreFocus()
        assertTrue(b.session!!.isPaused)
        assertEquals(23 * 60.0, b.session!!.remaining(t), 0.5)
        b.finishFocus(false)
    }
    @Test fun sessionThatEndedWhileDeadIsRecordedOnceAndCleared() = runBlocking {
        val st = store()
        var t = 3_000_000L
        AppState(FakeSource().source, scope, null, st, null) { t }.startFocus(15, "x", null)
        waitFor { runBlocking { st.load() } != null }
        t += 16 * 60_000L
        val fake = FakeSource(); val hooks = Hooks()
        val b = AppState(fake.source, scope, null, st, hooks) { t }
        b.restoreFocus()
        assertNull(b.session)
        assertEquals(listOf("addFocus"), fake.calls)
        assertEquals(listOf("ended:true"), hooks.events)
        waitFor { runBlocking { st.load() } == null }
        assertNull(st.load())
    }
}
