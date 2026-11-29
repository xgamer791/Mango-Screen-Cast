package com.mangoscreencast.tv.ui.home

import com.mangoscreencast.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** Open-Meteo's answer for San Antonio (saved 2026-11-29 14:30 CT), read as the Weather widget shows it. */
class WeatherTest {
    private val json = javaClass.classLoader!!.getResource("home/openmeteo_sa.json")!!.readText()
    private val chicago = TimeZone.getTimeZone("America/Chicago")

    @Test
    fun readsTheSkyNowAndFiveDays() {
        val f = Weather.parse(json, fetchedAt = 1L)
        assertEquals(65, f.temperature)
        assertEquals(3, f.code)
        assertTrue(f.isDay)
        assertEquals(5, f.days.size)
        assertEquals(Weather.Day("2026-11-29", 3, 67, 47), f.days[0])
        assertEquals(Weather.Day("2026-12-02", 51, 72, 58), f.days[3])
        assertEquals(1L, f.fetchedAt)
    }

    @Test
    fun todayHasTheHighAndLowOfItsDay() {
        val f = Weather.parse(json, fetchedAt = 1L)
        assertEquals(67, f.high)
        assertEquals(47, f.low)
    }

    @Test
    fun eachSkyHasItsLucideIconAndWords() {
        assertEquals(R.drawable.ic_lucide_sun, Weather.icon(0, isDay = true))
        assertEquals(R.drawable.ic_lucide_moon, Weather.icon(0, isDay = false))
        assertEquals(R.drawable.ic_lucide_cloud_sun, Weather.icon(2, isDay = true))
        assertEquals(R.drawable.ic_lucide_cloud_moon, Weather.icon(1, isDay = false))
        assertEquals(R.drawable.ic_lucide_cloud, Weather.icon(3, isDay = true))
        assertEquals(R.drawable.ic_lucide_cloud_fog, Weather.icon(45, isDay = true))
        assertEquals(R.drawable.ic_lucide_cloud_drizzle, Weather.icon(53, isDay = true))
        assertEquals(R.drawable.ic_lucide_cloud_rain, Weather.icon(63, isDay = true))
        assertEquals(R.drawable.ic_lucide_cloud_rain, Weather.icon(81, isDay = true))
        assertEquals(R.drawable.ic_lucide_cloud_snow, Weather.icon(73, isDay = true))
        assertEquals(R.drawable.ic_lucide_cloud_lightning, Weather.icon(95, isDay = true))
        assertEquals("Overcast", Weather.words(3))
        assertEquals("Partly Cloudy", Weather.words(2))
        assertEquals("Drizzle", Weather.words(51))
        assertEquals("Thunderstorms", Weather.words(96))
        assertEquals("Clear", Weather.words(0))
    }

    @Test
    fun theFirstDayIsTodayThenWeekdays() {
        val now = Calendar.getInstance(chicago).apply { clear(); set(2026, Calendar.NOVEMBER, 29, 14, 30) }.timeInMillis
        val f = Weather.parse(json, fetchedAt = now)
        assertEquals(listOf("Today", "Mon", "Tue", "Wed", "Thu"), f.days.map { Weather.dayName(it, now, chicago) })
    }

    @Test
    fun sanAntonioByDefault() {
        assertEquals("San Antonio", Weather.SAN_ANTONIO.name)
        val url = Weather.url(Weather.SAN_ANTONIO)
        assertTrue(url, url.startsWith("https://api.open-meteo.com/v1/forecast?latitude=29.4241&longitude=-98.4936&"))
        assertTrue(url, "temperature_unit=fahrenheit" in url && "timezone=America%2FChicago" in url && "forecast_days=5" in url)
    }
}
