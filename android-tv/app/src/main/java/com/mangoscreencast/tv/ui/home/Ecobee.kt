package com.mangoscreencast.tv.ui.home

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Chris's ecobee, from ecobee's own API (api.ecobee.com/1/thermostat, what the ecobee app and website use), signed
 * in as he is on ecobee.com (EcobeeAuth): the thermostat's temperature inside and how humid it is, what it's set to
 * and doing, its comfort setting and the next one in its schedule, a hold and how long it lasts, its sensors' rooms,
 * and the temperature outside. ecobee gives temperatures in tenths of a degree Fahrenheit; they're shown whole.
 * And the changes the ecobee page makes: a temperature held, a comfort setting held, the mode, the schedule resumed.
 */
object Ecobee {
    const val API = "https://api.ecobee.com/1/thermostat"

    /** Everything the widget and page show, for every thermostat on the account (the first is shown). */
    private const val SELECTION = """{"selection":{"selectionType":"registered","selectionMatch":"",""" +
        """"includeRuntime":true,"includeSettings":true,"includeEquipmentStatus":true,"includeSensors":true,""" +
        """"includeProgram":true,"includeEvents":true,"includeWeather":true}}"""

    fun readUrl(): String = "$API?json=" + URLEncoder.encode(SELECTION, "UTF-8")

    const val WRITE_URL = "$API?format=json"

    /** The thermostat's mode, as ecobee names it and as it's shown. */
    enum class Mode(val api: String, val words: String) {
        HEAT("heat", "Heat"),
        COOL("cool", "Cool"),
        AUTO("auto", "Auto"),
        AUX("auxHeatOnly", "Aux Heat"),
        OFF("off", "Off");

        val heats: Boolean get() = this == HEAT || this == AUTO || this == AUX
        val cools: Boolean get() = this == COOL || this == AUTO

        companion object {
            fun of(api: String?) = entries.firstOrNull { it.api == api } ?: AUTO
        }
    }

    /** What the system is doing this moment (ecobee's equipmentStatus). */
    enum class Running { HEATING, COOLING, FAN, IDLE }

    /** A room's sensor (the thermostat's own first): its temperature, and whether someone's there. */
    data class Sensor(val name: String, val temperature: Int?, val occupied: Boolean?)

    /** A comfort setting (Home, Away, Sleep, and any Chris made): ecobee's ref for it and its name. */
    data class Comfort(val ref: String, val name: String)

    data class Thermostat(
        val id: String,
        val name: String,
        val connected: Boolean,
        /** Inside, whole °F, and in tenths. */
        val temperature: Int,
        val tenths: Int,
        val humidity: Int?,
        /** What it's set to: heat to and cool to, whole °F. */
        val heat: Int,
        val cool: Int,
        val mode: Mode,
        val running: Running,
        /** How far each may be set, and how far apart they must stay in Auto. */
        val heatLow: Int,
        val heatHigh: Int,
        val coolLow: Int,
        val coolHigh: Int,
        val gap: Int,
        /** How long a change is held, ecobee's setting (nextPeriod, indefinite, useEndTime2hour, …). */
        val holdAction: String,
        /** The comfort setting now (held or scheduled), and every one there is. */
        val comfort: Comfort?,
        val comforts: List<Comfort>,
        /** A hold or event running: what it says ("Hold", "Away", "Vacation"), and until when ("6:00 AM"), if it ends. */
        val hold: String?,
        val holdUntil: String?,
        /** The schedule's next comfort setting and when it starts ("10:00 PM"). */
        val next: Comfort?,
        val nextAt: String?,
        val outside: Int?,
        val outsideWords: String?,
        val sensors: List<Sensor>,
    ) {
        /** What it's doing, in words: "Heating to 70°", "Cooling to 76°", "Auto 70–76°", "Off". */
        val doing: String
            get() = when {
                !connected -> "Offline"
                running == Running.HEATING -> "Heating to $heat°"
                running == Running.COOLING -> "Cooling to $cool°"
                mode == Mode.OFF -> "Off"
                running == Running.FAN -> "Fan on"
                else -> "${mode.words} ${setTo()}"
            }

        /** What it's set to in its mode: "70°", "76°", "70–76°", or nothing when it's off. */
        fun setTo(): String = when {
            mode == Mode.OFF -> ""
            mode == Mode.AUTO -> "$heat–$cool°"
            mode.cools -> "$cool°"
            else -> "$heat°"
        }

        /** The comfort setting and hold, in words: "Home", "Hold until 6:00 AM", "Away until 6:00 AM", "Vacation". */
        val comfortWords: String?
            get() {
                val what = hold ?: comfort?.name ?: return null
                return if (holdUntil != null) "$what until $holdUntil" else what
            }
    }

