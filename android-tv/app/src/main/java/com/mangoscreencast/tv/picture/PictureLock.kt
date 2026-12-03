package com.mangoscreencast.tv.picture

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.mangoscreencast.tv.Settings
import com.mangoscreencast.tv.shell.Pairing
import com.mangoscreencast.tv.shell.TvShell
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Picture Lock: every picture setting stays as Chris left it. PictureHelper is left running in the TV's shell
 * ("watch"), holding the settings as they were last left; it reads them every few seconds and puts back any that
 * something else moved, saying so (Mango's log, tag MangoPicture, says what moved and back from what).
 *
 * While one of the TV's picture menus is up (Hisense's Display & Picture or quick menu, or Mango's own Picture
 * Presets page) the lock lets go ([menu]): those changes are Chris's. As the menu goes, what's there then is what's
 * held. A preset chosen or saved is held as soon as it's set ([held]).
 *
 * The first time it runs, it turns off what makes this TV change its own picture (Low Blue Light on Auto, Auto
 * White Balance, the light sensor, Energy Saving, AI picture, Filmmaker detection, dynamic backlight and contrast:
 * [AUTO_OFF]); Chris may turn any back on in Display & Picture, and then that's held.
 *
 * It runs while the gear's service does (GearKeyService), over Mango's line to the shell, once Mango has paired
 * with the TV for that line. The TV ends the line in standby; the lock starts again with the next window that
 * comes up after that.
 */
internal object PictureLock {
    private const val TAG = "MangoPicture"
    private const val PREFS = "picture_lock"
    private const val KEY_HELD = "held"
    private const val KEY_AUTO_OFF = "auto_off"

    /** How long after a start that didn't come to anything the next is tried. */
    private const val AGAIN_MS = 60_000L

    /** What's turned off the first time (PictureHelper's names). */
    private val AUTO_OFF = JSONObject()
        .put("LowBlueLight", 0).put("AutoWhiteBalance", 0).put("LightSensorEnable", 0).put("EnergySavingEnable", 0)
        .put("AIPQDetectSwitch", 0).put("FilmmakerDetectionEnable", 0).put("AutoColorTempEnable", 0)
        .put("DynamicBacklight", 0).put("ActiveContrast", 0)

    private val worker = Executors.newSingleThreadExecutor()

    @Volatile private var session: TvShell.Session? = null
    @Volatile private var starting = false
    @Volatile private var paused = false
    private var tried = 0L

    /** Starts the lock if it's wanted and isn't running (GearKeyService, as windows come and go). */
    fun keep(context: Context) {
        val app = context.applicationContext
        if (!Settings(app).pictureLock || !PictureShell.available() || !TvShell.paired(app)) return
        if (session?.open == true || starting) return
        val now = SystemClock.uptimeMillis()
        if (tried != 0L && now - tried < AGAIN_MS) return
        tried = now
        starting = true
        worker.execute {
            try {
                start(app)
            } finally {
                starting = false
            }
        }
    }

    /**
     * Picture Lock was turned on or off in Mango's settings. Turned on before Mango has paired with the TV for its
     * line to the shell, it pairs first (Pairing walks the TV's Wireless debugging itself, once).
     */
    fun changed(context: Context) {
        val app = context.applicationContext
        if (!Settings(app).pictureLock) return stop()
        tried = 0L
        if (TvShell.paired(app) || !PictureShell.available()) return keep(app)
        Pairing.start(app, {
            tried = 0L
            keep(app)
        })
    }

    /**
     * Whether one of the TV's picture menus is up (GearKeyService): while one is, the lock lets go, and when it goes
     * what's there is held.
     */
    fun menu(context: Context, up: Boolean) {
        if (up == paused) return keep(context)
        paused = up
        session?.send(if (up) "pause" else "adopt")
        keep(context)
    }

    /** `values` (a reading's) are what's held from now: a preset was chosen or saved. */
    fun held(context: Context, values: JSONObject) {
        prefs(context).edit().putString(KEY_HELD, values.toString()).apply()
        session?.send("hold " + encode(values))
    }

    fun stop() {
        session?.let {
            it.send("quit")
            it.close()
        }
        session = null
    }

    private fun start(context: Context) {
        val prefs = prefs(context)
        if (!prefs.getBoolean(KEY_AUTO_OFF, false)) {
            when (val result = PictureShell.now(context, "write " + encode(AUTO_OFF))) {
                is PictureShell.Result.Done -> {
                    Log.i(TAG, "the TV's own picture changes turned off; still on: ${result.reading.optJSONArray("failed")}")
                    prefs.edit().putBoolean(KEY_AUTO_OFF, true).putString(KEY_HELD, result.values.toString()).apply()
                }
                else -> {
                    Log.w(TAG, "couldn't turn off the TV's own picture changes: $result")
                    return
                }
            }
        }
        // While a picture menu is up there's nothing to hold yet: what's there as it goes is.
        val held = if (paused) "{}" else prefs.getString(KEY_HELD, null) ?: "{}"
        val command = PictureShell.command(context, "watch " + encode(JSONObject(held)))
        when (val started = TvShell.session(context, command, { line -> heard(context, line) }) { ended() }) {
            is TvShell.Started.Running -> {
                session = started.session
                if (paused) started.session.send("pause")
                Log.i(TAG, "Picture Lock is holding the picture")
            }
            is TvShell.Started.Not -> Log.w(TAG, "Picture Lock couldn't start: ${started.answer}")
        }
    }

    private fun ended() {
        session = null
        Log.i(TAG, "Picture Lock's line to the TV ended")
    }

    /** A line from the helper: what's held now (kept, so it outlasts the line), or what moved and was put back. */
    private fun heard(context: Context, line: String) {
        val json = try {
            JSONObject(line.trim().takeIf { it.startsWith("{") } ?: return)
        } catch (_: JSONException) {
            return
        }
        json.optJSONObject("held")?.let { prefs(context).edit().putString(KEY_HELD, it.toString()).apply() }
        if (json.has("moved")) Log.i(TAG, "put back: ${json.opt("moved")} (signal ${json.opt("signal")}, still off: ${json.opt("failed")})")
        if (json.has("error")) Log.w(TAG, "Picture Lock: ${json.opt("error")}")
    }

    private fun encode(json: JSONObject) = Base64.encodeToString(json.toString().toByteArray(), Base64.NO_WRAP)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
