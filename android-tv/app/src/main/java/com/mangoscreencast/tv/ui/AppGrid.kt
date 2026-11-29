package com.mangoscreencast.tv.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Apple TV's Home screen (tvOS 26's HeadBoardHome): app icons six across, the first row on the dock's
 * Liquid Glass near the bottom of the screen with the top shelf above it, the other rows below. Down into
 * the rows, the whole grid glides up until the dock is at the top, then on a row at a time to keep the
 * focused row on screen; up to the dock, it glides back. The focused icon's name shows under it. Sizes
 * are AppleTv's, in dp of the 960 x 540 dp page; the grid fills the page.
 *
 * A tile can be lifted and moved, as on tvOS 26.5's Home (Edit Home Screen, or holding OK; read from its
 * Simulator with the REA skill): lifted, it jiggles as tvOS's does, the arrows move it (HomeOrder) while
 * the tiles it passes spring into their new places, and OK or Back sets it down there.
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

    /** The tile lifted to be moved (Edit Home Screen), or -1. */
    var lifted = -1
        private set

    /** A lifted tile was set down: the tiles are in their new order. */
    var onDropped: (() -> Unit)? = null

    /** The tile jiggling, or settling as it's set down, and its jiggle now: px, px and degrees. */
    private var jiggled: AppleTvCard? = null
    private var jiggleX = 0f
    private var jiggleY = 0f
    private var jiggleR = 0f
    private var jiggleStart = 0L
    private var settleStart = -1L
    private var settleFrom = FloatArray(3)

    /** Tiles on their way to new places: each move adds its own slide, as tvOS adds its animations. */
    private class Slide(val tile: AppleTvCard, val dx: Float, val dy: Float, val start: Long, val curve: (Float) -> Float)
    private val slides = mutableListOf<Slide>()

    /** The OK or Back that set a tile down: its release does nothing else. */
    private var swallowUp = 0

    /** Drives the jiggle, the settle and the slides, a frame at a time. */
    private val motion = TimeAnimator().apply { setTimeListener { _, _, _ -> frame() } }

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
        lifted = -1
        jiggled = null
        settleStart = -1L
        slides.clear()
        motion.cancel()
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
        motion.cancel()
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
        follow(tile)
    }

    // ---- Lifting and moving a tile, as tvOS 26.5's Home does ----

    /** Lifts tile `at` to be moved: it keeps the focus and its focused size, and jiggles until it's set down. */
    fun lift(at: Int) {
        val tile = icons.getOrNull(at) ?: return
        if (lifted >= 0) drop()
        if (!tile.isFocused) tile.requestFocus()
        lifted = at
        jiggled = tile
        settleStart = -1L
        jiggleStart = AnimationUtils.currentAnimationTimeMillis()
        if (!motion.isStarted) motion.start()
        frame()
    }

    /** Sets the lifted tile down where it is: its jiggle settles, and Home is told of the new order. */
    fun drop() {
        if (lifted < 0) return
        lifted = -1
        settleFrom = floatArrayOf(jiggleX, jiggleY, jiggleR)
        settleStart = AnimationUtils.currentAnimationTimeMillis()
        frame()
        onDropped?.invoke()
    }

    /** Moves the lifted tile a press of an arrow `direction`; true if it's lifted, whether or not it could go. */
    fun move(direction: HomeOrder.Direction): Boolean {
        val from = lifted
        if (from < 0) return false
        val to = HomeOrder.moved(from, direction, icons.size)
        if (to == from) return true
        val now = AnimationUtils.currentAnimationTimeMillis()
        val was = icons.toList()
        icons.add(to, icons.removeAt(from))
        for ((i, tile) in icons.withIndex()) {
            val before = was.indexOf(tile)
            if (before == i) continue
            // From its old place to its new one: the lifted tile glides, the others spring (tvOS's animations).
            slides += Slide(tile, slotX(before) - slotX(i), slotY(before) - slotY(i), now, if (i == to) { t -> glideCurve(t) } else { t -> springCurve(t) })
        }
        lifted = to
        focused = to
        if (!motion.isStarted) motion.start()
        frame()
        requestLayout()
        glideTo(scrollFor(to / AppleTv.COLUMNS))
        dockEnds(to, MOVE_MS, EASE_IN_OUT)
        return true
    }

    /**
     * A key while a tile is lifted: the arrows move it, OK or Back set it down, and Play/Pause and Menu do
     * nothing, as on tvOS; anything else (the volume) goes on as ever. True if the key was the lifted tile's,
     * or the release of the press that set one down.
     */
    fun liftedKey(event: KeyEvent): Boolean {
        if (lifted < 0) {
            if (swallowUp != 0 && event.keyCode == swallowUp) {
                if (event.action == KeyEvent.ACTION_UP) swallowUp = 0
                return true
            }
            return false
        }
        if (event.keyCode !in LIFTED_KEYS) return false
        if (event.action != KeyEvent.ACTION_DOWN) return true
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> move(HomeOrder.Direction.LEFT)
            KeyEvent.KEYCODE_DPAD_RIGHT -> move(HomeOrder.Direction.RIGHT)
            KeyEvent.KEYCODE_DPAD_UP -> move(HomeOrder.Direction.UP)
            KeyEvent.KEYCODE_DPAD_DOWN -> move(HomeOrder.Direction.DOWN)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BACK -> if (event.repeatCount == 0) {
                // The OK that lifted it, still held, isn't one that sets it down.
                drop()
                swallowUp = event.keyCode
            }
        }
        return true
    }

    private fun slotX(i: Int) = (AppleTv.SIDE + (i % AppleTv.COLUMNS) * (AppleTv.ICON_W + AppleTv.ICON_GAP)) * dp
    private fun slotY(i: Int) = (AppleTv.DOCK_ROW_TOP + (i / AppleTv.COLUMNS) * AppleTv.ROW_PITCH) * dp

    /** A frame of the jiggle, the settle and the slides; stops itself once there are none. */
    private fun frame() {
        val now = AnimationUtils.currentAnimationTimeMillis()
        val tile = jiggled
        if (tile != null) {
            if (lifted >= 0) {
                jiggleAt(((now - jiggleStart) % JIGGLE_MS) / JIGGLE_MS.toFloat())
            } else {
                // Set down: from where the jiggle was straight back to rest (tvOS's 0.0875 s, linear).
                val left = 1f - min(1f, (now - settleStart) / DROP_SETTLE_MS)
                jiggleX = settleFrom[0] * left
                jiggleY = settleFrom[1] * left
                jiggleR = settleFrom[2] * left
                if (left == 0f) jiggled = null
            }
        }
        slides.removeAll { now - it.start >= MOVE_MS }
        icons.forEach(::follow)
        if (tile != null && jiggled == null) follow(tile)
        if (jiggled == null && slides.isEmpty()) motion.cancel()
        invalidate()
    }

    /** tvOS's HB-Jiggle-Position and HB-Jiggle-Transform at `f` of a loop: keyframes, linear between them. */
    private fun jiggleAt(f: Float) {
        val p = f * (JIGGLE_POSITION.size - 1)
        val i = min(p.toInt(), JIGGLE_POSITION.size - 2)
        val t = p - i
        val pt = dp / 2
        jiggleX = (JIGGLE_POSITION[i][0] + (JIGGLE_POSITION[i + 1][0] - JIGGLE_POSITION[i][0]) * t) * pt
        jiggleY = (JIGGLE_POSITION[i][1] + (JIGGLE_POSITION[i + 1][1] - JIGGLE_POSITION[i][1]) * t) * pt
        val r = f * (JIGGLE_ROTATION.size - 1)
        val j = min(r.toInt(), JIGGLE_ROTATION.size - 2)
        jiggleR = Math.toDegrees((JIGGLE_ROTATION[j] + (JIGGLE_ROTATION[j + 1] - JIGGLE_ROTATION[j]) * (r - j)).toDouble()).toFloat()
    }

    /** Puts `tile` where its slides and jiggle have it now, and its name with it if it's the focused one. */
    private fun follow(tile: AppleTvCard) {
        val now = AnimationUtils.currentAnimationTimeMillis()
        var x = 0f
        var y = 0f
        for (slide in slides) if (slide.tile === tile) {
            val left = 1f - slide.curve(min(1f, (now - slide.start) / MOVE_MS.toFloat()))
            x += slide.dx * left
            y += slide.dy * left
        }
        val jiggling = tile === jiggled
        tile.translationX = x + if (jiggling) jiggleX else 0f
        tile.translationY = y + if (jiggling) jiggleY else 0f
        tile.rotation = if (jiggling) jiggleR else 0f
        if (icons.getOrNull(focused) === tile) {
            // The name is part of the icon on tvOS: it moves and turns with it.
            title.translationX = tile.translationX
            title.translationY = tile.translationY
            title.pivotX = (tile.left + tile.right) / 2f - title.left
            title.pivotY = (tile.top + tile.bottom) / 2f - title.top
            title.rotation = tile.rotation
        }
    }

    /** An icon at an end of the dock grows the dock out that way, its corners there tighter (tvOS's dock). */
    private fun dockEnds(at: Int, ms: Long = AppleTv.FOCUS_IN_MS, curve: Interpolator = AppleTv.FOCUS_CURVE) {
        val inDock = at in 0 until AppleTv.COLUMNS
        val left = if (inDock && at == 0) 1f else 0f
        val right = if (inDock && at == AppleTv.COLUMNS - 1) 1f else 0f
        if (left == growLeft && right == growRight && growing == null) return
        growing?.cancel()
        val fromL = growLeft
        val fromR = growRight
        growing = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = curve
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

    /** Each lit icon's shadow, under the icons; a lifted (or settling) icon over the others. */
    override fun dispatchDraw(canvas: Canvas) {
        val dockAt = indexOfChild(dock)
        if (dock.visibility == VISIBLE) drawChild(canvas, dock, drawingTime)
        for (tile in icons) CardShadow.draw(canvas, tile)
        val above = jiggled
        for (i in 0 until childCount) if (i != dockAt) {
            val child = getChildAt(i)
            if (child === above || child === title) continue
            if (child.visibility == VISIBLE || child.animation != null) drawChild(canvas, child, drawingTime)
        }
        if (above != null) drawChild(canvas, above, drawingTime)
        drawChild(canvas, title, drawingTime)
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

        /**
         * A lifted tile's jiggle, tvOS 26.5's own (HB-Jiggle-Position, HB-Jiggle-Transform): over 0.325 s,
         * again and again, linear, these offsets in Apple's points (a dp is two) and turns in radians.
         */
        const val JIGGLE_MS = 325L
        val JIGGLE_POSITION = arrayOf(floatArrayOf(-1f, 1f), floatArrayOf(-1f, -2f), floatArrayOf(-1f, 0f), floatArrayOf(1f, -1f), floatArrayOf(-1f, 1f))
        val JIGGLE_ROTATION = floatArrayOf(-0.02820452f, 0.02820452f, -0.02820452f)

        /** The keys a lifted tile takes. */
        private val LIFTED_KEYS = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MENU)

        /** Set down, the jiggle goes straight back to rest in 0.0875 s, linear. */
        const val DROP_SETTLE_MS = 87.5f

        /**
         * A move: 0.3 s. The lifted tile glides (ease in, ease out); each tile it passes springs, tvOS's
         * critically damped spring (mass 1, stiffness 438.6491, damping 41.8879: response 0.3 s), cut off at
         * 0.3 s as Core Animation cuts it; the dock's ends grow with the lifted tile, ease in and out.
         */
        const val MOVE_MS = 300L
        val EASE_IN_OUT: Interpolator = PathInterpolator(0.42f, 0f, 0.58f, 1f)
        private val SPRING_OMEGA = sqrt(438.6491f)

        fun glideCurve(t: Float) = EASE_IN_OUT.getInterpolation(t)

        fun springCurve(t: Float): Float {
            val wt = SPRING_OMEGA * t * MOVE_MS / 1000f
            return 1f - (1f + wt) * exp(-wt)
        }
    }
}
