package com.mangoscreencast.tv.ui.skin

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.AppleTv
import com.mangoscreencast.tv.ui.ContinuousCorners
import com.mangoscreencast.tv.ui.GlassInk
import kotlin.math.roundToInt

/**
 * The sizes of a list of rows, in dp and sp: Settings' own on a whole page of glass (tvOS's Settings list,
 * as SettingsActivity lays it out), and smaller in a panel the width of the gear's.
 */
internal class SkinStyle(
    /** A row's words, and its second line. */
    val text: Float,
    val second: Float,
    /** A row's height with one line and with two, the gap under it, and how far in from its ends its words are. */
    val row: Float,
    val rowTwo: Float,
    val gap: Float,
    val inset: Float,
    /** A header's words, and its room over a list's first rows and between one lot of rows and the next. */
    val header: Float,
    val headerFirst: Float,
    val headerNext: Float,
    /** A note's words. */
    val note: Float,
    /** Room at each side of the rows, and over the first and under the last, for the focused row's platter and shadow. */
    val side: Float,
    val top: Float,
    val bottom: Float,
    /** How far the rows fade out at the list's top and bottom as they scroll. */
    val fade: Float,
) {
    companion object {
        /** Settings' list: 33 dp capsules 6 dp apart, 18 sp, under 14.5 sp headers. */
        val PAGE = SkinStyle(
            text = 18f, second = 12.5f, row = 33f, rowTwo = 50f, gap = 6f, inset = 15f,
            header = AppleTv.BODY, headerFirst = 38f, headerNext = 39.5f, note = AppleTv.CAPTION_2,
            side = 24f, top = 11f, bottom = 48f, fade = 24f,
        )

        /** A panel's list: capsules too, their words the size of the gear panel's Sleep timer rows'. */
        val PANEL = SkinStyle(
            text = 14f, second = 11f, row = 36f, rowTwo = 48f, gap = 6f, inset = 14f,
            header = AppleTv.CAPTION_2, headerFirst = 24f, headerNext = 30f, note = 11f,
            side = 12f, top = 8f, bottom = 16f, fade = 16f,
        )
    }
}

/**
 * A row's platter, as Settings' rows have (SettingsActivity's Platter): a capsule of lighter glass at rest;
 * with the focus tvOS's focus material, out [grow] px beyond its row on every side, on a shadow ([shadow],
 * 0 to 1) that it draws itself.
 */
internal class SkinPlatter(private val density: Float, private val corners: Float? = null) : Drawable() {
    var color = 0
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }
    var grow = 0f
        set(value) {
            if (field == value) return
            field = value
            reshape()
            invalidateSelf()
        }
    var shadow = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()

    override fun onBoundsChange(bounds: Rect) = reshape()

    private fun reshape() {
        val b = bounds
        // A one-line row is a capsule; a taller one keeps tvOS's 33 pt corners. A strip's square tile has its own.
        val radius = corners ?: minOf(AppleTv.CELL_RADIUS * density, b.height() / 2f)
        ContinuousCorners.path(shape, b.left - grow, b.top - grow, b.right + grow, b.bottom + grow, radius + grow)
    }

    override fun draw(canvas: Canvas) {
        val dark = (SHADOW_ALPHA * shadow.coerceIn(0f, 1f)).roundToInt()
        if (dark > 0) {
            // Round the platter and never under it: it isn't solid until it has all the focus.
            val saved = canvas.save()
            if (Build.VERSION.SDK_INT >= 26) {
                canvas.clipOutPath(shape)
            } else {
                @Suppress("DEPRECATION")
                canvas.clipPath(shape, Region.Op.DIFFERENCE)
            }
            shadowPaint.color = 0xFF000000.toInt()
            shadowPaint.setShadowLayer(SHADOW_BLUR_DP * density, 0f, SHADOW_DOWN_DP * density, dark shl 24)
            canvas.drawPath(shape, shadowPaint)
            canvas.restoreToCount(saved)
        }
        fill.color = color
        canvas.drawPath(shape, fill)
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        /** The focused row's shadow, as Settings': black at 30%, 12 dp soft, 6 dp down. */
        const val SHADOW_ALPHA = 77
        const val SHADOW_BLUR_DP = 12f
        const val SHADOW_DOWN_DP = 6f
    }
}

