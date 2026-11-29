package com.mangoscreencast.tv.ui.home

import android.app.Application
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Home Screen page's choices: both widgets on and Light until changed, each kept as it's made. */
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
}
