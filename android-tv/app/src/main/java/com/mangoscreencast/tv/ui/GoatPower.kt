package com.mangoscreencast.tv.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import org.json.JSONObject
import java.io.IOException
import java.net.Inet6Address
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * GOAT's power plan, the gaming PC the Asus ROG tile streams from: Performance or Silent, shown as a badge top-right
 * over the screen as Moonlight opens and after it closes (Chris, 2026-11-29: "visual proof my asus laptop goes from
 * silent to performance ... as soon as I open moonlight ... I want to see the silent badge after closing moonlight").
 *
 * GOAT switches by itself (game-power.ps1 there): Performance the moment Moonlight, on the TV or anywhere, starts
 * checking in with its Sunshine, and Silent once it stops. It writes the plan it's on to Sunshine's web folder, which
 * Sunshine serves to the home network without signing in. Mango only ever asks for that file, on Sunshine's web port:
 * never on Moonlight's own ports, or its asking would look to GOAT like Moonlight. GOAT is found the way Moonlight
 * finds it, by Sunshine's Bonjour name.
 *
 * Sunshine signs its own certificate, so none can be checked. Any is taken here: the file says only which of two
 * plans GOAT is on, nothing is sent, and all Mango does with it is draw the badge.
 */
object GoatPower {
    const val PERFORMANCE = "Performance"
    const val SILENT = "Silent"

    /** In the TV's log: what Mango saw of Moonlight, what GOAT said, and each badge (`adb logcat -s GoatPower`). */
    const val TAG = "GoatPower"
    private const val SERVICE_TYPE = "_nvstream._tcp"
    private const val WEB_PORT = 47990
    private const val PATH = "/assets/goat/power.json"
    private const val PREFS = "goat-power"

    /**
     * GOAT's plan now: "Performance", "Silent", or the name of a plan picked by hand; null if GOAT can't be reached.
     * Where GOAT was last time is asked first; with `look`, GOAT is looked for on the network if it isn't there.
     * Slow: off the main thread.
     */
    fun mode(context: Context, look: Boolean): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getString("host", null)
        last?.let { host -> ask(host)?.let { return it } }
        if (!look) return null
        val hosts = discover(context)
        if (hosts.isEmpty()) Log.i(TAG, "no Sunshine computer found on the network")
        for (host in hosts) {
            if (host == last) continue
            ask(host)?.let {
                prefs.edit().putString("host", host).apply()
                Log.i(TAG, "GOAT is at $host")
                return it
            }
        }
        return null
    }

    private fun ask(host: String): String? = try {
        val conn = URL("https", host, WEB_PORT, PATH).openConnection() as HttpsURLConnection
        conn.sslSocketFactory = anyCertificate
        conn.hostnameVerifier = HostnameVerifier { _, _ -> true }
        conn.connectTimeout = 1500
        conn.readTimeout = 2500
        conn.useCaches = false
        try {
            if (conn.responseCode != HttpsURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            val json = JSONObject(conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
            json.optString("mode").ifEmpty { null }
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        Log.i(TAG, "GOAT's power plan not at $host: ${e.message}")
        null
    }

    private val anyCertificate by lazy {
        val all = object : X509TrustManager {
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(all), SecureRandom()) }.socketFactory!!
    }

    /**
     * The addresses of the Sunshine computers on the network, by their Bonjour name: looks for up to `waitMs`, or
     * until a second has gone by with nothing new after the first is found.
     */
    private fun discover(context: Context, waitMs: Long = 4000): List<String> {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return emptyList()
        val found = LinkedBlockingQueue<NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                found.add(info)
            }
            override fun onServiceLost(info: NsdServiceInfo) {}
        }
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't look for GOAT", e)
            return emptyList()
        }
        val hosts = mutableListOf<String>()
        try {
            val until = SystemClock.elapsedRealtime() + waitMs
            while (true) {
                val left = until - SystemClock.elapsedRealtime()
                if (left <= 0) break
                val info = found.poll(if (hosts.isEmpty()) left else minOf(left, 1000), TimeUnit.MILLISECONDS) ?: break
                resolve(nsd, info)?.let { if (it !in hosts) hosts += it }
            }
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        return hosts
    }

    /** The address a found service is at (one at a time, as NsdManager resolves), or null. */
    private fun resolve(nsd: NsdManager, info: NsdServiceInfo): String? {
        val result = LinkedBlockingQueue<Result<String>>()
        try {
            @Suppress("DEPRECATION")
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    result.add(Result.failure(IOException("resolve failed: $errorCode")))
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    // IPv4 only: an IPv6 link-local address needs its interface named to be reached.
                    @Suppress("DEPRECATION")
                    val address = info.host?.takeIf { it !is Inet6Address }?.hostAddress
                    result.add(if (address == null) Result.failure(IOException("no IPv4 address")) else Result.success(address))
                }
            })
        } catch (e: RuntimeException) {
            return null
        }
        return result.poll(3, TimeUnit.SECONDS)?.getOrNull()
    }
}

