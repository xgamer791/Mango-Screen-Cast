package com.mangoscreencast.tv.ui

import android.content.Context
import com.mangoscreencast.tv.ui.home.GlassTheme
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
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
import android.widget.TextView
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
 *
 * A whole page of glass (Settings) is over Home's wallpaper instead, frosted the same ([wallpaper]).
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

    /**
     * The wallpaper frosted last ([wallpaper]) and which it was; the one being frosted now, and who's
     * waiting for it. All on the main thread.
     */
    private var wallpaperOf = 0
    private var wallpaperFrost: Bitmap? = null
    private var wallpaperMaking = 0
    private val wallpaperWaiting = ArrayList<(Bitmap?) -> Unit>()

    /**
     * Home's wallpaper as it is now (HomeWallpaper.at), frosted as the screen is for a panel, to `got` on
     * the main thread: at once if it's been made, else when it is; null if it can't be. It's what a whole
     * page of glass is over. Each wallpaper is frosted once and kept until the next. Call it on the main
     * thread.
     */
    fun wallpaper(context: Context, got: (Bitmap?) -> Unit = {}) {
        val res = HomeWallpaper.at(System.currentTimeMillis())
        wallpaperFrost?.takeIf { wallpaperOf == res }?.let { return got(it) }
        wallpaperWaiting += got
        if (wallpaperMaking == res) return
        wallpaperMaking = res
        val app = context.applicationContext
        worker.execute {
            val frost = try {
                val screen = app.resources.displayMetrics
                val height = (WIDTH.toFloat() * screen.heightPixels / screen.widthPixels).roundToInt().coerceAtLeast(1)
                // Decoded small: the frost has no use for its detail.
                val small = BitmapFactory.decodeResource(app.resources, res, BitmapFactory.Options().apply { inSampleSize = 4 })
                small?.let {
                    val shot = Bitmap.createScaledBitmap(it, WIDTH, height, true)
                    if (shot !== it) it.recycle()
                    frost(app, shot)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "couldn't frost the wallpaper", t)
                null
            }
            onMain {
                if (frost != null) {
                    wallpaperOf = res
                    wallpaperFrost = frost
                }
                if (wallpaperMaking == res) wallpaperMaking = 0
                val waiting = wallpaperWaiting.toList()
                wallpaperWaiting.clear()
                waiting.forEach { it(frost) }
            }
        }
    }

    /** `shot` (the screen, [WIDTH] px wide) frosted, as a panel's copy is; `shot` is used up. Off the main thread. */
    internal fun frostOf(context: Context, shot: Bitmap): Bitmap = frost(context.applicationContext, shot)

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
 * Liquid Glass for a panel that opens over the screen, the same glass as Home's dock (AppGrid's DOCK_*):
 * what's behind it frosted and saturated ([frost], PanelFrost's copy of the screen: the piece under the
 * panel wherever it is, so it stays true as the panel moves or grows), as bright as it is, under the dock's
 * light tint; light falling down its top; and the specular rim, a hairline lit from the top left that
 * catches again at the bottom right. Apple's continuous corners. How light the glass comes out depends on
 * what's behind it, so what's written on it takes its ink from that (GlassInk). Before its frost comes, and
 * where there's none to be had, it's plain dark glass. Its outline is its shape, so its panel clips to it
 * and lifts off the screen on a shadow.
 *
 * `host` is the view it's the background of: where that is on screen is where the frost is cut from, so
 * a panel that moves must redraw (invalidate) on each frame of its way.
 */
class PanelGlassDrawable(private val host: View, private val radius: Float) : Drawable() {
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
        colorFilter = ColorMatrixColorFilter(LiquidGlassLayout.filterMatrix(SATURATION, BRIGHTNESS))
    }
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TINT }
    private val plainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PLAIN }

    /** Dark glass's smoked veil over the tint (GlassTheme), none for Light. */
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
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
            val shade = GlassTheme.shade(host.context)
            if (shade != 0) {
                shadePaint.color = shade
                canvas.drawPath(shape, shadePaint)
            }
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
        /** The dock's glass: what's behind saturated by 1.8 and left as bright as it is, under white at 18%. */
        const val SATURATION = AppGrid.DOCK_SATURATION
        const val BRIGHTNESS = AppGrid.DOCK_BRIGHTNESS
        const val TINT = AppGrid.DOCK_TINT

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

/**
 * A whole page of the dock's glass (Settings): Home's wallpaper frosted ([frost], PanelFrost.wallpaper)
 * and stretched over it, saturated and tinted as a panel's glass is. Plain dark glass until it comes.
 */
