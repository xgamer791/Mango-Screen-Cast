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
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Holding OK on the Spurs widget for three seconds (WidgetCard.hold): straight into the game, playing, in the app
 * that's streaming it, when that app is on the TV; not the game's page with its Watch button.
 *
 * ESPN's "where to watch" names the broadcaster (Spurs.whereToWatch). DAZN, the Spurs' own ("DAZN SAS"), opens on
 * its player with the game's DAZN event: `dazn://open.dazn.com/playVideo?eventId=…`, the link DAZN's own app gives
 * Android TV for the tiles it puts on a home screen to play (com.dazn 4.8.1, its recommendations plugin), sent to
 * its MainActivity by name, since only https://open.dazn.com is in its filters. The event is the one in DAZN's
 * guide for the game's day, in the Spurs' zone, with the Spurs among its contestants and starting nearest the
 * tip-off ([daznEvent]).
 */
object SpursWatch {
    /** An app that streams a broadcaster's games, and its package. */
    enum class Streamer(val packageName: String) {
        DAZN("com.dazn"),
    }

    /** DAZN's app and the activity its links go to. */
    private const val DAZN_ACTIVITY = "com.dazn.MainActivity"

    /** DAZN's guide (its startup's "Epg" service, v6), and the Spurs' zone in it: their games are only listed there. */
    private const val DAZN_EPG = "https://epg.discovery.indazn.com/ca/v6/Epg"
    const val DAZN_ZONE = "sas_sp"

    /** How far a guide tile's start may be from the tip-off and still be the game. */
    private const val NEAR_MS = 4 * 60 * 60_000L

    /** An event found is kept this long, so holding again goes at once. */
    private const val KEEP_MS = 10 * 60_000L

    private const val TAG = "SpursWatch"

    /** The app that streams a broadcaster ESPN names, if Mango knows how to open a game in it. */
    fun streamer(broadcaster: String): Streamer? = when {
        broadcaster.startsWith("DAZN", ignoreCase = true) -> Streamer.DAZN
        else -> null
    }

    /** The first of the game's broadcasters whose app is on the TV, in ESPN's order. */
    fun pick(watch: List<String>, installed: (String) -> Boolean): Streamer? =
        watch.mapNotNull(::streamer).firstOrNull { installed(it.packageName) }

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

    /** ESPN's "2026-12-01T01:00:00Z" (or with milliseconds), as a time; null if it isn't one. */
    private fun time(iso: String): Long? {
        if (iso.length < 19) return null
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return runCatching { format.parse(iso.substring(0, 19))!!.time }.getOrNull()
    }

    private val main = Handler(Looper.getMainLooper())

    /** The event last found: the ESPN game it's for, the event (null: not in the guide), and when. */
    private var found: Triple<String, String?, Long>? = null

    /** The game being looked for, and what's to happen once it's found (go: open it; else only keep it). */
    private var looking: String? = null
    private var going: Context? = null

    /** The app that would open [face]'s game on this TV; null if none of its broadcasters' apps is on it. */
    fun streamerFor(context: Context, face: SpursFace): Streamer? =
        pick(face.watchList) { installed(context.packageManager, it) }

    /** Starts finding [face]'s game where it streams, so a hold that reaches three seconds goes at once. */
    fun ready(context: Context, face: SpursFace) {
        if (streamerFor(context, face) == Streamer.DAZN) find(context, face)
    }

    /**
     * Opens [face]'s game in the app streaming it: DAZN on the game's event once found (DAZN itself if the guide
     * hasn't the game). False when none of the game's broadcasters' apps is on the TV, or Mango can't open them.
     */
    fun go(context: Context, face: SpursFace): Boolean = when (streamerFor(context, face)) {
        Streamer.DAZN -> {
            going = context
            find(context, face)
            true
        }
        null -> false
    }

    private fun find(context: Context, face: SpursFace) {
        val now = SystemClock.elapsedRealtime()
        found?.let { (game, event, at) ->
            if (game == face.id && now - at < KEEP_MS) {
                arrived(context, event)
                return
            }
        }
        if (looking == face.id) return
        looking = face.id
        val app = context.applicationContext
        Thread({
            val event = runCatching {
                val json = WidgetData.get(daznGuideUrl(face.start, WidgetData.ZONE)).decodeToString()
                daznEvent(json, face.start, face.opponent.name)
            }.onFailure { Log.w(TAG, "DAZN's guide didn't answer", it) }.getOrNull()
            main.post {
                Log.i(TAG, "game ${face.id}: DAZN event ${event ?: "not found"}")
                if (event != null) found = Triple(face.id, event, SystemClock.elapsedRealtime())
                looking = null
                arrived(app, event)
            }
        }, TAG).start()
    }

    /** The event's found (or not): opened if a hold reached three seconds for it. */
    private fun arrived(context: Context, event: String?) {
        val asked = going ?: return
        going = null
        val intent = event?.let(::daznIntent) ?: launch(context.packageManager, Streamer.DAZN.packageName) ?: return
        try {
            asked.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "DAZN didn't take $intent", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "DAZN didn't take $intent", e)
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
