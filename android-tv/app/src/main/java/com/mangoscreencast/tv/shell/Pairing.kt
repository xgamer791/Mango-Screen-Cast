package com.mangoscreencast.tv.shell

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import java.util.concurrent.Executors

/**
 * Pairing Mango with the TV, once, so it can use the TV's shell (TvShell). As a computer pairs over Wireless
 * debugging, with Pair device with pairing code, but Mango does the steps itself: it turns Wireless debugging
 * on, opens its page (straight, through the settings app's TwoPanelActivity; Developer options if that page
 * doesn't come, or doesn't show its rows), and the gear key service (ui/GearKeyService, the accessibility
 * service), only while a pairing is under way, reads the TV's settings on screen and goes to Wireless debugging,
 * then Pair device with pairing code ([next]); when the pairing code shows, Mango pairs with it and goes back
 * Home, and what it was paired for goes ahead.
 *
 * Left part-way (Back or Home pressed, so the TV's settings are no longer in front: [left]), or not done within
 * [LASTS_MS], it's over, and what it was for hears so (`failed`).
 *
 * It never presses anything else in the TV's settings: not Wireless debugging's own Disabled, nor any switch.
 */
object Pairing {
    private const val TAG = "MangoPairing"
    const val SETTINGS_PACKAGE = "com.android.tv.settings"
    private const val LASTS_MS = 60 * 1000L
    private const val PRESS_AGAIN_MS = 3_000L
    private const val MAX_SCROLLS = 20

    /** A node on screen, as the accessibility service sees it (tests stand in for it). */
    interface Node {
        val text: String?
        val viewId: String?
        val clickable: Boolean
        val checkable: Boolean
        val scrollable: Boolean
        val parent: Node?
        val children: List<Node>
        fun click(): Boolean
        fun scrollForward(): Boolean
    }

    /** What to do on the screen as it is. */
    sealed interface Step {
        data class Pair(val port: Int, val code: String) : Step
        data class Press(val node: Node, val label: String) : Step
        data class Scroll(val node: Node) : Step
        data object Wait : Step
    }

    /** The TV's settings' own words for its rows (so it works in any language the TV is in). */
    data class Labels(val wirelessDebugging: String, val pairWithCode: String)

    /** Wireless debugging's page, which the settings app's TwoPanelActivity opens by its class (TvSettings.PAGE_ACTION). */
    private const val PAGE_ACTION = "com.android.settings.TWO_PANEL_SETTINGS"
    private const val PAGE_EXTRA = "FRAGMENT_NAME"
    private const val WIRELESS_PAGE = "com.android.tv.settings.system.development.WirelessDebuggingFragment"

    /** How long the TV's settings may show nothing to do before Developer options is opened instead. */
    private const val STRAIGHT_MS = 4_000L

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var until = 0L
    @Volatile private var paired: (() -> Unit)? = null
    @Volatile private var failed: (() -> Unit)? = null
    @Volatile private var shown = false
    private var startedAt = 0L
    private var fellBack = false
    private var app: Context? = null

    /** Wireless debugging's page never came (or went at once): Developer options, the long way. */
    private val straightCheck = Runnable {
        val context = app
        if (underWay && !fellBack && !shown && context != null) {
            Log.i(TAG, "pairing: Wireless debugging's page didn't show, Developer options instead")
            developerOptions(context)
        }
    }
    @Volatile private var pairing = false
    private var pressed: Pair<String, Long>? = null
    private var scrolls = 0

    /** Whether a pairing is under way: the gear key service reads the TV's settings only then. */
    val underWay get() = SystemClock.uptimeMillis() < until

    /** Something listening for the pairing to be under way (the gear key service, to read the TV's settings). */
    @Volatile var started: (() -> Unit)? = null

    /**
     * Starts pairing: Wireless debugging on, Developer options open; `then`, on a worker thread, once the TV
     * has paired with Mango. False if it can't start (Mango can't open the TV's settings).
     */
    fun start(context: Context, then: () -> Unit, failed: () -> Unit = {}): Boolean {
        TvShell.turnOn(context)
        paired = then
        this.failed = failed
        shown = false
        fellBack = false
        pressed = null
        scrolls = 0
        startedAt = SystemClock.uptimeMillis()
        until = startedAt + LASTS_MS
        app = context.applicationContext
        main.removeCallbacks(timeUp)
        main.postDelayed(timeUp, LASTS_MS)
        main.removeCallbacks(straightCheck)
        main.postDelayed(straightCheck, STRAIGHT_MS)
        started?.invoke()
        val straight = Intent(PAGE_ACTION).setPackage(SETTINGS_PACKAGE).putExtra(PAGE_EXTRA, WIRELESS_PAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(straight)
            Log.i(TAG, "pairing: Wireless debugging opened")
            true
        } catch (e: Exception) {
            Log.i(TAG, "pairing: Wireless debugging didn't open (${e.message}), Developer options instead")
            developerOptions(context)
        }
    }

    private fun developerOptions(context: Context): Boolean = try {
        fellBack = true
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        Log.w(TAG, "can't open Developer options: ${e.message}")
        stop()
        false
    }

    fun stop() {
        until = 0
        paired = null
        failed = null
        main.removeCallbacks(timeUp)
        main.removeCallbacks(straightCheck)
    }

