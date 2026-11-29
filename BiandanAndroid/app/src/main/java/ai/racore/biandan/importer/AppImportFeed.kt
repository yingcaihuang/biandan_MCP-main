package ai.racore.biandan.importer

import ai.racore.biandan.core.*
import ai.racore.biandan.data.ImportFailure
import ai.racore.biandan.data.ImportFeed
import ai.racore.biandan.data.SecretNames
import ai.racore.biandan.data.SecretStore
import ai.racore.biandan.network.CalDavClient
import ai.racore.biandan.network.CalDavException
import ai.racore.biandan.network.CalendarFetchException
import ai.racore.biandan.network.IcsSubscription
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Swift: AppModel+Import.performSourceSync. Network or provider reads on IO; every failure becomes an [ImportFailure] with a readable, secret-free text. */
class AppImportFeed(
    private val context: Context,
    private val secrets: SecretStore,
    private val subscription: IcsSubscription = IcsSubscription(),
    private val system: SystemCalendarReader = SystemCalendarReader(context),
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ImportFeed {
    override suspend fun fetch(source: ImportSource, today: LocalDate): List<ImportedEvent> = withContext(Dispatchers.IO) {
        try {
            when (source.kind) {
                ImportKind.URL -> {
                    val url = subscription.url(source.address) ?: throw ImportFailure("订阅地址不对，请粘贴 webcal:// 或 https:// 开头的地址")
                    IcsImport.parseAll(listOf(subscription.fetch(url)), today, zone())
                }
                ImportKind.CALDAV -> {
                    val password = secrets.get(SecretNames.caldavPassword(source.id)) ?: throw ImportFailure("本机找不到这个日历的密码，请移除后重新添加")
                    val calendar = CalDavClient.serverUrl(source.address) ?: throw ImportFailure(CalDavException.invalidAddress.message!!)
                    val texts = CalDavClient(source.username.orEmpty(), password).events(calendar, IcsImport.PAST_DAYS, IcsImport.FUTURE_DAYS)
                    IcsImport.parseAll(texts, today, zone())
                }
                ImportKind.SYSTEM -> SystemCalendarMapper.map(system.instances(source.address, today), today, zone())
                ImportKind.FILE -> emptyList()
            }
        } catch (e: CalendarFetchException) { throw ImportFailure(e.message ?: "读取失败")
        } catch (e: CalDavException) { throw ImportFailure(e.message ?: "读取失败") }
    }
}

/** Device calendars through CalendarContract (needs the READ_CALENDAR runtime permission). */
class SystemCalendarReader(private val context: Context) {
    val hasPermission: Boolean get() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(): List<SystemCalendarInfo> {
        if (!hasPermission) return emptyList()
        val out = ArrayList<SystemCalendarInfo>()
        val projection = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.CALENDAR_COLOR)
        try {
            context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, "${CalendarContract.Calendars.ACCOUNT_NAME}, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME}")?.use { c ->
                while (c.moveToNext()) out += SystemCalendarInfo(c.getLong(0).toString(), c.getString(1).orEmpty(), c.getString(2).orEmpty(), if (c.isNull(3)) null else c.getInt(3))
            }
        } catch (e: SecurityException) { return emptyList() }
        return out
    }

    /** Occurrences of one calendar inside the import window, repeats already expanded by the provider. */
    fun instances(calendarId: String, today: LocalDate): List<SystemInstance> {
        if (!hasPermission) throw ImportFailure("没有日历访问权限，请在系统设置里允许「便单」读取日历")
        val zone = ZoneId.systemDefault()
        fun millis(d: LocalDate) = java.time.LocalDate.of(d.year, d.month, d.day).atStartOfDay(zone).toInstant().toEpochMilli()
        val from = millis(today.plusDays(-IcsImport.PAST_DAYS)); val to = millis(today.plusDays(IcsImport.FUTURE_DAYS + 1))
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.DESCRIPTION, CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.STATUS,
        )
        val rows = ArrayList<SystemInstance>()
        try {
            val cursor = context.contentResolver.query(uri, projection, "${CalendarContract.Instances.CALENDAR_ID} = ?", arrayOf(calendarId), "${CalendarContract.Instances.BEGIN} ASC")
                ?: throw ImportFailure("这个日历已经不存在了，可以移除后重新添加")
            cursor.use { c ->
                while (c.moveToNext() && rows.size < SystemCalendarMapper.LIMIT * 2) {
                    rows += SystemInstance(
                        c.getLong(0).toString(), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getString(3).orEmpty(),
                        c.getLong(4), c.getLong(5), c.getInt(6) == 1, c.getInt(7) == CalendarContract.Events.STATUS_CANCELED,
                    )
                }
            }
        } catch (e: SecurityException) { throw ImportFailure("没有日历访问权限，请在系统设置里允许「便单」读取日历") }
        return rows
    }
}
