package ai.racore.biandan.data

import ai.racore.biandan.core.FocusLink
import ai.racore.biandan.core.PomodoroSession
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SettingsAndPomodoroTest {
    private fun tempStore(name: String) = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO)) {
        File.createTempFile("ds-" + name, ".preferences_pb").also { it.delete(); it.deleteOnExit() }
    }

    @Test fun defaultsMatchTheSwiftApp() = runBlocking {
        val s = SettingsStore(tempStore("s1")).current()
        assertEquals(0, s.weekStart); assertFalse(s.chinaMakeup); assertFalse(s.aiDecisionEnabled)
        assertNull(s.timelineList); assertEquals(1440, s.importDefaultIntervalMinutes)
    }

    @Test fun settingsRoundTripAndTimelineNullResetsToDefault() = runBlocking {
        val store = SettingsStore(tempStore("s2"))
        store.save(AppSettings(weekStart = 1, chinaMakeup = true, timelineList = true, aiBaseUrl = "https://example.invalid/v1", aiModel = "m", importDefaultIntervalMinutes = 0))
        val s = store.current()
        assertEquals(1, s.weekStart); assertTrue(s.chinaMakeup); assertEquals(true, s.timelineList); assertEquals("m", s.aiModel); assertEquals(0, s.importDefaultIntervalMinutes)
        store.update { it.copy(timelineList = null, weekStart = 99) }
        val t = store.current()
        assertNull(t.timelineList); assertEquals(6, t.weekStart)
    }

    @Test fun motionSettingsDefaultAndRoundTrip() = runBlocking {
        val store = SettingsStore(tempStore("m1"))
        val d = store.current()
        assertEquals("full", d.motionLevel); assertTrue(d.motionCardSpring); assertTrue(d.motionCelebrate)
        assertTrue(d.motionLiquidRing); assertFalse(d.motionPixelCat); assertEquals("liquid", d.pomodoroDialStyle)
        store.update { it.copy(motionLevel = "reduced", motionCelebrate = false, motionPixelCat = true, pomodoroDialStyle = "stars") }
        val s = store.current()
        assertEquals("reduced", s.motionLevel); assertFalse(s.motionCelebrate); assertTrue(s.motionPixelCat); assertEquals("stars", s.pomodoroDialStyle)
        assertTrue(s.motionCardSpring)
    }

    @Test fun settingsHaveNoSecretFields() {
        val names = AppSettings::class.java.declaredFields.map { it.name.lowercase() }
        assertTrue(names.none { it.contains("key") && it != "aibaseurl" || it.contains("password") || it.contains("token") })
    }

    @Test fun secretStoreKeepsValuesByName() {
        val s: SecretStore = MemorySecretStore()
        s.put(SecretNames.AI_KEY, "k1"); s.put(SecretNames.caldavPassword("src"), "p1")
        assertEquals("k1", s.get(SecretNames.AI_KEY)); assertEquals("p1", s.get("caldav.src"))
        s.remove(SecretNames.AI_KEY)
        assertNull(s.get(SecretNames.AI_KEY)); assertEquals("p1", s.get("caldav.src"))
    }

    @Test fun pomodoroSessionSurvivesAStoreRoundTrip() = runBlocking {
        val store = PomodoroStateStore(tempStore("p1"))
        assertNull(store.load())
        val running = PomodoroSession.create(1_000L, 25, "写周报", FocusLink("2251799813685300", 3, "标题"))
        store.save(running)
        assertEquals(running, store.load())
        val paused = running.pause(61_000L)
        store.save(paused)
        val back = store.load()!!
        assertEquals(paused, back); assertTrue(back.isPaused)
        assertEquals(paused.remaining(500_000L), back.remaining(500_000L), 0.0)
        store.clear(); assertNull(store.load())
    }

    @Test fun damagedPomodoroStateMeansNoTimer() {
        assertNull(PomodoroCodec.decode(null)); assertNull(PomodoroCodec.decode("not json")); assertNull(PomodoroCodec.decode("{\"minutes\":25}"))
        assertNull(PomodoroCodec.decode("{\"startedAt\":1,\"minutes\":0}"))
    }
}
