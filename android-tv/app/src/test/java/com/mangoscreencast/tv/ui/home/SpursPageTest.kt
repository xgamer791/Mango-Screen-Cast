package com.mangoscreencast.tv.ui.home

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.widget.TextView
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.home.PageAnswers.Companion.shown
import com.mangoscreencast.tv.ui.home.PageAnswers.Companion.texts
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Calendar

/**
 * The Spurs page, from ESPN's saved answers (the Spurs and the Celtics, 2026-11-29): the two sides before, during and
 * after the game, its quarters and leaders, the next five games and the West's first eight as spurs-full.png lays
 * them out; and the page as WidgetData's user: what it shows, "Updating…" without a fresh game, and drawn again
 * only when what it shows changes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class SpursPageTest {
    private val answers = PageAnswers()
    private val chicago = answers.chicago
    private fun at(hour: Int, minute: Int) = answers.at(Calendar.NOVEMBER, 29, hour, minute)
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    private val pregame = SpursFace.of(Spurs.parseTeam(answers.fixture("espn_sa_pregame.json")), "12–7", null, at(14, 30), chicago)!!
    private val liveGame = Spurs.parseEvent(answers.fixture("espn_event_live.json"))!!
    private val afterTipOff = Spurs.parseTeam(answers.fixture("espn_sa_after_tipoff.json"))
    private val live = SpursFace.of(afterTipOff, null, liveGame, at(15, 15), chicago)!!
    private val finalGame = liveGame.copy(
        state = Spurs.State.FINAL, statusName = "STATUS_FINAL", period = 4, clock = "0.0",
        spurs = liveGame.spurs.copy(score = 112, quarters = listOf(30, 25, 28, 29)),
        opponent = liveGame.opponent.copy(score = 104, quarters = listOf(26, 27, 24, 27)),
    )
    private val final = SpursFace.of(afterTipOff, null, finalGame, at(18, 0), chicago)!!
    private val upcoming = Spurs.parseSchedule(answers.fixture("espn_sa_schedule.json"), at(14, 30), WidgetData.SCHEDULE_KEPT)
    private val standings = Spurs.parseWestStandings(answers.fixture("espn_standings_west.json"))
    private val noLogo: (String) -> Bitmap? = { null }

    @After
    fun reset() = WidgetData.reset()

    private fun page(face: SpursFace) = SpursPage(activity).apply { show(face, upcoming, standings, noLogo) }

    private fun open() = Robolectric.buildActivity(SpursPageActivity::class.java).setup()

    private val quartersToCome = listOf("–", "–", "–")

    @Test
    fun duringTheGameTheSidesTheScoreWithTheLiveDotAndClockAndWhereToWatch() {
        val page = page(live)
        assertEquals(
            listOf("Spurs", "16–4 · 1st in West", "Q1 8:25", "7", "–", "10", "Celtics", "12–7", "NBA TV · DAZN", "Frost Bank Center"),
            texts(page.game).takeWhile { it != "Q1" },
        )
        assertEquals(View.VISIBLE, page.liveDot.visibility)
        assertEquals(WIDGET_LIVE, ((page.liveDot.background as GradientDrawable).color!!.defaultColor))
    }

    @Test
    fun duringTheGameItsQuartersAndLeaders() {
        val page = page(live)
        assertEquals(
            listOf("Q1", "Q2", "Q3", "Q4", "Total", "Spurs", "7") + quartersToCome + listOf("7", "Celtics", "10") + quartersToCome + "10",
            texts(page.lineScore),
        )
        assertEquals(
            listOf(
                "Leaders", "Spurs", "Celtics",
                "Points", "V. Wembanyama", "4", "P. George", "5",
                "Rebounds", "D. Vassell", "1", "J. Tatum", "3",
                "Assists", "S. Castle", "1", "D. White", "2",
            ),
            texts(page.leaders),
        )
    }

    @Test
    fun beforeTheGameTheTipOffDayAndTimeAndNoLeadersYet() {
        val page = page(pregame)
        assertEquals(
            listOf("Spurs", "16–4 · 1st in West", "Today", "3:00", "PM", "Celtics", "12–7", "NBA TV · DAZN", "Frost Bank Center"),
            texts(page.game).takeWhile { it != "Q1" },
        )
        assertEquals(View.GONE, page.liveDot.visibility)
        // The quarters wait for the game, as a scoreboard's do; there are no leaders yet.
        assertEquals(
            listOf("Q1", "Q2", "Q3", "Q4", "Total", "Spurs") + List(5) { "–" } + "Celtics" + List(5) { "–" },
            texts(page.lineScore),
        )
        assertEquals(emptyList<String>(), texts(page.leaders))
    }

    @Test
    fun afterTheGameTheResultAndEveryQuarter() {
        val page = page(final)
        assertEquals(listOf("Spurs", "16–4 · 1st in West", "Final · Won", "112", "–", "104", "Celtics", "12–7"), texts(page.game).take(8))
        assertEquals(View.GONE, page.liveDot.visibility)
        assertEquals(
            listOf("Q1", "Q2", "Q3", "Q4", "Total", "Spurs", "30", "25", "28", "29", "112", "Celtics", "26", "27", "24", "27", "104"),
            texts(page.lineScore),
        )
        assertTrue(texts(page.leaders).contains("Assists"))
    }

    @Test
    fun overtimeGetsItsColumn() {
        val ot = finalGame.copy(
            period = 5,
            spurs = finalGame.spurs.copy(score = 120, quarters = listOf(30, 25, 28, 21, 16)),
            opponent = finalGame.opponent.copy(score = 118, quarters = listOf(26, 27, 24, 27, 14)),
        )
        val face = SpursFace.of(afterTipOff, null, ot, at(18, 0), chicago)!!
        assertEquals(listOf("Q1", "Q2", "Q3", "Q4", "OT", "Total"), texts(page(face).lineScore).take(6))
    }

    @Test
    fun aLeaderNotNamedYetIsADash() {
        val leaders = liveGame.spurs.leaders!!.copy(assists = null)
        val face = live.copy(spurs = live.spurs.copy(leaders = leaders))
        val shown = texts(page(face).leaders)
        assertEquals(listOf("Assists", "–", "D. White", "2"), shown.subList(shown.indexOf("Assists"), shown.size))
    }

    @Test
    fun theNextFiveGamesWithTheirChannels() {
        assertEquals(
            listOf(
                "Next games",
                "Mon Nov 30", "at", "Bucks", "7:00 PM", "DAZN",
                "Wed Dec 2", "vs", "Raptors", "7:00 PM", "TV not announced",
                "Fri Dec 4", "at", "Mavericks", "8:30 PM", "Prime Video · DAZN",
                "Sun Dec 13", "vs", "Clippers", "6:00 PM", "DAZN",
                "Tue Dec 15", "at", "Cavaliers", "7:00 PM", "NBC",
            ),
            texts(page(pregame).nextGames),
        )
    }

    @Test
    fun theWestsFirstEightWithTheSpursRowLit() {
        val page = page(live)
        assertEquals(
            listOf(
                "Western Conference",
                "1", "Spurs", "16–4", "–", "2", "Lakers", "15–4", "0.5", "3", "Rockets", "15–5", "1", "4", "Grizzlies", "15–5", "1",
                "5", "Timberwolves", "14–6", "2", "6", "Trail Blazers", "13–6", "2.5", "7", "Nuggets", "11–6", "3.5", "8", "Mavericks", "12–7", "3.5",
            ),
            texts(page.west),
        )
        val rows = page.westRows
        assertEquals(8, rows.size)
        assertNotNull("the Spurs' row is lit", rows[0].background)
        assertTrue(rows.drop(1).all { it.background == null })
    }

    @Test
    fun withTheSpursOutOfTheTopEightNoRowIsLitAndTheirRecordHasNoPlace() {
        val behind = standings.filter { it.abbreviation != Spurs.ABBREVIATION }
        val page = SpursPage(activity).apply { show(live, upcoming, behind, noLogo) }
        assertTrue(page.westRows.all { it.background == null })
        assertEquals("16–4", texts(page.game)[1])
    }

    @Test
    fun withoutTheScheduleOrTheStandingsTheirPartsAreLeftOut() {
        val page = SpursPage(activity).apply { show(live, emptyList(), emptyList(), noLogo) }
        assertEquals(View.GONE, page.nextGames.visibility)
        assertEquals(View.GONE, page.west.visibility)
    }

    @Test
    fun withNoTvYetItSaysSo() {
        val face = pregame.copy(watch = "", watchList = emptyList())
        assertTrue(texts(page(face).game).contains("TV not announced"))
    }

    @Test
    fun itOpensOnWhatWidgetDataHas() {
        answers.install()
        val shown = texts(open().get().findViewById(R.id.widget_page))
        assertTrue(shown.joinToString(), shown.containsAll(listOf("Spurs", "Today", "3:00", "Celtics", "Next games", "Bucks", "Western Conference", "Lakers")))
        assertFalse(shown.contains(WidgetPageActivity.UPDATING))
    }

    @Test
    fun withoutAFreshGameItSaysUpdating() {
        answers.online = false
        answers.install()
        val root = open().get().findViewById<View>(R.id.widget_page)
        assertEquals(listOf("Spurs", WidgetPageActivity.UPDATING), texts(root))
        val updating = shown(root).filterIsInstance<TextView>().first { it.text == WidgetPageActivity.UPDATING }
        assertEquals(WIDGET_SECONDARY, updating.currentTextColor)
    }

    @Test
    fun itsOneOfWidgetDatasUsersOnlyWhileInFront() {
        val data = answers.install()
        val controller = open()
        assertTrue(data.running)
        controller.pause().stop()
        assertFalse(data.running)
    }

    @Test
    fun itsDrawnAgainOnlyWhenTheGameOrItsRowsChange() {
        val data = answers.install()
        answers.clock = at(14, 50)
        val page = open().get()
        assertEquals(1, page.draws)
        answers.clock += 60_000L
        data.tickNow()
        page.redraw()
        assertEquals("nothing new", 1, page.draws)
        // Tip-off: the game is on, and the page shows it.
        answers.clock = at(15, 15)
        data.tickNow()
        assertEquals(2, page.draws)
        assertTrue(texts(page.findViewById(R.id.widget_page)).containsAll(listOf("Q1 8:25", "7", "10")))
        // The weather changes and the game, asked again, hasn't: the page isn't drawn again.
        answers.weather = JSONObject(answers.weather).apply { getJSONObject("current").put("temperature_2m", 70.2) }.toString()
        answers.clock = at(15, 25)
        data.tickNow()
        assertEquals(70, data.forecast?.temperature)
        assertEquals(2, page.draws)
    }

    @Test
    fun backReturnsHome() {
        answers.install()
        val page = open().get()
        @Suppress("DEPRECATION")
        page.onBackPressed()
        assertTrue(page.isFinishing)
    }

    @Test
    fun itsOnMangosGlassPageUnderTheThemesVeil() {
        answers.install()
        val background = open().get().findViewById<View>(R.id.widget_page).background as LayerDrawable
        assertEquals(GlassTheme.LIGHT_PAGE_SHADE, (background.getDrawable(1) as ColorDrawable).color)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun everythingFitsTheScreenEvenABigFinalInOvertime() {
        val big = finalGame.copy(
            period = 6,
            spurs = finalGame.spurs.copy(score = 148, quarters = listOf(30, 35, 28, 29, 14, 12)),
            opponent = finalGame.opponent.copy(score = 146, quarters = listOf(36, 27, 24, 27, 14, 18)),
        )
        for (face in listOf(pregame, live, SpursFace.of(afterTipOff, null, big, at(18, 0), chicago)!!)) {
            val page = SpursPage(activity).apply { show(face, upcoming, standings, noLogo) }
            page.view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
            page.view.layout(0, 0, 1920, 1080)
            for (text in shown(page.view).filterIsInstance<TextView>()) {
                assertEquals("${face.top}: \"${text.text}\" is cut short", 0, text.layout?.getEllipsisCount(0) ?: 0)
                assertTrue("${face.top}: \"${text.text}\" fits its room", text.paint.measureText(text.text.toString()) <= text.width + 1)
            }
            val bottom = shown(page.view).maxOf { v -> IntArray(2).also { v.getLocationInWindow(it) }[1] + v.height }
            assertTrue("${face.top}: on the screen ($bottom)", bottom <= 1080)
        }
    }

    @Test
    fun theSpursPlaceInTheWestInWords() {
        assertEquals("16–4", SpursPage.withPlace("16–4", null))
        assertEquals("16–4 · 1st in West", SpursPage.withPlace("16–4", 1))
        assertEquals("9–12 · 2nd in West", SpursPage.withPlace("9–12", 2))
        assertEquals("3rd", SpursPage.ordinal(3))
        assertEquals("11th", SpursPage.ordinal(11))
        assertEquals("12th", SpursPage.ordinal(12))
    }
}
