package com.mangoscreencast.tv.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Region
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as SystemSettings
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.BuildConfig
import com.mangoscreencast.tv.LatencyMode
import com.mangoscreencast.tv.MangoApp
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ReceiverService
import com.mangoscreencast.tv.UpdateMode
import com.mangoscreencast.tv.WidePictures
import com.mangoscreencast.tv.display.DisplayCapabilities
import com.mangoscreencast.tv.display.FrameRateSetting
import com.mangoscreencast.tv.display.ResolutionSetting
import com.mangoscreencast.tv.shell.TvShell
import com.mangoscreencast.tv.ui.skin.StockMenuSkin
import com.mangoscreencast.tv.update.AppUpdater
import kotlin.math.roundToInt

/**
 * Settings, laid out as tvOS 26's Settings app is (TVSettingKit's numbers, read out of Apple's firmware with
 * the REA reverse engineering skill, and a photo of its Video and Audio page): a whole page of the dock's
 * Liquid Glass over Home's wallpaper (GlassPageDrawable); the page's name centred at the top; on the right
 * the list, 760 pt wide, 100 pt in from the right edge and 154 pt down (TSKTableViewController), its rows
 * 66 pt capsules 12 pt apart under their headers; and on the left, in the preview column
 * (TSKPreviewViewController: 870 pt wide, 90 pt in), a glyph for the row with the focus and under it what
 * that row is for. A row is a platter of lighter glass, its name and value in the glass's ink (GlassInk);
 * with the focus it's tvOS's focus material, white with near black words, and comes out 4.5 pt beyond the
 * row on every side, on a shadow.
 *
 * Its first page is the TV's settings: a row for each of the TV's own screens (TvSettings), and Mango
 * Screen Cast's. Some open another page of Settings, on the glass: System, the pages under it that Mango
 * can show and change itself (TvSystem: About, Date & Time, Keyboard, Storage, Developer Options), and
 * Mango's own, where OK on a row changes it. The rest open one of the TV's own screens over this one,
 * which Mango draws its own way for as long as it's up (StockMenuSkin), on glass that's there before it is.
 * Every row that opens anything ends in the same glyph, Lucide's arrow-up-right. Back leaves a page for
 * the one before it, then Settings.
 */
class SettingsActivity : Activity(), AppUpdater.Listener {
    private lateinit var heading: TextView
    private lateinit var scroll: ScrollView
    private lateinit var list: LinearLayout
    private lateinit var art: View
    private lateinit var artIcon: ImageView
    private lateinit var about: TextView
    private val glass = GlassPageDrawable()
    private val artPlatter by lazy {
        ContinuousRectDrawable(ink.platter, ART_RADIUS * dp).apply {
            rimWidth = dp
            rimColor = ART_RIM
        }
    }
    private val settings get() = MangoApp.settings
    private val receiver get() = MangoApp.receiver
    private val updater get() = MangoApp.instance.updater
    private val dp get() = resources.displayMetrics.density

    /** The pages from the first, the TV's settings, down to the one that's up. */
    private val path = ArrayList<Level>()

    /** The row each page was left on, by the page's key. */
    private val leftOn = HashMap<String, Int>()

    /** The page's rows, and the one with the focus. */
    private val rows = ArrayList<Row>()
    private var focused: Row? = null

    /** The glyph beside the list for a row that has none of its own. */
    private var pageArt = 0

    /** Beside the list, for a row with no glyph of its own: the profile's disc rather than [pageArt] (Page.face). */
    private var pageFace = false

    /** What the page is written in: its glass's ink, known once the wallpaper is frosted. */
    private var ink = GlassInk.WHITE

    /** The rows and headers on the page, to draw again when the ink turns. */
    private val dress = ArrayList<() -> Unit>()

    /** A page on the way down: what it's kept under, and what makes it (again each time it comes up). */
    private class Level(val key: String, val make: () -> Page)

    /**
     * A page: its name, the glyph beside its list (0 for the one before it's), and its headers (String) and
     * rows (Row) in order. `face`: beside its list is the profile's disc instead (Profile), and on the pages
     * under it too (a choice's).
     */
    private class Page(val title: String, val art: Int, val items: List<Any>, val foot: String? = null, val face: Boolean = false)

