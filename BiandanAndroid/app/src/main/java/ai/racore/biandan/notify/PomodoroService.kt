package ai.racore.biandan.notify
import ai.racore.biandan.BiandanApp
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
/** Foreground service that keeps the process alive during a session and shows the ongoing countdown notification. */
class PomodoroService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val state = (application as BiandanApp).state
        Notifier.createChannels(this)
        val s = state.session
        // startForeground must run on every start, even when we are about to stop.
        val n = if (s != null) Notifier.pomodoroOngoing(this, s, System.currentTimeMillis()) else Notifier.pomodoroEnded(this, "")
        if (Build.VERSION.SDK_INT >= 34) startForeground(Notifier.ID_POMODORO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(Notifier.ID_POMODORO, n)
        when (intent?.action) {
            ACTION_TOGGLE -> state.pauseOrResume()
            ACTION_END -> state.finishFocus(false)
        }
        if (state.session == null) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }
        return START_NOT_STICKY
    }
    companion object {
        const val ACTION_SYNC = "ai.racore.biandan.POMODORO_SYNC"
        const val ACTION_TOGGLE = "ai.racore.biandan.POMODORO_TOGGLE"
        const val ACTION_END = "ai.racore.biandan.POMODORO_END"
        fun actionIntent(context: Context, action: String): PendingIntent =
            PendingIntent.getForegroundService(context, action.hashCode(), Intent(context, PomodoroService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        /** Starts the service or, when it already runs, refreshes the notification. Must be called while the app is in the foreground. */
        fun refresh(context: Context) {
            try { androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, PomodoroService::class.java).setAction(ACTION_SYNC)) }
            catch (_: Exception) { /* background start refused by the OS: the in-app countdown still works */ }
        }
    }
}
