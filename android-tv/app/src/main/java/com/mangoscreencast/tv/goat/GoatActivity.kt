package com.mangoscreencast.tv.goat

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.util.LruCache
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.apps.AppLauncher
import com.mangoscreencast.tv.ui.Canvas1440Layout
import java.io.File
import java.util.Calendar
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * The GOAT page, opened by Home's Asus ROG tile: the games on GOAT, the gaming PC the TV streams
 * from, as a console's home lays out its own. The focused game's hero fills the screen behind its
 * logo, with where it's from and when it was last played; its cover is ringed in the row along
 * the bottom, the last played first. Left and Right move along the row, and OK starts the game
 * in Moonlight straight away: no Moonlight lists, no Steam or Xbox screens (GOAT opens the game
 * itself). Quitting the game comes back here. Back goes home.
 *
 * The page shows the library as last fetched at once, then asks GOAT for it again: a game
 * installed or removed there, or played, shows when it answers. See [GoatLibrary].
 */
class GoatActivity : Activity() {
    private lateinit var backdrop: GoatBackdrop
    private lateinit var row: CoverRow
    private lateinit var host: TextView
    private lateinit var count: TextView
    private lateinit var info: View
    private lateinit var logo: ImageView
    private lateinit var title: TextView
    private lateinit var meta: TextView
    private lateinit var message: TextView

