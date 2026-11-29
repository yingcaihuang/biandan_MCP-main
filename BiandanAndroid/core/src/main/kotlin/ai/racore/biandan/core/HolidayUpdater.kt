package ai.racore.biandan.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** One fetched year converted to flip days, as cached on disk (Swift HolidayUpdater.CachedYear). */
data class CachedHolidayYear(val year: Int, val days: List<String>, val papers: List<String>, val fetchedAtMillis: Long) {
    val dates: Set<LocalDate> get() = days.mapNotNull { LocalDate.parse(it) }.toSet()
}

class HolidayParseException(message: String) : Exception(message)

/** Where year data comes from. Returns null when the year is not published yet (HTTP 404). Implemented over HTTP in :network. */
interface HolidaySource {
    /** Raw holiday-cn JSON bytes for [year], or null if not published. May throw on transport errors. */
    fun fetch(year: Int): String?
}

sealed class HolidayOutcome {
    data class UpToDate(val lastYear: Int) : HolidayOutcome()
    data class Updated(val lastYear: Int, val added: List<Int>) : HolidayOutcome()
    data class NotPublished(val year: Int) : HolidayOutcome()
    data class Failed(val message: String) : HolidayOutcome()
}

/** Swift: Sync/HolidayUpdater.swift, minus I/O. Parse + merge are pure; HTTP and file cache are injected. */
object HolidayUpdater {
    const val SOURCE_PATTERN = "https://raw.githubusercontent.com/NateScarlet/holiday-cn/master/%d.json"
    /** Responses larger than this are rejected. */
    const val MAX_BYTES = 262_144

    fun sourceUrl(year: Int): String = SOURCE_PATTERN.format(year)

    /** Parses a holiday-cn year JSON into flip days. Only gov.cn paper links are kept. */
    fun parse(json: String, year: Int, nowMillis: Long): CachedHolidayYear {
        if (json.length > MAX_BYTES) throw HolidayParseException("调休数据过大")
        val root = try { Json.parseToJsonElement(json) as? JsonObject } catch (e: Exception) { null }
            ?: throw HolidayParseException("调休数据格式不对")
        if ((root["year"] as? JsonPrimitive)?.intOrNull != year) throw HolidayParseException("调休数据年份不符")
        val items = (root["days"] as? JsonArray)?.takeIf { it.isNotEmpty() } ?: throw HolidayParseException("$year 年调休数据为空")
        val entries = items.map { item ->
            val o = item as? JsonObject
            val date = LocalDate.parse((o?.get("date") as? JsonPrimitive)?.takeIf { it.isString }?.content)?.takeIf { it.year == year }
            val off = (o?.get("isOffDay") as? JsonPrimitive)?.booleanOrNull
            if (date == null || off == null) throw HolidayParseException("$year 年调休数据里有无效日期")
            date to off
        }
        val flips = ChinaMakeup.flipDays(year, entries)
        val papers = (root["papers"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
            ?.filter { it.startsWith("https://www.gov.cn/") } ?: emptyList()
        return CachedHolidayYear(year, flips.map { it.iso }.sorted(), papers, nowMillis)
    }

    /** Installs cached years and returns the covered last year. Startup path: no network. */
    fun install(cached: List<CachedHolidayYear>): Int = ChinaMakeup.install(cached.associate { it.year to it.dates })

    /**
     * Fills years after the built-in range up to [currentYear] + 1. A 404 ([HolidaySource.fetch] returning null) stops
     * the loop without counting as failure. [save] persists each fetched year.
     */
    fun checkForUpdates(source: HolidaySource, currentYear: Int, nowMillis: Long, save: (CachedHolidayYear) -> Unit = {}): HolidayOutcome {
        val target = currentYear + 1
        val added = ArrayList<Int>()
        while (ChinaMakeup.lastYear < target) {
            val year = ChinaMakeup.lastYear + 1
            try {
                val body = source.fetch(year)
                    ?: return if (added.isEmpty()) HolidayOutcome.NotPublished(year) else HolidayOutcome.Updated(ChinaMakeup.lastYear, added)
                val cached = parse(body, year, nowMillis)
                save(cached)
                ChinaMakeup.install(mapOf(year to cached.dates))
                added += year
            } catch (e: HolidayParseException) {
                return HolidayOutcome.Failed(e.message ?: "调休数据错误")
            } catch (e: Exception) {
                return HolidayOutcome.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
        return if (added.isEmpty()) HolidayOutcome.UpToDate(ChinaMakeup.lastYear) else HolidayOutcome.Updated(ChinaMakeup.lastYear, added)
    }
}
