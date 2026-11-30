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

    /** A widget's card as Home makes one: it keeps its size with the focus. */
    private fun widget(key: String, size: WidgetSize, column: Int, row: Int) = AppGrid.Widget(
        card(key).apply {
            focusScaleX = 1f
            focusScaleY = 1f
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
        assertEquals(listOf(x(1), 528f, 125f, 75f), box(grid.tiles[7]))
        assertEquals(listOf(392f, 115f), dock(grid))
    }

    @Test
    fun rowsOfAppsAreAllAsFarApart() {
        val grid = grid(24)
        // The dock's icons end 41 dp over the first row's, and each row of apps is 41 dp over the next.
        val tops = listOf(0, 6, 12, 18).map { box(grid.tiles[it])[1] }
        assertEquals(listOf(412f, 528f, 644f, 760f), tops)
        assertEquals(listOf(41f, 41f, 41f), tops.zipWithNext { above, under -> under - above - AppleTv.ICON_H })
    }

    @Test
    fun onlyARowWithAWidgetKeepsMoreRoomUnderIt() {
        val grid = grid(20, widget("widget:SPURS", MEDIUM, 0, 2))
        // Row 1 is apps alone, so row 2 is 116 dp under it; row 2 holds a widget, 125 dp tall, so row 3 is 130 under.
        assertEquals(listOf(x(0), 644f, 274f, 125f), box(item(grid, "widget:SPURS")))
        assertEquals(listOf(x(2), 644f), box(item(grid, "t12")).take(2))
        assertEquals(listOf(x(0), 774f), box(item(grid, "t16")).take(2))
    }

    @Test
    fun widgetsInTheRowsSitOnTheirRowsTop() {
        val grid = grid(14, widget("widget:WEATHER", LARGE, 0, 1), widget("widget:SPURS", MEDIUM, 2, 2))
        assertEquals(listOf(392f, 115f), dock(grid))
        assertEquals(listOf(x(0), 528f, 274f, 255f), box(item(grid, "widget:WEATHER")))
        assertEquals(listOf(x(2), 658f, 274f, 125f), box(item(grid, "widget:SPURS")))
        // The mockup's rows: YouTube beside Weather, RetroArch beside the Spurs, then News under them all.
        assertEquals(listOf(x(2), 528f), box(item(grid, "t6")).take(2))
        assertEquals(listOf(x(4), 658f), box(item(grid, "t10")).take(2))
        assertEquals(listOf(x(0), 788f), box(item(grid, "t12")).take(2))
    }

    @Test
    fun theNameShowsUnderTilesOnly() {
        val grid = grid(8, widget("widget:WEATHER", MEDIUM, 0, -1))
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
    fun aFocusedWidgetLiftsOnItsShadow() {
        val grid = grid(8, widget("widget:WEATHER", MEDIUM, 0, -1))
        val weather = item(grid, "widget:WEATHER") as AppleTvCard
        weather.requestFocus()
        frames(AppleTv.FOCUS_IN_MS + 100)
        assertEquals(1f, weather.light, 0.001f)
    }

    @Test
    fun theFirstTimeTheWidgetsSitUnderTheTimeAndTheDocksAllApps() {
        val grid = grid(14, widget("widget:WEATHER", MEDIUM, 0, -2), widget("widget:SPURS", SMALL, 2, -2))
        // On the wallpaper, 16 dp under the time; the dock as it always was.
        assertEquals(listOf(392f, 115f), dock(grid))
        assertEquals(listOf(x(0), 64f, 274f, 125f), box(item(grid, "widget:WEATHER")))
        assertEquals(listOf(x(2), 64f, 125f, 125f), box(item(grid, "widget:SPURS")))
        assertEquals((0..5).map { listOf(x(it), 412f) }, (0..5).map { box(item(grid, "t$it")).take(2) })
        assertEquals(listOf(x(0), 528f), box(item(grid, "t6")).take(2))
        // Reading order: the widgets first, as they're highest.
        assertEquals(listOf("widget:WEATHER", "widget:SPURS", "t0", "t1"), grid.items.take(4).map { HomeTiles.keyOf(it) })
        assertEquals((0 until 14).map { "t$it" }, grid.tiles.map { HomeTiles.keyOf(it) })
    }

    @Test
    fun aWidgetSavedInTheDockGoesJustAboveItAndTheDockStaysAllApps() {
        for (size in listOf(SMALL, MEDIUM)) {
            val grid = grid(8, widget("widget:SPURS", size, 0, 0))
            assertEquals(size.name, Placed("widget:SPURS", size, 0, -1), grid.widgets[0].placed)
            assertEquals(size.name, listOf(392f, 115f), dock(grid))
            assertEquals(size.name, listOf(x(0), 412f), box(item(grid, "t0")).take(2))
        }
        // A Large: under the dock is nearer than two rows up.
        val large = grid(8, widget("widget:SPURS", LARGE, 0, 0))
        assertEquals(Placed("widget:SPURS", LARGE, 0, 1), large.widgets[0].placed)
        assertEquals(listOf(392f, 115f), dock(large))
    }

    @Test
    fun widgetsAboveTheDockSitOnTheWallpaperUnderTheTime() {
        val grid = grid(8, widget("widget:SPURS", SMALL, 3, -1), widget("widget:NEWS", SMALL, 5, -2))
        // The rows hang from the time: row -2 16 dp under it, row -1 a row (130 dp) lower, 73 dp over the dock.
        assertEquals(listOf(x(3), 194f, 125f, 125f), box(item(grid, "widget:SPURS")))
        assertEquals("a row up", listOf(x(5), 64f, 125f, 125f), box(item(grid, "widget:NEWS")))
        assertEquals("under the time", HomeGrid.UNDER_THE_TIME, item(grid, "widget:NEWS").top / dp, 0.5f)
        // A Large above the dock takes both rows.
        val large = grid(8, widget("widget:WEATHER", LARGE, 0, -2))
        assertEquals(listOf(45f, 64f, 274f, 255f), box(item(large, "widget:WEATHER")))
        assertEquals("nothing above the dock scrolls the grid", 0, large.scrollFor(item(large, "widget:WEATHER")))
    }

    @Test
    fun theFocusGoesToTheNearestItemEachWay() {
        val grid = grid(14, widget("widget:WEATHER", MEDIUM, 0, -1), widget("widget:SPURS", SMALL, 2, -1))
        fun next(from: String, direction: Int) = HomeTiles.keyOf(item(grid, from).focusSearch(direction)!!)
        assertEquals("widget:SPURS", next("widget:WEATHER", View.FOCUS_RIGHT))
        assertEquals("widget:WEATHER", next("widget:SPURS", View.FOCUS_LEFT))
        // Up from the dock: onto the widget above.
        assertEquals("widget:WEATHER", next("t0", View.FOCUS_UP))
        assertEquals("widget:WEATHER", next("t1", View.FOCUS_UP))
        assertEquals("widget:SPURS", next("t2", View.FOCUS_UP))
        // Down from them: into the dock under them.
        assertTrue(next("widget:WEATHER", View.FOCUS_DOWN) in setOf("t0", "t1"))
        assertEquals("t2", next("widget:SPURS", View.FOCUS_DOWN))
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
        // A tile in row 2 needs only the dock at the top; the Large's bottom needs a row more: row 1, of apps alone.
        assertEquals((AppGrid.GRID_SCROLL * dp).roundToInt(), grid.scrollFor(2))
        assertEquals(((AppGrid.GRID_SCROLL + AppleTv.UNDER_DOCK_PITCH) * dp).roundToInt(), grid.scrollFor(large))
        large.requestFocus()
        frames(AppGrid.GLIDE_MS + 200)
        assertEquals(grid.scrollFor(large), grid.scrollY)
        val grown = large.height * (1f + large.focusScaleY) / 2f
        assertTrue("its grown bottom above the safe area", large.top - grid.scrollY + grown <= grid.height - AppGrid.BOTTOM_SAFE * dp)
        assertTrue("its top on screen", large.top - grid.scrollY >= 0)
        assertEquals("the dock's widgets need no scrolling", 0, grid.scrollFor(item(grid, "t0")))
    }

    @Test
    fun aLiftedWidgetMovesACellAtATimeJumpingOverTheDock() {
        val grid = grid(14, widget("widget:WEATHER", MEDIUM, 0, -1), widget("widget:SPURS", SMALL, 2, -1))
        val spurs = item(grid, "widget:SPURS")
        grid.lift(spurs)
        assertSame(spurs, grid.liftedItem)
        assertTrue(spurs.isFocused)
        assertEquals("only an app's place among the tiles", -1, grid.lifted)
        press(grid, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(Placed("widget:SPURS", SMALL, 3, -1), grid.widgets[1].placed)
        press(grid, KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(Placed("widget:SPURS", SMALL, 3, -2), grid.widgets[1].placed)
        press(grid, KeyEvent.KEYCODE_DPAD_UP)
        assertEquals("not above the top row", Placed("widget:SPURS", SMALL, 3, -2), grid.widgets[1].placed)
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        frames(16)
        // Over the dock into row 1: the apps there flow round it and spring to their new cells.
        assertEquals(Placed("widget:SPURS", SMALL, 3, 1), grid.widgets[1].placed)
        assertEquals(listOf(x(4), 528f), box(item(grid, "t9")).take(2))
        assertNotEquals(0f, item(grid, "t9").translationX)
        frames(AppGrid.MOVE_MS + 100)
        assertEquals(0f, item(grid, "t9").translationX, 0f)
        assertEquals("the dock's apps never move", listOf(x(3), 412f), box(item(grid, "t3")).take(2))
        // Back up over the dock.
        press(grid, KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(Placed("widget:SPURS", SMALL, 3, -1), grid.widgets[1].placed)
        grid.liftedKey(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        assertEquals(1, dropped)
        assertEquals(null, grid.liftedItem)
        assertEquals("the apps keep their order", (0 until 14).map { "t$it" }, grid.tiles.map { HomeTiles.keyOf(it) })
    }

    @Test
    fun aWidgetUnderTheDockGoesNoFurtherThanARowPastTheApps() {
        val grid = grid(8, widget("widget:WEATHER", MEDIUM, 0, -1))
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
        val grid = grid(14, widget("widget:WEATHER", MEDIUM, 0, -1), widget("widget:SPURS", SMALL, 2, 1))
        grid.lift(0)
        press(grid, KeyEvent.KEYCODE_DPAD_RIGHT)
        frames(16)
        assertEquals(listOf("t1", "t0"), grid.tiles.take(2).map { HomeTiles.keyOf(it) })
        assertEquals(1, grid.lifted)
        assertEquals(listOf(x(1), 412f), box(item(grid, "t0")).take(2))
        assertEquals(Placed("widget:WEATHER", MEDIUM, 0, -1), grid.widgets[0].placed)
        assertEquals(Placed("widget:SPURS", SMALL, 2, 1), grid.widgets[1].placed)
    }
}