    private var library: GoatLibrary.Library? = null
    private var games: List<GoatLibrary.Game> = emptyList()
    private var refreshing = false

    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val fetcher = Executors.newSingleThreadExecutor()
    private val pictures = object : LruCache<String, Bitmap>(PICTURES_KB) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    /** Bumped on every new selection, so pictures for an old one are dropped when they arrive. */
    private var shown = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Canvas1440Layout.setContentView(this, R.layout.activity_goat)
        backdrop = findViewById(R.id.goat_backdrop)
        row = findViewById(R.id.goat_row)
        host = findViewById(R.id.goat_host)
        count = findViewById(R.id.goat_count)
        info = findViewById(R.id.goat_info)
        logo = findViewById(R.id.goat_logo)
        title = findViewById(R.id.goat_title)
        meta = findViewById(R.id.goat_meta)
        message = findViewById(R.id.goat_message)
        worker.execute {
            val cached = GoatLibrary.cached(applicationContext)
            handler.post {
                // GOAT may have answered first, with the newer library.
                if (isDestroyed || library != null) return@post
                if (cached != null) show(cached) else say(getString(R.string.goat_finding))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Again on coming back from a game: it's now the last played, and GOAT may have changed.
        games.getOrNull(row.selected)?.let(::describe)
        refresh()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        fetcher.shutdownNow()
        super.onDestroy()
    }

    private fun refresh() {
        if (refreshing) return
        refreshing = true
        fetcher.execute {
            val fresh = GoatLibrary.refresh(applicationContext)
            handler.post {
                refreshing = false
                if (isDestroyed) return@post
                when {
                    fresh != null && (fresh != library || order(fresh) != games) -> show(fresh)
                    fresh == null && library == null -> say(getString(R.string.goat_offline))
                }
            }
        }
    }

    private fun order(lib: GoatLibrary.Library) = GoatLibrary.ordered(this, lib)

    private fun say(text: String) {
        message.text = text
        message.visibility = View.VISIBLE
        info.visibility = View.INVISIBLE
        findViewById<View>(R.id.goat_row_label).visibility = View.INVISIBLE
    }

    /** `lib` on the page, staying on the game that was focused if it's still there. */
    private fun show(lib: GoatLibrary.Library) {
        val was = games.getOrNull(row.selected)?.key
        library = lib
        games = order(lib)
        host.text = lib.host
        count.text = resources.getQuantityString(R.plurals.goat_count, games.size, games.size)
        if (games.isEmpty()) return say(getString(R.string.goat_none))
        message.visibility = View.GONE
        info.visibility = View.VISIBLE
        findViewById<View>(R.id.goat_row_label).visibility = View.VISIBLE
        val at = games.indexOfFirst { it.key == was }.coerceAtLeast(0)
        row.show(games.size, at)
        val w = (CoverRow.CARD_W_DP * CoverRow.FOCUS_SCALE * resources.displayMetrics.density).roundToInt()
        val h = (CoverRow.CARD_H_DP * CoverRow.FOCUS_SCALE * resources.displayMetrics.density).roundToInt()
        val list = games
        list.forEachIndexed { i, game ->
            val key = "cover:$w:${game.cover}"
            pictures.get(key)?.let { row.picture(i, it) } ?: worker.execute {
                val card = picture(key) { read(game.cover)?.let { Bitmap.createScaledBitmap(it, w, h, true) } }
                handler.post { if (games === list) row.picture(i, card) }
            }
        }
        describe(games[at])
    }

    private fun describe(game: GoatLibrary.Game) {
        title.text = game.name
        meta.text = listOfNotNull(game.store.ifEmpty { null }, played(game)).joinToString("  ·  ")
        val token = ++shown
        val logoKey = game.logo?.let { "logo:$it" }
        val cached = logoKey?.let { pictures.get(it) }
        if (logoKey == null || cached != null) logo(cached) else {
            logo(null, waiting = true)
            worker.execute {
                val made = picture(logoKey) { read(game.logo) }
                handler.post { if (token == shown) logo(made) }
            }
        }
        val heroKey = game.hero?.let { "hero:$it" }
        val coverKey = "full:${game.cover}"
        val hero = heroKey?.let { pictures.get(it) }
        val cover = pictures.get(coverKey)
        if ((game.hero == null || hero != null) && (game.hero != null || cover != null)) return backdrop.show(hero, cover)
        worker.execute {
            val h = heroKey?.let { k -> picture(k) { read(game.hero) } }
            val c = if (h == null) picture(coverKey) { read(game.cover) } else null
            handler.post { if (token == shown) backdrop.show(h, c) }
        }
    }

    /** The logo, or the name written out where there's none; neither while the logo is on its way. */
    private fun logo(bitmap: Bitmap?, waiting: Boolean = false) {
        logo.setImageBitmap(bitmap)
        logo.visibility = if (bitmap != null) View.VISIBLE else View.INVISIBLE
        title.visibility = if (bitmap == null && !waiting) View.VISIBLE else View.INVISIBLE
    }

    /** "Played today", "Played 3 days ago" and so on; null if it never was. */
    private fun played(game: GoatLibrary.Game): String? {
        val at = GoatLibrary.lastPlayed(this, game) * 1000
        if (at <= 0) return null
        val days = TimeUnit.MILLISECONDS.toDays(midnight(System.currentTimeMillis()) - midnight(at)).toInt()
        return when {
            days <= 0 -> getString(R.string.goat_played_today)
            days == 1 -> getString(R.string.goat_played_yesterday)
            days < 30 -> resources.getQuantityString(R.plurals.goat_played_days, days, days)
            else -> getString(R.string.goat_played_on, DateFormat.format(DateFormat.getBestDateTimePattern(resources.configuration.locales[0], "MMMyyyy"), at))
        }
    }

    private fun midnight(ms: Long) = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun read(name: String?): Bitmap? = name?.let { GoatLibrary.art(this, it) }?.takeIf(File::isFile)?.let {
        runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull()
    }

    /** The picture kept as `key`, made by `make` the first time. On the worker. */
    private fun picture(key: String, make: () -> Bitmap?): Bitmap? {
        pictures.get(key)?.let { return it }
        val made = make() ?: return null
        pictures.put(key, made)
        return made
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val lib = library
        if (lib == null || games.isEmpty()) {
            // Nothing to show: OK opens Moonlight instead, on its list of computers.
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                if (event.repeatCount == 0) openMoonlight()
                return true
            }
            return super.onKeyDown(keyCode, event)
        }
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (row.move(if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1)) {
                    click(keyCode, event.repeatCount > 0)
                    describe(games[row.selected])
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_MEDIA_PLAY -> {
                if (event.repeatCount == 0 && !GoatLibrary.play(this, lib, games[row.selected])) {
                    Toast.makeText(this, R.string.moonlight_missing, Toast.LENGTH_LONG).show()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun openMoonlight() {
        val launcher = AppLauncher(packageManager, AppLauncher.isFireTv(this))
        if (launcher.moonlightComputer(this)) return
        val intent = launcher.moonlight()
        if (intent == null || !launcher.start(this, intent)) Toast.makeText(this, R.string.moonlight_missing, Toast.LENGTH_LONG).show()
    }

    /** The TV's click for a move, as everywhere else (the row moves its own selection, so Android doesn't). */
    private fun click(keyCode: Int, repeating: Boolean) {
        val direction = if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) View.FOCUS_LEFT else View.FOCUS_RIGHT
        val sound = if (Build.VERSION.SDK_INT >= 33) SoundEffectConstants.getConstantForFocusDirection(direction, repeating)
            else SoundEffectConstants.getContantForFocusDirection(direction)
        window.decorView.playSoundEffect(sound)
    }

    private companion object {
        /** Pictures kept in memory: every cover, and the heroes and logos of the last few games. */
        const val PICTURES_KB = 64 * 1024
    }
}
