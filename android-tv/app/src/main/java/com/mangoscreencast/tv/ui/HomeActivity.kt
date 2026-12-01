package com.mangoscreencast.tv.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.mangoscreencast.tv.MangoApp
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.home.GlassTheme
import com.mangoscreencast.tv.ui.home.GridWidgets
import com.mangoscreencast.tv.ui.home.HomeGrid
import com.mangoscreencast.tv.ui.home.HomeScreenSettings
import com.mangoscreencast.tv.ui.home.SpursWatch
import com.mangoscreencast.tv.ui.home.WidgetCard
import com.mangoscreencast.tv.ui.home.WidgetData
import com.mangoscreencast.tv.ui.home.WidgetPages
import com.mangoscreencast.tv.ReceiverService
import com.mangoscreencast.tv.airplay.AirPlayReceiver
import com.mangoscreencast.tv.airplay.AirPlayReceiver.State
import com.mangoscreencast.tv.apps.AppLauncher
import com.mangoscreencast.tv.apps.StreamingApps
import com.mangoscreencast.tv.browse.BrowseActivity
import com.mangoscreencast.tv.browse.Page
import com.mangoscreencast.tv.update.AppUpdater
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * The home screen, laid out as Apple TV's (tvOS 26): the wallpaper as its top shelf, and the app grid
 * (AppGrid) six across, its first row on the dock's Liquid Glass, gliding up into the rest; the focused
 * icon's name under it; the time and the profile's disc top right, on a pill of the dock's glass (Profile),
 * the disc reached with Up from the dock and opening Settings' Profile page. The tiles are the shortcuts (News, Emulation, Asus ROG), the
 * streaming apps, Mango's own pages (as tvOS has its own apps on Home) and the TV's other apps. Holding
 * OK on a tile opens its options (AppOptionsActivity): Edit Home Screen, then for an app Open, App info,
 * Uninstall. Edit Home Screen, or OK held 1.5 s, lifts the tile; the arrows move it, in or out of the dock's
 * row as anywhere, and OK or Back sets it down, as on Apple TV. Home keeps the order it's left in.
 * Delete App takes any tile off Home: an app the TV can uninstall goes through its uninstaller, and its
 * tile once it's gone; the rest (built into the TV, or Mango's own) Home leaves off until the Streaming
 * Store puts them back or their app is installed again.
 *
 * The Home Screen page's widgets (Weather, the Spurs) are items of the grid, each on its cell at its size:
 * OK opens its full-screen page, holding OK its options (its sizes, Edit Home Screen, Remove Widget), and
 * while Home's in front they're kept showing what WidgetData has, drawn again in place as that changes.
 */
class HomeActivity : Activity(), AirPlayReceiver.Listener, AppUpdater.Listener {
    private lateinit var updateArea: View
    private lateinit var updateStatus: TextView
    private lateinit var updateButton: Button
    private lateinit var wallpaper: HomeWallpaper
    private lateinit var wallpaperBlur: ImageView
    private lateinit var grid: AppGrid
    private lateinit var widgets: GridWidgets
    private lateinit var pill: LiquidGlassLayout
    private lateinit var clock: ClockView
    private lateinit var face: ProfileFaceView

    private val receiver get() = MangoApp.receiver
    private val updater get() = MangoApp.instance.updater
    private val opener by lazy { Opener(this) }
    private val launcher get() = opener.launcher
    private val handler = Handler(Looper.getMainLooper())

    /** Whether there's an update to tell about at the top left. */
    private var updateToTell = false

    /**
     * What the grid was filled with: the TV's other apps, the tiles deleted, and the widgets that are on where
     * they are, so it's filled again only when one of them changes.
     */
    private data class Shown(val apps: List<String>, val deleted: Set<String>, val widgets: List<HomeGrid.Placed>)

    private var shown: Shown? = null

    /** Between onResume and onPause: anything over Home, the TV's uninstaller among them, has gone. */
    private var resumed = false

    /** Everything on the page but the wallpaper, which Back twice hides. */
    private lateinit var overWallpaper: List<View>

    /** When Back was last pressed: pressed again within [BACK_TWICE_MS], only the wallpaper shows. */
    private var lastBack = 0L

    /** Whether only the wallpaper shows; the next key brings the rest back and does nothing else. */
    private var wallpaperOnly = false

    /** How far the grid has glided up into its rows (0 to 1): how blurred the wallpaper is. */
    private var intoRows = 0f

