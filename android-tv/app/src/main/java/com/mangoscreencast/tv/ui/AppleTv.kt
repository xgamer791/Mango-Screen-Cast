package com.mangoscreencast.tv.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Apple TV's own numbers, read out of Apple's tvOS 26.6.1 (23L781) firmware with the REA reverse
 * engineering skill: the Home screen's HeadBoardHome and TVSystemUI, UIKitCore's tvOS cells and focus,
 * and DesignLibrary's TV materials. tvOS lays out a 1920 x 1080 pt screen and Android TV a 960 x 540 dp
 * one, so a dp here is two of Apple's points, and its sp sizes are its text styles' points halved.
 */
object AppleTv {
    // The Home screen's grid: tvOS 26's "Newport" icons (TVSUIAppGridIconSize_Newport) and HBMainAppGrid*.

    /** An app icon is 250 x 150 pt, and 306 x 184 pt while it has the focus. */
    const val ICON_W = 125f
    const val ICON_H = 75f
    const val ICON_FOCUSED_W = 153f
    const val ICON_FOCUSED_H = 92f

    /** An icon's corners: 30 pt at its 250 pt width, growing with it (TVSUIAppIconCornerRadiusForWidth), continuous. */
    const val ICON_RADIUS_PER_WIDTH = 30f / 250f

    /** Six icons across, 48 pt apart, 90 pt in from each side; rows 110 pt apart. */
    const val COLUMNS = 6
    const val ICON_GAP = 24f
    const val SIDE = 45f
    const val ROW_GAP = 55f
    const val ROW_PITCH = ICON_H + ROW_GAP

    /** The top row, on the dock, starts 824 pt down, under the top shelf; 178 pt is left under the last row. */
    const val DOCK_ROW_TOP = 412f
    const val BOTTOM = 89f

    /**
     * The first row under the dock starts 1056 pt down, 82 pt under the dock's icons, so its top 24 pt (16% of its
     * icons) shows at the foot of the screen, as on Apple's Home in its photos of tvOS 26 (measured on two: the
     * dock's icons at 412 dp there too, the row under them from 527.7 and 528.2 dp).
     */
    const val UNDER_DOCK_TOP = 528f

    /**
     * The rows under the dock are as far apart as the first of them is under the dock's icons, 41 dp, so every gap
     * between Home's rows of apps is the same (Chris, with a photo of Home, its last row 55 dp under the row
     * before and that one 41 dp under the dock's: "make the gap between rows equal, the last row has a large gap").
     * Only a row with a widget in it keeps the grid's [ROW_PITCH] to the next: a widget is 125 dp tall, taller
     * than this gap leaves room for.
     */
    const val UNDER_DOCK_GAP = UNDER_DOCK_TOP - DOCK_ROW_TOP - ICON_H
    const val UNDER_DOCK_PITCH = ICON_H + UNDER_DOCK_GAP

    /** The dock's glass reaches 40 pt round its icons, its corners 70 pt: the icons' 30 and its 40, concentric. */
    const val DOCK_PADDING = 20f
    const val DOCK_RADIUS = 35f

    /** With an icon at one of its ends focused, the dock grows 11 pt that way and its corners there are 61 pt. */
    const val DOCK_EDGE_GROWTH = 5.5f
    const val DOCK_EDGE_RADIUS = 30.5f

    // UIKitCore's tvOS cells and controls with Liquid Glass (UITableConstants_TV, _UIFloatingContentView).

    /**
     * A cell: 66 pt tall (120 with a second line), 20 pt margins. Its corners are Apple TV's Settings rows', near
     * square (Chris, with Apple TV's Settings beside Mango's: "more square radius than round"): 10 pt, not the
     * capsule tvOS 26's Liquid Glass cells have.
     */
    const val CELL_H = 33f
    const val CELL_SUBTITLE_H = 60f
    const val CELL_RADIUS = 5f
    const val CELL_MARGIN = 10f

    /** A focused control's specular highlight, and the border round one at rest. */
    const val SPECULAR = 0.1f
    const val UNFOCUSED_BORDER = 0.05f