/**
 * GOAT's plan following Moonlight: as Moonlight comes to the front, GOAT is asked every second until it says
 * Performance, and the badge shows; as Moonlight goes, until it says Silent (GOAT waits a few seconds of quiet
 * first). A newer arrival or departure takes over from the one before. GearKeyService says when; on the main thread.
 */
internal class GoatPowerWatch(private val context: Context) {
    private val io = Executors.newSingleThreadExecutor { Thread(it, "goat-power").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())
    private val round = AtomicInteger()
    private val badge = GoatPowerBadge(context)

    fun moonlight(open: Boolean) {
        val mine = round.incrementAndGet()
        val wanted = if (open) GoatPower.PERFORMANCE else GoatPower.SILENT
        val forMs = if (open) OPEN_WAIT_MS else CLOSE_WAIT_MS
        io.execute {
            val began = SystemClock.elapsedRealtime()
            var lookedAt = 0L
            var said: String? = null
            while (round.get() == mine && SystemClock.elapsedRealtime() - began < forMs) {
                val now = SystemClock.elapsedRealtime()
                val look = now - lookedAt >= LOOK_EVERY_MS
                if (look) lookedAt = now
                val mode = GoatPower.mode(context, look)
                if (mode != said) {
                    said = mode
                    Log.i(GoatPower.TAG, "GOAT says ${mode ?: "nothing"}, ${SystemClock.elapsedRealtime() - began} ms after Moonlight ${if (open) "came" else "went"}")
                }
                if (mode == wanted) {
                    main.post { if (round.get() == mine) badge.show(wanted) }
                    return@execute
                }
                SystemClock.sleep(ASK_EVERY_MS)
            }
            if (round.get() == mine) Log.i(GoatPower.TAG, "no $wanted badge: GOAT didn't say so within ${forMs / 1000} s")
        }
    }

    /** Finds GOAT now, so the first badge doesn't wait for that. */
    fun warm() {
        io.execute { GoatPower.mode(context, true) }
    }

    /** Stops asking, and takes the badge down. */
    fun stop() {
        round.incrementAndGet()
        main.post { badge.takeDown() }
    }

    private companion object {
        /** How long GOAT gets to say Performance after Moonlight opens, and Silent after it closes. */
        const val OPEN_WAIT_MS = 25_000L
        const val CLOSE_WAIT_MS = 45_000L
        const val ASK_EVERY_MS = 1000L
        /** How often GOAT is looked for by its Bonjour name while it can't be reached where it was. */
        const val LOOK_EVERY_MS = 3000L
    }
}

/**
 * The badge: top-right over whatever is on screen, the way GOAT's own badge is over its stream (the same size, the
 * same place, the same green and blue), for a few seconds; never in the way of a key or the focus.
 */
