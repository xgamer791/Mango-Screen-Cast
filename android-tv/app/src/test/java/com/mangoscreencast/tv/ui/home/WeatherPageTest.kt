package com.mangoscreencast.tv.ui.home

import android.app.Activity
import android.app.Application
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.GlassPageDrawable
import com.mangoscreencast.tv.ui.home.PageAnswers.Companion.shown
import com.mangoscreencast.tv.ui.home.PageAnswers.Companion.texts
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Calendar

/**
 * The Weather page, from Open-Meteo's saved answer (San Antonio, 3:30 PM on 2026-11-29): now, the next 12 hours and
 * 10 days as weather-full.png lays them out, and the page as WidgetData's user: what it shows, "Updating…" without
 * fresh weather, and drawn again only when what it shows changes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class WeatherPageTest {
    private val answers = PageAnswers()
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val forecast = Weather.parse(answers.fixture("openmeteo_sa_full.json"), 0L)
    private val halfPastThree = answers.at(Calendar.NOVEMBER, 29, 15, 30)

    @After
    fun reset() = answers.reset()

    private fun page() = WeatherPage(activity).apply { show(forecast, Weather.SAN_ANTONIO, halfPastThree) }

    private fun open() = Robolectric.buildActivity(WeatherPageActivity::class.java).setup()

    @Test
    fun nowIsThePlaceTheTemperatureTheSkyAndTheDay() {
        assertEquals(
            listOf(
                "San Antonio", "65°", "Overcast", "H:67° L:47° · Feels like 55°",
                "Wind", "14 mph NNW", "Humidity", "26%", "UV index", "2 Low", "Sunset", "5:35 PM",
            ),
            texts(page().today),
        )
    }

    @Test
    fun theNextTwelveHoursAfterNowWithTheirSkies() {
        val page = page()
        assertEquals(
            listOf(
                "Next 12 hours",
                "Now", "65°", "4 PM", "65°", "5 PM", "63°", "6 PM", "59°", "7 PM", "56°", "8 PM", "54°", "9 PM", "52°",
                "10 PM", "50°", "11 PM", "49°", "12 AM", "47°", "1 AM", "46°", "2 AM", "44°", "3 AM", "42°",
            ),
            texts(page.hours),
        )
        val skies = shown(page.hours).filterIsInstance<ImageView>().map { shadowOf(it.drawable).createdFromResId }
        assertEquals(List(11) { R.drawable.ic_lucide_cloud } + R.drawable.ic_lucide_cloud_moon + R.drawable.ic_lucide_moon, skies)
    }

    @Test
    fun tenDaysWithTheChanceOfRainOnlyWhenItsTenPercentOrMore() {
        assertEquals(
            listOf(
                "10 days",
                "Today", "47°", "67°", "Mon", "39°", "64°", "Tue", "42°", "71°", "Wed", "58°", "72°", "Thu", "56%", "66°", "75°",
                "Fri", "62°", "81°", "Sat", "61°", "75°", "Sun", "11%", "59°", "74°", "Mon", "54°", "66°", "Tue", "12%", "57°", "68°",
            ),
            texts(page().days),
        )
    }

    @Test
    fun theDaysRangesAreOnOneScaleWithADotForNowOnToday() {
        val bars = page().rangeBars
        assertEquals(10, bars.size)
        assertTrue(bars.all { it.min == 39 && it.max == 81 })
        assertEquals(47 to 67, bars[0].low to bars[0].high)
        assertEquals(62 to 81, bars[5].low to bars[5].high)
        assertEquals(listOf(65) + List(9) { null }, bars.map { it.now })
    }

    @Test
    fun windWithoutItsDirectionAndAnAnswerWithoutTheFactsLeaveThemOut() {
        val small = Weather.parse(answers.fixture("openmeteo_sa.json"), 0L)
        val today = texts(WeatherPage(activity).apply { show(small, Weather.SAN_ANTONIO, halfPastThree) }.today)
        assertFalse(today.joinToString(), today.any { it.startsWith("Feels like") || it.contains("Feels like") })
        assertFalse(today.contains("Wind"))
        assertEquals("without its direction, the wind's speed alone", "9 mph", texts(WeatherPage(activity).apply {
            show(forecast.copy(windSpeed = 9, windDirection = null), Weather.SAN_ANTONIO, halfPastThree)
        }.today).let { it[it.indexOf("Wind") + 1] })
    }

    @Test
    fun itOpensOnWhatWidgetDataHas() {
        answers.install()
        val page = open().get()
        val shown = texts(page.findViewById(R.id.widget_page))
        assertTrue(shown.joinToString(), shown.containsAll(listOf("San Antonio", "65°", "Overcast", "Next 12 hours", "10 days")))
        assertFalse(shown.contains(UPDATING))
    }

    @Test
    fun withoutFreshWeatherItSaysUpdating() {
        answers.online = false
        answers.install()
        val page = open().get()
        val root = page.findViewById<View>(R.id.widget_page)
        assertEquals(listOf("San Antonio", UPDATING), texts(root))
        val updating = shown(root).filterIsInstance<TextView>().first { it.text == UPDATING }
        assertEquals(0xFFDADFE7.toInt(), updating.currentTextColor)
    }

    @Test
    fun itsOneOfWidgetDatasUsersOnlyWhileInFront() {
        val data = answers.install()
        val controller = open()
        assertTrue(data.running)
        controller.pause().stop()
        assertFalse(data.running)
        controller.start()
        assertTrue(data.running)
    }

    @Test
    fun itsDrawnAgainOnlyWhenTheWeatherChanges() {
        val data = answers.install()
        answers.clock = answers.at(Calendar.NOVEMBER, 29, 14, 50)
        val page = open().get()
        assertEquals(1, page.draws)
        // A minute on, nothing's due and nothing's drawn.
        answers.clock += 60_000L
        data.tickNow()
        page.redraw()
        assertEquals(1, page.draws)
        // At 3:15 the Spurs' game is on and changes, the weather doesn't: the page isn't drawn again.
        answers.clock = answers.at(Calendar.NOVEMBER, 29, 15, 15)
        data.tickNow()
        assertEquals(Spurs.State.LIVE, data.spurs?.state)
        assertEquals(1, page.draws)
        // Half an hour later the weather's asked again and it's warmer: drawn again, with it.
        answers.weather = JSONObject(answers.weather).apply { getJSONObject("current").put("temperature_2m", 70.2) }.toString()
        answers.clock = answers.at(Calendar.NOVEMBER, 29, 15, 25)
        data.tickNow()
        assertEquals(2, page.draws)
        assertTrue(texts(page.findViewById(R.id.widget_page)).contains("70°"))
    }

    @Test
    fun backReturnsHome() {
        answers.install()
        val page = open().get()
        @Suppress("DEPRECATION")
        page.onBackPressed()
        assertTrue(page.isFinishing)
    }

    @Test
    fun itsOnMangosGlassPageOfHomesWallpaperUnderTheThemesVeil() {
        answers.install()
        val light = open().get().findViewById<View>(R.id.widget_page).background as LayerDrawable
        assertNotNull("Home's wallpaper, frosted", (light.getDrawable(0) as GlassPageDrawable).frost)
        assertEquals(GlassTheme.LIGHT_PAGE_SHADE, (light.getDrawable(1) as ColorDrawable).color)
        HomeScreenSettings(activity).dark = true
        val dark = open().get().findViewById<View>(R.id.widget_page).background as LayerDrawable
        assertEquals(GlassTheme.DARK_SHADE, (dark.getDrawable(1) as ColorDrawable).color)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun everythingFitsTheScreen() {
        answers.install()
        val page = open().get()
        val root = page.findViewById<View>(R.id.widget_page)
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1920, 1080)
        for (text in shown(root).filterIsInstance<TextView>()) {
            assertEquals("\"${text.text}\" is cut short", 0, text.layout?.getEllipsisCount(0) ?: 0)
            val at = IntArray(2).also { text.getLocationInWindow(it) }
            assertTrue("\"${text.text}\" is on the screen", at[1] + text.height <= 1080 && at[0] + text.width <= 1920)
        }
    }

    private companion object {
        const val UPDATING = "Updating…"
    }
}