    /** The wallpaper blurred for: its resource, so a turn of the wallpaper blurs it again. */
    private var blurredFor = 0

    /** A TV left on this screen still picks up a new release within minutes. */
    private val recheckUpdates = object : Runnable {
        override fun run() {
            updater.checkIfDue()
            handler.postDelayed(this, AppUpdater.RECHECK_INTERVAL_MS)
        }
    }

    /** Edit Home Screen in a tile's options: lifts that tile. */
    private val editHome: (String) -> Unit = { key -> lift(key) }

    /** Delete App on a tile there's nothing to uninstall for: it comes off Home. */
    private val deleteHome: (String) -> Unit = { key -> delete(key) }

    /** Put Back Deleted Apps: they're on Home again. */
    private val putBackHome: () -> Unit = { fillWall() }

    /** A widget's size picked, or the widget removed, in its options: Home lays its widgets out again. */
    private val widgetsHome: () -> Unit = { fillWall() }

    /** Apps installed or removed while the home screen is up take or leave their place on the grid. */
    private val packages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = fillWall()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Drawn at 1440p, whatever size the TV draws its screens at.
        Canvas1440Layout.setContentView(this, R.layout.activity_home)
        updateArea = findViewById(R.id.update_area)
        updateStatus = findViewById(R.id.update_status)
        updateButton = findViewById(R.id.update_button)
        wallpaperBlur = findViewById(R.id.wallpaper_blur)
        grid = findViewById(R.id.app_grid)
        widgets = GridWidgets(grid)
        pill = findViewById(R.id.profile_pill)
        clock = findViewById(R.id.clock)
        face = findViewById(R.id.profile_face)
        makePill()
        // A new wallpaper fades in; the dock's glass then frosts it, and the grid's blurred copy is made again.
        // Settings is a whole page of the dock's glass over it: frosted for that now, it's there as Settings opens.
        wallpaper = HomeWallpaper(findViewById(R.id.wallpaper), findViewById(R.id.wallpaper_next), changed = {
            grid.dock.refresh()
            pill.refresh()
            widgets.refreshGlass()
            blurWallpaper()
            PanelFrost.wallpaper(this)
        })
        grid.onScrolled = { into ->
            intoRows = into
            if (!wallpaperOnly) {
                wallpaperBlur.alpha = into
                showPill()
            }
        }
        // An item set down: Home keeps the order and the widgets' cells, as Apple TV keeps its Home screen's.
        grid.onDropped = {
            HomeTiles.keep(grid)
            shown = shown?.copy(widgets = grid.widgets.map { it.placed })
        }
        AppOptionsActivity.editHome = editHome
        AppOptionsActivity.deleteHome = deleteHome
        AppOptionsActivity.putBackHome = putBackHome
        AppOptionsActivity.widgetsHome = widgetsHome
        val layout = findViewById<View>(R.id.wallpaper).parent as ViewGroup
        overWallpaper = (0 until layout.childCount).map(layout::getChildAt)
            .filter { it.id != R.id.wallpaper && it.id != R.id.wallpaper_next && it.id != R.id.wallpaper_blur }
        updateButton.setOnClickListener {
            when (updater.state) {
                is AppUpdater.State.Failed -> updater.checkNow()
                else -> updater.install()
            }
        }

