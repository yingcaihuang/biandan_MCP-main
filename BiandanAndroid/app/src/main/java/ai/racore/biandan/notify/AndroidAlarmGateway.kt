package ai.racore.biandan.notify
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
class AndroidAlarmGateway(private val context: Context) : AlarmGateway {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    override fun canScheduleExact() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
    private fun intent(slot: Int, extra: String?, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(context, slot, Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE).putExtra(ReminderReceiver.EXTRA_OCCURRENCE, extra), flags or PendingIntent.FLAG_IMMUTABLE)
    override fun set(slot: Int, atMillis: Long, exact: Boolean, extra: String?) {
        val pi = intent(slot, extra, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        try {
            if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        } catch (_: SecurityException) { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi) }
    }
    override fun cancel(slot: Int) { intent(slot, null, PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() } }
}
