package com.mangoscreencast.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Holding the Spurs widget: which app streams the game, and the game's event in DAZN's guide (tiles as DAZN's guide
 * gave them on 2026-11-30, the Spurs at the Bucks at 7 PM Central, cut down to what's read).
 */
class SpursWatchTest {
    private val chicago = TimeZone.getTimeZone("America/Chicago")
    private val tipOff = Calendar.getInstance(chicago).apply { clear(); set(2026, Calendar.NOVEMBER, 30, 19, 0) }.timeInMillis

    private fun tile(event: String, type: String, start: String, eventStart: String?, vararg contestants: String) =
        """{"EventId":"$event","Type":"$type","Start":"$start",""" +
            (if (eventStart != null) """"EventStartTime":"$eventStart",""" else "") +
            """"Contestants":[${contestants.joinToString(",") { """{"Title":"$it"}""" }}]}"""

    private fun guide(vararg tiles: String) = """{"Id":"en-us-2026-11-30","Tiles":[${tiles.joinToString(",")}]}"""

    private val game = tile("c9namqvtxsj01dbnn07rg2lsr", "UpComing", "2026-12-01T00:30:00Z", "2026-12-01T01:00:00Z",
        "Milwaukee Bucks", "San Antonio Spurs")

    @Test
    fun findsTheGameInDaznsGuide() {
        val json = guide(
            tile("57edcadqrcnal4gp0ckt4l9sx", "Live", "2024-05-23T10:00:00Z", null),
            tile("1dnd0oh287gww1b3sh3nw92az8", "CatchUp", "2026-11-30T18:00:00Z", "2026-11-30T18:00:00Z"),
            game,
            tile("aruba", "UpComing", "2026-12-01T00:30:00Z", "2026-12-01T00:30:00Z", "River Plate Aruba", "La Fama"),
        )
        assertEquals("c9namqvtxsj01dbnn07rg2lsr", SpursWatch.daznEvent(json, tipOff, "Bucks"))
    }

    @Test
    fun theGameItselfBeforeAnotherSpursTile() {
        val json = guide(
            tile("earlier", "CatchUp", "2026-11-30T17:00:00Z", "2026-11-30T17:00:00Z", "San Antonio Spurs", "Boston Celtics"),
            tile("replay", "CatchUp", "2026-12-01T01:00:00Z", "2026-12-01T01:00:00Z", "San Antonio Spurs", "Milwaukee Bucks"),
            game,
        )
        assertEquals("c9namqvtxsj01dbnn07rg2lsr", SpursWatch.daznEvent(json, tipOff, "Bucks"))
    }

    @Test
    fun noneWithoutTheSpursNearTipOff() {
        assertNull(SpursWatch.daznEvent(guide(tile("x", "Live", "2026-11-30T23:00:00Z", null, "Chile", "Dominican Republic")), tipOff, "Bucks"))
        val tomorrow = tipOff + 24 * 60 * 60_000L
        assertNull(SpursWatch.daznEvent(guide(game), tomorrow, "Bucks"))
        assertNull(SpursWatch.daznEvent("""{"Id":"en-us-2026-11-30"}""", tipOff, "Bucks"))
    }

    @Test
    fun asksForTheGamesDayInTheSpursZone() {
        assertEquals(
            "https://epg.discovery.indazn.com/ca/v6/Epg?date=2026-11-30&country=us&languageCode=en&openBrowse=true" +
                "&timeZoneOffset=-360&zones=sas_sp",
            SpursWatch.daznGuideUrl(tipOff, chicago),
        )
    }

    @Test
    fun picksTheFirstBroadcasterWhoseAppIsOnTheTv() {
        val all = { _: String -> true }
        assertEquals(SpursWatch.Streamer.DAZN, SpursWatch.pick(listOf("DAZN"), all))
        assertEquals(SpursWatch.Streamer.DAZN, SpursWatch.pick(listOf("NBA TV", "DAZN"), all))
        assertNull(SpursWatch.pick(listOf("DAZN"), { false }))
        assertNull(SpursWatch.pick(listOf("ESPN", "ABC"), all))
        assertNull(SpursWatch.pick(emptyList(), all))
    }
}