    /**
     * A row: its name, its value at its right end, what it's for (shown beside the list while it has the
     * focus), its glyph there, and what's at its end: Lucide's arrow-up-right if OK opens something, a
     * page of Settings or one of the TV's screens alike (`opens`), a check if it's the one chosen
     * (`checked`), and nothing if OK changes it here.
     */
    private class Row(
        val title: String,
        val value: () -> String = { "" },
        val about: () -> String = { "" },
        val icon: Int = 0,
        val opens: Boolean = false,
        val checked: Boolean = false,
        val choose: () -> Unit,
    ) {
        var view: View? = null
        var valueView: TextView? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Drawn at 1440p, whatever size the TV draws its screens at.
        Canvas1440Layout.setContentView(this, R.layout.activity_settings)
        heading = findViewById(R.id.settings_title)
        scroll = findViewById(R.id.settings_scroll)
        list = findViewById(R.id.settings_list)
        art = findViewById(R.id.settings_art)
        artIcon = findViewById(R.id.settings_art_icon)
        about = findViewById(R.id.settings_about)
        findViewById<View>(R.id.settings_page).background = glass
        art.background = artPlatter
        // From Home's pill, the profile's disc: its page alone, so Back goes back to Home.
        if (path.isEmpty()) path += if (intent?.getStringExtra(SETTINGS_PAGE) == PROFILE) Level(PROFILE, ::profilePage) else Level(TV, ::tvPage)
        writePage()
        // Its glass: Home's wallpaper frosted as the dock frosts it, and the ink that shows on that.
        PanelFrost.wallpaper(this) { frost ->
            if (!isDestroyed) {
                glass.frost = frost
                write(GlassInk.over(frost))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        receiver.acquire(this)
        build()
        updater.addListener(this)
    }

    // In front: the gear closes it (GearKeyService).
    override fun onResume() {
        super.onResume()
        FrontSettings.shown(this)
    }

    override fun onPause() {
        FrontSettings.hidden(this)
        super.onPause()
    }

    override fun onStop() {
        updater.removeListener(this)
        receiver.release(this)
        super.onStop()
    }

    @Deprecated("Back leaves a page for the one before it, and the first for where Settings was opened")
    override fun onBackPressed() {
        if (path.size > 1) {
            back()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    // ---- The glass's ink ----

    /** Writes the page in `next`, if that's not its ink already. */
    private fun write(next: GlassInk) {
        if (next === ink) return
        ink = next
        writePage()
        dress.forEach { it() }
    }

    /** The page's own words, and the glyph and its platter, in the ink. */
    private fun writePage() {
        for (text in listOf(heading, about)) {
            text.setTextColor(ink.content)
            ink.shade(text)
        }
        artPlatter.color = ink.platter
        showArt()
    }

    // ---- The pages ----

    private fun build() {
        val level = path.last()
        val shown = level.make()
        heading.text = shown.title
        if (shown.art != 0) {
            pageArt = shown.art
            pageFace = shown.face
        }
        list.removeAllViews()
        dress.clear()
        rows.clear()
        focused = null
        shown.items.forEachIndexed { i, item ->
            when (item) {
                is String -> list.addView(
                    header(item),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ((if (i == 0) HEADER_FIRST else HEADER) * dp).roundToInt()),
                )
                is Row -> {
                    rows += item
                    list.addView(
                        rowView(item),
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (ROW * dp).roundToInt()).apply {
                            bottomMargin = (ROW_GAP * dp).roundToInt()
                        },
                    )
                }
            }
        }
        shown.foot?.let { list.addView(foot(it)) }
        scroll.scrollTo(0, 0)
        val at = (leftOn[level.key] ?: 0).coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        rows.getOrNull(at)?.view?.requestFocus()
    }

    /** Opens a page under the one that's up. */
    private fun turnTo(key: String, make: () -> Page) {
        path += Level(key, make)
        build()
    }

    /** Back to the page before. */
    private fun back() {
        if (path.size > 1) path.removeAt(path.size - 1)
        build()
    }

    /**
     * The TV's settings: the profile first (its disc is at the top right of Home), the TV's own screens and groups of
     * them, Mango Screen Cast's page, and the TV's settings home.
     */
    private fun tvPage(): Page {
        val items = ArrayList<Any>()
        items += Row(
            settings.profileName.ifEmpty { getString(R.string.profile) }, value = { settings.profileEmoji },
            about = { getString(R.string.profile_about) }, icon = R.drawable.ic_lucide_circle_user_round, opens = true,
        ) { turnTo(PROFILE, ::profilePage) }
        for (entry in TvSettings.top) {
            items += when (entry) {
                is TvSettings.Group -> Row(
                    getString(entry.title), about = { getString(entry.about) }, icon = entry.icon, opens = true,
                ) { turnTo(getString(entry.title)) { groupPage(entry) } }
                else -> screenRow(entry as TvSettings.Screen)
            }
        }
        items += Row(
            getString(R.string.settings_mango), value = { BuildConfig.VERSION_NAME },
            about = { getString(R.string.settings_mango_about) }, icon = R.drawable.ic_cast, opens = true,
        ) { turnTo(MANGO, ::mangoPage) }
        // Last, so the gear can open this screen without losing the TV's own settings.
        items += Row(
            getString(R.string.setting_google_tv), about = { getString(R.string.setting_google_tv_hint) },
            icon = R.drawable.ic_panel_all_settings, opens = true,
        ) { openGoogleTvSettings() }
        return Page(getString(R.string.settings), R.drawable.ic_panel_all_settings, items)
    }

    /** A page of one of the TV's groups of screens (System). */
    private fun groupPage(group: TvSettings.Group) =
        Page(getString(group.title), group.icon, group.screens.map(::screenRow))

    /**
     * A row for one of the TV's own screens: it opens Settings' own page for it where there's one, and
     * else the TV's screen, over this page.
     */
    private fun screenRow(screen: TvSettings.Screen): Row {
        val title = getString(screen.title)
        val about = { getString(screen.about) }
        if (screen.page == TvSettings.RESTART) return Row(title, about = about, icon = screen.icon) { askToRestart(screen) }
        val own = ownPage(screen)
        return if (own != null) {
            Row(title, about = about, icon = screen.icon, opens = true) { turnTo(title, own) }
        } else {
            Row(title, about = about, icon = screen.icon, opens = true) { openTv(screen.open(this)) }
        }
    }

    // ---- The TV's settings on pages of Settings' own (TvSystem) ----

    /** Settings' own page for one of the TV's screens, if it has one and Mango may change what's on it. */
    private fun ownPage(screen: TvSettings.Screen): (() -> Page)? {
        val changes = screen.page == TvSettings.DATE_TIME || screen.page == TvSettings.KEYBOARD || screen.page == TvSettings.DEVELOPER
        if (changes && !TvSystem.canChange(this)) return null
        return when (screen.page) {
            TvSettings.ABOUT -> ({ aboutPage(screen) })
            TvSettings.STORAGE -> ({ storagePage(screen) })
            TvSettings.DATE_TIME -> ({ dateTimePage(screen) })
            TvSettings.KEYBOARD -> ({ keyboardPage(screen) })
            TvSettings.DEVELOPER -> ({ developerPage(screen) })
            else -> null
        }
    }

    /** A row that's on or off: OK turns it. */
    private fun toggle(title: Int, about: Int, get: () -> Boolean, set: (Boolean) -> Unit) =
        Row(getString(title), { onOff(get()) }, { getString(about) }) { set(!get()) }

    /** A row that's one of a few things: OK opens them on a page of their own, the one it is checked. */
    private fun <T> choice(title: Int, about: Int, options: List<Pair<String, T>>, get: () -> T, set: (T) -> Unit): Row {
        val name = getString(title)
        return Row(name, { options.firstOrNull { it.second == get() }?.first.orEmpty() }, { getString(about) }, opens = true) {
            leftOn[name] = options.indexOfFirst { it.second == get() }.coerceAtLeast(0)
            turnTo(name) {
                Page(name, 0, options.map { (label, value) ->
                    Row(label, about = { getString(about) }, checked = value == get()) {
                        set(value)
                        back()
                    }
                })
            }
        }
    }

    /** A row that only says something. */
    private fun fact(title: Int, value: String) = Row(getString(title), { value }) {}

    /** A page's last row: the TV's own screen, for what Settings' page of it hasn't got. */
    private fun rest(title: Int, about: Int, screen: TvSettings.Screen) =
        Row(getString(title), about = { getString(about) }, opens = true) { openTv(screen.open(this)) }

    private fun developerPage(screen: TvSettings.Screen): Page {
        fun turned(title: Int, about: Int, key: String) =
            toggle(title, about, { TvSystem.on(this, key) }, { TvSystem.turn(this, key, it) })
        fun scale(title: Int, key: String) = choice(
            title, R.string.dev_scale_about, TvSystem.SCALES.map { TvSystem.scaleName(it, getString(R.string.off)) to it },
            { TvSystem.scale(this, key) }, { TvSystem.setScale(this, key, it) },
        )
        return Page(
            getString(screen.title), 0,
            listOf(
                getString(R.string.dev_debugging),
                turned(R.string.dev_wireless, R.string.dev_wireless_about, TvSystem.ADB_WIFI),
                turned(R.string.dev_usb, R.string.dev_usb_about, SystemSettings.Global.ADB_ENABLED),
                turned(R.string.dev_verify, R.string.dev_verify_about, TvSystem.VERIFY_ADB_INSTALLS),
                getString(R.string.dev_screen),
                toggle(R.string.dev_awake, R.string.dev_awake_about, { TvSystem.staysAwake(this) }, { TvSystem.stayAwake(this, it) }),
                scale(R.string.dev_window_scale, SystemSettings.Global.WINDOW_ANIMATION_SCALE),
                scale(R.string.dev_transition_scale, SystemSettings.Global.TRANSITION_ANIMATION_SCALE),
                scale(R.string.dev_animator_scale, SystemSettings.Global.ANIMATOR_DURATION_SCALE),
                getString(R.string.tv_more),
                rest(R.string.dev_all, R.string.dev_all_about, screen),
            ),
        )
    }

    private fun dateTimePage(screen: TvSettings.Screen) = Page(
        getString(screen.title), 0,
        listOf(
            toggle(
                R.string.date_auto, R.string.date_auto_about,
                { TvSystem.on(this, SystemSettings.Global.AUTO_TIME) }, { TvSystem.turn(this, SystemSettings.Global.AUTO_TIME, it) },
            ),
            toggle(
                R.string.date_auto_zone, R.string.date_auto_zone_about,
                { TvSystem.on(this, SystemSettings.Global.AUTO_TIME_ZONE) }, { TvSystem.turn(this, SystemSettings.Global.AUTO_TIME_ZONE, it) },
            ),
            fact(R.string.date_zone, java.util.TimeZone.getDefault().let { it.getDisplayName(it.inDaylightTime(java.util.Date()), java.util.TimeZone.LONG) }),
            rest(R.string.date_all, R.string.date_all_about, screen),
        ),
    )

    private fun keyboardPage(screen: TvSettings.Screen): Page {
        val keyboards = TvSystem.keyboards(this)
        // One keyboard, or none Mango can see: there's nothing to choose between.
        val current = if (keyboards.size > 1) {
            choice(
                R.string.keyboard_current, R.string.keyboard_current_about, keyboards.map { it.name to it.id },
                { TvSystem.keyboard(this) }, { TvSystem.setKeyboard(this, it) },
            )
        } else {
            fact(R.string.keyboard_current, keyboards.firstOrNull()?.name.orEmpty())
        }
        return Page(getString(screen.title), 0, listOf(current, rest(R.string.keyboard_all, R.string.keyboard_all_about, screen)))
    }

    private fun storagePage(screen: TvSettings.Screen): Page {
        val storage = TvSystem.storage()
        return Page(
            getString(screen.title), 0,
            listOf(
                fact(R.string.storage_available, TvSystem.size(this, storage.free)),
                fact(R.string.storage_used, TvSystem.size(this, storage.used)),
                fact(R.string.storage_total, TvSystem.size(this, storage.total)),
                rest(R.string.storage_all, R.string.storage_all_about, screen),
            ),
        )
    }

    private fun aboutPage(screen: TvSettings.Screen) = Page(
        getString(screen.title), R.drawable.ic_lucide_info,
        listOf(
            fact(R.string.about_name, SystemSettings.Global.getString(contentResolver, SystemSettings.Global.DEVICE_NAME) ?: Build.MODEL),
            fact(R.string.about_model, Build.MODEL),
            fact(R.string.about_version, Build.VERSION.RELEASE),
            fact(R.string.about_patch, Build.VERSION.SECURITY_PATCH),
            fact(R.string.about_build, Build.DISPLAY),
            fact(R.string.about_address, TvSystem.address(this) ?: getString(R.string.about_no_network)),
            rest(R.string.about_all, R.string.about_all_about, screen),
        ),
    )

    /** Restart: asked first, as the TV asks, then through Mango's line to the TV's shell; the TV's System page without it. */
    private fun askToRestart(screen: TvSettings.Screen) {
        AlertDialog.Builder(this)
            .setTitle(R.string.tv_restart_ask)
            .setPositiveButton(R.string.tv_restart) { _, _ ->
                Thread {
                    val answer = try {
                        TvShell.run(this, listOf("svc power reboot"))
                    } catch (e: RuntimeException) {
                        TvShell.Answer.Unreachable(e.toString())
                    }
                    if (answer !is TvShell.Answer.Said) runOnUiThread { if (!isDestroyed) openTv(screen.open(this)) }
                }.start()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /**
     * The profile (Profile; the owner's call, 2026-11-29: "their profile settings, which can easily be changed,
     * mostly simple settings"): its name, the emoji on its disc and the disc's colour, and how Home's pill tells the
     * time. Beside the list, the disc as it is.
     */
    private fun profilePage(): Page {
        val names = resources.getStringArray(R.array.profile_emoji_names)
        val items = listOf(
            Row(
                getString(R.string.profile_name), { settings.profileName.ifEmpty { getString(R.string.profile_name_none) } },
                { getString(R.string.profile_name_about) }, opens = true,
            ) { editProfileName() },
            choice(
                R.string.profile_emoji, R.string.profile_emoji_about,
                Profile.EMOJIS.mapIndexed { i, emoji -> "$emoji  ${names.getOrElse(i) { "" }}".trimEnd() to emoji },
                { settings.profileEmoji },
            ) { settings.profileEmoji = it },
            choice(
                R.string.profile_colour, R.string.profile_colour_about,
                Profile.COLOURS.map { getString(it.name) to it.key }, { settings.profileColour },
            ) { settings.profileColour = it },
            choice(
                R.string.profile_clock, R.string.profile_clock_about,
                listOf(
                    getString(R.string.profile_clock_tv) to Profile.Clock.TV,
                    getString(R.string.profile_clock_12) to Profile.Clock.TWELVE,
                    getString(R.string.profile_clock_24) to Profile.Clock.TWENTY_FOUR,
                ),
                { settings.profileClock },
            ) { settings.profileClock = it },
        )
        return Page(settings.profileName.ifEmpty { getString(R.string.profile) }, R.drawable.ic_lucide_circle_user_round, items, face = true)
    }

    /** The profile's name, typed on the TV's keyboard; empty, it has none. */
    private fun editProfileName() {
        val input = EditText(this).apply {
            setText(settings.profileName)
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.profile_name)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name != settings.profileName) {
                    settings.profileName = name
                    heading.text = name.ifEmpty { getString(R.string.profile) }
                    refresh()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Mango Screen Cast's own settings, under tvOS's headers; OK on a row changes it. */
    private fun mangoPage(): Page {
        val items = listOf(
            getString(R.string.settings_video),
            Row(getString(R.string.setting_resolution), { resolutionLabel() }, { getString(R.string.setting_resolution_hint) }) {
                val values = ResolutionSetting.entries
                settings.resolution = values[(values.indexOf(settings.resolution) + 1) % values.size]
                receiver.restart()
            },
            Row(
                getString(R.string.setting_frame_rate), { getString(R.string.fps_value, settings.frameRate.fps) }, { frameRateHint() },
            ) {
                val values = FrameRateSetting.entries
                settings.frameRate = values[(values.indexOf(settings.frameRate) + 1) % values.size]
                receiver.restart()
            },
            Row(getString(R.string.setting_pacing), { pacingLabel() }, { pacingHint() }) {
                val values = listOf(LatencyMode.BALANCED, LatencyMode.FASTEST, LatencyMode.SMOOTHEST)
                settings.latencyMode = values[(values.indexOf(settings.latencyMode) + 1) % values.size]
                receiver.video.latencyMode = settings.latencyMode
            },
            Row(
                getString(R.string.setting_fill), { getString(wideLabel(settings.widePictures)) }, { getString(R.string.setting_fill_hint) },
            ) {
                val values = WidePictures.entries
                settings.widePictures = values[(values.indexOf(settings.widePictures) + 1) % values.size]
            },
            getString(R.string.settings_audio),
            Row(getString(R.string.setting_sound), { onOff(settings.soundEnabled) }, { getString(R.string.setting_sound_hint) }) {
                settings.soundEnabled = !settings.soundEnabled
                receiver.audio.enabled = settings.soundEnabled
            },
            getString(R.string.settings_mirroring),
            Row(
                getString(R.string.setting_name), { settings.tvName }, { getString(R.string.setting_name_hint) }, opens = true,
            ) { editName() },
            Row(
                getString(R.string.setting_background_short), { onOff(settings.receiveInBackground) }, { backgroundHint() },
            ) {
                settings.receiveInBackground = !settings.receiveInBackground
                ReceiverService.sync(this)
                if (settings.receiveInBackground) askForOverlayPermission()
            },
            Row(getString(R.string.setting_stats_short), { onOff(settings.showStats) }, { getString(R.string.setting_stats_hint) }) {
                settings.showStats = !settings.showStats
            },
            getString(R.string.settings_this_tv),
            Row(
                getString(R.string.setting_tv_menus), { onOff(settings.rebuiltTvMenus) }, { getString(R.string.setting_tv_menus_hint) },
            ) {
                settings.rebuiltTvMenus = !settings.rebuiltTvMenus
                if (!settings.rebuiltTvMenus) StockMenuSkin.turnedOff()
            },
            getString(R.string.settings_updates),
            Row(getString(R.string.setting_updates), { updateModeLabel() }, { getString(R.string.setting_updates_hint) }) {
                val values = listOf(UpdateMode.AUTOMATIC, UpdateMode.ASK, UpdateMode.OFF)
                settings.updateMode = values[(values.indexOf(settings.updateMode) + 1) % values.size]
            },
            Row(getString(R.string.setting_check_updates), { BuildConfig.VERSION_NAME }, { updateHintText(updater.state) }) {
                when (updater.state) {
                    is AppUpdater.State.Available, is AppUpdater.State.NeedsPermission -> updater.install()
                    is AppUpdater.State.Checking, is AppUpdater.State.Downloading, is AppUpdater.State.Installing -> Unit
                    else -> updater.checkNow()
                }
            },
            getString(R.string.settings_support),
            Row(getString(R.string.setting_diagnostics), about = { getString(R.string.setting_diagnostics_hint) }, opens = true) {
                showDiagnostics()
            },
        )
        return Page(getString(R.string.settings_mango), R.drawable.ic_cast, items, getString(R.string.about, BuildConfig.VERSION_NAME))
    }

    // ---- What a page is made of ----

    /**
     * A header over its rows, as tvOS's ("VIDEO"): Body, bold, in capitals, its baseline 18 pt above the row
     * under it.
     */
    private fun header(words: String) = TextView(this).apply {
        text = words
        isAllCaps = true
        typeface = ResourcesCompat.getFont(this@SettingsActivity, R.font.inter_display_bold)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, AppleTv.BODY)
        letterSpacing = 0.02f
        includeFontPadding = false
        maxLines = 1
        gravity = Gravity.BOTTOM
        setPadding((ROW_INSET * dp).roundToInt(), 0, (ROW_INSET * dp).roundToInt(), (5 * dp).roundToInt())
        val colour = {
            setTextColor(ink.content)
            ink.shade(this)
        }
        colour()
        dress += colour
    }

    /** What ends a page, small: who made what Mango is built on. */
    private fun foot(words: String) = TextView(this).apply {
        text = words
        typeface = ResourcesCompat.getFont(this@SettingsActivity, R.font.inter_display_medium)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setLineSpacing(0f, 1.2f)
        includeFontPadding = false
        setPadding((ROW_INSET * dp).roundToInt(), (14 * dp).roundToInt(), (ROW_INSET * dp).roundToInt(), 0)
        val colour = {
            setTextColor(ink.secondary)
            ink.shade(this)
        }
        colour()
        dress += colour
    }

    private fun rowView(row: Row): View {
        val platter = Platter(AppleTv.CELL_RADIUS * dp, dp)
        val semibold = ResourcesCompat.getFont(this, R.font.inter_display_semibold)
        val medium = ResourcesCompat.getFont(this, R.font.inter_display_medium)
        val name = words(row.title)
        val value = words(row.value()).apply { typeface = medium }
        // What's at its end: a check for the one chosen; a row that opens something has no arrow (Chris: "remove
        // the right arrows completely"), as Apple TV's Settings rows have none.
        val end = if (row.checked) R.drawable.ic_lucide_check else 0
        val chevron = if (end != 0) ImageView(this).apply { setImageResource(end) } else null
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((ROW_INSET * dp).roundToInt(), 0, (ROW_INSET * dp).roundToInt(), 0)
            background = platter
            // The platter draws its own shadow (Platter).
            outlineProvider = null
            isFocusable = true
            addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(value, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = (12 * dp).roundToInt()
            })
            if (chevron != null) {
                addView(chevron, LinearLayout.LayoutParams((END_GLYPH * dp).roundToInt(), (END_GLYPH * dp).roundToInt()).apply {
                    marginStart = (10 * dp).roundToInt()
                    marginEnd = (END_GLYPH_OUT * dp).roundToInt()
                })
            }
            setOnClickListener {
                leftOn[path.last().key] = rows.indexOf(row)
                row.choose()
                refresh()
            }
        }
        row.view = view
        row.valueView = value
        val evaluator = ArgbEvaluator()
        dress += focusMotion(view, { show(row) }) { f ->
            platter.color = evaluator.evaluate(f, ink.platter, GlassInk.FOCUSED) as Int
            platter.grow = GROW * dp * f
            platter.shadow = f
            // The words turn over quickly, about the platter's half way: the glass's ink on the glass, dark on
            // the white, and never long the grey of a platter half lit.
            val turned = ((f - TURN_FROM) / TURN_OVER).coerceIn(0f, 1f)
            name.setTextColor(evaluator.evaluate(turned, ink.content, GlassInk.ON_FOCUSED) as Int)
            // Semibold on the glass, where a word needs its weight; tvOS's medium on the white.
            name.typeface = if (turned < 0.5f) semibold else medium
            val second = evaluator.evaluate(turned, ink.content, GlassInk.ON_FOCUSED_SECONDARY) as Int
            value.setTextColor(second)
            chevron?.imageTintList = ColorStateList.valueOf(second)
            for (text in listOf(name, value)) ink.shade(text, turned)
            // In front of the rows round it, so its shadow falls on them.
            view.translationZ = f
        }
        return view
    }

    private fun words(text: String) = TextView(this).apply {
        this.text = text
        typeface = ResourcesCompat.getFont(this@SettingsActivity, R.font.inter_display_semibold)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, ROW_TEXT)
        setTextColor(ink.content)
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    /** `row` has the focus: what it's for, and its glyph, beside the list. */
    private fun show(row: Row) {
        focused = row
        about.text = row.about()
        showArt()
    }

    /**
     * The glyph beside the list, one of Lucide's, in the ink: the focused row's, or the page's; on the profile's
     * pages, the profile's disc in its own colours.
     */
    private fun showArt() {
        if (pageFace && (focused?.icon ?: 0) == 0) {
            artIcon.imageTintList = null
            artIcon.setImageDrawable(ProfileFaceDrawable(settings.profileEmoji, Profile.colour(settings.profileColour).argb))
            return
        }
        val icon = focused?.icon?.takeIf { it != 0 } ?: pageArt
        if (icon == 0) return
        artIcon.setImageResource(icon)
        artIcon.imageTintList = ColorStateList.valueOf(ink.content)
    }

    /** After OK on a row: every row's value as it is now, and the focused row's words beside the list. */
    private fun refresh() {
        for (row in rows) row.valueView?.text = row.value()
        focused?.let { about.text = it.about() }
    }

    /**
     * A row's focus, on tvOS's timing (AppleTv.FOCUS_*): `paint` gets how lit it is (0 to 1), and `gained`
     * runs as the focus comes to it. What it gives back paints it again as lit as it is now, for when the
     * ink turns.
     */
    private fun focusMotion(view: View, gained: () -> Unit, paint: (Float) -> Unit): () -> Unit {
        var lit = 0f
        var animator: ValueAnimator? = null
        paint(0f)
        view.onFocusChangeListener = View.OnFocusChangeListener { _, has ->
            if (has) gained()
            animator?.cancel()
            animator = ValueAnimator.ofFloat(lit, if (has) 1f else 0f).apply {
                duration = if (has) AppleTv.FOCUS_IN_MS else AppleTv.FOCUS_OUT_MS
                interpolator = AppleTv.FOCUS_CURVE
                addUpdateListener {
                    lit = it.animatedValue as Float
                    paint(lit)
                }
                start()
            }
        }
        return { paint(lit) }
    }

    // ---- The TV's own screens ----

    /** Opens one of the TV's screens over this page; the TV's settings home if this TV hasn't that one. */
    private fun openTv(intent: Intent) {
        try {
            // Mango's glass is up before the TV's screen is, so theirs is never seen opening (StockMenuSkin).
            StockMenuSkin.expect(this, intent)
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            StockMenuSkin.forget()
            openGoogleTvSettings()
        } catch (_: SecurityException) {
            StockMenuSkin.forget()
            openGoogleTvSettings()
        }
    }

    private fun openGoogleTvSettings() {
        try {
            val intent = GoogleTvSettings.intent(this)
            StockMenuSkin.expect(this, intent)
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            StockMenuSkin.forget()
            Toast.makeText(this, R.string.setting_google_tv_missing, Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            StockMenuSkin.forget()
            Toast.makeText(this, R.string.setting_google_tv_missing, Toast.LENGTH_LONG).show()
        }
    }

    // ---- Mango's own ----

    private fun showDiagnostics() {
        val text = TextView(this).apply {
            text = receiver.diagnostics()
            setTextIsSelectable(true)
            typeface = ResourcesCompat.getFont(this@SettingsActivity, R.font.geist_mono_medium)
            textSize = 11.2f
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            isFocusable = true
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.setting_diagnostics)
            .setView(ScrollView(this).apply { addView(text) })
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    /** The updater moved on: the focused row's words follow it (Check for updates now). */
    override fun onUpdateState(state: AppUpdater.State) = refresh()

    private fun updateHintText(state: AppUpdater.State): String = when (state) {
        AppUpdater.State.Idle -> getString(R.string.setting_check_updates_hint)
        AppUpdater.State.Checking -> getString(R.string.checking_updates)
        AppUpdater.State.UpToDate -> getString(R.string.update_up_to_date)
        is AppUpdater.State.Available ->
            getString(R.string.update_press_ok, getString(R.string.update_available, state.release.versionName) + ".")
        is AppUpdater.State.NeedsPermission -> getString(R.string.update_needs_permission)
        is AppUpdater.State.Downloading -> getString(R.string.update_downloading, state.percent)
        is AppUpdater.State.Installing -> getString(R.string.update_installing)
        is AppUpdater.State.Failed -> getString(R.string.update_press_ok_retry, state.message)
    }

    private fun editName() {
        val input = EditText(this).apply {
            setText(settings.tvName)
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.setting_name)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty() && name != settings.tvName) {
                    settings.tvName = name
                    receiver.restart()
                    refresh()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /**
     * From the background, the player can only open itself with "display over
     * other apps". Google TV has no screen for it, so also give the adb command.
     */
    private fun askForOverlayPermission() {
        if (MangoApp.instance.canOpenFromBackground()) return
        val intent = Intent(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.overlay_title)
            .setMessage(getString(R.string.overlay_message, overlayCommand()))
        if (intent.resolveActivity(packageManager) != null) {
            dialog.setPositiveButton(R.string.overlay_open) { _, _ ->
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                }
            }
            dialog.setNegativeButton(R.string.overlay_later, null)
        } else {
            dialog.setPositiveButton(android.R.string.ok, null)
        }
        dialog.show()
    }

    private fun backgroundHint(): String =
        if (settings.receiveInBackground && !MangoApp.instance.canOpenFromBackground()) {
            getString(R.string.setting_background_needs_overlay, overlayCommand())
        } else {
            getString(R.string.setting_background_hint)
        }

    private fun overlayCommand() = "adb shell appops set $packageName SYSTEM_ALERT_WINDOW allow"

    /** What Auto offers is worked out now: the server still offers the pick before until it restarts. */
    private fun resolutionLabel(): String = ResolutionLabel.of(this, settings.resolution) {
        DisplayCapabilities.profile(this, ResolutionSetting.AUTO, settings.frameRate).sizeName
    }

    /** What this TV will actually offer at the chosen rate, worked out now rather than after the restart. */
    private fun frameRateHint(): String {
        val note = if (settings.frameRate.fps > 60) {
            DisplayCapabilities.profile(this, settings.resolution, settings.frameRate).note
        } else null
        return note ?: getString(R.string.setting_frame_rate_hint)
    }

    /** A row's end has room for a word: what the picture does, in one. */
    private fun wideLabel(mode: WidePictures): Int = when (mode) {
        WidePictures.FIT -> R.string.fit_short
        WidePictures.FILL -> R.string.fill_short
        WidePictures.STRETCH -> R.string.stretch_short
    }

    private fun pacingLabel() = getString(
        when (settings.latencyMode) {
            LatencyMode.BALANCED -> R.string.pacing_balanced
            LatencyMode.FASTEST -> R.string.pacing_fastest
            LatencyMode.SMOOTHEST -> R.string.pacing_smoothest
        }
    )

    private fun pacingHint() = getString(
        when (settings.latencyMode) {
            LatencyMode.BALANCED -> R.string.pacing_balanced_hint
            LatencyMode.FASTEST -> R.string.pacing_fastest_hint
            LatencyMode.SMOOTHEST -> R.string.pacing_smoothest_hint
        }
    )

    private fun onOff(value: Boolean) = getString(if (value) R.string.on else R.string.off)

    private fun updateModeLabel() = getString(
        when (settings.updateMode) {
            UpdateMode.AUTOMATIC -> R.string.updates_automatic
            UpdateMode.ASK -> R.string.updates_ask
            UpdateMode.OFF -> R.string.off
        }
    )

    private companion object {
        /** The keys of the first page, the TV's settings, of Mango Screen Cast's own, and of the profile's. */
        const val TV = "tv"
        const val MANGO = "mango"
        const val PROFILE = "profile"

        // tvOS's Settings list, in dp (a dp is two of Apple's points).

        /** A row: a 66 pt capsule, 12 pt from the next, its words 30 pt in from its ends. */
        const val ROW = 33f
        const val ROW_GAP = 6f
        const val ROW_INSET = 15f

        /** A row's words: tvOS's Headline is 38 pt; Inter runs wider than SF, so a point under it. */
        const val ROW_TEXT = 18f

        /**
         * The glyph at a row's end, the same size and in the same place on every row: 22 dp, its box 5 dp
         * out into the row's inset, which leaves the arrow's own tip where the row's words begin at the
         * other end.
         */
        const val END_GLYPH = 22f
        const val END_GLYPH_OUT = -5f

        /** A header's room: 76 pt over a page's first rows, 79 pt between one lot of rows and the next. */
        const val HEADER_FIRST = 38f
        const val HEADER = 39.5f

        /** The focused row's platter comes out 4.5 pt beyond the row on every side. */
        const val GROW = 2.25f

        /** A row's words turn from the glass's ink to the focus's between 35% and 65% of its platter's way. */
        const val TURN_FROM = 0.35f
        const val TURN_OVER = 0.3f

        /** The glyph's platter beside the list: its corners and its rim (white at 28%). */
        const val ART_RADIUS = 48f
        const val ART_RIM = 0x47FFFFFF
    }
}

/** The page Settings opens on, when it's not its first: SettingsActivity's PROFILE key ("profile"). */
internal const val SETTINGS_PAGE = "page"

/** Opens Settings on the profile's page alone (OK on the disc in Home's pill): Back from it is Home again. */
internal fun openProfileSettings(from: Activity) {
    from.startActivity(Intent(from, SettingsActivity::class.java).putExtra(SETTINGS_PAGE, "profile"))
}

/**
 * A row's platter: a capsule of lighter glass at rest. With the focus it's tvOS's focus material and comes
 * out [grow] px beyond its row on every side, on a shadow ([shadow], 0 to 1) that it draws itself: a page
 * drawn at 1440p (Canvas1440Layout) is drawn without the light that views cast their shadows by.
 */
private class Platter(private val radius: Float, private val density: Float) : Drawable() {
    var color = 0
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }
    var grow = 0f
        set(value) {
            if (field == value) return
            field = value
            reshape()
            invalidateSelf()
        }
    var shadow = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()

    override fun onBoundsChange(bounds: Rect) = reshape()

    private fun reshape() {
        val b = bounds
        ContinuousCorners.path(shape, b.left - grow, b.top - grow, b.right + grow, b.bottom + grow, radius + grow)
    }

    override fun draw(canvas: Canvas) {
        val dark = (SHADOW_ALPHA * shadow.coerceIn(0f, 1f)).roundToInt()
        if (dark > 0) {
            // Round the platter and never under it: it isn't solid until it has all the focus.
            val saved = canvas.save()
            if (Build.VERSION.SDK_INT >= 26) {
                canvas.clipOutPath(shape)
            } else {
                @Suppress("DEPRECATION")
                canvas.clipPath(shape, Region.Op.DIFFERENCE)
            }
            shadowPaint.color = 0xFF000000.toInt()
            shadowPaint.setShadowLayer(SHADOW_BLUR_DP * density, 0f, SHADOW_DOWN_DP * density, dark shl 24)
            canvas.drawPath(shape, shadowPaint)
            canvas.restoreToCount(saved)
        }
        fill.color = color
        canvas.drawPath(shape, fill)
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        /** The focused row's shadow: black at 30%, 12 dp soft, 6 dp down. */
        const val SHADOW_ALPHA = 77
        const val SHADOW_BLUR_DP = 12f
        const val SHADOW_DOWN_DP = 6f
    }
}
