package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.home.HomeGrid.Placed
import com.mangoscreencast.tv.ui.home.HomeScreenSettings
import com.mangoscreencast.tv.ui.home.HomeScreenSettings.Widget
import com.mangoscreencast.tv.ui.home.WidgetSize
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * Holding OK on a widget: its options, as grid-edit.png has them. Its name, its three sizes with the one it is
 * ticked, a rule, Edit Home Screen and Remove Widget in Delete App's red. A size saves it (its corner kept if it
 * fits) and Home lays its widgets out again; Edit Home Screen lifts it; Remove Widget turns it off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class AppOptionsWidgetTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val lifted = mutableListOf<String>()
    private var laidOut = 0

    @After
    fun noHome() {
        AppOptionsActivity.editHome = null
        AppOptionsActivity.widgetsHome = null
    }

    private fun sheet(widget: Widget): AppOptionsActivity {
        AppOptionsActivity.editHome = { lifted += it }
        AppOptionsActivity.widgetsHome = { laidOut++ }
        val home = Robolectric.buildActivity(Activity::class.java).setup().get()
        AppOptionsActivity.openWidget(home, widget)
        val intent: Intent = shadowOf(home).nextStartedActivity
        val options = Robolectric.buildActivity(AppOptionsActivity::class.java, intent).setup().get()
        frames(400)
        return options
    }

    private fun children(options: AppOptionsActivity): List<View> {
        val rows = options.findViewById<LinearLayout>(R.id.options_rows)
        return (0 until rows.childCount).map(rows::getChildAt)
    }

    private fun rows(options: AppOptionsActivity) = children(options).filter { it.isFocusable }
    private fun says(options: AppOptionsActivity) = rows(options).map { it.contentDescription.toString() }
    private fun row(options: AppOptionsActivity, name: String) = rows(options).first { it.contentDescription.toString().startsWith(name) }

    private fun images(view: View): List<ImageView> = when (view) {
        is ImageView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { images(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun label(row: View): TextView = (row as ViewGroup).let { r ->
        (0 until r.childCount).map(r::getChildAt).filterIsInstance<LinearLayout>().first().getChildAt(0) as TextView
    }

    @Test
    fun itsNameItsSizesEditHomeScreenAndRemoveWidget() {
        val options = sheet(Widget.SPURS)
        assertEquals("Spurs", options.findViewById<TextView>(R.id.options_name).text.toString())
        assertEquals(View.GONE, options.findViewById<View>(R.id.options_line).visibility)
        assertEquals(listOf("Small, chosen", "Medium", "Large", "Edit Home Screen", "Remove Widget"), says(options))
        // A rule between its sizes and the rest, as the mockup; none under its name.
        val all = children(options)
        assertFalse(all[3].isFocusable)
        assertEquals(View.GONE, options.findViewById<View>(R.id.options_rule).visibility)
        assertEquals("Weather", sheet(Widget.WEATHER).findViewById<TextView>(R.id.options_name).text.toString())
    }

    @Test
    fun theSizeItIsIsTickedWithLucidesCheck() {
        HomeScreenSettings(app).save(Placed("widget:SPURS", WidgetSize.MEDIUM, 2, 0))
        val options = sheet(Widget.SPURS)
        assertEquals(listOf("Small", "Medium, chosen", "Large"), says(options).take(3))
        val sizes = rows(options).take(3)
        assertEquals(listOf(0, 1, 0), sizes.map { images(it).size })
        assertEquals(R.drawable.ic_lucide_check, shadowOf(images(sizes[1]).single().drawable).createdFromResId)
        assertEquals(listOf("Small", "Medium", "Large"), sizes.map { label(it).text.toString() })
        assertEquals(R.drawable.ic_lucide_layout_grid, shadowOf(images(row(options, "Edit Home Screen")).single().drawable).createdFromResId)
        assertEquals(R.drawable.ic_lucide_trash, shadowOf(images(row(options, "Remove Widget")).single().drawable).createdFromResId)
    }

    @Test
    fun removeWidgetIsInDeleteAppsRed() {
        val options = sheet(Widget.SPURS)
        assertEquals(GlassInk.WHITE.destructive, label(row(options, "Remove Widget")).currentTextColor)
        assertEquals(GlassInk.WHITE.content, label(row(options, "Large")).currentTextColor)
    }

    @Test
    fun aSizeIsSavedAndHomeLaysItsWidgetsOutAgain() {
        val options = sheet(Widget.SPURS)
        row(options, "Large").performClick()
        // A Large from row -1 would reach into the dock: a row up, taking both rows above it.
        assertEquals(Placed("widget:SPURS", WidgetSize.LARGE, 2, -2), HomeScreenSettings(app).placed(Widget.SPURS))
        assertEquals(1, laidOut)
        frames(AppOptionsActivity.CLOSE_MS + 100)
        assertTrue(options.isFinishing)
    }

    @Test
    fun aSizeThatDoesntFitItsCornerMovesToTheNearestPlaceItDoes() {
        // The Spurs Small at the right edge of row 2, Medium: a column to the left.
        HomeScreenSettings(app).save(Placed("widget:SPURS", WidgetSize.SMALL, 5, 2))
        row(sheet(Widget.SPURS), "Medium").performClick()
        assertEquals(Placed("widget:SPURS", WidgetSize.MEDIUM, 4, 2), HomeScreenSettings(app).placed(Widget.SPURS))
    }

    @Test
    fun theSizeItIsAlreadyChangesNothing() {
        row(sheet(Widget.WEATHER), "Medium").performClick()
        assertEquals(0, laidOut)
        assertEquals(Placed("widget:WEATHER", WidgetSize.MEDIUM, 0, -1), HomeScreenSettings(app).placed(Widget.WEATHER))
    }

    @Test
    fun editHomeScreenLiftsTheWidget() {
        row(sheet(Widget.WEATHER), "Edit Home Screen").performClick()
        assertEquals(listOf("widget:WEATHER"), lifted)
    }

    @Test
    fun removeWidgetTurnsItOff() {
        val options = sheet(Widget.WEATHER)
        row(options, "Remove Widget").performClick()
        assertFalse(HomeScreenSettings(app).weather)
        assertTrue(HomeScreenSettings(app).spurs)
        assertEquals(1, laidOut)
    }
}
