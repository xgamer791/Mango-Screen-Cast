package com.mangoscreencast.tv.ui

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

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
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        front = "${event.packageName}/${event.className}"
        FrontWindow.seen(event.packageName?.toString().orEmpty(), event.className?.toString().orEmpty())
    }

    override fun onInterrupt() {}

    override fun onCreate() {
        super.onCreate()
        running = WeakReference(this)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        sleepTimer()
    }

    override fun onDestroy() {
        main.removeCallbacks(sleep)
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

        /** Moonlight's games for one computer (its AppView), with its list of computers behind. */
        private const val MOONLIGHT_GAMES = "com.limelight/com.limelight.AppView"

        /** The panel set or turned off the sleep timer. */
        fun sleepTimerChanged() {
            running?.get()?.sleepTimer()
        }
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
