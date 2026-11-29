package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import kotlin.math.roundToInt

/**
 * Home's widgets, on the wallpaper above the top row (Home Screen page's choices): Weather, then the Spurs, at
 * Medium, each shown only while it's on and WidgetData has it fresh, redrawn when what it shows changes.
 * Nothing here is ever focused.
 */
class HomeWidgets @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val dp = resources.displayMetrics.density
    private val data = WidgetData.of(context)
    internal val weather = WeatherWidget(context, WidgetSize.MEDIUM)
    internal val spurs = SpursWidget(context, WidgetSize.MEDIUM)
    private val changed = { show() }

    init {
        orientation = HORIZONTAL
        isFocusable = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        val w = (WidgetSize.MEDIUM.widthDp * dp).roundToInt()
        val h = (WidgetSize.MEDIUM.heightDp * dp).roundToInt()
        addView(weather.view, LayoutParams(w, h))
        addView(spurs.view, LayoutParams(w, h))
        show()
    }

    /** Home's in front: show what's kept, and ask again whenever it's due. */
    fun start() {
        data.addListener(changed)
        data.start(this)
        show()
    }

    fun stop() {
        data.stop(this)
        data.removeListener(changed)
    }

    /** Back from the gear's panel: the widgets turned on or off, and the theme's veil. */
    fun applySettings() {
        weather.view.shade = GlassTheme.widgetShade(context)
        spurs.view.shade = GlassTheme.widgetShade(context)
        show()
        data.refresh()
    }

    /** What's behind them changed (a new wallpaper): their glass frosts it again. */
    fun refreshGlass() {
        weather.view.refresh()
        spurs.view.refresh()
    }

    /** Shows each widget that's on and fresh, Weather first; a widget off leaves its place to the next. */
    fun show() {
        val settings = HomeScreenSettings(context)
        val forecast = data.forecast?.takeIf { settings.weather }
        if (forecast != null) weather.show(forecast, data.place, data.now())
        weather.view.visibility = if (forecast != null) VISIBLE else GONE
        val face = data.spurs?.takeIf { settings.spurs }
        if (face != null) spurs.show(face, data::logo)
        spurs.view.visibility = if (face != null) VISIBLE else GONE
        (spurs.view.layoutParams as? LayoutParams)?.marginStart = if (forecast != null) (GAP_DP * dp).roundToInt() else 0
        visibility = if (forecast == null && face == null) GONE else VISIBLE
        requestLayout()
    }

    private companion object {
        const val GAP_DP = 16f
    }
}
