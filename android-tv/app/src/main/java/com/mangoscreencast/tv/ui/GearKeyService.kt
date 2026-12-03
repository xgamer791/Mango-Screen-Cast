package com.mangoscreencast.tv.ui

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.mangoscreencast.tv.apps.AppLauncher
import com.mangoscreencast.tv.picture.PictureLock
import com.mangoscreencast.tv.picture.PicturePresetsActivity
import com.mangoscreencast.tv.shell.Pairing
import com.mangoscreencast.tv.ui.skin.SkinBounds
import com.mangoscreencast.tv.ui.skin.SkinNode
import com.mangoscreencast.tv.ui.skin.SkinNodes
import com.mangoscreencast.tv.ui.skin.StockMenuSkin
import java.lang.ref.WeakReference
import java.util.concurrent.Executor

/**
 * The remote's gear opens the gear's panel (SettingsMenuActivity), from whatever is on screen;
 * and while the panel's sleep timer runs (SleepTimer), this service waits for it.
 *
 * The Hisense gear sends KEYCODE_NOTIFICATION (scancode 598). The system takes
 * it before any app sees it and opens the notification handler's panel, here
 * the Google TV launcher's dashboard (launcherx DashboardHandler). TvSystemUI
 * (TvNotificationPanel.startNotificationHandlerActivity) only opens a system
 * app in that one package, behind STATUS_BAR_SERVICE, so no intent filter of
 * Mango's can be it; and with Mango as Home the launcher is off, so the gear
 * did nothing. An accessibility service that filters keys sees them before
 * the system does: this one takes the gear, and a remote's KEYCODE_SETTINGS,
 * and on letting go opens the menu (SettingsMenuActivity), or slides it closed
 * when it's in front, as the dashboard did; Settings opened another way
 * (by voice) it closes. Every other key goes on as it was.
 *
 * It also skips Moonlight's list of computers on the way out. Home's Asus ROG tile opens
 * Moonlight straight on GOAT's games (its shortcut for GOAT), but Moonlight puts its list of
 * computers behind them, so Back would land there. Back on Moonlight's games goes home instead;
 * the service hears which window is in front to know (only its name, never what's in it).
 *
 * And it shows GOAT's power plan each time it changes while Moonlight is in front or has just gone (GoatPower): a
 * moment after a window comes to the front, it looks which app is the active one (only its name), and from
 * Moonlight's arriving until a while after it goes, GOAT is asked what plan it's on; each change puts a badge top-right.
 *
 * And it gives the gear's panel its Liquid Glass over another app: a picture of the screen as the
 * panel opens ([screenshot]), frosted at once for the panel to be glass over, and nothing else.
 *
 * And while Mango is pairing with the TV (Pairing: once, so Delete App can delete an app built into the
 * TV), and only then, it reads the TV's settings on screen, takes them to Wireless debugging's Pair device
 * with pairing code, and reads the code there.
 *
 * And while one of the TV's own menus is in front (the TV's settings, Hisense's Picture, Sound and Inputs),
 * and only then, it reads that menu, so Mango can draw it its own way over it (StockMenuSkin): the menu's
 * rows and what they're set to, nothing typed and nothing of any other app. Rebuilt TV menus, in Mango Screen
 * Cast's settings, turns that off. It reads no other app, and nothing at any other time. In Hisense's Display &
 * Picture, Mango's drawing has two rows of its own (Picture Presets, Save Preset: picture/PresetRows), and the keys
 * that move onto them or press them are taken here, before their panel has them. And for Picture Lock
 * (picture/PictureLock) it notes whether a window of Hisense's (its Picture and quick menus) is on screen, by the
 * app's name alone, so the lock lets go while Chris changes the picture there.
 *
 * It's turned on once over adb, as the TV's own settings are off:
 * `adb shell settings put secure enabled_accessibility_services
 * com.mangoscreencast.tv/com.mangoscreencast.tv.ui.GearKeyService`
 */
class GearKeyService : AccessibilityService() {
    /** The window in front, as "package/class", from the last window that came to the front. */
    private var front: String? = null

