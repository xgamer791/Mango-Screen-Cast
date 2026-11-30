package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.widget.FrameLayout
import com.mangoscreencast.tv.ui.AppleTvCard
import com.mangoscreencast.tv.ui.ContinuousCorners
import com.mangoscreencast.tv.ui.LiquidGlassLayout
import kotlin.math.roundToInt

/**
 * A widget as an item of Home's grid (HomeTiles fills it, AppGrid lays it out): its glass at its size (WidgetFace:
 * Weather, the Spurs, the ecobee or the Calendar), in a card that takes the focus with Apple TV's timing and lifts on
 * its shadow (AppleTvCard), but keeps its size, so every widget of a size is the same size focused or not (Chris:
 * "force all widgets to be the same size"); a white outline round its glass says it has the focus. OK on it opens
 * its page, holding OK its options (HomeTiles.Actions).
 */
class WidgetCard(context: Context, val widget: HomeScreenSettings.Widget, val size: WidgetSize) : AppleTvCard(context) {
    private val face = WidgetFace.of(context, widget, size)

    /** Its glass, what it shows. */
    val glass: LiquidGlassLayout = face.view

    init {
        val dp = resources.displayMetrics.density
        radius = WIDGET_RADIUS_DP * dp
        focusScaleX = 1f
        focusScaleY = 1f
        edged = false
        setWillNotDraw(false)
        addView(glass, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val outlineShape = Path()

    /** The focus's outline: white, [OUTLINE_DP] wide just inside the glass's edge, coming on with the focus. */
    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        val f = light
        if (f <= 0f) return
        val dp = resources.displayMetrics.density
        val w = OUTLINE_DP * dp
        val r = WIDGET_RADIUS_DP * dp - w / 2f
        ContinuousCorners.path(outlineShape, w / 2f, w / 2f, width - w / 2f, height - w / 2f, floatArrayOf(r, r, r, r))
        outline.strokeWidth = w
        outline.color = (((f * OUTLINE_ALPHA) * 255).roundToInt() shl 24) or 0xFFFFFF
        canvas.drawPath(outlineShape, outline)
    }

    /** Shows what [data] has, or its name and Updating… while it has nothing fresh (false then). */
    fun bind(data: WidgetData): Boolean {
        val fresh = face.bind(data)
        contentDescription = glass.contentDescription
        return fresh
    }

    companion object {
        /** The focus's outline: 3 dp of white at 90%, seen from across the room. */
        const val OUTLINE_DP = 3f
        const val OUTLINE_ALPHA = 0.9f
    }
}

/** A widget's glass at a size and how it shows what WidgetData has, whichever widget it is (Home's cards, the gallery). */
class WidgetFace private constructor(val view: LiquidGlassLayout, private val binder: (WidgetData) -> Boolean) {
    /** Shows what [data] has; false while it has nothing fresh (it says so). */
    fun bind(data: WidgetData): Boolean = binder(data)

    companion object {
        fun of(context: Context, widget: HomeScreenSettings.Widget, size: WidgetSize): WidgetFace = when (widget) {
            HomeScreenSettings.Widget.WEATHER -> WeatherWidget(context, size).let { WidgetFace(it.view, it::bind) }
            HomeScreenSettings.Widget.SPURS -> SpursWidget(context, size).let { WidgetFace(it.view, it::bind) }
            HomeScreenSettings.Widget.ECOBEE -> EcobeeWidget(context, size).let { WidgetFace(it.view, it::bind) }
            HomeScreenSettings.Widget.CALENDAR -> CalendarWidget(context, size).let { WidgetFace(it.view, it::bind) }
        }
    }
}
