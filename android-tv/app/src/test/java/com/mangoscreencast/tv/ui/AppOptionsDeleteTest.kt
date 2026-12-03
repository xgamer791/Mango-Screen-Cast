package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.widget.LinearLayout
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.Settings
import com.mangoscreencast.tv.shell.AppRemover
import com.mangoscreencast.tv.shell.Pairing
import com.mangoscreencast.tv.shell.TvShell
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.Executor

/**
 * Delete App, on every tile's options as on tvOS's: Mango asks as tvOS does (Cancel with the focus); an app is then
 * deleted from the TV through its shell, one the TV came with too (pairing with the TV first, once), and News and
 * Mango's own pages come off Home. Before Mango has paired, an app the TV can uninstall goes through the TV's
 * uninstaller (which asks). While the Streaming Store, where they're put back, is itself deleted, every tile's
 * options can put them all back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class AppOptionsDeleteTest {
    private val deleted = mutableListOf<String>()
    private var putBack = 0
    private val app get() = RuntimeEnvironment.getApplication()
    private val home by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }

    /** What the TV's shell was asked, and what it says. */
    private val asked = mutableListOf<String>()
    private var says = "Success"

    @After
    fun noHome() {
        AppOptionsActivity.deleteHome = null
        AppOptionsActivity.putBackHome = null
        Pairing.stop()
        AppRemover.shell = TvShell::run
    }

    /** The TV has paired with Mango, and its shell answers at once. */
    private fun paired() {
        app.getSharedPreferences("tv_shell", 0).edit().putBoolean("paired", true).commit()
        AppRemover.worker = Executor { it.run() }
        AppRemover.main = Executor { it.run() }
        AppRemover.shell = { _, commands -> asked += commands; TvShell.Answer.Said(commands.map { says }) }
    }

    private fun sheet(open: (Activity) -> Unit): AppOptionsActivity {
        AppOptionsActivity.deleteHome = { deleted += it }
        AppOptionsActivity.putBackHome = { putBack++ }
        open(home)
        val intent: Intent = shadowOf(home).nextStartedActivity
        val options = Robolectric.buildActivity(AppOptionsActivity::class.java, intent).setup().get()
        frames(400)
        return options
    }

    private fun rows(options: AppOptionsActivity) = options.findViewById<LinearLayout>(R.id.options_rows)

    private fun rowNames(options: AppOptionsActivity) = rows(options).let { rows ->
        (0 until rows.childCount).map { rows.getChildAt(it).contentDescription.toString().substringBefore(".") }
    }

    private fun choose(options: AppOptionsActivity, name: String) {
        val rows = rows(options)
        (0 until rows.childCount).map(rows::getChildAt).first { it.contentDescription.toString().startsWith(name) }.performClick()
        frames(50)
    }

    private fun install(packageName: String, label: String, flags: Int) {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            this.packageName = packageName
            versionName = "1.0"
            applicationInfo = ApplicationInfo().apply {
                this.packageName = packageName
                this.flags = flags
                nonLocalizedLabel = label
            }
        })
    }

    @Test
    fun sportsAsksFirstWithCancelFocusedThenComesOffHome() {
        val options = sheet { AppOptionsActivity.openTile(it, "Sports", "page:SPORTS") }
        assertEquals(listOf("Edit Home Screen", "Delete App"), rowNames(options))
        choose(options, "Delete App")
        frames(50)
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertEquals("Delete “Sports”?", shadowOf(dialog).title.toString())
        assertEquals(app.getString(R.string.options_delete_tile), shadowOf(dialog).message.toString())
        assertTrue("Cancel has the focus", dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isFocused)
        assertEquals(emptyList<String>(), deleted)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        frames(50)
        assertEquals(listOf("page:SPORTS"), deleted)
    }

    @Test
    fun cancelKeepsIt() {
        val options = sheet { AppOptionsActivity.openTile(it, "Sports", "page:SPORTS") }
        choose(options, "Delete App")
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        frames(50)
        assertEquals(emptyList<String>(), deleted)
    }

    @Test
    fun anAppBuiltIntoTheTvPairsWithTheTvFirstAndGoesOnceDeleted() {
        install("com.example.builtin", "Built In", ApplicationInfo.FLAG_SYSTEM)
        val options = sheet { AppOptionsActivity.open(it, "com.example.builtin", "pkg:com.example.builtin") }
        assertEquals(listOf("Edit Home Screen", "Open", "App info", "Delete App"), rowNames(options))
        choose(options, "Delete App")
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertEquals("Delete “Built In”?", shadowOf(dialog).title.toString())
        assertEquals(listOf(R.string.options_delete_app, R.string.options_delete_built_in, R.string.options_delete_pair).joinToString(" ", transform = app::getString),
            shadowOf(dialog).message.toString())
        assertTrue("Cancel has the focus", dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isFocused)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        frames(50)
        // Pairing opens Wireless debugging's own page, through the settings app's door to any page.
        val opened = shadowOf(app).nextStartedActivity
        assertEquals("com.android.settings.TWO_PANEL_SETTINGS", opened.action)
        assertEquals("com.android.tv.settings.system.development.WirelessDebuggingFragment", opened.getStringExtra("FRAGMENT_NAME"))
        assertTrue("pairing", Pairing.underWay)
        assertEquals("the tile stays until the app's deleted", emptyList<String>(), deleted)
    }

    @Test
    fun pairedAnAppBuiltIntoTheTvIsDeletedWithItsUpdatesAndItsTileGoes() {
        paired()
        install("com.example.builtin", "Built In", ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)
        val options = sheet { AppOptionsActivity.open(it, "com.example.builtin", "pkg:com.example.builtin") }
        choose(options, "Delete App")
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertEquals(listOf(R.string.options_delete_app, R.string.options_delete_built_in).joinToString(" ", transform = app::getString),
            shadowOf(dialog).message.toString())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        frames(50)
        assertEquals(listOf("pm uninstall-system-updates com.example.builtin", "pm uninstall --user 0 com.example.builtin"), asked)
        assertEquals(listOf("pkg:com.example.builtin"), deleted)
        assertTrue("pkg:com.example.builtin" in Settings(app).homeDeleted)
        assertFalse(Pairing.underWay)
    }

    @Test
    fun pairedAnAppTheTvCanUninstallIsDeletedAfterMangosQuestion() {
        paired()
        install("com.example.mine", "Mine", 0)
        val options = sheet { AppOptionsActivity.open(it, "com.example.mine", "pkg:com.example.mine") }
        choose(options, "Delete App")
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertEquals(app.getString(R.string.options_delete_app), shadowOf(dialog).message.toString())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        frames(50)
        assertEquals(listOf("pm uninstall com.example.mine"), asked)
        assertNull("no second question from the TV's uninstaller", shadowOf(options).nextStartedActivity)
        assertEquals(listOf("pkg:com.example.mine"), deleted)
    }

    @Test
    fun anAppTheTvWontDeleteComesBackWhereItWasAndMangoSaysWhy() {
        paired()
        says = "Failure [DELETE_FAILED_INTERNAL_ERROR]"
        Settings(app).homeOrder = listOf("app:YouTube", "pkg:com.example.builtin", "page:SPORTS")
        install("com.example.builtin", "Built In", ApplicationInfo.FLAG_SYSTEM)
        val options = sheet { AppOptionsActivity.open(it, "com.example.builtin", "pkg:com.example.builtin") }
        choose(options, "Delete App")
        // Home takes it off as it's asked to (as HomeActivity's delete does).
        AppOptionsActivity.deleteHome = { key ->
            deleted += key
            Settings(app).apply {
                homeDeleted = homeDeleted + (key to 1L)
                homeOrder = homeOrder - key
            }
        }
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        frames(50)
        assertEquals(emptyMap<String, Long>(), Settings(app).homeDeleted)
        assertEquals(listOf("app:YouTube", "pkg:com.example.builtin", "page:SPORTS"), Settings(app).homeOrder)
        assertTrue("Home drawn again", putBack > 0)
        assertEquals("Couldn’t delete Built In: DELETE_FAILED_INTERNAL_ERROR", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun anUpdatedBuiltInAppHasUninstallUpdatesToo() {
        install("com.example.updated", "Updated", ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)
        val options = sheet { AppOptionsActivity.open(it, "com.example.updated", "pkg:com.example.updated") }
        assertEquals(listOf("Edit Home Screen", "Open", "App info", "Uninstall updates", "Delete App"), rowNames(options))
    }

    @Test
    fun anAppTheTvCanUninstallGoesThroughItsUninstaller() {
        install("com.example.mine", "Mine", 0)
        val options = sheet { AppOptionsActivity.open(it, "com.example.mine", "pkg:com.example.mine") }
        choose(options, "Delete App")
        val started = shadowOf(options).nextStartedActivity
        assertEquals(Intent.ACTION_DELETE, started.action)
        assertEquals("package:com.example.mine", started.dataString)
        assertEquals(mapOf("pkg:com.example.mine" to "com.example.mine"), Settings(app).homeDeleting)
        assertNull("the TV's uninstaller asks, not Mango", ShadowAlertDialog.getLatestAlertDialog())
        assertEquals(emptyList<String>(), deleted)
    }

    @Test
    fun withTheStreamingStoreDeletedEveryTileCanPutThemBack() {
        Settings(app).homeDeleted = mapOf("page:STORE" to 1L, "page:SPORTS" to 2L)
        val options = sheet { AppOptionsActivity.openTile(it, "News", "shortcut:NEWS") }
        assertEquals(listOf("Edit Home Screen", "Put Back Deleted Apps", "Delete App"), rowNames(options))
        choose(options, "Put Back Deleted Apps")
        assertEquals(emptyMap<String, Long>(), Settings(app).homeDeleted)
        assertEquals(1, putBack)
    }

    @Test
    fun withTheStreamingStoreThereTheyreBroughtBackFromIt() {
        Settings(app).homeDeleted = mapOf("page:SPORTS" to 2L)
        val options = sheet { AppOptionsActivity.openTile(it, "News", "shortcut:NEWS") }
        assertFalse("Put Back Deleted Apps" in rowNames(options))
    }
}
