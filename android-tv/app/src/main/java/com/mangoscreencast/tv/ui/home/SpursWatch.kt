package com.mangoscreencast.tv.ui.home

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Holding OK on the Spurs widget for three seconds (WidgetCard.hold): straight into the game, playing, in the app
 * that's streaming it, when that app is on the TV; not the game's page with its Watch button. ESPN's "where to
 * watch" names the broadcaster (Spurs.whereToWatch); each app's way to its player was found by taking the app apart
 * (Chris's TV, 2026-11-30), and each game's own id is read from what the app's maker shows anyone, signed in or not:
 *
 * - DAZN (the Spurs' own, "DAZN SAS"), com.dazn 4.8.1: `dazn://open.dazn.com/playVideo?eventId=…`, the link DAZN's own
 *   app gives Android TV for the tiles it puts on a home screen to play, sent to its MainActivity by name (only
 *   https://open.dazn.com is in its filters). The event is the one in DAZN's guide for the game's day, in the Spurs'
 *   zone, with the Spurs among its contestants ([daznEvent]). That guide lists only what can be watched in the
 *   Spurs' zone, so it's asked last for any game, even one ESPN hasn't named the Spurs' own broadcaster for yet.
 * - Prime Video, com.amazon.amazonvideo.livingroom 6.24: `https://app.primevideo.com/watch?gti=…`, the shape of its
 *   own player links (its `imdbtv://3plr/watch?gti=`); its routes are in code it fetches once signed in, so this one
 *   wasn't read there. The game is the event on primevideo.com's search (for the Spurs and the opponent, then for
 *   the Spurs) on the game's day, or on now; its GTI is its /detail/ id read in base 36 ([primeGame], [primeGti]).
 * - Peacock (NBC's and NBCSN's games), com.peacocktv.peacockandroid 7.11: its one link,
 *   `https://www.peacocktv.com/deeplink?deeplinkData={"type":"SLE","action":"PLAY","pvid":…}`, which its player
 *   (the web player's worker) plays at once for a single live event; a live event's pvid is its format's contentId.
 *   The game is the Spurs' single live event on peacocktv.com's NBA page nearest the tip-off ([peacockGame]).
 * - Disney+ (ESPN's and ABC's games, ESPN's events in it), com.disney.disneyplus 26.21:
 *   `https://www.disneyplus.com/play/entity-…`, its /play/ link, which asks Disney for the event's playback by the
 *   same deeplinkId its /browse/ link opens the event's page with. The game is the Spurs' game among the cards of
 *   disneyplus.com's Live and NBA pages, outside their Replays ([disneyGame]); else Disney+ opens on its NBA page.
 *
 * The apps are tried in turn ([candidates]); if none's page has the game, the first app ESPN named opens by itself
 * (Disney+ on its NBA page), and if ESPN named none on the TV, the hold does what a hold does (the widget's options).
 */
object SpursWatch {
    /** An app that streams a broadcaster's games, and its package. */
    enum class Streamer(val packageName: String) {
        DAZN("com.dazn"),
        PRIME_VIDEO("com.amazon.amazonvideo.livingroom"),
        PEACOCK("com.peacocktv.peacockandroid"),
        DISNEY_PLUS("com.disney.disneyplus"),
    }

    /** An app to look for the game in, and whether ESPN named it (else it's only asked, never opened on its own). */
    data class Candidate(val streamer: Streamer, val named: Boolean)

    /** DAZN's app and the activity its links go to. */
    private const val DAZN_ACTIVITY = "com.dazn.MainActivity"

    /** DAZN's guide (its startup's "Epg" service, v6), and the Spurs' zone in it: their games are only listed there. */
    private const val DAZN_EPG = "https://epg.discovery.indazn.com/ca/v6/Epg"
    const val DAZN_ZONE = "sas_sp"

    /** primevideo.com's search, and its page's data (`dv-web-page-hydration-data`). */
    private const val PRIME_SEARCH = "https://www.primevideo.com/search/?phrase="
    private const val PRIME_DATA = "dv-web-page-hydration-data"

    /** peacocktv.com's NBA page, and its page's data (Next.js's). */
    const val PEACOCK_NBA = "https://www.peacocktv.com/sports/nba"
    private const val PEACOCK_DATA = "__NEXT_DATA__"

    /** The web's pages answer a browser: Mango asks as one. */
    private const val BROWSER = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

    /** How far a listing's start may be from the tip-off and still be the game. */
    private const val NEAR_MS = 4 * 60 * 60_000L

    /** A game found is kept this long, so holding again goes at once. */
    private const val KEEP_MS = 10 * 60_000L

    private const val TAG = "SpursWatch"

    /** The app that streams a broadcaster ESPN names ("DAZN", "Prime Video", "NBC"…), if Mango can open a game in it. */
    fun streamer(broadcaster: String): Streamer? = when {
        broadcaster.startsWith("DAZN", ignoreCase = true) -> Streamer.DAZN
        broadcaster.equals("Prime Video", ignoreCase = true) || broadcaster.startsWith("Amazon", ignoreCase = true) -> Streamer.PRIME_VIDEO
        broadcaster.equals("NBC", ignoreCase = true) || broadcaster.equals("NBCSN", ignoreCase = true) ||
            broadcaster.startsWith("Peacock", ignoreCase = true) -> Streamer.PEACOCK
        // ESPN's and ABC's games are ESPN's events in Disney+, which is where Chris watches them.
        broadcaster.startsWith("ESPN", ignoreCase = true) || broadcaster.equals("ABC", ignoreCase = true) -> Streamer.DISNEY_PLUS
        else -> null
    }

    /**
     * Where to look for the game, in turn: the apps on the TV of the broadcasters ESPN names, in its order, then DAZN
     * if it's on the TV and not named (its guide in the Spurs' zone has every game there is to watch there).
     */
    fun candidates(watch: List<String>, installed: (String) -> Boolean): List<Candidate> {
        val named = watch.mapNotNull(::streamer).distinct().filter { installed(it.packageName) }.map { Candidate(it, true) }
        val dazn = Streamer.DAZN.takeIf { it !in named.map(Candidate::streamer) && installed(it.packageName) }
        return named + listOfNotNull(dazn?.let { Candidate(it, false) })
    }

    // DAZN

    /** DAZN's guide for the day of [start] in [zone], in the Spurs' zone. */
    fun daznGuideUrl(start: Long, zone: TimeZone): String {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }.format(start)
        val offset = zone.getOffset(start) / 60_000
        return "$DAZN_EPG?date=$day&country=us&languageCode=en&openBrowse=true&timeZoneOffset=$offset&zones=$DAZN_ZONE"
    }

    /**
     * The game's event in DAZN's guide ([daznGuideUrl]): of its tiles with the Spurs among their contestants and
     * starting within [NEAR_MS] of [start], the TV's feed before its "(Mobile Optimized)" twin, one that also names
     * [opponent], then one on now (Live) or coming (UpComing) before a replay, then the nearest. Null when there's none.
     */
    fun daznEvent(json: String, start: Long, opponent: String): String? {
        val tiles = JSONObject(json).optJSONArray("Tiles") ?: return null
        data class Tile(val event: String, val title: String, val names: List<String>, val type: String, val at: Long)
        val games = (0 until tiles.length()).mapNotNull { i ->
            val tile = tiles.optJSONObject(i) ?: return@mapNotNull null
            val event = tile.optString("EventId").ifEmpty { return@mapNotNull null }
            val contestants = tile.optJSONArray("Contestants")
            val names = (0 until (contestants?.length() ?: 0)).mapNotNull { contestants?.optJSONObject(it)?.optString("Title") }
            val at = time(tile.optString("EventStartTime")) ?: time(tile.optString("Start")) ?: return@mapNotNull null
            Tile(event, tile.optString("Title"), names, tile.optString("Type"), at)
        }.filter { tile -> tile.names.any { it.contains("Spurs", ignoreCase = true) } && abs(tile.at - start) <= NEAR_MS }
        return games.minWithOrNull(
            compareBy<Tile> { if (it.title.contains("Mobile", ignoreCase = true)) 1 else 0 }
                .thenBy { tile -> if (names(tile.names, opponent)) 0 else 1 }
                .thenBy { if (it.type == "Live" || it.type == "UpComing") 0 else 1 }
                .thenBy { abs(it.at - start) }
        )?.event
    }

    /** DAZN's player on an event. */
    fun daznIntent(event: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("dazn://open.dazn.com/playVideo?eventId=${Uri.encode(event)}"))
            .setComponent(ComponentName(Streamer.DAZN.packageName, DAZN_ACTIVITY))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // Prime Video

    /** primevideo.com's search for [phrase]. */
    fun primeSearchUrl(phrase: String): String = PRIME_SEARCH + URLEncoder.encode(phrase, "UTF-8").replace("+", "%20")

    /**
     * The game's GTI from a primevideo.com search ([primeSearchUrl]): of its events with the Spurs in their title
     * ("Spurs vs. Mavericks") that aren't over, those on now or on the game's day ("Fri, Dec 4 9:30 PM EST", the
     * day in Eastern or [zone]'s time); one naming [opponent] first, then one on now. Null when there's none.
     */
    fun primeGame(html: String, start: Long, opponent: String, zone: TimeZone): String? {
        val data = pageData(html, PRIME_DATA) ?: return null
        val days = listOf(TimeZone.getTimeZone("America/New_York"), zone)
            .map { SimpleDateFormat("MMM d", Locale.US).apply { timeZone = it }.format(start) }.toSet()
        data class Event(val gti: String, val live: Boolean, val named: Boolean)
        val events = objects(data).filter { it.optString("entityType") == "EVENT" }.mapNotNull { event ->
            val title = event.optString("displayTitle").ifEmpty { event.optString("title") }
            if (!title.contains("Spurs", ignoreCase = true)) return@mapNotNull null
            val info = event.optJSONObject("liveInfo")
            val status = info?.optString("status").orEmpty()
            if (status == "ENDED") return@mapNotNull null
            val live = status == "LIVE"
            val named = names(listOf(title), opponent)
            val day = Regex("""\b([A-Z][a-z]{2} \d{1,2})\b""").find(info?.optString("timeBadge").orEmpty())?.groupValues?.get(1)
            val onTheDay = if (day != null) day in days else named
            if (!live && !onTheDay) return@mapNotNull null
            val id = Regex("""/detail/([0-9A-Za-z]+)""").find(event.optJSONObject("link")?.optString("url").orEmpty())?.groupValues?.get(1)
            val gti = id?.let(::primeGti) ?: return@mapNotNull null
            Event(gti, live, named)
        }.toList()
        return events.minWithOrNull(compareBy<Event> { if (it.named) 0 else 1 }.thenBy { if (it.live) 0 else 1 })?.gti
    }

    /**
     * A primevideo.com /detail/ id as the GTI it is: read in base 36 it's a 1 and then the GTI's 128 bits
     * ("0OBXYRC4BHW8ASNSAGN4U0BALX" is amzn1.dv.gti.9afe22b0-f678-4caf-aaa0-d01792134275). Null for an id that isn't one.
     */
    fun primeGti(id: String): String? {
        val n = runCatching { BigInteger(id, 36) }.getOrNull() ?: return null
        if (n.bitLength() != 129) return null
        val hex = n.clearBit(128).toString(16).padStart(32, '0')
        return "amzn1.dv.gti.${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }

    /** Prime Video's player on a GTI. */
    fun primeIntent(gti: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://app.primevideo.com/watch?gti=${Uri.encode(gti)}"))
            .setPackage(Streamer.PRIME_VIDEO.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // Peacock

    /** A single live event on Peacock: what its player plays (pvid) and its page (slug). */
    data class PeacockEvent(val pvid: String, val slug: String)

    /**
     * The game on peacocktv.com's NBA page ([PEACOCK_NBA]): of its single live events (ASSET/SLE) with the Spurs
     * in their title ("Spurs vs. Cavaliers") starting within [NEAR_MS] of [start], one naming [opponent] first, then
     * the nearest. Its pvid is its first format's contentId ("PCKSLE:…"). Null when there's none.
     */
    fun peacockGame(html: String, start: Long, opponent: String): PeacockEvent? {
        val data = pageData(html, PEACOCK_DATA) ?: return null
        data class Found(val event: PeacockEvent, val off: Long, val named: Boolean)
        return objects(data).filter { it.optString("type") == "ASSET/SLE" }.mapNotNull { sle ->
            val title = sle.optString("title")
            if (!title.contains("Spurs", ignoreCase = true)) return@mapNotNull null
            val at = sle.optLong("displayStartTime").takeIf { it > 0 } ?: return@mapNotNull null
            if (abs(at - start) > NEAR_MS) return@mapNotNull null
            val formats = sle.optJSONObject("formats") ?: return@mapNotNull null
            val pvid = formats.keys().asSequence().mapNotNull { formats.optJSONObject(it)?.optString("contentId")?.ifEmpty { null } }
                .firstOrNull() ?: return@mapNotNull null
            Found(PeacockEvent(pvid, sle.optString("slug").ifEmpty { sle.optString("url") }), abs(at - start), names(listOf(title), opponent))
        }.toList().minWithOrNull(compareBy<Found> { if (it.named) 0 else 1 }.thenBy { it.off })?.event
    }

    /** Peacock's player on a single live event. */
    fun peacockIntent(event: PeacockEvent): Intent {
        val data = JSONObject().put("type", "SLE").put("action", "PLAY").put("pvid", event.pvid)
        if (event.slug.isNotEmpty()) data.put("slug", event.slug)
        val link = "https://www.peacocktv.com/deeplink?deeplinkData=" + URLEncoder.encode(data.toString(), "UTF-8").replace("+", "%20")
        return Intent(Intent.ACTION_VIEW, Uri.parse(link))
            .setPackage(Streamer.PEACOCK.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    // Disney+

    /**
     * disneyplus.com's Live page (Upcoming, and what's on) and its NBA page, which anyone may open, and their data
     * (Next.js's). Signed in on the TV, the NBA page has the game on now at its top: Disney+ opens there when
     * neither page lists the game.
     */
    const val DISNEY_LIVE = "https://www.disneyplus.com/browse/live"
    const val DISNEY_NBA = "https://www.disneyplus.com/browse/entity-ada690d9-2834-4e3a-9547-b5c0a318d484"
    private const val DISNEY_DATA = "__NEXT_DATA__"

    /**
     * The game's event on a disneyplus.com page ([DISNEY_LIVE], [DISNEY_NBA]): of the cards in its rows other than
     * Replays, one whose title is a game with the Spurs in it ("Spurs vs. Knicks"), one naming [opponent] first; as
     * the deeplinkId its /browse/ link has ("entity-…"). Null when there's none.
     */
    fun disneyGame(html: String, opponent: String): String? {
        val data = pageData(html, DISNEY_DATA) ?: return null
        data class Card(val entity: String, val named: Boolean)
        val cards = objects(data).filter { it.optString("_type") == "Slider" }
            .filterNot { it.optJSONObject("title")?.optString("children")?.trim().equals("Replays", ignoreCase = true) }
            .flatMap { row -> objects(row.optJSONArray("children")).filter { it.optString("_type").endsWith("Card") } }
            .mapNotNull { card ->
                val title = card.optString("title")
                if (!title.contains("Spurs", ignoreCase = true) || !Regex("""\b(vs\.?|at)\b|@""", RegexOption.IGNORE_CASE).containsMatchIn(title)) {
                    return@mapNotNull null
                }
                val entity = Regex("""/browse/(entity-[0-9A-Fa-f-]{36})""").find(card.optString("url"))?.groupValues?.get(1)
                    ?: return@mapNotNull null
                Card(entity, names(listOf(title), opponent))
            }.toList()
        return (cards.firstOrNull { it.named } ?: cards.firstOrNull())?.entity
    }

    /**
     * Disney+'s player on an event: its /play/ link takes a deeplinkId and asks Disney for the event's playback (the
     * same lookup its /browse/ link makes for the event's page; com.disney.disneyplus 26.21, sm7 and q7h).
     */
    fun disneyIntent(entity: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.disneyplus.com/play/${Uri.encode(entity)}"))
            .setPackage(Streamer.DISNEY_PLUS.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Disney+ on its NBA page, the game on now at its top for whoever's signed in. */
    fun disneyNbaIntent(): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(DISNEY_NBA))
            .setPackage(Streamer.DISNEY_PLUS.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // The pages

    /** Whether one of [titles] names [opponent] (ESPN's short name: "Bucks", "Trail Blazers"). */
    private fun names(titles: List<String>, opponent: String): Boolean =
        opponent.isNotEmpty() && titles.any { it.contains(opponent, ignoreCase = true) }

    /** A page's own data: the JSON in its `<script id="[id]" …>`. */
    fun pageData(html: String, id: String): Any? {
        val tag = Regex("""<script[^>]*\bid="${Regex.escape(id)}"[^>]*>""").find(html) ?: return null
        val end = html.indexOf("</script>", tag.range.last + 1).takeIf { it >= 0 } ?: return null
        val body = html.substring(tag.range.last + 1, end).trim()
        return runCatching { if (body.startsWith("[")) JSONArray(body) else JSONObject(body) }.getOrNull()
    }

    /**
     * Every object in [json], however deep, including those in a string that is itself JSON (peacocktv.com keeps its
     * page's rows as one).
     */
    fun objects(json: Any?): Sequence<JSONObject> = sequence {
        val stack = ArrayDeque<Any>()
        json?.let(stack::addLast)
        while (stack.isNotEmpty()) {
            when (val item = stack.removeLast()) {
                is JSONObject -> {
                    yield(item)
                    item.keys().forEach { key -> item.opt(key)?.let(stack::addLast) }
                }
                is JSONArray -> for (i in 0 until item.length()) item.opt(i)?.let(stack::addLast)
                is String -> if (item.length > 2 && (item[0] == '{' || item[0] == '[')) {
                    runCatching { if (item[0] == '[') JSONArray(item) else JSONObject(item) }.getOrNull()?.let(stack::addLast)
                }
            }
        }
    }

    /** ESPN's and DAZN's "2026-12-01T01:00:00Z" (or with milliseconds), as a time; null if it isn't one. */
    private fun time(iso: String): Long? {
        if (iso.length < 19) return null
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return runCatching { format.parse(iso.substring(0, 19))!!.time }.getOrNull()
    }

    // Finding and opening

    private val main = Handler(Looper.getMainLooper())

    /** The way into the game last found: the ESPN game it's for, the intent, and when. */
    private var found: Triple<String, Intent, Long>? = null

    /** The game being looked for, and the hold waiting for it: where to open it, and what to do if nothing can. */
    private var looking: String? = null
    private var going: Pair<Context, () -> Unit>? = null

    /** Where [face]'s game could be, on this TV ([candidates]). */
    fun candidatesFor(context: Context, face: SpursFace): List<Candidate> =
        candidates(face.watchList) { installed(context.packageManager, it) }

    /** Starts finding [face]'s game, so a hold that reaches three seconds goes at once. */
    fun ready(context: Context, face: SpursFace) {
        val candidates = candidatesFor(context, face)
        if (candidates.isNotEmpty()) find(context, face, candidates)
    }

    /**
     * Opens [face]'s game, playing, in the app streaming it, once found; else the first app ESPN named by itself;
     * else [otherwise] (no app on the TV has it).
     */
    fun go(context: Context, face: SpursFace, otherwise: () -> Unit) {
        val candidates = candidatesFor(context, face)
        if (candidates.isEmpty()) return otherwise()
        going = context to otherwise
        find(context, face, candidates)
    }

    private fun find(context: Context, face: SpursFace, candidates: List<Candidate>) {
        val now = SystemClock.elapsedRealtime()
        found?.let { (game, intent, at) ->
            if (game == face.id && now - at < KEEP_MS) {
                arrived(intent)
                return
            }
        }
        if (looking == face.id) return
        looking = face.id
        val app = context.applicationContext
        Thread({
            val intent = candidates.firstNotNullOfOrNull { candidate ->
                runCatching { link(candidate.streamer, face) }
                    .onFailure { Log.w(TAG, "${candidate.streamer}'s page didn't answer", it) }.getOrNull()
            }
            main.post {
                Log.i(TAG, "game ${face.id} (${face.watchList}), tried ${candidates.map { it.streamer }}: ${intent?.data ?: "not found"}")
                looking = null
                if (intent != null) found = Triple(face.id, intent, SystemClock.elapsedRealtime())
                val way = intent ?: candidates.firstOrNull { it.named }?.let { instead(app.packageManager, it.streamer) }
                arrived(way)
            }
        }, TAG).start()
    }

    /** The way into [face]'s game in [streamer]'s app, from its maker's page (on a worker); null if it isn't there. */
    private fun link(streamer: Streamer, face: SpursFace): Intent? {
        val opponent = face.opponent.name
        return when (streamer) {
            Streamer.DAZN -> daznEvent(WidgetData.get(daznGuideUrl(face.start, WidgetData.ZONE)).decodeToString(), face.start, opponent)
                ?.let(::daznIntent)
            Streamer.PRIME_VIDEO -> listOf("Spurs $opponent", "San Antonio Spurs").asSequence()
                .mapNotNull { phrase ->
                    runCatching { primeGame(page(primeSearchUrl(phrase)), face.start, opponent, WidgetData.ZONE) }
                        .onFailure { Log.w(TAG, "primevideo.com's search for $phrase didn't answer", it) }.getOrNull()
                }.firstOrNull()
                ?.let(::primeIntent)
            Streamer.PEACOCK -> peacockGame(page(PEACOCK_NBA), face.start, opponent)?.let(::peacockIntent)
            Streamer.DISNEY_PLUS -> listOf(DISNEY_LIVE, DISNEY_NBA).asSequence()
                .mapNotNull { url ->
                    runCatching { disneyGame(page(url), opponent) }
                        .onFailure { Log.w(TAG, "$url didn't answer", it) }.getOrNull()
                }.firstOrNull()
                ?.let(::disneyIntent)
        }
    }

    /** Where an app ESPN named opens when its page hasn't the game: Disney+ on its NBA page, any other on its own. */
    private fun instead(pm: PackageManager, streamer: Streamer): Intent? = when (streamer) {
        Streamer.DISNEY_PLUS -> disneyNbaIntent()
        else -> launch(pm, streamer.packageName)
    }

    /** A web page, asked for as a browser asks. */
    private fun page(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", BROWSER)
            setRequestProperty("Accept", "text/html")
            setRequestProperty("Accept-Language", "en-US")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw java.io.IOException("HTTP ${connection.responseCode} from $url")
            return connection.inputStream.use { it.readBytes() }.decodeToString()
        } finally {
            connection.disconnect()
        }
    }

    /** What was found for a hold that reached three seconds: opened, or (nothing) the hold's own otherwise. */
    private fun arrived(intent: Intent?) {
        val (asked, otherwise) = going ?: return
        going = null
        if (intent == null) return otherwise()
        try {
            asked.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "nothing took $intent", e)
            otherwise()
        } catch (e: SecurityException) {
            Log.w(TAG, "nothing took $intent", e)
            otherwise()
        }
    }

    private fun installed(pm: PackageManager, packageName: String): Boolean = try {
        pm.getApplicationInfo(packageName, 0).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** The app's own way in from a TV home screen. */
    private fun launch(pm: PackageManager, packageName: String): Intent? =
        (pm.getLeanbackLaunchIntentForPackage(packageName) ?: pm.getLaunchIntentForPackage(packageName))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
