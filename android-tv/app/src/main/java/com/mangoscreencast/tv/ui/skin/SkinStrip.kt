package com.mangoscreencast.tv.ui.skin

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.AppleTv
import com.mangoscreencast.tv.ui.GlassInk
import kotlin.math.roundToInt

/**
 * One thing of a strip: a square tile of lighter glass, 72 dp, with its glyph (SkinGlyphs) in the middle;
 * under it its name, on two lines if it needs them; and under that what it's set to. With the focus the
 * tile is tvOS's focus material, white with a dark glyph, a little bigger and on a shadow, and the name
 * semibold; nothing else moves.
 */
internal class SkinTileView(context: Context) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private val semibold = ResourcesCompat.getFont(context, R.font.inter_display_semibold)
    private val medium = ResourcesCompat.getFont(context, R.font.inter_display_medium)
    private val platter = SkinPlatter(dp, TILE_RADIUS * dp)
    private val evaluator = ArgbEvaluator()
    private val glyph = ImageView(context)
    private val tile = FrameLayout(context)
    private val name = words(NAME_SP, 2)
    private val value = words(VALUE_SP, 1)
    private var lighting: ValueAnimator? = null
    private var faded = false

    /** How lit it is: 0 at rest, 1 with the focus. */
    var lit = 0f
        private set

    /** Whether it has the focus, as the TV's own tile has. */
    var focusedTile = false
        private set

    /** The glyph on its tile (a drawable). */
    var shownGlyph = 0
        private set

    /** What it says: its name, and under it what it's set to. */
    val shownName: CharSequence get() = name.text
    val shownValue: CharSequence get() = value.text

    /** Its square tile. */
    val square: View get() = tile

    /** The glass's ink it's written in. */
    var ink = GlassInk.WHITE
        set(value) {
            if (field === value) return
            field = value
            paint()
        }

    init {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        // The tile grows and casts its shadow beyond itself.
        clipChildren = false
        clipToPadding = false
        tile.background = platter
        tile.outlineProvider = null
        tile.addView(glyph, FrameLayout.LayoutParams((GLYPH * dp).roundToInt(), (GLYPH * dp).roundToInt(), Gravity.CENTER))
        addView(tile, LinearLayout.LayoutParams((TILE * dp).roundToInt(), (TILE * dp).roundToInt()))
        addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (NAME_UNDER * dp).roundToInt()
        })
        addView(value, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (VALUE_LINE * dp).roundToInt()))
        if (Build.VERSION.SDK_INT >= 28) name.lineHeight = (NAME_LINE * dp).roundToInt()
        paint()
    }

    private fun words(size: Float, lines: Int) = TextView(context).apply {
        typeface = medium
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        includeFontPadding = false
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_HORIZONTAL
    }

    /** Makes it `row`. With `glide` the focus comes or goes on tvOS's timing; without, it's drawn as it is at once. */
    fun bind(row: SkinItem.Row, glide: Boolean) {
        name.text = row.name
        // A line is kept for what it's set to even when there's nothing, so the tiles' names line up.
        value.text = when {
            row.kind == SkinItem.Kind.SWITCH -> context.getString(if (row.on) R.string.on else R.string.off)
            row.value.isNotEmpty() -> row.value
            else -> row.second
        }
        shownGlyph = SkinGlyphs.of(row.name)
        glyph.setImageResource(shownGlyph)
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

    /** Draws it as lit as it is, in its ink. */
    private fun paint() {
        val f = lit
        val dim = if (faded) SkinRowView.FADED else 1f
        platter.color = evaluator.evaluate(f, ink.platter, GlassInk.FOCUSED) as Int
        platter.shadow = f
        val scale = 1f + (FOCUS_SCALE - 1f) * f
        tile.scaleX = scale
        tile.scaleY = scale
        // The glyph turns over quickly, about the tile's half way, as a row's words do.
        val turned = ((f - SkinRowView.TURN_FROM) / SkinRowView.TURN_OVER).coerceIn(0f, 1f)
        glyph.imageTintList = ColorStateList.valueOf(faint(evaluator.evaluate(turned, ink.content, GlassInk.ON_FOCUSED) as Int, dim))
        name.setTextColor(faint(ink.content, dim))
        name.typeface = if (f < 0.5f) medium else semibold
        value.setTextColor(faint(ink.secondary, dim))
        ink.shade(name)
        ink.shade(value)
        tile.translationZ = f
    }

    private fun faint(colour: Int, by: Float) = (colour and 0x00FFFFFF) or (((colour ushr 24) * by).roundToInt() shl 24)

    override fun onDetachedFromWindow() {
        lighting?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        /**
         * The square tile: 72 dp, its corners those of Home's app icons for its width (AppleTv.ICON_RADIUS_PER_WIDTH,
         * about 8.6 dp), its glyph 30 dp; 1.08 times as big with the focus.
         */
        const val TILE = 72f
        const val TILE_RADIUS = AppleTv.ICON_RADIUS_PER_WIDTH * TILE
        const val GLYPH = 30f
        const val FOCUS_SCALE = 1.08f

        /** The name: 11 sp, 7 dp under the tile, its lines 13.5 dp; what it's set to: 10 sp, on a line of 12.5 dp. */
        const val NAME_SP = 11f
        const val NAME_UNDER = 7f
        const val NAME_LINE = 13.5f
        const val VALUE_SP = 10f
        const val VALUE_LINE = 12.5f

        /** A cell: the tile, its name on two lines, and what it's set to. */
        const val TALL = TILE + NAME_UNDER + 2 * NAME_LINE + VALUE_LINE
    }
}

