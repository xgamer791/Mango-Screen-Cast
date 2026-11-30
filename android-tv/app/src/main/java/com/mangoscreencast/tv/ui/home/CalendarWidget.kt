package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.LiquidGlassLayout
import com.mangoscreencast.tv.ui.home.WidgetSize.LARGE
import com.mangoscreencast.tv.ui.home.WidgetSize.SMALL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * The Calendar widget, as Apple's Calendar widget: the weekday in red over the day's number, large and light, and
 * what's next. Small: those, and today's next event (a bar, its title, its time) or "No events today". Medium: the
 * same at the left, the month at the right with today on a red disc. Large: the day and the month at the top, and
 * under them what's up next, three events from the coming week, each with its day. Red is the one colour, as a live
 * game's dot is the Spurs' (the same #FF453A). It needs nothing to show the date; events come from Chris's calendars'
 * iCal links (the Calendar page adds them).
 */
class CalendarWidget(private val context: Context, val size: WidgetSize = WidgetSize.SMALL) {
    /** The widget: a card of glass, [size] big wherever it's put. */
    val view = LiquidGlassLayout(context)
    private val lay = Lay(context)
    private val weekday = widgetText(context, if (size == SMALL) 9.5f else 10f, R.font.inter_display_semibold, WIDGET_LIVE, spacing = 0.02f)
    private val day = widgetText(context, if (size == LARGE) 40f else 38f, R.font.inter_display_regular, spacing = -0.035f)
    private val next = lay.column()
    private val month = MonthGrid(context, if (size == LARGE) 9f else 8f)
    private val list = lay.column()

    init {
        view.widgetGlass()
        val today = lay.column().apply {
            addView(weekday, lay.at())
            addView(day, lay.cut(lay.at(top = 3f), day, 0.95f))
        }
        when (size) {
            SMALL -> {
                view.addView(today, lay.at())
                view.addView(lay.spacer())
                view.addView(next, lay.at(Lay.MATCH))
            }
            WidgetSize.MEDIUM -> view.addView(lay.row(Gravity.NO_GRAVITY).apply {
                addView(lay.column().apply {
                    addView(today, lay.at())
                    addView(lay.spacer())
                    addView(next, lay.at(Lay.MATCH))
                }, lay.at(0f, Lay.MATCH, weight = 1f))
                addView(month, lay.at(132f, Lay.MATCH, start = 10f))
            }, lay.at(Lay.MATCH, Lay.MATCH))
            LARGE -> {
                view.addView(lay.row(Gravity.NO_GRAVITY).apply {
                    addView(today, lay.at(0f, weight = 1f))
                    addView(month, lay.at(140f, 96f, start = 10f))
                }, lay.at(Lay.MATCH))
                view.addView(widgetText(context, 8.5f, R.font.inter_display_semibold, WIDGET_SECONDARY).apply { text = "Up next" }, lay.at(top = 12f))
                view.addView(list, lay.at(Lay.MATCH, top = 2f))
            }
        }
    }

    /** Shows [now]'s date and [events] (those not yet ended, in order). */
    fun show(events: List<Agenda.Event>, now: Long, zone: TimeZone = WidgetData.ZONE) {
        val words = CalendarWords(zone)
        weekday.text = words.weekday(now).uppercase(Locale.US)
        day.text = words.dayOfMonth(now)
        month.show(now, zone)
        val todays = events.filter { words.sameDay(it.start, now) || (it.start < now && it.end > now) }
        next.removeAllViews()
        if (size != LARGE) {
            val first = todays.firstOrNull { !it.allDay } ?: todays.firstOrNull()
            if (first == null) next.addView(widgetText(context, if (size == SMALL) 9.5f else 10f, color = WIDGET_SECONDARY).apply { text = NO_EVENTS }, lay.at())
            else next.addView(event(first, words, now = null), lay.at(Lay.MATCH))
        }
        if (size == LARGE) {
            list.removeAllViews()
            val coming = events.filter { it.start < now + WEEK_MS }.take(LIST)
            if (coming.isEmpty()) list.addView(widgetText(context, 10f, color = WIDGET_SECONDARY).apply { text = NO_EVENTS_WEEK }, lay.at(top = 6f))
            for (e in coming) list.addView(event(e, words, now), lay.at(Lay.MATCH, top = 7f))
        }
        val first = todays.firstOrNull()
        view.contentDescription = listOfNotNull("${words.weekday(now)} ${words.dayOfMonth(now)}", first?.let { "${it.title}, ${words.time(it)}" } ?: NO_EVENTS).joinToString(", ")
    }

    fun bind(data: WidgetData): Boolean {
        show(data.events, data.now())
        return true
    }

    /** An event: a white bar, its title over its time (and place), and on Large its day at the right. */
    private fun event(e: Agenda.Event, words: CalendarWords, now: Long?) = lay.row(Gravity.NO_GRAVITY).apply {
        addView(View(context).apply {
            background = GradientDrawable().apply {
                setColor(WIDGET_TEXT)
                cornerRadius = lay.px(1.5f).toFloat()
            }
        }, lay.at(3f, Lay.MATCH, end = 6f))
        addView(lay.column().apply {
            addView(widgetText(context, if (size == SMALL) 10f else 10.5f, R.font.inter_display_semibold).apply { text = e.title }, lay.at())
            val time = listOfNotNull(words.time(e), e.place?.takeIf { size != SMALL }).joinToString(" · ")
            addView(widgetText(context, 9f, color = WIDGET_SECONDARY).apply { text = time }, lay.at(top = 2f))
        }, lay.at(0f, weight = 1f))
        if (now != null) addView(widgetText(context, 9.5f, color = WIDGET_SECONDARY).apply { text = words.dayWords(e.start, now) }, lay.at(start = 6f))
    }

    internal companion object {
        const val NO_EVENTS = "No events today"
        const val NO_EVENTS_WEEK = "Nothing this week"
        const val LIST = 3
        const val WEEK_MS = 7 * Agenda.DAY_MS
    }
}

/** A calendar's words in a zone: weekdays, the day's number, an event's time, a day's name. */
internal class CalendarWords(private val zone: TimeZone) {
    private fun format(pattern: String, time: Long) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = zone }.format(time)

    fun weekday(time: Long): String = format("EEEE", time)
    fun dayOfMonth(time: Long): String = format("d", time)
    fun monthName(time: Long): String = format("MMMM", time)

    fun sameDay(a: Long, b: Long) = dayKey(a) == dayKey(b)

    /** The day [time] is on, as a key: "20261129". */
    fun dayKey(time: Long): String = format("yyyyMMdd", time)

    /** "All day", "2:00 PM", or "2:00–3:30 PM" ("11:00 AM–1:00 PM" across noon). */
    fun time(e: Agenda.Event): String {
        if (e.allDay) return "All day"
        val start = format("h:mm a", e.start)
        if (e.end <= e.start) return start
        val end = format("h:mm a", e.end)
        return if (start.takeLast(2) == end.takeLast(2)) "${start.dropLast(3)}–$end" else "$start–$end"
    }

    /** "Today", "Tomorrow", a weekday within the week, else "Dec 9". */
    fun dayWords(time: Long, now: Long): String {
        val days = dayNumber(time) - dayNumber(now)
        return when {
            days <= 0 -> "Today"
            days == 1L -> "Tomorrow"
            days < 7 -> format("EEE", time)
            else -> format("MMM d", time)
        }
    }

    private fun dayNumber(time: Long): Long = (time + zone.getOffset(time)) / Agenda.DAY_MS
}

