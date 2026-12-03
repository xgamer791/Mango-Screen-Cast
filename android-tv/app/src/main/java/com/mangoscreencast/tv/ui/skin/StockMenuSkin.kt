package com.mangoscreencast.tv.ui.skin

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import com.mangoscreencast.tv.Settings
import com.mangoscreencast.tv.picture.PicturePresets
import com.mangoscreencast.tv.picture.PicturePresetsActivity
import com.mangoscreencast.tv.picture.PresetRows
import com.mangoscreencast.tv.shell.Pairing
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.AppGrid
import com.mangoscreencast.tv.ui.Canvas1440Layout
import com.mangoscreencast.tv.ui.GearKeyService
import com.mangoscreencast.tv.ui.PanelFrost
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * The TV's own menus, re-drawn Mango's way. The TV's settings (com.android.tv.settings) and Hisense's
 * panels (com.vt.*: Picture, Sound, Inputs) belong to other apps: Mango can't restyle them, and Hisense's
 * run as the system and drive the picture hardware, so it can't stand in for them either. So while one of
 * them is in front, the gear's service (GearKeyService, the accessibility service) reads what's on it
 * (SkinExtract) and this puts Mango's drawing of that (SkinView) over it, in a window of the service's
 * that takes no focus and no keys. The TV's own menu stays the window with the focus underneath: it gets
 * the remote's keys and does everything, and Mango's drawing follows it, row for row, as it's read again
 * each time it changes. Every setting works because it's still theirs that's being used.
 *
 * It fails safe. The drawing comes down at once when their window is no longer in front, when a keyboard
 * comes up (which has to be seen), and when what's on screen can't be read as a menu, whose own look then
 * shows. A menu that can't be read for a moment, as one page gives way to the next, keeps the last drawing
 * that moment ([GRACE_MS]) rather than flash theirs. Anything going wrong takes it down.
 *
 * Their list has views only for the rows on its screen, so a reading is a window onto the page, and its
 * rows at the edges come and go as the list moves. What's drawn is the page as it's remembered (SkinMemory):
 * every row read so far, each reading laid over it, so a row that's only out of their view stays in Mango's.
 *
 * Mango's own screens that open one of these menus say so first ([expect]), and the glass is up before the
 * TV's menu is, so theirs is never seen opening. A menu the remote's own key opens (Hisense's quick menu) is
 * followed from the moment its window is put on screen, before it has the focus: that's heard at once, where
 * its taking the focus is heard late. Hisense's own notice that one of its menus is coming (PanelNotifications)
 * comes sooner still, before its window is seen at all, and the strip last drawn of it goes up on that.
 *
 * Mango Screen Cast's settings have Rebuilt TV menus to turn all this off (Settings.rebuiltTvMenus), and it's
 * left alone while Mango pairs with the TV (Pairing), which works the TV's settings itself.
 */
class StockMenuSkin internal constructor(private val context: Context, private val screen: Screen) {
    /** What the service can see and hear of the screen. */
    internal interface Screen {
        /** The app whose window is in front; null when there's none to be read. */
        fun front(): String?

        /**
         * What's in front, read now: off the main thread. `afresh` reads it all again, forgetting what was
         * read before, for a menu that changed without saying so.
         */
        fun look(afresh: Boolean): Sight

        /** Hears everything a menu does (`closely`), or only which windows come and go. */
        fun listen(closely: Boolean)

        /** A window of theirs among the windows on screen, in front or not yet; null for none. Off the main thread. */
        fun spot(): Spot?

        /** A picture of the whole screen as it is, to `got` on any thread; null where there's none to be had. */
        fun shoot(got: (Bitmap?) -> Unit)

        /** Back, as the remote's Back key: it closes their panel when Mango opens a page of its own in its place. */
        fun back() {}
    }

    /**
     * A window of theirs on screen: whose, which, where, whether it's the one in front, and every window
     * that's on screen with it (so one that was given up on is known again only while it lasts).
     */
    internal class Spot(val pkg: String, val id: Int, val bounds: SkinBounds, val inFront: Boolean, val ids: Set<Int>)

    /**
     * What was in front at one look: whose window (null for none), whether a keyboard is on screen, and
     * the views of the menu there, when it's one of the TV's.
     */
    internal class Sight(
        val front: String?, val keyboard: Boolean, val root: SkinNode?,
        /** The views are of a window of theirs that's on screen and hasn't the focus yet. */
        val ahead: Boolean = false,
    )

    private val main = Handler(Looper.getMainLooper())
    private val windows = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val settings by lazy { Settings(context.applicationContext) }

    /** Where the screen is read: one thread, off the main one, so a reading never holds up a frame of the drawing. */
    internal var reader: Executor = Executors.newSingleThreadExecutor()
    internal var clock: () -> Long = SystemClock::uptimeMillis

    /** Whether one of their menus is being followed, and which following it is (a reading from one before is dropped). */
    private var watching = false
    private var session = 0

    /** The drawing, while it's on screen. */
    private var view: SkinView? = null

    /** Every row read so far of the page that's up: their list only ever shows a few of them (SkinMemory). */
    private val memory = SkinMemory()

    /** The screen behind a panel, frosted, when one of Mango's screens opened the menu ([expect]). */
    private var behind: Bitmap? = null

    /**
     * What was behind one of Hisense's menus before it came, as it is: the page of Mango's behind it (Home), or the
     * screen as it was when their notice came; what a strip hides theirs with. And that screen frosted: what
     * the strip's glass is over when it isn't Home (over Home it's the wallpaper's, as the dock's is).
     */
    private var backdrop: Bitmap? = null
    private var stripFrost: Bitmap? = null

    /** Home's app grid, its name and its dock's ends kept out of the way while the strip is drawn as its dock. */
    private var quieted: java.lang.ref.WeakReference<AppGrid>? = null

    /** When the remembered strip went up on their notice (0 when it didn't), and when their notice came. */
    private var noticeDrawnAt = 0L
    private var noticeAt = 0L

    /** Until when the glass waits for a menu that Mango opened; when a menu was last read. */
    private var expectUntil = 0L
    private var lastMenu = 0L

    /**
     * The wait is for a window of theirs that was seen on screen before it had the focus, over whatever app
     * is in front; which window; and the windows given up on, which aren't followed again while they last.
     */
    private var spotted = false
    private var spottedId: Int? = null
    private val ignored = HashSet<Int>()
    private var spotting = false

    /**
     * The last strip drawn for each of their apps (Hisense's quick menu), and when: it's drawn again at once
     * the next time that app's window is heard of, before anything of it can be read, and the first reading
     * puts right whatever has changed. Kept while the service lasts, and written down so it outlasts Mango.
     */
    private val strips = HashMap<String, Pair<SkinMenu, Long>>()
    private val kept by lazy { context.applicationContext.getSharedPreferences(KEPT, Context.MODE_PRIVATE) }
    internal var today: () -> Long = System::currentTimeMillis

    /** Whose menu is followed, the strip last drawn of it, and which tile had the focus as it opened. */
    private var theirApp: String? = null
    private var lastStrip: SkinMenu? = null
    private var opened: String? = null

    /** When their menu was first heard of and how, and whether it's been drawn since: said in the log, once. */
    private var heardAt = 0L
    private var heardBy = ""
    private var drew = false
    private var wakes = 0

    /** A reading is asked for, or under way; another is wanted after it; the next reads afresh. */
    private var queued = false
    private var reading = false
    private var again = false
    private var afresh = false
    private var lastRead = 0L

    /**
     * Mango's own rows in Hisense's Display & Picture (Picture Presets, Save Preset), and the page they're added
     * to as it was last read; and whether the drawing is waiting for Mango's page for one of them to come up.
     */
    private val presetRows = PresetRows(
        PresetRows.Words(
            context.getString(R.string.picture_presets), context.getString(R.string.picture_presets_about),
            context.getString(R.string.picture_preset_save), context.getString(R.string.picture_preset_save_about),
        ) { PicturePresets(context).current },
        open = ::openPreset,
        redraw = ::redraw,
    )
    private var page: SkinMenu? = null
    private var handingOff = false

    /** Whether Mango's drawing of a menu is on screen now. */
    val showing: Boolean get() = view != null

    /** The menu drawn now. */
    internal val shown: SkinMenu? get() = view?.menu

    /** The drawing itself, while it's on screen. */
    internal val drawing: SkinView? get() = view

    private fun wanted() = settings.rebuiltTvMenus && !Pairing.underWay

    private fun expecting(now: Long = clock()) = now < expectUntil

    /**
     * Something happened on screen (GearKeyService): a window of `pkg`'s came to the front, or, while a menu
     * is followed, anything at all in it changed.
     */
    fun onEvent(type: Int, pkg: String) {
        val window = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!watching) {
            if (window && skinned(pkg)) {
                if (wanted()) {
                    heard("its window taking the focus")
                    start()
                    theirApp = pkg
                    drawRemembered(pkg)
                } else {
                    say("their menu is up and not followed: switch ${settings.rebuiltTvMenus}, pairing ${Pairing.underWay}")
                }
            } else if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED && wanted()) {
                // A window came or went: one of theirs is followed from the moment it's put on screen.
                lookForTheirs()
            }
            return
        }
        if (!wanted()) return stop()
        if (window && !skinned(pkg)) {
            // Another app's window: if it's the one in front now, theirs has gone, and the drawing with it,
            // at once. A menu Mango opened is waited for while Mango's own screens come and go.
            val front = try {
                screen.front()
            } catch (_: RuntimeException) {
                null
            }
            val mango = front == context.packageName
            if (!skinned(front) && !(expecting() && (spotted || front == null || mango))) return stop()
        }
        // Mango's own drawing changes as it follows theirs: that's nothing to read again.
        if (pkg == context.packageName && !window) return
        queue(false)
    }

    /**
     * The service has just been connected, or connected again (the system lets go of every accessibility
     * service for a moment whenever another tool reads the screen): if one of their menus is in front
     * already, it's followed from now, without waiting for its window to say anything.
     */
    fun wake() {
        wakes = 0
        main.removeCallbacks(wakeAgain)
        tryWake()
    }

    /** The system may not have the screen to hand the moment the service is connected: it's looked at a few times. */
    private val wakeAgain = Runnable { tryWake() }

    private fun tryWake() {
        if (watching || !wanted()) return
        val front = try {
            screen.front()
        } catch (_: RuntimeException) {
            null
        }
        if (skinned(front)) {
            heard("the service being connected")
            start()
            return
        }
        lookForTheirs()
        if (++wakes < WAKE_TRIES) main.postDelayed(wakeAgain, WAKE_MS)
    }

    /**
     * Looks through the windows on screen for one of theirs, and follows it if there is one: before it has
     * the focus, and so before anything of it would otherwise be heard. Where its place says how it's laid
     * out, the glass goes up there at once; its views are read for as long as [EXPECT_MS] without its having
     * the focus, and then it's given up on.
     */
    private fun lookForTheirs() {
        if (spotting) return
        spotting = true
        reader.execute {
            val spot = try {
                screen.spot()
            } catch (t: Throwable) {
                null
            }
            main.post {
                spotting = false
                if (spot == null) ignored.clear() else ignored.retainAll(spot.ids)
                if (spot == null || watching || !wanted() || spot.id in ignored) return@post
                heard("a window of theirs put on screen")
                try {
                    start()
                    spotted = !spot.inFront
                    spottedId = spot.id
                    expectUntil = clock() + EXPECT_MS
                    main.removeCallbacks(expectEnd)
                    main.postDelayed(expectEnd, EXPECT_MS)
                    theirApp = spot.pkg
                    drawRemembered(spot.pkg)
                    val glass = glassFor(spot)
                    if (glass != null && view == null) put { it.expect(glass.first, glass.second) }
                } catch (e: RuntimeException) {
                    Log.w(TAG, "couldn't follow their window", e)
                    stop()
                }
            }
        }
    }

    /** How a window of theirs will be laid out, where its place says: a page, a panel down a side, a strip; else null. */
    private fun glassFor(spot: Spot): Pair<SkinMenu.Layout, SkinBounds>? {
        val width = context.resources.displayMetrics.widthPixels
        val height = context.resources.displayMetrics.heightPixels
        val place = spot.bounds
        return when {
            place.empty -> null
            // A window as big as the screen: the TV's settings fill it; Hisense's may be a pane, a strip or an island in it.
            place.width >= width * 0.9f && place.height >= height * 0.9f ->
                if (spot.pkg == TV_SETTINGS) SkinMenu.Layout.PAGE to SkinBounds.NONE else null
            place.width >= width * 0.6f && place.height <= height * 0.4f -> SkinMenu.Layout.STRIP to place
            place.height >= height * 0.5f -> SkinMenu.Layout.PANEL to place
            else -> null
        }
    }

    /**
     * One of Hisense's windows was heard of that Mango didn't open: the strip last drawn of that app goes up
     * at once, before anything is read, so theirs isn't seen while it's read. The first reading puts it right,
     * or takes its place if what's there isn't a strip; with nothing read in [EXPECT_MS] it comes down. Never
     * one older than a day, and never for the TV's settings, whose pages are all different.
     */
    private fun drawRemembered(pkg: String) {
        if (view != null || !pkg.startsWith(HISENSE)) return
        copyBehind(clean = false)
        val menu = recall(pkg) ?: return
        expectUntil = clock() + EXPECT_MS
        main.removeCallbacks(expectEnd)
        main.postDelayed(expectEnd, EXPECT_MS)
        put { it.show(menu) }
        if (view != null) Log.i(TAG, "drew the remembered strip at once")
    }

    /**
     * One of Hisense's apps has said in a notification that one of its menus is coming (PanelNotifications): its
     * window is seen about a third of a second later. So the strip last drawn for it goes up now, before their
     * window can be seen, and what's behind is copied now, while nothing of theirs is in it; their window is
     * waited for, over whatever app is in front, for [EXPECT_MS], and the drawing comes down if it doesn't come.
     * Not when Mango is following a menu already or has opened one itself.
     */
    fun onNotice(pkg: String) {
        if (!wanted() || watching || view != null || expecting() || !pkg.startsWith(HISENSE) || pkg == HISENSE_LIVE_TV) return
        try {
            heard("their notice")
            noticeAt = clock()
            start()
            spotted = true
            theirApp = pkg
            expectUntil = clock() + EXPECT_MS
            main.removeCallbacks(expectEnd)
            main.postDelayed(expectEnd, EXPECT_MS)
            copyBehind(clean = true)
            // Their strip isn't on screen yet, so there's none to cover: the dock alone, until it's read where it is.
            val menu = recall(pkg)?.let { it.copy(bounds = SkinBounds.NONE) } ?: return
            put { it.show(menu) }
            if (view != null) noticeDrawnAt = clock()
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't answer their notice", e)
            stop()
        }
    }

    /**
     * Copies what's behind their menu, to put round the strip's dock where their strip is. Over one of Mango's own
     * pages (Home, where the quick menu is mostly opened) that's the page's own picture, which nothing of theirs is
     * ever in: Home's name and dock's ends are put away first (AppGrid.quiet), and the copy taken once Home has
     * been drawn without them. Over another app, a picture of the screen, only while their window can't be in it
     * yet (`clean`: on their notice), and frosted for the strip's glass too.
     */
    private fun copyBehind(clean: Boolean) {
        val mine = session
        val screen = context.resources.displayMetrics
        val page = Canvas1440Layout.onScreen()
        if (page == null) {
            if (clean) shootBehind(mine, screen.widthPixels, screen.heightPixels)
            return
        }
        try {
            val grid = page.page?.findViewById<AppGrid>(R.id.app_grid)
            if (grid != null) {
                grid.quiet(true)
                quieted = java.lang.ref.WeakReference(grid)
            }
            val copy = {
                if (mine == session) {
                    page.copy(screen.widthPixels / 2, screen.heightPixels / 2) { picture ->
                        if (mine == session && picture != null) {
                            backdrop = picture
                            view?.backdrop = picture
                        }
                    }
                }
            }
            // Once Home has drawn itself without them: the frame now, then the next.
            if (grid == null) copy() else page.postOnAnimation { page.postOnAnimation { copy() } }
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't copy the page behind their menu", e)
        }
    }

    /** A picture of the screen as it is, before their window's in it: put round the strip's dock, and frosted for its glass. */
    private fun shootBehind(mine: Int, width: Int, height: Int) {
        val app = context.applicationContext
        screen.shoot { full ->
            if (full == null) return@shoot
            var picture: Bitmap? = null
            var frost: Bitmap? = null
            try {
                picture = Bitmap.createScaledBitmap(full, width / 2, height / 2, true)
                val small = Bitmap.createScaledBitmap(full, PanelFrost.WIDTH, (PanelFrost.WIDTH.toFloat() * height / width).toInt().coerceAtLeast(1), true)
                frost = PanelFrost.frostOf(app, if (small === full || small === picture) small.copy(Bitmap.Config.ARGB_8888, false) else small)
                if (full !== picture) full.recycle()
            } catch (t: Throwable) {
                Log.w(TAG, "couldn't frost the screen behind their menu", t)
            }
            main.post {
                if (mine == session) {
                    backdrop = picture ?: backdrop
                    stripFrost = frost ?: stripFrost
                    view?.backdrop = backdrop
                    view?.stripFrost = stripFrost
                }
            }
        }
    }

    /** The strip last drawn for `pkg`, if it's less than a day old. */
    private fun recall(pkg: String): SkinMenu? {
        val known = strips[pkg] ?: read(kept.getString(pkg, null))?.also { strips[pkg] = it } ?: return null
        return known.first.takeIf { today() - known.second in 0..STRIP_KEPT_MS }
    }

    /** Keeps `strip` as the one last drawn for `pkg`, the focus on the tile that had it as the menu opened. */
    private fun keep(pkg: String, strip: SkinMenu) {
        val rows = strip.rows.map { it.copy(focused = it.name == opened) }
        val menu = strip.copy(items = rows, aside = "")
        val now = today()
        strips[pkg] = menu to now
        val words = JSONObject().put("at", now).put("title", menu.title)
            .put("bounds", JSONArray(listOf(menu.bounds.left, menu.bounds.top, menu.bounds.right, menu.bounds.bottom)))
            .put("rows", JSONArray(rows.map { JSONObject().put("n", it.name).put("v", it.value).put("s", it.second).put("f", it.focused) }))
        kept.edit().putString(pkg, words.toString()).apply()
    }

    /** A strip as [keep] wrote it down; null for anything else. */
    private fun read(words: String?): Pair<SkinMenu, Long>? {
        if (words == null) return null
        return try {
            val json = JSONObject(words)
            val place = json.getJSONArray("bounds")
            val rows = json.getJSONArray("rows")
            val items = (0 until rows.length()).map { rows.getJSONObject(it) }.map {
                SkinItem.Row(it.getString("n"), value = it.optString("v"), second = it.optString("s"), opens = true, focused = it.optBoolean("f"))
            }
            val bounds = SkinBounds(place.getInt(0), place.getInt(1), place.getInt(2), place.getInt(3))
            SkinMenu(json.optString("title"), items, "", SkinMenu.Layout.STRIP, bounds) to json.getLong("at")
        } catch (_: JSONException) {
            null
        }
    }

    /** Their menu was heard of now, by `how`: the log says how long it then took to draw it. */
    private fun heard(how: String) {
        heardAt = clock()
        heardBy = how
        drew = false
    }

    /**
     * One of Mango's screens is about to open one of the TV's menus, which will be laid out as `layout`: the
     * glass goes up now, empty, so the TV's menu is never seen opening, and comes down again if no menu
     * of theirs has come within [EXPECT_MS].
     */
    fun expect(layout: SkinMenu.Layout) {
        if (!wanted()) return
        try {
            if (!watching) {
                heard("Mango opening it")
                start()
            }
            expectUntil = clock() + EXPECT_MS
            if (layout != SkinMenu.Layout.PAGE) frostBehind()
            if (view == null) put { it.expect(layout) }
            main.removeCallbacks(expectEnd)
            main.postDelayed(expectEnd, EXPECT_MS)
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't put the glass up", e)
            stop()
        }
    }

    /** The menu Mango was about to open didn't: the glass comes down. */
    fun forget() {
        if (expecting() && lastMenu == 0L) stop()
    }

    /** Stops following their menu: the drawing comes down now, and the service hears only windows again. */
    fun stop() {
        if (watching || view != null) say("stopped following")
        session++
        main.removeCallbacks(readNow)
        main.removeCallbacks(poll)
        main.removeCallbacks(expectEnd)
        main.removeCallbacks(lookAgain)
        queued = false
        reading = false
        again = false
        afresh = false
        // The strip that was up is the one to draw at once the next time.
        val strip = lastStrip
        val app = theirApp
        if (strip != null && app != null && app.startsWith(HISENSE)) keep(app, strip)
        lastStrip = null
        opened = null
        theirApp = null
        // A window of theirs that was seen and never took the focus isn't followed again while it's there.
        if (spotted) spottedId?.let { ignored += it }
        spotted = false
        spottedId = null
        main.removeCallbacks(wakeAgain)
        expectUntil = 0L
        lastMenu = 0L
        behind = null
        backdrop = null
        stripFrost = null
        noticeAt = 0L
        noticeDrawnAt = 0L
        // Home's name and dock come back as they were.
        quieted?.get()?.let { grid -> runCatching { grid.quiet(false) } }
        quieted = null
        memory.forget()
        presetRows.reset()
        page = null
        handingOff = false
        takeDown()
        if (watching) {
            watching = false
            try {
                screen.listen(false)
            } catch (e: RuntimeException) {
                Log.w(TAG, "couldn't stop listening", e)
            }
        }
    }

    /** What was last said to the log about what's being followed, so a reading that's the same isn't said again. */
    private var said = ""

    /** Says in the log what the skin makes of the screen, when that changes: how it's found out on a TV what it did. */
    private fun say(words: String) {
        if (words == said) return
        said = words
        Log.i(TAG, words)
    }

    private fun start() {
        say("following their menu")
        watching = true
        session++
        lastMenu = 0L
        screen.listen(true)
        // The first reading is begun now, without waiting a frame or for the main thread's turn.
        main.removeCallbacks(readNow)
        queued = false
        readNow.run()
        main.removeCallbacks(poll)
        main.postDelayed(poll, POLL_MS)
    }

    // ---- Reading the screen ----

    /** Asks for a reading: one at a time, and no sooner than a frame after the last began. */
    private fun queue(fresh: Boolean) {
        if (fresh) afresh = true
        if (reading) {
            again = true
            return
        }
        if (queued) return
        queued = true
        main.postDelayed(readNow, (lastRead + FRAME_MS - clock()).coerceIn(0L, FRAME_MS))
    }

    private val readNow = Runnable {
        queued = false
        if (!watching) return@Runnable
        reading = true
        again = false
        val mine = session
        val fresh = afresh
        afresh = false
        lastRead = clock()
        val width = context.resources.displayMetrics.widthPixels
        val height = context.resources.displayMetrics.heightPixels
        reader.execute {
            // Anything that goes wrong reading is a screen that couldn't be read.
            var sight: Sight? = null
            var menu: SkinMenu? = null
            try {
                val looked = screen.look(fresh)
                menu = looked.root?.let { SkinExtract.menu(it, width, height) }
                sight = looked
            } catch (t: Throwable) {
                Log.w(TAG, "couldn't read the screen", t)
                sight = null
            }
            val found = sight
            val read = menu
            main.post {
                if (mine != session) return@post
                reading = false
                seen(found, read)
                if (again && watching) queue(false)
            }
        }
    }

    /** A menu may change without a word (a view that doesn't say so): it's read afresh twice a second. */
    private val poll = object : Runnable {
        override fun run() {
            if (!watching) return
            queue(true)
            main.postDelayed(this, POLL_MS)
        }
    }

    private val lookAgain = Runnable { if (watching) queue(true) }

    /** Mango's wait for the menu it opened is over: what's in front now decides. */
    private val expectEnd = Runnable { if (watching) queue(true) }

    /** What a reading found: the drawing follows it, waits a moment for it, or comes down. */
    private fun seen(sight: Sight?, menu: SkinMenu?) {
        val now = clock()
        val recent = lastMenu != 0L && now - lastMenu < GRACE_MS
        // What's drawn of a menu is its page as it's remembered, with this reading laid over it.
        // Theirs is in front, or it's on screen and its turn to take the focus is waited for.
        val theirs = sight != null && (skinned(sight.front) || (sight.ahead && spotted && expecting(now)))
        val page = if (sight != null && theirs && !sight.keyboard && menu != null) memory.merge(menu) else null
        // Their window has come: how long after their notice, and after the drawing that went up on it.
        if (noticeAt != 0L && sight != null && (skinned(sight.front) || sight.ahead)) {
            if (noticeDrawnAt != 0L) Log.i(TAG, "drew the remembered strip on their notice, ${now - noticeDrawnAt} ms before their window")
            else Log.i(TAG, "their window came ${now - noticeAt} ms after their notice")
            noticeAt = 0L
            noticeDrawnAt = 0L
        }
        say(
            "in front: ${sight?.front}, keyboard: ${sight?.keyboard}, tree: ${sight?.root != null}, menu: " +
                (menu?.let { "${it.layout} '${it.title}' with ${it.items.size} items" } ?: "none") +
                (page?.let { " (${it.items.size} remembered)" } ?: "") +
                ", expecting: ${expecting(now)}, recent: $recent, drawn: ${view != null}",
        )
        when {
            // The screen couldn't be read at all.
            sight == null -> stop()
            // Their window isn't the one in front. Between two of their windows there's none for a moment.
            !theirs -> when {
                expecting(now) && (spotted || sight.front == null || sight.front == context.packageName) -> Unit
                sight.front == null && recent -> lookSoon()
                else -> stop()
            }
            // A keyboard has to be seen, and what's typed into with it.
            sight.keyboard -> takeDown()
            page != null -> {
                lastMenu = now
                // Once theirs has the focus there's nothing more to wait for.
                if (skinned(sight.front)) {
                    expectUntil = 0L
                    spotted = false
                }
                this.page = page
                put { it.show(presetRows.decorate(page)) }
                if (page.layout == SkinMenu.Layout.STRIP) {
                    if (opened == null) opened = page.focused?.name
                    lastStrip = page
                    if (skinned(sight.front)) theirApp = sight.front
                } else {
                    lastStrip = null
                }
                if (!drew && view != null) {
                    drew = true
                    Log.i(TAG, "first drawing ${now - heardAt} ms after hearing of their menu by $heardBy")
                }
            }
            // Theirs is in front, but there's no menu to read on it: not yet, or for a moment, or not at all.
            expecting(now) -> Unit
            recent -> lookSoon()
            else -> takeDown()
        }
    }

    /**
     * A key of the remote's, before their menu has it (GearKeyService): true if it's for one of Mango's own rows
     * in it (PresetRows), which takes it.
     */
    fun key(event: android.view.KeyEvent): Boolean {
        if (!watching || view == null || handingOff) return false
        return presetRows.key(event, page)
    }

    /** The page drawn again as it was last read, with Mango's rows as they are now. */
    private fun redraw() {
        val last = page ?: return
        if (view != null) put { it.show(presetRows.decorate(last)) }
    }

    /**
     * OK on one of Mango's rows: their panel closes and Mango's page for it opens where it was, the drawing staying
     * up over both until Mango's is on screen ([handedOver]).
     */
    private fun openPreset(spot: PresetRows.Spot) {
        val drawn = view
        val bounds = drawn?.menu?.bounds
        val frost = drawn?.behind
        handingOff = true
        expectUntil = clock() + HANDOFF_MS
        main.removeCallbacks(expectEnd)
        main.postDelayed(expectEnd, HANDOFF_MS)
        try {
            screen.back()
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't close their panel", e)
        }
        val which = if (spot == PresetRows.Spot.SAVE) PicturePresetsActivity.PAGE_SAVE else PicturePresetsActivity.PAGE_PRESETS
        try {
            PicturePresetsActivity.open(context, which, bounds, frost)
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't open picture presets", e)
            stop()
        }
    }

    /** Mango's page for one of its rows is on screen: the drawing it was waiting under comes down. */
    fun handedOver() {
        if (handingOff) stop()
    }

    private fun lookSoon() {
        main.removeCallbacks(lookAgain)
        main.postDelayed(lookAgain, AGAIN_MS)
    }

    // ---- The drawing ----

    /** Draws with `draw` and, if the drawing isn't up, puts it up. Anything going wrong takes everything down. */
    private fun put(draw: (SkinView) -> Unit) {
        try {
            val had = view
            val skin = had ?: SkinView(context).also { made ->
                // Its glass: the screen from before the menu opened, where Mango opened it, and Home's wallpaper.
                made.behind = behind
                made.backdrop = backdrop
                made.stripFrost = stripFrost
                PanelFrost.wallpaper(context) { frost -> made.wallpaper = frost }
            }
            draw(skin)
            if (had == null) {
                windows.addView(skin, params())
                view = skin
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't draw their menu", e)
            stop()
        }
    }

    private fun takeDown() {
        val skin = view ?: return
        view = null
        try {
            windows.removeViewImmediate(skin)
        } catch (e: RuntimeException) {
            Log.w(TAG, "the drawing was already down", e)
        }
    }

    /** The drawing's window: over everything, the whole screen, and never in the way of a key or the focus. */
    private fun params() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        title = WINDOW
    }

    /** Copies the screen as it is, before the menu opens over it, and frosts it for a panel's glass (PanelFrost). */
    private fun frostBehind() {
        val mine = session
        val got = { frost: Bitmap? ->
            if (mine == session && frost != null) {
                behind = frost
                view?.behind = frost
            }
        }
        PanelFrost.whenReady(PanelFrost.begin(context), ready = got, late = got)
    }

    companion object {
        internal const val TAG = "StockMenuSkin"

        /** The channel of the notification Hisense's menus' service puts up as one of them comes. */
        const val HERALD_CHANNEL = "pageservice"

        /**
         * Whether a notification says one of Hisense's menus is coming: one of its apps' (not live TV's), from the
         * service that puts its menus on screen (its own channel, or a running service's notice).
         */
        fun heralds(pkg: String?, channel: String?, flags: Int): Boolean =
            pkg != null && pkg.startsWith(HISENSE) && pkg != HISENSE_LIVE_TV &&
                (channel == HERALD_CHANNEL || flags and android.app.Notification.FLAG_FOREGROUND_SERVICE != 0)

        /** Where the last strip of each app is written down, and how long it's good for: a day. */
        const val KEPT = "skin"
        const val STRIP_KEPT_MS = 24 * 60 * 60 * 1000L

        /** How often, and how far apart, the screen is looked at for a menu of theirs once the service is connected. */
        const val WAKE_TRIES = 5
        const val WAKE_MS = 300L

        /** The apps whose menus are re-drawn: the TV's settings, and Hisense's own (com.vt.*). */
        const val TV_SETTINGS = "com.android.tv.settings"
        const val HISENSE = "com.vt."

        /** Hisense's live TV is the picture itself, not a menu: it's never drawn over. */
        const val HISENSE_LIVE_TV = "com.vt.tv.tvcenter"

        /** What of the TV's settings Mango opens that isn't a menu (the screensaver), and what's a panel (Help). */
        const val SLEEP_ACTION = "com.google.android.pano.action.SLEEP"
        const val HELP_ACTION = "com.android.settings.action.HELP_SETTINGS"

        /** The name of the drawing's window. */
        const val WINDOW = "Mango stock menu skin"

        /** How long the glass waits for a menu Mango opened, and for Mango's page in place of Display & Picture. */
        const val EXPECT_MS = 2000L
        const val HANDOFF_MS = 1500L

        /** How long the last drawing stays while their menu can't be read, and how soon it's looked at again. */
        const val GRACE_MS = 900L
        const val AGAIN_MS = 50L

        /** A frame, and how often a menu is read afresh in case it changed without saying so. */
        const val FRAME_MS = 16L
        const val POLL_MS = 500L

        /** Everything a menu does that the service hears while it follows one. */
        const val EVENTS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
            AccessibilityEvent.TYPE_WINDOWS_CHANGED or AccessibilityEvent.TYPE_VIEW_FOCUSED or
            AccessibilityEvent.TYPE_VIEW_SELECTED or AccessibilityEvent.TYPE_VIEW_SCROLLED or
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or AccessibilityEvent.TYPE_VIEW_CLICKED

        /** Whether `pkg` is an app whose menus are re-drawn. */
        fun skinned(pkg: String?): Boolean =
            pkg != null && pkg != HISENSE_LIVE_TV && (pkg == TV_SETTINGS || pkg.startsWith(HISENSE))

        /**
         * How the menu `intent` opens will be laid out, as far as Mango knows before it's there: a page for the
         * TV's settings, a panel for Hisense's and for Help; null for what isn't one of their menus.
         */
        fun layoutFor(intent: Intent): SkinMenu.Layout? {
            val pkg = intent.`package` ?: intent.component?.packageName
            if (!skinned(pkg) || intent.action == SLEEP_ACTION) return null
            return if (pkg == TV_SETTINGS && intent.action != HELP_ACTION) SkinMenu.Layout.PAGE else SkinMenu.Layout.PANEL
        }

        /**
         * Called by Mango's own screens just before they open `intent`: if it opens one of the TV's menus, the
         * glass is up before the menu is. Nothing without the gear's service, or with Rebuilt TV menus off.
         */
        fun expect(context: Context, intent: Intent) {
            val layout = layoutFor(intent) ?: return
            GearKeyService.connected()?.skin?.expect(layout)
        }

        /** The menu that was about to open couldn't be: the glass comes down. */
        fun forget() {
            GearKeyService.connected()?.skin?.forget()
        }

        /** Mango's page for one of its rows in Display & Picture is up (PicturePresetsActivity). */
        fun handedOver() {
            GearKeyService.connected()?.skin?.handedOver()
        }

        /** Rebuilt TV menus was turned off: whatever is drawn comes down. */
        fun turnedOff() {
            GearKeyService.connected()?.skin?.stop()
        }
    }
}
