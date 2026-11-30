package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.AppGrid
import com.mangoscreencast.tv.ui.LiquidGlassLayout
import com.mangoscreencast.tv.ui.home.WidgetSize.LARGE
import com.mangoscreencast.tv.ui.home.WidgetSize.SMALL
import java.util.TimeZone
import kotlin.math.roundToInt

/** A widget's words: white, and a secondary grey (#DADFE7); nothing in an accent colour. */
internal const val WIDGET_TEXT = 0xFFFFFFFF.toInt()
internal const val WIDGET_SECONDARY = 0xFFDADFE7.toInt()

/** The hairline between a widget's parts: #DADFE7 at 40%, which shows on the glass. */
internal const val WIDGET_RULE = 0x66DADFE7

/** The dot before a game in play: the one colour a widget has. */
internal const val WIDGET_LIVE = 0xFFFF453A.toInt()

/** A widget's corners and its content's inset: Apple's proportions (17% and 11% of a small widget). */
internal const val WIDGET_RADIUS_DP = 21f
internal const val WIDGET_INSET_DP = 14f

/** Inter Display's own line, ascent to descent, in ems: how tall a TextView without font padding is. */
private const val LINE_EMS = (1984f + 494f) / 2048f

/**
 * A widget's glass: the dock's Liquid Glass (its frost, saturation, tint and lit rim) with the theme's veil
 * over it (GlassTheme.widgetShade), on Apple's continuous corners. Its content is inset [WIDGET_INSET_DP] but at
 * the bottom, where it's [bottom] (the Weather's hours and days reach nearer its edge, as the mockups have them).
 * It's never focused itself: Home's grid focuses the item it's in.
 */
internal fun LiquidGlassLayout.widgetGlass(bottom: Float = WIDGET_INSET_DP) {
    val dp = resources.displayMetrics.density
    orientation = LinearLayout.VERTICAL
    live = true
    scale = 0.5f
    blur1440 = AppGrid.DOCK_BLUR_1440
    saturation = AppGrid.DOCK_SATURATION
    brightness = AppGrid.DOCK_BRIGHTNESS
    tint = AppGrid.DOCK_TINT
    rim = true
    shade = GlassTheme.widgetShade(context)
    val r = WIDGET_RADIUS_DP * dp
    continuousRadii = floatArrayOf(r, r, r, r)
    val inset = (WIDGET_INSET_DP * dp).roundToInt()
    setPadding(inset, inset, inset, (bottom * dp).roundToInt())
    isFocusable = false
    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
}

internal fun widgetText(
    context: Context,
    size: Float,
    @FontRes font: Int = R.font.inter_display_medium,
    color: Int = WIDGET_TEXT,
    spacing: Float = 0f,
) = TextView(context).apply {
    typeface = ResourcesCompat.getFont(context, font)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
    setTextColor(color)
    letterSpacing = spacing
    // Tabular figures, as the mockups set every number: a score or a temperature doesn't shift as it changes.
    fontFeatureSettings = "tnum"
    includeFontPadding = false
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
}

internal fun widgetIcon(context: Context, @DrawableRes res: Int, color: Int = WIDGET_TEXT) = ImageView(context).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(color)
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

/**
 * The widgets' layout in dp, as the mockups give it (their px at 1920 × 1080 halved): rows, columns, sizes and
 * margins, rules, and a line cut to a CSS line-height (Inter's own line is 1.21 ems; the mockups' large numbers
 * sit on 0.95).
 */
internal class Lay(private val context: Context) {
    val density = context.resources.displayMetrics.density

    fun px(dp: Float) = (dp * density).roundToInt()

