package com.mangoscreencast.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** ESPN's Spurs feed (saved 2026-11-29 before tip-off against Boston), read as the Spurs widget shows it. */
class SpursTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource("home/$name")!!.readText()
    private val chicago = TimeZone.getTimeZone("America/Chicago")
    private fun at(month: Int, day: Int, hour: Int, minute: Int) =
        Calendar.getInstance(chicago).apply { clear(); set(2026, month, day, hour, minute) }.timeInMillis

    @Test
    fun readsTheNextGame() {
        val team = Spurs.parseTeam(fixture("espn_sa_pregame.json"))
        assertEquals("16–4", team.record)
        val game = team.game!!
        assertEquals(Spurs.State.PRE, game.state)
        assertEquals(at(Calendar.NOVEMBER, 29, 15, 0), game.start)
        assertEquals("Spurs", game.spurs.name)
        assertEquals("Celtics", game.opponent.name)
        assertEquals("BOS", game.opponent.abbreviation)
        assertEquals("https://a.espncdn.com/i/teamlogos/nba/500-dark/bos.png", game.opponent.logo)
        assertEquals("https://a.espncdn.com/i/teamlogos/nba/500-dark/sa.png", game.spurs.logo)
        assertEquals(true, game.spursHome)
        assertEquals("Frost Bank Center", game.venue)
        assertNull(game.spurs.score)
    }

    @Test
    fun whereToWatchIsTheNationalOneAndTheSpursOwn() {
        assertEquals(listOf("NBA TV", "DAZN"), Spurs.parseTeam(fixture("espn_sa_pregame.json")).game!!.watch)
        // Away at Milwaukee: the Bucks' own (MyMi, Bucks App) aren't the Spurs'.
        val broadcasts = listOf("Home" to "MyMi", "Home" to "Bucks App", "Away" to "DAZN SAS")
        assertEquals(listOf("DAZN"), Spurs.whereToWatch(broadcasts, spursHome = false))
    }

    @Test
    fun theOpponentsRecordFromItsOwnFeed() {
        assertEquals("12–7", Spurs.parseRecord(fixture("espn_bos.json")))
    }

    @Test
    fun theDayInWords() {
        val start = at(Calendar.NOVEMBER, 29, 15, 0)
        assertEquals("Today", Spurs.dayWords(start, at(Calendar.NOVEMBER, 29, 9, 0), chicago))
        assertEquals("Tomorrow", Spurs.dayWords(start, at(Calendar.NOVEMBER, 28, 22, 0), chicago))
        assertEquals("Sun", Spurs.dayWords(start, at(Calendar.NOVEMBER, 26, 12, 0), chicago))
        assertEquals("Nov 29", Spurs.dayWords(start, at(Calendar.NOVEMBER, 20, 12, 0), chicago))
    }

    @Test
    fun theTimeAndItsMeridiem() {
        assertEquals("3:00" to "PM", Spurs.timeWords(at(Calendar.NOVEMBER, 29, 15, 0), chicago))
        assertEquals("7:30" to "PM", Spurs.timeWords(at(Calendar.NOVEMBER, 30, 19, 30), chicago))
        assertEquals("11:00" to "AM", Spurs.timeWords(at(Calendar.DECEMBER, 25, 11, 0), chicago))
    }

    @Test
    fun theGameInPlayInWords() {
        assertEquals("Q3 4:12", Spurs.liveWords(period = 3, clock = "4:12", statusName = "STATUS_IN_PROGRESS"))
        assertEquals("OT 2:01", Spurs.liveWords(period = 5, clock = "2:01", statusName = "STATUS_IN_PROGRESS"))
        assertEquals("2OT 0:30", Spurs.liveWords(period = 6, clock = "0:30", statusName = "STATUS_IN_PROGRESS"))
        assertEquals("Halftime", Spurs.liveWords(period = 2, clock = "0.0", statusName = "STATUS_HALFTIME"))
        assertEquals("End Q1", Spurs.liveWords(period = 1, clock = "0.0", statusName = "STATUS_END_PERIOD"))
    }

    @Test
    fun aFinalSaysWhoWon() {
        assertEquals("Final · Won", Spurs.finalWords(spurs = 99, opponent = 96))
        assertEquals("Final · Lost", Spurs.finalWords(spurs = 90, opponent = 101))
    }

    @Test
    fun aGameInPlayFromItsOwnFeed() {
        // ESPN's team feed moves on to the next game at tip-off; the game's own feed has it in play.
        val game = Spurs.parseEvent(fixture("espn_event_live.json"))!!
        assertEquals("401910052", game.id)
        assertEquals(Spurs.State.LIVE, game.state)
        assertEquals(1, game.period)
        assertEquals("8:25", game.clock)
        assertEquals(7, game.spurs.score)
        assertEquals("BOS", game.opponent.abbreviation)
        assertEquals(10, game.opponent.score)
        assertEquals("16–4", game.spursRecord)
        assertEquals("12–7", game.opponentRecord)
        assertEquals(listOf("NBA TV", "DAZN"), game.watch)
        assertEquals("https://a.espncdn.com/i/teamlogos/nba/500-dark/bos.png", game.opponent.logo)
    }

    @Test
    fun theTeamFeedAfterTipOffIsTheNextGameAndTodaysGameIsOnTheScoreboard() {
        assertEquals("401910066", Spurs.parseTeam(fixture("espn_sa_after_tipoff.json")).game!!.id)
        assertEquals("401910052", Spurs.findInScoreboard(fixture("espn_scoreboard_live_sa_only.json")))
        assertEquals(null, Spurs.parseEvent(fixture("espn_sa_pregame.json")))
    }
}
