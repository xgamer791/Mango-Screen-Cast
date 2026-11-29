package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.content.Intent

/**
 * The full-screen page OK on a widget opens: Weather's or the Spurs', each its own screen (WeatherPageActivity,
 * SpursPageActivity), named by class.
 */
object WidgetPages {
    const val WEATHER_PAGE = "com.mangoscreencast.tv.ui.home.WeatherPageActivity"
    const val SPURS_PAGE = "com.mangoscreencast.tv.ui.home.SpursPageActivity"

    /** The page of the widget keyed [key] (widget:WEATHER, widget:SPURS). */
    fun intent(context: Context, key: String): Intent {
        val page = when (HomeScreenSettings.Widget.of(key)) {
            HomeScreenSettings.Widget.WEATHER -> WEATHER_PAGE
            HomeScreenSettings.Widget.SPURS -> SPURS_PAGE
            null -> throw IllegalArgumentException("$key is no widget")
        }
        return Intent().setClassName(context, page)
    }
}
