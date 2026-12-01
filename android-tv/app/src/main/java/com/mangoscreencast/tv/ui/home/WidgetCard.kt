package com.mangoscreencast.tv.ui.home

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.view.KeyEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import com.mangoscreencast.tv.ui.AppleTv
import com.mangoscreencast.tv.ui.AppleTvCard
import com.mangoscreencast.tv.ui.ContinuousCorners
import com.mangoscreencast.tv.ui.LiquidGlassLayout
import kotlin.math.roundToInt

/**
 * A widget as an item of Home's grid (HomeTiles fills it, AppGrid lays it out): its glass at its size (WidgetFace:
 * Weather, the Spurs, the ecobee or the Calendar), in a card that takes the focus with Apple TV's timing and lifts on
 * its shadow (AppleTvCard), but keeps its size, so every widget of a size is the same size focused or not (Chris:
 * "force all widgets to be the same size"); a white outline round its glass says it has the focus. OK on it opens
 * its page, holding OK its options (HomeTiles.Actions); a widget with a [hold] (the Spurs) does something more when
 * OK is held for [HOLD_MS].
 */
class WidgetCard(context: Context, val widget: HomeScreenSettings.Widget, val size: WidgetSize) : AppleTvCard(context) {
    private val face = WidgetFace.of(context, widget, size)

    /**
     * What holding OK for [HOLD_MS] does: [begin] as OK goes down (to get ready), [reached] once it's been held that
     * long, given what to do if it can't, now or once it knows (the options, as a hold's would). With one, the card
     * sinks back a little as OK is held and the options open when OK is let go after a long press's time, not at it.
     */
    class Hold(val begin: () -> Unit, val reached: (otherwise: () -> Unit) -> Unit)

    var hold: Hold? = null

    /** The key being held (0: none), and whether its hold has reached [HOLD_MS]. */
    private var holding = 0
    private var holdDone = false
    private var sinking: ValueAnimator? = null
    private val holdReached = Runnable { reach() }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val hold = hold
        if (hold == null || keyCode !in OK_KEYS) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0 && holding == 0) {
            holding = keyCode
            holdDone = false
            hold.begin()
            sinkTo(HOLD_SCALE, HOLD_MS, HOLD_CURVE)
            postDelayed(holdReached, HOLD_MS)
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (holding == 0 || keyCode != holding) return super.onKeyUp(keyCode, event)
        val done = holdDone
        letGo()
        if (!done) {
            if (event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout()) performLongClick() else performClick()
        }
        return true
    }

    /** Held for [HOLD_MS]: the hold's own, else the options. */
    private fun reach() {
        if (holding == 0) return
        holdDone = true
        sinkTo(1f, LET_GO_MS, AppleTv.FOCUS_CURVE)
        val hold = hold
        if (hold == null) performLongClick() else hold.reached { performLongClick() }
    }

    /** OK let go (or the focus gone): back to its size. */
    private fun letGo() {
        holding = 0
        removeCallbacks(holdReached)
        sinkTo(1f, LET_GO_MS, AppleTv.FOCUS_CURVE)
    }

    private fun sinkTo(scale: Float, ms: Long, curve: TimeInterpolator) {
        sinking?.cancel()
        sinking = ValueAnimator.ofFloat(scaleX, scale).apply {
            duration = ms
            interpolator = curve
            addUpdateListener {
                val s = it.animatedValue as Float
                scaleX = s
                scaleY = s
                (parent as? View)?.invalidate()
            }
            start()
        }
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (!gainFocus && holding != 0) letGo()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(holdReached)
        sinking?.cancel()
        holding = 0
        super.onDetachedFromWindow()
    }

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

        /** A [hold]: three seconds of OK (Chris), the card sinking to 96% of its size over them, easing in. */
        const val HOLD_MS = 3_000L
        const val HOLD_SCALE = 0.96f
        private val HOLD_CURVE: TimeInterpolator = PathInterpolator(0.42f, 0f, 1f, 1f)

        /** Let go, or the hold reached: back to its size as a focus comes on. */
        const val LET_GO_MS = 250L

        private val OK_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A)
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
