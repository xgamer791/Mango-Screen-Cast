package com.mangoscreencast.tv.ui

import android.app.Application
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The TV's own screens that Settings has rows for (TvSettings): in the TV's order, each opened in one of
 * the TV's own apps by name, so none can come back to Mango's Settings, which answers the plain actions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TvSettingsTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun name(id: Int) = context.getString(id)
    private fun screen(title: String) = TvSettings.screens.single { name(it.title) == title }.open(context)

    @Test
    fun theFirstPageIsInTheTvsOwnOrder() {
        val names = TvSettings.top.map { if (it is TvSettings.Group) name(it.title) else name((it as TvSettings.Screen).title) }
        assertEquals(
            listOf(
                "Inputs", "Picture", "Sound", "Network & Internet", "Accounts & Profiles", "Privacy", "Apps", "System",
                "Accessibility", "Remotes & Accessories", "Help & Feedback",
            ),
            names,
        )
    }

    @Test
    fun systemHasAPageOfItsOwnThatEndsWithTheTvsWholeSystemPage() {
        val groups = TvSettings.top.filterIsInstance<TvSettings.Group>()
        assertEquals(listOf("System"), groups.map { name(it.title) })
        assertEquals(
            listOf("About", "Date & Time", "Language", "Keyboard", "Storage", "Developer Options", "Restart", "More System Settings"),
            groups[0].screens.map { name(it.title) },
        )
        // The ones Settings has a page of its own for, on the glass; Language and the rest open the TV's.
        assertEquals(
            listOf("about", "date_time", null, "keyboard", "storage", "developer", "restart", null),
            groups[0].screens.map { it.page },
        )
        val more = screen("More System Settings")
        assertEquals("com.android.settings.TWO_PANEL_SETTINGS", more.action)
        assertEquals("com.android.tv.settings.device.DevicePrefFragment", more.getStringExtra("FRAGMENT_NAME"))
    }

    @Test
    fun privacyOpensTheTvsWholePrivacyPage() {
        val privacy = screen("Privacy")
        assertEquals("com.android.settings.TWO_PANEL_SETTINGS", privacy.action)
        assertEquals("com.android.tv.settings", privacy.`package`)
        assertEquals("com.android.tv.settings.privacy.PrivacyFragment", privacy.getStringExtra("FRAGMENT_NAME"))
    }

    @Test
    fun everyScreenOpensInOneOfTheTvsOwnAppsByName() {
        val theirs = setOf("com.android.tv.settings", "com.vt.customsettings", "com.vt.tv.input")
        assertEquals(18, TvSettings.screens.size)
        for (screen in TvSettings.screens) {
            val intent = screen.open(context)
            val app = intent.`package` ?: intent.component?.packageName
            assertTrue("${name(screen.title)} opens in $app", app in theirs)
            assertTrue("${name(screen.title)} says what it's for", name(screen.about).isNotBlank())
        }
    }

    @Test
    fun theAccountsRowShowsTheAccountsRatherThanAddingOne() {
        val accounts = screen("Accounts & Profiles")
        assertEquals(Settings.ACTION_SYNC_SETTINGS, accounts.action)
        assertEquals("com.android.tv.settings", accounts.`package`)
    }
}