/**
 * A menu whose things sit side by side, as Hisense's quick menu's do along the foot of the screen: a cell
 * each (SkinTileView), 84 dp wide and 10 dp apart, in the TV's order from left to right, so that Left and
 * Right on the remote move the way they look. With more cells than its width holds, they're scrolled along
 * so the one with the focus is whole. Given the menu again as it changes ([show]) it touches only the cells
 * that changed, as a list does (SkinList).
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

    /** How far along the cells are scrolled, in px. */
    var scrolled = 0f
        private set

    /** The glass's ink its cells are written in. */
    var ink = GlassInk.WHITE
        set(value) {
            if (field === value) return
            field = value
            for (entry in entries) entry.view.ink = value
        }

    /** Its cells' views, from left to right. */
    val tiles: List<SkinTileView> get() = entries.map { it.view }

    init {
        // A tile with the focus is drawn beyond its own edges.
        clipChildren = false
    }

    /** How wide `count` cells are, in px. */
    fun across(count: Int): Int = if (count <= 0) 0 else count * (CELL * dp).roundToInt() + (count - 1) * (GAP * dp).roundToInt()

    /** Shows `rows` as its cells. Only the cells that changed are drawn again; with `glide`, as they change. */
    fun show(rows: List<SkinItem.Row>, glide: Boolean) {
        val moving = glide && isLaidOut && entries.isNotEmpty()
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
        // Its width is known once it's been laid out: then the cell with the focus is brought into view at once.
        if (isLaidOut) glideTo(scrollFor(), moving)
    }

    private fun pitch() = (CELL * dp).roundToInt() + (GAP * dp).roundToInt()

    /** How far to scroll so the cell with the focus is whole. */
    private fun scrollFor(): Float {
        val at = entries.indexOfFirst { it.item?.focused == true }
        val most = (across(entries.size) - width).coerceAtLeast(0).toFloat()
        if (at < 0 || width <= 0) return aim.coerceIn(0f, most)
        val left = (at * pitch()).toFloat()
        val right = left + CELL * dp
        var scroll = aim
        if (right > scroll + width) scroll = right - width
        if (left < scroll) scroll = left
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
        val wide = (CELL * dp).roundToInt()
        val tall = (SkinTileView.TALL * dp).roundToInt()
        entries.forEachIndexed { at, entry ->
            entry.view.measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY))
            val left = at * pitch()
            entry.view.layout(left, 0, left + wide, tall)
        }
        glideTo(scrollFor(), glides)
        move()
    }

    override fun onDetachedFromWindow() {
        motion?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        /** A cell is 84 dp wide, 10 dp from the next. */
        const val CELL = 84f
        const val GAP = 10f
    }
}
