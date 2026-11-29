package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.widget.LinearLayout
import com.mangoscreencast.tv.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Home's widgets, on the wallpaper above the top row (Home Screen page's choices): Weather, then the Spurs, each
 * shown only while it's on and what it shows is under [STALE_MS] old. What ESPN and Open-Meteo last answered is
 * kept on the TV and shown at once when Home opens; while Home's in front they're asked again when due: the
 * weather every [WEATHER_EVERY_MS], the Spurs every [SPURS_EVERY_MS] or every [LIVE_EVERY_MS] while a game is on.
 * A widget redraws only when what it shows changes. Nothing here is ever focused.
 */
class HomeWidgets @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val dp = resources.displayMetrics.density
    internal val weather = WeatherWidget(context)
    internal val spurs = SpursWidget(context)
    private val store = WidgetStore(context)
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var asking = false

    /** The clock (tests set it). */
    internal var now: () -> Long = System::currentTimeMillis

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            askIfDue()
            handler.postDelayed(this, TICK_MS)
        }
    }

    init {
        orientation = HORIZONTAL
        isFocusable = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        val w = (WIDGET_W_DP * dp).roundToInt()
        val h = (WIDGET_H_DP * dp).roundToInt()
        addView(weather.view, LayoutParams(w, h))
        addView(spurs.view, LayoutParams(w, h))
        show()
    }

    /** Home's in front: show what's kept, and ask again whenever it's due. */
    fun start() {
        running = true
        show()
        handler.removeCallbacks(tick)
        tick.run()
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
    }

    /** Back from the gear's panel: the widgets turned on or off, and the theme's veil. */
    fun applySettings() {
        weather.view.shade = GlassTheme.widgetShade(context)
        spurs.view.shade = GlassTheme.widgetShade(context)
        show()
        if (running) askIfDue()
    }

    /** What's behind them changed (a new wallpaper): their glass frosts it again. */
    fun refreshGlass() {
        weather.view.refresh()
        spurs.view.refresh()
    }

    /** Shows each widget that's on and fresh, Weather first; a widget off leaves its place to the next. */
    fun show() {
        val t = now()
        val settings = HomeScreenSettings(context)
        val forecast = store.weather?.takeIf { settings.weather && t - store.weatherAt < STALE_MS }
            ?.let { runCatching { Weather.parse(it, store.weatherAt) }.getOrNull() }
        if (forecast != null) weather.show(forecast, Weather.SAN_ANTONIO, t)
        weather.view.visibility = if (forecast != null) VISIBLE else GONE

        val face = store.spurs?.takeIf { settings.spurs && t - store.spursAt < STALE_MS }?.let { json ->
            runCatching {
                val last = store.lastPlayed?.let { Spurs.parseEvent(it) ?: Spurs.parseTeam(it).game }
                SpursFace.of(Spurs.parseTeam(json), null, last, t, ZONE)
                    ?.let { it.copy(opponentRecord = store.record(it.opponent.abbreviation).orEmpty()) }
            }.getOrNull()
        }
        if (face != null) spurs.show(face) { side -> store.logo(side.abbreviation) }
        spurs.view.visibility = if (face != null) VISIBLE else GONE
        (spurs.view.layoutParams as? LayoutParams)?.marginStart = if (forecast != null) (GAP_DP * dp).roundToInt() else 0
        visibility = if (forecast == null && face == null) GONE else VISIBLE
        requestLayout()
    }

    /**
     * How often the Spurs are asked: every [LIVE_EVERY_MS] while today's game is in play, or once its time has
     * come until it's over (ESPN's team feed moves on at tip-off, so that's when the game's own feed is needed);
     * at once on the day's first look (a game may be on already); else every [SPURS_EVERY_MS].
     */
    private fun spursEvery(t: Long): Long {
        val today = day(t)
        val watching = store.watchDay == today && store.watchId != null
        return when {
            store.spursLive -> LIVE_EVERY_MS
            watching && t >= store.watchStart && store.watchDone != store.watchId -> LIVE_EVERY_MS
            !watching && store.scoreboardDay != today -> 0L
            else -> SPURS_EVERY_MS
        }
    }

    /** Asks whatever's due now (tests). */
    internal fun tickNow() = askIfDue()

    private fun askIfDue() {
        if (asking) return
        val t = now()
        val settings = HomeScreenSettings(context)
        val weatherDue = settings.weather && t - store.weatherAt >= WEATHER_EVERY_MS
        val spursDue = settings.spurs && t - store.spursAt >= spursEvery(t)
        if (!weatherDue && !spursDue) return
        asking = true
        worker.execute {
            if (weatherDue) runCatching { askWeather() }
            if (spursDue) runCatching { askSpurs() }
            main.execute {
                asking = false
                show()
            }
        }
    }

    private fun askWeather() {
        val json = get(Weather.url(Weather.SAN_ANTONIO)).decodeToString()
        Weather.parse(json, 0L)
        store.weather = json
        store.weatherAt = now()
    }

    /**
     * The Spurs: their team feed (the next game, their record), except while today's game is in play, when only
     * that game's own feed is asked. ESPN's team feed moves on to the next game at tip-off, so Mango keeps
     * today's game (from the team feed while it was still to come, or once a day from today's scoreboard if
     * Mango wasn't on before it began) and follows it in its own feed to the end.
     */
    private fun askSpurs() {
        val t = now()
        val today = day(t)
        val watching = store.watchId?.takeIf { store.watchDay == today }
        if (store.spursLive && watching != null) {
            askGame(watching, t)
            return
        }
        val json = get(Spurs.teamUrl(Spurs.ABBREVIATION)).decodeToString()
        val next = Spurs.parseTeam(json).game
        store.spurs = json
        store.spursAt = t
        store.spursLive = false
        if (next != null && day(next.start) == today) store.watch(next.id, today, next.start)
        var id = store.watchId?.takeIf { store.watchDay == today }
        if (id == null && store.scoreboardDay != today) {
            store.scoreboardDay = today
            id = runCatching { Spurs.findInScoreboard(get(Spurs.scoreboardUrl(compact(t))).decodeToString()) }.getOrNull()
            if (id != null) store.watch(id, today, t)
        }
        if (id != null && id != next?.id) askGame(id, t)
        next?.let { extras(it, today) }
    }

    /** Today's game from its own feed: in play, or over. */
    private fun askGame(id: String, t: Long) {
        val json = get(Spurs.eventUrl(id)).decodeToString()
        val game = Spurs.parseEvent(json) ?: return
        store.spursAt = t
        store.spursLive = game.state == Spurs.State.LIVE
        if (game.state != Spurs.State.PRE) store.lastPlayed = json
        if (game.state == Spurs.State.FINAL) store.watchDone = id
        extras(game, day(t))
    }

    /** The opponent's record (once a day, unless the game has it) and both teams' logos (once). */
    private fun extras(game: Spurs.Game, today: String) {
        val opponent = game.opponent.abbreviation
        if (game.opponentRecord == null && store.recordDay(opponent) != today) {
            runCatching { Spurs.parseRecord(get(Spurs.teamUrl(opponent)).decodeToString()) }.getOrNull()
                ?.let { store.saveRecord(opponent, it, today) }
        }
        for (side in listOf(game.spurs, game.opponent)) {
            val url = side.logo ?: continue
            if (!store.hasLogo(side.abbreviation)) runCatching { store.saveLogo(side.abbreviation, get(url)) }
        }
    }

    private fun compact(time: Long) = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = ZONE }.format(time)

    private fun day(time: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = ZONE }.format(time)

    companion object {
        /** The Spurs and the weather are San Antonio's: Central time. */
        val ZONE: TimeZone = TimeZone.getTimeZone("America/Chicago")

        const val GAP_DP = 16f
        const val TICK_MS = 30_000L
        const val WEATHER_EVERY_MS = 30 * 60_000L
        const val SPURS_EVERY_MS = 30 * 60_000L
        const val LIVE_EVERY_MS = 30_000L
        const val STALE_MS = 3 * 60 * 60_000L

        /** Where asking happens, and where what's answered is shown (tests make both run at once). */
        internal var worker: Executor = Executors.newSingleThreadExecutor { Thread(it, "HomeWidgets") }
        internal var main: Executor = Executor { Handler(Looper.getMainLooper()).post(it) }

        /** Asks an address and gives its answer (tests answer for the web). */
        internal var get: (String) -> ByteArray = ::download

        internal fun reset() {
            worker = Executors.newSingleThreadExecutor { Thread(it, "HomeWidgets") }
            main = Executor { Handler(Looper.getMainLooper()).post(it) }
            get = ::download
        }

        private fun download(url: String): ByteArray {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MangoScreenCast/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw java.io.IOException("HTTP ${connection.responseCode} from $url")
                }
                return connection.inputStream.use { it.readBytes() }
            } finally {
                connection.disconnect()
            }
        }
    }
}