    fun column(gravity: Int = Gravity.START) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        this.gravity = gravity
    }

    fun row(gravity: Int = Gravity.CENTER_VERTICAL) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        this.gravity = gravity
    }

    /** Sizes in dp, or MATCH/WRAP; margins in dp. */
    fun at(
        width: Float = WRAP,
        height: Float = WRAP,
        weight: Float = 0f,
        top: Float = 0f,
        bottom: Float = 0f,
        start: Float = 0f,
        end: Float = 0f,
    ) = LinearLayout.LayoutParams(size(width), size(height), weight).apply {
        topMargin = px(top)
        bottomMargin = px(bottom)
        marginStart = px(start)
        marginEnd = px(end)
    }

    private fun size(dp: Float) = when (dp) {
        MATCH -> ViewGroup.LayoutParams.MATCH_PARENT
        WRAP -> ViewGroup.LayoutParams.WRAP_CONTENT
        else -> px(dp)
    }

    /** [params] with [text]'s line cut to [height] ems, half above and half below, as CSS sets a line-height. */
    fun cut(params: LinearLayout.LayoutParams, text: TextView, height: Float) = params.apply {
        val cut = ((LINE_EMS - height) / 2f * text.textSize).roundToInt()
        topMargin -= cut
        bottomMargin -= cut
    }

    /** A hairline across, [top] and [bottom] dp from what's around it. */
    fun rule(top: Float, bottom: Float) = View(context).apply {
        setBackgroundColor(WIDGET_RULE)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (0.75f * density).roundToInt().coerceAtLeast(1)).apply {
            topMargin = px(top)
            bottomMargin = px(bottom)
        }
    }

    fun spacer() = View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 0, 1f) }

    fun logo() = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    companion object {
        const val MATCH = -1f
        const val WRAP = -2f
    }
}

/**
 * What a widget shows while it has nothing fresh (just started, or no answer for over three hours): its name and
 * "Updating…" in the secondary grey where its words begin, in its own type, so it keeps its cell on Home and
 * nothing there jumps. Showing it hides the widget's own parts; clearing it gives them back as they were.
 */
internal class Updating(context: Context, private val glass: LiquidGlassLayout, lay: Lay, words: Float) {
    private val name = widgetText(context, 11f, R.font.inter_display_semibold)
    private val line = widgetText(context, words, color = WIDGET_SECONDARY).apply {
        text = UPDATING
        maxLines = 3
    }
    private val column = lay.column().apply {
        addView(name, lay.at())
        addView(line, lay.at(top = 3f))
        visibility = View.GONE
    }

    /** The widget's own parts and how each was, while this shows. */
    private val hidden = LinkedHashMap<View, Int>()

    init {
        glass.addView(column, lay.at().apply { gravity = Gravity.START })
    }

    /** Its name and "Updating…", or other [words] under it (the ecobee's "Sign in to ecobee"). */
    fun show(title: String, words: String = UPDATING) {
        name.text = title
        line.text = words
        glass.contentDescription = "$title, $words"
        if (column.visibility == View.VISIBLE) return
        for (i in 0 until glass.childCount) {
            val part = glass.getChildAt(i)
            if (part === column) continue
            hidden[part] = part.visibility
            part.visibility = View.GONE
        }
        column.visibility = View.VISIBLE
    }

    fun clear() {
        if (column.visibility != View.VISIBLE) return
        column.visibility = View.GONE
        for ((part, visibility) in hidden) part.visibility = visibility
        hidden.clear()
    }

    companion object {
        const val UPDATING = "Updating…"
    }
}

/**
 * A day's temperatures on the Large Weather widget's scale: a track the width of the scale ([min] to [max]),
 * filled from the day's [low] to its [high], and on today's a dot where it is [now].
 */
