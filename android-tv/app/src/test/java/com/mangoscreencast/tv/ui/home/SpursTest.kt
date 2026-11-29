package com.mangoscreencast.tv.ui.home

import org.junit.Assert.assertEquals
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * ESPN's Spurs feeds (saved 2026-11-29 before tip-off against Boston, and during it), read as the Spurs widget and
 * page show them: the team feed, the game's own feed with its quarters and leaders, the team's schedule and the
 * standings.
 */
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

    @Test
    fun eachSidesQuarterScoresFromTheGamesOwnFeed() {
        val game = Spurs.parseEvent(fixture("espn_event_live.json"))!!
        assertEquals(listOf(7), game.spurs.quarters)
        assertEquals(listOf(10), game.opponent.quarters)
    }

    @Test
    fun overtimeIsAQuarterScoreToo() {
        val event = JSONObject(fixture("espn_event_live.json"))
        val spurs = event.getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors").getJSONObject(0)
        spurs.put("linescores", JSONArray((1..5).map { JSONObject().put("value", 20.0 + it).put("displayValue", "${20 + it}").put("period", it) }))
        assertEquals(listOf(21, 22, 23, 24, 25), Spurs.parseEvent(event.toString())!!.spurs.quarters)
    }

    @Test
    fun eachSidesLeadersFromTheGamesOwnFeed() {
        val game = Spurs.parseEvent(fixture("espn_event_live.json"))!!
        val spurs = game.spurs.leaders!!
        assertEquals(Spurs.Leader("V. Wembanyama", 4), spurs.points)
        assertEquals(Spurs.Leader("D. Vassell", 1), spurs.rebounds)
        assertEquals(Spurs.Leader("S. Castle", 1), spurs.assists)
        val celtics = game.opponent.leaders!!
        assertEquals(Spurs.Leader("P. George", 5), celtics.points)
        assertEquals(Spurs.Leader("J. Tatum", 3), celtics.rebounds)
        assertEquals(Spurs.Leader("D. White", 2), celtics.assists)
    }

    @Test
    fun beforeTipOffNoQuartersOrLeaders() {
        val game = Spurs.parseTeam(fixture("espn_sa_pregame.json")).game!!
        assertTrue(game.spurs.quarters.isEmpty())
        assertTrue(game.opponent.quarters.isEmpty())
        assertNull(game.spurs.leaders)
        assertNull(game.opponent.leaders)
    }

    @Test
    fun theNextFiveGamesAfterTipOff() {
        // During the Celtics game (3:45 PM): it's under way, so the next five start with Milwaukee.
        val next = Spurs.parseSchedule(fixture("espn_sa_schedule.json"), after = at(Calendar.NOVEMBER, 29, 15, 45), count = 5)
        assertEquals(listOf("401910066", "401910088", "401909451", "401910102", "401910115"), next.map { it.id })
        assertEquals(
            Spurs.Upcoming(
                id = "401910066",
                start = at(Calendar.NOVEMBER, 30, 19, 0),
                opponent = Spurs.Side("MIL", "Bucks", "https://a.espncdn.com/i/teamlogos/nba/500-dark/mil.png", null),
                spursHome = false,
                watch = listOf("DAZN"),
            ),
            next[0],
        )
        assertEquals(listOf("MIL", "TOR", "DAL", "LAC", "CLE"), next.map { it.opponent.abbreviation })
        assertEquals(listOf("Bucks", "Raptors", "Mavericks", "Clippers", "Cavaliers"), next.map { it.opponent.name })
        assertEquals(listOf(false, true, false, true, false), next.map { it.spursHome })
        assertEquals(
            listOf(
                at(Calendar.NOVEMBER, 30, 19, 0), at(Calendar.DECEMBER, 2, 19, 0), at(Calendar.DECEMBER, 4, 20, 30),
                at(Calendar.DECEMBER, 13, 18, 0), at(Calendar.DECEMBER, 15, 19, 0),
            ),
            next.map { it.start },
        )
        // Toronto at home has no channel yet; the Clippers' own ClipperVision isn't the Spurs'.
        assertEquals(listOf(listOf("DAZN"), emptyList(), listOf("Prime Video", "DAZN"), listOf("DAZN"), listOf("NBC")), next.map { it.watch })
        assertEquals(listOf("Mon Nov 30", "Wed Dec 2", "Fri Dec 4", "Sun Dec 13", "Tue Dec 15"), next.map { Spurs.dateWords(it.start, chicago) })
    }

    @Test
    fun beforeTipOffTodaysGameIsTheFirstOfTheNext() {
        val next = Spurs.parseSchedule(fixture("espn_sa_schedule.json"), after = at(Calendar.NOVEMBER, 29, 14, 30), count = 3)
        assertEquals(listOf("BOS", "MIL", "TOR"), next.map { it.opponent.abbreviation })
        assertEquals(true, next[0].spursHome)
        assertEquals(listOf("NBA TV", "DAZN"), next[0].watch)
        assertEquals("https://a.espncdn.com/i/teamlogos/nba/500-dark/bos.png", next[0].opponent.logo)
    }

    @Test
    fun theScheduleRunsOut() {
        val schedule = fixture("espn_sa_schedule.json")
        assertEquals(listOf("CHI"), Spurs.parseSchedule(schedule, after = at(Calendar.DECEMBER, 17, 12, 0), count = 5).map { it.opponent.abbreviation })
        assertTrue(Spurs.parseSchedule(schedule, after = at(Calendar.DECEMBER, 25, 12, 0), count = 5).isEmpty())
    }

    @Test
    fun theWestByWinPercentage() {
        val west = Spurs.parseWestStandings(fixture("espn_standings_west.json"))
        assertEquals(15, west.size)
        assertEquals((1..15).toList(), west.map { it.rank })
        assertEquals(
            listOf("SA", "LAL", "HOU", "MEM", "MIN", "POR", "DEN", "DAL", "GS", "OKC", "PHX", "NO", "LAC", "UTAH", "SAC"),
            west.map { it.abbreviation },
        )
        assertEquals(Spurs.Standing(1, "SA", "Spurs", 16, 4, "–", "https://a.espncdn.com/i/teamlogos/nba/500-dark/sa.png"), west[0])
        assertEquals(Spurs.Standing(2, "LAL", "Lakers", 15, 4, "0.5", "https://a.espncdn.com/i/teamlogos/nba/500-dark/lal.png"), west[1])
        assertEquals(Spurs.Standing(6, "POR", "Trail Blazers", 13, 6, "2.5", "https://a.espncdn.com/i/teamlogos/nba/500-dark/por.png"), west[5])
        assertEquals(Spurs.Standing(7, "DEN", "Nuggets", 11, 6, "3.5", "https://a.espncdn.com/i/teamlogos/nba/500-dark/den.png"), west[6])
        assertEquals(Spurs.Standing(8, "DAL", "Mavericks", 12, 7, "3.5", "https://a.espncdn.com/i/teamlogos/nba/500-dark/dal.png"), west[7])
        assertEquals(Spurs.Standing(15, "SAC", "Kings", 2, 16, "13", "https://a.espncdn.com/i/teamlogos/nba/500-dark/sac.png"), west[14])
        assertEquals(
            listOf("Spurs", "Lakers", "Rockets", "Grizzlies", "Timberwolves", "Trail Blazers", "Nuggets", "Mavericks"),
            west.take(8).map { it.name },
        )
        assertEquals(listOf(16, 15, 15, 15, 14, 13, 11, 12), west.take(8).map { it.wins })
        assertEquals(listOf(4, 4, 5, 5, 6, 6, 6, 7), west.take(8).map { it.losses })
        assertEquals(listOf("–", "0.5", "1", "1", "2", "2.5", "3.5", "3.5"), west.take(8).map { it.gamesBehind })
    }

    @Test
    fun tiesGoByEspnsSeedNotTheFeedsOrder() {
        // Houston and Memphis are both .750, Oklahoma City and Phoenix both .500: ESPN seeds Houston and OKC first.
        val root = JSONObject(fixture("espn_standings_west.json"))
        val standings = root.getJSONArray("children").getJSONObject(0).getJSONObject("standings")
        val entries = standings.getJSONArray("entries")
        standings.put("entries", JSONArray((entries.length() - 1 downTo 0).map { entries.get(it) }))
        val west = Spurs.parseWestStandings(root.toString())
        assertEquals(listOf("HOU", "MEM"), west.subList(2, 4).map { it.abbreviation })
        assertEquals(listOf("OKC", "PHX"), west.subList(9, 11).map { it.abbreviation })
    }

    @Test
    fun theWestWhereverItIsAmongTheConferences() {
        // ESPN's full answer has the East first.
        val root = JSONObject(fixture("espn_standings_west.json"))
        val westChild = root.getJSONArray("children").getJSONObject(0)
        val east = JSONObject(westChild.toString()).put("name", "Eastern Conference").put("abbreviation", "East")
        east.getJSONObject("standings").put("entries", JSONArray())
        root.put("children", JSONArray().put(east).put(westChild))
        val west = Spurs.parseWestStandings(root.toString())
        assertEquals(15, west.size)
        assertEquals("SA", west[0].abbreviation)
        assertTrue(Spurs.parseWestStandings(JSONObject().put("children", JSONArray().put(east)).toString()).isEmpty())
    }

    @Test
    fun theNbasThreeLettersForATeam() {
        // ESPN shortens a few; the line score uses the league's own three letters.
        assertEquals("SAS", Spurs.tricode("SA"))
        assertEquals("BOS", Spurs.tricode("BOS"))
        assertEquals(listOf("GSW", "NYK", "NOP", "UTA", "WAS"), listOf("GS", "NY", "NO", "UTAH", "WSH").map(Spurs::tricode))
    }

    @Test
    fun theScheduleAndStandingsAddresses() {
        assertEquals("https://site.api.espn.com/apis/site/v2/sports/basketball/nba/teams/sa/schedule", Spurs.scheduleUrl("SA"))
        assertEquals("https://site.api.espn.com/apis/v2/sports/basketball/nba/standings", Spurs.STANDINGS_URL)
    }
}
