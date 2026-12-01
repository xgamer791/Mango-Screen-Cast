package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import com.mangoscreencast.tv.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * What Home's widgets and their pages show, one for the whole app: the weather and the Spurs from what
 * Open-Meteo and ESPN last answered, kept on the TV so they're there at once, each until it's [STALE_MS] old.
 * While anyone's looking ([start], [stop]) they're asked again when due: the weather every [WEATHER_EVERY_MS],
 * the Spurs every [SPURS_EVERY_MS] or every [LIVE_EVERY_MS] while a game is on, and once a day the Spurs'
 * schedule and the West's standings, kept as the rows shown (their answers are about a megabyte and 165 KB).
 * Only a widget that's on is asked for. Listeners are told, on the main thread, whenever what's shown changes.
 */
class WidgetData private constructor(private val app: Context) {
    private val store = WidgetStore(app)
    private val handler = Handler(Looper.getMainLooper())
    private val users = HashSet<Any>()
    private val listeners = mutableListOf<() -> Unit>()
    private var asking = false
    private var last: Shown? = null

    /** The clock (tests set it). */
    var now: () -> Long = System::currentTimeMillis

    /** Whether anyone's looking, so what's due is asked for. */
    internal val running: Boolean get() = users.isNotEmpty()

    /** Where the weather is for. */
    val place: Weather.Place = Weather.SAN_ANTONIO

    /** Mango signed in to Chris's ecobee account. */
    val ecobeeAuth = EcobeeAuth(app)

    private var ecobeeJson: String? = null
    private var ecobeeParsed: Ecobee.Thermostat? = null
    private var eventsJson: String? = null
    private var eventsParsed: List<Agenda.Event> = emptyList()

    /** The ecobee, while signed in and under [ECOBEE_STALE_MS] old (what it says goes out of date fast). */
    val thermostat: Ecobee.Thermostat?
        get() {
            if (!ecobeeAuth.signedIn) return null
            val json = store.ecobee ?: return null
            if (now() - store.ecobeeAt >= ECOBEE_STALE_MS) return null
            if (json !== ecobeeJson) {
                ecobeeParsed = runCatching { Ecobee.parse(json) }.getOrNull()
                ecobeeJson = json
            }
            return ecobeeParsed
        }

    /** The calendars' events that haven't ended, in order (none until a calendar's added, or while it's never answered). */
    val events: List<Agenda.Event>
        get() {
            val json = store.events ?: return emptyList()
            if (HomeScreenSettings(app).calendarLinks.isEmpty()) return emptyList()
            if (json !== eventsJson) {
                eventsParsed = runCatching { Agenda.fromJson(json) }.getOrNull().orEmpty()
                eventsJson = json
            }
            val t = now()
            return eventsParsed.filter { it.end > t }
        }

    /** Whether the calendars have answered since they were last changed. */
    val calendarsRead: Boolean get() = store.eventsLinks == HomeScreenSettings(app).calendarLinks.joinToString("\n") && store.events != null

    private var weatherJson: String? = null
    private var weatherParsed: Weather.Forecast? = null
    private var teamJson: String? = null
    private var teamParsed: Spurs.Team? = null
    private var playedJson: String? = null
    private var playedParsed: Spurs.Game? = null

    /** The weather, while it's under [STALE_MS] old. */
    val forecast: Weather.Forecast?
        get() {
            val json = store.weather ?: return null
            val at = store.weatherAt
            if (now() - at >= STALE_MS) return null
            if (json !== weatherJson) {
                weatherParsed = runCatching { Weather.parse(json, at) }.getOrNull()
                weatherJson = json
            }
            return weatherParsed
        }

    /**
     * The Spurs' game as the widget shows it (the next one, the one in play, or the result until 6 the next
     * morning), while it's under [STALE_MS] old. The opponent's record is the game's own, else the one kept.
     */
    val spurs: SpursFace? get() = spursFace(fresh = true)

    /**
     * The Spurs' game as [spurs] has it, however old what's kept is: for holding the widget (SpursWatch), which
     * needs only the game's id, tip-off, sides and broadcasters, none of which go out of date.
     */
    val spursGame: SpursFace? get() = spursFace(fresh = false)