internal class RangeBar(context: Context) : View(context) {
    var low = 0
    var high = 0
    var min = 0
    var max = 1
    var now: Int? = null
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val cy = height / 2f
        val half = 1.5f * dp
        val span = (max - min).coerceAtLeast(1).toFloat()
        fun x(value: Int) = (value - min) / span * w
        paint.color = TRACK
        canvas.drawRoundRect(0f, cy - half, w, cy + half, half, half, paint)
        paint.color = FILL
        canvas.drawRoundRect(x(low), cy - half, x(high).coerceAtLeast(x(low) + 2 * half), cy + half, half, half, paint)
        now?.let {
            val r = 3f * dp
            val cx = x(it).coerceIn(r, w - r)
            paint.color = RING
            canvas.drawCircle(cx, cy, r + 1.25f * dp, paint)
            paint.color = WIDGET_TEXT
            canvas.drawCircle(cx, cy, r, paint)
        }
    }

    private companion object {
        /** White at 22% for the scale, 88% for the day; the dot ringed in #1E222C at 55% so it shows on the fill. */
        const val TRACK = 0x38FFFFFF
        const val FILL = 0xE0FFFFFF.toInt()
        const val RING = 0x8C1E222C.toInt()
    }
}

/**
 * The Weather widget, laid out as Apple Weather's at [size]. Small: the place, a large light temperature, and at
 * the bottom the sky's icon, its words and the day's high and low. Medium: the place and temperature at the top
 * left, the sky, its words and the high and low at the top right; under them, now (white, semibold) and the next
 * five hours. Large: under those, five days with their ranges on one scale and a dot for now on today's. Spacing
 * parts them, not rules. Its glass takes the sky's tone ([skyWash]), as Apple Weather's widget wears the sky.
 */
class WeatherWidget(private val context: Context, val size: WidgetSize = WidgetSize.MEDIUM) {
    /** The widget: a card of glass, [size] big wherever it's put. */
    val view = LiquidGlassLayout(context)
    private val lay = Lay(context)
    private val city = widgetText(context, 11f, R.font.inter_display_semibold)
    private val temperature = widgetText(context, if (size == LARGE) 40f else 38f, R.font.inter_display_regular, spacing = -0.035f)
    private val sky = widgetIcon(context, R.drawable.ic_lucide_cloud)
    private val words = widgetText(context, if (size == SMALL) 9.5f else 10f)
    private val highLow = widgetText(context, if (size == SMALL) 9.5f else 10f, color = WIDGET_SECONDARY)
    private val hours = lay.row(Gravity.TOP)
    private val days = lay.column()
    private val updating: Updating

    /** The Large widget's day ranges, today first (tests). */
    internal val rangeBars = mutableListOf<RangeBar>()

    init {
        view.widgetGlass(bottom = if (size == SMALL) WIDGET_INSET_DP else 0f)
        val place = lay.row().apply {
            addView(city, lay.at())
            val arrow = if (size == SMALL) 7.5f else 8f
            addView(widgetIcon(context, R.drawable.ic_lucide_navigation), lay.at(arrow, arrow, start = 3f))
        }
        if (size == SMALL) {
            view.addView(place, lay.at())
            view.addView(temperature, lay.cut(lay.at(top = 4f), temperature, 0.95f))
            view.addView(lay.spacer())
            view.addView(sky, lay.at(15f, 15f))
            view.addView(words, lay.at(top = 4f))
            view.addView(highLow, lay.at(top = 1f))
        } else {
            val left = lay.column().apply {
                addView(place, lay.at())
                addView(temperature, lay.cut(lay.at(top = 3f), temperature, 0.95f))
            }
            val right = lay.column(Gravity.END).apply {
                addView(sky, lay.at(18f, 18f))
                addView(words, lay.at(top = 5f))
                addView(highLow, lay.at(top = 3f))
            }
            view.addView(lay.row(Gravity.TOP).apply {
                addView(left, lay.at(0f, weight = 1f))
                addView(right, lay.at())
            }, lay.at(Lay.MATCH))
            view.addView(hours, lay.at(Lay.MATCH, top = if (size == LARGE) 13f else 11f))
            if (size == LARGE) view.addView(days, lay.at(Lay.MATCH, top = 9f))
        }
        updating = Updating(context, view, lay, if (size == SMALL) 9.5f else 10f)
    }