    /** The first thermostat in ecobee's answer; null if the answer has none. */
    fun parse(json: String): Thermostat? {
        val root = JSONObject(json)
        val status = root.optJSONObject("status")
        if (status != null && status.optInt("code", 0) != 0) throw IllegalStateException(status.optString("message"))
        val list = root.optJSONArray("thermostatList") ?: return null
        if (list.length() == 0) return null
        return thermostat(list.getJSONObject(0))
    }

    private fun thermostat(t: JSONObject): Thermostat {
        val runtime = t.getJSONObject("runtime")
        val settings = t.optJSONObject("settings") ?: JSONObject()
        val program = t.optJSONObject("program")
        val comforts = program?.optJSONArray("climates")?.let { climates ->
            (0 until climates.length()).map { climates.getJSONObject(it) }.map { Comfort(it.getString("climateRef"), it.optString("name")) }
        }.orEmpty()
        fun comfort(ref: String?) = ref?.takeIf { it.isNotEmpty() }?.let { r -> comforts.firstOrNull { it.ref == r } ?: Comfort(r, r.replaceFirstChar { it.uppercase() }) }
        val now = runCatching { local().parse(t.getString("thermostatTime")) }.getOrNull()
        val event = t.optJSONArray("events")?.let { events ->
            (0 until events.length()).map { events.getJSONObject(it) }.firstOrNull { it.optBoolean("running") }
        }
        val held = event?.optString("holdClimateRef")?.let(::comfort)
        val (hold, until) = event?.let { holdWords(it, held, now) } ?: (null to null)
        val scheduled = comfort(program?.optString("currentClimateRef"))
        val (next, nextAt) = program?.optJSONArray("schedule")?.let { nextInSchedule(it, now, ::comfort) } ?: (null to null)
        val forecast = t.optJSONObject("weather")?.optJSONArray("forecasts")?.optJSONObject(0)
        val tenths = runtime.getInt("actualTemperature")
        return Thermostat(
            id = t.getString("identifier"),
            name = t.optString("name").ifEmpty { "ecobee" },
            connected = runtime.optBoolean("connected", true),
            temperature = degrees(tenths),
            tenths = tenths,
            humidity = runtime.optInt("actualHumidity", -1).takeIf { it in 0..100 },
            heat = degrees(runtime.getInt("desiredHeat")),
            cool = degrees(runtime.getInt("desiredCool")),
            mode = Mode.of(settings.optString("hvacMode")),
            running = running(t.optString("equipmentStatus")),
            heatLow = degrees(settings.optInt("heatRangeLow", 450)),
            heatHigh = degrees(settings.optInt("heatRangeHigh", 790)),
            coolLow = degrees(settings.optInt("coolRangeLow", 650)),
            coolHigh = degrees(settings.optInt("coolRangeHigh", 920)),
            gap = degrees(settings.optInt("heatCoolMinDelta", 50)).coerceAtLeast(1),
            holdAction = settings.optString("holdAction").ifEmpty { "nextPeriod" },
            comfort = held ?: scheduled,
            comforts = comforts,
            hold = hold,
            holdUntil = until,
            next = next,
            nextAt = nextAt,
            outside = forecast?.optInt("temperature", NO_VALUE)?.takeIf { it != NO_VALUE && it > -5000 }?.let(::degrees),
            outsideWords = forecast?.optString("condition")?.takeIf { it.isNotBlank() }?.let(::conditionWords),
            sensors = sensors(t.optJSONArray("remoteSensors")),
        )
    }

