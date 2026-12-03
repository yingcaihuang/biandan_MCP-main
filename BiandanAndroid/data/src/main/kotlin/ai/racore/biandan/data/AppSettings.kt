package ai.racore.biandan.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * App-level preferences (Swift: UserDefaults / @AppStorage). Plain values only: the AI key and CalDAV passwords are
 * never part of this class, they go through [SecretStore].
 */
data class AppSettings(
    /** 0 = Sunday ... 6 = Saturday, same as core `LocalDate.weekday`. */
    val weekStart: Int = 0,
    /** Apply the China 调休 working-day table when expanding repeat rules. */
    val chinaMakeup: Boolean = false,
    val showCompleted: Boolean = true,
    /** Master switch for local reminder notifications. */
    val remindersEnabled: Boolean = true,
    val timelineList: Boolean? = null,
    val timelineCalendar: Boolean? = null,
    val timelineQuadrant: Boolean? = null,
    val notifySound: Boolean = true,
    val notifyVibrate: Boolean = true,
    val aiBaseUrl: String = "",
    val aiModel: String = "",
    /** AiExtractionMode wire value: off / fallback / always. */
    val aiMode: String = "off",
    /** AI decision gate (should this chat message become a schedule). */
    val aiDecisionEnabled: Boolean = false,
    /** Sync period proposed for a new import source, in minutes; 0 = one-time. */
    val importDefaultIntervalMinutes: Int = 1440,
    val importAutoSync: Boolean = true,
    /** core MotionLevel wire value: full / reduced / off (Swift biandan.motionLevel). */
    val motionLevel: String = "full",
    val motionCardSpring: Boolean = true,
    val motionCelebrate: Boolean = true,
    val motionLiquidRing: Boolean = true,
    val motionPixelCat: Boolean = false,
    /** core PomodoroDialStyle wire value: classic / liquid / stars. */
    val pomodoroDialStyle: String = "liquid",
)

class SettingsStore(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.settingsStore)

    private object K {
        val weekStart = intPreferencesKey("weekStart")
        val chinaMakeup = booleanPreferencesKey("chinaMakeup")
        val showCompleted = booleanPreferencesKey("showCompleted")
        val remindersEnabled = booleanPreferencesKey("remindersEnabled")
        val timelineList = booleanPreferencesKey("timeline.list")
        val timelineCalendar = booleanPreferencesKey("timeline.calendar")
        val timelineQuadrant = booleanPreferencesKey("timeline.quadrant")
        val notifySound = booleanPreferencesKey("notifySound")
        val notifyVibrate = booleanPreferencesKey("notifyVibrate")
        val aiBaseUrl = stringPreferencesKey("aiBaseUrl")
        val aiModel = stringPreferencesKey("aiModel")
        val aiMode = stringPreferencesKey("aiMode")
        val aiDecisionEnabled = booleanPreferencesKey("aiDecisionEnabled")
        val importDefaultInterval = intPreferencesKey("importDefaultIntervalMinutes")
        val importAutoSync = booleanPreferencesKey("importAutoSync")
        val motionLevel = stringPreferencesKey("motionLevel")
        val motionCardSpring = booleanPreferencesKey("motionCardSpring")
        val motionCelebrate = booleanPreferencesKey("motionCelebrate")
        val motionLiquidRing = booleanPreferencesKey("motionLiquidRing")
        val motionPixelCat = booleanPreferencesKey("motionPixelCat")
        val pomodoroDialStyle = stringPreferencesKey("pomodoroDialStyle")
    }

    val settings: Flow<AppSettings> = store.data.map { p ->
        val d = AppSettings()
        AppSettings(
            weekStart = (p[K.weekStart] ?: d.weekStart).coerceIn(0, 6),
            chinaMakeup = p[K.chinaMakeup] ?: d.chinaMakeup,
            showCompleted = p[K.showCompleted] ?: d.showCompleted,
            remindersEnabled = p[K.remindersEnabled] ?: d.remindersEnabled,
            timelineList = p[K.timelineList], timelineCalendar = p[K.timelineCalendar], timelineQuadrant = p[K.timelineQuadrant],
            notifySound = p[K.notifySound] ?: d.notifySound,
            notifyVibrate = p[K.notifyVibrate] ?: d.notifyVibrate,
            aiBaseUrl = p[K.aiBaseUrl] ?: d.aiBaseUrl,
            aiModel = p[K.aiModel] ?: d.aiModel,
            aiMode = p[K.aiMode] ?: d.aiMode,
            aiDecisionEnabled = p[K.aiDecisionEnabled] ?: d.aiDecisionEnabled,
            importDefaultIntervalMinutes = (p[K.importDefaultInterval] ?: d.importDefaultIntervalMinutes).coerceAtLeast(0),
            importAutoSync = p[K.importAutoSync] ?: d.importAutoSync,
            motionLevel = p[K.motionLevel] ?: d.motionLevel,
            motionCardSpring = p[K.motionCardSpring] ?: d.motionCardSpring,
            motionCelebrate = p[K.motionCelebrate] ?: d.motionCelebrate,
            motionLiquidRing = p[K.motionLiquidRing] ?: d.motionLiquidRing,
            motionPixelCat = p[K.motionPixelCat] ?: d.motionPixelCat,
            pomodoroDialStyle = p[K.pomodoroDialStyle] ?: d.pomodoroDialStyle,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    /** Writes every field of [s]; a null timeline switch removes the key so the screen-size default applies again. */
    suspend fun save(s: AppSettings) {
        store.edit { p ->
            p[K.weekStart] = s.weekStart.coerceIn(0, 6)
            p[K.chinaMakeup] = s.chinaMakeup
            p[K.showCompleted] = s.showCompleted
            p[K.remindersEnabled] = s.remindersEnabled
            fun opt(key: Preferences.Key<Boolean>, v: Boolean?) { if (v == null) p.remove(key) else p[key] = v }
            opt(K.timelineList, s.timelineList); opt(K.timelineCalendar, s.timelineCalendar); opt(K.timelineQuadrant, s.timelineQuadrant)
            p[K.notifySound] = s.notifySound
            p[K.notifyVibrate] = s.notifyVibrate
            p[K.aiBaseUrl] = s.aiBaseUrl
            p[K.aiModel] = s.aiModel
            p[K.aiMode] = s.aiMode
            p[K.aiDecisionEnabled] = s.aiDecisionEnabled
            p[K.importDefaultInterval] = s.importDefaultIntervalMinutes.coerceAtLeast(0)
            p[K.importAutoSync] = s.importAutoSync
            p[K.motionLevel] = s.motionLevel
            p[K.motionCardSpring] = s.motionCardSpring
            p[K.motionCelebrate] = s.motionCelebrate
            p[K.motionLiquidRing] = s.motionLiquidRing
            p[K.motionPixelCat] = s.motionPixelCat
            p[K.pomodoroDialStyle] = s.pomodoroDialStyle
        }
    }

    suspend fun update(change: (AppSettings) -> AppSettings) = save(change(current()))
}

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "biandan_settings")