    private fun spursFace(fresh: Boolean): SpursFace? {
        val t = now()
        val json = store.spurs ?: return null
        if (fresh && t - store.spursAt >= STALE_MS) return null
        if (json !== teamJson) {
            teamParsed = runCatching { Spurs.parseTeam(json) }.getOrNull()
            teamJson = json
        }
        val team = teamParsed ?: return null
        val played = store.lastPlayed
        if (played !== playedJson) {
            playedParsed = played?.let { runCatching { Spurs.parseEvent(it) ?: Spurs.parseTeam(it).game }.getOrNull() }
            playedJson = played
        }
        val face = runCatching { SpursFace.of(team, null, playedParsed, t, ZONE) }.getOrNull() ?: return null
        return face.copy(opponentRecord = face.opponentRecord.ifEmpty { store.record(face.opponent.abbreviation).orEmpty() })
    }

    /** The Spurs' next [count] games from their schedule, those that haven't begun. */
    fun upcoming(count: Int): List<Spurs.Upcoming> {
        val t = now()
        return store.upcoming.filter { it.start > t }.take(count)
    }

    /** The Western Conference, best first. */
    val west: List<Spurs.Standing> get() = store.west

    /** A team's logo for dark backgrounds, by its abbreviation, once it's been kept. */
    fun logo(team: String): Bitmap? = store.logo(team)

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** [user] (Home, a page) is in front: show what's kept, and ask again whenever it's due while anyone is. */
    fun start(user: Any) {
        val first = users.isEmpty()
        users += user
        if (!first) return
        if (last == null) last = shown()
        handler.removeCallbacks(tick)
        tick.run()
    }

    fun stop(user: Any) {
        users -= user
        if (users.isEmpty()) handler.removeCallbacks(tick)
    }

