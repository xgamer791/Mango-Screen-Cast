package com.mangoscreencast.tv.ui.home

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

/**
 * The Calendar widget's events: read from Chris's calendars' iCal addresses (Google Calendar's "secret address in
 * iCal format", iCloud's public calendar link), each event with its start and end, whether it's all day, its title
 * and place. Repeating events are laid out over the days kept (RRULE: daily, weekly, monthly and yearly, with their
 * interval, count, end, days of the week (the 2nd Monday, the last Friday), days of the month and months),
 * skipping their exceptions (EXDATE) and the ones moved or cancelled on their own (RECURRENCE-ID).
 */
object Agenda {
    data class Event(val title: String, val start: Long, val end: Long, val allDay: Boolean, val place: String?)

    /** An address as it's asked for: webcal:// is https://. */
    fun address(link: String): String = link.trim().replaceFirst(Regex("^webcals?://", RegexOption.IGNORE_CASE), "https://")

    /** A line of the file: its name, its parameters (TZID, VALUE), its value. */
    private class Line(val name: String, val params: Map<String, String>, val value: String)

    private class Raw(val lines: List<Line>) {
        fun first(name: String) = lines.firstOrNull { it.name == name }
        fun all(name: String) = lines.filter { it.name == name }
    }

    /** The events of [ics] that overlap [from] to [until], in order, each repeat laid out; [zone] for floating times. */
    fun parse(ics: String, from: Long, until: Long, zone: TimeZone): List<Event> {
        val events = mutableListOf<Raw>()
        var current: MutableList<Line>? = null
        var depth = 0
        for (line in unfold(ics)) {
            val parsed = line(line) ?: continue
            when {
                parsed.name == "BEGIN" && parsed.value == "VEVENT" -> {
                    current = mutableListOf()
                    depth = 0
                }
                parsed.name == "BEGIN" && current != null -> depth++
                parsed.name == "END" && parsed.value == "VEVENT" -> {
                    current?.let { events += Raw(it) }
                    current = null
                }
                parsed.name == "END" && current != null -> depth--
                current != null && depth == 0 -> current += parsed
            }
        }
        // Occurrences moved or cancelled on their own, by the event they belong to.
        val moved = HashMap<String, MutableSet<Long>>()
        for (raw in events) {
            val id = raw.first("RECURRENCE-ID") ?: continue
            val uid = raw.first("UID")?.value ?: continue
            time(id, zone)?.let { moved.getOrPut(uid) { HashSet() } += it.first }
        }
        val out = mutableListOf<Event>()
        for (raw in events) {
            if (raw.first("STATUS")?.value.equals("CANCELLED", ignoreCase = true)) continue
            val startLine = raw.first("DTSTART") ?: continue
            val (start, allDay) = time(startLine, zone) ?: continue
            val end = raw.first("DTEND")?.let { time(it, zone)?.first }
                ?: raw.first("DURATION")?.let { start + duration(it.value) }
                ?: if (allDay) start + DAY_MS else start
            val length = (end - start).coerceAtLeast(0L)
            val title = text(raw.first("SUMMARY")?.value).ifEmpty { "Event" }
            val place = raw.first("LOCATION")?.value?.let(::text)?.takeIf { it.isNotBlank() }
            val rule = raw.first("RRULE")
            val starts = if (rule == null || raw.first("RECURRENCE-ID") != null) {
                listOf(start)
            } else {
                val skip = raw.all("EXDATE").flatMap { line -> line.value.split(',').mapNotNull { v -> time(Line("EXDATE", line.params, v), zone)?.first } }.toSet() +
                    raw.first("UID")?.value?.let { moved[it] }.orEmpty()
                repeats(rule.value, start, startLine.params["TZID"]?.let(TimeZone::getTimeZone) ?: zone, allDay, from, until)
                    .filter { it !in skip }
            }
            for (s in starts) {
                if (s < until && s + length > from) out += Event(title, s, s + length, allDay, place)
            }
        }
        return out.sortedWith(compareBy({ it.start }, { !it.allDay }, { it.title }))
    }

    /** The file's lines, each folded line joined back. */
    private fun unfold(ics: String): List<String> {
        val lines = mutableListOf<String>()
        for (raw in ics.split('\n')) {
            val line = raw.trimEnd('\r')
            if ((line.startsWith(" ") || line.startsWith("\t")) && lines.isNotEmpty()) lines[lines.size - 1] = lines.last() + line.substring(1)
            else lines += line
        }
        return lines
    }

    private fun line(text: String): Line? {
        var quoted = false
        var colon = -1
        for (i in text.indices) {
            when (text[i]) {
                '"' -> quoted = !quoted
                ':' -> if (!quoted) {
                    colon = i
                    break
                }
            }
        }
        if (colon <= 0) return null
        val head = text.substring(0, colon).split(';')
        val params = head.drop(1).mapNotNull { p ->
            val eq = p.indexOf('=')
            if (eq <= 0) null else p.substring(0, eq).uppercase() to p.substring(eq + 1).trim('"')
        }.toMap()
        return Line(head[0].uppercase(), params, text.substring(colon + 1))
    }

