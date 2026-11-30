package com.mangoscreencast.tv.goat

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.mangoscreencast.tv.BuildConfig
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.apps.AppLauncher
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * The Moonlight page, opened by Home's Asus ROG tile: GOAT's games in Apple's look on Liquid Glass. A thin side bar
 * (Home, Library, Game Pass, Steam; Settings at its foot) and a page beside it: the game last played across the
 * screen with the ones before it, every game as a cover, and the two stores' own lists to look through. OK on a game
 * starts it on GOAT in Moonlight, straight into the stream (GoatLibrary.play); quitting the game comes back here.
 * Back goes to the side bar, and from the side bar home.
 *
 * The page itself is a web page, tv-dashboard/ at the top of the repository (index.html, app.css, app.js), which the
 * build takes as the app's assets and GitHub Pages shows as a sample. Here it's shown in a WebView: it's drawn once,
 * in CSS, in a dark and a light theme. This activity is its host. It hands the page the remote
 * (window.remote), and answers what the page asks for at https://moonlight.mango/, which never leaves the TV:
 *
 *  - /goat/library.json, /goat/refresh, /goat/played.json, /goat/art/…: GOAT's games and their pictures (GoatLibrary)
 *  - /proxy?u=… and /img?u=…: a store's public list or picture, fetched here for the page (LISTS, PICTURES only)
 *  - any …/font/….ttf: Inter Display, the app's own (res/font); everything else: the page's own files
 *
 * and, as window.Mango, starts a game, opens a store's game on GOAT (store, StoreRequest), opens Moonlight itself (for its settings), closes the page, and says how
 * many of the screen's pixels the page has (window.fit too, when that changes).
 *
 * The page the app carries is the one from its build. Its copy on the web (this repository's GitHub Pages, the
 * owner's own) may be newer, a change to the page not needing a new app: each time the page opens, that copy's
 * version.json is read, and a later version's files are fetched whole, kept, and shown from then on (newerPage).
 */
class MoonlightActivity : Activity() {
    private lateinit var web: WebView
    private val main = Handler(Looper.getMainLooper())
    /** The page's files as fetched from the web, when they're a later version than the app's own; else null. */
    @Volatile
    private var fetchedPage: File? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        web.isVerticalScrollBarEnabled = false
        web.isHorizontalScrollBarEnabled = false
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.settings.textZoom = 100
        web.webViewClient = Host()
        web.addJavascriptInterface(Bridge(), "Mango")
        setContentView(web, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        web.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) fit()
        }
        // Lists and pictures fetched for the page a day or more ago: gone.
        File(cacheDir, FETCHED).listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }?.forEach { it.delete() }
        // A page fetched from the web earlier, if it's still later than the app's own (an update of the app catches up).
        val kept = File(filesDir, PAGE_KEPT)
        fetchedPage = kept.takeIf { PAGE_FILES.all { name -> File(it, name).length() > 0 } && later(versionOf(it), ownVersion()) }
        web.loadUrl("https://$HOST/index.html")
        thread(name = "MoonlightPage") { newerPage() }
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        // Back from a game, or from anything else that covered the page: it asks GOAT again and leaves "Starting".
        web.evaluateJavascript("window.resumed&&window.resumed()", null)
    }

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    // ---- the remote: the page moves its own focus, so every key goes to it and none to the WebView ----

    private fun remote(key: String) {
        web.evaluateJavascript("window.remote&&window.remote('$key')", null)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> "left"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "right"
            KeyEvent.KEYCODE_DPAD_UP -> "up"
            KeyEvent.KEYCODE_DPAD_DOWN -> "down"
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> "ok"
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> "back"
            else -> return super.dispatchKeyEvent(event)
        }
        val moves = key != "ok" && key != "back"
        // A held arrow keeps moving; a held OK or Back is one press.
        if (event.action == KeyEvent.ACTION_DOWN && (moves || event.repeatCount == 0)) {
            click(if (moves) event.keyCode else KeyEvent.KEYCODE_DPAD_CENTER, event.repeatCount > 0)
            remote(key)
        }
        return true
    }

    /**
     * A controller's stick and D-pad arrive as movement, not keys. Left unhandled here (and kept from the WebView,
     * which would take them for itself), Android turns them into the arrow keys above, as on every other page.
     */
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        if ((event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) false else super.dispatchGenericMotionEvent(event)

    /** The TV's click for a move or a press, as everywhere else (the page moves its own focus, so Android doesn't). */
    private fun click(keyCode: Int, repeating: Boolean) {
        val direction = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
            else -> return window.decorView.playSoundEffect(SoundEffectConstants.CLICK)
        }
        val sound = if (Build.VERSION.SDK_INT >= 33) SoundEffectConstants.getConstantForFocusDirection(direction, repeating)
            else SoundEffectConstants.getContantForFocusDirection(direction)
        window.decorView.playSoundEffect(sound)
    }

    // ---- what the page may do ----

    inner class Bridge {
        /** Starts the game on GOAT in Moonlight. False if GOAT has no such game, or the TV no Moonlight. */
        @JavascriptInterface
        fun play(key: String): Boolean {
            val library = GoatLibrary.cached(applicationContext) ?: return false
            val game = library.games.firstOrNull { it.key == key } ?: return false
            if (launcher().moonlight() == null) return false
            main.post { if (!isFinishing) GoatLibrary.play(this@MoonlightActivity, library, game) }
            return true
        }

        /**
         * Opens a store's game on GOAT: its install (or buying) page in the Xbox app or Steam, streamed here by GOAT's
         * Store app, which collects the request from the TV (StoreRequest). `kind`: xbox, steam-install or
         * steam-store; `id`: the Microsoft Store's product ID, or Steam's app ID. "ok", or why not.
         */
        @JavascriptInterface
        fun store(kind: String, id: String, name: String): String {
            val pattern = when (kind) {
                "xbox" -> Regex("[A-Z0-9]{12}")
                "steam-install", "steam-store" -> Regex("[0-9]{1,10}")
                else -> return "bad-kind"
            }
            if (!id.matches(pattern)) return "bad-id"
            val library = GoatLibrary.cached(applicationContext) ?: return "no-store"
            val app = library.storeAppId ?: return "no-store"
            if (launcher().moonlight() == null) return "no-moonlight"
            StoreRequest.put(kind, id, name.take(120))
            Log.i(TAG, "store: $kind $id ($name)")
            main.post { if (!isFinishing) GoatLibrary.launch(this@MoonlightActivity, library, app, "Store") }
            return "ok"
        }

        /** Moonlight itself, for its own settings (the gear at its top left). */
        @JavascriptInterface
        fun moonlight() {
            main.post { launcher().moonlight()?.let { runCatching { startActivity(it) } } }
        }

        @JavascriptInterface
        fun exit() {
            main.post { finish() }
        }

        @JavascriptInterface
        fun version(): String = BuildConfig.VERSION_NAME

        /** A line in the TV's log from the page: each press of the remote and where it left the focus. */
        @JavascriptInterface
        fun log(text: String) {
            Log.i(TAG, text.take(300))
        }

        /** How many of the screen's pixels the page has: it fits itself to these (see `size`). */
        @JavascriptInterface
        fun width(): Int = size().first

        @JavascriptInterface
        fun height(): Int = size().second
    }

    /**
     * The page's room on the screen, in the screen's pixels. The page can't count them itself: the WebView's own
     * innerWidth was the screen's pixels where the page's units were wanted, which drew it at twice the size.
     * The screen's own size bounds it, for a view that says it's larger than the screen it's on.
     */
    private fun size(): Pair<Int, Int> {
        val screen = resources.displayMetrics
        val w = if (web.width > 0) minOf(web.width, screen.widthPixels) else screen.widthPixels
        val h = if (web.height > 0) minOf(web.height, screen.heightPixels) else screen.heightPixels
        return w to h
    }

    /** Tells the page its room, once it has loaded and whenever that changes. */
    private fun fit() {
        val (w, h) = size()
        Log.i(TAG, "the page has ${w}x$h px (the view ${web.width}x${web.height}, the screen ${resources.displayMetrics.widthPixels}x${resources.displayMetrics.heightPixels} at ${resources.displayMetrics.density})")
        web.evaluateJavascript("window.fit&&window.fit($w,$h)", null)
    }

    private fun launcher() = AppLauncher(packageManager, AppLauncher.isFireTv(this))

    // ---- what the page asks for ----

    private inner class Host : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url
            if (url.host != HOST) return null
            return try {
                answer(url)
            } catch (e: Exception) {
                Log.w(TAG, "${url.path}: $e")
                no(502, "No answer")
            }
        }

        /** The page is the only page: it goes nowhere else. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        override fun onPageFinished(view: WebView, url: String) = fit()
    }

    /** On one of the WebView's own threads, so it may take its time (GOAT, a store). */
    private fun answer(url: Uri): WebResourceResponse {
        val path = url.path ?: "/"
        return when {
            path == "/goat/library.json" -> GoatLibrary.file(this).takeIf { it.isFile }?.let { ok("application/json", it.inputStream()) }
                ?: no(404, "Not fetched yet")
            path == "/goat/refresh" -> if (GoatLibrary.refresh(applicationContext) != null) ok("application/json", GoatLibrary.file(this).inputStream())
                else no(503, "GOAT is not answering")
            path == "/goat/played.json" -> ok("application/json", ByteArrayInputStream(JSONObject(GoatLibrary.played(this)).toString().toByteArray()))
            path.startsWith("/goat/art/") -> GoatLibrary.art(this, path.removePrefix("/goat/art/"))?.let { ok("image/jpeg", it.inputStream()) }
                ?: no(404, "No such picture")
            path.endsWith(".ttf") -> FONTS[path.substringAfterLast('/')]?.let { ok("font/ttf", resources.openRawResource(it)) }
                ?: no(404, "No such font")
            path == "/proxy" -> fetched(url.getQueryParameter("u"), LISTS, "application/json")
            path == "/img" -> fetched(url.getQueryParameter("u"), PICTURES, "image/jpeg")
            else -> page(if (path == "/") "index.html" else path.removePrefix("/"))
        }
    }

    /** One of the page's own files: the later version fetched from the web if there is one, else the app's own (its assets). */
    private fun page(name: String): WebResourceResponse {
        val type = TYPES[name.substringAfterLast('.', "")]
        if (type == null || !name.matches(NAME) || name.startsWith(".")) return no(404, "Not a page")
        return try {
            val fetched = fetchedPage?.let { File(it, name) }?.takeIf { it.isFile }
            ok(type, fetched?.inputStream() ?: assets.open(name))
        } catch (e: IOException) {
            no(404, "Not a page")
        }
    }

    private fun ownVersion(): String =
        runCatching { JSONObject(assets.open("version.json").use { it.readBytes().toString(Charsets.UTF_8) }).optString("version") }.getOrDefault("")

    private fun versionOf(folder: File): String =
        runCatching { JSONObject(File(folder, "version.json").readText()).optString("version") }.getOrDefault("")

    /**
     * Fetches the page from the web if the one there is a later version than the one showing, keeps it, and shows it.
     * All its files or none: they're fetched to one side, and the version is read again after them, so that a
     * deploy landing meanwhile doesn't leave halves of two. Off the main thread; quiet without a network.
     */
    private fun newerPage() {
        try {
            val stamp = System.currentTimeMillis()
            fun get(name: String): ByteArray {
                val conn = URL(BuildConfig.DASHBOARD_URL + name + "?t=" + stamp).openConnection() as HttpURLConnection
                conn.connectTimeout = 6000
                conn.readTimeout = 15000
                try {
                    if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode} for $name")
                    return conn.inputStream.use { it.readBytes() }
                } finally {
                    conn.disconnect()
                }
            }
            fun there() = JSONObject(get("version.json").toString(Charsets.UTF_8)).optString("version")
            val version = there()
            val showing = fetchedPage?.let { versionOf(it) } ?: ownVersion()
            if (!version.matches(VERSION) || !later(version, showing)) return
            val fresh = File(filesDir, "$PAGE_KEPT.new")
            fresh.deleteRecursively()
            fresh.mkdirs()
            for (name in PAGE_FILES - "version.json") {
                val bytes = get(name)
                if (bytes.isEmpty()) throw IOException("$name is empty")
                File(fresh, name).writeBytes(bytes)
            }
            if (there() != version) return
            File(fresh, "version.json").writeText("{ \"version\": \"$version\" }")
            val kept = File(filesDir, PAGE_KEPT)
            kept.deleteRecursively()
            if (!fresh.renameTo(kept)) return
            fetchedPage = kept
            Log.i(TAG, "the page is now $version, from the web (the app's own is ${ownVersion()})")
            main.post { if (!isFinishing && !isDestroyed) web.reload() }
        } catch (e: Exception) {
            Log.i(TAG, "no newer page from the web: $e")
        }
    }

    /**
     * A store's list or picture, from one of `hosts` only, fetched for the page (which can't read another site's
     * answers itself) and kept a while: a list for KEEP_MS, so moving between the stores doesn't ask again.
     */
    private fun fetched(address: String?, hosts: Set<String>, type: String): WebResourceResponse {
        if (address == null) return no(400, "No address")
        val url = try {
            URL(address)
        } catch (e: IOException) {
            return no(400, "No address")
        }
        if (url.protocol != "https" || url.host !in hosts) return no(403, "Not a store")
        val folder = File(cacheDir, FETCHED).apply { mkdirs() }
        val name = MessageDigest.getInstance("SHA-256").digest(address.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val kept = File(folder, name)
        if (!kept.isFile || System.currentTimeMillis() - kept.lastModified() > KEEP_MS) {
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 20000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0")
            conn.setRequestProperty("Accept-Language", "en-US")
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return no(502, "The store said ${conn.responseCode}")
                val part = File(folder, "$name.part")
                conn.inputStream.use { from -> part.outputStream().use { from.copyTo(it) } }
                kept.delete()
                if (!part.renameTo(kept)) return no(502, "Could not keep it")
            } finally {
                conn.disconnect()
            }
        }
        return ok(type, kept.inputStream())
    }

    private fun ok(type: String, body: InputStream) = WebResourceResponse(
        type, if (type.startsWith("image/") || type.startsWith("font/")) null else "utf-8", 200, "OK", mapOf("Cache-Control" to "no-store"), body,
    )

    private fun no(code: Int, why: String) = WebResourceResponse(
        "text/plain", "utf-8", code, why, mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(ByteArray(0)),
    )

    private companion object {
        const val TAG = "MangoMoonlight"
        /** The page's own address: a name no site has, answered here. */
        const val HOST = "moonlight.mango"
        const val FETCHED = "moonlight"
        /** Where a later page from the web is kept, and the files that make a page. */
        const val PAGE_KEPT = "moonlight-page"
        val PAGE_FILES = listOf("index.html", "app.css", "app.js", "icons.js", "version.json")
        val VERSION = Regex("[0-9]+(\\.[0-9]+){1,3}")

        /** Whether version `a` is later than `b`: "1.0.10" is later than "1.0.9". */
        fun later(a: String, b: String): Boolean {
            val x = a.split('.').map { it.toIntOrNull() ?: 0 }
            val y = b.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
                if (d != 0) return d > 0
            }
            return false
        }
        const val KEEP_MS = 20 * 60_000L
        val NAME = Regex("[A-Za-z0-9._-]+")
        val TYPES = mapOf("html" to "text/html", "css" to "text/css", "js" to "text/javascript", "json" to "application/json")
        val FONTS = mapOf(
            "inter_display_regular.ttf" to R.font.inter_display_regular,
            "inter_display_medium.ttf" to R.font.inter_display_medium,
            "inter_display_semibold.ttf" to R.font.inter_display_semibold,
            "inter_display_bold.ttf" to R.font.inter_display_bold,
        )
        /** Game Pass's and Steam's public lists, which the page shows (app.js); and where their pictures are kept. */
        val LISTS = setOf("catalog.gamepass.com", "displaycatalog.mp.microsoft.com", "store.steampowered.com", "api.steampowered.com")
        val PICTURES = setOf("store-images.s-microsoft.com", "shared.akamai.steamstatic.com", "shared.cloudflare.steamstatic.com", "shared.fastly.steamstatic.com")
    }
}
