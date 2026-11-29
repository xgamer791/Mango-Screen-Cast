package com.mangoscreencast.tv.ui.home

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** OK on a widget opens its full-screen page: Weather's or the Spurs', by name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WidgetPagesTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun eachWidgetOpensItsOwnPage() {
        val weather = WidgetPages.intent(context, "widget:WEATHER").component!!
        assertEquals("com.mangoscreencast.tv.ui.home.WeatherPageActivity", weather.className)
        assertEquals(context.packageName, weather.packageName)
        val spurs = WidgetPages.intent(context, "widget:SPURS").component!!
        assertEquals("com.mangoscreencast.tv.ui.home.SpursPageActivity", spurs.className)
        assertEquals(context.packageName, spurs.packageName)
    }

    @Test(expected = IllegalArgumentException::class)
    fun anythingElseHasNoPage() {
        WidgetPages.intent(context, "app:NETFLIX")
    }
}