    fun show(forecast: Weather.Forecast, place: Weather.Place, now: Long) {
        updating.clear()
        view.wash = skyWash(forecast.code, forecast.isDay)
        city.text = place.name
        temperature.text = "${forecast.temperature}°"
        sky.setImageResource(Weather.icon(forecast.code, forecast.isDay))
        words.text = Weather.words(forecast.code)
        highLow.text = "H:${forecast.high}° L:${forecast.low}°"
        view.contentDescription = "${place.name}, ${forecast.temperature}°, ${words.text}, high ${forecast.high}°, low ${forecast.low}°"
        if (size != SMALL) {
            hours.removeAllViews()
            forecast.nextHours(HOURS).forEachIndexed { i, hour -> hours.addView(hourColumn(hour, i == 0), lay.at(0f, weight = 1f)) }
        }
        if (size == LARGE) {
            days.removeAllViews()
            rangeBars.clear()
            val shown = forecast.days.take(DAYS)
            val min = minOf(shown.minOfOrNull { it.low } ?: forecast.temperature, forecast.temperature)
            val max = maxOf(shown.maxOfOrNull { it.high } ?: forecast.temperature, forecast.temperature)
            val zone = TimeZone.getTimeZone(place.timeZone)
            shown.forEachIndexed { i, day ->
                days.addView(dayRow(day, Weather.dayName(day, now, zone), min, max, forecast.temperature.takeIf { i == 0 }), lay.at(Lay.MATCH, 23f))
            }
        }
    }

    /** Shows what [data] has; false when it has no weather fresh enough to show, and it says it's updating. */
    fun bind(data: WidgetData): Boolean {
        val forecast = data.forecast
        if (forecast == null) {
            view.wash = null
            updating.show(data.place.name)
            return false
        }
        show(forecast, data.place, data.now())
        return true
    }

    /** An hour of the row: its time (Now white and semibold, the rest grey), its sky, its temperature. */
    private fun hourColumn(hour: Weather.Hour, first: Boolean) = lay.column(Gravity.CENTER_HORIZONTAL).apply {
        val label = if (first) widgetText(context, 8.5f, R.font.inter_display_semibold) else widgetText(context, 8.5f, color = WIDGET_SECONDARY)
        addView(label.apply { text = hour.label }, lay.at())
        addView(widgetIcon(context, Weather.icon(hour.code, hour.isDay)), lay.at(16f, 16f, top = 3f))
        addView(widgetText(context, 10.5f).apply { text = "${hour.temperature}°" }, lay.at(top = 3f))
    }

    /** A day of the list: its name, its sky, its low, its range on the scale, its high. */
    private fun dayRow(day: Weather.Day, name: String, min: Int, max: Int, now: Int?) = lay.row().apply {
        addView(widgetText(context, 10.5f).apply { text = name }, lay.at(38f))
        addView(widgetIcon(context, Weather.icon(day.code, isDay = true)), lay.at(13f, 13f, end = 4f))
        addView(widgetText(context, 10.5f, color = WIDGET_SECONDARY).apply {
            text = "${day.low}°"
            gravity = Gravity.END
        }, lay.at(22f))
        val bar = RangeBar(context).also {
            it.low = day.low
            it.high = day.high
            it.min = min
            it.max = max
            it.now = now
        }
        rangeBars += bar
        addView(bar, lay.at(0f, Lay.MATCH, weight = 1f, start = 5f, end = 5f))
        addView(widgetText(context, 10.5f).apply { text = "${day.high}°" }, lay.at(22f))
    }

    /** The temperature as shown (tests). */
    internal val temperatureText: CharSequence get() = temperature.text

