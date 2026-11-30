package com.mangoscreencast.tv.ui.home

import android.animation.ArgbEvaluator
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.ContinuousRectDrawable
import com.mangoscreencast.tv.ui.GlassInk
import com.mangoscreencast.tv.ui.SettingsMenuActivity
import com.mangoscreencast.tv.ui.home.PageLay.Companion.MATCH
import java.util.Locale

/**
 * The Calendar's page, opened by OK on its widget: at the left the weekday in red over the day very large, and the
 * month with today on its red disc; at the right what's coming up over the next two weeks, day by day, and at the
 * foot the calendars it shows: Add Calendar asks for a calendar's iCal link (Google Calendar: Settings, the calendar,
 * "Secret address in iCal format"; iCloud: the calendar shared as Public), typed or pasted with the Google TV app's
 * keyboard on a phone; Remove Calendars takes them all off.
 */
class CalendarPageActivity : WidgetPageActivity<CalendarPageActivity.Shown>() {
    data class Shown(val events: List<Agenda.Event>, val today: String, val calendars: Int, val read: Boolean)

    private val settings by lazy { HomeScreenSettings(this) }
    private var focusKey: String? = null

    override val name: String get() = getString(R.string.panel_home_calendar)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, now ->
            (now?.tag as? String)?.let { focusKey = it }
        }
    }

    override fun shown(): Shown {
        val now = data.now()
        return Shown(data.events, CalendarWords(WidgetData.ZONE).dayKey(now),
            settings.calendarLinks.size, data.calendarsRead)
    }

    override fun afterDraw(view: View) {
        (focusKey?.let { view.findViewWithTag<View>(it) } ?: view.findViewWithTag("add"))?.requestFocus()
    }

    override fun make(shown: Shown): View {
        val lay = PageLay(this)
        val now = data.now()
        val words = CalendarWords(WidgetData.ZONE)
        val page = lay.row(Gravity.NO_GRAVITY).apply { setPadding(lay.px(48f), lay.px(40f), lay.px(48f), lay.px(30f)) }
        page.addView(lay.column().apply {
            addView(lay.text(17f, R.font.inter_display_semibold, WIDGET_LIVE, words.weekday(now).uppercase(Locale.US), spacing = 0.02f), lay.at())
            val day = lay.text(118f, R.font.inter_display_regular, words = words.dayOfMonth(now), spacing = -0.035f)
            addView(day, lay.cut(lay.at(top = 6f), day, 0.95f))
            addView(lay.spacer())
            addView(MonthGrid(this@CalendarPageActivity, 14f).apply { show(now, WidgetData.ZONE) }, lay.at(MATCH, 220f))
        }, lay.at(300f, MATCH))
        page.addView(lay.column().apply {
            addView(lay.text(12f, R.font.inter_display_semibold, WIDGET_SECONDARY, "Up next"), lay.at(bottom = 4f))
            addView(coming(lay, shown, now, words), lay.at(MATCH, 0f, weight = 1f))
            addView(calendars(lay, shown), lay.at(MATCH, top = 12f))
        }, lay.at(0f, MATCH, weight = 1f, start = 48f))
        return page
    }

    /** The next two weeks, day by day: each day's name, then its events (a bar, the title, the time and place). */
    private fun coming(lay: PageLay, shown: Shown, now: Long, words: CalendarWords): View = lay.column().apply {
        if (shown.calendars == 0) {
            addView(lay.text(16f, color = WIDGET_SECONDARY, words = "No calendars yet.").apply { maxLines = 2 }, lay.at(top = 8f))
            addView(lay.text(14f, color = WIDGET_SECONDARY, words = HOW).apply {
                maxLines = 6
                setLineSpacing(0f, 1.2f)
            }, lay.at(MATCH, top = 8f))
            return@apply
        }
        val soon = shown.events.filter { it.start < now + DAYS * Agenda.DAY_MS }
        if (soon.isEmpty()) {
            addView(lay.text(16f, color = WIDGET_SECONDARY, words = if (shown.read) "Nothing in the next two weeks." else "Reading your calendars…"), lay.at(top = 8f))
            return@apply
        }
        var rows = 0
        for (events in soon.groupBy { words.dayKey(maxOf(it.start, now)) }.values) {
            if (rows >= MAX_ROWS) break
            val start = maxOf(events.first().start, now)
            val name = when (val w = words.dayWords(start, now)) {
                "Today", "Tomorrow" -> w
                else -> java.text.SimpleDateFormat("EEEE, MMM d", Locale.US).apply { timeZone = WidgetData.ZONE }.format(start)
            }
            addView(lay.text(13f, R.font.inter_display_semibold, WIDGET_SECONDARY, name), lay.at(top = if (rows == 0) 6f else 12f))
            for (e in events) {
                if (rows >= MAX_ROWS) break
                addView(event(lay, e, words), lay.at(MATCH, top = 6f))
                rows++
            }
        }
    }

    private fun event(lay: PageLay, e: Agenda.Event, words: CalendarWords) = lay.row(Gravity.NO_GRAVITY).apply {
        addView(View(this@CalendarPageActivity).apply {
            background = GradientDrawable().apply {
                setColor(WIDGET_TEXT)
                cornerRadius = lay.px(2f).toFloat()
            }
        }, lay.at(4f, MATCH, end = 10f))
        addView(lay.column().apply {
            addView(lay.text(16f, R.font.inter_display_semibold, words = e.title), lay.at())
            addView(lay.text(13f, color = WIDGET_SECONDARY, words = listOfNotNull(words.time(e), e.place).joinToString(" · ")), lay.at(top = 2f))
        }, lay.at(0f, weight = 1f))
    }

    /** The foot: how many calendars, Add Calendar, and Remove Calendars once there are some. */
    private fun calendars(lay: PageLay, shown: Shown) = lay.row().apply {
        val count = shown.calendars
        addView(lay.text(13f, color = WIDGET_SECONDARY, words = when (count) {
            0 -> ""
            1 -> "1 calendar"
            else -> "$count calendars"
        }), lay.at(0f, weight = 1f))
        addView(button(lay, "add", "Add Calendar", R.drawable.ic_lucide_circle_plus) { addCalendar() }, lay.at(190f, ROW_DP))
        if (count > 0) addView(button(lay, "remove", "Remove All", R.drawable.ic_lucide_trash) { removeCalendars() }, lay.at(170f, ROW_DP, start = 10f))
    }

    /** Asks for a calendar's iCal link (typed, or pasted with the Google TV app's keyboard on a phone). */
    private fun addCalendar() {
        val input = EditText(this).apply {
            hint = "https://calendar.google.com/calendar/ical/…/basic.ics"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle("Add Calendar")
            .setMessage(HOW)
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val link = input.text.toString().trim()
                if (Regex("^(https?|webcals?)://\\S+$", RegexOption.IGNORE_CASE).matches(link)) {
                    settings.calendarLinks = (settings.calendarLinks + link).distinct()
                    data.accountsChanged()
                    focusKey = "add"
                    drawAgain()
                } else if (link.isNotEmpty()) {
                    android.widget.Toast.makeText(this, "That isn't a calendar link. It starts with https:// or webcal://.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun removeCalendars() {
        AlertDialog.Builder(this)
            .setTitle("Remove all calendars?")
            .setMessage("The Calendar widget keeps showing the date.")
            .setPositiveButton("Remove") { _, _ ->
                settings.calendarLinks = emptyList()
                data.accountsChanged()
                focusKey = "add"
                drawAgain()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun button(lay: PageLay, key: String, words: String, @DrawableRes icon: Int, press: () -> Unit): View {
        val background = ContinuousRectDrawable(GlassInk.WHITE.platter, lay.px(ROW_DP).toFloat() / 2f)
        val text: TextView = lay.text(15f, words = words)
        val glyph: ImageView = lay.icon(icon)
        return lay.row().apply {
            tag = key
            this.background = background
            isFocusable = true
            contentDescription = words
            setPadding(lay.px(16f), 0, lay.px(16f), 0)
            addView(glyph, lay.at(16f, 16f, end = 8f))
            addView(text, lay.at(0f, weight = 1f))
            setOnClickListener { press() }
            val evaluator = ArgbEvaluator()
            SettingsMenuActivity.focusMotion(this) { f ->
                background.color = evaluator.evaluate(f, GlassInk.WHITE.platter, GlassInk.FOCUSED) as Int
                val c = evaluator.evaluate(f, WIDGET_TEXT, GlassInk.ON_FOCUSED) as Int
                text.setTextColor(c)
                glyph.imageTintList = ColorStateList.valueOf(c)
            }
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private companion object {
        const val ROW_DP = 44f
        const val DAYS = 14
        const val MAX_ROWS = 9
        const val HOW = "Add a calendar by its iCal link. Google Calendar: Settings, your calendar, \"Secret address in iCal format\". " +
            "iCloud: share the calendar as Public and copy its link. Type it here, or paste it with the Google TV app's keyboard on your phone."
    }
}
