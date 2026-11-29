package com.mangoscreencast.tv.ui.home

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.Settings
import com.mangoscreencast.tv.shell.AppRemover
import com.mangoscreencast.tv.shell.Pairing
import com.mangoscreencast.tv.shell.TvShell
import com.mangoscreencast.tv.ui.AppOptionsActivity
import com.mangoscreencast.tv.ui.HomeTiles

/**
 * Remove Apps (HomeScreenPage): each tile picked is deleted as Delete App (AppOptionsActivity) deletes one,
 * once Remove has been confirmed for them all. A tile with no app on the TV comes off Home. An app: once Mango
 * has paired with the TV, through the TV's shell, its tile off Home at once (and back if the TV won't); before,
 * an app the TV can uninstall goes through the TV's uninstaller, which asks for each, one after another, and
 * its tile goes once it has; one the TV came with has Mango pair first.
 */
internal object HomeDeletion {
    sealed interface Step {
        val key: String

        data class OffHome(override val key: String) : Step
        data class Uninstaller(override val key: String, val packageName: String) : Step
        data class Shell(override val key: String, val packageName: String) : Step
        data class PairFirst(override val key: String, val packageName: String) : Step
    }

    /** How each of `keys` is deleted. */
    fun steps(context: Context, keys: List<String>, paired: Boolean = TvShell.paired(context)): List<Step> =
        keys.map { key ->
            val app = HomeTiles.packagesOf(key).firstNotNullOfOrNull { installed(context, it) }
            when {
                app == null -> Step.OffHome(key)
                paired -> Step.Shell(key, app.packageName)
                (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 -> Step.Uninstaller(key, app.packageName)
                else -> Step.PairFirst(key, app.packageName)
            }
        }

    private fun installed(context: Context, packageName: String): ApplicationInfo? = try {
        context.packageManager.getApplicationInfo(packageName, 0)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** Deletes them, from `activity` (the gear's panel). */
    fun run(activity: Activity, steps: List<Step>) {
        val context = activity.applicationContext
        val settings = Settings(context)
        val order = settings.homeOrder
        val shell = mutableListOf<Step>()
        for (step in steps) {
            when (step) {
                is Step.OffHome -> offHome(context, step.key)
                is Step.Uninstaller -> {
                    settings.homeDeleting = settings.homeDeleting + (step.key to step.packageName)
                    activity.startActivity(
                        Intent(Intent.ACTION_DELETE, Uri.fromParts("package", step.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                is Step.Shell, is Step.PairFirst -> shell += step
            }
        }
        if (shell.isEmpty()) return
        val delete = {
            for (step in shell) {
                val packageName = (step as? Step.Shell)?.packageName ?: (step as Step.PairFirst).packageName
                val name = HomeTiles.name(context, step.key) ?: packageName
                offHome(context, step.key)
                AppRemover.delete(context, packageName) { AppOptionsActivity.deleted(context, step.key, name, it, order) }
            }
        }
        if (TvShell.paired(context)) {
            delete()
        } else if (!Pairing.start(context, delete)) {
            Toast.makeText(context, context.getString(R.string.options_delete_no_pairing), Toast.LENGTH_LONG).show()
        }
    }

    /** Tile `key` off Home, as Delete App takes one off: through Home while it's there, else in its settings. */
    private fun offHome(context: Context, key: String) {
        val home = AppOptionsActivity.deleteHome
        if (home != null) {
            home(key)
            return
        }
        val settings = Settings(context)
        settings.homeDeleted = settings.homeDeleted + (key to System.currentTimeMillis())
        settings.homeOrder = settings.homeOrder - key
    }
}
