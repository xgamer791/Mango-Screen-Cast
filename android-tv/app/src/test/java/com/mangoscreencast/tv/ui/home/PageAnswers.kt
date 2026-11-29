package com.mangoscreencast.tv.ui.home

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mangoscreencast.tv.ui.PanelFrost
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.Executor

/**
 * Saved real answers for the widgets' pages, as WidgetData asks for them (2026-11-29, San Antonio): Open-Meteo's
 * forecast at 3:30 PM, the Spurs before their 3 PM tip-off against the Celtics and, from [tipOff], the game in play
 * in its own feed; their schedule and the West. Asking and showing happen at once, on the test's thread, and so
 * does frosting the wallpaper for a page's glass.
 */
internal class PageAnswers(private val logo: (String) -> ByteArray? = { null }) {
    val chicago: TimeZone = TimeZone.getTimeZone("America/Chicago")
    fun at(month: Int, day: Int, hour: Int, minute: Int) =
        Calendar.getInstance(chicago).apply { clear(); set(2026, month, day, hour, minute) }.timeInMillis

    val twoThirty = at(Calendar.NOVEMBER, 29, 14, 30)
    val tipOff = at(Calendar.NOVEMBER, 29, 15, 0)

    /** The time WidgetData sees. */
    var clock = twoThirty

    /** Whether the web answers. */
    var online = true

    /** Open-Meteo's answer, which a test may change. */
    var weather = fixture("openmeteo_sa_full.json")

    /** The addresses asked, in order. */
    val asked = mutableListOf<String>()

    private val png = ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    fun fixture(name: String) = javaClass.classLoader!!.getResource("home/$name")!!.readText()

    private val frostWorker = PanelFrost.worker

    /** WidgetData asks these answers, on this thread; its clock is [clock]. */
    fun install(): WidgetData {
        PanelFrost.worker = Executor { it.run() }
        WidgetData.worker = Executor { it.run() }
        WidgetData.main = Executor { it.run() }
        WidgetData.get = { url ->
            asked += url
            if (!online) throw java.io.IOException("offline")
            when {
                url.startsWith("https://api.open-meteo.com/") -> weather.toByteArray()
                url.endsWith("/teams/sa") -> fixture(if (clock >= tipOff) "espn_sa_after_tipoff.json" else "espn_sa_pregame.json").toByteArray()
                url.endsWith("/teams/sa/schedule") -> fixture("espn_sa_schedule.json").toByteArray()
                url.endsWith("/standings") -> fixture("espn_standings_west.json").toByteArray()
                url.endsWith("/scoreboard/401910052") -> fixture("espn_event_live.json").toByteArray()
                url.contains("/scoreboard?dates=20261129") -> fixture("espn_scoreboard_live_sa_only.json").toByteArray()
                url.endsWith("/teams/bos") || url.endsWith("/teams/mil") -> fixture("espn_bos.json").toByteArray()
                url.endsWith(".png") -> logo(url.substringAfterLast('/').substringBefore('.')) ?: png
                else -> throw java.io.IOException("no answer for $url")
            }
        }
        return WidgetData.of(org.robolectric.RuntimeEnvironment.getApplication()).apply { now = { clock } }
    }

    /** WidgetData and PanelFrost as they were. */
    fun reset() {
        WidgetData.reset()
        PanelFrost.worker = frostWorker
    }

    companion object {
        /** The words a view shows, in reading order (those in a part that's hidden left out). */
        fun texts(view: View): List<String> = when {
            view.visibility != View.VISIBLE -> emptyList()
            view is TextView -> listOfNotNull(view.text.toString().takeIf { it.isNotEmpty() })
            view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
            else -> emptyList()
        }

        /** Every view under [view] (itself included) that's showing. */
        fun shown(view: View): List<View> = when {
            view.visibility != View.VISIBLE -> emptyList()
            view is ViewGroup -> listOf(view) + (0 until view.childCount).flatMap { shown(view.getChildAt(it)) }
            else -> listOf(view)
        }
    }
}
