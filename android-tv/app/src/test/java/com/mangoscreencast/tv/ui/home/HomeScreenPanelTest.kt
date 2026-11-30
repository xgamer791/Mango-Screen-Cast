package com.mangoscreencast.tv.ui.home

import android.app.Application
import android.app.AlertDialog
import android.view.View
import android.view.ViewGroup
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.Settings
import com.mangoscreencast.tv.ui.AppOptionsActivity
import com.mangoscreencast.tv.ui.FrontSettings
import com.mangoscreencast.tv.ui.SettingsMenuActivity
import com.mangoscreencast.tv.ui.frames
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
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** The gear panel's Home Screen tile opens its page: the widgets, the theme, and Remove Apps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class HomeScreenPanelTest {
    private val controller by lazy { Robolectric.buildActivity(SettingsMenuActivity::class.java) }
    private val menu get() = controller.get()

    @Before
    fun framesWithTheClock() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    @After
    fun clear() {
        FrontSettings.clear()
        AppOptionsActivity.deleteHome = null
    }

    private fun open(): SettingsMenuActivity {
        controller.setup()
        frames(SettingsMenuActivity.OPEN_MS + 100)
        return menu
    }

    private fun tiles(): List<View> {
        val grid = menu.findViewById<ViewGroup>(R.id.panel_pages).getChildAt(0) as ViewGroup
        return (0 until grid.childCount).map { grid.getChildAt(it) }
    }

    private fun homeTile() = tiles().first { it.contentDescription == "Home Screen" }
    private fun page(): View = menu.findViewById(R.id.panel_home_page)
    private fun rows(): List<View> {
        val list = menu.findViewById<ViewGroup>(R.id.panel_home_rows)
        return (0 until list.childCount).map { list.getChildAt(it) }.filter { it.isFocusable && it.visibility == View.VISIBLE }
    }
    private fun says() = rows().map { it.contentDescription.toString() }
    private fun row(name: String) = rows().first { it.contentDescription.toString().startsWith(name) }

    /** The widget gallery's widgets, two by two, in reading order. */
    private fun gallery(): List<View> {
        val grid = menu.findViewById<ViewGroup>(R.id.panel_home_gallery)
        return (0 until grid.childCount).map { grid.getChildAt(it) as ViewGroup }
            .flatMap { line -> (0 until line.childCount).map { line.getChildAt(it) } }
            .filter { it.isFocusable }
    }
    private fun widgets() = gallery().map { it.contentDescription.toString() }
    private fun widget(name: String) = gallery().first { it.contentDescription.toString().startsWith(name) }

    @Test
    fun homeScreenOpensItsOwnPageNotTheSleepTimers() {
        open()
        homeTile().performClick()
        assertEquals(View.VISIBLE, page().visibility)
        assertEquals(View.GONE, menu.findViewById<View>(R.id.panel_sleep_page).visibility)
        assertEquals(listOf("Weather, On", "Spurs, On", "ecobee, Off", "Calendar, Off"), widgets())
        assertEquals(listOf("Light, chosen", "Dark", "Remove Apps"), says())
        assertTrue("the focus on the gallery's first widget", gallery()[0].hasFocus() || gallery()[0].isFocused)
    }

    @Test
    fun okTurnsAWidgetOffAndPicksTheTheme() {
        open()
        homeTile().performClick()
        widget("Weather").performClick()
        assertFalse(HomeScreenSettings(menu).weather)
        row("Dark").performClick()
        assertTrue(HomeScreenSettings(menu).dark)
        assertEquals(listOf("Weather, Off", "Spurs, On", "ecobee, Off", "Calendar, Off"), widgets())
        assertEquals(listOf("Light", "Dark, chosen", "Remove Apps"), says())
        widget("Weather").performClick()
        assertTrue(HomeScreenSettings(menu).weather)
    }

    @Test
    fun backLeavesThePageNotThePanel() {
        open()
        homeTile().performClick()
        menu.onBackPressed()
        assertEquals(View.GONE, page().visibility)
        assertEquals(View.VISIBLE, menu.findViewById<View>(R.id.panel_scroll).visibility)
        frames(SettingsMenuActivity.CLOSE_MS + 100)
        assertFalse(menu.isFinishing)
    }

    @Test
    fun removeAppsPicksAndBackReturnsToHomeScreen() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        Settings(app).homeOrder = listOf("page:SPORTS", "page:SEARCH", "shortcut:NEWS")
        open()
        homeTile().performClick()
        row("Remove Apps").performClick()
        assertEquals(listOf("Sports", "Search", "News"), says())
        rows()[0].performClick()
        rows()[2].performClick()
        assertEquals(listOf("Sports, picked", "Search", "News, picked", "Remove 2 Apps"), says())
        menu.onBackPressed()
        assertEquals(View.VISIBLE, page().visibility)
        assertEquals("Weather, On", widgets()[0])
    }

    @Test
    fun removeAsksOnceThenTakesTheTilesOff() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        Settings(app).homeOrder = listOf("page:SPORTS", "page:SEARCH", "shortcut:NEWS")
        val deleted = mutableListOf<String>()
        AppOptionsActivity.deleteHome = { deleted += it }
        open()
        homeTile().performClick()
        row("Remove Apps").performClick()
        rows()[0].performClick()
        rows()[1].performClick()
        row("Remove 2 Apps").performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog() as AlertDialog
        assertEquals("Delete 2 apps?", org.robolectric.Shadows.shadowOf(dialog).title)
        assertTrue(deleted.isEmpty())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        frames(100)
        assertEquals(listOf("page:SPORTS", "page:SEARCH"), deleted)
        assertEquals("back on the Home Screen page", "Weather, On", widgets()[0])
    }
}
