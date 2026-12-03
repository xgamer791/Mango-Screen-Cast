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
            val outputs = commands.map { command -> said(adb, command).also { Log.i(TAG, "${command.take(160)}: ${it.take(300)}") } }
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

    /**
     * A command left running in the TV's shell, on a connection of its own: what it says comes a line at a time to
     * the `heard` given to [session], on a thread of its own, and [send] writes a line to it. It ends when the
     * command does, the TV goes to standby, or [close] is called; `ended` hears that, once.
     */
    class Session internal constructor(private val adb: AutoCloseable, private val stream: io.github.muntashirakon.adb.AdbStream) : java.io.Closeable {
        private val out = stream.openOutputStream()

        /** Lines go out on a thread of their own: [send] is called on the main thread, which mustn't touch the network. */
        private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()

        val open: Boolean get() = !stream.isClosed

        fun send(line: String) {
            try {
                writer.execute {
                    try {
                        out.write((line + "\n").toByteArray())
                        out.flush()
                    } catch (e: Exception) {
                        Log.w(TAG, "couldn't send to the shell: $e")
                    }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                Log.w(TAG, "the shell's line is closed: '$line' not sent")
            }
        }

        override fun close() {
            // After any line still going out, and off the main thread too.
            val shut = Runnable {
                try {
                    stream.close()
                } catch (_: Exception) {
                }
                try {
                    adb.close()
                } catch (_: Exception) {
                }
            }
            try {
                writer.execute(shut)
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                Thread(shut).start()
            }
            writer.shutdown()
        }
    }

    /** What starting a [Session] came to: it's running, or why not. */
    sealed interface Started {
        data class Running(val session: Session) : Started
        data class Not(val answer: Answer) : Started
    }

    /** `command` started in the TV's shell and left running (a [Session]). */
    @WorkerThread
    fun session(context: Context, command: String, heard: (String) -> Unit, ended: () -> Unit): Started {
        val app = context.applicationContext
        turnOn(app)
        val adb = try {
            Adb(app)
        } catch (e: Exception) {
            return Started.Not(Answer.Unreachable("no key: ${e.message}"))
        }
        try {
            try {
                if (!adb.connectTls(app, FIND_MS) && !adb.isConnected) {
                    adb.close()
                    return Started.Not(Answer.Unreachable("adb didn't answer"))
                }
            } catch (e: Exception) {
                adb.close()
                if (e is AdbPairingRequiredException || e is AdbAuthenticationFailedException || e is SSLException ||
                    e.cause is SSLException) {
                    setPaired(app, false)
                    return Started.Not(Answer.NotPaired)
                }
                return Started.Not(Answer.Unreachable(e.message ?: e.javaClass.simpleName))
            }
            setPaired(app, true)
            val stream = adb.openStream("shell:$command")
            val session = Session(adb, stream)
            Thread({
                try {
                    stream.openInputStream().bufferedReader().use { input ->
                        while (true) heard(input.readLine() ?: break)
                    }
                } catch (e: Exception) {
                    Log.i(TAG, "the shell's command ended: ${e.message}")
                } finally {
                    session.close()
                    ended()
                }
            }, "MangoShellSession").apply { isDaemon = true }.start()
            return Started.Running(session)
        } catch (e: Exception) {
            try {
                adb.close()
            } catch (_: Exception) {
            }
            return Started.Not(Answer.Unreachable(e.message ?: e.javaClass.simpleName))
        }
    }

    /**
     * What `command` says. The adb library drops what's still waiting to be read when the TV closes the stream, and a
     * command that says its last line and ends at once has it closed with that line on its way: so the command says
     * [END] after, and waits a moment before it ends, and Mango reads up to [END] and closes the stream itself.
     */
    private fun said(adb: Adb, command: String): String {
        adb.openStream("shell:{ $command; } 2>&1; echo; echo $END; sleep $LINGER_S").use { stream ->
            stream.openInputStream().use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = try {
                        input.read(buffer)
                    } catch (e: java.io.IOException) {
                        // The stream closed: what came before it is all there is.
                        Log.w(TAG, "the shell closed early: ${e.message}")
                        -1
                    }
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    val text = out.toString(Charsets.UTF_8.name())
                    val end = text.indexOf(END)
                    if (end >= 0) return text.substring(0, end).trim()
                }
                return out.toString(Charsets.UTF_8.name()).trim()
            }
        }
    }

    /** What a command says after it's done (see [said]), and how long it waits after that for Mango to read it all. */
    private const val END = "__MANGO_SHELL_END__"
    private const val LINGER_S = 5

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