    // tvOS's text styles, in points halved (Apple's published sizes: the firmware keeps them compiled in).
    const val TITLE_1 = 38f
    const val TITLE_2 = 28.5f
    const val TITLE_3 = 24f
    const val HEADLINE = 19f
    const val CALLOUT = 15.5f
    const val BODY = 14.5f
    const val CAPTION_1 = 12.5f
    const val CAPTION_2 = 11.5f

    // Colours on the dark theme: the Settings app's list (SettingsListStyleSheet) and TVFocusMaterial.

    /** A cell at rest: white at 10%. */
    const val CELL = 0x1AFFFFFF

    /** A cell with the focus: TVFocusMaterial, 80% white with 30% more white added over what's behind. */
    const val CELL_FOCUSED = 0xF7FFFFFF.toInt()

    /** Words on a cell at rest, and its second line and accessories (white at 50%). */
    const val TEXT = 0xFFFFFFFF.toInt()
    const val TEXT_SECONDARY = 0x8CFFFFFF.toInt()

    /** Words on a focused cell, and its second line and accessories (the stylesheet's black at 50%). */
    const val TEXT_FOCUSED = 0xFF000000.toInt()
    const val TEXT_FOCUSED_SECONDARY = 0x80000000.toInt()

    /** A panel of dark glass (TVThinMaterial: what's behind blurred, saturated and under black at 32%). */
    const val PANEL = 0xD91F1F22.toInt()
    const val PANEL_RIM = 0x1FFFFFFF

    /** The focus coming on, quickly, and going, a little slower. */
    const val FOCUS_IN_MS = 220L
    const val FOCUS_OUT_MS = 260L
    val FOCUS_CURVE: Interpolator = PathInterpolator(0.25f, 0.1f, 0.25f, 1f)

    /** A focused card's shadow: soft, below it (HeadBoardUI's IconDropShadow, matched by eye). */
    const val SHADOW_BLUR = 18f
    const val SHADOW_Y = 11f
    const val SHADOW_ALPHA = 0.45f
}

/**
 * Apple's continuous corners (kCACornerCurveContinuous, which tvOS gives its icons, dock and cells): the
 * curve leaves each straight side gradually rather than as a quarter circle. Drawn as Figma draws iOS's,
 * with 60% corner smoothing: a short arc mid-corner, eased into each side by a cubic. Where there isn't room
 * to ease (a capsule) the corner keeps its radius and gives up smoothing, so it ends as a plain semicircle.
 */
object ContinuousCorners {
    const val SMOOTHING = 0.6f

    /** The shape `left`..`bottom` with corners of `radius`, into `out`. */
    fun path(out: Path, left: Float, top: Float, right: Float, bottom: Float, radius: Float): Path =
        path(out, left, top, right, bottom, floatArrayOf(radius, radius, radius, radius))

    /** The shape with each corner its own radius: top left, top right, bottom right, bottom left. */
    fun path(out: Path, left: Float, top: Float, right: Float, bottom: Float, radii: FloatArray, smoothing: Float = SMOOTHING): Path {
        out.reset()
        val w = right - left
        val h = bottom - top
        if (w <= 0f || h <= 0f) return out
        val budget = min(w, h) / 2f
        val tl = corner(radii[0], smoothing, budget)
        val tr = corner(radii[1], smoothing, budget)
        val br = corner(radii[2], smoothing, budget)
        val bl = corner(radii[3], smoothing, budget)
        out.moveTo(left + tl.p, top)
        // Clockwise, each corner given by its point and the sides it joins (in along u, out along v).
        corner(out, tr, right, top, 1f, 0f, 0f, 1f)
        corner(out, br, right, bottom, 0f, 1f, -1f, 0f)
        corner(out, bl, left, bottom, -1f, 0f, 0f, -1f)
        corner(out, tl, left, top, 0f, -1f, 1f, 0f)
        out.close()
        return out
    }

