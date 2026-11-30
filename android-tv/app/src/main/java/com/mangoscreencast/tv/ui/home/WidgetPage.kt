package com.mangoscreencast.tv.ui.home

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.FontRes
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.Canvas1440Layout
import com.mangoscreencast.tv.ui.GlassPageDrawable
import com.mangoscreencast.tv.ui.PanelFrost
import kotlin.math.roundToInt

/**
 * A widget's full-screen page, opened by OK on the widget on Home (WeatherPageActivity, SpursPageActivity): drawn
 * at 1440p (Canvas1440Layout) on a whole page of Mango's glass, Home's wallpaper frosted as Settings' page is
 * (GlassPageDrawable), under the theme's veil (GlassTheme.pageShade), so its white and #DADFE7 words read on any
 * wallpaper. It shows what WidgetData has, as Home's widgets do: while it's in front it's one of WidgetData's users,
 * so what's due is asked for, and it's drawn again only when what it shows has changed (a page is drawn at 1440p on
 * the main thread, which takes this TV about 47 ms a frame, so nothing on it moves and nothing's drawn for nothing).
 * Without fresh data it shows its name and "Updating…", as a widget does. Back is Home again: the page just closes.
 */
abstract class WidgetPageActivity<T : Any> : Activity() {
    protected val data: WidgetData by lazy { WidgetData.of(this) }
    private lateinit var page: FrameLayout
    private val glass = GlassPageDrawable()
    private val veil = ColorDrawable(0)
    private val changed = { redraw() }

    /** What the page last drew, to tell whether there's anything new; [NOTHING] before its first. */
    private var drawn: Any? = NOTHING

    /** How many times the page has been drawn (tests). */
    internal var draws = 0
        private set

    /** The page's name, shown over "Updating…" while there's nothing fresh to show ("San Antonio", "Spurs"). */
    protected abstract val name: String

    /**
     * What the page shows at this moment, as a value that's equal for as long as the page would look the same;
     * null while WidgetData has nothing fresh.
     */
    protected abstract fun shown(): T?

    /** The page for [shown], laid out across the whole screen. */
    protected abstract fun make(shown: T): View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Drawn at 1440p, whatever size the TV draws its screens at.
        Canvas1440Layout.setContentView(this, R.layout.activity_widget_page)
        page = findViewById(R.id.widget_page)
        page.background = LayerDrawable(arrayOf<Drawable>(glass, veil))
        // Its glass: Home's wallpaper frosted as the dock frosts it.
        PanelFrost.wallpaper(this) { frost -> if (!isDestroyed) glass.frost = frost }
    }

    override fun onStart() {
        super.onStart()
        data.addListener(changed)
        data.start(this)
        redraw()
    }

    // The theme may have changed on the gear's panel while the page was behind it.
    override fun onResume() {
        super.onResume()
        veil.color = GlassTheme.pageShade(this)
    }

    override fun onStop() {
        data.stop(this)
        data.removeListener(changed)
        super.onStop()
    }

    /** Draws the page again if what it shows has changed since it was last drawn. */
    internal fun redraw() {
        val now = shown()
        if (now == drawn) return
        drawn = now
        page.removeAllViews()
        val view = if (now == null) updating() else make(now)
        page.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        draws++
        afterDraw(view)
    }

    /** The page was drawn again: a page with things to press (the ecobee's, the Calendar's) gives the focus back. */
    protected open fun afterDraw(view: View) {}

    /** Draws the page again though what WidgetData has is the same: something on it changed (what's typed, a press). */
    protected fun drawAgain() {
        drawn = NOTHING
        redraw()
    }

    /** The page's name and "Updating…" under it, in the middle of the screen, at the page's own sizes. */
    private fun updating(): View {
        val lay = PageLay(this)
        return lay.column(Gravity.CENTER).apply {
            addView(lay.text(20f, R.font.inter_display_semibold, words = name), lay.at())
            addView(lay.text(16f, color = WIDGET_SECONDARY, words = UPDATING), lay.at(top = 6f))
        }
    }

    private object NOTHING

    internal companion object {
        const val UPDATING = "Updating…"
    }
}

/** Inter Display's own line, ascent to descent, in ems: how tall a TextView without font padding is. */
private const val LINE_EMS = (1984f + 494f) / 2048f

/**
 * The pages' layout in dp, as the mockups give it (weather-full.png and spurs-full.png: their px at 1920 × 1080
 * halved, a dp being two px there): rows, columns, sizes and margins, words and icons as the widgets draw them
 * (widgetText, widgetIcon), rules, and a line cut to a CSS line-height.
 */
internal class PageLay(private val context: Context) {
    private val density = context.resources.displayMetrics.density

    fun px(dp: Float) = (dp * density).roundToInt()

    fun column(gravity: Int = Gravity.START) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        this.gravity = gravity
    }

    fun row(gravity: Int = Gravity.CENTER_VERTICAL) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        this.gravity = gravity
    }

    /** Sizes in dp, or [MATCH] / [WRAP]; margins in dp. */
    fun at(
        width: Float = WRAP,
        height: Float = WRAP,
        weight: Float = 0f,
        top: Float = 0f,
        bottom: Float = 0f,
        start: Float = 0f,
        end: Float = 0f,
    ) = LinearLayout.LayoutParams(size(width), size(height), weight).apply {
        topMargin = px(top)
        bottomMargin = px(bottom)
        marginStart = px(start)
        marginEnd = px(end)
    }

    private fun size(dp: Float) = when (dp) {
        MATCH -> ViewGroup.LayoutParams.MATCH_PARENT
        WRAP -> ViewGroup.LayoutParams.WRAP_CONTENT
        else -> px(dp)
    }

    /** [params] with [text]'s line cut to [height] ems, half above and half below, as CSS sets a line-height. */
    fun cut(params: LinearLayout.LayoutParams, text: TextView, height: Float) = params.apply {
        val cut = ((LINE_EMS - height) / 2f * text.textSize).roundToInt()
        topMargin -= cut
        bottomMargin -= cut
    }

    /** Words, in sp, as a widget writes them (Inter Display, tabular figures, one line). */
    fun text(
        size: Float,
        @FontRes font: Int = R.font.inter_display_medium,
        color: Int = WIDGET_TEXT,
        words: CharSequence = "",
        gravity: Int = Gravity.START,
        spacing: Float = 0f,
    ) = widgetText(context, size, font, color, spacing).apply {
        text = words
        this.gravity = gravity
    }

    fun icon(@DrawableRes res: Int, color: Int = WIDGET_TEXT) = widgetIcon(context, res, color)

    /** A hairline across, [top] and [bottom] dp from what's around it: 1.5 px at 1080p, as the mockups draw it. */
    fun rule(top: Float, bottom: Float, color: Int = WIDGET_RULE) = View(context).apply {
        setBackgroundColor(color)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hairline()).apply {
            topMargin = px(top)
            bottomMargin = px(bottom)
        }
    }

    fun hairline() = (0.75f * density).roundToInt().coerceAtLeast(1)

    fun spacer() = View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 0, 1f) }

    /** A team's logo, fitted to its square; empty until it's been kept. */
    fun logo(bitmap: Bitmap?) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setImageBitmap(bitmap)
    }

    companion object {
        const val MATCH = -1f
        const val WRAP = -2f
    }
}
