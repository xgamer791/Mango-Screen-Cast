package com.mangoscreencast.tv.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * What's on screen behind a panel that opens over it (an app's options, the gear's panel), frosted, so
 * the panel can be Liquid Glass. A panel is a window of its own, over Home's or another app's, so it can't
 * see what it covers, and this TV doesn't blur behind windows (no supports_background_blur). So just before
 * a panel opens, the screen is copied, small, once: the page of Mango's that's up (Canvas1440Layout.copy),
 * or over another app a picture of the screen from the gear's service (GearKeyService.screenshot). It's
 * frosted off the main thread, as far as tvOS's TV materials blur (50 pt), and kept only until the next
 * one. The panel waits a moment for it ([whenReady]) and then draws its own piece of it, wherever it is
 * (PanelGlassDrawable). With no copy to be had there's no frost, and the panel is plain dark glass.
 */
object PanelFrost {
    private const val TAG = "PanelFrost"

    /** The copy's width in px: the screen at a quarter of its size, which a frost this heavy leaves smooth. */
    const val WIDTH = 480

    /** tvOS's TV materials blur what's behind by 50 pt: 25 dp. */
    const val BLUR_DP = 25f

    /** How long a panel waits for its frost before it opens without it. */
    const val WAIT_MS = 220L

    /** In a panel's intent: which copy was begun for it ([begin]). */
    const val EXTRA = "panel_frost"

    /** Where the screen is frosted: one thread, so the newest lands last. */
    internal var worker: Executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** The copy begun last, its frost once made, and who's waiting for it. All on the main thread. */
    private var round = 0
    private var made: Bitmap? = null
    private var making = false
    private var waiting: ((Bitmap?) -> Unit)? = null

    /**
     * Copies the screen as it is now and starts frosting it, before a panel opens over it. The number
     * it gives goes in the panel's intent ([EXTRA]), so the panel waits for this copy and no other.
     */
    fun begin(context: Context): Int {
        val mine = ++round
        made = null
        making = true
        waiting = null
        val finish = { frost: Bitmap? ->
            onMain {
                if (mine == round) {
                    made = frost
                    making = false
                    waiting?.also { waiting = null }?.invoke(frost)
                }
            }
        }
        val app = context.applicationContext
        try {
            capture(app) { shot ->
                if (shot == null) finish(null) else worker.execute {
                    finish(try {
                        frost(app, shot)
                    } catch (t: Throwable) {
                        Log.w(TAG, "couldn't frost the screen", t)
                        null
                    })
                }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't copy the screen", e)
            finish(null)
        }
        return mine
    }

    /**
     * The frost begun as `round` (a panel's [EXTRA]) to `ready`: at once if it's made, or none was begun
     * for this panel; else as soon as it is, or null after [WAIT_MS], when the panel opens without it.
     * A frost that comes after that goes to `late`.
     */
    fun whenReady(round: Int, ready: (Bitmap?) -> Unit, late: (Bitmap) -> Unit = {}) {
        if (round != this.round) return ready(null)
        if (!making) return ready(made)
        var told = false
        waiting = { frost ->
            if (!told) {
                told = true
                ready(frost)
            } else if (frost != null) {
                late(frost)
            }
        }
        main.postDelayed({
            if (!told) {
                told = true
                ready(null)
            }
        }, WAIT_MS)
    }

    private fun onMain(run: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) run() else main.post(run)
    }

    /** The screen as it is, [WIDTH] px wide, to `got` (on any thread); null if there's no way to copy it. */
    private fun capture(context: Context, got: (Bitmap?) -> Unit) {
        val screen = context.resources.displayMetrics
        val height = (WIDTH.toFloat() * screen.heightPixels / screen.widthPixels).roundToInt().coerceAtLeast(1)
        val page = Canvas1440Layout.onScreen()
        if (page == null) return screenshot(height, got)
        page.copy(WIDTH, height) { copy -> if (copy != null) got(copy) else screenshot(height, got) }
    }

    /** A picture of the whole screen from the gear's service, brought down to the copy's size. */
    private fun screenshot(height: Int, got: (Bitmap?) -> Unit) {
        val service = GearKeyService.current() ?: return got(null)
        service.screenshot(worker) { full ->
            got(full?.let {
                try {
                    Bitmap.createScaledBitmap(it, WIDTH, height, true).also { small -> if (small !== it) it.recycle() }
                } catch (t: Throwable) {
                    null
                }
            })
        }
    }

    /** `shot` (the screen, small) frosted. The slow part: off the main thread. */
    private fun frost(context: Context, shot: Bitmap): Bitmap {
        val w = shot.width
        val h = shot.height
        val pixels = IntArray(w * h)
        shot.getPixels(pixels, 0, w, 0, 0, w, h)
        shot.recycle()
        val screen = context.resources.displayMetrics
        // The copy's px to a dp of the screen.
        val scale = w / (screen.widthPixels / screen.density)
        LiquidGlassLayout.gaussianBlur(pixels, w, h, BLUR_DP * scale)
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }
}

