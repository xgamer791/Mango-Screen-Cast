package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.widget.FrameLayout
import com.mangoscreencast.tv.ui.AppleTvCard
import com.mangoscreencast.tv.ui.LiquidGlassLayout

/**
 * A widget as an item of Home's grid (HomeTiles fills it, AppGrid lays it out): its glass at its size (WeatherWidget
 * or SpursWidget), in a card that takes the focus as Apple TV's icons do, growing a little and lifting on its
 * shadow (AppleTvCard, with Apple TV's focus timing). It draws no edge or light of its own: its glass has its rim.
 * OK on it opens its page, holding OK its options (HomeTiles.Actions).
 */
class WidgetCard(context: Context, val widget: HomeScreenSettings.Widget, val size: WidgetSize) : AppleTvCard(context) {
    private val weather = if (widget == HomeScreenSettings.Widget.WEATHER) WeatherWidget(context, size) else null
    private val spurs = if (widget == HomeScreenSettings.Widget.SPURS) SpursWidget(context, size) else null

    /** Its glass, what it shows. */
    val glass: LiquidGlassLayout = weather?.view ?: spurs!!.view

    init {
        val dp = resources.displayMetrics.density
        radius = WIDGET_RADIUS_DP * dp
        focusScaleX = FOCUS_SCALE
        focusScaleY = FOCUS_SCALE
        edged = false
        addView(glass, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    /** Shows what [data] has, or its name and Updating… while it has nothing fresh (false then). */
    fun bind(data: WidgetData): Boolean {
        val fresh = weather?.bind(data) ?: spurs!!.bind(data)
        contentDescription = glass.contentDescription
        return fresh
    }

    companion object {
        /** How much bigger it is with the focus: a little, as a widget's lift is on Apple's Home. */
        const val FOCUS_SCALE = 1.04f
    }
}
