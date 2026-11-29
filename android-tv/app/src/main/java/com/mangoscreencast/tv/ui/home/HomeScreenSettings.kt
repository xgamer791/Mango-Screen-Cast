package com.mangoscreencast.tv.ui.home

import android.content.Context

/**
 * The gear panel's Home Screen choices (HomeScreenPage): the Weather and Spurs widgets, each on until turned
 * off, and Light or Dark glass (Light until changed). Kept in a preferences file of their own, each as it's made.
 */
class HomeScreenSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var weather: Boolean
        get() = prefs.getBoolean(WEATHER, true)
        set(value) = prefs.edit().putBoolean(WEATHER, value).apply()

    var spurs: Boolean
        get() = prefs.getBoolean(SPURS, true)
        set(value) = prefs.edit().putBoolean(SPURS, value).apply()

    var dark: Boolean
        get() = prefs.getBoolean(DARK, false)
        set(value) = prefs.edit().putBoolean(DARK, value).apply()

    private companion object {
        const val PREFS = "home_screen"
        const val WEATHER = "weather"
        const val SPURS = "spurs"
        const val DARK = "dark"
    }
}
