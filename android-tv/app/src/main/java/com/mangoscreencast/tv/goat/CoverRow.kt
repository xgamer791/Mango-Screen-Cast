package com.mangoscreencast.tv.goat

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.TileWall
import kotlin.math.roundToInt

/**
 * The GOAT page's row of games: each game's cover, 3:4 as a game case. As along the PS5 home's
 * rows (and the Games page's), the selected cover stays at the left margin and the row slides
 * past it, ringed and a touch larger. Sizes are dp on the 960 x 540 dp page.
 */
class CoverRow @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {
    private val dp = resources.displayMetrics.density
    private val cardW = CARD_W_DP * dp
    private val cardH = CARD_H_DP * dp
    private val gap = GAP_DP * dp
    private val margin = MARGIN_DP * dp

    private val cards = mutableListOf<FrameLayout>()

    var selected = 0
        private set
    private var offset = 0f
    private var glide: ValueAnimator? = null

    init {
        clipChildren = false
    }

    fun show(count: Int, select: Int = 0) {
        glide?.cancel()
        cards.forEach { removeView(it) }
        cards.clear()
        repeat(count) {
            val card = FrameLayout(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = RADIUS_DP * dp
                    setColor(EMPTY)
                }
                foreground = context.getDrawable(R.drawable.games_card_ring)
                clipToOutline = true
                addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP },
                    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
            cards += card
            addView(card)
        }
        selected = select.coerceIn(0, (count - 1).coerceAtLeast(0))
        offset = target(selected)
        mark()
        requestLayout()
    }

    fun picture(index: Int, bitmap: Bitmap?) {
        (cards.getOrNull(index)?.getChildAt(0) as? ImageView)?.setImageBitmap(bitmap)
    }

    /** Moves the selection by `by` covers, if there's one there; true if it moved. */
    fun move(by: Int): Boolean {
        val to = selected + by
        if (to !in cards.indices) return false
        selected = to
        mark()
        glide?.cancel()
        glide = ValueAnimator.ofFloat(offset, target(to)).apply {
            duration = TileWall.GLIDE_MS
            interpolator = TileWall.GLIDE
            addUpdateListener { offset = it.animatedValue as Float; place() }
            start()
        }
        return true
    }

    private fun mark() {
        cards.forEachIndexed { i, card ->
            val on = i == selected
            card.isActivated = on
            card.animate().scaleX(if (on) FOCUS_SCALE else 1f).scaleY(if (on) FOCUS_SCALE else 1f)
                .alpha(if (on) 1f else REST_ALPHA)
                .setDuration(TileWall.GLIDE_MS).setInterpolator(TileWall.GLIDE).start()
        }
    }

    private fun target(index: Int) = index * (cardW + gap)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.makeMeasureSpec(cardW.roundToInt(), MeasureSpec.EXACTLY)
        val h = MeasureSpec.makeMeasureSpec(cardH.roundToInt(), MeasureSpec.EXACTLY)
        cards.forEach { it.measure(w, h) }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (cardH * FOCUS_SCALE).roundToInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val top = ((cardH * FOCUS_SCALE - cardH) / 2f).roundToInt()
        cards.forEach {
            it.layout(0, top, it.measuredWidth, top + it.measuredHeight)
            // Grows from its left edge's middle, so it stays at the margin.
            it.pivotX = 0f
            it.pivotY = it.measuredHeight / 2f
        }
        place()
    }

    private fun place() {
        cards.forEachIndexed { i, card -> card.translationX = margin + i * (cardW + gap) - offset }
    }

    companion object {
        /** A cover, 3:4, and the space between covers: room for the selected one to grow into. */
        const val CARD_W_DP = 102f
        const val CARD_H_DP = 136f
        const val GAP_DP = 20f
        const val RADIUS_DP = 8f
        const val MARGIN_DP = 64f

        /** The selected cover, this much larger; the others a little dimmer. */
        const val FOCUS_SCALE = 1.12f
        const val REST_ALPHA = 0.78f

        /** A cover before its picture is in. */
        const val EMPTY = 0xFF1A1A1E.toInt()
    }
}