/**
 * A month as Apple's Calendar widget draws it: the month's name in red, the weekdays' initials in grey, the days in
 * white, today's on a red disc. Drawn, not laid out, so it costs Home one view.
 */
class MonthGrid(context: Context, private val textSp: Float) : View(context) {
    private val medium: Typeface? = ResourcesCompat.getFont(context, R.font.inter_display_medium)
    private val semibold: Typeface? = ResourcesCompat.getFont(context, R.font.inter_display_semibold)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
    }
    private val disc = RectF()
    private var title = ""
    private var first = 0
    private var length = 30
    private var today = 1

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** The month [now] is in, today lit. */
    fun show(now: Long, zone: TimeZone) {
        val c = Calendar.getInstance(zone, Locale.US).apply { timeInMillis = now }
        today = c.get(Calendar.DAY_OF_MONTH)
        length = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        c.set(Calendar.DAY_OF_MONTH, 1)
        first = c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
        title = SimpleDateFormat("MMMM", Locale.US).apply { timeZone = zone }.format(c.time).uppercase(Locale.US)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSp, resources.displayMetrics)
        val weeks = (first + length + 6) / 7
        val rows = weeks + 2
        val rowH = height / rows.toFloat()
        val colW = width / 7f
        fun baseline(row: Int) = rowH * row + rowH / 2f + size * 0.36f
        // The month's name, red, at the left of the first row.
        paint.typeface = semibold
        paint.textSize = size
        paint.color = WIDGET_LIVE
        paint.textAlign = Paint.Align.LEFT
        paint.letterSpacing = 0.02f
        canvas.drawText(title, colW * 0.5f - paint.measureText("0") / 2f, baseline(0), paint)
        paint.letterSpacing = 0f
        paint.textAlign = Paint.Align.CENTER
        paint.color = WIDGET_SECONDARY
        paint.textSize = size * 0.9f
        DAY_INITIALS.forEachIndexed { i, s -> canvas.drawText(s, colW * (i + 0.5f), baseline(1), paint) }
        paint.textSize = size
        for (d in 1..length) {
            val cell = first + d - 1
            val x = colW * (cell % 7 + 0.5f)
            val row = cell / 7 + 2
            if (d == today) {
                val r = minOf(colW, rowH) * 0.46f
                val cy = rowH * row + rowH / 2f
                disc.set(x - r, cy - r, x + r, cy + r)
                paint.color = WIDGET_LIVE
                canvas.drawOval(disc, paint)
                paint.typeface = semibold
                paint.color = WIDGET_TEXT
            } else {
                paint.typeface = medium
                paint.color = WIDGET_TEXT
            }
            canvas.drawText(d.toString(), x, baseline(row), paint)
        }
    }

    private companion object {
        val DAY_INITIALS = listOf("S", "M", "T", "W", "T", "F", "S")
    }
}