    /** iCal text: its escapes undone, its line breaks spaces. */
    private fun text(value: String?): String = value.orEmpty()
        .replace("\\n", " ").replace("\\N", " ").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\").trim()

    /** A date or time and whether it's a whole day: UTC with a Z, its TZID's zone, or [zone] when floating. */
    private fun time(line: Line, zone: TimeZone): Pair<Long, Boolean>? {
        val v = line.value.trim()
        val c = Calendar.getInstance()
        c.clear()
        return try {
            if (line.params["VALUE"] == "DATE" || v.length == 8) {
                c.timeZone = zone
                c.set(v.substring(0, 4).toInt(), v.substring(4, 6).toInt() - 1, v.substring(6, 8).toInt(), 0, 0, 0)
                c.timeInMillis to true
            } else {
                // A TZID Java doesn't know (Outlook's "Central Standard Time") comes back as GMT: the TV's zone instead.
                c.timeZone = if (v.endsWith("Z")) TimeZone.getTimeZone("UTC")
                else line.params["TZID"]?.let { id -> TimeZone.getTimeZone(id).takeUnless { it.id == "GMT" && id != "GMT" } } ?: zone
                c.set(v.substring(0, 4).toInt(), v.substring(4, 6).toInt() - 1, v.substring(6, 8).toInt(), v.substring(9, 11).toInt(), v.substring(11, 13).toInt(), v.substring(13, 15).toInt())
                c.timeInMillis to false
            }
        } catch (_: Exception) {
            null
        }
    }

    /** An iCal DURATION in ms (P1D, PT1H30M, P1W). */
    internal fun duration(value: String): Long {
        val m = Regex("([+-])?P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?").matchEntire(value.trim()) ?: return 0L
        fun g(i: Int) = m.groupValues[i].toLongOrNull() ?: 0L
        val ms = ((g(2) * 7 + g(3)) * 24 * 3600 + g(4) * 3600 + g(5) * 60 + g(6)) * 1000
        return if (m.groupValues[1] == "-") -ms else ms
    }