    /** Tenths of a degree, rounded to a whole one. */
    fun degrees(tenths: Int): Int = (tenths / 10f).roundToInt()

    /** heatPump*, auxHeat* heat; compCool* cools; fan alone is the fan. */
    internal fun running(status: String): Running {
        val parts = status.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return when {
            parts.any { it.startsWith("heatPump") || it.startsWith("auxHeat") } -> Running.HEATING
            parts.any { it.startsWith("compCool") } -> Running.COOLING
            "fan" in parts -> Running.FAN
            else -> Running.IDLE
        }
    }

    /** The running event's words, and until when if it ends within a few days ("6:00 AM", "Tue 6:00 AM"). */
    private fun holdWords(event: JSONObject, held: Comfort?, now: java.util.Date?): Pair<String?, String?> {
        val type = event.optString("type")
        val what = when (type) {
            "hold" -> held?.name ?: "Hold"
            "vacation" -> "Vacation"
            "autoAway" -> "Smart Away"
            "autoHome" -> "Smart Home"
            "quickSave" -> "Quick Save"
            "demandResponse" -> "Energy event"
            else -> return null to null
        }
        val end = runCatching { local().parse("${event.getString("endDate")} ${event.getString("endTime")}") }.getOrNull()
        if (end == null || now == null || end.time - now.time > 6 * DAY_MS) return what to null
        val clock = clock(end)
        val sameDay = format("yyyy-MM-dd", end) == format("yyyy-MM-dd", now)
        val tomorrow = end.time - now.time < DAY_MS
        return what to if (sameDay || tomorrow) clock else "${format("EEE", end)} $clock"
    }

