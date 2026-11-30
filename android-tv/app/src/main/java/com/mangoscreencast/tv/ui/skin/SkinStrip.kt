package com.mangoscreencast.tv.ui.skin

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.mangoscreencast.tv.ui.AppleTv
import com.mangoscreencast.tv.ui.AppleTvCard
import com.mangoscreencast.tv.ui.CardShadow
import com.mangoscreencast.tv.ui.ContinuousRectDrawable
import kotlin.math.roundToInt

/**
 * One thing of a strip, drawn as an app's icon on Home's dock is: a square tile as tall as the dock's icons,
 * with their corners, coloured by its glyph (SkinGlyphs) top to bottom with a hairline round its edge, and
 * its glyph in white in the middle. With the focus it grows, its edge brightens and it lifts off the dock on
 * its shadow, as a dock icon does (AppleTvCard); nothing else about it changes.
 */
internal class SkinTileView(context: Context) : AppleTvCard(context) {
    private val dp = resources.displayMetrics.density
    private val fill = ContinuousRectDrawable(radius = AppleTv.ICON_RADIUS_PER_WIDTH * TILE * dp).apply {
        rimWidth = 1f
        rimColor = HAIRLINE
    }
    private val glyph = ImageView(context)

    /** The row it shows. */
    var row: SkinItem.Row? = null
        private set

    /** The glyph on it (a drawable), and its colours, top and bottom. */
    var shownGlyph = 0
        private set
    val shownColours: Pair<Int, Int>? get() = fill.gradient?.let { it[0] to it[1] }

    init {
        // It's a picture of the TV's own tile: nothing here takes the focus or is read out.
        isFocusable = false
        isClickable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        radius = AppleTv.ICON_RADIUS_PER_WIDTH * TILE * dp
        focusScaleX = AppleTv.ICON_FOCUSED_H / AppleTv.ICON_H
        focusScaleY = AppleTv.ICON_FOCUSED_H / AppleTv.ICON_H
        background = fill
        glyph.imageTintList = ColorStateList.valueOf(WHITE)
        addView(glyph, FrameLayout.LayoutParams((GLYPH * dp).roundToInt(), (GLYPH * dp).roundToInt(), Gravity.CENTER))
    }

    /** Makes it `row`: its glyph and colours, and lit if it has the focus. */
    fun bind(row: SkinItem.Row) {
        this.row = row
        val drawn = SkinGlyphs.of(row.name)
        if (drawn != shownGlyph) {
            shownGlyph = drawn
            glyph.setImageResource(drawn)
            val (top, bottom) = SkinGlyphs.colours(drawn)
            fill.gradient = intArrayOf(top, bottom)
        }
        alpha = if (row.enabled) 1f else SkinRowView.FADED
        lit = row.focused
    }

    companion object {
        /** A tile is as tall as Home's app icons, and square; its glyph 33 dp. */
        const val TILE = AppleTv.ICON_H
        const val GLYPH = 33f

        /** The hairline round a tile: white at 10%; its glyph white. */
        const val HAIRLINE = 0x1AFFFFFF
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}

/**
 * A menu whose things sit side by side, as Hisense's quick menu's do: a tile each (SkinTileView), in the TV's
 * order from left to right, so that Left and Right on the remote move the way they look, spread across the
 * room it's given (the inside of Home's dock) 24 to 48 dp apart and centred in it. With more than fit, they're
 * scrolled along so the one with the focus is whole, and cut off at its sides. A lit tile's shadow is drawn
 * under the tiles, as Home's dock draws its icons' (CardShadow). Given the menu again as it changes ([show]) it
 * touches only the tiles that changed.
 */
internal class SkinStrip(context: Context) : ViewGroup(context) {
    private val dp = resources.displayMetrics.density

    private class Entry(val key: String, val view: SkinTileView)

    private var entries = ArrayList<Entry>()
    private var motion: ValueAnimator? = null
    private var aim = 0f
    private var glides = false

    /** How far along the tiles are scrolled, in px. */
    var scrolled = 0f
        private set

    /** Its tiles' views, from left to right. */
    val tiles: List<SkinTileView> get() = entries.map { it.view }

    /** The tile with the focus, if one has it. */
    val focused: SkinTileView? get() = entries.firstOrNull { it.view.row?.focused == true }?.view

    /** Told when the tiles have moved along: the focused tile's name follows it. */
    var moved: () -> Unit = {}

    init {
        // A lit tile grows, and its shadow falls, beyond the strip's top and foot; only its sides cut tiles off.
        clipChildren = false
        setWillNotDraw(false)
    }