    /**
     * The starts of a repeating event from [start] until [until], in [zone] (so 9 AM stays 9 AM across daylight
     * saving): as many as its COUNT, none after its UNTIL.
     */
    internal fun repeats(rule: String, start: Long, zone: TimeZone, allDay: Boolean, from: Long, until: Long): List<Long> {
        val parts = rule.split(';').mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { p.substring(0, it).uppercase() to p.substring(it + 1) } }.toMap()
        val freq = parts["FREQ"] ?: return listOf(start)
        val interval = parts["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val count = parts["COUNT"]?.toIntOrNull()
        val last = parts["UNTIL"]?.let { time(Line("UNTIL", emptyMap(), it), zone)?.first?.let { t -> if (it.length == 8) t + DAY_MS - 1 else t } }
        val byDay = parts["BYDAY"]?.split(',')?.mapNotNull(::weekday).orEmpty()
        val byMonthDay = parts["BYMONTHDAY"]?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val byMonth = parts["BYMONTH"]?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val base = Calendar.getInstance(zone).apply { timeInMillis = start }
        val hour = base.get(Calendar.HOUR_OF_DAY)
        val minute = base.get(Calendar.MINUTE)
        val second = base.get(Calendar.SECOND)
        fun on(year: Int, month: Int, day: Int): Long = Calendar.getInstance(zone).apply {
            clear()
            set(year, month, day, if (allDay) 0 else hour, if (allDay) 0 else minute, if (allDay) 0 else second)
        }.timeInMillis

        val out = mutableListOf<Long>()
        var made = 0
        // Each period (a day, a week, a month, a year) from the start's, its starts in order.
        val period = Calendar.getInstance(zone).apply { timeInMillis = start }
        if (freq == "WEEKLY") {
            // From the Monday of the start's week (iCal's default week start).
            while (period.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) period.add(Calendar.DAY_OF_MONTH, -1)
        }
        if (freq == "MONTHLY" || freq == "YEARLY") period.set(Calendar.DAY_OF_MONTH, 1)
        if (freq == "YEARLY") period.set(Calendar.MONTH, Calendar.JANUARY)
        // An event without a count that began long ago (a daily one from years back) jumps to just before [from],
        // whole intervals at a time, each period taken at its shortest so it never jumps too far.
        if (count == null && from > start) {
            val shortest = when (freq) {
                "DAILY" -> DAY_MS
                "WEEKLY" -> 7 * DAY_MS
                "MONTHLY" -> 31 * DAY_MS
                else -> 366 * DAY_MS
            } * interval
            val jumps = ((from - period.timeInMillis) / shortest - 2).coerceAtLeast(0L).toInt()
            val field = when (freq) {
                "DAILY" -> Calendar.DAY_OF_MONTH
                "WEEKLY" -> Calendar.WEEK_OF_YEAR
                "MONTHLY" -> Calendar.MONTH
                else -> Calendar.YEAR
            }
            period.add(field, jumps * interval)
        }
        for (step in 0 until MAX_PERIODS) {
            val y = period.get(Calendar.YEAR)
            val mo = period.get(Calendar.MONTH)
            val d = period.get(Calendar.DAY_OF_MONTH)
            val candidates: List<Long> = when (freq) {
                "DAILY" -> listOf(on(y, mo, d))
                "WEEKLY" -> {
                    val days = byDay.map { it.second }.ifEmpty { listOf(base.get(Calendar.DAY_OF_WEEK)) }
                    (0 until 7).mapNotNull { i ->
                        val c = (period.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, i) }
                        if (c.get(Calendar.DAY_OF_WEEK) in days) on(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)) else null
                    }
                }
                "MONTHLY" -> monthDays(y, mo, byDay, byMonthDay, base.get(Calendar.DAY_OF_MONTH), zone).map { on(y, mo, it) }
                "YEARLY" -> {
                    val months = byMonth.map { it - 1 }.ifEmpty { listOf(base.get(Calendar.MONTH)) }
                    months.sorted().flatMap { m ->
                        val days = if (byDay.isEmpty() && byMonthDay.isEmpty()) listOf(base.get(Calendar.DAY_OF_MONTH)) else emptyList()
                        monthDays(y, m, byDay, byMonthDay, days.firstOrNull() ?: base.get(Calendar.DAY_OF_MONTH), zone).map { on(y, m, it) }
                    }
                }
                else -> return listOf(start)
            }.filter { it >= start }.sorted()
            for (s in candidates) {
                if (last != null && s > last) return out
                if (count != null && made >= count) return out
                if (s >= until) return out
                if (byMonth.isNotEmpty() && freq != "YEARLY") {
                    val m = Calendar.getInstance(zone).apply { timeInMillis = s }.get(Calendar.MONTH) + 1
                    if (m !in byMonth) continue
                }
                out += s
                made++
            }
            when (freq) {
                "DAILY" -> period.add(Calendar.DAY_OF_MONTH, interval)
                "WEEKLY" -> period.add(Calendar.WEEK_OF_YEAR, interval)
                "MONTHLY" -> period.add(Calendar.MONTH, interval)
                "YEARLY" -> period.add(Calendar.YEAR, interval)
            }
            if (period.timeInMillis >= until) return out
        }
        return out
    }

    /** The days of a month an event repeats on: by weekday (the 2nd Monday, the last Friday, every Tuesday), by day, or the start's day. */
    private fun monthDays(year: Int, month: Int, byDay: List<Pair<Int?, Int>>, byMonthDay: List<Int>, startDay: Int, zone: TimeZone): List<Int> {
        val c = Calendar.getInstance(zone).apply {
            clear()
            set(year, month, 1)
        }
        val length = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        val days = sortedSetOf<Int>()
        for ((nth, weekday) in byDay) {
            val matching = (1..length).filter { day -> (c.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, day) }.get(Calendar.DAY_OF_WEEK) == weekday }
            when {
                nth == null -> days += matching
                nth > 0 -> matching.getOrNull(nth - 1)?.let { days += it }
                else -> matching.getOrNull(matching.size + nth)?.let { days += it }
            }
        }
        for (d in byMonthDay) {
            val day = if (d > 0) d else length + d + 1
            if (day in 1..length) days += day
        }
        if (byDay.isEmpty() && byMonthDay.isEmpty() && startDay <= length) days += startDay
        return days.toList()
    }

    /** "MO" → (null, Monday); "2MO" → (2, Monday); "-1FR" → (-1, Friday). */
    private fun weekday(token: String): Pair<Int?, Int>? {
        val m = Regex("([+-]?\\d+)?(MO|TU|WE|TH|FR|SA|SU)").matchEntire(token.trim().uppercase()) ?: return null
        val day = when (m.groupValues[2]) {
            "MO" -> Calendar.MONDAY
            "TU" -> Calendar.TUESDAY
            "WE" -> Calendar.WEDNESDAY
            "TH" -> Calendar.THURSDAY
            "FR" -> Calendar.FRIDAY
            "SA" -> Calendar.SATURDAY
            else -> Calendar.SUNDAY
        }
        return m.groupValues[1].toIntOrNull() to day
    }

    // ---- Kept on the TV ----

    fun toJson(events: List<Event>): String = JSONArray(events.map { e ->
        JSONObject().put("title", e.title).put("start", e.start).put("end", e.end).put("allDay", e.allDay).put("place", e.place ?: JSONObject.NULL)
    }).toString()

    fun fromJson(json: String): List<Event> {
        val rows = JSONArray(json)
        return (0 until rows.length()).map { rows.getJSONObject(it) }.map { row ->
            Event(row.getString("title"), row.getLong("start"), row.getLong("end"), row.getBoolean("allDay"), row.optString("place").takeUnless { row.isNull("place") || it.isEmpty() })
        }
    }

    const val DAY_MS = 24 * 60 * 60_000L

    /** How many days, weeks, months or years a repeating event is followed for, at most. */
    private const val MAX_PERIODS = 4000
}
