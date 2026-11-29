package com.mangoscreencast.tv.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Apple TV's Home screen (tvOS 26's HeadBoardHome): app icons six across, the first row on the dock's
 * Liquid Glass near the bottom of the screen with the top shelf above it, the other rows below. Down into
 * the rows, the whole grid glides up until the dock is at the top, then on a row at a time to keep the
 * focused row on screen; up to the dock, it glides back. The focused icon's name shows under it. Sizes
 * are AppleTv's, in dp of the 960 x 540 dp page; the grid fills the page.
 */
class AppGrid @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {
    private val dp = resources.displayMetrics.density

    /** The dock's glass, under the first row. */
    val dock = LiquidGlassLayout(context).apply {
        live = true
        scale = 0.5f
        blur1440 = DOCK_BLUR_1440
        saturation = DOCK_SATURATION
        brightness = DOCK_BRIGHTNESS
        tint = DOCK_TINT
        rim = true
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** The focused icon's name, under it. */
    private val title = TextView(context).apply {
        typeface = ResourcesCompat.getFont(context, R.font.inter_display_medium)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, AppleTv.CALLOUT)
        setTextColor(0xFFFFFFFF.toInt())
        setShadowLayer(4 * dp, 0f, 1 * dp, 0x59000000)
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_HORIZONTAL
        alpha = 0f
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val icons = mutableListOf<AppleTvCard>()

    /** The grid's tiles in order: the dock's first. */
    val tiles: List<AppleTvCard> get() = icons

    /** The tile with the focus last, or -1. */
    var focused = -1
        private set

    /** As the grid glides: 0 with the dock at the bottom of the screen, 1 with it at the top. */
    var onScrolled: ((Float) -> Unit)? = null

    private var glide: ValueAnimator? = null
    private var destination = 0

    /** How far the dock has grown out at its left and right ends (0 to 1), for an end icon with the focus. */
    private var growLeft = 0f
    private var growRight = 0f
    private var growing: ValueAnimator? = null

    /** The focus leaving the grid takes the name with it. */
    private val focusWatch = ViewTreeObserver.OnGlobalFocusChangeListener { _, now ->
        if (now == null || icons.none { it === now }) {
            title.animate().alpha(0f).setDuration(AppleTv.FOCUS_OUT_MS).start()
            dockEnds(-1)
        }
    }

    init {
        clipChildren = false
        clipToPadding = false
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        addView(dock)
        addView(title)
    }

    /** The grid's tiles, in place of any before. */
    fun setTiles(tiles: List<AppleTvCard>) {
        icons.forEach { removeView(it) }
        icons.clear()
        for (tile in tiles) {
            icons += tile
            addView(tile, indexOfChild(title))
        }
        dock.visibility = if (icons.isEmpty()) GONE else VISIBLE
        if (focused >= icons.size) focused = -1
        requestLayout()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalFocusChangeListener(focusWatch)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalFocusChangeListener(focusWatch)
        glide?.cancel()
        growing?.cancel()
        super.onDetachedFromWindow()
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        val at = icons.indexOfFirst { it === child }
        if (at >= 0) focusMoved(at)
    }

    private fun focusMoved(at: Int) {
        focused = at
        glideTo(scrollFor(at / AppleTv.COLUMNS))
        dockEnds(at)
        name(at)
    }

    /**
     * Where the grid is scrolled to with row `row` focused, in px: the dock at the top, then a whole row
     * further for as long as the focused icon, grown, and its name under it would run into the bottom
     * [BOTTOM_SAFE] of the screen. Rows under it can run off the bottom; the focused one never does.
     */
    fun scrollFor(row: Int): Int {
        if (row <= 0) return 0
        val page = (if (height > 0) height else resources.displayMetrics.heightPixels) / dp
        title.measure(MeasureSpec.makeMeasureSpec((TITLE_WIDTH * dp).roundToInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val bottom = AppleTv.DOCK_ROW_TOP + row * AppleTv.ROW_PITCH + (AppleTv.ICON_H + AppleTv.ICON_FOCUSED_H) / 2 +
            TITLE_GAP + title.measuredHeight / dp + BOTTOM_SAFE
        val rows = max(0f, ceil((bottom - GRID_SCROLL - page) / AppleTv.ROW_PITCH))
        return ((GRID_SCROLL + rows * AppleTv.ROW_PITCH) * dp).roundToInt()
    }

    /** The name of tile `at`, faded in under it at its focused size. */
    private fun name(at: Int) {
        val tile = icons[at]
        title.text = tile.contentDescription
        title.animate().cancel()
        title.alpha = 0f
        placeTitle()
        title.animate().alpha(1f).setStartDelay(TITLE_DELAY_MS).setDuration(AppleTv.FOCUS_IN_MS).start()
    }

    private fun placeTitle() {
        val tile = icons.getOrNull(focused) ?: return
        val w = (TITLE_WIDTH * dp).roundToInt()
        title.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val cx = (tile.left + tile.right) / 2
        val top = tile.top + tile.height / 2 + (AppleTv.ICON_FOCUSED_H / 2 + TITLE_GAP) * dp
        title.layout(cx - w / 2, top.roundToInt(), cx + w / 2, top.roundToInt() + title.measuredHeight)
    }

    /** An icon at an end of the dock grows the dock out that way, its corners there tighter (tvOS's dock). */
    private fun dockEnds(at: Int) {
        val inDock = at in 0 until AppleTv.COLUMNS
        val left = if (inDock && at == 0) 1f else 0f
        val right = if (inDock && at == AppleTv.COLUMNS - 1) 1f else 0f
        if (left == growLeft && right == growRight && growing == null) return
        growing?.cancel()
        val fromL = growLeft
        val fromR = growRight
        growing = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = AppleTv.FOCUS_IN_MS
            interpolator = AppleTv.FOCUS_CURVE
            addUpdateListener {
                val f = it.animatedValue as Float
                growLeft = fromL + (left - fromL) * f
                growRight = fromR + (right - fromR) * f
                layoutDock()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (growing === animation) growing = null
                }
            })
            start()
        }
    }

