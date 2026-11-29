package com.mangoscreencast.tv.shell

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.annotation.WorkerThread
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbAuthenticationFailedException
import io.github.muntashirakon.adb.AdbPairingRequiredException
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/**
 * Mango's line to the TV's own shell, for what only the shell may do: delete an app the TV came with
 * (Android TV's uninstaller offers to, then says it couldn't) and put one back (RemovalCommands). It's
 * adb, as a computer uses it, from the TV to itself: Wireless debugging's port, found over mDNS as adb's
 * own tools find it, and Mango's key (MangoKey), which the TV has paired with once (Pairing).
 *
 * Mango turns Wireless debugging on when it's off (the TV turns it off in standby), and Developer options
 * and adb with it, through the secure settings it was granted once over adb.
 */
object TvShell {
    private const val TAG = "MangoShell"
    private const val PREFS = "tv_shell"
    private const val KEY_PAIRED = "paired"
    private const val NAME = "Mango Screen Cast"
    private const val FIND_MS = 15_000L
    private const val ANSWER_S = 60L
    private val TURNED_ON = listOf("development_settings_enabled", "adb_enabled", "adb_wifi_enabled")

    /** What the shell said to each command, or why it couldn't be asked. */
    sealed interface Answer {
        data class Said(val outputs: List<String>) : Answer
        /** The TV doesn't know Mango's key: it has to pair (Pairing). */
        data object NotPaired : Answer
        data class Unreachable(val why: String) : Answer
    }

    /** Whether the TV has paired with Mango's key, as far as Mango knows. */
    fun paired(context: Context) = prefs(context).getBoolean(KEY_PAIRED, false)

    private fun setPaired(context: Context, paired: Boolean) {
        if (paired(context) != paired) prefs(context).edit().putBoolean(KEY_PAIRED, paired).apply()
    }

    /** Wireless debugging on (with Developer options and adb), where Mango may turn it on; whether it is. */
    fun turnOn(context: Context): Boolean {
        val settings = context.contentResolver
        return try {
            for (name in TURNED_ON) if (Settings.Global.getInt(settings, name, 0) != 1) Settings.Global.putInt(settings, name, 1)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "can't turn Wireless debugging on: ${e.message}")
            Settings.Global.getInt(settings, "adb_wifi_enabled", 0) == 1
        }
    }

    /** `commands` run one after another in the TV's shell, on one connection. */
    @WorkerThread
    fun run(context: Context, commands: List<String>): Answer {
        val app = context.applicationContext
        turnOn(app)
        val adb = try {
            Adb(app)
        } catch (e: Exception) {
            return Answer.Unreachable("no key: ${e.message}")
        }
        try {
            try {
                if (!adb.connectTls(app, FIND_MS) && !adb.isConnected) return Answer.Unreachable("adb didn't answer")
            } catch (e: Exception) {
                if (e is AdbPairingRequiredException || e is AdbAuthenticationFailedException || e is SSLException ||
                    e.cause is SSLException) {
                    setPaired(app, false)
                    return Answer.NotPaired
                }
                return Answer.Unreachable(e.message ?: e.javaClass.simpleName)
            }
            setPaired(app, true)
            val outputs = commands.map { command ->
                adb.openStream("shell:$command").use { stream ->
                    stream.openInputStream().use { input -> String(input.readBytes()).trim() }
                }.also { Log.i(TAG, "$command: $it") }
            }
            return Answer.Said(outputs)
        } catch (e: Exception) {
            return Answer.Unreachable(e.message ?: e.javaClass.simpleName)
        } finally {
            try {
                adb.close()
            } catch (_: Exception) {
            }
        }
    }

    /** Pairs Mango's key with the TV: `port` and `code` as Wireless debugging's Pair device with pairing code shows them. */
    @WorkerThread
    fun pair(context: Context, port: Int, code: String): Boolean {
        val app = context.applicationContext
        return try {
            Adb(app).use { it.pair("127.0.0.1", port, code) }.also { if (it) setPaired(app, true) }
        } catch (e: Exception) {
            Log.w(TAG, "pairing failed: ${e.message}")
            false
        }
    }

    /** The user Mango runs as, for `--user`. */
    val user: Int get() = android.os.Process.myUid() / 100_000

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private class Adb(context: Context) : AbsAdbConnectionManager() {
        private val key = MangoKey.load(context)

        init {
            setApi(Build.VERSION.SDK_INT)
            setTimeout(ANSWER_S, TimeUnit.SECONDS)
            setThrowOnUnauthorised(true)
        }

        override fun getPrivateKey(): PrivateKey = key.privateKey
        override fun getCertificate(): Certificate = key.certificate
        override fun getDeviceName() = NAME
    }
}
