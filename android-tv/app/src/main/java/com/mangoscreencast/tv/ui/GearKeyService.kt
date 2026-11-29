package com.mangoscreencast.tv.ui

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.mangoscreencast.tv.shell.Pairing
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
 * And it gives the gear's panel its Liquid Glass over another app: a picture of the screen as the
 * panel opens ([screenshot]), frosted at once for the panel to be glass over, and nothing else.
 *
 * And while Mango is pairing with the TV (Pairing: once, so Delete App can delete an app built into the
 * TV), and only then, it reads the TV's settings on screen, takes them to Wireless debugging's Pair device
 * with pairing code, and reads the code there. It reads no other app, and nothing at any other time.
 *
 * It's turned on once over adb, as the TV's own settings are off:
 * `adb shell settings put secure enabled_accessibility_services
 * com.mangoscreencast.tv/com.mangoscreencast.tv.ui.GearKeyService`
 */
class GearKeyService : AccessibilityService() {
    /** The window in front, as "package/class", from the last window that came to the front. */
    private var front: String? = null

    public override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && front == MOONLIGHT_GAMES) {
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
        if (watching) {
            if (!Pairing.underWay) watchSettings(false)
            else if (event.packageName == Pairing.SETTINGS_PACKAGE && !stepWaiting) {
                stepWaiting = true
                main.postDelayed(pairingStep, STEP_MS)
            }
        }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        front = "${event.packageName}/${event.className}"
        FrontWindow.seen(event.packageName?.toString().orEmpty(), event.className?.toString().orEmpty())
    }

    /** Whether it's reading the TV's settings for a pairing (Pairing). */
    private var watching = false
    private var labels: Pairing.Labels? = null
    private var stepWaiting = false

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
        val info = serviceInfo ?: return
        info.eventTypes = if (on) AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        info.flags = if (on) info.flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            else info.flags and AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS.inv()
        serviceInfo = info
        main.removeCallbacks(pairingStep)
        stepWaiting = on
        if (on) main.postDelayed(pairingStep, STEP_MS)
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
        sleepTimer()
        Pairing.started = { main.post { watchSettings(true) } }
        if (Pairing.underWay) watchSettings(true)
    }

    override fun onDestroy() {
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
        private var running: WeakReference<GearKeyService>? = null

        /** How long the TV's settings are left to settle before a pairing reads them. */
        private const val STEP_MS = 300L
        private const val POLL_MS = 700L

        /** Moonlight's games for one computer (its AppView), with its list of computers behind. */
        private const val MOONLIGHT_GAMES = "com.limelight/com.limelight.AppView"

        /** The panel set or turned off the sleep timer. */
        fun sleepTimerChanged() {
            running?.get()?.sleepTimer()
        }

        /** The service, while the system runs it. */
        fun current(): GearKeyService? = running?.get()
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
    private const val MOONLIGHT = "com.limelight"
    private const val STREAM = "com.limelight.Game"

    private var pkg = ""
    private var moonlightScreen = ""
    private val listeners = mutableListOf<() -> Unit>()

    fun seen(pkg: String, cls: String) {
        val was = gaming()
        this.pkg = pkg
        if (pkg == MOONLIGHT && cls.startsWith("$MOONLIGHT.")) moonlightScreen = cls
        if (gaming() != was) listeners.toList().forEach { it() }
    }

    fun gaming(): Boolean = pkg == MOONLIGHT && moonlightScreen == STREAM

    /** `listener` each time a game's stream comes to the front or goes. */
    fun onChange(listener: () -> Unit) {
        listeners += listener
    }
}
