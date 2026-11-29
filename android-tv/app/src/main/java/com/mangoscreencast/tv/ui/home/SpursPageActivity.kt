package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.FontRes
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.home.PageLay.Companion.MATCH

/**
 * The Spurs widget's full-screen page (SpursPageActivity), laid out as spurs-full.png, Apple Sports' game page: on
 * the left the two sides large (logo, name, record, the Spurs' place in the West) facing each other across the
 * score with the live dot and the clock, or before the game its day and tip-off time; under them where to watch
 * and the arena; the quarters (a line score with the total); and once the game's on, its leaders in points,
 * rebounds and assists. On the right the next five games with where to watch each, and the West's first eight,
 * the Spurs' row lit.
 */
class SpursPage(private val context: Context) {
    private val lay = PageLay(context)

    /** The page: its two columns across the screen, inside the mockup's margins. */
    val view = lay.row(Gravity.NO_GRAVITY).apply {
        setPadding(lay.px(48f), lay.px(36f), lay.px(48f), lay.px(32f))
    }

    /** The left column: the game (tests). */
    internal val game = lay.column()

    /** The game's quarters and leaders; the next games and the West (tests). */
    internal val lineScore = lay.column()
    internal val leaders = lay.column()
    internal val nextGames = lay.column()
    internal val west = lay.column()

    /** The West's rows, best first (tests). */
    internal val westRows = mutableListOf<View>()

    /** The dot before the clock while the game is in play (tests). */
    internal val liveDot = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(WIDGET_LIVE)
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val leadersRule = lay.rule(13f, 11f)

    init {
        view.addView(game, lay.at(0f, MATCH, weight = 1f))
        view.addView(lay.column().apply {
            addView(nextGames, lay.at(MATCH))
            addView(west, lay.at(MATCH))
        }, lay.at(RIGHT_DP, MATCH, start = GAP_DP))
    }

    /**
     * Shows [face] with the games coming up ([upcoming], the one shown left out) and the West ([standings], best
     * first); [logo] gives a team's logo by its abbreviation.
     */
    fun show(face: SpursFace, upcoming: List<Spurs.Upcoming>, standings: List<Spurs.Standing>, logo: (String) -> Bitmap?) {
        game.removeAllViews()
        lineScore.removeAllViews()
        leaders.removeAllViews()
        nextGames.removeAllViews()
        west.removeAllViews()
        westRows.clear()
        (liveDot.parent as? LinearLayout)?.removeView(liveDot)
        val place = standings.firstOrNull { it.abbreviation == face.spurs.abbreviation }?.rank
        game.addView(lay.row().apply {
            addView(side(face.spurs, face.spursRecord, place, logo), lay.at(SIDE_DP))
            addView(middle(face), lay.at(0f, weight = 1f))
            addView(side(face.opponent, face.opponentRecord, null, logo), lay.at(SIDE_DP))
        }, lay.at(MATCH))
        game.addView(watchRow(face), lay.at(top = 13f).apply { gravity = Gravity.CENTER_HORIZONTAL })
        game.addView(lay.rule(17f, 13f))
        showLineScore(face, logo)
        game.addView(lineScore, lay.at(MATCH))
        game.addView(leadersRule)
        showLeaders(face, logo)
        game.addView(leaders, lay.at(MATCH))
        leadersRule.visibility = leaders.visibility
        showNextGames(upcoming.filter { it.id != face.id }.take(NEXT_GAMES), logo)
        showWest(standings.take(WEST_SHOWN), logo)
        (west.layoutParams as LinearLayout.LayoutParams).topMargin = if (nextGames.visibility == View.VISIBLE) lay.px(17f) else 0
        view.contentDescription = listOf(face.spurs.name, face.opponent.name, face.top, listOfNotNull(face.big, face.small).joinToString(" "), face.watch)
            .filter { it.isNotEmpty() }.joinToString(", ")
    }

    /** A side: its logo large, its name, its record (and for the Spurs their place in the West, when there's room). */
    private fun side(side: Spurs.Side, record: String, place: Int?, logo: (String) -> Bitmap?) = lay.column(Gravity.CENTER_HORIZONTAL).apply {
        addView(lay.logo(logo(side.abbreviation)), lay.at(75f, 75f))
        addView(lay.text(17f, R.font.inter_display_semibold, words = side.name), lay.at(top = 5f))
        val words = lay.text(13f, color = WIDGET_SECONDARY)
        val full = withPlace(record, place)
        words.text = if (words.paint.measureText(full) <= lay.px(SIDE_DP)) full else record
        addView(words, lay.at(top = 5f))
    }

