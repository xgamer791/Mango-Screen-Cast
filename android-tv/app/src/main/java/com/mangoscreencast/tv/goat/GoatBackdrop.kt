package com.mangoscreencast.tv.goat

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.mangoscreencast.tv.games.HeroView
import com.mangoscreencast.tv.ui.TileWall
import kotlin.math.roundToInt

/**
 * The GOAT page's backdrop: the focused game's hero, the wide key art a store shows behind a
 * game's page, across the full width from the top. Steam's are wider than the screen is (3:1), so
 * below one the same picture carries on blurred and darkened to the bottom, the hero melting into
 * it; the Microsoft Store's are the screen's shape and fill it. A game with no hero gets its
 * cover, blurred. A new picture fades in over the last and settles in from a touch larger.
 */
class GoatBackdrop @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private class Art(val sharp: Bitmap?, val blur: Bitmap)

    private var art: Art? = null
    private var previous: Art? = null
    private var fade = 1f
    private var fader: ValueAnimator? = null
    private var showing: Bitmap? = null

    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dim = Paint().apply { color = Color.argb(DIM, 0, 0, 0) }
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val box = RectF()

    /** Shows `hero` sharp, or failing that `cover` only blurred; nothing if neither. */
    fun show(hero: Bitmap?, cover: Bitmap?) {
        val key = hero ?: cover
        if (key === showing && key != null) return
        showing = key
        fader?.cancel()
        previous = art
        art = when {
            hero != null -> Art(hero, HeroView.blurred(hero))
            cover != null -> Art(null, HeroView.blurred(cover))
            else -> null
        }
        if (previous == null || !isAttachedToWindow) {
            previous = null
            fade = 1f
            invalidate()
            return
        }
        fade = 0f
        fader = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FADE_MS
            interpolator = TileWall.GLIDE
            addUpdateListener {
                fade = it.animatedValue as Float
                if (fade >= 1f) previous = null
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        fader?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        previous?.let { draw(canvas, it, 255, 1f) }
        art?.let { draw(canvas, it, (fade * 255).roundToInt(), 1f + SETTLE * (1f - fade)) }
    }

    private fun draw(canvas: Canvas, art: Art, alpha: Int, zoom: Float) {
        if (alpha <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val layer = canvas.saveLayerAlpha(0f, 0f, w, h, alpha)
        // Behind: the picture blurred across the whole screen, and darkened.
        canvas.drawBitmap(art.blur, null, cover(art.blur), smooth)
        canvas.drawRect(0f, 0f, w, h, dim)
        // In front: the hero across the full width from the top, as tall as its shape makes it
        // (at least the screen's height, for one narrower than the screen), melting into the blur.
        art.sharp?.let { hero ->
            val heroH = maxOf(w * hero.height / hero.width, h * MIN_HEIGHT)
            val heroW = maxOf(w, heroH * hero.width / hero.height)
            val cx = w / 2f
            val cy = heroH / 2f
            box.set(cx - heroW * zoom / 2f, cy - heroH * zoom / 2f, cx + heroW * zoom / 2f, cy + heroH * zoom / 2f)
            val front = canvas.saveLayer(box, null)
            canvas.drawBitmap(hero, null, box, smooth)
            mask.shader = LinearGradient(0f, box.top + box.height() * FADE_FROM, 0f, box.bottom,
                Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawRect(box, mask)
            canvas.restoreToCount(front)
        }
        canvas.restoreToCount(layer)
    }

    /** Where a picture fills the whole view, cropped to its shape. */
    private fun cover(image: Bitmap): RectF {
        val scale = maxOf(width.toFloat() / image.width, height.toFloat() / image.height)
        val w = image.width * scale
        val h = image.height * scale
        return RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
    }

    companion object {
        /** A hero is drawn at least this much of the screen's height, so a 3:1 one reaches past the words. */
        const val MIN_HEIGHT = 0.62f

        /** Where down a hero it starts melting into the blur. */
        const val FADE_FROM = 0.55f

        /** The blur behind, darkened by this much. */
        const val DIM = 140

        /** How long a new picture takes to come in, and how much larger it starts. */
        const val FADE_MS = 420L
        const val SETTLE = 0.03f
    }
}
