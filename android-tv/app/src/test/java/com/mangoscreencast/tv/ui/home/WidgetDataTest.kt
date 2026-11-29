package com.mangoscreencast.tv.ui.home

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.Executor

/**
 * What the widgets and their pages read: the weather and the Spurs from what Open-Meteo and ESPN answered, asked
 * when due and kept on the TV; the Spurs' schedule and the West once a day, kept as the rows shown.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class WidgetDataTest {
    private val chicago = TimeZone.getTimeZone("America/Chicago")
    private val twoThirty = Calendar.getInstance(chicago).apply { clear(); set(2026, Calendar.NOVEMBER, 29, 14, 30) }.timeInMillis
    private var clock = twoThirty
    private val tipOff = twoThirty + 30 * 60_000L
    private val asked = mutableListOf<String>()
    private var online = true
    private var weatherAnswer = "openmeteo_sa_full.json"
    private val app get() = RuntimeEnvironment.getApplication()

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("home/$name")!!.readBytes()
    private val png = ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    @Before
    fun answers() {
        WidgetData.worker = Executor { it.run() }
        WidgetData.main = Executor { it.run() }
        WidgetData.get = { url ->
            asked += url
            if (!online) throw java.io.IOException("offline")
            when {
                url.startsWith("https://api.open-meteo.com/") -> fixture(weatherAnswer)
                url.endsWith("/teams/sa") -> fixture(if (clock >= tipOff) "espn_sa_after_tipoff.json" else "espn_sa_pregame.json")
                url.endsWith("/teams/sa/schedule") -> fixture("espn_sa_schedule.json")
                url.endsWith("/standings") -> fixture("espn_standings_west.json")
                url.endsWith("/scoreboard/401910052") -> fixture("espn_event_live.json")
                url.contains("/scoreboard?dates=20261129") -> fixture("espn_scoreboard_live_sa_only.json")
                url.endsWith("/teams/mil") -> fixture("espn_bos.json")
                url.endsWith("/teams/bos") -> fixture("espn_bos.json")
                url.endsWith(".png") -> png
                else -> throw java.io.IOException("no answer for $url")
            }
        }
    }

    @After
    fun reset() = WidgetData.reset()

    private fun data() = WidgetData.of(app).apply { now = { clock } }

    @Test
    fun oneForTheWholeApp() {
        assertSame(WidgetData.of(app), WidgetData.of(app.applicationContext))
    }

    @Test
    fun theWeatherAndTheSpursFromTheirAnswers() {
        val d = data()
        d.start(this)
        val forecast = d.forecast!!
        assertEquals(65, forecast.temperature)
        assertEquals(55, forecast.feelsLike)
        assertEquals(listOf("Now", "4 PM", "5 PM", "6 PM", "7 PM", "8 PM"), forecast.nextHours(6).map { it.label })
        assertEquals(Weather.SAN_ANTONIO, d.place)
        val spurs = d.spurs!!
        assertEquals("Today", spurs.top)
        assertEquals("3:00", spurs.big)
        assertEquals("12–7", spurs.opponentRecord)
        assertTrue("the opponent's record asked for", asked.any { it.endsWith("/teams/bos") })
        assertNotNull("both teams' logos kept", d.logo("SA"))
        assertNotNull(d.logo("BOS"))
        d.stop(this)
    }

    @Test
    fun aWidgetTurnedOffIsntAskedFor() {
        HomeScreenSettings(app).weather = false
        data().start(this)
        assertFalse(asked.any { it.startsWith("https://api.open-meteo.com/") })
        assertTrue(asked.any { it.endsWith("/teams/sa") })
    }

    @Test
    fun whatsKeptIsThereAtOnceAndGoesWhenItsOld() {
        data().apply { start(this@WidgetDataTest); stop(this@WidgetDataTest) }
        WidgetData.forget()
        online = false
        val again = data()
        assertEquals("kept from before, there at once", 65, again.forecast?.temperature)
        assertEquals("3:00", again.spurs?.big)
        clock = twoThirty + 4 * 60 * 60_000L
        assertNull(again.forecast)
        assertNull(again.spurs)
    }

    @Test
    fun aSmallAnswerKeptByAnEarlierMangoIsAskedForAgainAtOnce() {
        // Mango before the widgets' sizes asked for no hours; its answer, kept, would leave the hours row empty.
        weatherAnswer = "openmeteo_sa.json"
        data().apply { start(this@WidgetDataTest); stop(this@WidgetDataTest) }
        WidgetData.forget()
        weatherAnswer = "openmeteo_sa_full.json"
        clock += 60_000L
        val first = asked.size
        val again = data()
        again.start(this)
        assertTrue(asked.drop(first).any { it.startsWith("https://api.open-meteo.com/") })
        assertEquals(12, again.forecast!!.nextHours(12).size)
        again.stop(this)
    }

    @Test
    fun askedOnlyWhenDue() {
        val d = data()
        d.start(this)
        val first = asked.size
        clock += 60_000L
        d.tickNow()
        assertEquals("nothing due a minute later", first, asked.size)
        clock += WidgetData.WEATHER_EVERY_MS
        d.tickNow()
        assertTrue(asked.drop(first).any { it.startsWith("https://api.open-meteo.com/") })
        d.stop(this)
    }

    @Test
    fun afterTipOffItFollowsTodaysGame() {
        val d = data()
        d.start(this)
        assertEquals("3:00", d.spurs!!.big)
        clock = tipOff + 15 * 60_000L
        d.tickNow()
        assertEquals("Q1 8:25", d.spurs!!.top)
        assertEquals("7–10", d.spurs!!.big)
        assertEquals(Spurs.State.LIVE, d.spurs!!.state)
        assertEquals("the game's own feed has its quarters", listOf(7), d.spurs!!.spurs.quarters)
        d.stop(this)
    }

    @Test
    fun turnedOnMidGameItFindsTodaysGameOnTheScoreboard() {
        clock = tipOff + 15 * 60_000L
        val d = data()
        d.start(this)
        assertTrue(asked.any { it.contains("/scoreboard?dates=20261129") })
        assertEquals("7–10", d.spurs!!.big)
        d.stop(this)
    }

    @Test
    fun atTipOffItLooksAtOnceNotHalfAnHourLater() {
        // Asked five minutes before tip-off: fresh, but the game's begun, so it's asked again at once.
        clock = tipOff - 5 * 60_000L
        val d = data()
        d.start(this)
        assertEquals("3:00", d.spurs!!.big)
        clock = tipOff + 2 * 60_000L
        d.tickNow()
        assertEquals("7–10", d.spurs!!.big)
        d.stop(this)
    }

    @Test
    fun theFirstLookOfTheDayFindsAGameInPlayEvenIfWhatsKeptIsFresh() {
        // What an older Mango kept a few minutes ago: the team feed already on the next game, no game for today known.
        app.getSharedPreferences("home_widgets", Context.MODE_PRIVATE).edit()
            .putString("spurs", String(fixture("espn_sa_after_tipoff.json")))
            .putLong("spurs_at", tipOff + 10 * 60_000L)
            .apply()
        clock = tipOff + 15 * 60_000L
        val d = data()
        d.start(this)
        assertEquals("7–10", d.spurs!!.big)
        d.stop(this)
    }

    @Test
    fun theGamesComingUpAndTheWest() {
        val d = data()
        d.start(this)
        assertEquals(listOf("BOS", "MIL", "TOR"), d.upcoming(3).map { it.opponent.abbreviation })
        assertEquals(listOf("NBA TV", "DAZN"), d.upcoming(1)[0].watch)
        assertEquals(15, d.west.size)
        assertEquals(Spurs.Standing(1, "SA", "Spurs", 16, 4, "–", "https://a.espncdn.com/i/teamlogos/nba/500-dark/sa.png"), d.west[0])
        // Once a game's begun it isn't coming up any more.
        clock = tipOff + 45 * 60_000L
        assertEquals(listOf("MIL", "TOR", "DAL", "LAC", "CLE"), d.upcoming(5).map { it.opponent.abbreviation })
        d.stop(this)
    }

    @Test
    fun theScheduleAndTheStandingsAreAskedOnceADay() {
        val d = data()
        d.start(this)
        assertEquals(1, asked.count { it.endsWith("/teams/sa/schedule") })
        assertEquals(1, asked.count { it.endsWith("/standings") })
        clock += WidgetData.SPURS_EVERY_MS
        d.tickNow()
        clock += 3 * 60 * 60_000L
        d.tickNow()
        assertEquals("not again the same day", 1, asked.count { it.endsWith("/teams/sa/schedule") })
        assertEquals(1, asked.count { it.endsWith("/standings") })
        clock = twoThirty + 24 * 60 * 60_000L
        d.tickNow()
        assertEquals("again the next day", 2, asked.count { it.endsWith("/teams/sa/schedule") })
        assertEquals(2, asked.count { it.endsWith("/standings") })
        d.stop(this)
    }

    @Test
    fun theScheduleAndTheStandingsAreKeptAsTheirRowsNotTheirAnswers() {
        data().apply { start(this@WidgetDataTest); stop(this@WidgetDataTest) }
        val kept = app.getSharedPreferences("home_widgets", Context.MODE_PRIVATE).all
        val schedule = String(fixture("espn_sa_schedule.json"))
        val standings = String(fixture("espn_standings_west.json"))
        assertFalse(kept.values.any { it == schedule || it == standings })
        assertTrue("every row kept is small", kept.filterKeys { it.startsWith("schedule") || it.startsWith("west") }.values.all { it.toString().length < 5_000 })
        WidgetData.forget()
        online = false
        val again = data()
        assertEquals(listOf("BOS", "MIL", "TOR"), again.upcoming(3).map { it.opponent.abbreviation })
        assertEquals(15, again.west.size)
        assertEquals(again.west, Spurs.parseWestStandings(standings))
    }

    @Test
    fun aFailedDailyAskIsTriedAgainLaterNotAtEveryTick() {
        online = false
        val d = data()
        d.start(this)
        assertEquals(1, asked.count { it.endsWith("/standings") })
        clock += WidgetData.TICK_MS
        d.tickNow()
        assertEquals(1, asked.count { it.endsWith("/standings") })
        online = true
        clock += WidgetData.SPURS_EVERY_MS
        d.tickNow()
        assertEquals(2, asked.count { it.endsWith("/standings") })
        assertEquals(15, d.west.size)
        d.stop(this)
    }

    @Test
    fun theLogosOfTheGamesComingUpAndTheWestAreKeptOnce() {
        val d = data()
        d.start(this)
        for (team in listOf("MIL", "TOR", "LAL", "SAC")) assertNotNull(team, d.logo(team))
        val logos = asked.count { it.endsWith(".png") }
        clock = twoThirty + 24 * 60 * 60_000L
        d.tickNow()
        assertEquals("each logo asked for once", logos, asked.count { it.endsWith(".png") })
        d.stop(this)
    }

    @Test
    fun listenersAreToldWhenSomethingChanges() {
        val d = data()
        var told = 0
        val listener = { told++ ; Unit }
        d.addListener(listener)
        d.start(this)
        assertTrue("told of the first answers", told >= 1)
        val after = told
        clock += 60_000L
        d.tickNow()
        assertEquals("nothing new, nothing told", after, told)
        // Hours later, offline: what's kept is too old to show, and that's a change too.
        online = false
        clock += 4 * 60 * 60_000L
        d.tickNow()
        assertEquals(after + 1, told)
        d.removeListener(listener)
        clock += 60 * 60_000L
        online = true
        d.tickNow()
        assertEquals(after + 1, told)
        d.stop(this)
    }

    @Test
    fun itKeepsAskingWhileAnyoneIsLooking() {
        val d = data()
        val home = Any()
        val page = Any()
        d.start(home)
        d.start(page)
        d.stop(home)
        assertTrue(d.running)
        d.stop(page)
        assertFalse(d.running)
    }
}