    internal companion object {
        /** Now and the next five hours; five days. */
        const val HOURS = 6
        const val DAYS = 5

        /**
         * The sky's tone over the glass, top to bottom, as Apple Weather's widget wears the sky: one muted blue
         * family, deeper at the top and thinning to the frost at the bottom (white words read on all of them).
         * Clear by day a clear blue, partly cloudy a softer one, overcast or fog slate, rain, snow or storms a
         * darker steel, and any sky by night a deep navy.
         */
        fun skyWash(code: Int, isDay: Boolean): IntArray {
            val tone = when {
                !isDay -> NIGHT
                code <= 1 -> CLEAR
                code == 2 -> PARTLY
                code == 3 || code == 45 || code == 48 -> OVERCAST
                else -> WET
            }
            return intArrayOf((TOP_ALPHA shl 24) or tone, (BOTTOM_ALPHA shl 24) or tone)
        }

        const val CLEAR = 0x2F6FC4
        const val PARTLY = 0x4672A8
        const val OVERCAST = 0x56647A
        const val WET = 0x3E4B5E
        const val NIGHT = 0x172038
        const val TOP_ALPHA = 0x99
        const val BOTTOM_ALPHA = 0x2E
    }
}

/**
 * The Spurs widget, laid out as Apple Sports' at [size]. Small: both logos, then a small line over one large
 * thing (the tip-off time with its meridiem smaller, or the score), and under it who they play or where to
 * watch. Medium: the Spurs and their opponent facing each other (logo over name over record) with the line and
 * the large thing between them; under a hairline, where to watch and the arena. Large: between those, the
 * quarter scores and the game's leaders once it's begun, or the next three games before it. A game in play has
 * the live dot.
 */
class SpursWidget(private val context: Context, val size: WidgetSize = WidgetSize.MEDIUM) {
    /** The widget: a card of glass, [size] big wherever it's put. */
    val view = LiquidGlassLayout(context)
    private val lay = Lay(context)
    private val spursLogo = lay.logo()
    private val opponentLogo = lay.logo()
    private val spursName = widgetText(context, 11f, R.font.inter_display_semibold)
    private val spursRecord = widgetText(context, 9f, color = WIDGET_SECONDARY)
    private val opponentName = widgetText(context, 11f, R.font.inter_display_semibold)
    private val opponentRecord = widgetText(context, 9f, color = WIDGET_SECONDARY)

    /** The dot before the line while the game is in play (tests). */
    internal val liveDot = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(WIDGET_LIVE)
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val line = widgetText(context, if (size == SMALL) 9.5f else 10f, R.font.inter_display_semibold)
    private val big = widgetText(context, 0f, spacing = -0.02f)
    private val meridiem = widgetText(context, 11f, R.font.inter_display_semibold)
    private val bigRow = lay.row(Gravity.NO_GRAVITY).apply { isBaselineAligned = true }
    private val under = widgetText(context, 8.5f, color = WIDGET_SECONDARY)
    private val watch = widgetText(context, 10f)
    private val venue = widgetText(context, 10f, color = WIDGET_SECONDARY)
    private val sections = lay.column()
    private val lineScore = lay.column()
    private val leaders = lay.column()
    private val leadersRule = lay.rule(7f, 7f)
    private val nextGames = lay.column()
    private val updating: Updating

