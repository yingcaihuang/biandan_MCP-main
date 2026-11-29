package ai.racore.biandan.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Swift: Import/ICSParser.swift (RFC 5545 subset: unfold, properties, date-times with zones, durations, RRULE, VEVENT). */
data class IcsProperty(val name: String, val params: Map<String, String>, val value: String)

object IcsText {
    /** Normalizes newlines and joins continuation lines (starting with a space or tab) to the previous line. */
    fun unfold(text: String): List<String> {
        val lines = ArrayList<String>()
        for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if (raw.isNotEmpty() && (raw[0] == ' ' || raw[0] == '\t') && lines.isNotEmpty()) lines[lines.size - 1] = lines.last() + raw.substring(1)
            else lines += raw
        }
        return lines.filter { it.isNotBlank() }
    }

    /** "NAME;PARAM=V;PARAM="A:B":VALUE"; colons and semicolons inside quotes are not separators. */
    fun property(line: String): IcsProperty? {
        var inQuotes = false
        var colon = -1
        for ((i, c) in line.withIndex()) {
            if (c == '"') inQuotes = !inQuotes else if (c == ':' && !inQuotes) { colon = i; break }
        }
        if (colon < 0) return null
        val parts = split(line.substring(0, colon), ';')
        var name = parts.first().trim()
        if (name.isEmpty()) return null
        name.lastIndexOf('.').let { if (it >= 0) name = name.substring(it + 1) }
        val params = HashMap<String, String>()
        for (part in parts.drop(1)) {
            val eq = part.indexOf('=')
            if (eq < 0) continue
            var text = part.substring(eq + 1)
            if (text.length >= 2 && text.startsWith("\"") && text.endsWith("\"")) text = text.substring(1, text.length - 1)
            params[part.substring(0, eq).trim().uppercase()] = text
        }
        return IcsProperty(name.uppercase(), params, line.substring(colon + 1))
    }

    fun split(text: String, separator: Char): List<String> {
        val parts = ArrayList<String>()
        val current = StringBuilder()
        var inQuotes = false
        for (c in text) {
            if (c == '"') inQuotes = !inQuotes
            if (c == separator && !inQuotes) { parts += current.toString(); current.setLength(0) } else current.append(c)
        }
        parts += current.toString()
        return parts
    }

    /** \n becomes a newline; \, \; \\ become the plain character. */
    fun unescape(text: String): String {
        val out = StringBuilder()
        var escaping = false
        for (c in text) {
            if (escaping) { out.append(if (c == 'n' || c == 'N') '\n' else c); escaping = false }
            else if (c == '\\') escaping = true
            else out.append(c)
        }
        return out.toString()
    }
}

/** A point in time converted to the device zone. [time] null means all-day (date only); [instant] is epoch millis for timed events. */
data class IcsMoment(val date: LocalDate, val time: LocalTime?, val instant: Long?)

object IcsDate {
    /** Outlook / Exchange Windows zone names. */
    val windowsZones = mapOf(
        "China Standard Time" to "Asia/Shanghai", "Taipei Standard Time" to "Asia/Taipei", "Tokyo Standard Time" to "Asia/Tokyo",
        "Korea Standard Time" to "Asia/Seoul", "Singapore Standard Time" to "Asia/Singapore", "India Standard Time" to "Asia/Kolkata",
        "UTC" to "UTC", "GMT Standard Time" to "Europe/London", "W. Europe Standard Time" to "Europe/Berlin",
        "Romance Standard Time" to "Europe/Paris", "Pacific Standard Time" to "America/Los_Angeles",
        "Mountain Standard Time" to "America/Denver", "Central Standard Time" to "America/Chicago",
        "Eastern Standard Time" to "America/New_York", "AUS Eastern Standard Time" to "Australia/Sydney",
    )

    private fun zone(id: String): ZoneId? = try { ZoneId.of(id) } catch (e: Exception) { null }

    fun timeZone(identifier: String?): ZoneId? {
        val id = identifier?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        zone(id)?.let { return it }
        windowsZones[id]?.let { m -> zone(m)?.let { return it } }
        // "/mozilla.org/20050126_1/Asia/Shanghai": look for a valid zone name from the end.
        val parts = id.split('/').filter { it.isNotEmpty() }
        for (count in minOf(3, parts.size) downTo 1) zone(parts.takeLast(count).joinToString("/"))?.let { return it }
        return null
    }