    /** Between the sides: a small line (the live dot and the clock, the day, or the result) over one large thing. */
    private fun middle(face: SpursFace) = lay.column(Gravity.CENTER_HORIZONTAL).apply {
        val pre = face.state == Spurs.State.PRE
        addView(lay.row().apply {
            if (face.state == Spurs.State.LIVE) addView(liveDot, lay.at(8f, 8f, end = 6f))
            addView(lay.text(15f, R.font.inter_display_semibold, if (pre) WIDGET_SECONDARY else WIDGET_TEXT, face.top), lay.at())
        }, lay.at())
        liveDot.visibility = if (face.state == Spurs.State.LIVE) View.VISIBLE else View.GONE
        val big = lay.row(Gravity.NO_GRAVITY).apply { isBaselineAligned = true }
        val parts = if (pre) {
            listOf(bigText(face.big, BIG_PRE_SP), lay.text(MERIDIEM_SP, R.font.inter_display_semibold, words = face.small.orEmpty()))
        } else {
            listOf(
                bigText("${face.spurs.score ?: 0}", BIG_SP),
                bigText("–", BIG_SP, R.font.inter_display_regular, WIDGET_SECONDARY),
                bigText("${face.opponent.score ?: 0}", BIG_SP),
            )
        }
        fit(parts, if (pre) 1 else parts.size)
        parts.forEachIndexed { i, part -> big.addView(part, lay.at(start = if (pre && i == 1) 4f else 0f)) }
        addView(big, lay.cut(lay.at(top = 5f), parts[0], 0.95f))
    }

    private fun bigText(words: String, size: Float, @FontRes font: Int = R.font.inter_display_medium, color: Int = WIDGET_TEXT) =
        lay.text(size, font, color, words, spacing = -0.03f)

    /**
     * The large thing smaller when it doesn't fit between the sides (a triple-digit score): the first [scaled] of
     * [parts] are made smaller together until all of them fit.
     */
    private fun fit(parts: List<TextView>, scaled: Int) {
        val screen = context.resources.displayMetrics.let { it.widthPixels / it.density }
        val room = lay.px(screen - 2 * 48f - RIGHT_DP - GAP_DP - 2 * SIDE_DP) - lay.px(4f)
        // Type doesn't scale quite in proportion (its hinting), so it's measured again until it fits.
        repeat(6) {
            val width = parts.sumOf { it.paint.measureText(it.text.toString()).toDouble() }.toFloat()
            if (width <= room) return
            val unscaled = parts.drop(scaled).sumOf { it.paint.measureText(it.text.toString()).toDouble() }.toFloat()
            val share = (room - unscaled) / (width - unscaled)
            for (part in parts.take(scaled)) part.setTextSize(TypedValue.COMPLEX_UNIT_PX, part.textSize * share - 0.5f)
        }
    }

    /** Where to watch (or that no channel's been announced yet) and the arena, under the sides. */
    private fun watchRow(face: SpursFace) = lay.row().apply {
        addView(lay.icon(R.drawable.ic_lucide_tv), lay.at(15f, 15f))
        addView(lay.text(13f, words = face.watch.ifEmpty { NO_TV }), lay.at(start = 6f))
        if (face.venue.isNotEmpty()) {
            addView(lay.icon(R.drawable.ic_lucide_map_pin, WIDGET_SECONDARY), lay.at(14f, 14f, start = 18f))
            addView(lay.text(13f, color = WIDGET_SECONDARY, words = face.venue), lay.at(start = 6f))
        }
    }

    /**
     * Each side's score by quarter (overtimes after), "–" for those still to come, and the total; before the game
     * every one's still to come.
     */
    private fun showLineScore(face: SpursFace, logo: (String) -> Bitmap?) {
        val pre = face.state == Spurs.State.PRE
        val periods = maxOf(4, face.spurs.quarters.size, face.opponent.quarters.size)
        val labels = (1..periods).map { if (it <= 4) "Q$it" else if (it == 5) "OT" else "${it - 4}OT" } + "Total"
        lineScore.addView(lay.row().apply {
            addView(View(context), lay.at(0f, 0f, weight = TEAM_WEIGHT))
            for (label in labels) addView(lay.text(11f, color = WIDGET_SECONDARY, words = label, gravity = Gravity.CENTER_HORIZONTAL), lay.at(0f, weight = 1f))
        }, lay.at(MATCH))
        for (side in listOf(face.spurs, face.opponent)) {
            lineScore.addView(lay.row().apply {
                addView(lay.row().apply {
                    addView(lay.logo(logo(side.abbreviation)), lay.at(20f, 20f, end = 4f))
                    addView(lay.text(14f, R.font.inter_display_semibold, words = side.name), lay.at())
                }, lay.at(0f, weight = TEAM_WEIGHT))
                for (i in 0 until periods) {
                    val score = side.quarters.getOrNull(i)
                    addView(number(score?.toString() ?: "–", if (score == null) WIDGET_SECONDARY else WIDGET_TEXT), lay.at(0f, weight = 1f))
                }
                addView(
                    if (pre) number("–", WIDGET_SECONDARY) else number("${side.score ?: 0}", WIDGET_TEXT, R.font.inter_display_semibold),
                    lay.at(0f, weight = 1f),
                )
            }, lay.at(MATCH, 20f, top = 8f))
        }
    }