    init {
        view.widgetGlass()
        bigRow.addView(big, lay.at())
        bigRow.addView(meridiem, lay.at(start = 2f))
        val lineRow = lay.row(Gravity.CENTER_VERTICAL).apply {
            addView(liveDot, lay.at(6f, 6f, end = 4f))
            addView(line, lay.at())
        }
        if (size == SMALL) {
            view.gravity = Gravity.CENTER_HORIZONTAL
            view.addView(lay.row().apply {
                addView(spursLogo, lay.at(31f, 31f))
                addView(opponentLogo, lay.at(31f, 31f, start = 7f))
            }, lay.at())
            view.addView(lay.spacer())
            view.addView(lineRow, lay.at())
            view.addView(bigRow, lay.at())
            view.addView(under, lay.at(top = 3f))
        } else {
            val logo = if (size == LARGE) 38f else 36f
            fun side(logoView: ImageView, name: TextView, record: TextView) = lay.column(Gravity.CENTER_HORIZONTAL).apply {
                name.maxWidth = lay.px(SIDE_MAX_DP)
                addView(logoView, lay.at(logo, logo))
                addView(name, lay.at(top = 2f))
                addView(record, lay.at(top = 2f))
            }
            val middle = lay.column(Gravity.CENTER_HORIZONTAL).apply {
                addView(lineRow, lay.at())
                addView(bigRow, lay.at())
            }
            view.addView(lay.row().apply {
                addView(side(spursLogo, spursName, spursRecord), lay.at())
                addView(middle, lay.at(0f, weight = 1f))
                addView(side(opponentLogo, opponentName, opponentRecord), lay.at())
            }, lay.at(Lay.MATCH))
            view.addView(if (size == LARGE) lay.rule(7f, 7f) else lay.rule(6f, 6f))
            if (size == LARGE) {
                sections.addView(lineScore, lay.at(Lay.MATCH))
                sections.addView(nextGames, lay.at(Lay.MATCH))
                sections.addView(leadersRule)
                sections.addView(leaders, lay.at(Lay.MATCH))
                view.addView(sections, lay.at(Lay.MATCH))
                view.addView(lay.spacer())
                view.addView(lay.rule(7f, 7f))
            }
            view.addView(lay.row().apply {
                addView(widgetIcon(context, R.drawable.ic_lucide_tv), lay.at(12f, 12f, end = 5f))
                addView(watch, lay.at(0f, weight = 1f))
                addView(venue, lay.at(start = 8f))
            }, lay.at(Lay.MATCH))
        }
        updating = Updating(context, view, lay, if (size == SMALL) 9.5f else 10f)
    }

    /** Shows [face]; [logo] gives a team's logo by its abbreviation; [upcoming] are the games coming up (for Large). */
    fun show(face: SpursFace, logo: (String) -> Bitmap?, upcoming: List<Spurs.Upcoming> = emptyList()) {
        updating.clear()
        val pre = face.state == Spurs.State.PRE
        spursLogo.setImageBitmap(logo(face.spurs.abbreviation))
        opponentLogo.setImageBitmap(logo(face.opponent.abbreviation))
        spursName.text = face.spurs.name
        spursRecord.text = face.spursRecord
        opponentName.text = face.opponent.name
        opponentRecord.text = face.opponentRecord
        liveDot.visibility = if (face.state == Spurs.State.LIVE) View.VISIBLE else View.GONE
        line.text = face.top
        line.setTextColor(if (pre) WIDGET_SECONDARY else WIDGET_TEXT)
        big.text = face.big
        big.setTextSize(TypedValue.COMPLEX_UNIT_SP, bigSize(pre))
        meridiem.text = face.small.orEmpty()
        meridiem.visibility = if (face.small == null) View.GONE else View.VISIBLE
        fitBig()
        val above = when {
            size == SMALL && pre -> 2f
            size == SMALL -> 3f
            else -> 4f
        }
        bigRow.layoutParams = lay.cut(lay.at(top = above), big, 0.95f)
        val versus = "${if (face.spursHome) "vs" else "at"} ${face.opponent.name}"
        under.text = when (face.state) {
            Spurs.State.PRE -> listOfNotNull(versus, face.watchList.firstOrNull()).joinToString(" · ")
            Spurs.State.LIVE -> face.watch.ifEmpty { versus }
            Spurs.State.FINAL -> versus
        }
        watch.text = face.watch.ifEmpty { NO_TV }
        venue.text = face.venue
        if (size == LARGE) showSections(face, logo, upcoming)
        view.contentDescription = listOf(face.spurs.name, face.opponent.name, face.top, listOfNotNull(face.big, face.small).joinToString(" "), face.watch)
            .filter { it.isNotEmpty() }.joinToString(", ")
    }

    /** Shows what [data] has; false when it has no game fresh enough to show, and it says it's updating. */
    fun bind(data: WidgetData): Boolean {
        val face = data.spurs
        if (face == null) {
            updating.show(NAME)
            return false
        }
        show(face, data::logo, data.upcoming(WidgetData.SCHEDULE_KEPT))
        return true
    }

