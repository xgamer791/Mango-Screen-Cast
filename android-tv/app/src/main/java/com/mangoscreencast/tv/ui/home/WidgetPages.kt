package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.content.Intent

/**
 * The full-screen page OK on a widget opens: Weather's, the Spurs', the ecobee's or the Calendar's, each its own
 * screen (WeatherPageActivity, SpursPageActivity, EcobeePageActivity, CalendarPageActivity), named by class.
 */
object WidgetPages {
    const val WEATHER_PAGE = "com.mangoscreencast.tv.ui.home.WeatherPageActivity"
    const val SPURS_PAGE = "com.mangoscreencast.tv.ui.home.SpursPageActivity"
    const val ECOBEE_PAGE = "com.mangoscreencast.tv.ui.home.EcobeePageActivity"
    const val CALENDAR_PAGE = "com.mangoscreencast.tv.ui.home.CalendarPageActivity"

    /** The page of the widget keyed [key] (widget:WEATHER, widget:SPURS, widget:ECOBEE, widget:CALENDAR). */
    fun intent(context: Context, key: String): Intent {
        val page = when (HomeScreenSettings.Widget.of(key)) {
            HomeScreenSettings.Widget.WEATHER -> WEATHER_PAGE
            HomeScreenSettings.Widget.SPURS -> SPURS_PAGE
            HomeScreenSettings.Widget.ECOBEE -> ECOBEE_PAGE
            HomeScreenSettings.Widget.CALENDAR -> CALENDAR_PAGE
            null -> throw IllegalArgumentException("$key is no widget")
        }
        return Intent().setClassName(context, page)
    }
}
