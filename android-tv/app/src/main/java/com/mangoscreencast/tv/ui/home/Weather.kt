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

    /** A day of the forecast: its date (yyyy-MM-dd, the place's own), its sky, its high and low (°F). */
    data class Day(val date: String, val code: Int, val high: Int, val low: Int)

    /** The sky now and the days ahead, today first. */
    data class Forecast(
        val temperature: Int,
        val code: Int,
        val isDay: Boolean,
        val days: List<Day>,
        val fetchedAt: Long,
    ) {
        val high: Int get() = days.firstOrNull()?.high ?: temperature
        val low: Int get() = days.firstOrNull()?.low ?: temperature
    }

    /** Open-Meteo's address for `place`: now, and five days. */
    fun url(place: Place): String =
        "https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}" +
            "&current=temperature_2m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min" +
            "&temperature_unit=fahrenheit&timezone=${place.timeZone.replace("/", "%2F")}&forecast_days=5"

    fun parse(json: String, fetchedAt: Long): Forecast {
        val root = JSONObject(json)
        val current = root.getJSONObject("current")
        val daily = root.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        val codes = daily.getJSONArray("weather_code")
        val highs = daily.getJSONArray("temperature_2m_max")
        val lows = daily.getJSONArray("temperature_2m_min")
        val days = (0 until dates.length()).map { i ->
            Day(dates.getString(i), codes.getInt(i), highs.getDouble(i).roundToInt(), lows.getDouble(i).roundToInt())
        }
        return Forecast(
            temperature = current.getDouble("temperature_2m").roundToInt(),
            code = current.getInt("weather_code"),
            isDay = current.optInt("is_day", 1) == 1,
            days = days,
            fetchedAt = fetchedAt,
        )
    }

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
