package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mangoscreencast.tv.Settings
import com.mangoscreencast.tv.ui.home.HomeGrid.Placed
import com.mangoscreencast.tv.ui.home.HomeScreenSettings
import com.mangoscreencast.tv.ui.home.HomeScreenSettings.Widget
import com.mangoscreencast.tv.ui.home.WidgetCard
import com.mangoscreencast.tv.ui.home.WidgetData
import com.mangoscreencast.tv.ui.home.WidgetSize
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The widgets on Home's grid as HomeTiles fills it: an item each for those that are on, keyed widget:WEATHER and
 * widget:SPURS, at their saved sizes and cells; Home's order holds the apps only; OK on one opens its page and
 * holding OK its options; and Home keeps where they're left.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class HomeTilesWidgetsTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val dp = activity.resources.displayMetrics.density
    private val opened = mutableListOf<Widget>()
    private val held = mutableListOf<String>()

    @After
    fun reset() = WidgetData.reset()

    private fun grid(saved: List<String> = emptyList()): AppGrid {
        val grid = AppGrid(activity)
        activity.setContentView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        HomeTiles.fill(grid, emptyList(), HomeTiles.Actions(
            widget = { opened += it },
            widgetHeld = { widget, key -> held += "${widget.name} $key" },
        ), saved, widgets = HomeScreenSettings(activity).shown())
        return grid
    }

    private fun texts(view: View): List<String> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOfNotNull(view.text.toString().takeIf { it.isNotEmpty() })
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test
    fun theWidgetsThatAreOnAreItemsKeyedByWhatTheyAre() {
        val grid = grid()
        assertEquals(listOf("widget:WEATHER", "widget:SPURS"), grid.widgets.map { HomeTiles.keyOf(it.card) })
        assertEquals(listOf(Placed("widget:WEATHER", WidgetSize.MEDIUM, 0, -2), Placed("widget:SPURS", WidgetSize.SMALL, 2, -2)), grid.widgets.map { it.placed })
        assertEquals(listOf("widget:WEATHER", "widget:SPURS"), grid.items.take(2).map(HomeTiles::keyOf))
        assertTrue(grid.tiles.none { HomeTiles.keyOf(it)!!.startsWith("widget:") })
        HomeScreenSettings(activity).weather = false
        assertEquals(listOf("widget:SPURS"), grid().widgets.map { it.placed.key })
    }

    @Test
    fun homesOrderHoldsAppsOnly() {
        val grid = grid(saved = listOf("widget:WEATHER", "page:SPORTS", "widget:SPURS", "shortcut:NEWS"))
        assertEquals(listOf("page:SPORTS", "shortcut:NEWS"), grid.tiles.take(2).map(HomeTiles::keyOf))
        HomeTiles.keep(grid)
        assertTrue(Settings(activity).homeOrder.none { it.startsWith("widget:") })
        assertEquals(grid.tiles.map(HomeTiles::keyOf), Settings(activity).homeOrder)
    }

    @Test
    fun eachWidgetAtItsSavedSizeAndCell() {
        HomeScreenSettings(activity).save(Placed("widget:WEATHER", WidgetSize.LARGE, 0, 1))
        HomeScreenSettings(activity).save(Placed("widget:SPURS", WidgetSize.MEDIUM, 2, 2))
        val grid = grid()
        val weather = grid.widgets[0].card as WidgetCard
        assertEquals(WidgetSize.LARGE, weather.size)
        assertEquals(Widget.WEATHER, weather.widget)
        grid.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        grid.layout(0, 0, 1920, 1080)
        assertEquals(listOf(45f, 542f, 274f, 255f), listOf(weather.left / dp, weather.top / dp, weather.width / dp, weather.height / dp))
        assertEquals(WidgetSize.MEDIUM, (grid.widgets[1].card as WidgetCard).size)
    }

    @Test
    fun okOpensAWidgetsPageAndHoldingOkItsOptions() {
        val grid = grid()
        grid.widgets[1].card.performClick()
        assertEquals(listOf(Widget.SPURS), opened)
        grid.widgets[0].card.performLongClick()
        assertEquals(listOf("WEATHER widget:WEATHER"), held)
    }

    @Test
    fun aWidgetsCardTakesTheFocusAsAnIconDoesButKeepsItsSizeAndHasNoEdgeOfItsOwn() {
        val card = grid().widgets[0].card as WidgetCard
        assertTrue(card.isFocusable)
        assertFalse(card.edged)
        assertEquals("every widget of a size the same size, focused or not", 1f, card.focusScaleX, 0f)
        assertEquals(1f, card.focusScaleY, 0f)
        assertEquals(21 * dp, card.cornerRadius(), 0.01f)
        assertTrue("its glass fills it", card.glass.parent === card)
        assertFalse(card.glass.isFocusable)
    }

    @Test
    fun withNothingFreshItSaysItsUpdating() {
        val grid = grid()
        assertEquals(listOf("San Antonio", "Updating…"), texts(grid.widgets[0].card))
        assertEquals(listOf("Spurs", "Updating…"), texts(grid.widgets[1].card))
    }

    @Test
    fun homeKeepsWhereTheWidgetsAreLeft() {
        val grid = grid()
        grid.lift(grid.widgets[1].card)
        grid.move(HomeOrder.Direction.DOWN)
        grid.drop()
        HomeTiles.keep(grid)
        assertEquals(Placed("widget:SPURS", WidgetSize.SMALL, 2, -1), HomeScreenSettings(activity).placed(Widget.SPURS))
        assertEquals(Placed("widget:WEATHER", WidgetSize.MEDIUM, 0, -2), HomeScreenSettings(activity).placed(Widget.WEATHER))
    }
}
