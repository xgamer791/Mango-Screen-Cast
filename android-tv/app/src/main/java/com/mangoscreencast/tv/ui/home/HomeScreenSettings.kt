package com.mangoscreencast.tv.ui.home

import android.content.Context
import androidx.annotation.StringRes
import com.mangoscreencast.tv.R

/**
 * The gear panel's Home Screen choices (HomeScreenPage): the Weather and Spurs widgets, each on until turned
 * off, the ecobee and Calendar widgets, each off until added, and Light or Dark glass (Light until changed). And
 * where each widget is on Home's grid and its size, as Edit Home Screen and its options leave them. Kept in a
 * preferences file of their own, each as it's made.
 */
class HomeScreenSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Home's widgets: their names and what each is about (under it in the Home Screen page's gallery), whether a
     * new Home has it, and where a Home that's never moved it has it: under the time (never in the dock), Weather
     * Medium at the left, the Spurs Small beside it. The ecobee and Calendar are added from the gallery, to the
     * first place they fit.
     */
    enum class Widget(
        @StringRes val label: Int,
        @StringRes val about: Int,
        val size: WidgetSize,
        val column: Int,
        val row: Int,
        val onAtFirst: Boolean = true,
    ) {
        WEATHER(R.string.panel_home_weather, R.string.panel_home_weather_about, WidgetSize.MEDIUM, 0, HomeGrid.TOP_ROW),
        SPURS(R.string.panel_home_spurs, R.string.panel_home_spurs_about, WidgetSize.SMALL, 2, HomeGrid.TOP_ROW),
        ECOBEE(R.string.panel_home_ecobee, R.string.panel_home_ecobee_about, WidgetSize.SMALL, 3, HomeGrid.TOP_ROW, onAtFirst = false),
        CALENDAR(R.string.panel_home_calendar, R.string.panel_home_calendar_about, WidgetSize.SMALL, 4, HomeGrid.TOP_ROW, onAtFirst = false);

        /** Its key among Home's items: what it is, never where it is. */
        val key: String get() = "$KEY_PREFIX$name"

        internal val pref: String get() = name.lowercase()

        companion object {
            const val KEY_PREFIX = "widget:"

            fun of(key: String?): Widget? = entries.firstOrNull { it.key == key }
        }
    }

    var weather: Boolean
        get() = on(Widget.WEATHER)
        set(value) = turn(Widget.WEATHER, value)

    var spurs: Boolean
        get() = on(Widget.SPURS)
        set(value) = turn(Widget.SPURS, value)

    var dark: Boolean
        get() = prefs.getBoolean(DARK, false)
        set(value) = prefs.edit().putBoolean(DARK, value).apply()

    fun on(widget: Widget): Boolean = prefs.getBoolean(widget.pref, widget.onAtFirst)

    /** The calendars the Calendar widget shows: their iCal addresses (Google Calendar's secret address, iCloud's public one). */
    var calendarLinks: List<String>
        get() = prefs.getString(CALENDAR_LINKS, null).orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString(CALENDAR_LINKS, value.joinToString("\n")).apply()

    /**
     * Turns [widget] on or off. Turned on, it's a new widget on Home: at its last size, in the first place it
     * fits among the others that are on, from the top row under the time (HomeGrid.firstFree).
     */
    fun turn(widget: Widget, on: Boolean) {
        if (on && !on(widget)) {
            val size = placed(widget).size
            val cell = HomeGrid.firstFree(size, shown().filter { it.key != widget.key })
            save(HomeGrid.Placed(widget.key, size, cell.column, cell.row))
        }
        prefs.edit().putBoolean(widget.pref, on).apply()
    }

    /** Where [widget] is and its size: as last saved, or where a Home that's never moved it has it. */
    fun placed(widget: Widget): HomeGrid.Placed {
        val size = prefs.getString(widget.pref + SIZE, null)?.let { saved -> WidgetSize.entries.firstOrNull { it.name == saved } } ?: widget.size
        return HomeGrid.Placed(widget.key, size, prefs.getInt(widget.pref + COLUMN, widget.column), prefs.getInt(widget.pref + ROW, widget.row))
    }

    /** The widgets that are on, where they are: Weather first. */
    fun shown(): List<HomeGrid.Placed> = Widget.entries.filter(::on).map(::placed)

    /** Keeps where a widget is and its size. */
    fun save(placed: HomeGrid.Placed) {
        val widget = Widget.of(placed.key) ?: return
        prefs.edit()
            .putString(widget.pref + SIZE, placed.size.name)
            .putInt(widget.pref + COLUMN, placed.column)
            .putInt(widget.pref + ROW, placed.row)
            .apply()
    }

    private companion object {
        const val PREFS = "home_screen"
        const val DARK = "dark"
        const val CALENDAR_LINKS = "calendar_links"
        const val SIZE = "_size"
        const val COLUMN = "_column"
        const val ROW = "_row"
    }
}
