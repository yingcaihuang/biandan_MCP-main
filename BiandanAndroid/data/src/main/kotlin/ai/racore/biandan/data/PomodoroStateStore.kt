package ai.racore.biandan.data

import ai.racore.biandan.core.FocusLink
import ai.racore.biandan.core.Jsons
import ai.racore.biandan.core.PomodoroSession
import ai.racore.biandan.core.double
import ai.racore.biandan.core.int
import ai.racore.biandan.core.string
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Pomodoro state is a single small record, so it lives in DataStore (not Room): it survives process death and carries no
 * migration cost. The session is wall-clock based, so restoring it after a kill continues the countdown correctly.
 */
object PomodoroCodec {
    fun encode(s: PomodoroSession): String {
        val m = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
        m["startedAt"] = JsonPrimitive(s.startedAtMillis)
        m["minutes"] = JsonPrimitive(s.plannedMinutes)
        m["title"] = JsonPrimitive(s.title)
        s.pausedAtMillis?.let { m["pausedAt"] = JsonPrimitive(it) }
        m["pausedSeconds"] = JsonPrimitive(s.pausedSeconds)
        s.link?.let { m["linkOccurrence"] = JsonPrimitive(it.occurrenceId); m["linkList"] = JsonPrimitive(it.listId); m["linkTitle"] = JsonPrimitive(it.title) }
        return JsonObject(m).toString()
    }

    /** Null for anything unreadable: a damaged record means "no running timer", never a crash. */
    fun decode(text: String?): PomodoroSession? {
        val o = text?.let { Jsons.parseObject(it) } ?: return null
        val started = (o["startedAt"] as? JsonPrimitive)?.content?.toLongOrNull() ?: return null
        val minutes = o.int("minutes") ?: return null
        if (minutes < 1) return null
        val link = o.string("linkOccurrence")?.let { FocusLink(it, o.int("linkList") ?: -1, o.string("linkTitle") ?: "") }
        return PomodoroSession(
            started, minutes, o.string("title") ?: "", link,
            (o["pausedAt"] as? JsonPrimitive)?.content?.toLongOrNull(), o.double("pausedSeconds") ?: 0.0,
        )
    }
}

class PomodoroStateStore(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.pomodoroStore)
    private val key = stringPreferencesKey("session")
    val session = store.data.map { PomodoroCodec.decode(it[key]) }
    suspend fun load(): PomodoroSession? = session.first()
    suspend fun save(s: PomodoroSession) { store.edit { it[key] = PomodoroCodec.encode(s) } }
    suspend fun clear() { store.edit { it.remove(key) } }
}

private val Context.pomodoroStore: DataStore<Preferences> by preferencesDataStore(name = "biandan_pomodoro")