    /** An outline for a view of these corners: the exact shape where Android can clip to one (13 and later). */
    fun outline(radius: () -> Float): ViewOutlineProvider = object : ViewOutlineProvider() {
        private val shape = Path()

        override fun getOutline(view: View, outline: Outline) {
            val r = radius()
            if (Build.VERSION.SDK_INT >= 33) {
                outline.setPath(path(shape, 0f, 0f, view.width.toFloat(), view.height.toFloat(), r))
            } else {
                outline.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
    }

    private class Corner(val r: Float, val p: Float, val a: Float, val b: Float, val c: Float, val d: Float, val arc: Float)

    private fun rad(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()

    private fun corner(radius: Float, smoothing: Float, budget: Float): Corner {
        val r = radius.coerceIn(0f, budget)
        if (r <= 0f) return Corner(0f, 0f, 0f, 0f, 0f, 0f, 90f)
        val s = min(smoothing, budget / r - 1f).coerceAtLeast(0f)
        val p = min((1f + s) * r, budget)
        val arc = 90f * (1f - s)
        val arcLength = sin(rad(arc / 2f)) * r * sqrt(2f)
        val alpha = (90f - arc) / 2f
        val p3ToP4 = r * tan(rad(alpha / 2f))
        val beta = 45f * s
        val c = p3ToP4 * cos(rad(beta))
        val d = c * tan(rad(beta))
        val b = (p - arcLength - c - d) / 3f
        return Corner(r, p, 2f * b, b, c, d, arc)
    }

    /** A point `x` back along the side coming in and `y` along the side going out, from the corner (kx, ky). */
    private fun corner(path: Path, k: Corner, kx: Float, ky: Float, ux: Float, uy: Float, vx: Float, vy: Float) {
        fun px(x: Float, y: Float) = kx - x * ux + y * vx
        fun py(x: Float, y: Float) = ky - x * uy + y * vy
        path.lineTo(px(k.p, 0f), py(k.p, 0f))
        if (k.r <= 0f) return
        val ex = k.p - k.a - k.b - k.c
        path.cubicTo(px(k.p - k.a, 0f), py(k.p - k.a, 0f), px(k.p - k.a - k.b, 0f), py(k.p - k.a - k.b, 0f), px(ex, k.d), py(ex, k.d))
        val cx = px(k.r, k.r)
        val cy = py(k.r, k.r)
        val start = Math.toDegrees(atan2((py(ex, k.d) - cy).toDouble(), (px(ex, k.d) - cx).toDouble())).toFloat()
        path.arcTo(RectF(cx - k.r, cy - k.r, cx + k.r, cy + k.r), start, k.arc, false)
        path.cubicTo(px(0f, k.p - k.a - k.b), py(0f, k.p - k.a - k.b), px(0f, k.p - k.a), py(0f, k.p - k.a), px(0f, k.p), py(0f, k.p))
    }
}

/**
 * A box with Apple's continuous corners: one colour (or a gradient down it) and, if asked, a rim. Its
 * outline is the same shape, so a view it's the background of can clip to it and cast its shadow.
 */
class ContinuousRectDrawable(color: Int = Color.TRANSPARENT, radius: Float = 0f) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shape = Path()
    private val rimShape = Path()
    private var radii = floatArrayOf(radius, radius, radius, radius)
    private var alphaValue = 255

    /** Its colour. Setting one drops a gradient. */
    var color: Int = color
        set(value) {
            if (field == value && gradient == null) return
            field = value
            gradient = null
        }

    /** Colours from its top to its bottom, instead of one. */
    var gradient: IntArray? = null
        set(value) {
            field = value
            shade()
            invalidateSelf()
        }

    /** One radius for all four corners. */
    var radius: Float
        get() = radii[0]
        set(value) = setRadii(value, value, value, value)

    /** A line round its edge, inside it, `rimWidth` px wide. */
    var rimWidth = 0f
        set(value) {
            field = value
            reshape()
            invalidateSelf()
        }
    var rimColor = Color.TRANSPARENT
        set(value) {
            field = value
            invalidateSelf()
        }

    fun setRadii(topLeft: Float, topRight: Float, bottomRight: Float, bottomLeft: Float) {
        radii = floatArrayOf(topLeft, topRight, bottomRight, bottomLeft)
        reshape()
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        reshape()
        shade()
    }

    private fun reshape() {
        val b = bounds
        ContinuousCorners.path(shape, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), radii)
        val i = rimWidth / 2f
        if (i > 0f) {
            val inner = FloatArray(4) { (radii[it] - i).coerceAtLeast(0f) }
            ContinuousCorners.path(rimShape, b.left + i, b.top + i, b.right - i, b.bottom - i, inner)
        }
    }

    private fun shade() {
        val colours = gradient
        fill.shader = if (colours != null && colours.size >= 2) {
            LinearGradient(0f, bounds.top.toFloat(), 0f, bounds.bottom.toFloat(), colours, null, Shader.TileMode.CLAMP)
        } else null
    }

    override fun draw(canvas: Canvas) {
        if (gradient != null) {
            fill.color = Color.BLACK
            fill.alpha = alphaValue
        } else {
            fill.color = color
            fill.alpha = Color.alpha(color) * alphaValue / 255
        }
        if (fill.alpha > 0) canvas.drawPath(shape, fill)
        if (rimWidth > 0f && Color.alpha(rimColor) > 0) {
            rimPaint.strokeWidth = rimWidth
            rimPaint.color = rimColor
            rimPaint.alpha = Color.alpha(rimColor) * alphaValue / 255
            canvas.drawPath(rimShape, rimPaint)
        }
    }

    override fun getOutline(outline: Outline) {
        if (Build.VERSION.SDK_INT >= 30) outline.setPath(shape) else outline.setRoundRect(bounds, radii[0])
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
        invalidateSelf()
    }

    override fun getAlpha() = alphaValue

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/**
 * A tvOS card: an app icon on Home, a poster on a browse page, a game. Everything in it is cut to Apple's
 * continuous corners; at rest a hairline (white at 5%) shows its edge. With the focus it grows (an app icon
 * from 250 x 150 to 306 x 184 pt), catches the light along its top (the specular highlight, 10%) and its
 * edge brightens; its row draws the shadow it lifts off the page on (CardShadow), since a card's own
 * drawing stops at its corners. A card a row marks itself is [lit] the same way without the focus.
 */
open class AppleTvCard @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    private val density = resources.displayMetrics.density

    /** Its corners' radius in px; unset, an app icon's (30 pt at a 250 pt width, with its width). */
    var radius = Float.NaN
        set(value) {
            field = value
            reshape()
        }

    /** How much bigger it is with the focus, across and down. */
    var focusScaleX = AppleTv.ICON_FOCUSED_W / AppleTv.ICON_W
    var focusScaleY = AppleTv.ICON_FOCUSED_H / AppleTv.ICON_H

    /**
     * Whether it draws its own hairline edge and, lit, the light along its top: an icon's. A widget's card
     * doesn't, as its glass has a rim of its own; it only grows and lifts on its shadow.
     */
    var edged = true
        set(value) {
            field = value
            invalidate()
        }

    /** Lit as if it had the focus (a row that marks its selection itself). */
    var lit = false
        set(value) {
            if (field == value) return
            field = value
            lightTo(if (value || isFocused) 1f else 0f)
        }

    /** How far the focus's light has come on: 0 at rest, 1 focused. */
    var light = 0f
        private set

    /** How far OK is pressed in. */
    private var press = 0f

    /** Its shape, in its own px. */
    val shape = Path()

    private var lighting: ValueAnimator? = null
    private var pressing: ValueAnimator? = null
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init {
        setWillNotDraw(false)
        isFocusable = true
        isClickable = true
        outlineProvider = ContinuousCorners.outline { cornerRadius() }
        clipToOutline = true
    }

    fun cornerRadius(): Float = if (radius.isNaN()) width * AppleTv.ICON_RADIUS_PER_WIDTH else radius

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        reshape()
    }