class GlassPageDrawable : Drawable() {
    var frost: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            invalidateSelf()
        }

    private val frostPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(LiquidGlassLayout.filterMatrix(PanelGlassDrawable.SATURATION, PanelGlassDrawable.BRIGHTNESS))
    }

    override fun draw(canvas: Canvas) {
        val image = frost
        if (image == null) {
            canvas.drawColor(PanelGlassDrawable.PLAIN or 0xFF000000.toInt())
        } else {
            canvas.drawBitmap(image, null, bounds, frostPaint)
            canvas.drawColor(PanelGlassDrawable.TINT)
        }
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

/**
 * What's written on Liquid Glass. The dock's glass is as light as what's behind it, so its ink is chosen
 * for each panel as it opens, as tvOS turns the labels on its glass: white where the glass comes out dark
 * ([WHITE]), near black where it comes out light ([BLACK]). With it go the platters that tiles and rows
 * rest on (lighter glass, strong enough under black ink to carry it over a dark patch), and under white
 * words on bare glass a soft shadow, which keeps their edges over a light patch.
 */
class GlassInk private constructor(
    /** Whether it's the near black, for light glass. */
    val black: Boolean,
    /** Words and glyphs. */
    val content: Int,
    /** A value, a second line, a label. */
    val secondary: Int,
    /** A dot, a hairline. */
    val faint: Int,
    /** A tile or a row at rest: lighter glass. */
    val platter: Int,
    /** A card that's fainter than a tile (a notification). */
    val card: Int,
    /** Red, for what deletes. */
    val destructive: Int,
    /** The shadow under words on bare glass; clear under black ink. */
    val shadow: Int,
) {
    /**
     * Puts this ink's shadow under `text`. `lit` (0 to 1) is how far a focus platter has come up under
     * it, which takes the shadow away as it comes.
     */
    fun shade(text: TextView, lit: Float = 0f) {
        val alpha = ((shadow ushr 24) * (1f - lit.coerceIn(0f, 1f))).roundToInt()
        if (alpha == 0) return text.setShadowLayer(0f, 0f, 0f, 0)
        val dp = text.resources.displayMetrics.density
        text.setShadowLayer(SHADOW_DP * dp, 0f, SHADOW_DOWN_DP * dp, (alpha shl 24) or (shadow and 0xFFFFFF))
    }

    companion object {
        /** On dark glass: white, on platters of white at 16%. */
        val WHITE = GlassInk(
            black = false,
            content = 0xFFFFFFFF.toInt(),
            secondary = 0xD9FFFFFF.toInt(),
            faint = 0x59FFFFFF,
            platter = 0x29FFFFFF,
            card = 0x1FFFFFFF,
            destructive = 0xFFFF6961.toInt(),
            shadow = 0x52000000,
        )

        /** On light glass: black at 85%, on platters of white at 32%. */
        val BLACK = GlassInk(
            black = true,
            content = 0xD9000000.toInt(),
            secondary = 0x99000000.toInt(),
            faint = 0x40000000,
            platter = 0x52FFFFFF,
            card = 0x47FFFFFF,
            destructive = 0xFFC8140A.toInt(),
            shadow = 0x00000000,
        )

        /** tvOS's focus material, the same on any glass: a white platter, its words near black and its values grey. */
        const val FOCUSED = 0xF7FFFFFF.toInt()
        const val ON_FOCUSED = 0xD9000000.toInt()
        const val ON_FOCUSED_SECONDARY = 0x80000000.toInt()

        /** The shadow under white words: 3 dp soft, half a dp down. */
        const val SHADOW_DP = 3f
        const val SHADOW_DOWN_DP = 0.5f

        /**
         * The glass is light, and takes black ink, once its lightest parts (all but the lightest 15% of it)
         * pass a relative luminance of 0.3: white words there would have under 3:1 against it.
         */
        const val LIGHT = 0.3f
        const val LIGHTEST = 0.85f

        /** How many places across and down the glass is looked at. */
        private const val GRID = 16

        /**
         * The ink for glass over this piece of `frost` (PanelFrost's copy of the whole screen, or of the
         * wallpaper): `left`..`bottom` as shares of it, 0 to 1. White for the plain dark glass of no frost.
         */
        fun over(frost: Bitmap?, left: Float = 0f, top: Float = 0f, right: Float = 1f, bottom: Float = 1f): GlassInk {
            if (frost == null || frost.isRecycled || frost.width < 1 || frost.height < 1) return WHITE
            val colours = IntArray(GRID * GRID)
            for (row in 0 until GRID) {
                for (column in 0 until GRID) {
                    val x = (left + (right - left) * (column + 0.5f) / GRID) * frost.width
                    val y = (top + (bottom - top) * (row + 0.5f) / GRID) * frost.height
                    colours[row * GRID + column] = frost.getPixel(x.toInt().coerceIn(0, frost.width - 1), y.toInt().coerceIn(0, frost.height - 1))
                }
            }
            return of(colours)
        }

        /** The ink for glass over these colours of what's behind it, frosted. */
        fun of(behind: IntArray): GlassInk {
            if (behind.isEmpty()) return WHITE
            val lights = FloatArray(behind.size) { luminance(glass(behind[it])) }
            lights.sort()
            return if (lights[((lights.size - 1) * LIGHTEST).roundToInt()] > LIGHT) BLACK else WHITE
        }

        /** The glass's colour over `behind`: saturated and tinted as PanelGlassDrawable draws it. */
        internal fun glass(behind: Int): Int {
            val m = LiquidGlassLayout.filterMatrix(PanelGlassDrawable.SATURATION, PanelGlassDrawable.BRIGHTNESS).array
            val r = Color.red(behind).toFloat()
            val g = Color.green(behind).toFloat()
            val b = Color.blue(behind).toFloat()
            val tint = PanelGlassDrawable.TINT
            val t = Color.alpha(tint) / 255f
            fun channel(row: Int, tinted: Int): Int {
                val v = (m[row * 5] * r + m[row * 5 + 1] * g + m[row * 5 + 2] * b + m[row * 5 + 4]).coerceIn(0f, 255f)
                return (v * (1f - t) + tinted * t).roundToInt().coerceIn(0, 255)
            }
            return Color.rgb(channel(0, Color.red(tint)), channel(1, Color.green(tint)), channel(2, Color.blue(tint)))
        }

        /** A colour's relative luminance (sRGB), 0 to 1. */
        internal fun luminance(colour: Int): Float {
            fun linear(c: Int): Double {
                val v = c / 255.0
                return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
            }
            return (0.2126 * linear(Color.red(colour)) + 0.7152 * linear(Color.green(colour)) + 0.0722 * linear(Color.blue(colour))).toFloat()
        }
    }
}
