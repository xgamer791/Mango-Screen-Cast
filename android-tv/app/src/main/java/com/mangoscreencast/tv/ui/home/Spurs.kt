package com.mangoscreencast.tv.ui.home

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * The Spurs widget's game: ESPN's public NBA team feed (about 20 KB, no account) read into what the widget
 * shows: the Spurs' next or current game, its state, the two sides, the arena, and where to watch it (the
 * national broadcaster and the Spurs' own, never the opponent's local one), with the words for its day,
 * time, play and result. For the Spurs page: a game's quarters and leaders, the games coming up, and the West.
 */
object Spurs {
    const val ABBREVIATION = "SA"

    /** ESPN's feed for a team, by its abbreviation (sa, bos…). */
    fun teamUrl(abbreviation: String) =
        "https://site.api.espn.com/apis/site/v2/sports/basketball/nba/teams/${abbreviation.lowercase(Locale.US)}"

    /** ESPN's feed for one game (about 13 KB): the team feed moves on to the next game at tip-off, this doesn't. */
    fun eventUrl(id: String) = "https://site.api.espn.com/apis/site/v2/sports/basketball/nba/scoreboard/$id"

    /** The league's games on a day (yyyyMMdd, about 180 KB): only to find a game Mango missed the tip-off of. */
    fun scoreboardUrl(day: String) = "https://site.api.espn.com/apis/site/v2/sports/basketball/nba/scoreboard?dates=$day"

    /** A team's whole season (about 1 MB): for the games coming up. */
    fun scheduleUrl(abbreviation: String) =
        "https://site.api.espn.com/apis/site/v2/sports/basketball/nba/teams/${abbreviation.lowercase(Locale.US)}/schedule"

    /** The league's standings, both conferences (about 165 KB). */
    const val STANDINGS_URL = "https://site.api.espn.com/apis/v2/sports/basketball/nba/standings"

    enum class State { PRE, LIVE, FINAL }

    /**
     * A side of a game: its abbreviation, its short name, its logo for dark backgrounds, its score once there is one,
     * and, once the game's on (its own feed or the scoreboard), its score in each quarter (overtimes after) and
     * its leaders.
     */
    data class Side(
        val abbreviation: String,
        val name: String,
        val logo: String?,
        val score: Int?,
        val quarters: List<Int> = emptyList(),
        val leaders: Leaders? = null,
    )

    /** A side's leader in one count: the player's short name ("V. Wembanyama") and the number. */
    data class Leader(val player: String, val value: Int)

    /** A side's leaders in points, rebounds and assists (each null until ESPN names one). */
    data class Leaders(val points: Leader?, val rebounds: Leader?, val assists: Leader?)

    /** A game coming up, from the team's schedule: when, against whom, home or away, and where to watch it. */
    data class Upcoming(val id: String, val start: Long, val opponent: Side, val spursHome: Boolean, val watch: List<String>)

    /**
     * A row of the conference's standings: its place, the team, its wins and losses, and how many games it's
     * behind the leader ("–" for the leader, "0.5", "3.5"…).
     */
    data class Standing(
        val rank: Int,
        val abbreviation: String,
        val name: String,
        val wins: Int,
        val losses: Int,
        val gamesBehind: String,
        val logo: String?,
    )

    data class Game(
        val id: String,
        val start: Long,
        val state: State,
        val statusName: String,
        val period: Int,
        val clock: String,
        val spurs: Side,
        val opponent: Side,
        val spursHome: Boolean,
        val venue: String,
        val watch: List<String>,
        /** The records ESPN gives with the game (its own feed has them), else null. */
        val spursRecord: String? = null,
        val opponentRecord: String? = null,
    )

    /** The Spurs' feed: their record, and their next or current game (none between seasons). */
    data class Team(val record: String?, val game: Game?)

    fun parseTeam(json: String): Team {
        val team = JSONObject(json).getJSONObject("team")
        val event = team.optJSONArray("nextEvent")?.optJSONObject(0)
        return Team(record(team), event?.let(::game))
    }

    /** A game from its own feed (eventUrl); null for anything else. */
    fun parseEvent(json: String): Game? {
        val event = JSONObject(json)
        if (!event.has("competitions")) return null
        return game(event)
    }

