package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.Application
import android.view.ViewGroup
import com.mangoscreencast.tv.R
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * Home kept quiet under one of the TV's menus drawn as its dock (AppGrid.quiet): the focused app's name goes
 * at once, so the copy of Home put round that dock hasn't it, and comes back as the focus has it after.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class AppGridQuietTest {
    @Before
    fun framesWithTheClock() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
    }

    private fun grid(): AppGrid {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val grid = AppGrid(activity)
        activity.setContentView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        grid.setTiles((0 until 8).map { i ->
            AppleTvCard(activity).apply {
                setTag(R.id.home_tile_key, "t$i")
                contentDescription = "App $i"
            }
        })
        frames(50)
        return grid
    }

    @Test
    fun quietTheFocusedAppsNameGoesAtOnceAndComesBackAfter() {
        val grid = grid()
        grid.tiles[0].requestFocus()
        frames(400)
        assertEquals(1f, grid.title.alpha)
        grid.quiet(true)
        assertEquals("at once, with no frame between", 0f, grid.title.alpha)
        // The focus moves on Home meanwhile: still no name.
        grid.tiles[1].requestFocus()
        frames(400)
        assertEquals(0f, grid.title.alpha)
        grid.quiet(false)
        frames(400)
        assertEquals(1f, grid.title.alpha)
        assertEquals("App 1", grid.title.text.toString())
    }
}
