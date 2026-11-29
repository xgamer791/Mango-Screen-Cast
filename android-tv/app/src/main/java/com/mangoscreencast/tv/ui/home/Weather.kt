package com.mangoscreencast.tv.ui.home

import androidx.annotation.DrawableRes
import com.mangoscreencast.tv.R
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * The Weather widget's sky: Open-Meteo's forecast (free, no account) for a place, in Fahrenheit and the
 * place's own time, read into what the widget shows, and the Lucide icon and words for each WMO weather code.
 */
object Weather {
    /** A place to show the weather for. */
    data class Place(val name: String, val latitude: Double, val longitude: Double, val timeZone: String)

    /** San Antonio, Texas: the widget's place unless another is set. */
    val SAN_ANTONIO = Place("San Antonio", 29.4241, -98.4936, "America/Chicago")

    /**
     * A day of the forecast: its date (yyyy-MM-dd, the place's own), its sky, its high and low (°F), and, in the
     * full answer, its chance of rain (%) and its sunrise and sunset (the place's own time, yyyy-MM-ddTHH:mm).
     */
    data class Day(
        val date: String,
        val code: Int,
        val high: Int,
        val low: Int,
        val rainChance: Int? = null,
        val sunrise: String? = null,
        val sunset: String? = null,
    )

    /** An hour of the forecast: when (the place's own time, yyyy-MM-ddTHH:mm), its words ("4 PM", or "Now"), its sky. */
    data class Hour(val time: String, val label: String, val temperature: Int, val code: Int, val isDay: Boolean)

    /**
     * The sky now and the days ahead, today first. The full answer also has what it feels like, the humidity (%),
     * the wind (mph, and the degrees it blows from), the UV index, the answer's own now ([asOf], the place's own
     * time) and the hours from the one it's in; the small answer the first widget asked for leaves them out.
     */
    data class Forecast(
        val temperature: Int,
        val code: Int,
        val isDay: Boolean,
        val days: List<Day>,
        val fetchedAt: Long,
        val feelsLike: Int? = null,
        val humidity: Int? = null,
        val windSpeed: Int? = null,
        val windDirection: Int? = null,
        val uvIndex: Int? = null,
        val asOf: String? = null,
        val hours: List<Hour> = emptyList(),
    ) {
        val high: Int get() = days.firstOrNull()?.high ?: temperature
        val low: Int get() = days.firstOrNull()?.low ?: temperature

        /** Where the wind blows from, in the compass's words ("NNW"). */
        val windFrom: String? get() = windDirection?.let(::compass)

        /** Now, then each hour after it, [count] in all (fewer when the answer has fewer). */
        fun nextHours(count: Int): List<Hour> {
            val now = Hour(asOf.orEmpty(), "Now", temperature, code, isDay)
            val after = hours.filter { asOf != null && it.time > asOf }
            return (listOf(now) + after).take(count)
        }
    }

    /**
     * Open-Meteo's address for `place`: now (with what it feels like, humidity, wind in mph and UV), the hour it's
     * in and the 12 after it, and 10 days with their chance of rain, sunrise and sunset.
     */
    fun url(place: Place): String =
        "https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,wind_direction_10m,weather_code,is_day,uv_index" +
            "&hourly=temperature_2m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
            "&temperature_unit=fahrenheit&wind_speed_unit=mph" +
            "&timezone=${place.timeZone.replace("/", "%2F")}&forecast_days=10&forecast_hours=13"