    private fun number(words: String, color: Int, @FontRes font: Int = R.font.inter_display_medium) =
        lay.text(14f, font, color, words, Gravity.CENTER_HORIZONTAL)

    /** The game's leaders in points, rebounds and assists: the Spurs' in a column, then the opponent's. */
    private fun showLeaders(face: SpursFace, logo: (String) -> Bitmap?) {
        val ours = face.spurs.leaders
        val theirs = face.opponent.leaders
        leaders.visibility = if (face.state == Spurs.State.PRE || (ours == null && theirs == null)) View.GONE else View.VISIBLE
        if (leaders.visibility != View.VISIBLE) return
        leaders.addView(lay.row().apply {
            addView(lay.text(13f, color = WIDGET_SECONDARY, words = "Leaders"), lay.at(LEADER_LABEL_DP))
            for (side in listOf(face.spurs, face.opponent)) {
                addView(lay.row().apply {
                    addView(lay.logo(logo(side.abbreviation)), lay.at(15f, 15f, end = 5f))
                    addView(lay.text(13f, words = side.name), lay.at())
                }, lay.at(0f, weight = 1f))
            }
        }, lay.at(MATCH))
        val counts = listOf<Pair<String, (Spurs.Leaders) -> Spurs.Leader?>>(
            "Points" to { it.points }, "Rebounds" to { it.rebounds }, "Assists" to { it.assists },
        )
        for ((label, pick) in counts) {
            val us = ours?.let(pick)
            val them = theirs?.let(pick)
            if (us == null && them == null) continue
            leaders.addView(lay.row().apply {
                addView(lay.text(13f, color = WIDGET_SECONDARY, words = label), lay.at(LEADER_LABEL_DP))
                addView(leader(us), lay.at(0f, weight = 1f))
                addView(leader(them), lay.at(0f, weight = 1f))
            }, lay.at(MATCH, top = 8f))
        }
    }

