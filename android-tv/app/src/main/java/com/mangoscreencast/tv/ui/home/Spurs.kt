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
 * time, play and result.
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

    enum class State { PRE, LIVE, FINAL }

    /** A side of a game: its abbreviation, its short name, its logo for dark backgrounds, its score once there is one. */
    data class Side(val abbreviation: String, val name: String, val logo: String?, val score: Int?)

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

    /** A team's own record, from its feed: "12–7". */
    fun parseRecord(json: String): String? = record(JSONObject(json).getJSONObject("team"))

    private fun record(team: JSONObject): String? =
        team.optJSONObject("record")?.optJSONArray("items")?.optJSONObject(0)?.optString("summary")
            ?.takeIf { it.isNotEmpty() }?.replace('-', '–')

    private fun game(event: JSONObject): Game? {
        val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: return null
        val competitors = competition.optJSONArray("competitors") ?: return null
        val sides = (0 until competitors.length()).map { competitors.getJSONObject(it) }
        val spurs = sides.firstOrNull { it.getJSONObject("team").optString("abbreviation") == ABBREVIATION } ?: return null
        val opponent = sides.firstOrNull { it !== spurs } ?: return null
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
        )
    }

    /** The full-size logo made for dark backgrounds, else the first one. */
    private fun darkLogo(logos: JSONArray?): String? {
        if (logos == null) return null
        val all = (0 until logos.length()).map { logos.getJSONObject(it) }
        fun rel(logo: JSONObject) = logo.optJSONArray("rel")?.let { r -> (0 until r.length()).map { r.getString(it) } }.orEmpty()
        val dark = all.firstOrNull { "dark" in rel(it) && "full" in rel(it) && "scoreboard" !in rel(it) }
        return (dark ?: all.firstOrNull())?.optString("href")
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
}