    /**
     * The large thing smaller when it doesn't fit its room at its size (a triple-digit score on a Small): the
     * widget's width inside its inset, less the sides on Medium and Large, less the meridiem beside a time.
     */
    private fun fitBig() {
        var room = lay.px(size.widthDp - 2 * WIDGET_INSET_DP - if (size == SMALL) 0f else 2 * SIDE_MAX_DP).toFloat()
        if (meridiem.visibility == View.VISIBLE) room -= meridiem.paint.measureText(meridiem.text.toString()) + lay.px(2f)
        // Type doesn't scale quite in proportion (its hinting), so it's measured again until it fits.
        repeat(6) {
            val width = big.paint.measureText(big.text.toString())
            if (width <= room) return
            big.setTextSize(TypedValue.COMPLEX_UNIT_PX, big.textSize * room / width - 0.5f)
        }
    }

    private fun bigSize(pre: Boolean) = when (size) {
        SMALL -> if (pre) 27f else 29f
        WidgetSize.MEDIUM -> if (pre) 30f else 32f
        LARGE -> if (pre) 32f else 34f
    }

    /** Large's middle: the quarters and leaders once the game's begun; before it, the next three games. */
    private fun showSections(face: SpursFace, logo: (String) -> Bitmap?, upcoming: List<Spurs.Upcoming>) {
        lineScore.removeAllViews()
        leaders.removeAllViews()
        nextGames.removeAllViews()
        if (face.state == Spurs.State.PRE) {
            val games = upcoming.filter { it.id != face.id && it.start > face.start }.take(NEXT_GAMES)
            if (games.isNotEmpty()) fillNextGames(games, logo)
        } else {
            fillLineScore(face, logo)
            fillLeaders(face)
        }
        lineScore.visibility = if (lineScore.childCount > 0) View.VISIBLE else View.GONE
        nextGames.visibility = if (nextGames.childCount > 0) View.VISIBLE else View.GONE
        leaders.visibility = if (leaders.childCount > 0) View.VISIBLE else View.GONE
        leadersRule.visibility = leaders.visibility
        sections.visibility = if (lineScore.childCount + nextGames.childCount > 0) View.VISIBLE else View.GONE
    }

    /** Each side's score by quarter (overtimes after), "–" for those still to come, and the total. */
    private fun fillLineScore(face: SpursFace, logo: (String) -> Bitmap?) {
        val periods = maxOf(4, face.spurs.quarters.size, face.opponent.quarters.size)
        val labels = (1..periods).map { if (it <= 4) "$it" else if (it == 5) "OT" else "${it - 4}OT" } + "T"
        lineScore.addView(lay.row().apply {
            addView(View(context), lay.at(0f, 0f, weight = TEAM_WEIGHT))
            for (label in labels) addView(cell(label, 8.5f, WIDGET_SECONDARY), lay.at(0f, weight = 1f))
        }, lay.at(Lay.MATCH))
        for (side in listOf(face.spurs, face.opponent)) {
            lineScore.addView(lay.row().apply {
                addView(lay.row().apply {
                    addView(lay.logo().apply { setImageBitmap(logo(side.abbreviation)) }, lay.at(14f, 14f, end = 4f))
                    addView(widgetText(context, 10f, R.font.inter_display_semibold).apply { text = Spurs.tricode(side.abbreviation) }, lay.at())
                }, lay.at(0f, weight = TEAM_WEIGHT))
                for (i in 0 until periods) {
                    val score = side.quarters.getOrNull(i)
                    addView(cell(score?.toString() ?: "–", 10f, if (score == null) WIDGET_SECONDARY else WIDGET_TEXT), lay.at(0f, weight = 1f))
                }
                addView(cell("${side.score ?: 0}", 10f, WIDGET_TEXT, R.font.inter_display_semibold), lay.at(0f, weight = 1f))
            }, lay.at(Lay.MATCH, 14f, top = 4f))
        }
    }

