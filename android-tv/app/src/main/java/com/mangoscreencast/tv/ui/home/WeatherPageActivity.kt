package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.home.PageLay.Companion.MATCH
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil

/**
 * The Weather widget's full-screen page (WeatherPageActivity), laid out as weather-full.png, Apple Weather's: on the
 * left the place, the temperature very large, the sky in words, the day's high and low and what it feels like, and
 * at the bottom the wind, the humidity, the UV index and the sunset; on the right now and the 12 hours after it,
 * and under a hairline 10 days, their ranges on one scale with a dot for now on today's, and their chance of rain
 * where it's 10% or more.
 */
class WeatherPage(private val context: Context) {
    private val lay = PageLay(context)

    /** The page: its two columns across the screen, inside the mockup's margins. */
    val view = lay.row(Gravity.NO_GRAVITY).apply {
        setPadding(lay.px(48f), lay.px(40f), lay.px(48f), lay.px(36f))
    }

    /** The left column: the weather now (tests). */
    internal val today = lay.column()

    /** The next 12 hours, and the 10 days (tests). */
    internal val hours = lay.column()
    internal val days = lay.column()

    /** The days' ranges, today first (tests). */
    internal val rangeBars = mutableListOf<RangeBar>()

    init {
        view.addView(today, lay.at(300f, MATCH))
        view.addView(lay.column().apply {
            addView(hours, lay.at(MATCH))
            addView(lay.rule(18f, 13f))
            addView(days, lay.at(MATCH))
        }, lay.at(0f, MATCH, weight = 1f, start = 48f))
    }

    fun show(forecast: Weather.Forecast, place: Weather.Place, now: Long) {
        today.removeAllViews()
        hours.removeAllViews()
        days.removeAllViews()
        rangeBars.clear()
        showToday(forecast, place)
        showHours(forecast)
        showDays(forecast, place, now)
        view.contentDescription = "${place.name}, ${forecast.temperature}°, ${Weather.words(forecast.code)}"
    }

    private fun showToday(forecast: Weather.Forecast, place: Weather.Place) {
        today.addView(lay.row().apply {
            addView(lay.text(17f, R.font.inter_display_semibold, words = place.name), lay.at())
            addView(lay.icon(R.drawable.ic_lucide_navigation), lay.at(13f, 13f, start = 6f))
        }, lay.at())
        val temperature = lay.text(118f, R.font.inter_display_regular, words = "${forecast.temperature}°", spacing = -0.035f)
        today.addView(temperature, lay.cut(lay.at(top = 10f), temperature, 0.95f))
        today.addView(lay.row().apply {
            addView(lay.icon(Weather.icon(forecast.code, forecast.isDay)), lay.at(24f, 24f))
            addView(lay.text(20f, words = Weather.words(forecast.code)), lay.at(start = 8f))
        }, lay.at(top = 9f))
        val day = listOfNotNull("H:${forecast.high}° L:${forecast.low}°", forecast.feelsLike?.let { "Feels like $it°" })
        today.addView(lay.text(16f, color = WIDGET_SECONDARY, words = day.joinToString(" · ")), lay.at(top = 7f))
        today.addView(lay.spacer())
        // Two by two at the bottom, each only when the answer has it (the first, small answer hasn't).
        val facts = listOfNotNull(
            forecast.windSpeed?.let { speed -> Fact(R.drawable.ic_lucide_wind, "Wind", listOfNotNull("$speed mph", forecast.windFrom).joinToString(" ")) },
            forecast.humidity?.let { Fact(R.drawable.ic_lucide_droplets, "Humidity", "$it%") },
            forecast.uvIndex?.let { Fact(R.drawable.ic_lucide_sun, "UV index", "$it ${Weather.uvWords(it)}") },
            forecast.days.firstOrNull()?.sunset?.let { Fact(R.drawable.ic_lucide_sunset, "Sunset", Weather.clockWords(it)) },
        )
        facts.chunked(2).forEachIndexed { i, pair ->
            today.addView(lay.row(Gravity.TOP).apply {
                pair.forEachIndexed { j, fact -> addView(fact(fact), lay.at(0f, weight = 1f, start = if (j == 0) 0f else 12f)) }
                if (pair.size == 1) addView(View(context), lay.at(0f, 0f, weight = 1f, start = 12f))
            }, lay.at(MATCH, top = if (i == 0) 0f else 17f))
        }
    }

    /** One of the facts at the bottom left: its icon and name, small and grey, over its value. */
    private class Fact(@DrawableRes val icon: Int, val name: String, val value: String)

    private fun fact(fact: Fact) = lay.column().apply {
        addView(lay.row().apply {
            addView(lay.icon(fact.icon, WIDGET_SECONDARY), lay.at(13f, 13f))
            addView(lay.text(11f, color = WIDGET_SECONDARY, words = fact.name), lay.at(start = 5f))
        }, lay.at())
        addView(lay.text(18f, words = fact.value), lay.at(top = 4f))
    }

