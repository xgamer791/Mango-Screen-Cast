package com.mangoscreencast.tv.ui.home

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mangoscreencast.tv.ui.AppGrid
import com.mangoscreencast.tv.ui.HomeTiles
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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

/**
 * Home's widgets on its grid, from WidgetData: each that's on shows its answers, what's kept shows at once and
 * says Updating… once it's old, each is drawn again in place as what it shows changes, and their glass takes
 * the theme's veil.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class GridWidgetsTest {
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

    private fun home(): Pair<AppGrid, GridWidgets> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        WidgetData.of(activity).now = { clock }
        val grid = AppGrid(activity)
        activity.setContentView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        HomeTiles.fill(grid, emptyList(), HomeTiles.Actions(), widgets = HomeScreenSettings(activity).shown())
        return grid to GridWidgets(grid)
    }

    private fun texts(view: View): List<String> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOfNotNull(view.text.toString().takeIf { it.isNotEmpty() })
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun weather(grid: AppGrid) = texts(grid.widgets.first { it.placed.key == "widget:WEATHER" }.card)
    private fun spurs(grid: AppGrid) = texts(grid.widgets.first { it.placed.key == "widget:SPURS" }.card)

    @Test
    fun bothWidgetsFromTheirAnswers() {
        val (grid, widgets) = home()
        widgets.start()
        assertTrue(weather(grid).containsAll(listOf("San Antonio", "65°", "Overcast")))
        assertEquals(listOf("Today", "3:00", "PM", "vs Celtics · NBA TV"), spurs(grid))
        widgets.stop()
    }

    @Test
    fun whatsKeptShowsAtOnceAndSaysUpdatingWhenItsOld() {
        home().second.apply { start(); stop() }
        WidgetData.forget()
        online = false
        val (grid, widgets) = home()
        assertTrue("kept from before, shown at once", weather(grid).contains("65°"))
        clock = twoThirty + 4 * 60 * 60_000L
        widgets.show()
        assertEquals(listOf("San Antonio", "Updating…"), weather(grid))
        assertEquals(listOf("Spurs", "Updating…"), spurs(grid))
    }

    @Test
    fun drawnAgainInPlaceWhenWhatItShowsChanges() {
        val (grid, widgets) = home()
        widgets.start()
        val card = grid.widgets[1].card
        assertEquals("3:00", spurs(grid)[1])
        clock = tipOff + 15 * 60_000L
        WidgetData.of(grid.context).tickNow()
        assertSame("the same card, where it was", card, grid.widgets[1].card)
        assertEquals(listOf("Q1 8:25", "7–10"), spurs(grid).take(2))
        widgets.stop()
        assertFalse(WidgetData.of(grid.context).running)
    }

    @Test
    fun theirGlassTakesTheThemesVeil() {
        val (grid, widgets) = home()
        HomeScreenSettings(grid.context).dark = true
        widgets.applySettings()
        assertTrue(grid.widgets.all { (it.card as WidgetCard).glass.shade == GlassTheme.DARK_SHADE })
        HomeScreenSettings(grid.context).dark = false
        widgets.applySettings()
        assertTrue(grid.widgets.all { (it.card as WidgetCard).glass.shade == GlassTheme.LIGHT_WIDGET_SHADE })
    }
}
