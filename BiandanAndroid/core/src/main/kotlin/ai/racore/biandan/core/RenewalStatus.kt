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
