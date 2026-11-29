package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.Application
import android.view.KeyEvent
import android.view.ViewGroup
import com.mangoscreencast.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import kotlin.math.abs

/**
 * Edit Home Screen on Home's grid, as on tvOS 26.5's Home: a lifted tile takes the arrows, the tiles it passes
 * take its old places, OK or Back sets it down (its release doing nothing else), it jiggles while lifted and
 * comes back to rest once set down, and the remote's other keys (the volume) still work.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class AppGridEditTest {
    @Before
    fun framesWithTheClock() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
    }

    private var dropped = 0

    /** A grid of `count` tiles keyed t0, t1…, six across as Home's. */
    private fun grid(count: Int): AppGrid {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val grid = AppGrid(activity)
        activity.setContentView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        grid.setTiles((0 until count).map { i ->
            AppleTvCard(activity).apply {
                setTag(R.id.home_tile_key, "t$i")
                contentDescription = "t$i"
            }
        })
        grid.onDropped = { dropped++ }
        frames(50)
        return grid
    }

    private fun keys(grid: AppGrid) = grid.tiles.map { HomeTiles.keyOf(it) }

    private fun key(grid: AppGrid, code: Int, action: Int = KeyEvent.ACTION_DOWN, repeat: Int = 0) =
        grid.liftedKey(KeyEvent(0, 0, action, code, repeat))

    private fun press(grid: AppGrid, code: Int) {
        key(grid, code)
        key(grid, code, KeyEvent.ACTION_UP)
    }

    @Test
    fun downTakesALiftedTileOutOfTheDockRowAndTheNextRowsFirstComesUp() {
        // tvOS: Alpha, second in the dock, went down a row; Foxtrot came up into the dock's last place.
        val grid = grid(11)
        grid.lift(1)
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(listOf("t0", "t2", "t3", "t4", "t5", "t6", "t7", "t1", "t8", "t9", "t10"), keys(grid))
        assertEquals(7, grid.lifted)
        assertTrue(grid.tiles[7].isFocused)
        press(grid, KeyEvent.KEYCODE_DPAD_UP)
        assertEquals((0 until 11).map { "t$it" }, keys(grid))
    }

    @Test
    fun theArrowsStopWhereTvosStops() {
        val grid = grid(11)
        grid.lift(6)
        press(grid, KeyEvent.KEYCODE_DPAD_LEFT)
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(6, grid.lifted)
        grid.drop()
        grid.lift(5)
        press(grid, KeyEvent.KEYCODE_DPAD_RIGHT)
        press(grid, KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(5, grid.lifted)
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(10, grid.lifted)
        assertEquals("t5", HomeTiles.keyOf(grid.tiles[10]))
    }

    @Test
    fun okSetsItDownOnceAndItsReleaseDoesNothingElse() {
        val grid = grid(8)
        grid.lift(2)
        press(grid, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(key(grid, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(-1, grid.lifted)
        assertEquals(1, dropped)
        assertTrue("the release of the OK that set it down", key(grid, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP))
        assertFalse("then OK is Home's again", key(grid, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(listOf("t0", "t1", "t3", "t2", "t4", "t5", "t6", "t7"), keys(grid))
    }

    @Test
    fun backSetsItDownToo() {
        val grid = grid(8)
        grid.lift(0)
        assertTrue(key(grid, KeyEvent.KEYCODE_BACK))
        assertTrue(key(grid, KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_UP))
        assertEquals(-1, grid.lifted)
        assertEquals(1, dropped)
    }

    @Test
    fun theOkStillHeldFromTheLiftDoesntSetItDown() {
        val grid = grid(8)
        grid.lift(3)
        assertTrue(key(grid, KeyEvent.KEYCODE_DPAD_CENTER, repeat = 30))
        assertTrue(key(grid, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP))
        assertEquals(3, grid.lifted)
    }

    @Test
    fun playPauseDoesNothingAndTheVolumeStillWorks() {
        val grid = grid(8)
        grid.lift(3)
        assertTrue(key(grid, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertFalse(key(grid, KeyEvent.KEYCODE_VOLUME_UP))
        assertEquals(3, grid.lifted)
    }

    @Test
    fun itJigglesAsTvosDoesAndComesBackToRestWhenSetDown() {
        val grid = grid(8)
        grid.lift(1)
        val tile = grid.tiles[1]
        val most = Math.toDegrees(0.02820452).toFloat()
        var turned = 0f
        repeat(30) {
            frames(16)
            assertTrue(abs(tile.rotation) <= most + 0.001f)
            turned = maxOf(turned, abs(tile.rotation))
        }
        assertTrue("it turns", turned > most / 2)
        grid.drop()
        frames(AppGrid.MOVE_MS + 100)
        assertEquals(0f, tile.rotation, 0f)
        assertEquals(0f, tile.translationX, 0f)
        assertEquals(0f, tile.translationY, 0f)
    }

    @Test
    fun aMovesCurvesEndWhereTvosEndsThem() {
        assertEquals(0.5f, AppGrid.glideCurve(0.5f), 0.001f)
        // The spring, critically damped with a 0.3 s response, is 98.6% of the way at 0.3 s, when it's cut off.
        assertEquals(0.9864f, AppGrid.springCurve(1f), 0.001f)
        assertEquals(0f, AppGrid.springCurve(0f), 0f)
    }
}
