package com.mangoscreencast.tv.ui.home

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** Home's widgets row: each widget shown when it's on and WidgetData has it fresh, redrawn as it changes, never focused. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class HomeWidgetsTest {
    private val chicago = TimeZone.getTimeZone("America/Chicago")
    private val twoThirty = Calendar.getInstance(chicago).apply { clear(); set(2026, Calendar.NOVEMBER, 29, 14, 30) }.timeInMillis
    private var clock = twoThirty
    private val tipOff = twoThirty + 30 * 60_000L
    private var online = true

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("home/$name")!!.readBytes()
    private val png = ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    @Before
    fun answers() {
        WidgetData.worker = Executor { it.run() }
        WidgetData.main = Executor { it.run() }
        WidgetData.get = { url ->
            if (!online) throw java.io.IOException("offline")
            when {
                url.startsWith("https://api.open-meteo.com/") -> fixture("openmeteo_sa_full.json")
                url.endsWith("/teams/sa") -> fixture(if (clock >= tipOff) "espn_sa_after_tipoff.json" else "espn_sa_pregame.json")
                url.endsWith("/scoreboard/401910052") -> fixture("espn_event_live.json")
                url.endsWith("/teams/bos") -> fixture("espn_bos.json")
                url.endsWith(".png") -> png
                else -> throw java.io.IOException("no answer for $url")
            }
        }
    }

    @After
    fun reset() = WidgetData.reset()

    private fun widgets(): HomeWidgets {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        WidgetData.of(activity).now = { clock }
        val widgets = HomeWidgets(activity)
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
        WidgetData.forget()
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
    fun redrawnWhenWhatItShowsChanges() {
        val w = widgets()
        w.start()
        assertEquals("3:00", w.spurs.bigText)
        clock = tipOff + 15 * 60_000L
        WidgetData.of(w.context).tickNow()
        assertEquals("Q1 8:25", w.spurs.topText)
        assertEquals("7–10", w.spurs.bigText)
        w.stop()
    }
}
