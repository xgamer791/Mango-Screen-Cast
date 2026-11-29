package com.mangoscreencast.tv.ui.skin

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.AppleTv
import com.mangoscreencast.tv.ui.GlassInk
import kotlin.math.roundToInt

/**
 * One tile of a strip: its name in it, on two lines if it needs them, and under that what it's set to. A
 * platter of lighter glass at rest; with the focus tvOS's focus material, white with dark words, as a row
 * of a list is (SkinRowView), on the same timing.
 */
internal class SkinTileView(context: Context) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private val semibold = ResourcesCompat.getFont(context, R.font.inter_display_semibold)
    private val medium = ResourcesCompat.getFont(context, R.font.inter_display_medium)
    private val platter = SkinPlatter(dp)
    private val evaluator = ArgbEvaluator()
    private val name = words(AppleTv.CAPTION_1, 2)
    private val value = words(AppleTv.CAPTION_2, 1).apply { typeface = medium }
    private var lighting: ValueAnimator? = null
    private var faded = false

    /** How lit it is: 0 at rest, 1 with the focus. */
    var lit = 0f
        private set

    /** Whether it has the focus, as the TV's own tile has. */
    var focusedTile = false
        private set

    /** What it says: its name, and under it what it's set to. */
    val shownName: CharSequence get() = name.text
    val shownValue: CharSequence get() = if (value.visibility == View.VISIBLE) value.text else ""

    /** The glass's ink it's written in. */
    var ink = GlassInk.WHITE
        set(value) {
            if (field === value) return
            field = value
            paint()
        }

    init {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        val pad = (TILE_INSET * dp).roundToInt()
        setPadding(pad, pad, pad, pad)
        background = platter
        // The platter draws its own shadow.
        outlineProvider = null
        addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(value, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (3 * dp).roundToInt()
        })
        paint()
    }

    private fun words(size: Float, lines: Int) = TextView(context).apply {
        typeface = semibold
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        includeFontPadding = false
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_HORIZONTAL
    }

    /** Makes it `row`. With `glide` the focus comes or goes on tvOS's timing; without, it's drawn as it is at once. */
    fun bind(row: SkinItem.Row, glide: Boolean) {
        name.text = row.name
        val set = when {
            row.kind == SkinItem.Kind.SWITCH -> context.getString(if (row.on) R.string.on else R.string.off)
            row.value.isNotEmpty() -> row.value
            else -> row.second
        }
        value.text = set
        value.visibility = if (set.isEmpty()) View.GONE else View.VISIBLE
        faded = !row.enabled
        focusedTile = row.focused
        val to = if (row.focused) 1f else 0f
        lighting?.cancel()
        if (!glide || lit == to) {
            lit = to
            paint()
            return
        }
        lighting = ValueAnimator.ofFloat(lit, to).apply {
            duration = if (to > lit) AppleTv.FOCUS_IN_MS else AppleTv.FOCUS_OUT_MS
            interpolator = AppleTv.FOCUS_CURVE
            addUpdateListener {
                lit = it.animatedValue as Float
                paint()
            }
            start()
        }
    }

    /** Draws it as lit as it is, in its ink: as a row of a list is drawn. */
    private fun paint() {
        val f = lit
        platter.color = evaluator.evaluate(f, ink.platter, GlassInk.FOCUSED) as Int
        platter.grow = SkinRowView.GROW * dp * f
        platter.shadow = f
        val turned = ((f - SkinRowView.TURN_FROM) / SkinRowView.TURN_OVER).coerceIn(0f, 1f)
        val dim = if (faded) SkinRowView.FADED else 1f
        name.setTextColor(faint(evaluator.evaluate(turned, ink.content, GlassInk.ON_FOCUSED) as Int, dim))
        value.setTextColor(faint(evaluator.evaluate(turned, ink.secondary, GlassInk.ON_FOCUSED_SECONDARY) as Int, dim))
        for (text in listOf(name, value)) ink.shade(text, turned)
        translationZ = f
    }

    private fun faint(colour: Int, by: Float) = (colour and 0x00FFFFFF) or (((colour ushr 24) * by).roundToInt() shl 24)

    override fun onDetachedFromWindow() {
        lighting?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        /** A tile's words are 6 dp in from its edges. */
        const val TILE_INSET = 6f
    }
}