    /** Shows `rows` as its tiles. Only the tiles that changed are touched; with `glide`, it scrolls there gliding. */
    fun show(rows: List<SkinItem.Row>, glide: Boolean) {
        val before = HashMap<String, Entry>()
        for (entry in entries) before[entry.key] = entry
        val next = ArrayList<Entry>()
        val seen = HashMap<String, Int>()
        var changed = false
        for (row in rows) {
            // Two things of one name are told apart by which of them comes first.
            val count = seen[row.name] ?: 0
            seen[row.name] = count + 1
            val key = row.name + "#" + count
            var entry = before.remove(key)
            if (entry == null) {
                entry = Entry(key, SkinTileView(context))
                addView(entry.view)
                changed = true
            }
            if (entry.view.row != row) {
                entry.view.bind(row)
                changed = true
            }
            next += entry
        }
        for (gone in before.values) {
            removeView(gone.view)
            changed = true
        }
        if (!changed && next.size == entries.size && next.indices.all { next[it] === entries[it] }) return
        val reordered = next.size != entries.size || next.indices.any { next[it] !== entries[it] }
        entries = next
        glides = glide && isLaidOut
        if (reordered) requestLayout()
        if (isLaidOut) glideTo(scrollFor(), glides)
    }

    private fun tile() = (SkinTileView.TILE * dp).roundToInt()

    /** The room between two tiles: spread across the strip, never less than 24 dp nor more than 48. */
    private fun gap(): Float {
        val n = entries.size
        if (n < 2) return 0f
        return ((width - n * tile()).toFloat() / (n - 1)).coerceIn(GAP_LEAST * dp, GAP_MOST * dp)
    }

    /** How wide the row of tiles is. */
    private fun row(): Float = if (entries.isEmpty()) 0f else entries.size * tile() + (entries.size - 1) * gap()

    /** Where the row starts: centred when it fits, at the strip's start when it scrolls. */
    private fun start(): Float = ((width - row()) / 2f).coerceAtLeast(0f)

    /** How far to scroll so the tile with the focus is whole, at its focused size. */
    private fun scrollFor(): Float {
        val at = entries.indexOfFirst { it.view.row?.focused == true }
        val most = (row() - width).coerceAtLeast(0f)
        if (at < 0 || width <= 0) return aim.coerceIn(0f, most)
        val left = start() + at * (tile() + gap())
        val right = left + tile()
        val grown = (AppleTv.ICON_FOCUSED_H - AppleTv.ICON_H) / 2f * dp
        var scroll = aim
        if (right + grown > scroll + width) scroll = right + grown - width
        if (left - grown < scroll) scroll = left - grown
        return scroll.coerceIn(0f, most)
    }

    private fun glideTo(to: Float, glide: Boolean) {
        if (to == aim && motion?.isRunning == true) return
        aim = to
        motion?.cancel()
        if (!glide || scrolled == to) {
            scrolled = to
            move()
            return
        }
        motion = ValueAnimator.ofFloat(scrolled, to).apply {
            duration = AppleTv.FOCUS_IN_MS
            interpolator = AppleTv.FOCUS_CURVE
            addUpdateListener {
                scrolled = it.animatedValue as Float
                move()
            }
            start()
        }
    }

    private fun move() {
        for (entry in entries) entry.view.translationX = -scrolled
        invalidate()
        moved()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), getDefaultSize(0, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val size = tile()
        val top = (height - size) / 2
        val step = tile() + gap()
        val from = start()
        entries.forEachIndexed { at, entry ->
            entry.view.measure(MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY))
            val left = (from + at * step).roundToInt()
            entry.view.layout(left, top, left + size, top + size)
        }
        glideTo(scrollFor(), glides)
        move()
    }

    /**
     * The tiles' shadows under them; when it scrolls, all of it cut off at the dock's sides, the dock's padding
     * beyond its own (room for a tile at an end to grow with the focus).
     */
    override fun dispatchDraw(canvas: Canvas) {
        val saved = canvas.save()
        val edge = AppleTv.DOCK_PADDING * dp
        if (row() > width) canvas.clipRect(-edge, -height.toFloat(), width + edge, 2f * height)
        for (entry in entries) CardShadow.draw(canvas, entry.view)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(saved)
    }

    override fun onDetachedFromWindow() {
        motion?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        /** The tiles are 24 to 48 dp apart. */
        const val GAP_LEAST = 24f
        const val GAP_MOST = 48f
    }
}
