package com.mangoscreencast.tv.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/** The profile's disc: its emoji on its colour (Profile), filling the drawable's bounds as a circle. */
class ProfileFaceDrawable(emoji: String, colour: Int) : Drawable() {
    var emoji: String = emoji
        set(value) {
            field = value
            invalidateSelf()
        }

    var colour: Int = colour
        set(value) {
            field = value
            disc.color = value
            invalidateSelf()
        }

    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val r = min(b.width(), b.height()) / 2f
        if (r <= 0f) return
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        canvas.drawCircle(cx, cy, r, disc)
        words.textSize = 2f * r * Profile.EMOJI_OF_DISC
        val metrics = words.fontMetrics
        canvas.drawText(emoji, cx, cy - (metrics.ascent + metrics.descent) / 2f, words)
    }

    override fun setAlpha(alpha: Int) {
        disc.alpha = alpha
        words.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/**
 * The profile's disc in Home's pill (HomeActivity): reached with Up from the dock, as the update's button is at the
 * other corner, and OK on it opens Settings' Profile page. With the focus it grows by Profile.FOCUS_GROW with a white
 * rim, on tvOS's focus timing (AppleTv.FOCUS_*). It's drawn with room round it for that: the view is the grown size,
 * the disc at rest Profile.DISC in its middle.
 */
class ProfileFaceView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val dp = resources.displayMetrics.density
    val face = ProfileFaceDrawable(Profile.EMOJIS.first(), Profile.COLOURS.first().argb)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = RIM * dp
        color = 0xFFFFFFFF.toInt()
    }
    private val place = Rect()
    private var lit = 0f
    private var lighting: ValueAnimator? = null

    init {
        isFocusable = true
        isClickable = true
    }

    /** Shows `emoji` on `colour`. */
    fun show(emoji: String, colour: Int) {
        face.emoji = emoji
        face.colour = colour
        invalidate()
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        val target = if (gainFocus) 1f else 0f
        lighting?.cancel()
        lighting = ValueAnimator.ofFloat(lit, target).apply {
            duration = if (gainFocus) AppleTv.FOCUS_IN_MS else AppleTv.FOCUS_OUT_MS
            interpolator = AppleTv.FOCUS_CURVE
            addUpdateListener {
                lit = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val size = Profile.DISC * dp * (1f + (Profile.FOCUS_GROW - 1f) * lit)
        val cx = width / 2f
        val cy = height / 2f
        place.set((cx - size / 2f).toInt(), (cy - size / 2f).toInt(), (cx + size / 2f).toInt(), (cy + size / 2f).toInt())
        face.bounds = place
        face.draw(canvas)
        if (lit > 0f) {
            rim.alpha = (255 * lit).toInt()
            canvas.drawCircle(cx, cy, size / 2f - rim.strokeWidth / 2f, rim)
        }
    }

    private companion object {
        /** The focused disc's white rim. */
        const val RIM = 2f
    }
}
