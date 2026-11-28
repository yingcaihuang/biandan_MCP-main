package ai.racore.biandan.notify
import ai.racore.biandan.core.PomodoroSession
import ai.racore.biandan.ui.FocusHooks
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationManagerCompat
/** Android side of the pomodoro: foreground service, end-of-session notification and vibration. */
class FocusController(private val context: Context) : FocusHooks {
    override fun changed(session: PomodoroSession) { PomodoroService.refresh(context) }
    override fun ended(session: PomodoroSession, completed: Boolean) {
        // The service stops itself when it sees no session; also clear the ongoing notification right away.
        NotificationManagerCompat.from(context).cancel(Notifier.ID_POMODORO)
        context.stopService(android.content.Intent(context, PomodoroService::class.java))
        if (completed) {
            Notifier.createChannels(context)
            Notifier.post(context, Notifier.ID_POMODORO_END, Notifier.pomodoroEnded(context, session.title))
            vibrate()
        }
    }
    private fun vibrate() {
        val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java).defaultVibrator else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250), -1))
    }
}