    /** The Spurs' game on a day's scoreboard (scoreboardUrl), by its id. */
    fun findInScoreboard(json: String): String? {
        val events = JSONObject(json).optJSONArray("events") ?: return null
        return (0 until events.length()).map { events.getJSONObject(it) }.firstOrNull { event ->
            val competitors = event.optJSONArray("competitions")?.optJSONObject(0)?.optJSONArray("competitors")
            competitors != null && (0 until competitors.length()).any {
                competitors.getJSONObject(it).optJSONObject("team")?.optString("abbreviation") == ABBREVIATION
            }
        }?.optString("id")
    }

    /** The Spurs' next [count] games that start after [after], from their schedule (scheduleUrl), soonest first. */
    fun parseSchedule(json: String, after: Long, count: Int): List<Upcoming> {
        val events = JSONObject(json).optJSONArray("events") ?: return emptyList()
        return (0 until events.length()).mapNotNull { upcoming(events.getJSONObject(it)) }
            .filter { it.start > after }
            .sortedBy { it.start }
            .take(count)
    }

    private fun upcoming(event: JSONObject): Upcoming? {
        val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: return null
        val (spurs, opponent) = spursAndOpponent(competition) ?: return null
        val spursHome = spurs.optString("homeAway") == "home"
        return Upcoming(
            id = event.optString("id"),
            start = parseTime(competition.optString("date").ifEmpty { event.optString("date") }),
            opponent = side(opponent),
            spursHome = spursHome,
            watch = whereToWatch(broadcasts(competition.optJSONArray("broadcasts")), spursHome),
        )
    }

    /**
     * The Western Conference from the standings (STANDINGS_URL), best first: by win percentage, ties as ESPN
     * seeds them. Empty when the answer has no West.
     */
    fun parseWestStandings(json: String): List<Standing> {
        val children = JSONObject(json).optJSONArray("children") ?: return emptyList()
        val west = (0 until children.length()).map { children.getJSONObject(it) }
            .firstOrNull { it.optString("name") == "Western Conference" || it.optString("abbreviation") == "West" }
            ?: return emptyList()
        val entries = west.optJSONObject("standings")?.optJSONArray("entries") ?: return emptyList()
        return (0 until entries.length()).map { entries.getJSONObject(it) }
            .sortedWith(compareByDescending<JSONObject> { stat(it, "winPercent")?.optDouble("value") ?: 0.0 }
                .thenBy { stat(it, "playoffSeed")?.optDouble("value") ?: Double.MAX_VALUE })
            .mapIndexed { i, entry ->
                val team = entry.getJSONObject("team")
                val behind = stat(entry, "gamesBehind")?.optString("displayValue").orEmpty()
                Standing(
                    rank = i + 1,
                    abbreviation = team.optString("abbreviation"),
                    name = team.optString("shortDisplayName", team.optString("displayName")),
                    wins = stat(entry, "wins")?.optDouble("value")?.toInt() ?: 0,
                    losses = stat(entry, "losses")?.optDouble("value")?.toInt() ?: 0,
                    gamesBehind = if (behind == "-" || behind.isEmpty()) "–" else behind,
                    logo = darkLogo(team.optJSONArray("logos")),
                )
            }
    }

    /** One of a standings entry's numbers, by its name (wins, losses, winPercent, gamesBehind, playoffSeed…). */
    private fun stat(entry: JSONObject, name: String): JSONObject? {
        val stats = entry.optJSONArray("stats") ?: return null
        return (0 until stats.length()).map { stats.getJSONObject(it) }.firstOrNull { it.optString("name") == name }
    }

    /** A team's own record, from its feed: "12–7". */
    fun parseRecord(json: String): String? = record(JSONObject(json).getJSONObject("team"))

    private fun record(team: JSONObject): String? =
        team.optJSONObject("record")?.optJSONArray("items")?.optJSONObject(0)?.optString("summary")
            ?.takeIf { it.isNotEmpty() }?.replace('-', '–')

    /** A game's two competitors: the Spurs', and the other side's; null when the Spurs aren't in it. */
    private fun spursAndOpponent(competition: JSONObject): Pair<JSONObject, JSONObject>? {
        val competitors = competition.optJSONArray("competitors") ?: return null
        val sides = (0 until competitors.length()).map { competitors.getJSONObject(it) }
        val spurs = sides.firstOrNull { it.optJSONObject("team")?.optString("abbreviation") == ABBREVIATION } ?: return null
        val opponent = sides.firstOrNull { it !== spurs } ?: return null
        return spurs to opponent
    }