    /** Open-Meteo's answer, the full one or the small one. */
    fun parse(json: String, fetchedAt: Long): Forecast {
        val root = JSONObject(json)
        val current = root.getJSONObject("current")
        val daily = root.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        val codes = daily.getJSONArray("weather_code")
        val highs = daily.getJSONArray("temperature_2m_max")
        val lows = daily.getJSONArray("temperature_2m_min")
        val rain = daily.optJSONArray("precipitation_probability_max")
        val sunrises = daily.optJSONArray("sunrise")
        val sunsets = daily.optJSONArray("sunset")
        val days = (0 until dates.length()).map { i ->
            Day(
                date = dates.getString(i),
                code = codes.getInt(i),
                high = highs.getDouble(i).roundToInt(),
                low = lows.getDouble(i).roundToInt(),
                rainChance = rain?.takeUnless { it.isNull(i) }?.getDouble(i)?.roundToInt(),
                sunrise = sunrises?.optString(i)?.ifEmpty { null },
                sunset = sunsets?.optString(i)?.ifEmpty { null },
            )
        }
        val hours = root.optJSONObject("hourly")?.let { hourly ->
            val times = hourly.getJSONArray("time")
            val temperatures = hourly.getJSONArray("temperature_2m")
            val hourCodes = hourly.getJSONArray("weather_code")
            val isDay = hourly.optJSONArray("is_day")
            (0 until times.length()).map { i ->
                val time = times.getString(i)
                Hour(time, hourWords(time), temperatures.getDouble(i).roundToInt(), hourCodes.getInt(i), isDay?.optInt(i, 1) != 0)
            }
        }.orEmpty()
        return Forecast(
            temperature = current.getDouble("temperature_2m").roundToInt(),
            code = current.getInt("weather_code"),
            isDay = current.optInt("is_day", 1) == 1,
            days = days,
            fetchedAt = fetchedAt,
            feelsLike = current.rounded("apparent_temperature"),
            humidity = current.rounded("relative_humidity_2m"),
            windSpeed = current.rounded("wind_speed_10m"),
            windDirection = current.rounded("wind_direction_10m"),
            uvIndex = current.rounded("uv_index"),
            asOf = current.optString("time").ifEmpty { null },
            hours = hours,
        )
    }

    /** A number of the answer's, rounded; null when it isn't there. */
    private fun JSONObject.rounded(name: String): Int? =
        if (has(name) && !isNull(name)) getDouble(name).roundToInt() else null

    /** The compass point a wind blows from, of the 16 ("N", "NNE"… "NNW"). */
    fun compass(degrees: Int): String = COMPASS[Math.floorMod((degrees / 22.5).roundToInt(), 16)]

    private val COMPASS = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")

    /** The UV index in the WHO's words, as Apple Weather says it. */
    fun uvWords(index: Int): String = when {
        index <= 2 -> "Low"
        index <= 5 -> "Moderate"
        index <= 7 -> "High"
        index <= 10 -> "Very High"
        else -> "Extreme"
    }

    /** A time of the place's own (yyyy-MM-ddTHH:mm) as a clock says it: "5:35 PM". */
    fun clockWords(time: String): String {
        val (hour, minute) = hourAndMinute(time)
        return "${twelve(hour)}:${minute.toString().padStart(2, '0')} ${meridiem(hour)}"
    }

    /** An hour of the place's own (yyyy-MM-ddTHH:mm) as the hours row says it: "4 PM". */
    fun hourWords(time: String): String = hourAndMinute(time).first.let { "${twelve(it)} ${meridiem(it)}" }

    private fun hourAndMinute(time: String): Pair<Int, Int> {
        val clock = time.substringAfter('T')
        return clock.substringBefore(':').toInt() to clock.substringAfter(':').take(2).toInt()
    }

    private fun twelve(hour: Int) = if (hour % 12 == 0) 12 else hour % 12

    private fun meridiem(hour: Int) = if (hour < 12) "AM" else "PM"

    /** The Lucide icon for a WMO weather code, by day or night. */
    @DrawableRes
    fun icon(code: Int, isDay: Boolean): Int = when (code) {
        0 -> if (isDay) R.drawable.ic_lucide_sun else R.drawable.ic_lucide_moon
        1, 2 -> if (isDay) R.drawable.ic_lucide_cloud_sun else R.drawable.ic_lucide_cloud_moon
        45, 48 -> R.drawable.ic_lucide_cloud_fog
        in 51..57 -> R.drawable.ic_lucide_cloud_drizzle
        in 61..67, in 80..82 -> R.drawable.ic_lucide_cloud_rain
        in 71..77, 85, 86 -> R.drawable.ic_lucide_cloud_snow
        in 95..99 -> R.drawable.ic_lucide_cloud_lightning
        else -> R.drawable.ic_lucide_cloud
    }

    /** The sky in words, as Apple Weather names it. */
    fun words(code: Int): String = when (code) {
        0 -> "Clear"
        1, 2 -> "Partly Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67, in 80..82 -> "Rain"
        in 71..77, 85, 86 -> "Snow"
        in 95..99 -> "Thunderstorms"
        else -> "Overcast"
    }

    /** A forecast day's name at `now` in `zone`: Today, else its short weekday. */
    fun dayName(day: Day, now: Long, zone: TimeZone): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }
        if (dateFormat.format(now) == day.date) return "Today"
        val date = dateFormat.parse(day.date) ?: return day.date
        return SimpleDateFormat("EEE", Locale.US).apply { timeZone = zone }.format(date)
    }
}
