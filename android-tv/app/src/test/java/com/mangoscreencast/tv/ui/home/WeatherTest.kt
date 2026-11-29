package com.mangoscreencast.tv.ui.home

import com.mangoscreencast.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Open-Meteo's answers for San Antonio, read as the widgets and the Weather page show them: the small one the first
 * widget asked for (saved 2026-11-29 14:30 CT) and the full one (saved 15:30): now, the hours ahead and 10 days.
 */
class WeatherTest {
    private val json = javaClass.classLoader!!.getResource("home/openmeteo_sa.json")!!.readText()
    private val full = javaClass.classLoader!!.getResource("home/openmeteo_sa_full.json")!!.readText()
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
        assertTrue(url, "temperature_unit=fahrenheit" in url && "timezone=America%2FChicago" in url)
    }

    @Test
    fun theAddressAsksForNowTheHoursAndTenDays() {
        val url = Weather.url(Weather.SAN_ANTONIO)
        assertTrue(url, "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,wind_direction_10m,weather_code,is_day,uv_index&" in url)
        assertTrue(url, "&hourly=temperature_2m,weather_code,is_day&" in url)
        assertTrue(url, "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset&" in url)
        assertTrue(url, "&wind_speed_unit=mph&" in url)
        assertTrue(url, "&forecast_days=10" in url && "&forecast_hours=13" in url)
    }

    @Test
    fun theFullAnswerReadsTheSkyNow() {
        val f = Weather.parse(full, fetchedAt = 2L)
        assertEquals(65, f.temperature)
        assertEquals(55, f.feelsLike)
        assertEquals(26, f.humidity)
        assertEquals(14, f.windSpeed)
        assertEquals(336, f.windDirection)
        assertEquals("NNW", f.windFrom)
        assertEquals(2, f.uvIndex)
        assertTrue(f.isDay)
        assertEquals(3, f.code)
        assertEquals("2026-11-29T15:30", f.asOf)
        assertEquals(2L, f.fetchedAt)
    }

    @Test
    fun theFullAnswerReadsEachHourAsGiven() {
        val hours = Weather.parse(full, fetchedAt = 2L).hours
        assertEquals(13, hours.size)
        assertEquals(Weather.Hour("2026-11-29T15:00", "3 PM", 65, 3, isDay = true), hours[0])
        assertEquals(Weather.Hour("2026-11-29T18:00", "6 PM", 59, 3, isDay = false), hours[3])
        assertEquals(Weather.Hour("2026-11-30T00:00", "12 AM", 47, 3, isDay = false), hours[9])
        assertEquals(Weather.Hour("2026-11-30T02:00", "2 AM", 44, 2, isDay = false), hours[11])
        assertEquals(Weather.Hour("2026-11-30T03:00", "3 AM", 42, 0, isDay = false), hours[12])
    }

    @Test
    fun theNextTwelveHoursAreNowThenEachHourAfterIt() {
        val next = Weather.parse(full, fetchedAt = 2L).nextHours(12)
        assertEquals(12, next.size)
        assertEquals(Weather.Hour("2026-11-29T15:30", "Now", 65, 3, isDay = true), next[0])
        assertEquals(
            listOf("Now", "4 PM", "5 PM", "6 PM", "7 PM", "8 PM", "9 PM", "10 PM", "11 PM", "12 AM", "1 AM", "2 AM"),
            next.map { it.label },
        )
        assertEquals(listOf(65, 65, 63, 59, 56, 54, 52, 50, 49, 47, 46, 44), next.map { it.temperature })
        assertEquals(listOf(true, true, true, false), next.take(4).map { it.isDay })
        assertEquals(listOf("Now", "4 PM", "5 PM", "6 PM", "7 PM", "8 PM"), Weather.parse(full, 2L).nextHours(6).map { it.label })
    }

    @Test
    fun theFullAnswerReadsTenDays() {
        val f = Weather.parse(full, fetchedAt = 2L)
        assertEquals(10, f.days.size)
        assertEquals(Weather.Day("2026-11-29", 3, 67, 47, rainChance = 0, sunrise = "2026-11-29T07:09", sunset = "2026-11-29T17:35"), f.days[0])
        assertEquals(Weather.Day("2026-12-03", 51, 75, 66, rainChance = 56, sunrise = "2026-12-03T07:12", sunset = "2026-12-03T17:35"), f.days[4])
        assertEquals(Weather.Day("2026-12-04", 0, 81, 62, rainChance = 4, sunrise = "2026-12-04T07:13", sunset = "2026-12-04T17:35"), f.days[5])
        assertEquals(Weather.Day("2026-12-08", 3, 68, 57, rainChance = 12, sunrise = "2026-12-08T07:16", sunset = "2026-12-08T17:35"), f.days[9])
        assertEquals(listOf(0, 0, 0, 3, 56, 4, 8, 11, 6, 12), f.days.map { it.rainChance })
        assertEquals(67, f.high)
        assertEquals(47, f.low)
        val now = Calendar.getInstance(chicago).apply { clear(); set(2026, Calendar.NOVEMBER, 29, 15, 30) }.timeInMillis
        assertEquals(
            listOf("Today", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun", "Mon", "Tue"),
            f.days.map { Weather.dayName(it, now, chicago) },
        )
    }

    @Test
    fun theSmallAnswerHasNoneOfTheMore() {
        val f = Weather.parse(json, fetchedAt = 1L)
        assertNull(f.feelsLike)
        assertNull(f.humidity)
        assertNull(f.windSpeed)
        assertNull(f.windFrom)
        assertNull(f.uvIndex)
        assertTrue(f.hours.isEmpty())
        assertNull(f.days[0].rainChance)
        assertNull(f.days[0].sunset)
        assertEquals(listOf("Now"), f.nextHours(12).map { it.label })
    }

    @Test
    fun theWindsCompassWords() {
        assertEquals("N", Weather.compass(0))
        assertEquals("NNE", Weather.compass(22))
        assertEquals("E", Weather.compass(90))
        assertEquals("SSW", Weather.compass(200))
        assertEquals("W", Weather.compass(270))
        assertEquals("NNW", Weather.compass(336))
        assertEquals("NNW", Weather.compass(348))
        assertEquals("N", Weather.compass(349))
        assertEquals("N", Weather.compass(360))
    }

    @Test
    fun theUvIndexInWords() {
        assertEquals("Low", Weather.uvWords(0))
        assertEquals("Low", Weather.uvWords(2))
        assertEquals("Moderate", Weather.uvWords(3))
        assertEquals("Moderate", Weather.uvWords(5))
        assertEquals("High", Weather.uvWords(6))
        assertEquals("High", Weather.uvWords(7))
        assertEquals("Very High", Weather.uvWords(8))
        assertEquals("Very High", Weather.uvWords(10))
        assertEquals("Extreme", Weather.uvWords(11))
    }

    @Test
    fun aPlacesOwnTimeInWords() {
        assertEquals("5:35 PM", Weather.clockWords("2026-11-29T17:35"))
        assertEquals("7:09 AM", Weather.clockWords("2026-11-29T07:09"))
        assertEquals("12:05 AM", Weather.clockWords("2026-11-30T00:05"))
        assertEquals("12:00 PM", Weather.clockWords("2026-11-30T12:00"))
        assertEquals("4 PM", Weather.hourWords("2026-11-29T16:00"))
        assertEquals("12 AM", Weather.hourWords("2026-11-30T00:00"))
        assertEquals("12 PM", Weather.hourWords("2026-11-30T12:00"))
        assertEquals("9 AM", Weather.hourWords("2026-11-30T09:00"))
    }
}