    private fun showHours(forecast: Weather.Forecast) {
        hours.addView(lay.text(12f, R.font.inter_display_semibold, WIDGET_SECONDARY, "Next 12 hours"), lay.at())
        hours.addView(lay.row(Gravity.TOP).apply {
            for (hour in forecast.nextHours(HOURS)) {
                addView(lay.column(Gravity.CENTER_HORIZONTAL).apply {
                    addView(lay.text(11f, color = WIDGET_SECONDARY, words = hour.label), lay.at())
                    addView(lay.icon(Weather.icon(hour.code, hour.isDay)), lay.at(20f, 20f, top = 6f))
                    addView(lay.text(15f, words = "${hour.temperature}°"), lay.at(top = 6f))
                }, lay.at(0f, weight = 1f))
            }
        }, lay.at(MATCH, top = 11f))
    }

    private fun showDays(forecast: Weather.Forecast, place: Weather.Place, now: Long) {
        days.addView(lay.text(12f, R.font.inter_display_semibold, WIDGET_SECONDARY, "10 days"), lay.at(bottom = 5f))
        val shown = forecast.days.take(DAYS)
        val min = minOf(shown.minOfOrNull { it.low } ?: forecast.temperature, forecast.temperature)
        val max = maxOf(shown.maxOfOrNull { it.high } ?: forecast.temperature, forecast.temperature)
        // Every row's low and high as wide as the widest of them, at least the mockup's, so the scale starts and
        // ends in the same place on every row (a 100° day included).
        val sample = lay.text(14f)
        val widest = shown.flatMap { listOf("${it.low}°", "${it.high}°") }.maxOfOrNull { sample.paint.measureText(it) } ?: 0f
        val number = maxOf(lay.px(NUMBER_DP), ceil(widest).toInt())
        val zone = TimeZone.getTimeZone(place.timeZone)
        shown.forEachIndexed { i, day ->
            days.addView(dayRow(day, Weather.dayName(day, now, zone), min, max, forecast.temperature.takeIf { i == 0 }, number), lay.at(MATCH, 26f))
        }
    }

    /** A day: its name, its sky, its chance of rain if it's 10% or more, its low, its range on the scale, its high. */
    private fun dayRow(day: Weather.Day, name: String, min: Int, max: Int, now: Int?, number: Int) = lay.row().apply {
        addView(lay.text(14f, words = name), lay.at(75f))
        addView(lay.icon(Weather.icon(day.code, isDay = true)), lay.at(17f, 17f, end = 11f))
        addView(lay.row().apply {
            val rain = day.rainChance?.takeIf { it >= RAIN_SHOWN }
            if (rain != null) {
                addView(lay.icon(R.drawable.ic_lucide_droplets, WIDGET_SECONDARY), lay.at(11f, 11f))
                addView(lay.text(11f, color = WIDGET_SECONDARY, words = "$rain%"), lay.at(start = 3f))
            }
        }, lay.at(48f))
        addView(lay.text(14f, color = WIDGET_SECONDARY, words = "${day.low}°", gravity = Gravity.END), LinearLayout.LayoutParams(number, LinearLayout.LayoutParams.WRAP_CONTENT))
        val bar = RangeBar(context).also {
            it.low = day.low
            it.high = day.high
            it.min = min
            it.max = max
            it.now = now
        }
        rangeBars += bar
        addView(bar, lay.at(0f, MATCH, weight = 1f, start = 9f, end = 9f))
        addView(lay.text(14f, words = "${day.high}°"), LinearLayout.LayoutParams(number, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private companion object {
        /** Twelve hours from now, Now the first, as the mockup; 10 days. */
        const val HOURS = 12
        const val DAYS = 10

        /** A day's chance of rain is shown from 10%. */
        const val RAIN_SHOWN = 10

        /** The mockup's room for a day's low and high: 60 px. */
        const val NUMBER_DP = 30f
    }
}

/**
 * The Weather page, opened by OK on the Weather widget: what WidgetData has for San Antonio, drawn again when the
 * forecast changes (or the day it's for turns, which moves Today).
 */
class WeatherPageActivity : WidgetPageActivity<WeatherPageActivity.Shown>() {
    /** What the page shows: the forecast, where it's for, and the day it is there. */
    data class Shown(val forecast: Weather.Forecast, val place: Weather.Place, val day: String)

    override val name: String get() = data.place.name

    override fun shown(): Shown? {
        val forecast = data.forecast ?: return null
        val place = data.place
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone(place.timeZone) }.format(data.now())
        return Shown(forecast, place, day)
    }

    override fun make(shown: Shown): View = WeatherPage(this).apply { show(shown.forecast, shown.place, data.now()) }.view
}
