package com.mangoscreencast.tv.ui.home

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mangoscreencast.tv.ui.home.WidgetSize.LARGE
import com.mangoscreencast.tv.ui.home.WidgetSize.MEDIUM
import com.mangoscreencast.tv.ui.home.WidgetSize.SMALL
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.Executor

/**
 * The Weather and Spurs widgets at Small, Medium and Large, from saved real answers: what each shows (its words in
 * reading order), the Spurs before, during and after a game.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class WidgetViewsTest {
    private val chicago = TimeZone.getTimeZone("America/Chicago")
    private fun at(month: Int, day: Int, hour: Int, minute: Int) =
        Calendar.getInstance(chicago).apply { clear(); set(2026, month, day, hour, minute) }.timeInMillis
    private fun fixture(name: String) = javaClass.classLoader!!.getResource("home/$name")!!.readText()
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val dp = activity.resources.displayMetrics.density

    private val forecast = Weather.parse(fixture("openmeteo_sa_full.json"), 0L)
    private val halfPastThree = at(Calendar.NOVEMBER, 29, 15, 30)

    private val pregame = SpursFace.of(Spurs.parseTeam(fixture("espn_sa_pregame.json")), "12–7", null, at(Calendar.NOVEMBER, 29, 14, 30), chicago)!!
    private val liveGame = Spurs.parseEvent(fixture("espn_event_live.json"))!!
    private val afterTipOff = Spurs.parseTeam(fixture("espn_sa_after_tipoff.json"))
    private val live = SpursFace.of(afterTipOff, null, liveGame, at(Calendar.NOVEMBER, 29, 15, 15), chicago)!!
    private val finalGame = liveGame.copy(
        state = Spurs.State.FINAL, statusName = "STATUS_FINAL", period = 4, clock = "0.0",
        spurs = liveGame.spurs.copy(score = 112, quarters = listOf(30, 25, 28, 29)),
        opponent = liveGame.opponent.copy(score = 104, quarters = listOf(26, 27, 24, 27)),
    )
    private val final = SpursFace.of(afterTipOff, null, finalGame, at(Calendar.NOVEMBER, 29, 18, 0), chicago)!!
    private val upcoming = Spurs.parseSchedule(fixture("espn_sa_schedule.json"), at(Calendar.NOVEMBER, 29, 14, 30), 6)
    private val noLogo: (String) -> Bitmap? = { null }

    @After
    fun reset() = WidgetData.reset()

    /** The words a widget shows, in reading order (those in a part that's hidden left out). */
    private fun texts(view: View): List<String> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOfNotNull(view.text.toString().takeIf { it.isNotEmpty() })
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun weather(size: WidgetSize) = WeatherWidget(activity, size).apply { show(forecast, Weather.SAN_ANTONIO, halfPastThree) }

    @Suppress("UNUSED_PARAMETER")
    private fun spurs(size: WidgetSize, face: SpursFace, now: Long) = SpursWidget(activity, size).apply { show(face, noLogo, upcoming) }

    private val weatherTop = listOf("San Antonio", "65°", "Overcast", "H:67° L:47°")
    private val hours = listOf("Now", "65°", "4 PM", "65°", "5 PM", "63°", "6 PM", "59°", "7 PM", "56°", "8 PM", "54°")

    @Test
    fun weatherSmallIsThePlaceTheTemperatureTheSkyAndTheDaysHighAndLow() {
        assertEquals(weatherTop, texts(weather(SMALL).view))
    }

    @Test
    fun weatherMediumAddsTheNextFiveHours() {
        assertEquals(weatherTop + hours, texts(weather(MEDIUM).view))
    }

    @Test
    fun weatherLargeAddsFiveDays() {
        val days = listOf("Today", "47°", "67°", "Mon", "39°", "64°", "Tue", "42°", "71°", "Wed", "58°", "72°", "Thu", "66°", "75°")
        assertEquals(weatherTop + hours + days, texts(weather(LARGE).view))
    }

    @Test
    fun weatherLargesRangesAreOnOneScaleWithADotForNowOnToday() {
        val bars = weather(LARGE).rangeBars
        assertEquals(5, bars.size)
        assertTrue(bars.all { it.min == 39 && it.max == 75 })
        assertEquals(listOf(47 to 67, 39 to 64, 42 to 71, 58 to 72, 66 to 75), bars.map { it.low to it.high })
        assertEquals(listOf(65, null, null, null, null), bars.map { it.now })
    }

    @Test
    fun everyWidgetHasTheSameClearGlass() {
        // The Weather showing an overcast day among them: no widget's glass takes a colour of its own.
        val glasses = HomeScreenSettings.Widget.entries.map { WidgetFace.of(activity, it, SMALL).view } + weather(MEDIUM).view
        for (glass in glasses) {
            assertEquals(48f, glass.blur1440, 0f)
            assertEquals(1f, glass.saturation, 0f)
            assertEquals(1f, glass.brightness, 0f)
            assertEquals("white at 10%", 0x1AFFFFFF, glass.tint)
            assertEquals("nothing darker over it on Light", 0, glass.shade)
            assertNull(glass.wash)
            assertTrue(glass.rim)
            assertArrayEquals(intArrayOf(0x6BFFFFFF, 0x44FFFFFF, 0x28FFFFFF, 0x17FFFFFF), glass.rimLight)
        }
    }

    @Test
    fun spursBeforeAGame() {
        assertEquals(listOf("Today", "3:00", "PM", "vs Celtics · NBA TV"), texts(spurs(SMALL, pregame, at(Calendar.NOVEMBER, 29, 14, 30)).view))
        val medium = listOf("Spurs", "16–4", "Today", "3:00", "PM", "Celtics", "12–7", "NBA TV · DAZN", "Frost Bank Center")
        assertEquals(medium, texts(spurs(MEDIUM, pregame, at(Calendar.NOVEMBER, 29, 14, 30)).view))
        // Large: the next three games after this one.
        assertEquals(
            medium.dropLast(2) + listOf(
                "Next games",
                "Mon Nov 30", "at", "Bucks", "7:00 PM", "DAZN",
                "Wed Dec 2", "vs", "Raptors", "7:00 PM", "TV not announced",
                "Fri Dec 4", "at", "Mavericks", "8:30 PM", "Prime Video · DAZN",
            ) + medium.takeLast(2),
            texts(spurs(LARGE, pregame, at(Calendar.NOVEMBER, 29, 14, 30)).view),
        )
    }

    @Test
    fun spursDuringAGame() {
        val now = at(Calendar.NOVEMBER, 29, 15, 15)
        assertEquals(listOf("Q1 8:25", "7–10", "NBA TV · DAZN"), texts(spurs(SMALL, live, now).view))
        val medium = listOf("Spurs", "16–4", "Q1 8:25", "7–10", "Celtics", "12–7", "NBA TV · DAZN", "Frost Bank Center")
        assertEquals(medium, texts(spurs(MEDIUM, live, now).view))
        // Large: the quarters so far and the game's leaders.
        assertEquals(
            medium.dropLast(2) + listOf(
                "1", "2", "3", "4", "T",
                "SAS", "7", "–", "–", "–", "7",
                "BOS", "10", "–", "–", "–", "10",
                "Points", "V. Wembanyama 4", "P. George 5",
                "Rebounds", "D. Vassell 1", "J. Tatum 3",
            ) + medium.takeLast(2),
            texts(spurs(LARGE, live, now).view),
        )
    }

    @Test
    fun spursAfterAGame() {
        val now = at(Calendar.NOVEMBER, 29, 18, 0)
        assertEquals(listOf("Final · Won", "112–104", "vs Celtics"), texts(spurs(SMALL, final, now).view))
        val medium = listOf("Spurs", "16–4", "Final · Won", "112–104", "Celtics", "12–7", "NBA TV · DAZN", "Frost Bank Center")
        assertEquals(medium, texts(spurs(MEDIUM, final, now).view))
        assertEquals(
            medium.dropLast(2) + listOf(
                "1", "2", "3", "4", "T",
                "SAS", "30", "25", "28", "29", "112",
                "BOS", "26", "27", "24", "27", "104",
                "Points", "V. Wembanyama 4", "P. George 5",
                "Rebounds", "D. Vassell 1", "J. Tatum 3",
            ) + medium.takeLast(2),
            texts(spurs(LARGE, final, now).view),
        )
    }

    @Test
    fun theLiveDotOnlyWhileTheGameIsOn() {
        for (size in WidgetSize.entries) {
            assertEquals(size.name, View.VISIBLE, spurs(size, live, at(Calendar.NOVEMBER, 29, 15, 15)).liveDot.visibility)
            assertEquals(size.name, View.GONE, spurs(size, pregame, at(Calendar.NOVEMBER, 29, 14, 30)).liveDot.visibility)
            assertEquals(size.name, View.GONE, spurs(size, final, at(Calendar.NOVEMBER, 29, 18, 0)).liveDot.visibility)
        }
    }

    @Test
    fun overtimeGetsAColumn() {
        val ot = finalGame.copy(
            period = 5,
            spurs = finalGame.spurs.copy(score = 120, quarters = listOf(30, 25, 28, 21, 16)),
            opponent = finalGame.opponent.copy(score = 118, quarters = listOf(26, 27, 24, 27, 14)),
        )
        val face = SpursFace.of(afterTipOff, null, ot, at(Calendar.NOVEMBER, 29, 18, 0), chicago)!!
        val shown = texts(spurs(LARGE, face, at(Calendar.NOVEMBER, 29, 18, 0)).view)
        assertTrue(shown.joinToString(), shown.containsAll(listOf("OT", "16", "14", "120", "118")))
        assertEquals(listOf("1", "2", "3", "4", "OT", "T"), shown.subList(shown.indexOf("1"), shown.indexOf("T") + 1))
    }

    @Test
    fun noTvYetSaysSo() {
        val face = pregame.copy(watch = "", watchList = emptyList())
        assertTrue(texts(spurs(MEDIUM, face, at(Calendar.NOVEMBER, 29, 14, 30)).view).contains("TV not announced"))
        assertEquals("vs Celtics", texts(spurs(SMALL, face, at(Calendar.NOVEMBER, 29, 14, 30)).view).last())
    }

    @Test
    fun eachIsItsSizesGlass() {
        for (size in WidgetSize.entries) {
            for (glass in listOf(weather(size).view, spurs(size, live, 0L).view)) {
                assertArrayEquals(FloatArray(4) { 21 * dp }, glass.continuousRadii, 0.01f)
                assertEquals((14 * dp).toInt(), glass.paddingLeft)
                assertEquals((14 * dp).toInt(), glass.paddingTop)
                assertEquals((14 * dp).toInt(), glass.paddingRight)
                assertFalse(glass.isFocusable)
            }
        }
        assertEquals(SMALL, WeatherWidget(activity, SMALL).size)
        assertEquals(LARGE, SpursWidget(activity, LARGE).size)
    }

    @Test
    fun boundToWidgetDataTheyShowWhatItHas() {
        val data = WidgetData.of(activity).apply { now = { at(Calendar.NOVEMBER, 29, 14, 30) } }
        val weather = WeatherWidget(activity, MEDIUM)
        val spurs = SpursWidget(activity, LARGE)
        assertFalse("nothing kept yet", weather.bind(data))
        assertFalse(spurs.bind(data))
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        WidgetData.worker = Executor { it.run() }
        WidgetData.main = Executor { it.run() }
        WidgetData.get = { url ->
            when {
                url.startsWith("https://api.open-meteo.com/") -> fixture("openmeteo_sa_full.json").toByteArray()
                url.endsWith("/teams/sa") -> fixture("espn_sa_pregame.json").toByteArray()
                url.endsWith("/teams/sa/schedule") -> fixture("espn_sa_schedule.json").toByteArray()
                url.endsWith("/standings") -> fixture("espn_standings_west.json").toByteArray()
                url.endsWith("/teams/bos") -> fixture("espn_bos.json").toByteArray()
                url.endsWith(".png") -> png
                else -> throw java.io.IOException("no answer for $url")
            }
        }
        data.start(this)
        assertTrue(weather.bind(data))
        assertTrue(spurs.bind(data))
        assertEquals("65°", weather.temperatureText)
        assertEquals("3:00", spurs.bigText)
        assertTrue("the next three games, from the schedule", texts(spurs.view).containsAll(listOf("Bucks", "Raptors", "Mavericks")))
        data.stop(this)
    }

    /** Every TextView in [view] showing [text]. */
    private fun textViews(view: View, text: String): List<TextView> = when (view) {
        is TextView -> listOf(view).filter { it.text.toString() == text }
        is ViewGroup -> (0 until view.childCount).flatMap { textViews(view.getChildAt(it), text) }
        else -> emptyList()
    }

    @Test
    fun withNothingFreshAWidgetSaysItsNameAndUpdating() {
        val data = WidgetData.of(activity).apply { now = { halfPastThree } }
        for (size in WidgetSize.entries) {
            val weather = WeatherWidget(activity, size)
            assertFalse(weather.bind(data))
            assertEquals(size.name, listOf("San Antonio", "Updating…"), texts(weather.view))
            assertEquals("San Antonio, Updating…", weather.view.contentDescription)
            val spurs = SpursWidget(activity, size)
            assertFalse(spurs.bind(data))
            assertEquals(size.name, listOf("Spurs", "Updating…"), texts(spurs.view))
        }
    }

    @Test
    fun updatingIsInTheWidgetsOwnTypeInTheSecondaryGrey() {
        val data = WidgetData.of(activity).apply { now = { halfPastThree } }
        val sp = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 1f, activity.resources.displayMetrics)
        for ((size, words) in listOf(SMALL to 9.5f, MEDIUM to 10f, LARGE to 10f)) {
            val weather = WeatherWidget(activity, size).apply { bind(data) }
            val updating = textViews(weather.view, "Updating…").single()
            assertEquals(WIDGET_SECONDARY, updating.currentTextColor)
            assertEquals(size.name, words * sp, updating.textSize, 0.01f)
            val name = textViews(weather.view, "San Antonio").single()
            assertEquals(WIDGET_TEXT, name.currentTextColor)
            assertEquals(11 * sp, name.textSize, 0.01f)
        }
    }

    @Test
    fun updatingGoesOnceThereIsSomethingToShow() {
        val data = WidgetData.of(activity).apply { now = { halfPastThree } }
        val weather = WeatherWidget(activity, MEDIUM).apply { bind(data) }
        weather.show(forecast, Weather.SAN_ANTONIO, halfPastThree)
        assertEquals(weatherTop + hours, texts(weather.view))
        val now = at(Calendar.NOVEMBER, 29, 15, 15)
        val spurs = SpursWidget(activity, LARGE).apply { bind(data) }
        spurs.show(live, noLogo, upcoming)
        assertEquals(texts(spurs(LARGE, live, now).view), texts(spurs.view))
        // And back to Updating… if what it had goes stale.
        assertFalse(spurs.bind(data))
        assertEquals(listOf("Spurs", "Updating…"), texts(spurs.view))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aBigScoreShrinksToFitASmallWidget() {
        val big = finalGame.copy(spurs = finalGame.spurs.copy(score = 148), opponent = finalGame.opponent.copy(score = 140))
        val face = SpursFace.of(afterTipOff, null, big, at(Calendar.NOVEMBER, 29, 18, 0), chicago)!!
        for (size in WidgetSize.entries) {
            val widget = spurs(size, face, 0L)
            val room = when (size) {
                SMALL -> (125 - 28) * dp
                else -> (274 - 28 - 2 * 52) * dp
            }
            val score = widget.bigView
            assertTrue("$size: ${score.paint.measureText("148–140")} in $room", score.paint.measureText("148–140") <= room)
        }
        // A score that fits keeps the mockup's size.
        assertEquals(29 * dp, spurs(SMALL, live, 0L).bigView.textSize, 0.5f)
    }

    @Test
    fun theNumbersAreTabularAsTheMockupsSetThem() {
        assertTrue(weather(MEDIUM).view.let { texts(it).isNotEmpty() })
        assertEquals("tnum", widgetText(activity, 10f).fontFeatureSettings)
    }

    @Test
    fun aGameWithNoLeadersYetLeavesThemOut() {
        val noLeaders = liveGame.copy(spurs = liveGame.spurs.copy(leaders = null), opponent = liveGame.opponent.copy(leaders = null))
        val face = SpursFace.of(afterTipOff, null, noLeaders, at(Calendar.NOVEMBER, 29, 15, 15), chicago)!!
        val shown = texts(spurs(LARGE, face, at(Calendar.NOVEMBER, 29, 15, 15)).view)
        assertFalse(shown.contains("Points"))
        assertNull(shown.firstOrNull { it.startsWith("V. Wembanyama") })
    }
}
