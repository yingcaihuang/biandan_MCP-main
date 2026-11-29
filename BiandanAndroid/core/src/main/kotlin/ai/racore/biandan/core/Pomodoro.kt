package ai.racore.biandan.core

import kotlin.math.ceil

/** Swift: Core/FocusCodec.swift (FocusLink/FocusInput/FocusCodec) and App/PomodoroTimer.swift (PomodoroSession). Time is epoch milliseconds, injected by the caller. */
data class FocusLink(val occurrenceId: String, val listId: Int, val title: String)

data class FocusInput(
    val startedAtMillis: Long,
    val minutes: Double,
    val title: String,
    val goodCount: Int,
    val badCount: Int,
    val link: FocusLink?,
)

object FocusCodec {
    /** Primary key `time`: start time in epoch milliseconds. */
    fun identifier(startedAtMillis: Long): String = startedAtMillis.toString()

    /** Duration must be 1–1440 minutes, floored. */
    fun validMinutes(value: Double): Int? = if (value.isFinite() && value >= 1 && value <= 1440) value.toInt() else null

    /** New `log`, key order and spacing as Python `json.dumps(ensure_ascii=False)`. */
    fun createLog(title: String, link: FocusLink?, endTime: String): String {
        val trimmed = title.trim()
        val eventId = link?.occurrenceId ?: "-1"
        val eventType = link?.listId?.toString() ?: "-1"
        val eventTitle = if (trimmed.isEmpty()) link?.title ?: "" else trimmed
        return "{\"eventId\": $eventId, \"eventType\": $eventType, \"eventTitle\": ${TaskContent.quote(eventTitle)}, \"endTime\": ${TaskContent.quote(endTime)}}"
    }
}

data class PomodoroSession(
    val startedAtMillis: Long,
    val plannedMinutes: Int,
    val title: String,
    val link: FocusLink? = null,
    val pausedAtMillis: Long? = null,
    val pausedSeconds: Double = 0.0,
) {
    companion object {
        val presets = listOf(15, 25, 45, 60)

        fun create(startedAtMillis: Long, plannedMinutes: Int, title: String, link: FocusLink?) =
            PomodoroSession(startedAtMillis, maxOf(plannedMinutes, 1), title, link)

        /** 4 phases by remaining fraction: 0 > 75%, 1 > 50%, 2 > 25%, 3 otherwise. */
        fun phase(remainingFraction: Double): Int = when {
            remainingFraction > 0.75 -> 0
            remainingFraction > 0.5 -> 1
            remainingFraction > 0.25 -> 2
            else -> 3
        }

        /** Countdown text, e.g. 24:59. */
        fun clock(seconds: Double): String {
            val total = maxOf(ceil(seconds).toInt(), 0)
            return "%02d:%02d".format(total / 60, total % 60)
        }
    }

    val isPaused: Boolean get() = pausedAtMillis != null
    val plannedSeconds: Double get() = plannedMinutes * 60.0

    /** Focused seconds (pauses excluded), capped at the plan. */
    fun elapsed(nowMillis: Long): Double {
        val end = pausedAtMillis ?: nowMillis
        return minOf(maxOf((end - startedAtMillis) / 1000.0 - pausedSeconds, 0.0), plannedSeconds)
    }

    fun remaining(nowMillis: Long) = plannedSeconds - elapsed(nowMillis)
    fun isFinished(nowMillis: Long) = remaining(nowMillis) <= 0
    fun progress(nowMillis: Long) = elapsed(nowMillis) / plannedSeconds
    fun canFinishEarly(nowMillis: Long) = elapsed(nowMillis) >= 60
    fun remainingFraction(nowMillis: Long) = minOf(maxOf(remaining(nowMillis) / plannedSeconds, 0.0), 1.0)

    fun pause(nowMillis: Long): PomodoroSession = if (pausedAtMillis != null) this else copy(pausedAtMillis = nowMillis)

    fun resume(nowMillis: Long): PomodoroSession {
        val p = pausedAtMillis ?: return this
        return copy(pausedSeconds = pausedSeconds + maxOf((nowMillis - p) / 1000.0, 0.0), pausedAtMillis = null)
    }

    /** Record on finish: full = 1 good tomato; early = whole focused minutes as 1 interruption; under 1 minute = nothing. */
    fun record(nowMillis: Long, completed: Boolean): FocusInput? {
        val minutes = if (completed) plannedMinutes else (elapsed(nowMillis) / 60).toInt()
        if (minutes < 1) return null
        return FocusInput(startedAtMillis, minutes.toDouble(), title, if (completed) 1 else 0, if (completed) 0 else 1, link)
    }
}

/** Outcome of asking to start a pomodoro. Swift: IOSPomodoroStartGuard. */
sealed interface PomodoroStartDecision {
    /** Nothing running: start. */
    data object Start : PomodoroStartDecision
    /** The running or paused session is already this item: open the control panel. */
    data object ShowCurrent : PomodoroStartDecision
    /** Another item or a free focus is running or paused: refuse. [remaining] is in seconds. */
    data class Blocked(val title: String, val remaining: Double, val paused: Boolean) : PomodoroStartDecision
}

/** One pomodoro at a time. Every start entry must go through [decide]. [targetItemId] is null for a free focus. */
object PomodoroStartGuard {
    fun decide(session: PomodoroSession?, nowMillis: Long, targetItemId: String?): PomodoroStartDecision {
        if (session == null) return PomodoroStartDecision.Start
        if (targetItemId != null && session.link?.occurrenceId == targetItemId) return PomodoroStartDecision.ShowCurrent
        return PomodoroStartDecision.Blocked(session.title, session.remaining(nowMillis), session.isPaused)
    }

    fun blockedMessage(title: String, remaining: Double, paused: Boolean): String {
        val name = title.ifEmpty { "专注" }
        val state = if (paused) "已暂停，" else ""
        return "已有番茄钟进行中：$name（${state}剩余 ${PomodoroSession.clock(remaining)}）。一次只能进行一个番茄钟，请先结束当前番茄钟。"
    }
}
