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
 *   zone, with the Spurs among its contestants ([daznEvent]).
 * - Prime Video, com.amazon.amazonvideo.livingroom 6.24: `https://app.primevideo.com/watch?gti=…`, the shape of its
 *   own player links (its `imdbtv://3plr/watch?gti=`); its routes are in code it fetches once signed in, so this one
 *   wasn't read there. The game is the event on primevideo.com's search for the Spurs that names the opponent and
 *   isn't over; its GTI is its /detail/ id read in base 36 ([primeGame], [primeGti]).
 * - Peacock (NBC's and NBCSN's games), com.peacocktv.peacockandroid 7.11: its one link,
 *   `https://www.peacocktv.com/deeplink?deeplinkData={"type":"SLE","action":"PLAY","pvid":…}`, which its player
 *   (the web player's worker) plays at once for a single live event; a live event's pvid is its format's contentId.
 *   The game is the single live event on peacocktv.com's NBA page with both sides in its title, nearest the tip-off
 *   ([peacockGame]).
 */
object SpursWatch {
    /** An app that streams a broadcaster's games, and its package. */
    enum class Streamer(val packageName: String) {
        DAZN("com.dazn"),
        PRIME_VIDEO("com.amazon.amazonvideo.livingroom"),
        PEACOCK("com.peacocktv.peacockandroid"),
    }

    /** DAZN's app and the activity its links go to. */
    private const val DAZN_ACTIVITY = "com.dazn.MainActivity"

    /** DAZN's guide (its startup's "Epg" service, v6), and the Spurs' zone in it: their games are only listed there. */
    private const val DAZN_EPG = "https://epg.discovery.indazn.com/ca/v6/Epg"
    const val DAZN_ZONE = "sas_sp"

    /** primevideo.com's search for the Spurs, and its page's data (`dv-web-page-hydration-data`). */
    const val PRIME_SEARCH = "https://www.primevideo.com/search/?phrase=San%20Antonio%20Spurs"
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
        else -> null
    }

    /** The first of the game's broadcasters whose app is on the TV, in ESPN's order. */
    fun pick(watch: List<String>, installed: (String) -> Boolean): Streamer? =
        watch.mapNotNull(::streamer).firstOrNull { installed(it.packageName) }

    // DAZN

    /** DAZN's guide for the day of [start] in [zone], in the Spurs' zone. */
    fun daznGuideUrl(start: Long, zone: TimeZone): String {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }.format(start)
        val offset = zone.getOffset(start) / 60_000
        return "$DAZN_EPG?date=$day&country=us&languageCode=en&openBrowse=true&timeZoneOffset=$offset&zones=$DAZN_ZONE"
    }

    /**
     * The game's event in DAZN's guide ([daznGuideUrl]): of its tiles with the Spurs among their contestants and
     * starting within [NEAR_MS] of [start], one that also names [opponent], then one on now (Live) or coming
     * (UpComing) before a replay, then the nearest. Null when there's none.
     */
    fun daznEvent(json: String, start: Long, opponent: String): String? {
        val tiles = JSONObject(json).optJSONArray("Tiles") ?: return null
        data class Tile(val event: String, val names: List<String>, val type: String, val at: Long)
        val games = (0 until tiles.length()).mapNotNull { i ->
            val tile = tiles.optJSONObject(i) ?: return@mapNotNull null
            val event = tile.optString("EventId").ifEmpty { return@mapNotNull null }
            val contestants = tile.optJSONArray("Contestants")
            val names = (0 until (contestants?.length() ?: 0)).mapNotNull { contestants?.optJSONObject(it)?.optString("Title") }
            val at = time(tile.optString("EventStartTime")) ?: time(tile.optString("Start")) ?: return@mapNotNull null
            Tile(event, names, tile.optString("Type"), at)
        }.filter { tile -> tile.names.any { it.contains("Spurs", ignoreCase = true) } && abs(tile.at - start) <= NEAR_MS }
        return games.minWithOrNull(
            compareBy<Tile> { tile -> if (opponent.isNotEmpty() && tile.names.any { it.contains(opponent, ignoreCase = true) }) 0 else 1 }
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

    /**
     * The game's GTI from primevideo.com's search ([PRIME_SEARCH]): of its events whose title names the Spurs and
     * [opponent] ("Spurs vs. Mavericks") and that aren't over, one on now, else one whose day ("Fri, Dec 4 9:30 PM
     * EST") is the game's in Eastern or [zone]'s time. Null when there's none.
     */
    fun primeGame(html: String, start: Long, opponent: String, zone: TimeZone): String? {
        val data = pageData(html, PRIME_DATA) ?: return null
        val days = listOf(TimeZone.getTimeZone("America/New_York"), zone)
            .map { SimpleDateFormat("MMM d", Locale.US).apply { timeZone = it }.format(start) }.toSet()
        data class Event(val gti: String, val live: Boolean)
        val events = objects(data).filter { it.optString("entityType") == "EVENT" }.mapNotNull { event ->
            val title = event.optString("displayTitle").ifEmpty { event.optString("title") }
            if (!title.contains("Spurs", ignoreCase = true) || !title.contains(opponent, ignoreCase = true)) return@mapNotNull null
            val info = event.optJSONObject("liveInfo")
            val status = info?.optString("status").orEmpty()
            if (status == "ENDED") return@mapNotNull null
            val day = Regex("""\b([A-Z][a-z]{2} \d{1,2})\b""").find(info?.optString("timeBadge").orEmpty())?.groupValues?.get(1)
            if (status != "LIVE" && day != null && day !in days) return@mapNotNull null
            val id = Regex("""/detail/([0-9A-Za-z]+)""").find(event.optJSONObject("link")?.optString("url").orEmpty())?.groupValues?.get(1)
            val gti = id?.let(::primeGti) ?: return@mapNotNull null
            Event(gti, status == "LIVE")
        }.toList()
        return (events.firstOrNull { it.live } ?: events.firstOrNull())?.gti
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
     * The game on peacocktv.com's NBA page ([PEACOCK_NBA]): of its single live events (ASSET/SLE) whose title names
     * the Spurs and [opponent] ("Spurs vs. Cavaliers"), the one starting nearest [start], within [NEAR_MS]. Its pvid
     * is its first format's contentId ("PCKSLE:…"). Null when there's none.
     */
    fun peacockGame(html: String, start: Long, opponent: String): PeacockEvent? {
        val data = pageData(html, PEACOCK_DATA) ?: return null
        data class Found(val event: PeacockEvent, val at: Long)
        return objects(data).filter { it.optString("type") == "ASSET/SLE" }.mapNotNull { sle ->
            val title = sle.optString("title")
            if (!title.contains("Spurs", ignoreCase = true) || !title.contains(opponent, ignoreCase = true)) return@mapNotNull null
            val at = sle.optLong("displayStartTime").takeIf { it > 0 } ?: return@mapNotNull null
            if (abs(at - start) > NEAR_MS) return@mapNotNull null
            val formats = sle.optJSONObject("formats") ?: return@mapNotNull null
            val pvid = formats.keys().asSequence().mapNotNull { formats.optJSONObject(it)?.optString("contentId")?.ifEmpty { null } }
                .firstOrNull() ?: return@mapNotNull null
            Found(PeacockEvent(pvid, sle.optString("slug").ifEmpty { sle.optString("url") }), at)
        }.minByOrNull { abs(it.at - start) }?.event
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

    // The pages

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

    /** The game being looked for, and the hold waiting for it (null: only keep what's found). */
    private var looking: String? = null
    private var going: Context? = null

    /** The app that would open [face]'s game on this TV; null if none of its broadcasters' apps is on it. */
    fun streamerFor(context: Context, face: SpursFace): Streamer? =
        pick(face.watchList) { installed(context.packageManager, it) }

    /** Starts finding [face]'s game where it streams, so a hold that reaches three seconds goes at once. */
    fun ready(context: Context, face: SpursFace) {
        streamerFor(context, face)?.let { find(context, face, it) }
    }

    /**
     * Opens [face]'s game, playing, in the app streaming it, once found (the app itself if its maker's page hasn't
     * the game). False when none of the game's broadcasters' apps is on the TV.
     */
    fun go(context: Context, face: SpursFace): Boolean {
        val streamer = streamerFor(context, face) ?: return false
        going = context
        find(context, face, streamer)
        return true
    }

    private fun find(context: Context, face: SpursFace, streamer: Streamer) {
        val now = SystemClock.elapsedRealtime()
        found?.let { (game, intent, at) ->
            val owner = intent.component?.packageName ?: intent.`package`
            if (game == face.id && owner == streamer.packageName && now - at < KEEP_MS) {
                arrived(intent)
                return
            }
        }
        if (looking == face.id) return
        looking = face.id
        val app = context.applicationContext
        Thread({
            val intent = runCatching { link(streamer, face) }
                .onFailure { Log.w(TAG, "$streamer's page didn't answer", it) }.getOrNull()
            main.post {
                Log.i(TAG, "game ${face.id} on $streamer: ${intent?.data ?: "not found, the app itself"}")
                looking = null
                val way = intent ?: launch(app.packageManager, streamer.packageName)
                if (intent != null) found = Triple(face.id, intent, SystemClock.elapsedRealtime())
                way?.let(::arrived) ?: run { going = null }
            }
        }, TAG).start()
    }

    /** The way into [face]'s game in [streamer]'s app, from its maker's page (on a worker); null if it isn't there. */
    private fun link(streamer: Streamer, face: SpursFace): Intent? {
        val opponent = face.opponent.name
        return when (streamer) {
            Streamer.DAZN -> daznEvent(WidgetData.get(daznGuideUrl(face.start, WidgetData.ZONE)).decodeToString(), face.start, opponent)
                ?.let(::daznIntent)
            Streamer.PRIME_VIDEO -> primeGame(page(PRIME_SEARCH), face.start, opponent, WidgetData.ZONE)?.let(::primeIntent)
            Streamer.PEACOCK -> peacockGame(page(PEACOCK_NBA), face.start, opponent)?.let(::peacockIntent)
        }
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

    /** The way in's ready: taken if a hold reached three seconds for it. */
    private fun arrived(intent: Intent) {
        val asked = going ?: return
        going = null
        try {
            asked.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "nothing took $intent", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "nothing took $intent", e)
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
