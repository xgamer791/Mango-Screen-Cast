package com.mangoscreencast.tv.ui.home

import android.content.Context
import androidx.annotation.StringRes
import com.mangoscreencast.tv.R

/**
 * The gear panel's Home Screen choices (HomeScreenPage): the Weather and Spurs widgets, each on until turned
 * off, and Light or Dark glass (Light until changed). And where each widget is on Home's grid and its size,
 * as Edit Home Screen and its options leave them. Kept in a preferences file of their own, each as it's made.
 */
class HomeScreenSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Home's widgets: their names, and where a Home that's never moved them has them: under the time (never in
     * the dock), Weather Medium at the left, the Spurs Small beside it.
     */
    enum class Widget(@StringRes val label: Int, val size: WidgetSize, val column: Int, val row: Int) {
        WEATHER(R.string.panel_home_weather, WidgetSize.MEDIUM, 0, HomeGrid.TOP_ROW),
        SPURS(R.string.panel_home_spurs, WidgetSize.SMALL, 2, HomeGrid.TOP_ROW);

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

    fun on(widget: Widget): Boolean = prefs.getBoolean(widget.pref, true)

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
        const val SIZE = "_size"
        const val COLUMN = "_column"
        const val ROW = "_row"
    }
}
