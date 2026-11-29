package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.Application
import android.view.ViewGroup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** On Home, only the Asus ROG tile's eye breathes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class HomeTilesAuraTest {
    @Test
    fun onlyTheAsusRogEyeBreathes() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val grid = AppGrid(activity)
        activity.setContentView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        HomeTiles.fill(grid, emptyList(), HomeTiles.Actions())
        val byKey = grid.tiles.associateBy { HomeTiles.keyOf(it) }
        assertTrue(breathes(byKey.getValue(HomeTiles.key(HomeTiles.Shortcut.MOONLIGHT))))
        for (other in listOf(HomeTiles.Shortcut.NEWS, HomeTiles.Shortcut.EMULATION))
            assertFalse(other.name, breathes(byKey.getValue(HomeTiles.key(other))))
    }

    /** Whether anything in `view` is a breathing eye. */
    private fun breathes(view: android.view.View): Boolean =
        view is AuraEyeView || (view is ViewGroup && (0 until view.childCount).any { breathes(view.getChildAt(it)) })
}