    private fun reshape() {
        ContinuousCorners.path(shape, 0f, 0f, width.toFloat(), height.toFloat(), cornerRadius())
        sheen.shader = LinearGradient(0f, 0f, 0f, height * 0.55f,
            Color.argb((AppleTv.SPECULAR * 255).roundToInt(), 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        invalidateOutline()
        invalidate()
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        lightTo(if (gainFocus || lit) 1f else 0f)
    }

    private fun lightTo(target: Float) {
        lighting?.cancel()
        if (light == target) return
        lighting = ValueAnimator.ofFloat(light, target).apply {
            duration = if (target > light) AppleTv.FOCUS_IN_MS else AppleTv.FOCUS_OUT_MS
            interpolator = AppleTv.FOCUS_CURVE
            addUpdateListener {
                light = it.animatedValue as Float
                lightChanged()
            }
            start()
        }
    }

    /** OK held down sinks it back most of the way to its size at rest, as tvOS's press does. */
    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val target = if (isPressed) 1f else 0f
        if (target == press && pressing == null) return
        pressing?.cancel()
        pressing = ValueAnimator.ofFloat(press, target).apply {
            duration = PRESS_MS
            interpolator = AppleTv.FOCUS_CURVE
            addUpdateListener {
                press = it.animatedValue as Float
                lightChanged()
            }
            start()
        }
    }

    private fun lightChanged() {
        val grow = light * (1f - PRESS_SINK * press)
        scaleX = 1f + (focusScaleX - 1f) * grow
        scaleY = 1f + (focusScaleY - 1f) * grow
        (parent as? View)?.invalidate()
        invalidate()
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        if (!edged) return
        val f = light
        edge.strokeWidth = 2f * density
        edge.color = Color.argb(((AppleTv.UNFOCUSED_BORDER + EDGE_LIT * f) * 255).roundToInt(), 255, 255, 255)
        canvas.drawPath(shape, edge)
        if (f > 0f) {
            sheen.alpha = (f * 255).roundToInt()
            canvas.drawPath(shape, sheen)
        }
    }

    override fun onDetachedFromWindow() {
        lighting?.cancel()
        pressing?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        /** How bright its edge gets in the light, over its 5% at rest. */
        const val EDGE_LIT = 0.25f

        /** A press, and how far it sinks a focused card back towards its size at rest. */
        const val PRESS_MS = 120L
        const val PRESS_SINK = 0.6f
    }
}

/**
 * The shadow a lit [AppleTvCard] lifts off its page on: drawn by whatever holds the card, under it and
 * outside its edge only, so a card with see-through parts never shows it through itself.
 */
object CardShadow {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val path = Path()
    private val matrix = Matrix()