        fillWall()
        // Home opens on the dock's first item.
        grid.items.firstOrNull()?.requestFocus()
        ReceiverService.sync(this)
    }

    /** The grid's tiles and widgets; again only if the TV's other apps, the tiles deleted, or the widgets have changed. */
    private fun fillWall() {
        val own = StreamingApps.ALL.flatMap { it.packages }.toSet() + AppLauncher.LIVE_TV_PACKAGES + AppLauncher.EMULATION_PACKAGES +
            AppLauncher.MOONLIGHT_PACKAGES + AppLauncher.NOT_ON_WALL + packageName
        val others = launcher.otherApps(own)
        val names = others.map { it.packageName }
        val deleted = deletedTiles()
        val placed = HomeScreenSettings(this).shown()
        if (Shown(names, deleted, placed) == shown) return
        val tiles = others.mapNotNull { other ->
            try {
                val app = packageManager.getApplicationInfo(other.packageName, 0)
                val activity = packageManager.resolveActivity(other.launch, 0)?.activityInfo
                HomeTiles.OtherTile(other, app.loadLabel(packageManager),
                    activity?.loadBanner(packageManager) ?: app.loadBanner(packageManager))
            } catch (_: Exception) {
                null
            }
        }
        // An item lifted as the apps change is set down first, where it is.
        grid.drop()
        val focusedAt = grid.items.indexOfFirst { it.isFocused }.takeIf { it >= 0 }
        val focusedKey = focusedAt?.let { HomeTiles.keyOf(grid.items[it]) }
        HomeTiles.fill(grid, tiles, HomeTiles.Actions(
            shortcut = ::openShortcut,
            page = ::openPage,
            app = opener::app,
            other = { launcher.start(this, it.launch) },
            shortcutHeld = ::shortcutOptions,
            pageHeld = { page, key -> AppOptionsActivity.openTile(this, getString(page.label), key, heldIcon()) },
            appHeld = { app, key -> AppOptionsActivity.open(this, app, key, heldIcon()) },
            otherHeld = { other, key -> AppOptionsActivity.open(this, other.packageName, key, heldIcon()) },
            widget = ::openWidget,
            widgetHeld = { widget, _ -> AppOptionsActivity.openWidget(this, widget, heldIcon()) },
            widgetHold = ::widgetHold,
        ), MangoApp.settings.homeOrder, deleted, placed)
        // Home keeps the order it shows, so a tile put back or a new app goes at the end, as on Apple TV.
        val order = grid.tiles.mapNotNull(HomeTiles::keyOf)
        if (order != MangoApp.settings.homeOrder) MangoApp.settings.homeOrder = order
        // And the widgets where they ended up (one that overlapped another went to the first place it fits).
        val laid = grid.widgets.map { it.placed }
        if (laid != placed) laid.forEach(HomeScreenSettings(this)::save)
        shown = Shown(names, deleted, laid)
        // The focus stays on the item it was on, wherever that is now; on its place if it went.
        focusedAt?.let { at ->
            (grid.items.firstOrNull { HomeTiles.keyOf(it) == focusedKey } ?: grid.items.getOrNull(at.coerceAtMost(grid.items.size - 1)))
                ?.requestFocus()
        }
    }

    /** OK on a widget: its full-screen page. */
    private fun openWidget(widget: HomeScreenSettings.Widget) {
        try {
            startActivity(WidgetPages.intent(this, widget.key))
        } catch (_: ActivityNotFoundException) {
            // Not on this TV's Mango yet: OK does nothing.
        }
    }

    /**
     * Holding OK on the Spurs widget for three seconds: straight into the game, playing, in the app streaming it
     * (SpursWatch), found as OK goes down, from the game Mango last read however long ago (its tip-off, sides and
     * broadcasters don't change); the options if no app on the TV has it.
     */
    private fun widgetHold(widget: HomeScreenSettings.Widget): WidgetCard.Hold? {
        if (widget != HomeScreenSettings.Widget.SPURS) return null
        return WidgetCard.Hold(
            begin = { WidgetData.of(this).spursGame?.let { SpursWatch.ready(this, it) } },
            reached = { otherwise ->
                val game = WidgetData.of(this).spursGame
                if (game == null) otherwise() else SpursWatch.go(this, game, otherwise)
            },
        )
    }

    /**
     * The tiles deleted from Home. An app Delete App had the TV uninstall takes its tile with it once it's gone
     * (an uninstall turned down is forgotten once Home's back in front); one installed again since its tile was
     * deleted brings it back, at the end, as a newly installed app comes onto Apple TV's Home.
     */
    private fun deletedTiles(): Set<String> {
        val settings = MangoApp.settings
        val asked = settings.homeDeleting
        if (asked.isNotEmpty()) {
            val gone = asked.filterValues { installedAt(it) == null }.keys
            if (gone.isNotEmpty()) {
                val now = System.currentTimeMillis()
                settings.homeDeleted = settings.homeDeleted + gone.associateWith { now }
                settings.homeOrder = settings.homeOrder - gone
            }
            settings.homeDeleting = if (resumed) emptyMap() else asked - gone
        }
        val deleted = settings.homeDeleted
        val still = HomeOrder.stillDeleted(deleted) { key -> tilePackage(key)?.let(::installedAt) }
        if (still.size != deleted.size) settings.homeDeleted = still
        return still.keys
    }

    /** The package behind a tile, if it has one on the TV. */
    private fun tilePackage(key: String): String? =
        HomeTiles.packageOf(key)
            ?: HomeTiles.streamingOf(key)?.let { (launcher.entry(it) as? AppLauncher.Entry.Installed)?.packageName }
            ?: when (HomeTiles.shortcutOf(key)) {
                HomeTiles.Shortcut.EMULATION -> launcher.firstInstalled(AppLauncher.EMULATION_PACKAGES)
                HomeTiles.Shortcut.MOONLIGHT -> launcher.firstInstalled(AppLauncher.MOONLIGHT_PACKAGES)
                else -> null
            }

    /** When `packageName` was first installed, or null if the TV hasn't got it. */
    private fun installedAt(packageName: String): Long? = try {
        packageManager.getPackageInfo(packageName, 0).firstInstallTime
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** Takes tile `key` off Home; the focus goes to the tile that takes its place. */
    private fun delete(key: String) {
        val settings = MangoApp.settings
        grid.drop()
        settings.homeDeleted = settings.homeDeleted + (key to System.currentTimeMillis())
        settings.homeOrder = settings.homeOrder - key
        fillWall()
    }

    /** Lifts the tile or widget with `key` to be moved, if it's still on Home. */
    private fun lift(key: String) {
        grid.items.firstOrNull { HomeTiles.keyOf(it) == key }?.let { grid.lift(it) }
    }

    /** With only the wallpaper showing, a key (its press and its release) just brings the rest back. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // A lifted item takes every key: the arrows move it, OK or Back set it down.
        if (grid.liftedKey(event)) return true
        if (wallpaperOnly) {
            if (event.action == KeyEvent.ACTION_UP) showWallpaperOnly(false)
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode != KeyEvent.KEYCODE_BACK) lastBack = 0L
        return super.dispatchKeyEvent(event)
    }

    /** News plays KSAT 12's latest newscast on YouTube; Emulation opens RetroArch's games, and Moonlight (Asus ROG) GOAT's. */
    private fun openShortcut(shortcut: HomeTiles.Shortcut) {
        when (shortcut) {
            HomeTiles.Shortcut.EMULATION -> opener.emulation()
            HomeTiles.Shortcut.MOONLIGHT -> opener.moonlight()
            HomeTiles.Shortcut.NEWS -> opener.news()
        }
    }

    /** Mango's own pages, as the Roku-style menu opened them; Settings is the gear's panel. */
    private fun openPage(page: HomeTiles.Page) {
        when (page) {
            HomeTiles.Page.WHAT_TO_WATCH -> BrowseActivity.open(this, Page.WHAT_TO_WATCH)
            HomeTiles.Page.FEATURED_FREE -> BrowseActivity.open(this, Page.FEATURED_FREE)
            HomeTiles.Page.LIVE_TV -> BrowseActivity.open(this, Page.LIVE_TV)
            HomeTiles.Page.SPORTS -> BrowseActivity.open(this, Page.SPORTS)
            HomeTiles.Page.SEARCH -> BrowseActivity.open(this, Page.SEARCH)
            HomeTiles.Page.STORE -> BrowseActivity.open(this, Page.STORE)
            HomeTiles.Page.SETTINGS -> SettingsMenuActivity.open(this)
        }
    }

    /**
     * Holding OK on Emulation or Moonlight: the options of the app it opens (RetroArch, Moonlight). News, which
     * has no app of its own, and a shortcut whose app isn't installed have Edit Home Screen alone.
     */
    private fun shortcutOptions(shortcut: HomeTiles.Shortcut, key: String) {
        val app = when (shortcut) {
            HomeTiles.Shortcut.EMULATION -> launcher.firstInstalled(AppLauncher.EMULATION_PACKAGES)
            HomeTiles.Shortcut.MOONLIGHT -> launcher.firstInstalled(AppLauncher.MOONLIGHT_PACKAGES)
            HomeTiles.Shortcut.NEWS -> null
        }
        if (app != null) {
            AppOptionsActivity.open(this, app, key, heldIcon())
        } else {
            AppOptionsActivity.openTile(this, getString(shortcut.label), key, heldIcon())
        }
    }

    /**
     * Where the icon OK is held on is on screen, at its focused size (it's sunk under the press now, and
     * comes back up as its options open): its options open by it (AppOptionsActivity).
     */
    private fun heldIcon(): Rect? {
        val tile = grid.focusedItem ?: return null
        if (tile.width == 0) return null
        val at = IntArray(2)
        tile.getLocationOnScreen(at)
        // Its middle stays where it is as it grows and sinks.
        val cx = at[0] + tile.width * tile.scaleX / 2f
        val cy = at[1] + tile.height * tile.scaleY / 2f
        val w = tile.width * tile.focusScaleX / 2f
        val h = tile.height * tile.focusScaleY / 2f
        return Rect((cx - w).roundToInt(), (cy - h).roundToInt(), (cx + w).roundToInt(), (cy + h).roundToInt())
    }

    /**
     * The wallpaper blurred, for behind the grid's rows (as tvOS blurs its top shelf there): an eighth of
     * its size, frosted on a worker, then stretched back over the screen.
     */
    private fun blurWallpaper() {
        val res = wallpaper.current
        if (res == 0 || res == blurredFor) return
        blurredFor = res
        blurrer.execute {
            val small = BitmapFactory.decodeResource(resources, res, BitmapFactory.Options().apply { inSampleSize = 8 })
                ?: return@execute
            val w = small.width
            val h = small.height
            val pixels = IntArray(w * h)
            small.getPixels(pixels, 0, w, 0, 0, w, h)
            small.recycle()
            LiquidGlassLayout.gaussianBlur(pixels, w, h, WALLPAPER_BLUR_PX)
            val blurred = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            handler.post { if (!isDestroyed && blurredFor == res) wallpaperBlur.setImageBitmap(blurred) }
        }
    }

    /**
     * The remote's gear opens the menu from anywhere (GearKeyService). Without
     * that service, a remote that sends KEYCODE_SETTINGS opens it from here.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_SETTINGS && event.repeatCount == 0) {
            SettingsMenuActivity.open(this)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    // As the TV's Home app there is nowhere to go back to: Back must not close this screen. Twice in a
    // row, it hides everything but the wallpaper.
    @Deprecated("Back stays on Home; twice, only the wallpaper shows")
    override fun onBackPressed() {
        val now = SystemClock.uptimeMillis()
        if (lastBack != 0L && now - lastBack <= BACK_TWICE_MS) {
            lastBack = 0L
            showWallpaperOnly(true)
        } else {
            lastBack = now
        }
    }

    /** The Home button, while only the wallpaper shows, brings the rest back too. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (wallpaperOnly) showWallpaperOnly(false)
    }

    // ---- The pill at the top right: the time and the profile's disc (Profile) ----

    /** The pill: the dock's Liquid Glass (AppGrid.DOCK_*), as round as it's tall; OK on the disc opens the profile's page. */
    private fun makePill() {
        pill.live = true
        pill.scale = 0.5f
        pill.blur1440 = AppGrid.DOCK_BLUR_1440
        pill.saturation = AppGrid.DOCK_SATURATION
        pill.brightness = AppGrid.DOCK_BRIGHTNESS
        pill.tint = AppGrid.DOCK_TINT
        pill.rim = true
        // A capsule: its ends semicircles (ContinuousCorners gives up smoothing where there's no room), rim and all.
        val round = Profile.PILL_H / 2f * resources.displayMetrics.density
        pill.cornerRadius = round
        pill.continuousRadii = floatArrayOf(round, round, round, round)
        face.setOnClickListener { openProfileSettings(this) }
    }

    /** The profile as it's kept: the disc's emoji and colour, the time's way, and the disc's name for TalkBack. */
    private fun showProfile() {
        val settings = MangoApp.settings
        face.show(settings.profileEmoji, Profile.colour(settings.profileColour).argb)
        face.contentDescription = settings.profileName.takeIf { it.isNotEmpty() }?.let { getString(R.string.profile_face_of, it) }
            ?: getString(R.string.profile)
        clock.appleClock = settings.profileClock
    }

    /**
     * How much of the pill shows: all of it with the grid on its dock, nothing once it's glided up into its rows,
     * as tvOS shows its Home status bar only while the focus is in the dock or the top shelf (HeadBoardHome,
     * -[HBStatusBarController _updateOutputState]: wantsVisible from the focus being in the dock or the top shelf).
     */
    private fun pillAlpha() = (1f - intoRows * PILL_FADE).coerceIn(0f, 1f)

    /** The pill as the grid is now; out of reach of the focus while it's hidden. */
    private fun showPill() {
        pill.alpha = pillAlpha()
        face.isFocusable = pill.alpha > 0.5f
    }

    /** Fades everything but the wallpaper out (`only`) or back in; at once if not `fade`. */
    private fun showWallpaperOnly(only: Boolean, fade: Boolean = true) {
        wallpaperOnly = only
        val alpha = if (only) 0f else 1f
        val blur = if (only) 0f else intoRows
        for (view in overWallpaper + wallpaperBlur) {
            val to = when {
                view === wallpaperBlur -> blur
                view === pill && !only -> pillAlpha()
                else -> alpha
            }
            view.animate().cancel()
            if (fade) view.animate().alpha(to).setDuration(WALLPAPER_ONLY_FADE_MS) else view.alpha = to
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(this, packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        // An app installed while the home screen was away takes its place at the end of the grid.
        fillWall()
        receiver.acquire(this)
        receiver.addListener(this)
        updater.addListener(this)
        updater.checkIfDue()
        handler.postDelayed(recheckUpdates, AppUpdater.RECHECK_INTERVAL_MS)
        wallpaper.start()
        blurWallpaper()
        widgets.start()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        // Back from the gear's panel: its Home Screen page may have turned a widget on or off, or the glass dark.
        grid.dock.shade = GlassTheme.shade(this)
        pill.shade = grid.dock.shade
        // Back from Settings' Profile page: the disc and the time as it left them.
        showProfile()
        if (HomeScreenSettings(this).shown() != shown?.widgets) fillWall()
        widgets.applySettings()
        // Back from the TV's uninstaller: its app's tile goes if it went.
        if (MangoApp.settings.homeDeleting.isNotEmpty()) fillWall()
    }

    /** Something coming over Home (the gear's panel, an app) sets a lifted item down where it is. */
    override fun onPause() {
        resumed = false
        grid.drop()
        super.onPause()
    }

    override fun onDestroy() {
        if (AppOptionsActivity.editHome === editHome) AppOptionsActivity.editHome = null
        if (AppOptionsActivity.deleteHome === deleteHome) AppOptionsActivity.deleteHome = null
        if (AppOptionsActivity.putBackHome === putBackHome) AppOptionsActivity.putBackHome = null
        if (AppOptionsActivity.widgetsHome === widgetsHome) AppOptionsActivity.widgetsHome = null
        super.onDestroy()
    }

    override fun onStop() {
        // An app opened from the remote's own buttons comes back to the whole page.
        if (wallpaperOnly) showWallpaperOnly(false, fade = false)
        unregisterReceiver(packages)
        handler.removeCallbacks(recheckUpdates)
        wallpaper.stop()
        widgets.stop()
        updater.removeListener(this)
        receiver.removeListener(this)
        receiver.release(this)
        super.onStop()
    }

    override fun onStatus(status: AirPlayReceiver.Status) {
        // Something that waited for the TV to be free can go ahead now.
        if (status.state == State.READY) updater.checkIfDue()
    }

    override fun onUpdateState(state: AppUpdater.State) {
        val (text, button) = when (state) {
            AppUpdater.State.Idle, AppUpdater.State.Checking ->
                getString(R.string.version_label, com.mangoscreencast.tv.BuildConfig.VERSION_NAME) to null
            AppUpdater.State.UpToDate ->
                getString(R.string.version_up_to_date, com.mangoscreencast.tv.BuildConfig.VERSION_NAME) to null
            is AppUpdater.State.Available -> getString(R.string.update_available, state.release.versionName) to
                getString(R.string.update_now)
            is AppUpdater.State.NeedsPermission -> getString(R.string.update_needs_permission) to
                getString(R.string.update_allow)
            is AppUpdater.State.Downloading -> getString(R.string.update_downloading, state.percent) to null
            is AppUpdater.State.Installing -> getString(R.string.update_installing) to null
            is AppUpdater.State.Failed -> state.message to getString(R.string.update_retry)
        }
        // The home screen says nothing about versions unless there's an update to tell about.
        val quiet = state is AppUpdater.State.Idle || state is AppUpdater.State.Checking || state is AppUpdater.State.UpToDate
        updateToTell = !quiet
        updateArea.visibility = if (updateToTell) View.VISIBLE else View.GONE
        updateStatus.text = text
        updateButton.visibility = if (button == null) View.GONE else View.VISIBLE
        button?.let { updateButton.text = it }
    }

    private companion object {
        /** How soon the second Back must follow the first to show the wallpaper alone. */
        const val BACK_TWICE_MS = 1500L
        const val WALLPAPER_ONLY_FADE_MS = 300L

        /** The pill is gone by halfway into the grid's glide up into its rows. */
        const val PILL_FADE = 2f

        /** The blurred wallpaper's frost, in px of its eighth-size copy (48 px of the 1440p page). */
        const val WALLPAPER_BLUR_PX = 6f

        /** Where the wallpaper is blurred: one thread, so the newest lands last. */
        val blurrer = Executors.newSingleThreadExecutor()
    }
}
