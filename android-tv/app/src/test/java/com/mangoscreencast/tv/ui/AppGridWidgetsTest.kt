package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.Application
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.home.HomeGrid
import com.mangoscreencast.tv.ui.home.HomeGrid.Placed
import com.mangoscreencast.tv.ui.home.WidgetSize
import com.mangoscreencast.tv.ui.home.WidgetSize.LARGE
import com.mangoscreencast.tv.ui.home.WidgetSize.MEDIUM
import com.mangoscreencast.tv.ui.home.WidgetSize.SMALL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import kotlin.math.roundToInt

/**
 * Home's grid with widgets among the apps: each on its cells at its size (a tile 125 × 75 dp), the dock growing up
 * for a widget in the top row with everything in it centred, the rows below where they always are; the name only
 * under a tile; the focus moving to the nearest item each way; scrolling that keeps a tall widget on screen; and
 * Edit Home Screen moving a widget a cell at a time while the apps flow round it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class AppGridWidgetsTest {
    @Before
    fun framesWithTheClock() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
    }

    private val activity: Activity by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }
    private var dropped = 0
    private val dp get() = activity.resources.displayMetrics.density

    private fun card(key: String) = AppleTvCard(activity).apply {
        setTag(R.id.home_tile_key, key)
        contentDescription = key
    }

    /** A widget's card as Home makes one: it grows a little with the focus. */
    private fun widget(key: String, size: WidgetSize, column: Int, row: Int) = AppGrid.Widget(
        card(key).apply {
            focusScaleX = 1.04f
            focusScaleY = 1.04f
        },
        Placed(key, size, column, row),
    )

    /** A grid of `count` apps keyed t0, t1… and `widgets`, laid out on Home's page. */
    private fun grid(count: Int, vararg widgets: AppGrid.Widget): AppGrid {
        val grid = AppGrid(activity)
        activity.setContentView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        grid.setTiles((0 until count).map { card("t$it") }, widgets.toList())
        grid.onDropped = { dropped++ }
        frames(50)
        return grid
    }

    private fun item(grid: AppGrid, key: String) = grid.items.first { HomeTiles.keyOf(it) == key }

    /** Where an item is, in dp: left, top, width, height. */
    private fun box(view: View) = listOf(view.left / dp, view.top / dp, view.width / dp, view.height / dp).map { (it * 2).roundToInt() / 2f }

    /** The dock's top and height in dp (its ends grow out for the item focused at first). */
    private fun dock(grid: AppGrid) = box(grid.dock).let { listOf(it[1], it[3]) }

    private fun x(column: Int) = 45f + column * 149f
    private fun press(grid: AppGrid, code: Int) {
        grid.liftedKey(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0))
        grid.liftedKey(KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0))
    }

    @Test
    fun withoutWidgetsTheDockIsAsItWas() {
        val grid = grid(8)
        assertEquals(listOf(45f, 412f, 125f, 75f), box(grid.tiles[0]))
        assertEquals(listOf(x(1), 542f, 125f, 75f), box(grid.tiles[7]))
        assertEquals(listOf(392f, 115f), dock(grid))
    }

    @Test
    fun weatherMediumAndSpursSmallInTheDockAsTheMockup() {
        val grid = grid(14, widget("widget:WEATHER", MEDIUM, 0, 0), widget("widget:SPURS", SMALL, 2, 0))
        // The dock grows up to the widgets' height and 20 dp round them; its bottom stays where it was.
        assertEquals(listOf(342f, 165f), dock(grid))
        assertEquals(listOf(x(0), 362f, 274f, 125f), box(item(grid, "widget:WEATHER")))
        assertEquals(listOf(x(2), 362f, 125f, 125f), box(item(grid, "widget:SPURS")))
        // The dock's apps centred in its height, beside them.
        assertEquals(listOf(x(3), 387f, 125f, 75f), box(item(grid, "t0")))
        assertEquals(listOf(x(5), 387f, 125f, 75f), box(item(grid, "t2")))
        // The rows below never move.
        assertEquals(listOf(x(0), 542f, 125f, 75f), box(item(grid, "t3")))
        assertEquals(listOf(x(0), 672f, 125f, 75f), box(item(grid, "t9")))
        // Reading order: the widgets where their corners are.
        assertEquals(listOf("widget:WEATHER", "widget:SPURS", "t0", "t1", "t2", "t3"), grid.items.take(6).map { HomeTiles.keyOf(it) })
        assertEquals((0 until 14).map { "t$it" }, grid.tiles.map { HomeTiles.keyOf(it) })
    }

    @Test
    fun theDockIsAsTallAsItsTallestWidget() {
        for ((size, top) in listOf(SMALL to 342f, MEDIUM to 342f, LARGE to 212f)) {
            val grid = grid(8, widget("widget:SPURS", size, 0, 0))
            val tall = size.heightDp + 40f
            assertEquals(size.name, listOf(top, tall), dock(grid))
            assertEquals(size.name, top + 20f, box(item(grid, "widget:SPURS"))[1])
            assertEquals(size.name, top + 20f + (size.heightDp - 75f) / 2f, box(item(grid, "t0"))[1])
            // A Large in the dock takes its row alone: the next row's apps are where they always are.
            assertEquals(size.name, 542f, box(grid.tiles.first { (it.top / dp).roundToInt() > 500 })[1])
        }
    }

    @Test
    fun widgetsInTheRowsSitOnTheirRowsTop() {
        val grid = grid(14, widget("widget:WEATHER", LARGE, 0, 1), widget("widget:SPURS", MEDIUM, 2, 2))
        assertEquals(listOf(392f, 115f), dock(grid))
        assertEquals(listOf(x(0), 542f, 274f, 255f), box(item(grid, "widget:WEATHER")))
        assertEquals(listOf(x(2), 672f, 274f, 125f), box(item(grid, "widget:SPURS")))
        // The mockup's rows: YouTube beside Weather, RetroArch beside the Spurs, then News under them all.
        assertEquals(listOf(x(2), 542f), box(item(grid, "t6")).take(2))
        assertEquals(listOf(x(4), 672f), box(item(grid, "t10")).take(2))
        assertEquals(listOf(x(0), 802f), box(item(grid, "t12")).take(2))
    }

    @Test
    fun theNameShowsUnderTilesOnly() {
        val grid = grid(8, widget("widget:WEATHER", MEDIUM, 0, 0))
        item(grid, "t0").requestFocus()
        frames(400)
        assertEquals("t0", grid.title.text.toString())
        assertEquals(1f, grid.title.alpha, 0.01f)
        item(grid, "widget:WEATHER").requestFocus()
        frames(400)
        assertEquals(0f, grid.title.alpha, 0.01f)
        assertSame(item(grid, "widget:WEATHER"), grid.focusedItem)
        assertEquals("a widget isn't one of the tiles", -1, grid.focused)
    }

    @Test
    fun aFocusedWidgetGrowsALittleAndLiftsOnItsShadow() {
        val grid = grid(8, widget("widget:WEATHER", MEDIUM, 0, 0))
        val weather = item(grid, "widget:WEATHER") as AppleTvCard
        weather.requestFocus()
        frames(AppleTv.FOCUS_IN_MS + 100)
        assertEquals(1.04f, weather.scaleX, 0.001f)
        assertEquals(1f, weather.light, 0.001f)
    }

    @Test
    fun theFocusGoesToTheNearestItemEachWay() {
        val grid = grid(14, widget("widget:WEATHER", MEDIUM, 0, 0), widget("widget:SPURS", SMALL, 2, 0))
        fun next(from: String, direction: Int) = HomeTiles.keyOf(item(grid, from).focusSearch(direction)!!)
        assertEquals("widget:SPURS", next("widget:WEATHER", View.FOCUS_RIGHT))
        assertEquals("t0", next("widget:SPURS", View.FOCUS_RIGHT))
        assertEquals("widget:SPURS", next("t0", View.FOCUS_LEFT))
        assertEquals("widget:WEATHER", next("widget:SPURS", View.FOCUS_LEFT))
        // Up from the row under them: onto the widget above.
        assertEquals("widget:WEATHER", next("t3", View.FOCUS_UP))
        assertEquals("widget:WEATHER", next("t4", View.FOCUS_UP))
        assertEquals("widget:SPURS", next("t5", View.FOCUS_UP))
        assertEquals("t0", next("t6", View.FOCUS_UP))
        // Down from them: into the row under them.
        assertTrue(next("widget:WEATHER", View.FOCUS_DOWN) in setOf("t3", "t4"))
        assertEquals("t5", next("widget:SPURS", View.FOCUS_DOWN))
    }

    @Test
    fun theFocusGoesInAndOutOfALargeInTheRows() {
        val grid = grid(14, widget("widget:WEATHER", LARGE, 0, 1), widget("widget:SPURS", MEDIUM, 2, 2))
        fun next(from: String, direction: Int) = HomeTiles.keyOf(item(grid, from).focusSearch(direction)!!)
        assertEquals("widget:WEATHER", next("t0", View.FOCUS_DOWN))
        assertEquals("widget:WEATHER", next("t6", View.FOCUS_LEFT))
        assertEquals("widget:WEATHER", next("widget:SPURS", View.FOCUS_LEFT))
        assertEquals("widget:WEATHER", next("t12", View.FOCUS_UP))
        assertEquals("t6", next("widget:SPURS", View.FOCUS_UP))
        assertEquals("t12", next("widget:WEATHER", View.FOCUS_DOWN))
    }

    @Test
    fun aFocusedLargeIsScrolledWhollyOnScreen() {
        val grid = grid(20, widget("widget:WEATHER", LARGE, 0, 2))
        val large = item(grid, "widget:WEATHER")
        // A tile in row 2 needs only the dock at the top; the Large's bottom needs a row more.
        assertEquals((AppGrid.GRID_SCROLL * dp).roundToInt(), grid.scrollFor(2))
        assertEquals(((AppGrid.GRID_SCROLL + AppleTv.ROW_PITCH) * dp).roundToInt(), grid.scrollFor(large))
        large.requestFocus()
        frames(AppGrid.GLIDE_MS + 200)
        assertEquals(grid.scrollFor(large), grid.scrollY)
        val grown = large.height * (1f + large.focusScaleY) / 2f
        assertTrue("its grown bottom above the safe area", large.top - grid.scrollY + grown <= grid.height - AppGrid.BOTTOM_SAFE * dp)
        assertTrue("its top on screen", large.top - grid.scrollY >= 0)
        assertEquals("the dock's widgets need no scrolling", 0, grid.scrollFor(item(grid, "t0")))
    }

    @Test
    fun scrolledIntoTheRowsAGrownDockIsWhollyOnScreen() {
        // The dock with no widget in it, scrolled to row 1: its top where Apple TV's is.
        val plain = grid(20)
        val plainTop = plain.dock.top - plain.scrollFor(1)
        val grid = grid(20, widget("widget:WEATHER", MEDIUM, 0, 0))
        assertEquals("grown for the widget, its top at the same place", plainTop, grid.dock.top - grid.scrollFor(1))
        assertTrue("none of it off the screen", grid.dock.top - grid.scrollFor(1) >= 0)
    }

    @Test
    fun widgetsAboveTheDockSitOnTheWallpaperUnderTheTime() {
        // The dock grown 50 dp for the Medium in it (its top at 342): row -1's bottom 24 dp over it, row -2's a row up.
        val grid = grid(8, widget("widget:WEATHER", MEDIUM, 0, 0), widget("widget:SPURS", SMALL, 3, -1), widget("widget:NEWS", SMALL, 5, -2))
        assertEquals(listOf(342f, 165f), dock(grid))
        assertEquals(listOf(x(3), 193f, 125f, 125f), box(item(grid, "widget:SPURS")))
        assertEquals(listOf(x(5), 63f, 125f, 125f), box(item(grid, "widget:NEWS")))
        assertTrue("under the time", item(grid, "widget:NEWS").top / dp >= HomeGrid.UNDER_THE_TIME)
        assertEquals("the apps start in the dock", listOf(x(2), 387f), box(item(grid, "t0")).take(2))
        // A Large above a dock of icons: its bottom 24 dp over the dock's top (392).
        val large = grid(8, widget("widget:WEATHER", LARGE, 0, -2))
        assertEquals(listOf(45f, 113f, 274f, 255f), box(item(large, "widget:WEATHER")))
        assertEquals(listOf(392f, 115f), dock(large))
        assertEquals("nothing above the dock scrolls the grid", 0, large.scrollFor(item(large, "widget:WEATHER")))
    }

    @Test
    fun aWidgetAtTheDocksEndGrowsTheDockThatWay() {
        val grid = grid(8, widget("widget:WEATHER", MEDIUM, 4, 0))
        val right = grid.dock.right
        item(grid, "widget:WEATHER").requestFocus()
        frames(AppleTv.FOCUS_IN_MS + 100)
        assertEquals(right + AppleTv.DOCK_EDGE_GROWTH * dp, grid.dock.right.toFloat(), 1f)
        item(grid, "t0").requestFocus()
        frames(AppleTv.FOCUS_IN_MS + 100)
        assertEquals("t0 is at the dock's left end", right.toFloat(), grid.dock.right.toFloat(), 1f)
    }

    @Test
    fun aLiftedWidgetMovesACellAtATimeAndTheAppsFlowRoundIt() {
        val grid = grid(14, widget("widget:WEATHER", MEDIUM, 0, 0), widget("widget:SPURS", SMALL, 2, 0))
        val spurs = item(grid, "widget:SPURS")
        grid.lift(spurs)
        assertSame(spurs, grid.liftedItem)
        assertTrue(spurs.isFocused)
        assertEquals("only an app's place among the tiles", -1, grid.lifted)
        press(grid, KeyEvent.KEYCODE_DPAD_RIGHT)
        frames(16)
        assertEquals(Placed("widget:SPURS", SMALL, 3, 0), grid.widgets[1].placed)
        // t0 took its old cell and springs there from where it was.
        assertEquals(listOf(x(2), 387f), box(item(grid, "t0")).take(2))
        assertNotEquals(0f, item(grid, "t0").translationX)
        frames(AppGrid.MOVE_MS + 100)
        assertEquals(0f, item(grid, "t0").translationX, 0f)
        // Up out of the dock onto the wallpaper above it, and back down. Left past the Medium: the cell before
        // it is the edge's.
        press(grid, KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(Placed("widget:SPURS", SMALL, 3, -1), grid.widgets[1].placed)
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(Placed("widget:SPURS", SMALL, 3, 0), grid.widgets[1].placed)
        press(grid, KeyEvent.KEYCODE_DPAD_LEFT)
        press(grid, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(Placed("widget:SPURS", SMALL, 2, 0), grid.widgets[1].placed)
        // Down a row; the dock's apps flow into the cell it left.
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        frames(16)
        assertEquals(Placed("widget:SPURS", SMALL, 2, 1), grid.widgets[1].placed)
        assertEquals(listOf(x(2), 387f), box(item(grid, "t0")).take(2))
        grid.liftedKey(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        assertEquals(1, dropped)
        assertEquals(null, grid.liftedItem)
        assertEquals("the apps keep their order", (0 until 14).map { "t$it" }, grid.tiles.map { HomeTiles.keyOf(it) })
    }

    @Test
    fun aWidgetMovedOutOfTheDockShrinksTheDockBackAndGoesNoFurtherThanARowPastTheApps() {
        val grid = grid(8, widget("widget:WEATHER", MEDIUM, 0, 0))
        grid.lift(item(grid, "widget:WEATHER"))
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        frames(AppGrid.MOVE_MS + 100)
        assertEquals(listOf(392f, 115f), dock(grid))
        assertEquals(Placed("widget:WEATHER", MEDIUM, 0, 1), grid.widgets[0].placed)
        // The 8 apps take the dock and two cells of row 1; the widget can go to row 2 and no further.
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(Placed("widget:WEATHER", MEDIUM, 0, 2), grid.widgets[0].placed)
        // Right as far as the columns go.
        repeat(6) { press(grid, KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertEquals(Placed("widget:WEATHER", MEDIUM, 4, 2), grid.widgets[0].placed)
    }

    @Test
    fun aLiftedWidgetJigglesAndSettlesAsATileDoes() {
        val grid = grid(8, widget("widget:WEATHER", LARGE, 0, 1))
        val weather = item(grid, "widget:WEATHER")
        grid.lift(weather)
        var turned = 0f
        repeat(20) {
            frames(16)
            turned = maxOf(turned, kotlin.math.abs(weather.rotation))
        }
        assertTrue(turned > 0.5f)
        press(grid, KeyEvent.KEYCODE_BACK)
        frames(AppGrid.MOVE_MS + 100)
        assertEquals(0f, weather.rotation, 0f)
        assertFalse(grid.liftedKey(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0)))
    }

    @Test
    fun anAppLiftedAmongWidgetsMovesThroughHomesOrderAsBefore() {
        val grid = grid(14, widget("widget:WEATHER", MEDIUM, 0, 0), widget("widget:SPURS", SMALL, 2, 0))
        grid.lift(0)
        press(grid, KeyEvent.KEYCODE_DPAD_RIGHT)
        frames(16)
        assertEquals(listOf("t1", "t0"), grid.tiles.take(2).map { HomeTiles.keyOf(it) })
        assertEquals(1, grid.lifted)
        assertEquals(listOf(x(4), 387f), box(item(grid, "t0")).take(2))
        assertEquals(Placed("widget:WEATHER", MEDIUM, 0, 0), grid.widgets[0].placed)
    }
}