    /** `card`'s shadow on `canvas`, which is in the coordinates `card` is laid out in, moved by (dx, dy). */
    fun draw(canvas: Canvas, card: AppleTvCard, dx: Float = 0f, dy: Float = 0f) {
        val f = card.light
        if (f < 0.01f || card.visibility != View.VISIBLE) return
        val d = card.resources.displayMetrics.density
        paint.setShadowLayer(AppleTv.SHADOW_BLUR * d, 0f, AppleTv.SHADOW_Y * d * f,
            Color.argb((AppleTv.SHADOW_ALPHA * f * 255).roundToInt(), 0, 0, 0))
        matrix.set(card.matrix)
        matrix.postTranslate(card.left + dx, card.top + dy)
        path.set(card.shape)
        path.transform(matrix)
        canvas.save()
        clipOut(canvas, path)
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    @Suppress("DEPRECATION")
    private fun clipOut(canvas: Canvas, path: Path) {
        if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(path) else canvas.clipPath(path, Region.Op.DIFFERENCE)
    }

    /** The shadows of `parent`'s cards, each child that is one or holds one directly. */
    fun drawUnder(canvas: Canvas, parent: android.view.ViewGroup) {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child is AppleTvCard) {
                draw(canvas, child)
            } else if (child is android.view.ViewGroup) {
                for (j in 0 until child.childCount) {
                    val card = child.getChildAt(j) as? AppleTvCard ?: continue
                    draw(canvas, card, child.left + child.translationX - child.scrollX, child.top + child.translationY - child.scrollY)
                }
            }
        }
    }
}

/** A column whose [AppleTvCard] (a browse page's poster over its name) casts its shadow under it. */
class CardColumn @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    init {
        clipChildren = false
        clipToPadding = false
    }

    override fun dispatchDraw(canvas: Canvas) {
        CardShadow.drawUnder(canvas, this)
        super.dispatchDraw(canvas)
    }
}
