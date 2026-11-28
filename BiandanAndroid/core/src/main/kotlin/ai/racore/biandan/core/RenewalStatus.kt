package ai.racore.biandan.core

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Base64

/**
 * Swift: Auth/RenewalStatus.swift (data part). Times are epoch milliseconds. Carries no token content.
 * The refresh token is opaque, so its end of life is estimated at 180 days; a device grant that is a JWT gives an exact `exp`.
 */
data class RenewalStatus(
    val nextRenewalAt: Long? = null,
    val accessExpiresAt: Long? = null,
    val refreshIssuedAt: Long? = null,
    val deviceGrantExpiry: Long? = null,
) {
    enum class Limit { REFRESH_ESTIMATE, DEVICE_GRANT }

    class ReloginLimit(val at: Long, val limit: Limit)

    val refreshEstimatedExpiry: Long? get() = refreshIssuedAt?.plus(REFRESH_LIFETIME_DAYS * 86_400_000L)

    /** The earlier of the refresh estimate and the device grant expiry. */
    val reloginLimit: ReloginLimit?
        get() {
            val refresh = refreshEstimatedExpiry
            val device = deviceGrantExpiry
            return when {
                refresh != null && device != null ->
                    if (device < refresh) ReloginLimit(device, Limit.DEVICE_GRANT) else ReloginLimit(refresh, Limit.REFRESH_ESTIMATE)
                refresh != null -> ReloginLimit(refresh, Limit.REFRESH_ESTIMATE)
                device != null -> ReloginLimit(device, Limit.DEVICE_GRANT)
                else -> null
            }
        }

    val reloginBy: Long? get() = reloginLimit?.at

    /** Calendar days left (0 = expires today, negative = expired). */
    fun daysUntilRelogin(now: Long, zone: ZoneId = ZoneId.systemDefault()): Int? {
        val at = reloginBy ?: return null
        val from: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val to: LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        return ChronoUnit.DAYS.between(from, to).toInt()
    }

    companion object {
        const val REFRESH_LIFETIME_DAYS = 180

        /** `exp` of a JWT payload in epoch ms; signature is not checked, display only. Null when not a JWT. */
        fun jwtExpiry(token: String?): Long? {
            if (token == null) return null
            val parts = token.split('.')
            if (parts.size != 3) return null
            val claims = try {
                Jsons.parseObject(String(Base64.getUrlDecoder().decode(parts[1].trimEnd('=')), Charsets.UTF_8))
            } catch (e: IllegalArgumentException) { null } ?: return null
            val exp = (claims["exp"] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull ?: return null
            return if (exp > 0) (exp * 1000).toLong() else null
        }
    }
}

/** Colour class for renewal text: the UI maps it to its palette (Swift RenewalText.tint / cardStatus). */
enum class RenewalSeverity { OK, WARNING, EXPIRED }

/** Swift: Auth/RenewalStatus.swift RenewalText. Display strings only; times are epoch ms and formatted in [zone]. */
object RenewalText {
    /** Warn when this many days or fewer remain. */
    const val WARN_DAYS = 14
    private fun clock(ms: Long, zone: ZoneId) = java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(ms).atZone(zone))
    fun day(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().let { "${it.year}/${it.monthValue}/${it.dayOfMonth}" }

    private fun minutesLeft(status: RenewalStatus?, now: Long): Int? {
        val at = status?.nextRenewalAt ?: return null
        val millis = at - now
        if (millis <= 0) return null
        return Math.ceil(millis / 60_000.0).toInt()
    }
    private fun duration(minutes: Int): String {
        if (minutes < 60) return "$minutes 分钟"
        val hours = minutes / 60
        val rest = minutes % 60
        return if (rest == 0) "$hours 小时" else "$hours 小时 $rest 分"
    }

    /** 「约 52 分钟后（23:38）」; before the first token fetch or once past, renewal happens on the next cloud access. */
    fun nextRenewal(status: RenewalStatus?, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val minutes = minutesLeft(status, now)
        val at = status?.nextRenewalAt
        if (minutes == null || at == null) return "下次访问云端时续期"
        return "约 ${duration(minutes)}后（${clock(at, zone)}）"
    }
    fun nextRenewalShort(status: RenewalStatus?, now: Long): String =
        minutesLeft(status, now)?.let { "${duration(it)}后" } ?: "访问云端时"
    fun nextRenewalNote(status: RenewalStatus?, zone: ZoneId = ZoneId.systemDefault()): String =
        status?.nextRenewalAt?.let { "${clock(it, zone)} 前用刷新令牌自动换新" } ?: "启动后首次访问云端时用刷新令牌换新"
    fun reloginValue(days: Int?): String = when {
        days == null -> "通常 180 天"
        days > 0 -> "$days 天后"
        days == 0 -> "今天"
        else -> "已到期"
    }
    fun reloginNote(status: RenewalStatus?, zone: ZoneId = ZoneId.systemDefault()): String {
        val limit = status?.reloginLimit ?: return "改密码或撤销授权会提前失效"
        return when (limit.limit) {
            RenewalStatus.Limit.REFRESH_ESTIMATE -> "约 ${day(limit.at, zone)} · 按 180 天估算，改密码会提前失效"
            RenewalStatus.Limit.DEVICE_GRANT -> "${day(limit.at, zone)} · 设备凭据到期"
        }
    }
    /** Account panel line: 「剩 179 天 · 约 2027/5/19」. */
    fun reloginLine(status: RenewalStatus?, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val limit = status?.reloginLimit
        val days = status?.daysUntilRelogin(now, zone)
        if (limit == null || days == null) return "通常 180 天后"
        if (days <= 0) return "需要重新登录"
        val prefix = if (limit.limit == RenewalStatus.Limit.REFRESH_ESTIMATE) "约 " else ""
        return "剩 $days 天 · $prefix${day(limit.at, zone)}"
    }
    /** null = normal, no special colour. */
    fun tint(days: Int?): RenewalSeverity? = when {
        days == null -> null
        days <= 0 -> RenewalSeverity.EXPIRED
        days <= WARN_DAYS -> RenewalSeverity.WARNING
        else -> null
    }
    /** Drawer account card: text and dot severity. */
    fun cardStatus(days: Int?): Pair<String, RenewalSeverity> = when {
        days == null -> "华为账号 · 自动续期" to RenewalSeverity.OK
        days <= 0 -> "需要重新登录" to RenewalSeverity.EXPIRED
        days <= WARN_DAYS -> "剩 $days 天需重新登录" to RenewalSeverity.WARNING
        else -> "自动续期 · 剩 $days 天" to RenewalSeverity.OK
    }
}