internal class GoatPowerBadge(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var shown: View? = null

    fun show(mode: String) {
        takeDown()
        val metrics = context.resources.displayMetrics
        val screen = minOf(metrics.widthPixels, metrics.heightPixels)
        val margin = screen * 3 / 100
        val view = Badge(context, mode)
        val params = WindowManager.LayoutParams(
            screen * 46 / 100,
            screen * 9 / 100,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = margin
            y = margin
            title = WINDOW
        }
        try {
            windows.addView(view, params)
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't show GOAT's badge", e)
            return
        }
        Log.i(TAG, "$mode badge shown")
        shown = view
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(FADE_IN_MS).withEndAction {
            view.animate().alpha(0f).setStartDelay(SHOW_MS).setDuration(FADE_OUT_MS).withEndAction {
                if (shown === view) takeDown()
            }
        }
    }

    fun takeDown() {
        val view = shown ?: return
        shown = null
        view.animate().cancel()
        try {
            windows.removeViewImmediate(view)
        } catch (e: RuntimeException) {
            Log.w(TAG, "GOAT's badge was already down", e)
        }
    }

    /** A dark card: the plan's stripe and icon (Lucide zap or moon) in its colour, its name, and what it means. */
    private class Badge(context: Context, mode: String) : View(context) {
        private val performance = mode == GoatPower.PERFORMANCE
        private val accent = if (performance) GREEN else BLUE
        private val title = when (mode) {
            GoatPower.PERFORMANCE -> context.getString(R.string.goat_power_performance)
            GoatPower.SILENT -> context.getString(R.string.goat_power_silent)
            else -> context.getString(R.string.goat_power_other, mode)
        }
        private val detail = context.getString(if (performance) R.string.goat_power_full else R.string.goat_power_quiet)
        private val icon: Drawable? = ContextCompat.getDrawable(context, if (performance) R.drawable.ic_lucide_zap else R.drawable.ic_lucide_moon)
            ?.mutate()?.apply { setTint(accent) }
        private val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CARD }
        private val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        /** A hairline of light round the card, so it stands off a dark screen (Moonlight's is dark grey). */
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x38FFFFFF
            style = Paint.Style.STROKE
        }
        private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            typeface = ResourcesCompat.getFont(context, R.font.inter_display_semibold)
        }
        private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBEBEC4.toInt()
            typeface = ResourcesCompat.getFont(context, R.font.inter_display_medium)
        }
        private val shape = Path()
        private val box = RectF()

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = h / 6
            box.set(0f, 0f, w, h)
            shape.reset()
            shape.addRoundRect(box, h / 4, h / 4, Path.Direction.CW)
            canvas.drawPath(shape, card)
            canvas.save()
            canvas.clipPath(shape)
            canvas.drawRect(0f, 0f, pad / 2, h, stripe)
            canvas.restore()
            edge.strokeWidth = (h / 54).coerceAtLeast(1f)
            val inset = edge.strokeWidth / 2
            box.set(inset, inset, w - inset, h - inset)
            canvas.drawRoundRect(box, h / 4 - inset, h / 4 - inset, edge)
            val size = (h * 0.40f).toInt()
            val left = (pad * 2).toInt()
            val top = ((h - size) / 2).toInt()
            icon?.setBounds(left, top, left + size, top + size)
            icon?.draw(canvas)
            val textLeft = left + size + pad * 1.4f
            big.textSize = h * 0.30f
            small.textSize = h * 0.20f
            canvas.drawText(title, textLeft, h * 0.14f - big.ascent(), big)
            canvas.drawText(detail, textLeft, h * 0.54f - small.ascent(), small)
        }
    }

    private companion object {
        const val TAG = "GoatPower"
        const val WINDOW = "GOAT power"
        const val FADE_IN_MS = 220L
        /** Long enough to be seen by someone who looks up as Moonlight opens (the first, at 3.8 s, was missed). */
        const val SHOW_MS = 6500L
        const val FADE_OUT_MS = 450L
        /** GOAT's badge's own colours (power-toast.cs there): green for Performance, blue for Silent; the card at 94%. */
        val GREEN = 0xFF107C10.toInt()
        val BLUE = 0xFF4285F4.toInt()
        val CARD = 0xF018181C.toInt()
    }
}
