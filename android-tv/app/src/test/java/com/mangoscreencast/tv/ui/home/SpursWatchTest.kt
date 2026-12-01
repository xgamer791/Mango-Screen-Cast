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
    fun theTvsFeedBeforeTheMobileOne() {
        // DAZN's guide for Dec 2 (Raptors @ Spurs) lists the game twice, the second "(Mobile Optimized)".
        fun titled(event: String, title: String) =
            """{"EventId":"$event","Title":"$title","Type":"UpComing","Start":"2026-12-03T00:30:00Z",""" +
                """"EventStartTime":"2026-12-03T01:00:00Z","Contestants":[{"Title":"Toronto Raptors"},{"Title":"San Antonio Spurs"}]}"""
        val raptors = Calendar.getInstance(chicago).apply { clear(); set(2026, Calendar.DECEMBER, 2, 19, 0) }.timeInMillis
        val mobileFirst = guide(titled("1wquart2yby2u1r9chmpg45e8q", "Raptors @ Spurs (Mobile Optimized)"), titled("c6blmiezbdvh1gxaw260a32ju", "Raptors @ Spurs"))
        assertEquals("c6blmiezbdvh1gxaw260a32ju", SpursWatch.daznEvent(mobileFirst, raptors, "Raptors"))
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
    fun looksInTheNamedAppsOnTheTvThenInDazn() {
        val all = { _: String -> true }
        val dazn = SpursWatch.Candidate(SpursWatch.Streamer.DAZN, true)
        val daznToo = SpursWatch.Candidate(SpursWatch.Streamer.DAZN, false)
        val prime = SpursWatch.Candidate(SpursWatch.Streamer.PRIME_VIDEO, true)
        val peacock = SpursWatch.Candidate(SpursWatch.Streamer.PEACOCK, true)
        assertEquals(listOf(dazn), SpursWatch.candidates(listOf("DAZN"), all))
        assertEquals(listOf(dazn), SpursWatch.candidates(listOf("NBA TV", "DAZN"), all))
        assertEquals(listOf(prime, dazn), SpursWatch.candidates(listOf("Prime Video", "DAZN"), all))
        assertEquals(listOf(peacock, daznToo), SpursWatch.candidates(listOf("NBC"), all))
        assertEquals(listOf(peacock, daznToo), SpursWatch.candidates(listOf("NBCSN", "Peacock"), all))
        // ESPN hasn't named the Spurs' own broadcaster (Dec 2), or names only one Mango can't open: DAZN's guide is asked.
        assertEquals(listOf(daznToo), SpursWatch.candidates(emptyList(), all))
        assertEquals(listOf(daznToo), SpursWatch.candidates(listOf("NBA TV"), all))
        // ESPN's and ABC's games are in Disney+.
        val disney = SpursWatch.Candidate(SpursWatch.Streamer.DISNEY_PLUS, true)
        assertEquals(listOf(disney, daznToo), SpursWatch.candidates(listOf("ESPN", "ABC"), all))
        assertEquals(listOf(disney, daznToo), SpursWatch.candidates(listOf("ABC"), all))
        assertEquals(listOf(disney, dazn), SpursWatch.candidates(listOf("ESPN", "DAZN"), all))
        assertEquals(emptyList<SpursWatch.Candidate>(), SpursWatch.candidates(listOf("DAZN", "ESPN"), { false }))
        val noPeacock = { app: String -> app != SpursWatch.Streamer.PEACOCK.packageName }
        assertEquals(listOf(dazn), SpursWatch.candidates(listOf("NBC", "DAZN"), noPeacock))
        assertEquals(listOf(daznToo), SpursWatch.candidates(listOf("NBC"), noPeacock))
    }

    // Prime Video: primevideo.com's search for the Spurs (2026-11-30), cut down to an event's own fields.

    private val mavsTipOff = Calendar.getInstance(chicago).apply { clear(); set(2026, Calendar.DECEMBER, 4, 20, 30) }.timeInMillis

    private fun primeEvent(title: String, status: String, badge: String, detail: String) =
        """{"displayTitle":"$title","entityType":"EVENT","liveInfo":{"status":"$status","timeBadge":"$badge","venue":"x"},""" +
            """"link":{"analytics":{},"url":"/detail/$detail?ref_=atv_sr_fle_c_sr81ad55_1_8"},"title":"$title","titleID":"B0HQ3CKRCQ"}"""

    private fun primePage(vararg events: String) =
        """<html><body><script id="dv-web-page-hydration-data" data-testid="hydration-data" type="application/json">""" +
            """{"init":{"path":"/search","preparations":{"body":{"containers":[{"containerType":"StandardCarousel",""" +
            """"entities":[${events.joinToString(",")}]}]}}}}</script></body></html>"""

    @Test
    fun readsPrimeVideosDetailIdAsItsGti() {
        assertEquals("amzn1.dv.gti.9afe22b0-f678-4caf-aaa0-d01792134275", SpursWatch.primeGti("0OBXYRC4BHW8ASNSAGN4U0BALX"))
        assertNull(SpursWatch.primeGti("B0HQ3CKRCQ"))
        assertNull(SpursWatch.primeGti("not-an-id"))
    }

    @Test
    fun findsTheGameOnPrimeVideo() {
        val page = primePage(
            primeEvent("Spurs vs. Trail Blazers", "ENDED", "Wed, Nov 25", "0M782A8EPYSUS7L12Q2EBJK388"),
            primeEvent("Spurs vs. Mavericks", "UPCOMING", "Fri, Dec 4 9:30 PM EST", "0OBXYRC4BHW8ASNSAGN4U0BALX"),
        )
        assertEquals("amzn1.dv.gti.9afe22b0-f678-4caf-aaa0-d01792134275", SpursWatch.primeGame(page, mavsTipOff, "Mavericks", chicago))
        // The Spurs' event on the game's day, even named otherwise ("Mavs").
        assertEquals("amzn1.dv.gti.9afe22b0-f678-4caf-aaa0-d01792134275", SpursWatch.primeGame(page, mavsTipOff, "Dallas", chicago))
        assertNull(SpursWatch.primeGame(page, mavsTipOff + 7 * 24 * 60 * 60_000L, "Mavericks", chicago))
        assertNull(SpursWatch.primeGame(page, mavsTipOff - 9 * 24 * 60 * 60_000L, "Trail Blazers", chicago))
        assertNull(SpursWatch.primeGame("<html>none</html>", mavsTipOff, "Mavericks", chicago))
    }

    @Test
    fun theGameNamedBeforeAnotherOnTheSameDay() {
        // primevideo.com lists every Spurs game (NBA League Pass's too); the one naming the opponent comes first.
        val page = primePage(
            primeEvent("Raptors vs. Spurs", "UPCOMING", "Fri, Dec 4 7:27 PM EST", "0R16ED430ESHI1TFGYKYUT829H"),
            primeEvent("Spurs vs. Mavericks", "UPCOMING", "Fri, Dec 4 9:30 PM EST", "0OBXYRC4BHW8ASNSAGN4U0BALX"),
        )
        assertEquals("amzn1.dv.gti.9afe22b0-f678-4caf-aaa0-d01792134275", SpursWatch.primeGame(page, mavsTipOff, "Mavericks", chicago))
    }

    @Test
    fun searchesPrimeVideoForThePhrase() {
        assertEquals("https://www.primevideo.com/search/?phrase=Spurs%20Trail%20Blazers", SpursWatch.primeSearchUrl("Spurs Trail Blazers"))
    }

    @Test
    fun aPrimeVideoGameOnNowIsTheOne() {
        val page = primePage(primeEvent("Spurs vs. Mavericks", "LIVE", "LIVE", "0OBXYRC4BHW8ASNSAGN4U0BALX"))
        assertEquals("amzn1.dv.gti.9afe22b0-f678-4caf-aaa0-d01792134275", SpursWatch.primeGame(page, mavsTipOff, "Mavericks", chicago))
    }

    // Peacock: peacocktv.com's NBA page (2026-11-30), its rows a string of JSON in Next.js's data, cut down.

    private val cavsTipOff = Calendar.getInstance(chicago).apply { clear(); set(2026, Calendar.DECEMBER, 15, 19, 0) }.timeInMillis

    private fun sle(title: String, start: Long, contentId: String, slug: String) =
        """{"type":"ASSET/SLE","title":"$title","url":"$slug","slug":"$slug","displayStartTime":$start,""" +
            """"formats":{"HD":{"eventStage":"UPCOMING","contentId":"$contentId","availability":{"available":true,"mediaType":"SLE"}}}}"""

    private fun peacockPage(vararg rows: String): String {
        val inner = org.json.JSONObject().put("items", org.json.JSONArray(rows.map { org.json.JSONObject(it) })).toString()
        val data = org.json.JSONObject().put("props", org.json.JSONObject().put("pageProps", org.json.JSONObject().put("rails", inner)))
        return """<html><script id="__NEXT_DATA__" type="application/json">$data</script></html>"""
    }

    @Test
    fun findsTheGameOnPeacock() {
        val page = peacockPage(
            sle("76ers vs. Magic", cavsTipOff, "PCKSLE:b16be475-1c03-41f9-91d1-bf85ef1931ad:704a5dc4-f2d9-4b69-b00d-326ab3e04cbf", "/sports/76ers-vs.-magic/x"),
            sle("Spurs vs. Cavaliers", cavsTipOff - 60 * 60_000L,
                "PCKSLE:564ecaf8-abef-4ca0-bd68-286696271ea2:22fb3ab0-e4ec-4eba-a66f-cff39782ca2d",
                "/sports/spurs-vs.-cavaliers/0f134195-8ef5-380a-b819-ec2a11f3c873"),
        )
        assertEquals(
            SpursWatch.PeacockEvent(
                "PCKSLE:564ecaf8-abef-4ca0-bd68-286696271ea2:22fb3ab0-e4ec-4eba-a66f-cff39782ca2d",
                "/sports/spurs-vs.-cavaliers/0f134195-8ef5-380a-b819-ec2a11f3c873",
            ),
            SpursWatch.peacockGame(page, cavsTipOff, "Cavaliers"),
        )
        // The Spurs' event near the tip-off, even named otherwise ("Cavs").
        assertEquals("/sports/spurs-vs.-cavaliers/0f134195-8ef5-380a-b819-ec2a11f3c873", SpursWatch.peacockGame(page, cavsTipOff, "Cleveland")?.slug)
        assertNull(SpursWatch.peacockGame(page, cavsTipOff + 24 * 60 * 60_000L, "Cavaliers"))
        assertNull(SpursWatch.peacockGame("<html></html>", cavsTipOff, "Cavaliers"))
    }

    // Disney+: disneyplus.com's Live page (2026-11-30), its rows (Slider) of cards, cut down; an NBA game in place of
    // the college ones it had.

    private fun card(title: String, entity: String) =
        """{"_type":"ImageCard","_id":"x","title":"$title","url":"/browse/$entity","aspectRatio":1.78,"itemInfoBlock":"AA=="}"""

    private fun row(name: String, vararg cards: String) =
        """{"_type":"Slider","_id":"r","children":[${cards.joinToString(",")}],"title":{"_type":"Text","as":"h2","children":"$name"}}"""

    private fun disneyPage(vararg rows: String) =
        """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"page":{"items":[""" +
            """{"_type":"SetGroup","loadingStrategy":"lazy","items":[${rows.joinToString(",")}]}]}}}}</script></html>"""

    @Test
    fun findsTheGameOnDisneyPlus() {
        val page = disneyPage(
            row("Replays", card("Spurs vs. Knicks", "entity-00157909-6069-41ea-a6a2-92a1eebcbb58")),
            row("Upcoming",
                card("Villanova vs. Temple", "entity-637741f1-a933-455f-8cd1-0ea01b6028c6"),
                card("Spurs vs. Knicks", "entity-60d1b600-5dee-470c-96cb-89e42a1b7911")),
        )
        assertEquals("entity-60d1b600-5dee-470c-96cb-89e42a1b7911", SpursWatch.disneyGame(page, "Knicks"))
        // Named otherwise ("NY"), still the Spurs' game.
        assertEquals("entity-60d1b600-5dee-470c-96cb-89e42a1b7911", SpursWatch.disneyGame(page, "New York"))
    }

    @Test
    fun notAReplayNorAFilm() {
        val page = disneyPage(
            row("Replays", card("Spurs vs. Knicks", "entity-00157909-6069-41ea-a6a2-92a1eebcbb58")),
            row("Films and Series", card("The Spurs Way", "entity-0f8484c1-702e-4fa6-b7b9-0fa6c6e28e6d")),
        )
        assertNull(SpursWatch.disneyGame(page, "Knicks"))
        assertNull(SpursWatch.disneyGame("<html></html>", "Knicks"))
    }

    @Test
    fun theOpponentsGameFirstOnDisneyPlus() {
        val page = disneyPage(row("Upcoming",
            card("Spurs vs. Lakers", "entity-49f4605e-47bc-4e48-abac-e9e99dec164d"),
            card("Knicks @ Spurs", "entity-0e4c6475-fa19-42f3-a047-5af80324c405")))
        assertEquals("entity-0e4c6475-fa19-42f3-a047-5af80324c405", SpursWatch.disneyGame(page, "Knicks"))
    }
}
