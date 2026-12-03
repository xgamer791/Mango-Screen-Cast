package com.mangoscreencast.tv.picture

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.mangoscreencast.tv.shell.Pairing
import com.mangoscreencast.tv.shell.TvShell
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * The TV's picture settings, read and set through PictureHelper, which Mango runs in the TV's shell over its
 * line to it (TvShell): Hisense keeps them in a service only the TV's own apps and its shell may call. The
 * first time, Mango pairs with the TV for that line (Pairing), as Delete App does.
 */
internal object PictureShell {
    private const val TAG = "MangoPicture"

    /** Hisense's client library: the TV has the picture service to call when it has this. */
    const val LIBRARY = "/system/framework/com.hsp.rod.jar"

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    sealed interface Result {
        /** What the helper said: the picture as it is ("values", and "signal"), and after a write what didn't take ("failed"). */
        data class Done(val reading: JSONObject) : Result {
            val values: JSONObject get() = reading.optJSONObject("values") ?: JSONObject()
            val failed: Int get() = reading.optJSONArray("failed")?.length() ?: 0
        }
        data object NotPaired : Result
        data class Failed(val why: String) : Result
    }

    /** Whether this TV keeps its picture settings where PictureHelper can reach them (Hisense's). */
    fun available(): Boolean = File(LIBRARY).exists()

    /** The shell command that runs PictureHelper with `args`. */
    fun command(context: Context, args: String): String =
        "BOOTCLASSPATH=\$BOOTCLASSPATH:$LIBRARY CLASSPATH=${context.applicationInfo.sourceDir} " +
            "app_process /system/bin ${PictureHelper::class.java.name} $args"

    /** Every picture setting as it is now, to `then` on the main thread. */
    fun read(context: Context, then: (Result) -> Unit) = run(context, "read", then)

    /** Sets the picture to `values` (a reading's "values"), to `then` on the main thread. */
    fun write(context: Context, values: JSONObject, then: (Result) -> Unit) =
        run(context, "write " + Base64.encodeToString(values.toString().toByteArray(), Base64.NO_WRAP), then)

    private fun run(context: Context, args: String, then: (Result) -> Unit) {
        val app = context.applicationContext
        if (!available()) return then(Result.Failed("this TV keeps its picture settings where Mango can't reach them"))
        val go = { worker.execute { answer(app, args).let { main.post { then(it) } } } }
        if (TvShell.paired(app)) {
            go()
        } else if (!Pairing.start(app, { go() }, { main.post { then(Result.NotPaired) } })) {
            then(Result.NotPaired)
        }
    }

    /** PictureHelper run with `args` now, on this thread (a worker): what it said. */
    fun now(context: Context, args: String): Result =
        if (!available()) Result.Failed("this TV keeps its picture settings where Mango can't reach them") else answer(context.applicationContext, args)

    private fun answer(context: Context, args: String): Result {
        val said = when (val answer = TvShell.run(context, listOf(command(context, args)))) {
            TvShell.Answer.NotPaired -> return Result.NotPaired
            is TvShell.Answer.Unreachable -> return Result.Failed(answer.why)
            is TvShell.Answer.Said -> answer.outputs.firstOrNull().orEmpty()
        }
        // The helper's answer is its last line of JSON; anything before it is the runtime talking.
        val line = said.lines().lastOrNull { it.trim().startsWith("{") }
            ?: return Result.Failed(said.lines().lastOrNull { it.isNotBlank() }?.take(200) ?: "no answer")
        return try {
            val json = JSONObject(line)
            if (json.has("error")) Result.Failed(json.getString("error")) else Result.Done(json)
        } catch (e: JSONException) {
            Log.w(TAG, "couldn't read the helper's answer: $line")
            Result.Failed(e.message ?: "unreadable answer")
        }
    }
}