/** What the widgets last had: the two answers and when, the last game seen in play, opponents' records, team logos. */
internal class WidgetStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("home_widgets", Context.MODE_PRIVATE)
    private val logos = File(context.applicationContext.filesDir, "home_logos")
    private val decoded = HashMap<String, Bitmap?>()

    var weather: String?
        get() = prefs.getString("weather", null)
        set(value) = prefs.edit().putString("weather", value).apply()
    var weatherAt: Long
        get() = prefs.getLong("weather_at", 0L)
        set(value) = prefs.edit().putLong("weather_at", value).apply()
    var spurs: String?
        get() = prefs.getString("spurs", null)
        set(value) = prefs.edit().putString("spurs", value).apply()
    var spursAt: Long
        get() = prefs.getLong("spurs_at", 0L)
        set(value) = prefs.edit().putLong("spurs_at", value).apply()
    var spursLive: Boolean
        get() = prefs.getBoolean("spurs_live", false)
        set(value) = prefs.edit().putBoolean("spurs_live", value).apply()

    /** Today's game, to follow in its own feed once it begins; and the day today's scoreboard was looked at. */
    val watchId: String? get() = prefs.getString("watch_id", null)
    val watchDay: String? get() = prefs.getString("watch_day", null)
    val watchStart: Long get() = prefs.getLong("watch_start", Long.MAX_VALUE)
    fun watch(id: String, day: String, start: Long) =
        prefs.edit().putString("watch_id", id).putString("watch_day", day).putLong("watch_start", start).apply()

    /** Today's game once it's over: no need to follow it any more. */
    var watchDone: String?
        get() = prefs.getString("watch_done", null)
        set(value) = prefs.edit().putString("watch_done", value).apply()
    var scoreboardDay: String?
        get() = prefs.getString("scoreboard_day", null)
        set(value) = prefs.edit().putString("scoreboard_day", value).apply()

    /** ESPN's answer from the last time it had a game in play or over (the game's own feed). */
    var lastPlayed: String?
        get() = prefs.getString("last_played", null)
        set(value) = prefs.edit().putString("last_played", value).apply()

    fun record(team: String): String? = prefs.getString("record_$team", null)
    fun recordDay(team: String): String? = prefs.getString("record_day_$team", null)
    fun saveRecord(team: String, record: String, day: String) =
        prefs.edit().putString("record_$team", record).putString("record_day_$team", day).apply()

    private fun logoFile(team: String) = File(logos, "${team.lowercase(Locale.US)}.png")
    fun hasLogo(team: String) = logoFile(team).isFile

    fun saveLogo(team: String, bytes: ByteArray) {
        logos.mkdirs()
        val file = logoFile(team)
        val part = File(logos, "${file.name}.part")
        part.writeBytes(bytes)
        part.renameTo(file)
        synchronized(decoded) { decoded.remove(team) }
    }

    /** A team's logo, at most 128 px across. */
    fun logo(team: String): Bitmap? = synchronized(decoded) {
        decoded.getOrPut(team) {
            val file = logoFile(team)
            if (!file.isFile) return@getOrPut null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 128) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
}