    private fun game(event: JSONObject): Game? {
        val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: return null
        val (spurs, opponent) = spursAndOpponent(competition) ?: return null
        val status = competition.optJSONObject("status") ?: event.optJSONObject("status") ?: JSONObject()
        val type = status.optJSONObject("type") ?: JSONObject()
        val spursHome = spurs.optString("homeAway") == "home"
        return Game(
            id = event.optString("id"),
            start = parseTime(event.getString("date")),
            state = when (type.optString("state")) {
                "in" -> State.LIVE
                "post" -> State.FINAL
                else -> State.PRE
            },
            statusName = type.optString("name"),
            period = status.optInt("period"),
            clock = status.optString("displayClock"),
            spurs = side(spurs),
            opponent = side(opponent),
            spursHome = spursHome,
            venue = competition.optJSONObject("venue")?.optString("fullName").orEmpty(),
            watch = whereToWatch(broadcasts(competition.optJSONArray("broadcasts")), spursHome),
            spursRecord = competitorRecord(spurs),
            opponentRecord = competitorRecord(opponent),
        )
    }

    private fun competitorRecord(competitor: JSONObject): String? =
        competitor.optJSONArray("records")?.optJSONObject(0)?.optString("summary")?.takeIf { it.isNotEmpty() }?.replace('-', '–')

    private fun side(competitor: JSONObject): Side {
        val team = competitor.getJSONObject("team")
        return Side(
            abbreviation = team.optString("abbreviation"),
            name = team.optString("shortDisplayName", team.optString("displayName")),
            // The team feed lists its logos; a game's own feed names the dark one.
            logo = darkLogo(team.optJSONArray("logos"))
                ?: (team.optString("logoDark").ifEmpty { null } ?: team.optString("logo").ifEmpty { null })?.replace("/scoreboard/", "/"),
            score = score(competitor.opt("score")),
            quarters = quarters(competitor.optJSONArray("linescores")),
            leaders = leaders(competitor.optJSONArray("leaders")),
        )
    }

    /** A side's score in each period, in order: [{value, displayValue, period}…]. */
    private fun quarters(linescores: JSONArray?): List<Int> {
        if (linescores == null) return emptyList()
        return (0 until linescores.length()).map { linescores.getJSONObject(it) }
            .sortedBy { it.optInt("period") }
            .mapNotNull { score(it) }
    }

    /** A side's leaders: ESPN lists each count ([{name: "points", leaders: [{displayValue, athlete}]}…]), first is best. */
    private fun leaders(list: JSONArray?): Leaders? {
        if (list == null || list.length() == 0) return null
        val counts = (0 until list.length()).map { list.getJSONObject(it) }
        fun leader(name: String): Leader? {
            val best = counts.firstOrNull { it.optString("name") == name }?.optJSONArray("leaders")?.optJSONObject(0) ?: return null
            val player = best.optJSONObject("athlete")?.let { it.optString("shortName").ifEmpty { it.optString("displayName") } }
            if (player.isNullOrEmpty()) return null
            return Leader(player, score(best) ?: return null)
        }
        return Leaders(leader("points"), leader("rebounds"), leader("assists"))
    }

    /**
     * The full-size logo made for dark backgrounds, else the first one. The standings list only the dark one made
     * for the scoreboard: the full-size one is at the same address without "/scoreboard".
     */
    private fun darkLogo(logos: JSONArray?): String? {
        if (logos == null) return null
        val all = (0 until logos.length()).map { logos.getJSONObject(it) }
        fun rel(logo: JSONObject) = logo.optJSONArray("rel")?.let { r -> (0 until r.length()).map { r.getString(it) } }.orEmpty()
        all.firstOrNull { "dark" in rel(it) && "full" in rel(it) && "scoreboard" !in rel(it) }?.let { return it.optString("href") }
        all.firstOrNull { "dark" in rel(it) }?.let { return it.optString("href").replace("/scoreboard/", "/") }
        return all.firstOrNull()?.optString("href")
    }