    public override fun onKeyEvent(event: KeyEvent): Boolean {
        // Mango's own rows in Display & Picture (Picture Presets, Save Preset) take the keys that are theirs.
        if (skinMade.isInitialized() && skin.key(event)) return true
        // Which of the remote's keys opens which of the TV's menus is read in the log: its own keys, never one that types.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !typesOrMoves(event.keyCode)) {
            Log.i(StockMenuSkin.TAG, "key ${KeyEvent.keyCodeToString(event.keyCode)} (scan ${event.scanCode}), in front: $front")
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK && front in MOONLIGHT_GAMES) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) performGlobalAction(GLOBAL_ACTION_HOME)
            return true
        }
        if (event.keyCode != KeyEvent.KEYCODE_NOTIFICATION && event.keyCode != KeyEvent.KEYCODE_SETTINGS) return false
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
            when (val shown = FrontSettings.current()) {
                is SettingsMenuActivity -> shown.gear()
                null -> SettingsMenuActivity.open(this)
                else -> shown.finish()
            }
        }
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        followMenus(event)
        if (watching) {
            if (!Pairing.underWay) watchSettings(false)
            else if (event.packageName == Pairing.SETTINGS_PACKAGE && !stepWaiting) {
                stepWaiting = true
                main.postDelayed(pairingStep, STEP_MS)
            }
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) followPictureLock()
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        front = "${event.packageName}/${event.className}"
        followPictureLock()
        if (Pairing.underWay && event.packageName?.toString() != Pairing.SETTINGS_PACKAGE) {
            main.removeCallbacks(pairingLeft)
            main.postDelayed(pairingLeft, LEFT_MS)
        }
        FrontWindow.seen(event.packageName?.toString().orEmpty(), event.className?.toString().orEmpty())
        lookForMoonlight()
    }

    // ---- Picture Lock ----

    /**
     * Whether one of the TV's picture menus is up (Hisense's, or Mango's Picture Presets page), from which apps'
     * windows are on screen (their names only): Picture Lock lets go while one is, as what changes then is Chris's.
     */
    private fun followPictureLock() {
        if (!connected) return
        val hisense = try {
            windows.any { window ->
                window.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
                    window.root?.packageName?.toString()?.let { it.startsWith(StockMenuSkin.HISENSE) && it != StockMenuSkin.HISENSE_LIVE_TV } == true
            }
        } catch (_: RuntimeException) {
            false
        }
        val presets = front?.endsWith(PicturePresetsActivity::class.java.name) == true
        try {
            PictureLock.menu(this, hisense || presets)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Picture Lock couldn't follow the menus", e)
        }
    }

    // ---- GOAT's power plan, following Moonlight (GoatPower) ----

    private val powerMade = lazy { GoatPowerWatch(this) }

    /** Whether Moonlight was the active app at the last look; null before the first, which only sets it. */
    private var moonlightActive: Boolean? = null

    /** How many more looks follow the next one. */
    private var looksLeft = 0

    /**
     * Looks which app is the active one, a moment from now and twice more after: at the first look the windows
     * may still be changing (Moonlight starting cold takes two seconds), or there's no active window to ask yet.
     */
    private fun lookForMoonlight() {
        looksLeft = MORE_LOOKS
        main.removeCallbacks(moonlightCheck)
        main.postDelayed(moonlightCheck, SETTLE_MS)
    }

    /**
     * Which app is the active one now, once the windows have settled: Moonlight arriving or going starts GOAT's badge.
     * The active window, not the last one to say it came to the front: a volume bar or Mango's own badge over
     * Moonlight comes and goes without Moonlight going.
     */
    private val moonlightCheck = object : Runnable {
        override fun run() {
            if (!connected) return
            if (looksLeft > 0) {
                looksLeft--
                main.postDelayed(this, LOOK_AGAIN_MS)
            }
            val pkg = try {
                rootInActiveWindow?.packageName?.toString()
            } catch (_: RuntimeException) {
                null
            } ?: return
            val active = pkg in AppLauncher.MOONLIGHT_PACKAGES
            val was = moonlightActive
            moonlightActive = active
            if (was == active) return
            // At the first look (the service has just started, as after an update of Mango), Moonlight already in
            // front is followed too: a change of GOAT's plan mid-game would otherwise go unseen until Moonlight went.
            if (was == null && !active) return
            Log.i(
                GoatPower.TAG,
                when {
                    was == null -> "Moonlight was in front already"
                    active -> "Moonlight is in front"
                    else -> "Moonlight has gone ($pkg is in front)"
                },
            )
            try {
                powerMade.value.moonlight(active)
            } catch (e: RuntimeException) {
                Log.w(TAG, "couldn't follow GOAT's power plan", e)
            }
        }
    }

    private fun stopPower() {
        main.removeCallbacks(moonlightCheck)
        moonlightActive = null
        if (powerMade.isInitialized()) powerMade.value.stop()
    }

    /** Whether it's reading the TV's settings for a pairing (Pairing). */
    private var watching = false
    private var labels: Pairing.Labels? = null
    private var stepWaiting = false

    /** Another app in front, a moment after a window of one came, while a pairing is under way: it was left (Pairing.left). */
    private val pairingLeft = Runnable {
        val pkg = try {
            rootInActiveWindow?.packageName?.toString()
        } catch (_: RuntimeException) {
            null
        }
        if (Pairing.underWay && pkg != null && pkg != Pairing.SETTINGS_PACKAGE) Pairing.left()
    }

    /** The TV's settings, read for a pairing as they settle: a step on (Pairing.seen). */
    private val pairingStep: Runnable = Runnable {
        stepWaiting = false
        if (!Pairing.underWay) return@Runnable watchSettings(false)
        rootInActiveWindow?.takeIf { it.packageName == Pairing.SETTINGS_PACKAGE }?.let { root ->
            val words = labels ?: Pairing.labels(this).also { labels = it }
            Pairing.seen(this, ScreenNode(root, null), words) { performGlobalAction(GLOBAL_ACTION_HOME) }
        }
        // And again in a moment: a step that changed nothing on screen sends no event.
        stepWaiting = true
        main.postDelayed(pairingStep, POLL_MS)
    }

    /** Hears the TV's settings change on screen, with their views' names, only while a pairing is under way. */
    private fun watchSettings(on: Boolean) {
        if (watching == on) return
        watching = on
        labels = null
        if (!listen()) return
        main.removeCallbacks(pairingStep)
        stepWaiting = on
        if (on) main.postDelayed(pairingStep, STEP_MS)
    }

    /**
     * Sets what the service hears and may read to what's wanted now. On its own, only which window comes to
     * the front. While a pairing reads the TV's settings ([watching]), their changes too, with their views'
     * names. While one of the TV's menus is drawn Mango's way ([skinning]), everything that menu does, every
     * view of it (the ones that only lay it out too, which say how much of the screen it takes), and the
     * windows on screen, which say when a keyboard is up. False if the system isn't running the service.
     */
    private fun listen(): Boolean {
        val info = serviceInfo ?: return false
        var types = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
        var flags = (info.flags and (AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or SKIN_FLAGS).inv()) or
            AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        if (watching) {
            types = types or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        if (skinning) {
            types = types or StockMenuSkin.EVENTS
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or SKIN_FLAGS
        }
        info.eventTypes = types
        info.flags = flags
        serviceInfo = info
        return true
    }

    // ---- The TV's own menus, drawn Mango's way (StockMenuSkin) ----

    /** Whether the system is running the service: it reads and draws over nothing before, or after. */
    private var connected = false

    /** Whether one of the TV's menus is being followed, to be drawn over. */
    private var skinning = false

    private val skinMade = lazy { StockMenuSkin(this, SkinScreen()) }

    /** What draws the TV's own menus Mango's way while one is in front. */
    internal val skin: StockMenuSkin by skinMade

    /**
     * Tells the skin what happened on screen: it starts following one of the TV's menus as its window comes
     * to the front, and reads it again as it changes. Nothing that goes wrong there can stop the gear.
     */
    private fun followMenus(event: AccessibilityEvent) {
        if (!connected) return
        try {
            skin.onEvent(event.eventType, event.packageName?.toString().orEmpty())
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't follow the TV's menu", e)
            stopSkin()
        }
    }

    private fun stopSkin() {
        if (!skinMade.isInitialized()) return
        try {
            skin.stop()
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't take the drawing down", e)
        }
    }

    /** The screen as the skin sees it: the service's own view of the window in front. */
    private inner class SkinScreen : StockMenuSkin.Screen {
        override fun front(): String? = rootInActiveWindow?.packageName?.toString()

        /** The windows on screen, which the system starts telling a moment after it's asked to. */
        private fun onScreen(): List<AccessibilityWindowInfo> = try {
            windows
        } catch (_: RuntimeException) {
            emptyList()
        }

        /** The topmost window of theirs among `all`, and its views' root. */
        private fun theirs(all: List<AccessibilityWindowInfo>): Pair<AccessibilityWindowInfo, AccessibilityNodeInfo>? {
            for (window in all.sortedByDescending { it.layer }) {
                if (window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY || window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                val root = window.root ?: continue
                if (StockMenuSkin.skinned(root.packageName?.toString())) return window to root
            }
            return null
        }

        override fun spot(): StockMenuSkin.Spot? {
            val all = onScreen()
            val (window, root) = theirs(all) ?: return null
            val place = android.graphics.Rect()
            window.getBoundsInScreen(place)
            return StockMenuSkin.Spot(
                root.packageName.toString(), window.id, SkinBounds(place.left, place.top, place.right, place.bottom),
                window.isActive || window.isFocused, all.map { it.id }.toSet(),
            )
        }

        override fun look(afresh: Boolean): StockMenuSkin.Sight {
            // What the service read before is kept by the system and brought up to date as views say they changed.
            if (afresh && Build.VERSION.SDK_INT >= 33) clearCache()
            val active = rootInActiveWindow
            val pkg = active?.packageName?.toString()
            val all = onScreen()
            // Their window in front; or one of theirs that's on screen and hasn't the focus yet (the skin says whether that's waited for).
            val inFront = active != null && StockMenuSkin.skinned(pkg)
            val root = (if (inFront) active else theirs(all)?.second) ?: return StockMenuSkin.Sight(pkg, false, null)
            if (all.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) return StockMenuSkin.Sight(pkg, true, null, !inFront)
            val screen = resources.displayMetrics
            val tree = SkinNodes.read(root, screen.widthPixels, screen.heightPixels) ?: return StockMenuSkin.Sight(pkg, false, null, !inFront)
            // Anything of theirs in a window of its own over that one (a box of words beside a panel) is part of the menu.
            val layer = root.window?.layer
            val over = if (layer == null) emptyList() else all
                .filter { it.layer > layer && it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
                .sortedBy { it.layer }
                .mapNotNull { it.root }
                .filter { StockMenuSkin.skinned(it.packageName?.toString()) }
                .mapNotNull { SkinNodes.read(it, screen.widthPixels, screen.heightPixels) }
            if (over.isEmpty()) return StockMenuSkin.Sight(pkg, false, tree, !inFront)
            val whole = SkinNode(
                bounds = SkinBounds(0, 0, screen.widthPixels, screen.heightPixels), packageName = root.packageName?.toString(),
                children = listOf(tree) + over,
            )
            return StockMenuSkin.Sight(pkg, false, whole, !inFront)
        }

        override fun shoot(got: (Bitmap?) -> Unit) = screenshot(PanelFrost.worker, got)

        override fun back() {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }

        override fun listen(closely: Boolean) {
            skinning = closely
            this@GearKeyService.listen()
        }
    }

    /** A node of the screen, for Pairing. */
    private class ScreenNode(private val info: AccessibilityNodeInfo, override val parent: Pairing.Node?) : Pairing.Node {
        override val text get() = info.text?.toString()
        override val viewId: String? get() = info.viewIdResourceName
        override val clickable get() = info.isClickable
        override val checkable get() = info.isCheckable
        override val scrollable get() = info.isScrollable
        override val children by lazy { (0 until info.childCount).mapNotNull { at -> info.getChild(at)?.let { ScreenNode(it, this) } } }
        override fun click() = info.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        override fun scrollForward() = info.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    /** A key that types a letter, a number or a sign, or that moves the focus, chooses or goes back, or turns the sound up or down. */
    private fun typesOrMoves(code: Int) = code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 || code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER ||
        code in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_PLUS || code in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_RIGHT_PAREN ||
        code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN ||
        code == KeyEvent.KEYCODE_VOLUME_MUTE || code == KeyEvent.KEYCODE_STAR || code == KeyEvent.KEYCODE_POUND

    override fun onInterrupt() {}

    /**
     * A picture of the screen as it is now, to `got` on `executor`, for the gear panel's Liquid Glass over
     * another app (PanelFrost), which can't see what's under it any other way: it's frosted at once, used
     * for that panel alone, and never kept or sent anywhere. Null where it can't be taken (before Android 11,
     * or the service isn't the one the system runs).
     */
    fun screenshot(executor: Executor, got: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) return got(null)
        val able = try {
            ((serviceInfo?.capabilities ?: 0) and AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT) != 0
        } catch (_: RuntimeException) {
            false
        }
        if (!able) return got(null)
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, executor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    val buffer = screenshot.hardwareBuffer
                    // The picture is in the graphics memory: copied out, so it can be shrunk and frosted.
                    val copy = try {
                        Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)?.let { hard ->
                            hard.copy(Bitmap.Config.ARGB_8888, false).also { hard.recycle() }
                        }
                    } catch (_: Throwable) {
                        null
                    } finally {
                        buffer.close()
                    }
                    got(copy)
                }

                override fun onFailure(errorCode: Int) = got(null)
            })
        } catch (_: RuntimeException) {
            got(null)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = WeakReference(this)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
        // One of the TV's menus may be in front already: it's drawn over from now (StockMenuSkin).
        main.post {
            if (connected) {
                try {
                    skin.wake()
                } catch (e: RuntimeException) {
                    Log.w(TAG, "couldn't look for the TV's menu", e)
                    stopSkin()
                }
            }
        }
        // Whether Moonlight is in front already, so the first change after this one shows the badge; and where
        // GOAT is, so the first badge doesn't wait for it to be found.
        lookForMoonlight()
        powerMade.value.warm()
        sleepTimer()
        PictureLock.keep(this)
        Pairing.started = { main.post { watchSettings(true) } }
        if (Pairing.underWay) watchSettings(true)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        connected = false
        stopSkin()
        stopPower()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        stopSkin()
        stopPower()
        main.removeCallbacks(sleep)
        main.removeCallbacks(pairingStep)
        Pairing.started = null
        if (running?.get() === this) running = null
        super.onDestroy()
    }

    private val main = Handler(Looper.getMainLooper())

    /** The sleep timer's end: the TV goes to sleep, as when its power button is pressed. */
    private val sleep = Runnable {
        SleepTimer.cancel(this)
        performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    }

    /** Waits for the panel's sleep timer (SleepTimer), or stops waiting when it's turned off. */
    private fun sleepTimer() {
        main.removeCallbacks(sleep)
        val end = SleepTimer.end(this) ?: return
        main.postDelayed(sleep, (end - SleepTimer.now()).coerceAtLeast(0L))
    }

    companion object {
        private const val TAG = "GearKeyService"
        private var running: WeakReference<GearKeyService>? = null

        /** What the service is also allowed while it follows one of the TV's menus: every view of it, and the windows on screen. */
        private const val SKIN_FLAGS =
            AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS

        /** How long the TV's settings are left to settle before a pairing reads them. */
        private const val STEP_MS = 300L
        private const val LEFT_MS = 800L
        private const val POLL_MS = 700L

        /** Moonlight's games for one computer (its AppView), with its list of computers behind. */
        private val MOONLIGHT_GAMES = AppLauncher.MOONLIGHT_PACKAGES.map { "$it/${AppLauncher.MOONLIGHT_CLASSES}AppView" }

        /** How long after a window comes to the front the active app is looked at, for the windows to settle. */
        private const val SETTLE_MS = 700L
        private const val LOOK_AGAIN_MS = 1500L
        private const val MORE_LOOKS = 2

        /** The panel set or turned off the sleep timer. */
        fun sleepTimerChanged() {
            running?.get()?.sleepTimer()
        }

        /** The service, while the system runs it. */
        fun current(): GearKeyService? = running?.get()

        /** The service, from when the system connects it until it lets it go: while it can read the screen and draw over it. */
        fun connected(): GearKeyService? = running?.get()?.takeIf { it.connected }
    }
}