    private fun cell(text: String, size: Float, color: Int, @FontRes font: Int = R.font.inter_display_medium) =
        widgetText(context, size, font, color).apply {
            this.text = text
            gravity = Gravity.CENTER_HORIZONTAL
        }

    /** The game's leaders in points and rebounds, the Spurs' in a column of their own, then the opponent's. */
    private fun fillLeaders(face: SpursFace) {
        val ours = face.spurs.leaders ?: return
        val theirs = face.opponent.leaders ?: return
        fun words(leader: Spurs.Leader?) = leader?.let { "${it.player} ${it.value}" } ?: "–"
        for ((label, pick) in listOf<Pair<String, (Spurs.Leaders) -> Spurs.Leader?>>("Points" to { it.points }, "Rebounds" to { it.rebounds })) {
            if (pick(ours) == null && pick(theirs) == null) continue
            leaders.addView(lay.row().apply {
                addView(widgetText(context, 9.5f, color = WIDGET_SECONDARY).apply { text = label }, lay.at(LEADER_LABEL_DP))
                addView(widgetText(context, 9.5f).apply {
                    text = words(pick(ours))
                    gravity = Gravity.CENTER_HORIZONTAL
                }, lay.at(0f, weight = 1f))
                addView(widgetText(context, 9.5f).apply {
                    text = words(pick(theirs))
                    gravity = Gravity.END
                }, lay.at(0f, weight = 1f, start = 4f))
            }, lay.at(Lay.MATCH, top = if (leaders.childCount == 0) 0f else 4f))
        }
    }

    /**
     * The games after this one, as the Spurs page lists them: the day, home or away, the opponent with its logo,
     * and the tip-off over where to watch it.
     */
    private fun fillNextGames(games: List<Spurs.Upcoming>, logo: (String) -> Bitmap?) {
        nextGames.addView(widgetText(context, 8.5f, R.font.inter_display_semibold, WIDGET_SECONDARY).apply { text = "Next games" }, lay.at())
        for (game in games) {
            val (time, meridiem) = Spurs.timeWords(game.start, WidgetData.ZONE)
            nextGames.addView(lay.row().apply {
                addView(widgetText(context, 9.5f, color = WIDGET_SECONDARY).apply { text = Spurs.dateWords(game.start, WidgetData.ZONE) }, lay.at(66f))
                addView(widgetText(context, 9.5f, color = WIDGET_SECONDARY).apply { text = if (game.spursHome) "vs" else "at" }, lay.at(16f))
                addView(lay.logo().apply { setImageBitmap(logo(game.opponent.abbreviation)) }, lay.at(14f, 14f, end = 4f))
                addView(widgetText(context, 9.5f).apply { text = game.opponent.name }, lay.at(0f, weight = 1f))
                addView(lay.column(Gravity.END).apply {
                    addView(widgetText(context, 9.5f).apply { text = "$time $meridiem" }, lay.at())
                    addView(widgetText(context, 8.5f, color = WIDGET_SECONDARY).apply {
                        text = game.watch.joinToString(" · ").ifEmpty { NO_TV }
                    }, lay.at())
                }, lay.at(start = 6f))
            }, lay.at(Lay.MATCH, top = 6f))
        }
    }

    /** The large thing and its line, as shown (tests). */
    internal val bigView: TextView get() = big
    internal val bigText: CharSequence get() = big.text
    internal val topText: CharSequence get() = line.text

    private companion object {
        /** Its name while it has nothing to show. */
        const val NAME = "Spurs"
        const val NO_TV = "TV not announced"
        const val NEXT_GAMES = 3

        /** The line score's team column against each number's (the mockups' 1.4fr to 1fr). */
        const val TEAM_WEIGHT = 1.4f

        /** The widest a side's name or a leader may be, so the score between them always has its room. */
        const val SIDE_MAX_DP = 52f

        /** The leaders' label column: room for "Rebounds". */
        const val LEADER_LABEL_DP = 52f
    }
}