    private fun localDate(digits: String): LocalDate? {
        if (digits.length < 8) return null
        return LocalDate.of(digits.substring(0, 4).toIntOrNull() ?: return null, digits.substring(4, 6).toIntOrNull() ?: return null, digits.substring(6, 8).toIntOrNull() ?: return null)
    }

    /** DTSTART / DTEND / RECURRENCE-ID / EXDATE / UNTIL value. "Z" is UTC, TZID uses that zone, otherwise floating time in [device]. */
    fun parse(raw: String, params: Map<String, String>, device: ZoneId): IcsMoment? {
        val value = raw.trim()
        val t = value.indexOfFirst { it == 'T' || it == 't' }
        if (params["VALUE"]?.uppercase() == "DATE" || t < 0) return localDate(value.filter(Char::isDigit))?.let { IcsMoment(it, null, null) }
        val day = localDate(value.substring(0, t).filter(Char::isDigit)) ?: return null
        val time = value.substring(t + 1).filter(Char::isDigit)
        if (time.length < 4) return null
        val hour = time.substring(0, 2).toInt()
        val minute = time.substring(2, 4).toInt()
        val second = if (time.length >= 6) minOf(time.substring(4, 6).toInt(), 59) else 0
        val zone = if (value.endsWith("Z") || value.endsWith("z")) ZoneOffset.UTC else timeZone(params["TZID"]) ?: device
        val local = try { java.time.LocalDateTime.of(day.year, day.month, day.day, hour, minute, second) } catch (e: Exception) { return null }
        return moment(local.atZone(zone).toInstant().toEpochMilli(), device)
    }

    fun moment(epochMillis: Long, device: ZoneId): IcsMoment? {
        val local = Instant.ofEpochMilli(epochMillis).atZone(device)
        val date = LocalDate.of(local.year, local.monthValue, local.dayOfMonth) ?: return null
        val time = LocalTime.of(local.hour, local.minute, minOf(local.second, 59)) ?: return null
        return IcsMoment(date, time, epochMillis)
    }

    /** "PT1H30M", "P1D", "P1W", "-PT15M" to seconds. */
    fun duration(raw: String): Double? {
        var text = raw.trim().uppercase()
        var sign = 1.0
        if (text.startsWith("-")) { sign = -1.0; text = text.drop(1) } else if (text.startsWith("+")) text = text.drop(1)
        if (!text.startsWith("P")) return null
        text = text.drop(1)
        var total = 0.0
        var number = ""
        var inTime = false
        var found = false
        for (c in text) {
            if (c == 'T') { inTime = true; continue }
            if (c.isDigit()) { number += c; continue }
            val v = number.toDoubleOrNull() ?: return null
            number = ""
            found = true
            when (c) {
                'W' -> total += v * 7 * 86_400
                'D' -> total += v * 86_400
                'H' -> total += v * 3_600
                'M' -> total += if (inTime) v * 60 else v * 30 * 86_400
                'S' -> total += v
                else -> return null
            }
        }
        return if (found) sign * total else null
    }
}

/** BYDAY item: weekday 0 = Sunday … 6 = Saturday; ordinal 0 = every, 2 = second, -1 = last. */
data class IcsWeekday(val ordinal: Int, val weekday: Int)

class IcsRule private constructor(val freq: String, val raw: String) {
    var interval = 1; private set
    var count: Int? = null; private set
    var until: LocalDate? = null; private set
    var byDay: List<IcsWeekday> = emptyList(); private set
    var byMonthDay: List<Int> = emptyList(); private set
    var byMonth: List<Int> = emptyList(); private set
    /** BYSETPOS, BYWEEKNO, BYYEARDAY, BYHOUR… or a frequency finer than daily. */
    var unsupported = false; private set

