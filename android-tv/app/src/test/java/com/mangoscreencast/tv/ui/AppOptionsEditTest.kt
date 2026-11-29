package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.TextView
import com.mangoscreencast.tv.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * Every tile's options start with Edit Home Screen, as tvOS's menu does, News and Mango's own pages included;
 * choosing it lifts the tile, and OK held on 1.5 s from the press that opened the options lifts it with no
 * choosing (tvOS's HBAppCell long press).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class AppOptionsEditTest {
    private val lifted = mutableListOf<String>()

    @After
    fun noHome() {
        AppOptionsActivity.editHome = null
    }

    /** The options of News, as Home opens them while OK is held. */
    private fun openNews(): AppOptionsActivity {
        AppOptionsActivity.editHome = { lifted += it }
        val home = Robolectric.buildActivity(Activity::class.java).setup().get()
        AppOptionsActivity.openTile(home, "News", "shortcut:NEWS")
        val intent: Intent = shadowOf(home).nextStartedActivity
        val options = Robolectric.buildActivity(AppOptionsActivity::class.java, intent).setup().get()
        frames(400)
        return options
    }

    private fun rowNames(options: AppOptionsActivity): List<String> {
        val rows = options.findViewById<LinearLayout>(R.id.options_rows)
        return (0 until rows.childCount).map { rows.getChildAt(it).contentDescription.toString() }
    }

    @Test
    fun newsHasEditHomeScreenAndDeleteApp() {
        val options = openNews()
        assertEquals("News", options.findViewById<TextView>(R.id.options_name).text.toString())
        assertEquals(listOf("Edit Home Screen", "Delete App"), rowNames(options))
    }

    @Test
    fun choosingEditHomeScreenLiftsTheTile() {
        val options = openNews()
        options.findViewById<LinearLayout>(R.id.options_rows).getChildAt(0).performClick()
        assertEquals(listOf("shortcut:NEWS"), lifted)
    }

    @Test
    fun okHeldOnToOneAndAHalfSecondsLiftsTheTile() {
        val options = openNews()
        val down = HELD_FROM
        // The hold that opened the options, still down at 1.4 s, then at 1.5 s.
        assertTrue(options.dispatchKeyEvent(KeyEvent(down, down + 1400, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 20)))
        assertEquals(emptyList<String>(), lifted)
        assertTrue(options.dispatchKeyEvent(KeyEvent(down, down + 1500, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 22)))
        assertEquals(listOf("shortcut:NEWS"), lifted)
    }

    @Test
    fun letGoSoonerTheOptionsStay() {
        val options = openNews()
        val down = HELD_FROM
        assertTrue("the release is the hold's", options.dispatchKeyEvent(KeyEvent(down, down + 600, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        assertEquals(emptyList<String>(), lifted)
        assertTrue("still open", !options.isFinishing)
    }

    private companion object {
        /** When the hold that opened the options began: before they opened (the test clock starts at 100 ms). */
        const val HELD_FROM = 1L
    }
}