/**
 * A menu whose things sit side by side, as Hisense's quick menu's tiles do along the foot of the screen:
 * a tile each, in the TV's order from left to right, eight across the screen, so that Left and Right on
 * the remote move the way they look. When there are more than fit, the strip is scrolled so the tile with
 * the focus is in view. Given the menu again as it changes ([show]) it touches only the tiles that changed,
 * as a list does (SkinList).
 */
internal class SkinStrip(context: Context) : ViewGroup(context) {
    private val dp = resources.displayMetrics.density

    private class Entry(val key: String, val view: SkinTileView) {
        var item: SkinItem.Row? = null
    }

    private var entries = ArrayList<Entry>()
    private var motion: ValueAnimator? = null
    private var aim = 0f
    private var glides = false

    /** How far along the strip is scrolled, in px. */
    var scrolled = 0f
        private set

    /** The glass's ink its tiles are written in. */
    var ink = GlassInk.WHITE
        set(value) {
            if (field === value) return
            field = value
            for (entry in entries) entry.view.ink = value
        }

    /** Its tiles' views, from left to right. */
    val tiles: List<SkinTileView> get() = entries.map { it.view }

    init {
        // Tiles draw their platters and shadows beyond their own edges.
        clipChildren = false
    }

    /** Shows `rows` as its tiles. Only the tiles that changed are drawn again; with `glide`, as they change. */
    fun show(rows: List<SkinItem.Row>, glide: Boolean) {
        val moving = glide && isLaidOut && entries.isNotEmpty()
        val before = HashMap<String, Entry>()
        for (entry in entries) before[entry.key] = entry
        val next = ArrayList<Entry>()
        val seen = HashMap<String, Int>()
        var changed = false
        for (row in rows) {
            // Two tiles of one name are told apart by which of them comes first.
            val count = seen[row.name] ?: 0
            seen[row.name] = count + 1
            val key = row.name + "#" + count
            var entry = before.remove(key)
            if (entry == null) {
                entry = Entry(key, SkinTileView(context).also { it.ink = ink })
                addView(entry.view)
                changed = true
            }
            if (entry.item != row) {
                entry.view.bind(row, moving && entry.item != null)
                entry.item = row
                changed = true
            }
            next += entry
        }
        for (gone in before.values) {
            removeView(gone.view)
            changed = true
        }
        if (!changed && next.size == entries.size && next.indices.all { next[it] === entries[it] }) return
        entries = next
        glides = moving
        requestLayout()
        // Its width is known once it's been laid out: then the tile with the focus is brought into view at once.
        if (isLaidOut) glideTo(scrollFor(), moving)
    }

    /** A tile's width: eight of them across the strip, and never so narrow that a word won't fit. */
    private fun tileWidth(): Int {
        val room = width - 2 * (SIDE * dp).roundToInt() - (ACROSS - 1) * (GAP * dp).roundToInt()
        return maxOf(room / ACROSS, (MIN_TILE * dp).roundToInt())
    }

    private fun pitch() = tileWidth() + (GAP * dp).roundToInt()

    /** How far to scroll so the tile with the focus is in view, with the next one showing where there is one. */
    private fun scrollFor(): Float {
        val at = entries.indexOfFirst { it.item?.focused == true }
        val content = 2 * (SIDE * dp).roundToInt() + entries.size * pitch() - (GAP * dp).roundToInt()
        val most = (content - width).coerceAtLeast(0).toFloat()
        if (at < 0 || width <= 0) return aim.coerceIn(0f, most)
        val left = (SIDE * dp) + at * pitch()
        val right = left + tileWidth()
        var scroll = aim
        if (right + pitch() / 2 > scroll + width) scroll = right + pitch() / 2 - width
        if (left - pitch() / 2 < scroll) scroll = left - pitch() / 2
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
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), getDefaultSize(0, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val wide = tileWidth()
        val tall = (height - 2 * (EDGE * dp).roundToInt()).coerceAtLeast(0)
        val top = (EDGE * dp).roundToInt()
        entries.forEachIndexed { at, entry ->
            entry.view.measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY))
            val left = (SIDE * dp).roundToInt() + at * pitch()
            entry.view.layout(left, top, left + wide, top + tall)
        }
        glideTo(scrollFor(), glides)
        move()
    }

    override fun onDetachedFromWindow() {
        motion?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        /** Eight tiles across the strip, 6 dp apart, 12 dp in from its ends and 8 dp from its top and foot. */
        const val ACROSS = 8
        const val GAP = 6f
        const val SIDE = 12f
        const val EDGE = 8f

        /** A tile is never narrower than this, however narrow the strip. */
        const val MIN_TILE = 84f
    }
}