/**
 * Liquid Glass for a panel that opens over the screen, as tvOS 26's Control Center and menus are
 * (TVThinMaterial): what's behind it frosted and saturated ([frost], PanelFrost's copy of the screen: the
 * piece under the panel wherever it is, so it stays true as the panel moves or grows), dimmed as far as
 * the screen round it is (`dim`), under black at 32%; light falling down its top; and the specular rim, a
 * hairline lit from the top left that catches again at the bottom right. Apple's continuous corners.
 * Before its frost comes, and where there's none to be had, it's plain dark glass. Its outline is its
 * shape, so its panel clips to it and lifts off the screen on a shadow.
 *
 * `host` is the view it's the background of: where that is on screen is where the frost is cut from, so
 * a panel that moves must redraw (invalidate) on each frame of its way.
 */
class PanelGlassDrawable(private val host: View, private val radius: Float, dim: Float = 0f) : Drawable() {
    /** The screen behind, frosted (PanelFrost); null for plain dark glass. */
    var frost: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            shader = value?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            invalidateSelf()
        }

    private val density = host.resources.displayMetrics.density
    private var shader: BitmapShader? = null
    private val frostPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(LiquidGlassLayout.filterMatrix(SATURATION, 1f - dim))
    }
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TINT }
    private val plainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PLAIN }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = RIM_DP * density
    }
    private val shape = Path()
    private val rimShape = Path()
    private val place = Matrix()
    private val at = IntArray(2)
    private var alphaValue = 255

    override fun onBoundsChange(bounds: Rect) {
        val l = bounds.left.toFloat()
        val t = bounds.top.toFloat()
        val r = bounds.right.toFloat()
        val b = bounds.bottom.toFloat()
        ContinuousCorners.path(shape, l, t, r, b, radius)
        val i = rimPaint.strokeWidth / 2f
        ContinuousCorners.path(rimShape, l + i, t + i, r - i, b - i, (radius - i).coerceAtLeast(0f))
        sheenPaint.shader = LinearGradient(0f, t, 0f, t + SHEEN_DP * density, SHEEN, 0x00FFFFFF, Shader.TileMode.CLAMP)
        rimPaint.shader = LinearGradient(l, t, r, b, intArrayOf(RIM_BRIGHT, RIM_SIDE, RIM_FAINT, RIM_CATCH),
            floatArrayOf(0f, 0.34f, 0.68f, 1f), Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val image = frost
        val cut = shader
        if (image == null || cut == null) {
            canvas.drawPath(shape, plainPaint)
        } else {
            // The frost covers the screen: each of its pixels to its place there, then into the panel's own
            // px, which start where the panel is on screen and are as big as it's grown.
            host.getLocationOnScreen(at)
            val screen = host.resources.displayMetrics
            val sx = host.scaleX.takeIf { it > 0f } ?: 1f
            val sy = host.scaleY.takeIf { it > 0f } ?: 1f
            place.setScale(screen.widthPixels.toFloat() / image.width, screen.heightPixels.toFloat() / image.height)
            place.postTranslate(-at[0].toFloat(), -at[1].toFloat())
            place.postScale(1f / sx, 1f / sy)
            cut.setLocalMatrix(place)
            frostPaint.shader = cut
            canvas.drawPath(shape, frostPaint)
            canvas.drawPath(shape, tintPaint)
        }
        canvas.drawPath(shape, sheenPaint)
        canvas.drawPath(rimShape, rimPaint)
    }

    override fun getOutline(outline: Outline) {
        if (Build.VERSION.SDK_INT >= 30) outline.setPath(shape) else outline.setRoundRect(bounds, radius)
        outline.alpha = SHADOW_UNDER
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
    }

    override fun getAlpha() = alphaValue

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        /** tvOS's TV materials saturate what's behind by up to 1.8, and the thin (dark) one lays black at 32% over it. */
        const val SATURATION = 1.8f
        const val TINT = 0x52000000

        /** Without a frost: dark glass you can't see through. */
        const val PLAIN = 0xF01C1C20.toInt()

        /** Light falling down the glass's top: white at 8%, gone 96 dp down. */
        const val SHEEN = 0x14FFFFFF
        const val SHEEN_DP = 96f

        /** The specular rim: 1 dp; white at 62% at the top left, 13% then 10% along the sides, 42% at the bottom right. */
        const val RIM_DP = 1f
        const val RIM_BRIGHT = 0x9EFFFFFF.toInt()
        const val RIM_SIDE = 0x21FFFFFF
        const val RIM_FAINT = 0x1AFFFFFF
        const val RIM_CATCH = 0x6BFFFFFF

        /**
         * An outline's opacity just short of 1, for what lifts off the screen on a shadow: Android then
         * draws the whole shadow, under the thing too. For something it takes as opaque it leaves the
         * shadow out under it, and cuts that hole too big: on the TV a strip of the screen 6 dp deep,
         * all along under the gear panel's bottom edge, had no shadow on it.
         */
        const val SHADOW_UNDER = 0.99f
    }
}