    companion object {
        val frequencies = setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")
        private val weekdays = mapOf("SU" to 0, "MO" to 1, "TU" to 2, "WE" to 3, "TH" to 4, "FR" to 5, "SA" to 6)

        fun parse(text: String, device: ZoneId): IcsRule? {
            var freq: String? = null
            val pending = ArrayList<Pair<String, String>>()
            for (part in text.split(';')) {
                val eq = part.indexOf('=')
                if (eq < 0) continue
                pending += part.substring(0, eq).trim().uppercase() to part.substring(eq + 1).trim()
            }
            freq = pending.firstOrNull { it.first == "FREQ" }?.second?.uppercase() ?: return null
            val rule = IcsRule(freq, text)
            for ((key, value) in pending) when (key) {
                "FREQ", "WKST" -> {}
                "INTERVAL" -> rule.interval = maxOf(value.toIntOrNull() ?: 1, 1)
                "COUNT" -> rule.count = value.toIntOrNull()
                "UNTIL" -> rule.until = IcsDate.parse(value, emptyMap(), device)?.date
                "BYDAY" -> rule.byDay = value.split(',').mapNotNull(::weekday)
                "BYMONTHDAY" -> rule.byMonthDay = value.split(',').mapNotNull { it.trim().toIntOrNull() }
                "BYMONTH" -> rule.byMonth = value.split(',').mapNotNull { it.trim().toIntOrNull() }
                else -> rule.unsupported = true
            }
            if (freq !in frequencies) rule.unsupported = true
            return rule
        }

        /** "MO", "1MO", "-1FR", "+2TU". */
        fun weekday(token: String): IcsWeekday? {
            val text = token.trim().uppercase()
            if (text.length < 2) return null
            val day = weekdays[text.takeLast(2)] ?: return null
            val prefix = text.dropLast(2)
            return IcsWeekday(if (prefix.isEmpty()) 0 else prefix.toIntOrNull() ?: 0, day)
        }
    }
}

class IcsRawEvent {
    var uid = ""
    var summary = ""
    var notes = ""
    var location = ""
    var latitude: Double? = null
    var longitude: Double? = null
    var start: IcsMoment? = null
    var end: IcsMoment? = null
    var duration: Double? = null
    var rule: IcsRule? = null
    val exdates = ArrayList<LocalDate>()
    /** For an edited single occurrence: the original date of that occurrence. */
    var recurrenceId: LocalDate? = null
    var status = ""
    var url = ""
}

class IcsCalendar(val name: String?, val events: List<IcsRawEvent>) {
    companion object {
        fun parse(text: String, device: ZoneId = ZoneId.systemDefault()): IcsCalendar {
            var name: String? = null
            val events = ArrayList<IcsRawEvent>()
            var current: IcsRawEvent? = null
            // Depth of nested sub-components (VALARM…) inside an event; their properties are not the event's.
            var depth = 0
            for (line in IcsText.unfold(text)) {
                val p = IcsText.property(line) ?: continue
                val kind = p.value.trim().uppercase()
                if (p.name == "BEGIN") {
                    if (current == null) { if (kind == "VEVENT") current = IcsRawEvent() } else depth++
                    continue
                }
                if (p.name == "END") {
                    val event = current ?: continue
                    if (depth > 0) depth-- else if (kind == "VEVENT") { events += event; current = null }
                    continue
                }
                val event = current
                if (event == null) {
                    if (p.name == "X-WR-CALNAME") name = IcsText.unescape(p.value).trim()
                    continue
                }
                if (depth == 0) apply(p, event, device)
            }
            return IcsCalendar(name?.takeIf { it.isNotEmpty() }, events)
        }

        private fun apply(p: IcsProperty, e: IcsRawEvent, device: ZoneId) {
            fun text() = IcsText.unescape(p.value).trim()
            when (p.name) {
                "UID" -> e.uid = p.value.trim()
                "SUMMARY" -> e.summary = text()
                "DESCRIPTION" -> e.notes = text()
                "LOCATION" -> e.location = text()
                "URL" -> e.url = p.value.trim()
                "STATUS" -> e.status = p.value.trim().uppercase()
                "GEO" -> {
                    val parts = p.value.split(';', ',').mapNotNull { it.trim().toDoubleOrNull() }
                    if (parts.size == 2 && parts[0] in -90.0..90.0 && parts[1] in -180.0..180.0) { e.latitude = parts[0]; e.longitude = parts[1] }
                }
                "DTSTART" -> e.start = IcsDate.parse(p.value, p.params, device)
                "DTEND" -> e.end = IcsDate.parse(p.value, p.params, device)
                "DURATION" -> e.duration = IcsDate.duration(p.value)
                "RRULE" -> e.rule = IcsRule.parse(p.value, device)
                "RECURRENCE-ID" -> e.recurrenceId = IcsDate.parse(p.value, p.params, device)?.date
                "EXDATE" -> for (v in p.value.split(',')) IcsDate.parse(v, p.params, device)?.let { e.exdates += it.date }
            }
        }
    }
}