    /** A leader: the player's short name, and the number in semibold. */
    private fun leader(leader: Spurs.Leader?) = lay.row().apply {
        if (leader == null) {
            addView(lay.text(13f, color = WIDGET_SECONDARY, words = "–"), lay.at())
            return@apply
        }
        val name = lay.text(13f, words = leader.player)
        addView(name, lay.at())
        addView(lay.text(13f, R.font.inter_display_semibold, words = "${leader.value}"), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = name.paint.measureText(" ").toInt() })
    }

    /** The games after this one: the day, home or away, the opponent with its logo, and the tip-off over where to watch. */
    private fun showNextGames(games: List<Spurs.Upcoming>, logo: (String) -> Bitmap?) {
        nextGames.visibility = if (games.isEmpty()) View.GONE else View.VISIBLE
        if (games.isEmpty()) return
        nextGames.addView(lay.text(12f, R.font.inter_display_semibold, WIDGET_SECONDARY, "Next games"), lay.at())
        for (game in games) {
            val (time, meridiem) = Spurs.timeWords(game.start, WidgetData.ZONE)
            nextGames.addView(lay.row().apply {
                addView(lay.text(GAME_SP, color = WIDGET_SECONDARY, words = Spurs.dateWords(game.start, WidgetData.ZONE)), lay.at(100f))
                addView(lay.text(GAME_SP, color = WIDGET_SECONDARY, words = if (game.spursHome) "vs" else "at"), lay.at(13f))
                addView(lay.logo(logo(game.opponent.abbreviation)), lay.at(18f, 18f, start = 6f))
                addView(lay.text(GAME_SP, words = game.opponent.name), lay.at(0f, weight = 1f, start = 6f))
                addView(lay.column(Gravity.END).apply {
                    addView(lay.text(GAME_SP, words = "$time $meridiem"), lay.at())
                    addView(lay.text(9.5f, color = WIDGET_SECONDARY, words = game.watch.joinToString(" · ").ifEmpty { NO_TV }), lay.at())
                }, lay.at(start = 6f))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, lay.px(GAME_ROW_DP) - lay.hairline()))
            nextGames.addView(lay.rule(0f, 0f, GAME_RULE))
        }
    }

    /** The Western Conference's first eight: place, logo and name, wins and losses, games behind; the Spurs' row lit. */
    private fun showWest(standings: List<Spurs.Standing>, logo: (String) -> Bitmap?) {
        west.visibility = if (standings.isEmpty()) View.GONE else View.VISIBLE
        if (standings.isEmpty()) return
        west.addView(lay.text(12f, R.font.inter_display_semibold, WIDGET_SECONDARY, "Western Conference"), lay.at())
        for (team in standings) {
            val spurs = team.abbreviation == Spurs.ABBREVIATION
            val font = if (spurs) R.font.inter_display_semibold else R.font.inter_display_medium
            val row = lay.row().apply {
                setPadding(lay.px(6f), 0, lay.px(6f), 0)
                if (spurs) background = GradientDrawable().apply {
                    setColor(LIT_ROW)
                    cornerRadius = lay.px(6f).toFloat()
                }
                addView(lay.text(12f, font, WIDGET_SECONDARY, "${team.rank}"), lay.at(20f))
                addView(lay.logo(logo(team.abbreviation)), lay.at(15f, 15f))
                addView(lay.text(12f, font, words = team.name), lay.at(0f, weight = 1f, start = 6f))
                addView(lay.text(12f, font, words = "${team.wins}–${team.losses}", gravity = Gravity.END), lay.at(45f))
                addView(lay.text(12f, font, WIDGET_SECONDARY, team.gamesBehind, Gravity.END), lay.at(30f))
            }
            westRows += row
            west.addView(row, lay.at(MATCH, 22f))
        }
    }

    internal companion object {
        const val NO_TV = "TV not announced"
        const val NEXT_GAMES = 5
        const val WEST_SHOWN = 8

        /** The columns: the right one 320 dp, 48 dp from the left; each side of the score 120 dp. */
        const val RIGHT_DP = 320f
        const val GAP_DP = 48f
        const val SIDE_DP = 120f

        /** The score during and after the game; the tip-off time before it, and its meridiem. */
        const val BIG_SP = 88f
        const val BIG_PRE_SP = 82f
        const val MERIDIEM_SP = 28f

        /** The line score's team column against each number's (the mockup's 1.6fr to 1fr). */
        const val TEAM_WEIGHT = 1.6f

        /** The leaders' label column. */
        const val LEADER_LABEL_DP = 95f

        /** A game coming up: its row and words, and the hairline under it (#DADFE7 at 22%). */
        const val GAME_ROW_DP = 31f
        const val GAME_SP = 12.5f
        const val GAME_RULE = 0x38DADFE7

        /** The Spurs' row in the West: white at 14%, as the mockup lights it. */
        const val LIT_ROW = 0x24FFFFFF

        /** A record with the Spurs' place in the West after it: "16–4 · 1st in West". */
        fun withPlace(record: String, place: Int?) = if (place == null) record else "$record · ${ordinal(place)} in West"

        fun ordinal(n: Int): String {
            val suffix = if (n % 100 in 11..13) "th" else when (n % 10) {
                1 -> "st"
                2 -> "nd"
                3 -> "rd"
                else -> "th"
            }
            return "$n$suffix"
        }
    }
}

/**
 * The Spurs page, opened by OK on the Spurs widget: what WidgetData has, drawn again when the game, the games
 * coming up, the West or the logos kept for them change (in a game, as its score and clock do).
 */
class SpursPageActivity : WidgetPageActivity<SpursPageActivity.Shown>() {
    /** What the page shows: the game, the games after it, the West's first eight and their logos as kept. */
    data class Shown(val face: SpursFace, val upcoming: List<Spurs.Upcoming>, val west: List<Spurs.Standing>, val logos: List<Bitmap?>)

    override val name: String get() = "Spurs"

    override fun shown(): Shown? {
        val face = data.spurs ?: return null
        val upcoming = data.upcoming(WidgetData.SCHEDULE_KEPT).filter { it.id != face.id }.take(SpursPage.NEXT_GAMES)
        val west = data.west.take(SpursPage.WEST_SHOWN)
        val teams = listOf(face.spurs.abbreviation, face.opponent.abbreviation) + upcoming.map { it.opponent.abbreviation } + west.map { it.abbreviation }
        return Shown(face, upcoming, west, teams.map(data::logo))
    }

    override fun make(shown: Shown): View = SpursPage(this).apply { show(shown.face, shown.upcoming, shown.west, data::logo) }.view
}