/**
 * The Settings screen in front, if one is: SettingsActivity says so as it's
 * resumed and paused, and the gear closes it (GearKeyService). Both run on
 * the main thread.
 */
internal object FrontSettings {
    private var screen: WeakReference<Activity>? = null

    fun shown(activity: Activity) {
        screen = WeakReference(activity)
    }

    /** `activity` is no longer in front; a newer screen in front stays. */
    fun hidden(activity: Activity) {
        if (screen?.get() === activity) screen = null
    }

    fun current(): Activity? = screen?.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    fun clear() {
        screen = null
    }
}

/**
 * Whether a game is streaming from a computer in Moonlight now, from the windows GearKeyService hears come to the
 * front: Moonlight's in front, and the last of its screens to come there was its stream (its Game), so a dialog or
 * menu Moonlight puts over the stream still counts. While one is, nothing Mango does by itself comes over it
 * (MangoApp: a phone starting to mirror waits for the game to end), as on the computer the game runs on: a stream
 * covered by another screen is ended. What the person opens themselves opens as always. Without the service turned
 * on, it's never known, and nothing waits. On the main thread.
 */
object FrontWindow {
    private const val STREAM = "${AppLauncher.MOONLIGHT_CLASSES}Game"

    private var pkg = ""
    private var moonlightScreen = ""
    private val listeners = mutableListOf<() -> Unit>()

    fun seen(pkg: String, cls: String) {
        val was = gaming()
        this.pkg = pkg
        if (moonlight() && cls.startsWith(AppLauncher.MOONLIGHT_CLASSES)) moonlightScreen = cls
        if (gaming() != was) listeners.toList().forEach { it() }
    }

    private fun moonlight(): Boolean = pkg in AppLauncher.MOONLIGHT_PACKAGES

    fun gaming(): Boolean = moonlight() && moonlightScreen == STREAM

    /** `listener` each time a game's stream comes to the front or goes. */
    fun onChange(listener: () -> Unit) {
        listeners += listener
    }
}
