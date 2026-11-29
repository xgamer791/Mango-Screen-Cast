package com.mangoscreencast.tv.shell

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Deletes an app from the TV, and puts one the TV came with back, through the TV's shell (TvShell), off
 * the main thread; what happened comes back on the main thread.
 */
object AppRemover {
    sealed interface Result {
        data object Done : Result
        /** The TV hasn't paired with Mango (or no longer knows its key). */
        data object NotPaired : Result
        data class Failed(val why: String) : Result
    }

    /** Where the shell is asked; tests run it at once. */
    internal var worker: Executor = Executors.newSingleThreadExecutor()
    internal var main: Executor = Executor { Handler(Looper.getMainLooper()).post(it) }

    /** The shell, as tests stand in for it. */
    internal var shell: (Context, List<String>) -> TvShell.Answer = TvShell::run

    /** Deletes `packageName` from the TV, with everything it keeps (for one it came with: its updates too). */
    fun delete(context: Context, packageName: String, done: (Result) -> Unit) {
        val app = context.applicationContext
        val info = try {
            app.packageManager.getApplicationInfo(packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return main.execute { done(Result.Done) }
        }
        val builtIn = info.flags and ApplicationInfo.FLAG_SYSTEM != 0
        val updated = info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
        val commands = RemovalCommands.delete(packageName, builtIn, updated, TvShell.user)
        worker.execute {
            val result = when (val answer = shell(app, commands)) {
                is TvShell.Answer.Said -> answer.outputs.last().let { said ->
                    if (RemovalCommands.deleted(said) || !installed(app, packageName)) Result.Done else Result.Failed(RemovalCommands.why(said))
                }
                TvShell.Answer.NotPaired -> Result.NotPaired
                is TvShell.Answer.Unreachable -> Result.Failed(answer.why)
            }
            main.execute { done(result) }
        }
    }

    /** Puts back `packageName`, an app the TV came with that's been deleted for this user. */
    fun putBack(context: Context, packageName: String, done: (Result) -> Unit) {
        val app = context.applicationContext
        val command = RemovalCommands.putBack(packageName, TvShell.user)
        worker.execute {
            val result = when (val answer = shell(app, listOf(command))) {
                is TvShell.Answer.Said -> if (RemovalCommands.putBack(answer.outputs.last()) || installed(app, packageName)) Result.Done
                    else Result.Failed(RemovalCommands.why(answer.outputs.last()))
                TvShell.Answer.NotPaired -> Result.NotPaired
                is TvShell.Answer.Unreachable -> Result.Failed(answer.why)
            }
            main.execute { done(result) }
        }
    }

    /**
     * Of `packages`, the one the TV came with that's been deleted for this user, so it can be put back (its copy
     * in the system partition is still there); null if there's none.
     */
    fun deletedBuiltIn(context: Context, packages: List<String>): String? = packages.firstOrNull { name ->
        try {
            val info = context.packageManager.getApplicationInfo(name, PackageManager.MATCH_UNINSTALLED_PACKAGES)
            info.flags and ApplicationInfo.FLAG_SYSTEM != 0 && info.flags and ApplicationInfo.FLAG_INSTALLED == 0
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun installed(context: Context, packageName: String) = try {
        context.packageManager.getApplicationInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}