    private fun score(value: Any?): Int? = when (value) {
        is JSONObject -> value.optString("displayValue").toIntOrNull() ?: value.optDouble("value").takeUnless { it.isNaN() }?.toInt()
        is String -> value.toIntOrNull()
        is Number -> value.toInt()
        else -> null
    }

    private fun broadcasts(list: JSONArray?): List<Pair<String, String>> {
        if (list == null) return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val b = list.getJSONObject(i)
            val market = b.optJSONObject("market")?.optString("type") ?: b.optString("market")
            val name = b.optJSONObject("media")?.optString("shortName")
                ?: b.optJSONArray("names")?.optString(0)
            if (name.isNullOrEmpty()) null else market to name
        }
    }

    /**
     * Where a Spurs fan can watch: the national broadcasters and the Spurs' own market (home when they're
     * at home, away when they're away), never the opponent's local ones. A regional name loses its region
     * code ("DAZN SAS" is "DAZN"). In ESPN's order, each once.
     */
    fun whereToWatch(broadcasts: List<Pair<String, String>>, spursHome: Boolean): List<String> {
        val ours = if (spursHome) "home" else "away"
        return broadcasts
            .filter { (market, _) -> market.equals("national", ignoreCase = true) || market.equals(ours, ignoreCase = true) }
            .map { (_, name) -> name.removeSuffix(" SAS").trim() }
            .distinct()
    }

    /** ESPN's times are UTC: "2026-11-29T21:00Z" or with seconds. */
    private fun parseTime(iso: String): Long {
        for (pattern in listOf("yyyy-MM-dd'T'HH:mm'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")) {
            val format = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            runCatching { return format.parse(iso)!!.time }
        }
        return 0L
    }

    /** The game's day as the widget says it: Today, Tomorrow, a weekday within the week, else "Nov 29". */
    fun dayWords(start: Long, now: Long, zone: TimeZone): String {
        val days = dayNumber(start, zone) - dayNumber(now, zone)
        return when {
            days == 0L -> "Today"
            days == 1L -> "Tomorrow"
            days in 2L..6L -> SimpleDateFormat("EEE", Locale.US).apply { timeZone = zone }.format(start)
            else -> SimpleDateFormat("MMM d", Locale.US).apply { timeZone = zone }.format(start)
        }
    }

    private fun dayNumber(time: Long, zone: TimeZone): Long {
        val c = Calendar.getInstance(zone).apply { timeInMillis = time }
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
        }
        return utc.timeInMillis / 86_400_000L
    }

    /** A game's date in the schedule's words: "Mon Nov 30". */
    fun dateWords(start: Long, zone: TimeZone): String =
        SimpleDateFormat("EEE MMM d", Locale.US).apply { timeZone = zone }.format(start)

    /** The tip-off time and its meridiem, set apart as Apple sets them: "3:00" to "PM". */
    fun timeWords(start: Long, zone: TimeZone): Pair<String, String> {
        val time = SimpleDateFormat("h:mm", Locale.US).apply { timeZone = zone }.format(start)
        val meridiem = SimpleDateFormat("a", Locale.US).apply { timeZone = zone }.format(start).uppercase(Locale.US)
        return time to meridiem
    }

    /** A game in play: "Q3 4:12", "OT 2:01", "2OT 0:30", "Halftime", "End Q1". */
    fun liveWords(period: Int, clock: String, statusName: String): String {
        val name = when {
            period <= 4 -> "Q$period"
            period == 5 -> "OT"
            else -> "${period - 4}OT"
        }
        return when (statusName) {
            "STATUS_HALFTIME" -> "Halftime"
            "STATUS_END_PERIOD" -> "End $name"
            else -> "$name $clock"
        }
    }

    fun finalWords(spurs: Int, opponent: Int) = if (spurs > opponent) "Final · Won" else "Final · Lost"

    /** The league's own three letters for a team, where ESPN's differ: "SAS" for ESPN's "SA". */
    fun tricode(abbreviation: String): String = TRICODES[abbreviation] ?: abbreviation

    private val TRICODES = mapOf("SA" to "SAS", "GS" to "GSW", "NY" to "NYK", "NO" to "NOP", "UTAH" to "UTA", "WSH" to "WAS")
}
