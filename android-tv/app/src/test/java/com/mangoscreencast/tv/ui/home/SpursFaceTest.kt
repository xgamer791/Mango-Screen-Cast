package com.mangoscreencast.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** What the Spurs widget shows: before the game, during it, and its result until 6 the next morning. */
class SpursFaceTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource("home/$name")!!.readText()
    private val chicago = TimeZone.getTimeZone("America/Chicago")
    private fun at(month: Int, day: Int, hour: Int, minute: Int) =
        Calendar.getInstance(chicago).apply { clear(); set(2026, month, day, hour, minute) }.timeInMillis
    private val team = Spurs.parseTeam(fixture("espn_sa_pregame.json"))
    private val game = team.game!!

    @Test
    fun beforeTheGameItsDayAndTime() {
        val face = SpursFace.of(team, "12–7", lastPlayed = null, now = at(Calendar.NOVEMBER, 29, 14, 30), zone = chicago)!!
        assertEquals("Spurs", face.spurs.name)
        assertEquals("16–4", face.spursRecord)
        assertEquals("Celtics", face.opponent.name)
        assertEquals("12–7", face.opponentRecord)
        assertEquals("Today", face.top)
        assertEquals("3:00", face.big)
        assertEquals("PM", face.small)
        assertEquals("NBA TV · DAZN", face.watch)
        assertEquals("Frost Bank Center", face.venue)
    }

    @Test
    fun duringTheGameTheScoreAndTheClock() {
        val live = game.copy(
            state = Spurs.State.LIVE, statusName = "STATUS_IN_PROGRESS", period = 3, clock = "4:12",
            spurs = game.spurs.copy(score = 81), opponent = game.opponent.copy(score = 77),
        )
        val face = SpursFace.of(team.copy(game = live), "12–7", lastPlayed = null, now = at(Calendar.NOVEMBER, 29, 16, 10), zone = chicago)!!
        assertEquals("Q3 4:12", face.top)
        assertEquals("81–77", face.big)
        assertNull(face.small)
    }

    @Test
    fun theResultStaysUntilSixTheNextMorningThenTheNextGame() {
        val played = game.copy(
            state = Spurs.State.FINAL, spurs = game.spurs.copy(score = 112), opponent = game.opponent.copy(score = 104),
        )
        val next = game.copy(id = "next", start = at(Calendar.NOVEMBER, 30, 19, 0), opponent = game.opponent.copy(name = "Bucks", abbreviation = "MIL"))
        val after = team.copy(game = next)
        val night = SpursFace.of(after, "3–18", lastPlayed = played, now = at(Calendar.NOVEMBER, 29, 23, 0), zone = chicago)!!
        assertEquals("Final · Won", night.top)
        assertEquals("112–104", night.big)
        assertEquals("Celtics", night.opponent.name)
        val morning = SpursFace.of(after, "3–18", lastPlayed = played, now = at(Calendar.NOVEMBER, 30, 6, 1), zone = chicago)!!
        assertEquals("Bucks", morning.opponent.name)
        assertEquals("Today", morning.top)
        assertEquals("7:00", morning.big)
    }

    @Test
    fun noGameNoWidget() {
        assertNull(SpursFace.of(team.copy(game = null), null, lastPlayed = null, now = 0L, zone = chicago))
    }

    @Test
    fun aGameInPlayIsShownOverTheNextOne() {
        val live = Spurs.parseEvent(fixture("espn_event_live.json"))!!
        val after = Spurs.parseTeam(fixture("espn_sa_after_tipoff.json"))
        val face = SpursFace.of(after, null, lastPlayed = live, now = at(Calendar.NOVEMBER, 29, 15, 15), zone = chicago)!!
        assertEquals("Q1 8:25", face.top)
        assertEquals("7–10", face.big)
        assertEquals("Celtics", face.opponent.name)
        assertEquals("12–7", face.opponentRecord)
    }

    @Test
    fun whichGameItIsAndWhereItsPlayed() {
        val before = SpursFace.of(team, "12–7", lastPlayed = null, now = at(Calendar.NOVEMBER, 29, 14, 30), zone = chicago)!!
        assertEquals(Spurs.State.PRE, before.state)
        assertEquals(game.id, before.id)
        assertEquals(at(Calendar.NOVEMBER, 29, 15, 0), before.start)
        assertEquals(true, before.spursHome)
        assertEquals(listOf("NBA TV", "DAZN"), before.watchList)
        val live = Spurs.parseEvent(fixture("espn_event_live.json"))!!
        val during = SpursFace.of(Spurs.parseTeam(fixture("espn_sa_after_tipoff.json")), null, lastPlayed = live, now = at(Calendar.NOVEMBER, 29, 15, 15), zone = chicago)!!
        assertEquals(Spurs.State.LIVE, during.state)
        assertEquals("401910052", during.id)
        val away = SpursFace.of(team.copy(game = game.copy(spursHome = false)), null, lastPlayed = null, now = at(Calendar.NOVEMBER, 29, 14, 30), zone = chicago)!!
        assertEquals(false, away.spursHome)
    }
}
