package com.mangoscreencast.tv.ui.home

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.Executor

/** Home's widgets: shown when on and fresh, from what ESPN and Open-Meteo answered, never focused. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class HomeWidgetsTest {
    private val chicago = TimeZone.getTimeZone("America/Chicago")
    private val twoThirty = Calendar.getInstance(chicago).apply { clear(); set(2026, Calendar.NOVEMBER, 29, 14, 30) }.timeInMillis
    private var clock = twoThirty
    private val tipOff = twoThirty + 30 * 60_000L
    private val asked = mutableListOf<String>()
    private var online = true

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("home/$name")!!.readBytes()
    private val png = ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    @Before
    fun answers() {
        HomeWidgets.worker = Executor { it.run() }
        HomeWidgets.main = Executor { it.run() }
        HomeWidgets.get = { url ->
            asked += url
            if (!online) throw java.io.IOException("offline")
            when {
                url.startsWith("https://api.open-meteo.com/") -> fixture("openmeteo_sa.json")
                url.endsWith("/teams/sa") -> fixture(if (clock >= tipOff) "espn_sa_after_tipoff.json" else "espn_sa_pregame.json")
                url.endsWith("/scoreboard/401910052") -> fixture("espn_event_live.json")
                url.contains("/scoreboard?dates=20261129") -> fixture("espn_scoreboard_live_sa_only.json")
                url.endsWith("/teams/mil") -> fixture("espn_bos.json")
                url.endsWith("/teams/bos") -> fixture("espn_bos.json")
                url.endsWith(".png") -> png
                else -> throw java.io.IOException("no answer for $url")
            }
        }
    }

    @After
    fun reset() = HomeWidgets.reset()

    private fun widgets(): HomeWidgets {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val widgets = HomeWidgets(activity).apply { now = { clock } }
        activity.setContentView(widgets, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return widgets
    }

    @Test
    fun bothWidgetsFromTheirAnswers() {
        val w = widgets()
        w.start()
        assertEquals(View.VISIBLE, w.weather.view.visibility)
        assertEquals("65°", w.weather.temperatureText)
        assertEquals(View.VISIBLE, w.spurs.view.visibility)
        assertEquals("Today", w.spurs.topText)
        assertEquals("3:00", w.spurs.bigText)
        assertTrue("the opponent's record asked for", asked.any { it.endsWith("/teams/bos") })
        w.stop()
    }

    @Test
    fun aWidgetTurnedOffIsntShown() {
        val w = widgets()
        w.start()
        HomeScreenSettings(w.context).weather = false
        w.applySettings()
        assertEquals(View.GONE, w.weather.view.visibility)
        assertEquals(View.VISIBLE, w.spurs.view.visibility)
        w.stop()
    }

    @Test
    fun whatsKeptShowsAtOnceAndGoesWhenItsOld() {
        widgets().apply { start(); stop() }
        online = false
        val again = widgets()
        again.show()
        assertEquals("kept from before, shown at once", View.VISIBLE, again.weather.view.visibility)
        clock = twoThirty + 4 * 60 * 60_000L
        again.show()
        assertEquals(View.GONE, again.weather.view.visibility)
        assertEquals(View.GONE, again.spurs.view.visibility)
    }

    @Test
    fun neverTakesTheFocus() {
        val w = widgets()
        w.start()
        assertFalse(w.isFocusable)
        assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS, w.descendantFocusability)
        w.stop()
    }

    @Test
    fun afterTipOffItFollowsTodaysGame() {
        val w = widgets()
        w.start()
        assertEquals("3:00", w.spurs.bigText)
        clock = tipOff + 15 * 60_000L
        w.tickNow()
        assertEquals("Q1 8:25", w.spurs.topText)
        assertEquals("7–10", w.spurs.bigText)
        w.stop()
    }

    @Test
    fun turnedOnMidGameItFindsTodaysGameOnTheScoreboard() {
        clock = tipOff + 15 * 60_000L
        val w = widgets()
        w.start()
        assertTrue(asked.any { it.contains("/scoreboard?dates=20261129") })
        assertEquals("7–10", w.spurs.bigText)
        w.stop()
    }

    @Test
    fun atTipOffItLooksAtOnceNotHalfAnHourLater() {
        // Asked five minutes before tip-off: fresh, but the game's begun, so it's asked again at once.
        clock = tipOff - 5 * 60_000L
        val w = widgets()
        w.start()
        assertEquals("3:00", w.spurs.bigText)
        clock = tipOff + 2 * 60_000L
        w.tickNow()
        assertEquals("7–10", w.spurs.bigText)
        w.stop()
    }

    @Test
    fun theFirstLookOfTheDayFindsAGameInPlayEvenIfWhatsKeptIsFresh() {
        // What an older Mango kept a few minutes ago: the team feed already on the next game, no game for today known.
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        app.getSharedPreferences("home_widgets", android.content.Context.MODE_PRIVATE).edit()
            .putString("spurs", String(fixture("espn_sa_after_tipoff.json")))
            .putLong("spurs_at", tipOff + 10 * 60_000L)
            .apply()
        clock = tipOff + 15 * 60_000L
        val w = widgets()
        w.start()
        assertEquals("7–10", w.spurs.bigText)
        w.stop()
    }
}