    /** A widget was turned on: ask for it at once if it's due. */
    fun refresh() {
        if (running) askIfDue()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            askIfDue()
            check()
            handler.postDelayed(this, TICK_MS)
        }
    }

    /** Asks whatever's due now, and tells the listeners of what changed (tests). */
    internal fun tickNow() {
        askIfDue()
        check()
    }

    /** What's shown at this moment: what listeners are told about when it changes. */
    private data class Shown(
        val forecast: Weather.Forecast?,
        val spurs: SpursFace?,
        val upcoming: List<Spurs.Upcoming>,
        val west: List<Spurs.Standing>,
        val logos: Int,
        val thermostat: Ecobee.Thermostat?,
        val ecobeeSignedIn: Boolean,
        val events: List<Agenda.Event>,
        val today: String,
        val ecobeeTrouble: String?,
    )

    private fun shown() = Shown(
        forecast, spurs, upcoming(SCHEDULE_KEPT), west, store.logosKept, thermostat, ecobeeAuth.signedIn, events, day(now()), ecobeeTrouble,
    )

    private fun check() {
        val shown = shown()
        if (shown == last) return
        last = shown
        for (listener in listeners.toList()) listener()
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

    private fun askIfDue() {
        if (asking) return
        val t = now()
        val settings = HomeScreenSettings(app)
        val today = day(t)
        // An answer kept by a Mango from before the widgets' sizes has no hours: asked again at once.
        val weatherDue = settings.weather &&
            (t - store.weatherAt >= WEATHER_EVERY_MS || store.weather?.contains("\"hourly\"") == false)
        val spursDue = settings.spurs && t - store.spursAt >= spursEvery(t)
        val dailyDue = settings.spurs && (store.scheduleDay != today || store.westDay != today) &&
            t - store.dailyAskedAt >= SPURS_EVERY_MS
        // The ecobee every three minutes, as ecobee asks; a failed ask tried again after a minute.
        val ecobeeDue = (settings.on(HomeScreenSettings.Widget.ECOBEE) || ecobeeWatched) && ecobeeAuth.signedIn &&
            t - store.ecobeeAt >= ECOBEE_EVERY_MS && t - store.ecobeeTriedAt >= RETRY_MS
        val links = settings.calendarLinks
        val calendarDue = settings.on(HomeScreenSettings.Widget.CALENDAR) && links.isNotEmpty() &&
            (store.eventsLinks != links.joinToString("\n") || t - store.eventsAt >= CALENDAR_EVERY_MS || store.eventsDay != today) &&
            t - store.eventsTriedAt >= RETRY_MS
        if (!weatherDue && !spursDue && !dailyDue && !ecobeeDue && !calendarDue) return
        asking = true
        worker.execute {
            if (weatherDue) runCatching { askWeather() }
            if (spursDue) runCatching { askSpurs() }
            if (dailyDue) askDaily(t)
            if (ecobeeDue) runCatching { askEcobee() }
            if (calendarDue) runCatching { askCalendars(links) }
            main.execute {
                asking = false
                check()
            }
        }
    }

    /** The ecobee's state now; what went wrong kept for the page ([ecobeeTrouble]) when it didn't come. */
    private fun askEcobee() {
        store.ecobeeTriedAt = now()
        try {
            val json = ecobeeAuth.api(Ecobee.readUrl())
            if (Ecobee.parse(json) == null) throw java.io.IOException("ecobee lists no thermostat on this account")
            store.ecobee = json
            store.ecobeeAt = now()
            ecobeeTrouble = null
        } catch (e: Exception) {
            ecobeeTrouble = when (e) {
                is EcobeeAuth.SignedOut -> null
                is java.net.UnknownHostException, is java.net.SocketTimeoutException, is java.net.ConnectException -> "Mango couldn't reach ecobee."
                else -> e.message?.take(120) ?: "ecobee didn't answer."
            }
            throw e
        }
    }

    /** Why the ecobee last didn't come, while it hasn't since. */
    @Volatile var ecobeeTrouble: String? = null
        private set

    /** The ecobee's page is open: it's asked for even while its widget isn't on Home. */
    var ecobeeWatched = false

    /**
     * Every calendar's events from a day ago to [CALENDAR_DAYS] ahead, repeats laid out, kept as their rows (a
     * calendar's whole file can be megabytes). A calendar that doesn't answer leaves the others shown.
     */
    private fun askCalendars(links: List<String>) {
        val t = now()
        store.eventsTriedAt = t
        val start = java.util.Calendar.getInstance(ZONE).apply {
            timeInMillis = t
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis - Agenda.DAY_MS
        val until = start + (CALENDAR_DAYS + 1) * Agenda.DAY_MS
        var answered = 0
        val events = links.flatMap { link ->
            runCatching { Agenda.parse(get(Agenda.address(link)).decodeToString(), start, until, ZONE) }
                .onSuccess { answered++ }.getOrNull().orEmpty()
        }.sortedWith(compareBy({ it.start }, { !it.allDay }, { it.title }))
        if (answered == 0) return
        store.events = Agenda.toJson(events)
        store.eventsAt = t
        store.eventsDay = day(t)
        store.eventsLinks = links.joinToString("\n")
    }

    /** The ecobee asked for at once: the page opening, or after a change (ecobee takes a moment to apply it). */
    fun ecobeeNow(delayMs: Long = 0L) {
        handler.postDelayed({
            worker.execute {
                runCatching { askEcobee() }
                main.execute { check() }
            }
        }, delayMs)
    }

    /**
     * A change to the ecobee ([Ecobee.holdBody] and the rest), sent; [done] is told on the main thread (null when it
     * went, else why not), and the ecobee is asked again a few seconds later to show what it's doing now.
     */
    fun ecobeeChange(body: String, done: (String?) -> Unit) {
        worker.execute {
            val trouble = try {
                Ecobee.checkAnswer(ecobeeAuth.api(Ecobee.WRITE_URL, body))
                null
            } catch (_: EcobeeAuth.SignedOut) {
                "Mango's no longer signed in to ecobee."
            } catch (e: Exception) {
                "ecobee didn't take that (${e.message?.take(80) ?: "no answer"})."
            }
            main.execute {
                done(trouble)
                if (trouble == null) {
                    ecobeeNow(ECOBEE_SETTLE_MS)
                    ecobeeNow(ECOBEE_SETTLE_MS * 4)
                }
                check()
            }
        }
    }

    /** Signing in or out of ecobee, or a calendar link changed: what's shown is checked again, and asked for at once. */
    fun accountsChanged() {
        if (!ecobeeAuth.signedIn) store.ecobee = null
        store.ecobeeTriedAt = 0L
        store.eventsTriedAt = 0L
        if (running) askIfDue()
        check()
    }

    /** Runs [work] where WidgetData asks the web (signing in), then [done] on the main thread. */
    fun <T> background(work: () -> T, done: (T) -> Unit) {
        worker.execute {
            val result = work()
            main.execute { done(result) }
        }
    }

    private fun askWeather() {
        val json = get(Weather.url(place)).decodeToString()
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
        for (side in listOf(game.spurs, game.opponent)) keepLogo(side.abbreviation, side.logo)
    }

    /**
     * Once a day: the Spurs' next games from their schedule and the West from the standings, each kept as its rows
     * only, and the logos of the teams in them (once). A failed ask is tried again [SPURS_EVERY_MS] later.
     */
    private fun askDaily(t: Long) {
        val today = day(t)
        store.dailyAskedAt = t
        if (store.scheduleDay != today) runCatching {
            store.upcoming = Spurs.parseSchedule(get(Spurs.scheduleUrl(Spurs.ABBREVIATION)).decodeToString(), t, SCHEDULE_KEPT)
            store.scheduleDay = today
        }
        if (store.westDay != today) runCatching {
            val west = Spurs.parseWestStandings(get(Spurs.STANDINGS_URL).decodeToString())
            if (west.isNotEmpty()) {
                store.west = west
                store.westDay = today
            }
        }
        for (game in store.upcoming) keepLogo(game.opponent.abbreviation, game.opponent.logo)
        for (team in store.west) keepLogo(team.abbreviation, team.logo)
    }

    private fun keepLogo(team: String, url: String?) {
        if (url == null || store.hasLogo(team)) return
        runCatching { store.saveLogo(team, get(url)) }
    }

    private fun compact(time: Long) = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = ZONE }.format(time)

    private fun day(time: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = ZONE }.format(time)

    companion object {
        /** The Spurs and the weather are San Antonio's: Central time. */
        val ZONE: TimeZone = TimeZone.getTimeZone("America/Chicago")

        const val TICK_MS = 30_000L
        const val WEATHER_EVERY_MS = 30 * 60_000L
        const val SPURS_EVERY_MS = 30 * 60_000L
        const val LIVE_EVERY_MS = 30_000L
        const val STALE_MS = 3 * 60 * 60_000L

        /** The ecobee every three minutes (ecobee's own advice), shown until it's half an hour old. */
        const val ECOBEE_EVERY_MS = 3 * 60_000L
        const val ECOBEE_STALE_MS = 30 * 60_000L

        /** How long ecobee takes to show a change in what it answers. */
        const val ECOBEE_SETTLE_MS = 4_000L

        /** The calendars every quarter of an hour, their events from yesterday to five weeks ahead. */
        const val CALENDAR_EVERY_MS = 15 * 60_000L
        const val CALENDAR_DAYS = 35

        /** A failed ecobee or calendar ask is tried again after a minute. */
        const val RETRY_MS = 60_000L

        /** The games kept from the schedule: the five the Spurs page shows, and one for the game begun since. */
        const val SCHEDULE_KEPT = 6

        private var instance: WidgetData? = null

        /** The app's one WidgetData. */
        fun of(context: Context): WidgetData = synchronized(this) {
            val app = context.applicationContext
            instance?.takeIf { it.app === app } ?: WidgetData(app).also { instance = it }
        }

        /** Where asking happens, and where what's answered is shown (tests make both run at once). */
        internal var worker: Executor = Executors.newSingleThreadExecutor { Thread(it, "WidgetData") }
        internal var main: Executor = Executor { Handler(Looper.getMainLooper()).post(it) }

        /** Asks an address and gives its answer (tests answer for the web). */
        internal var get: (String) -> ByteArray = ::download

        /** Drops the app's WidgetData, as a new process would (what's kept on the TV stays). */
        internal fun forget() = synchronized(this) {
            instance?.let {
                it.users.clear()
                it.handler.removeCallbacks(it.tick)
            }
            instance = null
        }

        internal fun reset() {
            forget()
            worker = Executors.newSingleThreadExecutor { Thread(it, "WidgetData") }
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

/**
 * What the widgets last had: the two answers and when, the last game seen in play, opponents' records, team
 * logos, and the rows kept from the schedule and the standings (with the day each was asked for).
 */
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

    /** ecobee's last answer and when; and when it was last asked, answered or not. */
    var ecobee: String?
        get() = prefs.getString("ecobee", null)
        set(value) = prefs.edit().putString("ecobee", value).apply()
    var ecobeeAt: Long
        get() = prefs.getLong("ecobee_at", 0L)
        set(value) = prefs.edit().putLong("ecobee_at", value).apply()
    var ecobeeTriedAt: Long
        get() = prefs.getLong("ecobee_tried_at", 0L)
        set(value) = prefs.edit().putLong("ecobee_tried_at", value).apply()

    /** The calendars' events kept (Agenda's rows), when, the day, and the links they came from. */
    var events: String?
        get() = prefs.getString("events", null)
        set(value) = prefs.edit().putString("events", value).apply()
    var eventsAt: Long
        get() = prefs.getLong("events_at", 0L)
        set(value) = prefs.edit().putLong("events_at", value).apply()
    var eventsTriedAt: Long
        get() = prefs.getLong("events_tried_at", 0L)
        set(value) = prefs.edit().putLong("events_tried_at", value).apply()
    var eventsDay: String?
        get() = prefs.getString("events_day", null)
        set(value) = prefs.edit().putString("events_day", value).apply()
    var eventsLinks: String?
        get() = prefs.getString("events_links", null)
        set(value) = prefs.edit().putString("events_links", value).apply()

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

    /** When the schedule and standings were last asked for, and the day each was last answered. */
    var dailyAskedAt: Long
        get() = prefs.getLong("daily_at", 0L)
        set(value) = prefs.edit().putLong("daily_at", value).apply()
    var scheduleDay: String?
        get() = prefs.getString("schedule_day", null)
        set(value) = prefs.edit().putString("schedule_day", value).apply()
    var westDay: String?
        get() = prefs.getString("west_day", null)
        set(value) = prefs.edit().putString("west_day", value).apply()

    private var upcomingJson: String? = null
    private var upcomingRows: List<Spurs.Upcoming> = emptyList()

    /** The games coming up, as their rows. */
    var upcoming: List<Spurs.Upcoming>
        get() {
            val json = prefs.getString("schedule_rows", null)
            if (json !== upcomingJson) {
                upcomingRows = json?.let { runCatching { upcomingFrom(JSONArray(it)) }.getOrNull() }.orEmpty()
                upcomingJson = json
            }
            return upcomingRows
        }
        set(value) = prefs.edit().putString("schedule_rows", upcomingTo(value).toString()).apply()

    private var westJson: String? = null
    private var westRows: List<Spurs.Standing> = emptyList()

    /** The Western Conference, as its rows. */
    var west: List<Spurs.Standing>
        get() {
            val json = prefs.getString("west_rows", null)
            if (json !== westJson) {
                westRows = json?.let { runCatching { westFrom(JSONArray(it)) }.getOrNull() }.orEmpty()
                westJson = json
            }
            return westRows
        }
        set(value) = prefs.edit().putString("west_rows", westTo(value).toString()).apply()

    private fun upcomingTo(games: List<Spurs.Upcoming>) = JSONArray(games.map { game ->
        JSONObject().put("id", game.id).put("start", game.start).put("abbreviation", game.opponent.abbreviation)
            .put("name", game.opponent.name).put("logo", game.opponent.logo ?: JSONObject.NULL)
            .put("home", game.spursHome).put("watch", JSONArray(game.watch))
    })

    private fun upcomingFrom(rows: JSONArray) = (0 until rows.length()).map { rows.getJSONObject(it) }.map { row ->
        val watch = row.getJSONArray("watch")
        Spurs.Upcoming(
            id = row.getString("id"),
            start = row.getLong("start"),
            opponent = Spurs.Side(row.getString("abbreviation"), row.getString("name"), row.optString("logo").takeUnless { row.isNull("logo") }, null),
            spursHome = row.getBoolean("home"),
            watch = (0 until watch.length()).map { watch.getString(it) },
        )
    }

    private fun westTo(teams: List<Spurs.Standing>) = JSONArray(teams.map { team ->
        JSONObject().put("rank", team.rank).put("abbreviation", team.abbreviation).put("name", team.name)
            .put("wins", team.wins).put("losses", team.losses).put("behind", team.gamesBehind)
            .put("logo", team.logo ?: JSONObject.NULL)
    })

    private fun westFrom(rows: JSONArray) = (0 until rows.length()).map { rows.getJSONObject(it) }.map { row ->
        Spurs.Standing(
            rank = row.getInt("rank"),
            abbreviation = row.getString("abbreviation"),
            name = row.getString("name"),
            wins = row.getInt("wins"),
            losses = row.getInt("losses"),
            gamesBehind = row.getString("behind"),
            logo = row.optString("logo").takeUnless { row.isNull("logo") },
        )
    }

    /** How many logos this process has kept: a new one is something new to show. */
    @Volatile var logosKept = 0
        private set

    private fun logoFile(team: String) = File(logos, "${team.lowercase(Locale.US)}.png")
    fun hasLogo(team: String) = logoFile(team).isFile

    fun saveLogo(team: String, bytes: ByteArray) {
        logos.mkdirs()
        val file = logoFile(team)
        val part = File(logos, "${file.name}.part")
        part.writeBytes(bytes)
        part.renameTo(file)
        synchronized(decoded) { decoded.remove(team) }
        logosKept++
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
