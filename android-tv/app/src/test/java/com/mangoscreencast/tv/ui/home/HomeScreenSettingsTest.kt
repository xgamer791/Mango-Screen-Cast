package com.mangoscreencast.tv.ui.home

import android.app.Application
import com.mangoscreencast.tv.ui.home.HomeGrid.Placed
import com.mangoscreencast.tv.ui.home.HomeScreenSettings.Widget
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Home Screen page's choices: both widgets on and Light until changed, each kept as it's made; and where each
 * widget is on Home and its size, Weather Medium at the dock's start and the Spurs Small beside it at first.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HomeScreenSettingsTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun bothWidgetsOnAndLightAtFirst() {
        val settings = HomeScreenSettings(context)
        assertTrue(settings.weather)
        assertTrue(settings.spurs)
        assertFalse(settings.dark)
        assertEquals(0, GlassTheme.shade(context))
    }

    @Test
    fun choicesAreKept() {
        HomeScreenSettings(context).apply { weather = false; spurs = false; dark = true }
        val again = HomeScreenSettings(context)
        assertFalse(again.weather)
        assertFalse(again.spurs)
        assertTrue(again.dark)
        assertEquals(GlassTheme.DARK_SHADE, GlassTheme.shade(context))
        assertEquals(GlassTheme.DARK_SHADE, GlassTheme.widgetShade(context))
    }

    @Test
    fun lightWidgetsKeepALittleShadeForTheirWords() {
        assertEquals(GlassTheme.LIGHT_WIDGET_SHADE, GlassTheme.widgetShade(context))
    }

    @Test
    fun theWidgetsKeysAndNames() {
        assertEquals("widget:WEATHER", Widget.WEATHER.key)
        assertEquals("widget:SPURS", Widget.SPURS.key)
        assertEquals(Widget.SPURS, Widget.of("widget:SPURS"))
        assertNull(Widget.of("app:NETFLIX"))
        assertNull(Widget.of(null))
        assertEquals(listOf("Weather", "Spurs", "ecobee", "Calendar"), Widget.entries.map { context.getString(it.label) })
    }

    @Test
    fun atFirstUnderTheTimeWeatherMediumAtTheLeftAndTheSpursSmallBesideIt() {
        val settings = HomeScreenSettings(context)
        assertEquals(Placed("widget:WEATHER", WidgetSize.MEDIUM, 0, -2), settings.placed(Widget.WEATHER))
        assertEquals(Placed("widget:SPURS", WidgetSize.SMALL, 2, -2), settings.placed(Widget.SPURS))
        assertEquals(listOf(settings.placed(Widget.WEATHER), settings.placed(Widget.SPURS)), settings.shown())
    }

    @Test
    fun aWidgetsSizeAndCellAreKept() {
        HomeScreenSettings(context).save(Placed("widget:WEATHER", WidgetSize.LARGE, 0, 2))
        HomeScreenSettings(context).save(Placed("widget:SPURS", WidgetSize.MEDIUM, 4, 1))
        val again = HomeScreenSettings(context)
        assertEquals(Placed("widget:WEATHER", WidgetSize.LARGE, 0, 2), again.placed(Widget.WEATHER))
        assertEquals(Placed("widget:SPURS", WidgetSize.MEDIUM, 4, 1), again.placed(Widget.SPURS))
    }

    @Test
    fun onlyTheWidgetsThatAreOnAreShown() {
        val settings = HomeScreenSettings(context)
        settings.weather = false
        assertEquals(listOf(Placed("widget:SPURS", WidgetSize.SMALL, 2, -2)), settings.shown())
        assertFalse(settings.on(Widget.WEATHER))
        assertTrue(settings.on(Widget.SPURS))
    }

    @Test
    fun turnedOnAgainAWidgetGoesToTheFirstPlaceItFitsAtItsLastSize() {
        val settings = HomeScreenSettings(context)
        settings.save(Placed("widget:WEATHER", WidgetSize.LARGE, 2, 3))
        settings.weather = false
        settings.save(Placed("widget:SPURS", WidgetSize.SMALL, 0, -1))
        settings.weather = true
        // A Large takes both rows above the dock: beside the Spurs.
        assertEquals(Placed("widget:WEATHER", WidgetSize.LARGE, 1, -2), settings.placed(Widget.WEATHER))
        // The Spurs off and on again: Small still, in the first place it fits under the time.
        HomeScreenSettings(context).apply { spurs = false; spurs = true }
        assertEquals(Placed("widget:SPURS", WidgetSize.SMALL, 0, -2), HomeScreenSettings(context).placed(Widget.SPURS))
    }

    @Test
    fun aNewWidgetNeverSizedIsItsFirstSize() {
        val settings = HomeScreenSettings(context)
        settings.save(Placed("widget:WEATHER", WidgetSize.MEDIUM, 2, -1))
        settings.spurs = false
        settings.spurs = true
        assertEquals(Placed("widget:SPURS", WidgetSize.SMALL, 0, -2), settings.placed(Widget.SPURS))
    }

    @Test
    fun turningOnAWidgetThatsOnLeavesItWhereItIs() {
        val settings = HomeScreenSettings(context)
        settings.save(Placed("widget:SPURS", WidgetSize.SMALL, 5, 2))
        settings.spurs = true
        assertEquals(Placed("widget:SPURS", WidgetSize.SMALL, 5, 2), settings.placed(Widget.SPURS))
    }
}
