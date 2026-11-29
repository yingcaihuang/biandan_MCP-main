package ai.racore.biandan.notify
import ai.racore.biandan.MainActivity
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
/** Channels and notification builders. Titles of todos are shown on the device only; nothing here logs content. */
object Notifier {
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_POMODORO = "pomodoro"
    const val ID_POMODORO = 7001
    const val ID_POMODORO_END = 7002
    const val ID_TEST = 7003
    private const val ICON = android.R.drawable.ic_popup_reminder
    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val m = context.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(CHANNEL_REMINDERS, "待办提醒", NotificationManager.IMPORTANCE_HIGH).apply { description = "到点提醒待办事项" })
        m.createNotificationChannel(NotificationChannel(CHANNEL_POMODORO, "番茄钟", NotificationManager.IMPORTANCE_LOW).apply { description = "专注倒计时与结束提醒" })
    }
    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    private fun open(context: Context) = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun notificationId(occurrenceId: String) = 10_000 + (occurrenceId.hashCode() and 0xFFFFF)
    fun post(context: Context, id: Int, n: android.app.Notification) {
        if (!canPost(context)) return
        try { NotificationManagerCompat.from(context).notify(id, n) } catch (_: SecurityException) { }
    }
    fun reminder(context: Context, occurrenceId: String, title: String, text: String): android.app.Notification {
        fun action(label: String, act: String) = NotificationCompat.Action.Builder(0, label, ReminderReceiver.actionIntent(context, act, occurrenceId)).build()
        return NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(ICON).setContentTitle(title).setContentText(text).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(open(context))
            .addAction(action("完成", ReminderReceiver.ACTION_DONE)).addAction(action("放弃", ReminderReceiver.ACTION_ABANDON)).addAction(action("稍后", ReminderReceiver.ACTION_SNOOZE))
            .build()
    }
    fun test(context: Context): android.app.Notification =
        NotificationCompat.Builder(context, CHANNEL_REMINDERS).setSmallIcon(ICON).setContentTitle("测试通知").setContentText("收到这条通知，说明提醒可以正常显示。")
            .setAutoCancel(true).setContentIntent(open(context)).setPriority(NotificationCompat.PRIORITY_HIGH).build()
    fun pomodoroEnded(context: Context, title: String): android.app.Notification =
        NotificationCompat.Builder(context, CHANNEL_POMODORO).setSmallIcon(ICON).setContentTitle("专注结束").setContentText(title)
            .setAutoCancel(true).setContentIntent(open(context)).setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_DEFAULT).build()
    fun pomodoroOngoing(context: Context, s: ai.racore.biandan.core.PomodoroSession, nowMillis: Long): android.app.Notification {
        val b = NotificationCompat.Builder(context, CHANNEL_POMODORO).setSmallIcon(ICON).setContentTitle(s.title).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(open(context)).setCategory(NotificationCompat.CATEGORY_PROGRESS)
        if (s.isPaused) b.setContentText("已暂停 ${ai.racore.biandan.core.PomodoroSession.clock(s.remaining(nowMillis))}").addAction(0, "继续", PomodoroService.actionIntent(context, PomodoroService.ACTION_TOGGLE))
        else b.setUsesChronometer(true).setChronometerCountDown(true).setWhen(nowMillis + (s.remaining(nowMillis) * 1000).toLong()).setShowWhen(true)
            .setContentText("专注中").addAction(0, "暂停", PomodoroService.actionIntent(context, PomodoroService.ACTION_TOGGLE))
        return b.addAction(0, "结束", PomodoroService.actionIntent(context, PomodoroService.ACTION_END)).build()
    }
}
