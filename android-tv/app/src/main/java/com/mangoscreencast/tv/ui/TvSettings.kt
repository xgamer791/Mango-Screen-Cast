package com.mangoscreencast.tv.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.mangoscreencast.tv.R

/**
 * The TV's own settings screens that Settings (SettingsActivity) has rows for, in the order of the TV's own
 * list (Google TV's, on the Hisense: Channels & Inputs, Display & Sound, Network & Internet, Accounts &
 * Profiles, Privacy, Apps, System, Accessibility, Remotes & accessories, Help & Feedback), and how each is
 * opened. They're the screens that the TV's settings app (com.android.tv.settings) and Hisense's own
 * (com.vt.customsettings, com.vt.tv.input) let another app open, read from their manifests on the TV with
 * the REA skill: exported, and asking no permission Mango can't hold. A whole category with no action of its
 * own (Privacy, System) opens through the settings app's TwoPanelActivity, which shows the page it's named
 * ([page]). What the TV keeps to itself (Screen, Audio output) is in its own settings home, which Settings
 * ends with, and a TV without one of these screens opens that instead.
 *
 * Those screens are the TV's own app, drawn its own way: nothing of Mango's glass can be put behind them
 * (their windows are opaque, and re-colouring another app takes root). So where Mango can show and change
 * what's on one itself (TvSystem), Settings has a page of its own for it on the glass ([Screen.page]), and
 * the TV's screen is that page's last row, for the rest.
 */
internal object TvSettings {
    /** The settings app's door to any of its pages: this action, and the page's class in FRAGMENT_NAME. */
    const val PAGE_ACTION = "com.android.settings.TWO_PANEL_SETTINGS"
    const val PAGE_EXTRA = "FRAGMENT_NAME"
    const val PRIVACY_PAGE = "com.android.tv.settings.privacy.PrivacyFragment"
    const val SYSTEM_PAGE = "com.android.tv.settings.device.DevicePrefFragment"

    /** The pages of its own that Settings has for a screen ([Screen.page]); [RESTART] is no page: it restarts the TV. */
    const val ABOUT = "about"
    const val DATE_TIME = "date_time"
    const val KEYBOARD = "keyboard"
    const val STORAGE = "storage"
    const val DEVELOPER = "developer"
    const val RESTART = "restart"

    /**
     * One of the TV's screens: its name, what it's for, its glyph beside the list, the intent that opens
     * it, and the page of its own that Settings has for it, if it has one.
     */
    class Screen(val title: Int, val about: Int, val icon: Int, val page: String? = null, val open: (Context) -> Intent)

    /** Screens with a page of their own in Settings (System). */
    class Group(val title: Int, val about: Int, val icon: Int, val screens: List<Screen>)

    /** A screen of the TV's settings app, by its action. */
    private fun tv(title: Int, about: Int, icon: Int, action: String, page: String? = null) =
        Screen(title, about, icon, page) { Intent(action).setPackage(PanelTiles.TV_SETTINGS) }

    /** A whole page of the TV's settings app, by its class. */
    private fun page(title: Int, about: Int, icon: Int, fragment: String, page: String? = null) =
        Screen(title, about, icon, page) { Intent(PAGE_ACTION).setPackage(PanelTiles.TV_SETTINGS).putExtra(PAGE_EXTRA, fragment) }

    /** The screen one of the gear panel's tiles opens (PanelTiles): the same one from here. */
    private fun tile(title: Int, about: Int, icon: Int, label: Int): Screen {
        val open = PanelTiles.all.first { it.label == label }.open!!
        return Screen(title, about, icon) { open() }
    }

    /** Settings' first page, top to bottom: a [Screen] or a [Group] each. */
    val top: List<Any> = listOf(
        tile(R.string.tv_inputs, R.string.tv_inputs_about, R.drawable.ic_panel_inputs, R.string.panel_inputs),
        tile(R.string.tv_picture, R.string.tv_picture_about, R.drawable.ic_panel_picture, R.string.panel_picture),
        tile(R.string.tv_sound, R.string.tv_sound_about, R.drawable.ic_panel_sound, R.string.panel_sound),
        tile(R.string.tv_network, R.string.tv_network_about, R.drawable.ic_panel_wifi, R.string.panel_wifi),
        // The accounts on the TV (AccountsTrampolineActivity); ACTION_ADD_ACCOUNT would start adding one.
        tv(R.string.tv_accounts, R.string.tv_accounts_about, R.drawable.ic_panel_account, Settings.ACTION_SYNC_SETTINGS),
        page(R.string.tv_privacy, R.string.tv_privacy_about, R.drawable.ic_lucide_shield, PRIVACY_PAGE),
        tv(R.string.tv_apps, R.string.tv_apps_about, R.drawable.ic_lucide_layout_grid, Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
        Group(
            R.string.tv_system, R.string.tv_system_about, R.drawable.ic_lucide_tv_minimal,
            listOf(
                tv(R.string.tv_about, R.string.tv_about_about, R.drawable.ic_lucide_info, Settings.ACTION_DEVICE_INFO_SETTINGS, ABOUT),
                tv(R.string.tv_date_time, R.string.tv_date_time_about, 0, Settings.ACTION_DATE_SETTINGS, DATE_TIME),
                tv(R.string.tv_language, R.string.tv_language_about, 0, Settings.ACTION_LOCALE_SETTINGS),
                tv(R.string.tv_keyboard, R.string.tv_keyboard_about, 0, Settings.ACTION_INPUT_METHOD_SETTINGS, KEYBOARD),
                tv(R.string.tv_storage, R.string.tv_storage_about, 0, Settings.ACTION_INTERNAL_STORAGE_SETTINGS, STORAGE),
                tv(R.string.tv_developer, R.string.tv_developer_about, 0, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, DEVELOPER),
                // Restarts the TV through Mango's line to its shell; without that, the TV's System page has Restart.
                page(R.string.tv_restart, R.string.tv_restart_about, 0, SYSTEM_PAGE, RESTART),
                // The TV's whole System page, for the rest: the screensaver, power and energy, system sounds.
                page(R.string.tv_system_more, R.string.tv_system_more_about, 0, SYSTEM_PAGE),
            ),
        ),
        tile(R.string.tv_accessibility, R.string.tv_accessibility_about, R.drawable.ic_panel_accessibility, R.string.panel_accessibility),
        tile(R.string.tv_remotes, R.string.tv_remotes_about, R.drawable.ic_panel_bluetooth, R.string.panel_bluetooth),
        Screen(R.string.tv_help, R.string.tv_help_about, R.drawable.ic_panel_help) { PanelTiles.help() },
    )

    /** Every screen Settings can open, the ones on pages of their own included. */
    val screens: List<Screen> get() = top.flatMap { if (it is Group) it.screens else listOf(it as Screen) }
}