    /**
     * The next comfort setting in the week's schedule (seven days from Monday, 48 half hours each) after the
     * thermostat's time now, and the time it starts.
     */
    private fun nextInSchedule(schedule: JSONArray, now: java.util.Date?, comfort: (String?) -> Comfort?): Pair<Comfort?, String?> {
        if (now == null || schedule.length() != 7) return null to null
        val c = java.util.Calendar.getInstance(UTC).apply { time = now }
        val day = (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
        val slot = c.get(java.util.Calendar.HOUR_OF_DAY) * 2 + c.get(java.util.Calendar.MINUTE) / 30
        fun at(i: Int): String? {
            val d = (day + (slot + i) / 48) % 7
            return schedule.optJSONArray(d)?.optString((slot + i) % 48)
        }
        val current = at(0) ?: return null to null
        for (i in 1 until 7 * 48) {
            val ref = at(i) ?: return null to null
            if (ref != current) {
                val minutes = ((slot + i) % 48) * 30
                c.set(java.util.Calendar.HOUR_OF_DAY, minutes / 60)
                c.set(java.util.Calendar.MINUTE, minutes % 60)
                return comfort(ref) to clock(c.time)
            }
        }
        return null to null
    }

    private fun sensors(list: JSONArray?): List<Sensor> {
        if (list == null) return emptyList()
        val all = (0 until list.length()).map { list.getJSONObject(it) }
        return all.sortedBy { if (it.optString("type") == "thermostat") 0 else 1 }.mapNotNull { sensor ->
            val capability = sensor.optJSONArray("capability") ?: JSONArray()
            fun value(type: String) = (0 until capability.length()).map { capability.getJSONObject(it) }
                .firstOrNull { it.optString("type") == type }?.optString("value")
            val temperature = value("temperature")?.toIntOrNull()?.let(::degrees)
            val occupied = value("occupancy")?.let { it == "true" }
            if (temperature == null && occupied == null) null else Sensor(sensor.optString("name"), temperature, occupied)
        }
    }

    /** ecobee's condition, as Mango writes the sky: "Mostly cloudy" → "Mostly Cloudy". */
    private fun conditionWords(words: String) = words.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    private fun clock(date: java.util.Date) = SimpleDateFormat("h:mm a", Locale.US).apply { timeZone = UTC }.format(date)

    // ---- Changes ----

    /**
     * [heat] and [cool] held as ecobee's own setting holds them (until the schedule's next change, for good, or
     * for two or four hours). ecobee wants both, whatever the mode.
     */
    fun holdBody(t: Thermostat, heat: Int, cool: Int): String = body(t, function("setHold", hold(t.holdAction)
        .put("heatHoldTemp", heat * 10).put("coolHoldTemp", cool * 10)))

    /** A comfort setting (Home, Away, Sleep) held as ecobee's own setting holds it. */
    fun comfortBody(t: Thermostat, ref: String): String = body(t, function("setHold", hold(t.holdAction).put("holdClimateRef", ref)))

    /** The schedule again: every hold and event that's running ends. */
    fun resumeBody(t: Thermostat): String = body(t, function("resumeProgram", JSONObject().put("resumeAll", true)))

    fun modeBody(t: Thermostat, mode: Mode): String = JSONObject()
        .put("selection", selection(t))
        .put("thermostat", JSONObject().put("settings", JSONObject().put("hvacMode", mode.api)))
        .toString()

    private fun hold(action: String) = JSONObject().apply {
        when (action) {
            "indefinite" -> put("holdType", "indefinite")
            "useEndTime2hour" -> put("holdType", "holdHours").put("holdHours", 2)
            "useEndTime4hour" -> put("holdType", "holdHours").put("holdHours", 4)
            else -> put("holdType", "nextTransition")
        }
    }

    private fun function(type: String, params: JSONObject) = JSONObject().put("type", type).put("params", params)

    private fun body(t: Thermostat, function: JSONObject) = JSONObject()
        .put("selection", selection(t))
        .put("functions", JSONArray().put(function))
        .toString()

    private fun selection(t: Thermostat) = JSONObject().put("selectionType", "thermostats").put("selectionMatch", t.id)

    /** ecobee's answer to a change: fine, or its message. */
    fun checkAnswer(json: String) {
        val status = JSONObject(json).optJSONObject("status") ?: return
        if (status.optInt("code", 0) != 0) throw IllegalStateException(status.optString("message").ifEmpty { "ecobee said no" })
    }

    /**
     * Heat and cool after one of them is moved to [value] (a degree up or down on the page): kept in its range,
     * and in Auto the other pushed along to keep ecobee's gap between them.
     */
    fun moved(t: Thermostat, heat: Int, cool: Int, movingHeat: Boolean, value: Int): Pair<Int, Int> {
        return if (movingHeat) {
            val h = value.coerceIn(t.heatLow, t.heatHigh)
            h to if (t.mode == Mode.AUTO) maxOf(cool, h + t.gap).coerceAtMost(t.coolHigh) else cool
        } else {
            val c = value.coerceIn(t.coolLow, t.coolHigh)
            (if (t.mode == Mode.AUTO) minOf(heat, c - t.gap).coerceAtLeast(t.heatLow) else heat) to c
        }
    }

    /**
     * The thermostat's own clock, as ecobee writes it ("2026-11-29 18:05:33", its local time): read and written as
     * if it were UTC, so the hours stay its own. A format is made each time: they aren't safe to share.
     */
    private val UTC: java.util.TimeZone = java.util.TimeZone.getTimeZone("UTC")

    private fun local() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = UTC }

    private fun format(pattern: String, date: java.util.Date) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = UTC }.format(date)

    private const val DAY_MS = 24 * 60 * 60_000L
    private const val NO_VALUE = Int.MIN_VALUE
}
