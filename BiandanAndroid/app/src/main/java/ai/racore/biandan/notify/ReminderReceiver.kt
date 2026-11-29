package ai.racore.biandan.notify
import ai.racore.biandan.BiandanApp
import ai.racore.biandan.core.LocalDate
import ai.racore.biandan.core.OccurrenceQuery
import ai.racore.biandan.core.ReminderPlanner
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZoneId
/** Alarm fire, boot, package update, clock change and the three notification buttons. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as BiandanApp
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val action = intent.action ?: return@launch
                val occ = intent.getStringExtra(EXTRA_OCCURRENCE)
                val now = System.currentTimeMillis()
                val source = app.session.source
                val scheduler = ReminderScheduler(AndroidAlarmGateway(context))
                Notifier.createChannels(context)
                val snapshot = source.snapshot.first()
                val items = snapshot.items(OccurrenceQuery(includeUndated = true))
                when (action) {
                    ACTION_DONE, ACTION_ABANDON, ACTION_SNOOZE -> {
                        if (occ == null) return@launch
                        val today = LocalDate.fromEpochDays(java.time.LocalDate.now().toEpochDay().toInt())
                        val (outcome, message) = ReminderActions(source, scheduler).handle(action, occ, today, now)
                        if (outcome != ActionOutcome.REFUSED) NotificationManagerCompat.from(context).cancel(Notifier.notificationId(occ))
                        else Handler(Looper.getMainLooper()).post { Toast.makeText(context, message ?: "当前为只读模式", Toast.LENGTH_SHORT).show() }
                    }
                    else -> {
                        // ACTION_FIRE, boot, replace, time change: post what is due, then arm the next alarm.
                        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
                        val lastFired = prefs.getLong("lastFired", now - MISSED_WINDOW)
                        val from = maxOf(lastFired, now - MISSED_WINDOW)
                        val due = if (action == ACTION_FIRE && occ != null) items.filter { it.id == occ }.map { it.task.id1 to it.id }
                            else ReminderPlanner.due(items, from, now, ZoneId.systemDefault()).map { it.taskId to it.occurrenceId }
                        for ((_, id) in due) {
                            val item = items.firstOrNull { it.id == id } ?: continue
                            Notifier.post(context, Notifier.notificationId(id), Notifier.reminder(context, id, item.task.taskTitle, "该处理这件事了"))
                        }
                        prefs.edit().putLong("lastFired", now).apply()
                        scheduler.reschedule(items, now)
                    }
                }
            } finally { pending.finish() }
        }
    }
    companion object {
        const val ACTION_FIRE = "ai.racore.biandan.REMINDER_FIRE"
        const val ACTION_DONE = "ai.racore.biandan.REMINDER_DONE"
        const val ACTION_ABANDON = "ai.racore.biandan.REMINDER_ABANDON"
        const val ACTION_SNOOZE = "ai.racore.biandan.REMINDER_SNOOZE"
        const val EXTRA_OCCURRENCE = "occurrence"
        private const val MISSED_WINDOW = 60 * 60_000L
        fun actionIntent(context: Context, action: String, occurrenceId: String): PendingIntent = PendingIntent.getBroadcast(
            context, Notifier.notificationId(occurrenceId) xor action.hashCode(),
            Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_OCCURRENCE, occurrenceId), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