/** A slider's track: a thin capsule, filled as far along as the slider is ([fraction], 0 to 1). */
internal class SkinTrack(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = RectF()
    private var moving: ValueAnimator? = null

    /** How far along it's drawn, which follows what it's set to. */
    var fraction = 0f
        private set

    /** The track's colour and its filled part's. */
    var trackColor = 0
        set(value) {
            field = value
            invalidate()
        }
    var fillColor = 0
        set(value) {
            field = value
            invalidate()
        }

    /** Sets how far along it is: at once, or gliding there as the TV's own slider moves. */
    fun moveTo(to: Float, glide: Boolean) {
        val target = to.coerceIn(0f, 1f)
        moving?.cancel()
        if (!glide || !isLaidOut) {
            fraction = target
            invalidate()
            return
        }
        moving = ValueAnimator.ofFloat(fraction, target).apply {
            duration = GLIDE_MS
            interpolator = AppleTv.FOCUS_CURVE
            addUpdateListener {
                fraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val thick = THICK_DP * density
        val top = (height - thick) / 2f
        line.set(0f, top, width.toFloat(), top + thick)
        paint.color = trackColor
        canvas.drawRoundRect(line, thick / 2f, thick / 2f, paint)
        val filled = width * fraction
        if (filled <= 0f) return
        line.set(0f, top, filled.coerceAtLeast(thick), top + thick)
        paint.color = fillColor
        canvas.drawRoundRect(line, thick / 2f, thick / 2f, paint)
    }

    override fun onDetachedFromWindow() {
        moving?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        /** The track is 4 dp thick, and takes 160 ms to follow the TV's slider. */
        const val THICK_DP = 4f
        const val GLIDE_MS = 160L
    }
}

/**
 * One row of a menu, drawn as Settings draws its own (SettingsActivity.rowView): its name, under it a second
 * line if it has one that won't fit beside it, then a slider's track, its value, and at its end the glyph
 * for what OK does, the same size and place on every row (Lucide's arrow-up-right if it opens something,
 * arrow-left-right if Left and Right change it, a check if it's the one chosen). It's lit as the TV's own
 * row gets the focus ([bind]), on tvOS's timing: the platter turns white, grows and casts its shadow, and
 * the words turn dark.
 */
internal class SkinRowView(context: Context, private val style: SkinStyle) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private val semibold = ResourcesCompat.getFont(context, R.font.inter_display_semibold)
    private val medium = ResourcesCompat.getFont(context, R.font.inter_display_medium)
    private val platter = SkinPlatter(dp)
    private val evaluator = ArgbEvaluator()
    private val name = words(style.text)
    private val second = words(style.second).apply { typeface = medium }
    private val value = words(style.text).apply { typeface = medium }
    private val track = SkinTrack(context)
    private val end = ImageView(context)
    private val names = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var lighting: ValueAnimator? = null
    private var faded = false

    /** How lit it is: 0 at rest, 1 with the focus. */
    var lit = 0f
        private set

    /** Whether it has the focus, as the TV's own row has. */
    var focusedRow = false
        private set

    /** Whether it takes two lines, and so is taller. */
    var twoLine = false
        private set

    /** The glyph at its end (a drawable), or 0 for none. */
    var endGlyph = 0
        private set

    /** What it says for its name, its value and under its name. */
    val shownName: CharSequence get() = name.text
    val shownValue: CharSequence get() = if (value.visibility == View.VISIBLE) value.text else ""
    val shownSecond: CharSequence get() = if (second.visibility == View.VISIBLE) second.text else ""

    /** Whether it shows a slider's track, and how far along that's set. */
    val showsTrack get() = track.visibility == View.VISIBLE
    val trackFraction get() = track.fraction

    /** The glass's ink it's written in. */
    var ink = GlassInk.WHITE
        set(value) {
            if (field === value) return
            field = value
            paint()
        }

    init {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding((style.inset * dp).roundToInt(), 0, (style.inset * dp).roundToInt(), 0)
        background = platter
        // The platter draws its own shadow.
        outlineProvider = null
        names.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        names.addView(second, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (2 * dp).roundToInt()
        })
        addView(names, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(track, LinearLayout.LayoutParams(0, (12 * dp).roundToInt(), 1f).apply { marginStart = (12 * dp).roundToInt() })
        addView(value, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = (12 * dp).roundToInt()
        })
        addView(end, LinearLayout.LayoutParams((END_GLYPH * dp).roundToInt(), (END_GLYPH * dp).roundToInt()).apply {
            marginStart = (10 * dp).roundToInt()
            marginEnd = (END_GLYPH_OUT * dp).roundToInt()
        })
        paint()
    }

    private fun words(size: Float) = TextView(context).apply {
        typeface = semibold
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    /**
     * Makes it `row`, in a list whose rows are `across` px wide and have their second lines under their names
     * (`stacked`) or beside them. With `glide` what changed moves there (the focus coming or going, a slider's
     * track); without, it's drawn as it is at once.
     */
    fun bind(row: SkinItem.Row, across: Int, stacked: Boolean, glide: Boolean) {
        name.text = row.name
        endGlyph = glyphFor(row)
        val sliding = row.kind == SkinItem.Kind.SLIDER && row.fraction != null
        // A switch says On or Off where a value goes.
        var beside = if (row.kind == SkinItem.Kind.SWITCH) context.getString(if (row.on) R.string.on else R.string.off) else row.value
        var under = row.second
        // A second line goes beside the name, as a value does, and the row stays a capsule: unless the list's
        // rows have theirs under their names, which they all do if one of them has to.
        if (beside.isEmpty() && !sliding && !stacked) {
            beside = under
            under = ""
        }
        twoLine = under.isNotEmpty()
        second.text = under
        second.visibility = if (twoLine) View.VISIBLE else View.GONE
        value.text = beside
        value.visibility = if (beside.isEmpty()) View.GONE else View.VISIBLE
        end.visibility = if (endGlyph == 0) View.GONE else View.VISIBLE
        if (endGlyph != 0) end.setImageResource(endGlyph)
        // A slider's name takes the room it needs, up to half the row, and its track the rest.
        track.visibility = if (sliding) View.VISIBLE else View.GONE
        (names.layoutParams as LinearLayout.LayoutParams).apply {
            width = if (sliding) ViewGroup.LayoutParams.WRAP_CONTENT else 0
            weight = if (sliding) 0f else 1f
        }
        name.maxWidth = if (sliding) across / 2 else Int.MAX_VALUE
        names.requestLayout()
        if (sliding) track.moveTo(row.fraction ?: 0f, glide)
        faded = !row.enabled
        focusedRow = row.focused
        light(if (row.focused) 1f else 0f, glide)
    }

    private fun light(to: Float, glide: Boolean) {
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
        platter.color = evaluator.evaluate(f, ink.platter, GlassInk.FOCUSED) as Int
        platter.grow = GROW * dp * f
        platter.shadow = f
        // The words turn over quickly, about the platter's half way, as Settings' do.
        val turned = ((f - TURN_FROM) / TURN_OVER).coerceIn(0f, 1f)
        val dim = if (faded) FADED else 1f
        val first = faint(evaluator.evaluate(turned, ink.content, GlassInk.ON_FOCUSED) as Int, dim)
        val other = faint(evaluator.evaluate(turned, ink.secondary, GlassInk.ON_FOCUSED_SECONDARY) as Int, dim)
        name.setTextColor(first)
        // Semibold on the glass, where a word needs its weight; tvOS's medium on the white.
        name.typeface = if (turned < 0.5f) semibold else medium
        value.setTextColor(other)
        second.setTextColor(other)
        end.imageTintList = ColorStateList.valueOf(other)
        track.fillColor = first
        track.trackColor = faint(first, TRACK)
        for (text in listOf(name, value, second)) ink.shade(text, turned)
        // In front of the rows round it, so its shadow falls on them.
        translationZ = f
    }

    private fun faint(colour: Int, by: Float) = (colour and 0x00FFFFFF) or (((colour ushr 24) * by).roundToInt() shl 24)

    override fun onDetachedFromWindow() {
        lighting?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        /** The glyph at a row's end, as Settings': 22 dp, its box 5 dp out into the row's inset. */
        const val END_GLYPH = 22f
        const val END_GLYPH_OUT = -5f

        /** The focused row's platter comes out 4.5 pt beyond the row on every side. */
        const val GROW = 2.25f

        /** A row's words turn from the glass's ink to the focus's between 35% and 65% of its platter's way. */
        const val TURN_FROM = 0.35f
        const val TURN_OVER = 0.3f

        /** A row that's turned off in the TV's menu is written at 40%; a slider's track is its fill at 28%. */
        const val FADED = 0.4f
        const val TRACK = 0.28f

        /** A second line longer than this stays under its name. */
        const val BESIDE_LENGTH = 40

        /**
         * The glyph a row ends in: a check for the one chosen, the arrows for what Left and Right do; 0 for none. A
         * row that opens something has no arrow, as Apple TV's Settings rows have none (Chris).
         */
        fun glyphFor(row: SkinItem.Row): Int = when {
            (row.kind == SkinItem.Kind.RADIO || row.kind == SkinItem.Kind.CHECK) && row.on -> R.drawable.ic_lucide_check
            row.steps -> R.drawable.ic_lucide_arrow_left_right
            else -> 0
        }
    }
}

/**
 * A menu's list: its headers, rows and notes one under the other, each where its turn puts it, the list
 * scrolled so the row with the focus is in view. Given the menu again as it changes ([show]), it touches
 * only what changed: a row that's the same is left exactly as it is (the menu is read again many times a
 * second, mostly the same), a row whose words or focus changed is drawn again, rows whose places changed
 * move there on tvOS's focus timing, and rows that are new fade in. Second lines go the same way in every
 * row: beside the names, or under them all if one of them won't fit beside. The rows fade out at its top
 * and bottom edges where there are more.
 */
internal class SkinList(context: Context, private val style: SkinStyle) : ViewGroup(context) {
    private val dp = resources.displayMetrics.density

    /** One thing in the list: what it is, its view, where it goes, and how far from there it started. */
    private class Entry(val key: String, val view: View) {
        var item: SkinItem? = null
        var top = 0
        var height = 0
        var from = 0f
        var entering = false

        /** How see-through it was when it last set off, while it's coming in. */
        var fadeFrom = 0f

        /** How it was last drawn: its second line under its name or beside it, and how wide. */
        var stacked = false
        var across = 0
    }

    /** A row's name and value as they're written, to tell whether a second line fits beside a name. */
    private val nameInk = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.inter_display_semibold)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, this@SkinList.style.text, resources.displayMetrics)
    }
    private val valueInk = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.inter_display_medium)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, this@SkinList.style.text, resources.displayMetrics)
    }

    /** Whether `row` has a second line that has to go under its name: there's a value beside it already, or no room. */
    private fun needsUnder(row: SkinItem.Row, rowWidth: Int): Boolean {
        val under = row.second
        if (under.isEmpty()) return false
        if (row.value.isNotEmpty() || row.kind == SkinItem.Kind.SWITCH || row.kind == SkinItem.Kind.SLIDER) return true
        if (under.length > SkinRowView.BESIDE_LENGTH || under.contains('\n')) return true
        val glyph = if (SkinRowView.glyphFor(row) == 0) 0f else (SkinRowView.END_GLYPH + 10 + SkinRowView.END_GLYPH_OUT) * dp
        val room = rowWidth - 2 * style.inset * dp - 12 * dp - glyph
        return nameInk.measureText(row.name) + valueInk.measureText(under) > room
    }

    private var entries = ArrayList<Entry>()
    private var across = 0
    private var content = 0
    private var motion: ValueAnimator? = null
    private var progress = 1f
    private var scrollFrom = 0f
    private var scrollTo = 0f

    /** How far the list is scrolled, in px. */
    var scrolled = 0f
        private set

    /** The glass's ink everything in it is written in. */
    var ink = GlassInk.WHITE
        set(value) {
            if (field === value) return
            field = value
            for (entry in entries) dress(entry.view)
        }

    /** Its rows' views, in order. */
    val rows: List<SkinRowView> get() = entries.mapNotNull { it.view as? SkinRowView }

    /** Its headers' and notes' words, in order. */
    val headers: List<CharSequence> get() = entries.filter { it.item is SkinItem.Header }.map { (it.view as TextView).text }
    val notes: List<CharSequence> get() = entries.filter { it.item is SkinItem.Note }.map { (it.view as TextView).text }

    init {
        // Rows draw their platters and shadows beyond their own edges.
        clipChildren = false
        setWillNotDraw(false)
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength((style.fade * dp).roundToInt())
    }

    /**
     * Shows `items`, its rows `rowWidth` px wide. Only what's different from what's shown is touched: the same
     * items again are nothing at all. With `glide`, a row that changed is drawn again as it changes (the focus
     * passing over), rows whose places changed move there, and new rows fade in; a move already under way is
     * left to finish if nothing's place changed. Without `glide`, the list is simply drawn as it is.
     */
    fun show(items: List<SkinItem>, rowWidth: Int, glide: Boolean) {
        val moving = glide && isLaidOut && entries.isNotEmpty()
        // Second lines go under their names in every row, if there's a row where one has to.
        val stacked = items.any { it is SkinItem.Row && needsUnder(it, rowWidth) }
        val before = HashMap<String, Entry>()
        for (entry in entries) before[entry.key] = entry
        // Where each thing is drawn now, which it starts from, and where it was on its way to.
        val drawn = HashMap<String, Float>()
        val aimed = HashMap<String, Int>()
        for (entry in entries) {
            drawn[entry.key] = entry.top + entry.from * (1f - progress)
            aimed[entry.key] = entry.top
        }
        across = rowWidth
        val next = ArrayList<Entry>()
        val seen = HashMap<String, Int>()
        var changed = false
        for (item in items) {
            val base = when (item) {
                is SkinItem.Header -> "h:" + item.text
                is SkinItem.Note -> "n:" + item.text
                is SkinItem.Row -> "r:" + item.name
            }
            // Two rows of one name are told apart by which of them comes first.
            val count = seen[base] ?: 0
            seen[base] = count + 1
            val key = "$base#$count"
            var entry = before.remove(key)
            if (entry == null) {
                entry = Entry(key, make(item))
                entry.entering = moving
                if (moving) entry.view.alpha = 0f
                addView(entry.view)
                changed = true
            }
            if (entry.item != item || entry.stacked != stacked || entry.across != rowWidth) {
                when (item) {
                    is SkinItem.Row -> (entry.view as SkinRowView).bind(item, rowWidth, stacked, moving && !entry.entering)
                    is SkinItem.Header -> (entry.view as TextView).text = item.text
                    is SkinItem.Note -> (entry.view as TextView).text = item.text
                }
                entry.item = item
                entry.stacked = stacked
                entry.across = rowWidth
                changed = true
            }
            next += entry
        }
        for (gone in before.values) {
            removeView(gone.view)
            changed = true
        }
        // The same things, the same way round: there's nothing to do.
        if (!changed && next.size == entries.size && next.indices.all { next[it] === entries[it] }) return
        entries = next
        place()
        val target = scrollFor()
        val shifted = target != scrollTo || entries.any { aimed[it.key] != it.top }
        if (!moving) {
            motion?.cancel()
            progress = 1f
            for (entry in entries) {
                entry.from = 0f
                entry.entering = false
                entry.view.alpha = 1f
            }
            scrollFrom = target
            scrollTo = target
        } else if (shifted) {
            // Everything sets off again from where it's drawn now, a row that's still fading in from as far in as it is.
            for (entry in entries) {
                val was = drawn[entry.key]
                entry.from = if (was != null) was - entry.top else 0f
                entry.fadeFrom = if (entry.entering) entry.view.alpha else 1f
            }
            scrollFrom = scrolled
            scrollTo = target
            motion?.cancel()
            progress = 0f
            motion = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = AppleTv.FOCUS_IN_MS
                interpolator = AppleTv.FOCUS_CURVE
                addUpdateListener {
                    progress = it.animatedValue as Float
                    move()
                }
                start()
            }
        }
        move()
        requestLayout()
    }

    private fun make(item: SkinItem): View = when (item) {
        is SkinItem.Row -> SkinRowView(context, style)
        is SkinItem.Header -> TextView(context).apply {
            // A header over its rows, as tvOS's ("VIDEO"): bold, in capitals, at the foot of its room.
            tag = HEADER
            isAllCaps = true
            typeface = ResourcesCompat.getFont(context, R.font.inter_display_bold)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, style.header)
            letterSpacing = 0.02f
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.BOTTOM
            setPadding((style.inset * dp).roundToInt(), 0, (style.inset * dp).roundToInt(), (5 * dp).roundToInt())
        }
        is SkinItem.Note -> TextView(context).apply {
            typeface = ResourcesCompat.getFont(context, R.font.inter_display_medium)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, style.note)
            setLineSpacing(0f, 1.2f)
            includeFontPadding = false
            maxLines = 6
            ellipsize = TextUtils.TruncateAt.END
            setPadding((style.inset * dp).roundToInt(), (2 * dp).roundToInt(), (style.inset * dp).roundToInt(), (4 * dp).roundToInt())
        }
    }.also(::dress)

    /** Writes a header or a note, or a row, in the ink. */
    private fun dress(view: View) {
        when (view) {
            is SkinRowView -> view.ink = ink
            is TextView -> {
                view.setTextColor(if (view.tag === HEADER) ink.content else ink.secondary)
                ink.shade(view)
            }
        }
    }

    /** Measures everything and gives each thing its place, one under the other. */
    private fun place() {
        var y = (style.top * dp).roundToInt()
        val wide = MeasureSpec.makeMeasureSpec(across.coerceAtLeast(0), MeasureSpec.EXACTLY)
        entries.forEachIndexed { at, entry ->
            val tall = when (entry.item) {
                is SkinItem.Row -> MeasureSpec.makeMeasureSpec(
                    ((if ((entry.view as SkinRowView).twoLine) style.rowTwo else style.row) * dp).roundToInt(), MeasureSpec.EXACTLY,
                )
                is SkinItem.Header -> MeasureSpec.makeMeasureSpec(
                    ((if (at == 0) style.headerFirst else style.headerNext) * dp).roundToInt(), MeasureSpec.EXACTLY,
                )
                // A note is as tall as its words run.
                else -> MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            }
            entry.view.measure(wide, tall)
            entry.top = y
            entry.height = entry.view.measuredHeight
            y += entry.height
            if (entry.item !is SkinItem.Header) y += (style.gap * dp).roundToInt()
        }
        content = y + (style.bottom * dp).roundToInt()
    }

    /** How far to scroll so the row with the focus, and a header just over it, are in view. */
    private fun scrollFor(): Float {
        val room = height
        if (room <= 0) return 0f
        val most = (content - room).coerceAtLeast(0).toFloat()
        val at = entries.indexOfFirst { (it.item as? SkinItem.Row)?.focused == true }
        if (at < 0) return scrollTo.coerceIn(0f, most)
        val focus = entries[at]
        val over = entries.getOrNull(at - 1)?.takeIf { it.item is SkinItem.Header }
        val margin = (style.top + style.gap) * dp
        val from = (over?.top?.toFloat() ?: focus.top - margin)
        val to = focus.top + focus.height + margin + style.fade * dp
        var scroll = scrollTo
        if (to > scroll + room) scroll = to - room
        if (from < scroll) scroll = from
        // The first things in the list are never left half out of view above it.
        if (scroll < style.headerFirst * dp) scroll = 0f
        return scroll.coerceIn(0f, most)
    }

    /** Puts everything where it is now: on its way from where it was, and scrolled. */
    private fun move() {
        scrolled = scrollFrom + (scrollTo - scrollFrom) * progress
        for (entry in entries) {
            entry.view.translationY = entry.from * (1f - progress) - scrolled
            if (entry.entering) entry.view.alpha = entry.fadeFrom + (1f - entry.fadeFrom) * progress
        }
        if (progress >= 1f) for (entry in entries) entry.entering = false
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), getDefaultSize(0, heightMeasureSpec))
        place()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val left = (style.side * dp).roundToInt()
        for (entry in entries) entry.view.layout(left, entry.top, left + entry.view.measuredWidth, entry.top + entry.height)
        // Its height is known now: the focused row may be out of view.
        val wanted = scrollFor()
        if (wanted != scrollTo) {
            scrollTo = wanted
            if (motion?.isRunning != true) scrollFrom = wanted
            move()
        }
    }

    override fun getTopFadingEdgeStrength() = if (scrolled > 0.5f) 1f else 0f

    override fun getBottomFadingEdgeStrength() = if (content - scrolled > height + 0.5f) 1f else 0f

    override fun onDetachedFromWindow() {
        motion?.cancel()
        super.onDetachedFromWindow()
    }

    private companion object {
        /** What marks a header's view, which is written in the full ink; a note is in the lighter. */
        const val HEADER = "header"
    }
}