    /** It wasn't done in time: over, and what it was for hears so. */
    private val timeUp = Runnable { giveUp("not done in time") }

    /**
     * Something other than the TV's settings is in front, after they'd shown for this pairing (the gear key
     * service): Back or Home was pressed part-way, so it's over.
     */
    fun left() {
        if (!underWay || pairing || !shown) return
        giveUp("the TV's settings were left")
    }

    private fun giveUp(why: String) {
        if (until == 0L) return
        Log.i(TAG, "pairing over: $why")
        val tell = failed
        stop()
        tell?.invoke()
    }

    /** The TV's settings' labels, from its own resources; English where it hasn't got them. */
    fun labels(context: Context): Labels {
        val res = try {
            context.packageManager.getResourcesForApplication(SETTINGS_PACKAGE)
        } catch (_: Exception) {
            null
        }
        fun string(name: String, english: String) =
            res?.getIdentifier(name, "string", SETTINGS_PACKAGE)?.takeIf { it != 0 }?.let(res::getString) ?: english
        return Labels(string("adb_wireless_settings", "Wireless debugging"), string("adb_pair_method_code_title", "Pair device with pairing code"))
    }

    /**
     * The TV's settings on screen changed (the gear key service, while [underWay]): goes a step on. Pairs when
     * the pairing code shows; `home` takes the TV back to Home once it has.
     */
    fun seen(context: Context, root: Node, labels: Labels, home: () -> Unit) {
        if (!underWay || pairing) return
        shown = true
        val step = next(root, labels)
        // Wireless debugging's page, opened straight, has nothing to press: Developer options, the long way.
        if (step == Step.Wait && !fellBack && SystemClock.uptimeMillis() - startedAt > STRAIGHT_MS) {
            Log.i(TAG, "pairing: nothing to press on the page that opened, Developer options instead")
            developerOptions(context.applicationContext)
            return
        }
        when (step) {
            is Step.Pair -> {
                pairing = true
                val app = context.applicationContext
                worker.execute {
                    val ok = TvShell.pair(app, step.port, step.code)
                    Log.i(TAG, "paired: $ok")
                    pairing = false
                    if (!ok) return@execute
                    val then = paired
                    stop()
                    main.post { home() }
                    then?.invoke()
                }
            }
            is Step.Press -> {
                val now = SystemClock.uptimeMillis()
                val last = pressed
                if (last != null && last.first == step.label && now - last.second < PRESS_AGAIN_MS) return
                pressed = step.label to now
                step.node.click()
            }
            is Step.Scroll -> if (scrolls++ < MAX_SCROLLS) step.node.scrollForward()
            Step.Wait -> {}
        }
    }

    /**
     * The next step on the TV's settings as they are: the pairing code and port, when Pair device with pairing
     * code shows them; else Pair device with pairing code to press; else Developer options' Wireless debugging
     * (never a switch or radio button, as Wireless debugging's own Disabled is); else the list to scroll on.
     */
    fun next(root: Node, labels: Labels): Step {
        val nodes = all(root)
        // By the views' names where the screen has them (Wireless debugging's own screen shows its connecting port
        // too, never to be taken for the pairing one); by what they say only where it has none.
        val named = nodes.any { it.viewId != null }
        val code = if (named) nodes.firstOrNull { it.viewId?.endsWith(":id/pairing_code") == true }?.text?.let(::code)
            else nodes.firstNotNullOfOrNull { it.text?.let(::code) }
        val port = if (named) nodes.firstOrNull { it.viewId?.endsWith(":id/ip_address_port") == true }?.text?.let(::port)
            else nodes.firstNotNullOfOrNull { it.text?.let(::port) }
        if (code != null && port != null) return Step.Pair(port, code)
        pressable(nodes, labels.pairWithCode)?.let { return Step.Press(it, labels.pairWithCode) }
        pressable(nodes, labels.wirelessDebugging)?.let { return Step.Press(it, labels.wirelessDebugging) }
        if (nodes.none { same(it.text, labels.wirelessDebugging) }) nodes.firstOrNull { it.scrollable }?.let { return Step.Scroll(it) }
        return Step.Wait
    }

    /** The row to press for the words `label`: the clickable row it's in, never a switch or radio button. */
    private fun pressable(nodes: List<Node>, label: String): Node? = nodes.asSequence()
        .filter { same(it.text, label) }
        .mapNotNull { node -> generateSequence(node) { it.parent }.take(4).firstOrNull { it.clickable } }
        .firstOrNull { row -> !row.checkable && all(row).none { it.checkable } }

    private fun same(text: String?, label: String) = text != null && text.trim().equals(label.trim(), ignoreCase = true)

    /** Six digits, as Wireless debugging shows a pairing code. */
    internal fun code(text: String): String? = text.filter { !it.isWhitespace() }.takeIf { it.length == 6 && it.all(Char::isDigit) }

    /** The port in "IP address & Port" (192.168.1.69:37145). */
    internal fun port(text: String): Int? =
        Regex("^\\s*\\[?[0-9a-fA-F.:]+]?:(\\d{2,5})\\s*$").find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..65535 }
            ?.takeIf { text.contains('.') || text.contains('[') }

    private fun all(root: Node): List<Node> {
        val out = mutableListOf<Node>()
        val stack = ArrayDeque(listOf(root))
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            out += node
            node.children.asReversed().forEach(stack::addLast)
        }
        return out
    }
}