    /** Glides the grid to `target` px down, quick at first, settling gently; a glide on its way turns there. */
    private fun glideTo(target: Int) {
        if (target == (if (glide != null) destination else scrollY)) return
        destination = target
        glide?.cancel()
        glide = ValueAnimator.ofInt(scrollY, target).apply {
            duration = GLIDE_MS
            interpolator = GLIDE
            addUpdateListener { scrollTo(0, it.animatedValue as Int) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (glide === animation) glide = null
                }
            })
            start()
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        onScrolled?.invoke((t / (GRID_SCROLL * dp)).coerceIn(0f, 1f))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.makeMeasureSpec((AppleTv.ICON_W * dp).roundToInt(), MeasureSpec.EXACTLY)
        val h = MeasureSpec.makeMeasureSpec((AppleTv.ICON_H * dp).roundToInt(), MeasureSpec.EXACTLY)
        icons.forEach { it.measure(w, h) }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        icons.forEachIndexed { i, tile ->
            val x = ((AppleTv.SIDE + (i % AppleTv.COLUMNS) * (AppleTv.ICON_W + AppleTv.ICON_GAP)) * dp).roundToInt()
            val y = ((AppleTv.DOCK_ROW_TOP + (i / AppleTv.COLUMNS) * AppleTv.ROW_PITCH) * dp).roundToInt()
            tile.layout(x, y, x + tile.measuredWidth, y + tile.measuredHeight)
        }
        layoutDock()
        placeTitle()
    }

    /** The dock: 40 pt round its row of icons, from one side's inset to the other's, grown out at a focused end. */
    private fun layoutDock() {
        val left = (AppleTv.SIDE - AppleTv.DOCK_PADDING - AppleTv.DOCK_EDGE_GROWTH * growLeft) * dp
        val right = width - (AppleTv.SIDE - AppleTv.DOCK_PADDING - AppleTv.DOCK_EDGE_GROWTH * growRight) * dp
        val top = (AppleTv.DOCK_ROW_TOP - AppleTv.DOCK_PADDING) * dp
        val bottom = top + (AppleTv.ICON_H + 2 * AppleTv.DOCK_PADDING) * dp
        val w = (right - left).roundToInt()
        val h = (bottom - top).roundToInt()
        dock.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        dock.layout(left.roundToInt(), top.roundToInt(), left.roundToInt() + w, top.roundToInt() + h)
        val l = (AppleTv.DOCK_RADIUS + (AppleTv.DOCK_EDGE_RADIUS - AppleTv.DOCK_RADIUS) * growLeft) * dp
        val r = (AppleTv.DOCK_RADIUS + (AppleTv.DOCK_EDGE_RADIUS - AppleTv.DOCK_RADIUS) * growRight) * dp
        dock.continuousRadii = floatArrayOf(l, r, r, l)
    }

    /** Each lit icon's shadow, under the icons. */
    override fun dispatchDraw(canvas: Canvas) {
        val dockAt = indexOfChild(dock)
        if (dock.visibility == VISIBLE) drawChild(canvas, dock, drawingTime)
        for (tile in icons) CardShadow.draw(canvas, tile)
        for (i in 0 until childCount) if (i != dockAt) {
            val child = getChildAt(i)
            if (child.visibility == VISIBLE || child.animation != null) drawChild(canvas, child, drawingTime)
        }
    }

    companion object {
        /**
         * Scrolled into the rows, the dock's icons sit 106 pt from the top (measured on tvOS 26's Home), so the
         * grid has moved up 824 - 106 pt; rows up to the third are then on screen with room for the focused
         * one's name, and each further one moves it a row more (scrollFor).
         */
        const val GRID_SCROLL = AppleTv.DOCK_ROW_TOP - 53f

        /** tvOS's safe area at the bottom of the screen (60 pt), kept clear under the focused icon's name. */
        const val BOTTOM_SAFE = 30f

        /** The grid's glide to a row. */
        const val GLIDE_MS = 420L
        val GLIDE: Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

        /** The name: Callout, 18 pt under the focused icon, wide enough for a long one. */
        const val TITLE_GAP = 9f
        const val TITLE_WIDTH = 220f
        const val TITLE_DELAY_MS = 60L

        /**
         * The dock's Liquid Glass (DesignLibrary's dock glass; tvOS's TV materials: blur 50 pt, saturation up to
         * 1.8, light tint), over the wallpaper: frosted by 25 dp (67 px of the 1440p page), saturated, a white
         * tint and the specular rim.
         */
        const val DOCK_BLUR_1440 = 66f
        const val DOCK_SATURATION = 1.8f
        const val DOCK_BRIGHTNESS = 1.0f
        const val DOCK_TINT = 0x2EFFFFFF
    }
}
