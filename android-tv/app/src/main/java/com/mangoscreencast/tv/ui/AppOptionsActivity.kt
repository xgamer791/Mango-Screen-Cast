package com.mangoscreencast.tv.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.home.GlassTheme
import com.mangoscreencast.tv.ui.home.HomeGrid
import com.mangoscreencast.tv.ui.home.HomeScreenSettings
import com.mangoscreencast.tv.ui.home.WidgetSize
import com.mangoscreencast.tv.Settings as MangoSettings
import com.mangoscreencast.tv.apps.AppLauncher
import com.mangoscreencast.tv.apps.StreamingApp
import com.mangoscreencast.tv.apps.StreamingApps
import com.mangoscreencast.tv.shell.AppRemover
import com.mangoscreencast.tv.shell.Pairing
import com.mangoscreencast.tv.shell.TvShell
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * An app's options, which Google TV's home screen gave on holding OK on an app
 * (and a Roku gives on its * button), and which Home lost when Mango took the
 * launcher's place. Holding OK on an icon of Home's grid opens them as tvOS 26
 * opens a held icon's menu: a small sheet of Liquid Glass (PanelGlassDrawable:
 * Home behind it frosted, the specular rim, Apple's corners) by the icon, above
 * it where there's room (over the dock, as a Mac's Dock menus are), else beside
 * it. Home dims a little behind. The sheet comes up out of the icon, growing as
 * it fades in, and Back sends it back the same way.
 *
 * In it: the app's name and version, then Edit Home Screen, first as in tvOS's
 * menu, which lifts the tile to be moved (AppGrid.lift); Open, App info (the TV's
 * own screen for the app: force stop, storage and cache, notifications,
 * permissions); for an app the TV came with that's been updated, Uninstall updates;
 * and last, in red as tvOS's, Delete App, on every tile. Mango asks as tvOS
 * does ("Delete “YouTube”?", Cancel first); an app is then deleted from the TV,
 * with its data, through the TV's own shell (shell/TvShell, shell/AppRemover),
 * one the TV came with too (Android TV's uninstaller offers to, then says it
 * couldn't), and its tile goes with it. The first time, Mango pairs with the TV
 * (shell/Pairing); until it has, an app the TV can uninstall goes through its
 * uninstaller, which asks. A streaming app the TV doesn't have, News and Mango's
 * own pages just come off Home. The Streaming Store puts any of them back.
 * A streaming app the TV doesn't have gets Install, its app store page, in
 * place of Open. A tile with no app behind it (News,
 * Mango's own pages) has its name, Edit Home Screen and Delete App. While the
 * Streaming Store tile is itself deleted, every sheet has Put Back Deleted Apps. The rows are plain on the glass; the one with the
 * focus is tvOS's focus material, white, its words and glyph black, lifted on a
 * shadow.
 *
 * Holding OK on: the press that opened it, still down 1.5 s after it began, lifts
 * the tile at once, as tvOS's Home lifts an app held that long (HBAppCell's long
 * press, read with the REA skill) whatever menu it had shown.
 *
 * A widget's (Weather, the Spurs) has Apple's words for one (iPadOS's Edit Widget
 * sizes, Edit Home Screen, Remove Widget): its name, Small, Medium and Large with
 * the size it is ticked, a rule, Edit Home Screen, and Remove Widget in Delete
 * App's red. A size keeps its corner if it fits there, else goes to the nearest
 * place it does (HomeGrid.resized), and Home lays its widgets out again; Remove
 * Widget turns it off, as the Home Screen page's switch does.
 */
class AppOptionsActivity : Activity() {
    private lateinit var panel: View
    private lateinit var scrim: View
    private lateinit var rows: LinearLayout
    private var closing = false
    private var motion: ValueAnimator? = null

    /** When it opened: a press of OK that began before then is the hold that opened it. */
    private val openedAt = SystemClock.uptimeMillis()
    private var editing = false
    private val opener by lazy { Opener(this) }
    private val settings by lazy { MangoSettings(this) }

    private val dp get() = resources.displayMetrics.density

    /** Where the sheet is put on screen ([place]). */
    private val placed = Rect()

    /** What the sheet is written in: its glass's ink (GlassInk), known once its frost is. */
    private var ink = GlassInk.WHITE

    /** Everything in the sheet that's drawn in the ink, to draw again when the ink turns. */
    private val dress = mutableListOf<() -> Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_options)
        panel = findViewById(R.id.options_panel)
        scrim = findViewById(R.id.options_scrim)
        rows = findViewById(R.id.options_rows)
        val glass = PanelGlassDrawable(panel, resources.getDimension(R.dimen.options_corner_radius))
        panel.background = glass
        panel.clipToOutline = true
        panel.elevation = resources.getDimension(R.dimen.options_elevation)
        // The app went between its tile being filled and now.
        if (!fill()) return finishNow()
        place()
        panel.alpha = 0f
        panel.scaleX = OPEN_FROM
        panel.scaleY = OPEN_FROM
        scrim.alpha = 0f
        rows.getChildAt(0)?.requestFocus()
        // Its glass first (Home behind it, frosted: a moment at most) and the ink for it, then it comes up.
        val frosted = { frost: Bitmap? ->
            glass.frost = frost
            write(inkOver(frost))
        }
        PanelFrost.whenReady(intent.getIntExtra(PanelFrost.EXTRA, -1), ready = { frost ->
            if (!isDestroyed && !closing) {
                frosted(frost)
                open()
            }
        }, late = { frost -> if (!isDestroyed) frosted(frost) })
    }

    /** The ink for the glass over the sheet's place on screen. */
    private fun inkOver(frost: Bitmap?): GlassInk {
        // Dark glass is a smoked veil over the frost: white words on it, whatever's behind.
        if (GlassTheme.dark(this)) return GlassInk.WHITE
        val screen = resources.displayMetrics
        val w = screen.widthPixels.toFloat()
        val h = screen.heightPixels.toFloat()
        return GlassInk.over(frost, placed.left / w, placed.top / h, placed.right / w, placed.bottom / h)
    }

    /** Writes everything in the sheet in `next`, if that's not its ink already. */
    private fun write(next: GlassInk) {
        if (next === ink) return
        ink = next
        dress.forEach { it() }
    }

    override fun onDestroy() {
        motion?.cancel()
        super.onDestroy()
    }

    @Deprecated("Back closes the sheet")
    override fun onBackPressed() = close()

    /** The hold that opened it: its repeats and release do nothing here, and held 1.5 s it lifts the tile. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode in CONFIRM_KEYS && event.downTime < openedAt) {
            if (event.action == KeyEvent.ACTION_DOWN && event.eventTime - event.downTime >= LIFT_HOLD_MS) edit()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * Edit Home Screen: Home lifts the tile now, and the sheet goes as it always goes, though no longer taking
     * the remote's presses, so the first one already moves the tile.
     */
    private fun edit() {
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        if (editing) return
        editing = true
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        editHome?.invoke(key)
        close()
    }

    // ---- Where it goes ----

    /**
     * Puts the sheet by the app's icon (the intent's sourceBounds: where the icon is on screen), whole
     * on screen ([spot]), and has it grow from the point of it nearest the icon.
     */
    private fun place() {
        val screen = resources.displayMetrics
        val w = resources.getDimensionPixelSize(R.dimen.options_width)
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(screen.heightPixels, View.MeasureSpec.AT_MOST),
        )
        val h = panel.measuredHeight
        val icon = intent.sourceBounds?.takeUnless { it.isEmpty }
        val at = spot(icon, w, h, screen.widthPixels, screen.heightPixels,
            resources.getDimensionPixelSize(R.dimen.options_margin), resources.getDimensionPixelSize(R.dimen.options_gap))
        panel.layoutParams = (panel.layoutParams as FrameLayout.LayoutParams).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            leftMargin = at.x
            topMargin = at.y
        }
        placed.set(at.x, at.y, at.x + w, at.y + h)
        panel.pivotX = ((icon?.exactCenterX() ?: (at.x + w).toFloat()) - at.x).coerceIn(0f, w.toFloat())
        panel.pivotY = ((icon?.exactCenterY() ?: (at.y + h / 2f)) - at.y).coerceIn(0f, h.toFloat())
    }

    // ---- What's in it ----

    /** The app's head and its rows; false if the TV no longer has it. */
    private fun fill(): Boolean {
        HomeScreenSettings.Widget.of(intent.getStringExtra(EXTRA_WIDGET))?.let { widget ->
            fillWidget(widget)
            return true
        }
        val streaming = intent.getStringExtra(EXTRA_STREAMING_APP)?.let { name -> StreamingApps.ALL.firstOrNull { it.name == name } }
        val packageName = streaming?.let { (opener.launcher.entry(it) as? AppLauncher.Entry.Installed)?.packageName }
            ?: intent.getStringExtra(EXTRA_PACKAGE)
        val tileName = intent.getStringExtra(EXTRA_NAME)
        if (packageName == null && streaming == null && tileName != null) {
            // News or one of Mango's own pages: nothing to open or uninstall, but it moves and goes as any tile.
            head(tileName, null)
            addEditRow()
            addPutBackRow()
            addDeleteRow(tileName, app = null)
            return true
        }
        if (packageName == null) {
            // A streaming app this TV doesn't have: its store page, as OK on its tile opens.
            if (streaming == null) return false
            head(streaming.name, getString(R.string.options_not_installed))
            addEditRow()
            addPutBackRow()
            addRow(R.drawable.ic_lucide_download, getString(R.string.options_install)) {
                opener.app(streaming)
                finishNow()
            }
            addDeleteRow(streaming.name, app = null)
            return true
        }
        val info = try {
            packageManager.getPackageInfo(packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return false
        }
        val app = info.applicationInfo ?: return false
        val name = app.loadLabel(packageManager)
        head(name, info.versionName?.let { getString(R.string.options_version, it) })

        addEditRow()
        addPutBackRow()
        addRow(R.drawable.ic_lucide_play, getString(R.string.options_open)) {
            if (streaming != null) {
                opener.app(streaming)
                finishNow()
            } else {
                launch(opener.launcher.launchIntent(packageName), name)
            }
        }
        val appInfo = getString(R.string.options_app_info)
        addRow(R.drawable.ic_lucide_info, appInfo, getString(R.string.options_app_info_line)) {
            launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)), appInfo)
        }
        val builtIn = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val updated = (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        if (builtIn && updated) {
            val uninstall = getString(R.string.options_uninstall_updates)
            addRow(R.drawable.ic_lucide_trash, uninstall, destructive = true) {
                launch(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null)), uninstall)
            }
        }
        addDeleteRow(name, Installed(packageName, builtIn))
        return true
    }

    /** A widget's name, its sizes (the one it is ticked), a rule, Edit Home Screen and Remove Widget. */
    private fun fillWidget(widget: HomeScreenSettings.Widget) {
        head(getString(widget.label), null)
        findViewById<View>(R.id.options_rule).visibility = View.GONE
        val now = HomeScreenSettings(this).placed(widget).size
        for (size in WidgetSize.entries) {
            val name = getString(SIZE_NAMES.getValue(size))
            val chosen = size == now
            addRow(null, name, end = if (chosen) R.drawable.ic_lucide_check else null,
                said = if (chosen) "$name, ${getString(R.string.panel_home_chosen)}" else name) { resize(widget, size) }
        }
        addRule()
        addEditRow(R.drawable.ic_lucide_layout_grid)
        addRow(R.drawable.ic_lucide_trash, getString(R.string.options_remove_widget), destructive = true) {
            HomeScreenSettings(this).turn(widget, false)
            widgetsHome?.invoke()
            close()
        }
    }

    /** [widget] at [size]: its corner kept if it fits there, else the nearest place it does; Home lays it out again. */
    private fun resize(widget: HomeScreenSettings.Widget, size: WidgetSize) {
        val settings = HomeScreenSettings(this)
        val placed = settings.placed(widget)
        if (placed.size != size) {
            val others = settings.shown().filter { it.key != placed.key }
            settings.save(HomeGrid.resized(placed, size, others, top = HomeGrid.topRow(others)))
            widgetsHome?.invoke()
        }
        close()
    }

    /** A hairline across the rows, between a widget's sizes and the rest. */
    private fun addRule() {
        val rule = View(this)
        val paint = { rule.setBackgroundColor(ink.faint) }
        paint()
        dress += paint
        rows.addView(rule, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp.roundToInt().coerceAtLeast(1)).apply {
            marginStart = (12 * dp).roundToInt()
            marginEnd = (12 * dp).roundToInt()
            topMargin = (5 * dp).roundToInt()
            bottomMargin = (5 * dp).roundToInt()
        })
    }

    /** An app on the TV, as Delete App deletes it. */
    private data class Installed(val packageName: String, val builtIn: Boolean)

    /**
     * Delete App, last and red, as on tvOS. Mango asks first, as tvOS does; an app (`app`) is deleted from the TV,
     * a tile without one comes off Home. Before Mango has paired with the TV, an app the TV can uninstall goes
     * through its uninstaller, which asks, and Home takes the tile off once the app's gone.
     */
    private fun addDeleteRow(name: CharSequence, app: Installed?) {
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        val label = getString(R.string.options_delete)
        addRow(R.drawable.ic_lucide_trash, label, destructive = true) {
            if (app != null && !app.builtIn && !TvShell.paired(this)) {
                settings.homeDeleting = settings.homeDeleting + (key to app.packageName)
                launch(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null)), label)
            } else {
                confirmDelete(key, name, app)
            }
        }
    }

    /** tvOS's question: "Delete “Sports”?", Cancel with the focus, Delete in red. */
    private fun confirmDelete(key: String, name: CharSequence, app: Installed?) {
        val message = when {
            key == HomeTiles.key(HomeTiles.Page.STORE) -> getString(R.string.options_delete_store)
            app == null -> getString(R.string.options_delete_tile)
            else -> listOfNotNull(
                getString(R.string.options_delete_app),
                WARNINGS[app.packageName]?.let(::getString),
                getString(R.string.options_delete_built_in).takeIf { app.builtIn },
                getString(R.string.options_delete_pair).takeIf { !TvShell.paired(this) },
            ).joinToString(" ")
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.options_delete_title, name))
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.options_delete_confirm) { _, _ ->
                if (app == null) deleteHome?.invoke(key) else deleteApp(key, name, app)
                close()
            }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(getColor(R.color.options_destructive))
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.requestFocus()
        }
        dialog.show()
    }

    /**
     * Deletes `app` from the TV through its shell. Paired, its tile comes off Home at once (and back if the TV
     * won't); not yet, Mango pairs first and the tile goes once the app has.
     */
    private fun deleteApp(key: String, name: CharSequence, app: Installed) {
        val context = applicationContext
        val order = settings.homeOrder
        val delete = { AppRemover.delete(context, app.packageName) { deleted(context, key, name, it, order) } }
        if (TvShell.paired(this)) {
            deleteHome?.invoke(key)
            delete()
        } else if (!Pairing.start(context, delete)) {
            Toast.makeText(context, getString(R.string.options_delete_no_pairing), Toast.LENGTH_LONG).show()
        }
    }

    /** While the Streaming Store, where deleted tiles are put back, is itself deleted: all of them back on Home. */
    private fun addPutBackRow() {
        if (intent.getStringExtra(EXTRA_KEY) == null) return
        if (HomeTiles.key(HomeTiles.Page.STORE) !in settings.homeDeleted) return
        addRow(R.drawable.ic_lucide_undo_2, getString(R.string.options_put_back)) {
            settings.homeDeleted = emptyMap()
            putBackHome?.invoke()
            close()
        }
    }

    /** Edit Home Screen, for a tile Home asked about. */
    private fun addEditRow(icon: Int = R.drawable.ic_lucide_tv_minimal) {
        if (intent.getStringExtra(EXTRA_KEY) == null) return
        addRow(icon, getString(R.string.options_edit_home)) { edit() }
    }

    /** The app's name, and a line under it. */
    private fun head(name: CharSequence, line: String?) {
        val title = findViewById<TextView>(R.id.options_name)
        val under = findViewById<TextView>(R.id.options_line)
        val rule = findViewById<View>(R.id.options_rule)
        title.text = name
        under.text = line
        under.visibility = if (line == null) View.GONE else View.VISIBLE
        val paint = {
            title.setTextColor(ink.content)
            under.setTextColor(ink.secondary)
            for (text in listOf(title, under)) ink.shade(text)
            rule.setBackgroundColor(ink.faint)
        }
        paint()
        dress += paint
    }

    /**
     * A row as wide as the sheet: its Lucide glyph (a widget's sizes have none), its name and a line under it,
     * and a glyph at its end if it has one (the size a widget is, ticked), plain on the glass, in the glass's ink.
     * With the focus it's tvOS's focus material: white, its words and glyphs near black, a little larger, on a
     * shadow. `destructive` (Delete App, Remove Widget) is red either way.
     */
    private fun addRow(
        icon: Int?, name: String, line: String? = null, destructive: Boolean = false, end: Int? = null,
        said: String = listOfNotNull(name, line).joinToString(". "), choose: () -> Unit,
    ) {
        val background = ContinuousRectDrawable(ROW_REST, resources.getDimension(R.dimen.options_row_radius))
        val image = icon?.let { res ->
            ImageView(this).apply {
                setImageResource(res)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        val endImage = end?.let { res ->
            ImageView(this).apply {
                setImageResource(res)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        val label = text(name, 15f)
        val under = line?.let { text(it, 10.5f) }
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            if (under != null) {
                addView(under, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (3 * dp).roundToInt()
                })
            }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((13 * dp).roundToInt(), 0, (12 * dp).roundToInt(), 0)
            this.background = background
            // Its platter's shape, for the shadow it lifts on with the focus: all of it (PanelGlassDrawable.SHADOW_UNDER).
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    background.getOutline(outline)
                    outline.alpha = PanelGlassDrawable.SHADOW_UNDER
                }
            }
            isFocusable = true
            contentDescription = said
            if (image != null) addView(image, LinearLayout.LayoutParams((20 * dp).roundToInt(), (20 * dp).roundToInt()))
            addView(words, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = if (image != null) (12 * dp).roundToInt() else 0
            })
            if (endImage != null) {
                addView(endImage, LinearLayout.LayoutParams((18 * dp).roundToInt(), (18 * dp).roundToInt()).apply {
                    marginStart = (8 * dp).roundToInt()
                })
            }
            setOnClickListener { choose() }
        }
        val evaluator = ArgbEvaluator()
        val contentLit = if (destructive) getColor(R.color.options_destructive_focused) else GlassInk.ON_FOCUSED
        val lift = resources.getDimension(R.dimen.options_row_lift)
        dress += SettingsMenuActivity.focusMotion(row) { f ->
            background.color = evaluator.evaluate(f, ROW_REST, GlassInk.FOCUSED) as Int
            // The words turn over quickly, about the platter's half way: the glass's ink on the glass, dark on
            // the white, and never long the grey of a platter half lit.
            val turned = ((f - TURN_FROM) / TURN_OVER).coerceIn(0f, 1f)
            val c = evaluator.evaluate(turned, if (destructive) ink.destructive else ink.content, contentLit) as Int
            label.setTextColor(c)
            under?.setTextColor(evaluator.evaluate(turned, ink.secondary, GlassInk.ON_FOCUSED_SECONDARY) as Int)
            for (text in listOfNotNull(label, under)) ink.shade(text, turned)
            image?.imageTintList = ColorStateList.valueOf(c)
            endImage?.imageTintList = ColorStateList.valueOf(c)
            row.translationZ = lift * f
        }
        val height = resources.getDimensionPixelSize(if (line == null) R.dimen.options_row_height else R.dimen.options_row_height_two)
        rows.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
    }

    private fun text(text: String, size: Float) = TextView(this).apply {
        this.text = text
        typeface = ResourcesCompat.getFont(this@AppOptionsActivity, R.font.inter_display_medium)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(ink.content)
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Opens the app or the TV's screen for it, and the sheet goes; says so if the TV can't. */
    private fun launch(intent: Intent?, name: CharSequence) {
        try {
            if (intent == null) throw ActivityNotFoundException()
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            motion?.cancel()
            finishNow()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, getString(R.string.panel_open_failed, name), Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, getString(R.string.panel_open_failed, name), Toast.LENGTH_SHORT).show()
        }
    }

    // ---- Coming and going, as Liquid Glass does ----

    /** Up out of the icon: growing the last of the way to its size as it fades in, while Home dims a little. */
    private fun open() {
        animate(OPEN_MS, OPEN_CURVE) { f ->
            val scale = OPEN_FROM + (1f - OPEN_FROM) * f
            panel.scaleX = scale
            panel.scaleY = scale
            panel.alpha = (f * FADE_AHEAD).coerceAtMost(1f)
            scrim.alpha = DIM * f
            // Its glass is the piece of Home it's over now.
            panel.invalidate()
        }
    }

    /** Back towards the icon, quicker: shrinking a little as it fades out, and the dim goes with it. */
    private fun close() {
        if (closing) return
        closing = true
        val fromScale = panel.scaleX
        val fromAlpha = panel.alpha
        val fromDim = scrim.alpha
        animate(CLOSE_MS, CLOSE_CURVE, done = ::finishNow) { f ->
            val scale = fromScale + (CLOSE_TO - fromScale) * f
            panel.scaleX = scale
            panel.scaleY = scale
            panel.alpha = fromAlpha * (1f - f)
            scrim.alpha = fromDim * (1f - f)
            panel.invalidate()
        }
    }

    private fun animate(ms: Long, curve: Interpolator, done: (() -> Unit)? = null, step: (Float) -> Unit) {
        motion?.cancel()
        motion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = curve
            addUpdateListener { step(it.animatedValue as Float) }
            if (done != null) {
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false

                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        if (!cancelled) done()
                    }
                })
            }
            start()
        }
    }

    private fun finishNow() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_STREAMING_APP = "streaming_app"
        private const val EXTRA_KEY = "tile_key"
        private const val EXTRA_NAME = "tile_name"
        private const val EXTRA_WIDGET = "widget"

        /** How long OK is held to lift a tile, as tvOS's HBAppCell's long press (minimumPressDuration 1.5 s). */
        const val LIFT_HOLD_MS = 1500L

        private val CONFIRM_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A)

        /** Home, lifting the tile with this key (Edit Home Screen); set while Home is up. */
        var editHome: ((String) -> Unit)? = null

        /** Home, taking the tile with this key off (Delete App); set while Home is up. */
        var deleteHome: ((String) -> Unit)? = null

        /** Home, showing the tiles put back (Put Back Deleted Apps); set while Home is up. */
        var putBackHome: (() -> Unit)? = null

        /** Home, laying its widgets out again (a widget's size picked, or Remove Widget); set while Home is up. */
        var widgetsHome: (() -> Unit)? = null

        /** A widget's sizes, as Apple names them. */
        private val SIZE_NAMES = mapOf(
            WidgetSize.SMALL to R.string.options_widget_small,
            WidgetSize.MEDIUM to R.string.options_widget_medium,
            WidgetSize.LARGE to R.string.options_widget_large,
        )

        /** Apps whose going stops something else working, and what: said as they're deleted. */
        private val WARNINGS = mapOf(
            "com.android.vending" to R.string.options_delete_warn_play_store,
            "com.android.tv.settings" to R.string.options_delete_warn_settings,
            "com.vt.tv.tvcenter" to R.string.options_delete_warn_live_tv,
        )

        /**
         * What deleting tile `key`'s app came to, after its sheet has gone: deleted, its tile is off Home;
         * not, its tile is back where it was (Home's `order` before), and Mango says why.
         */
        internal fun deleted(context: Context, key: String, name: CharSequence, result: AppRemover.Result, order: List<String>) {
            val settings = MangoSettings(context)
            if (result == AppRemover.Result.Done) {
                if (key !in settings.homeDeleted) {
                    settings.homeDeleted = settings.homeDeleted + (key to System.currentTimeMillis())
                    settings.homeOrder = settings.homeOrder - key
                }
                putBackHome?.invoke()
                return
            }
            if (key in settings.homeDeleted) settings.homeDeleted = settings.homeDeleted - key
            settings.homeOrder = order
            putBackHome?.invoke()
            val said = when (result) {
                AppRemover.Result.NotPaired -> context.getString(R.string.options_delete_pair_again, name)
                is AppRemover.Result.Failed -> context.getString(R.string.options_delete_failed, name, result.why)
                AppRemover.Result.Done -> return
            }
            Toast.makeText(context, said, Toast.LENGTH_LONG).show()
        }

        /** A row at rest has no platter; with the focus, tvOS's focus material (white at 97%). */
        private const val ROW_REST = 0x00FFFFFF

        /** A row's words turn from light to dark between 35% and 65% of its platter's way to white. */
        private const val TURN_FROM = 0.35f
        private const val TURN_OVER = 0.3f

        /** Home behind is dimmed by a fifth, so the sheet stands off it; its glass isn't, which is the dock's. */
        const val DIM = 0.2f

        /** It comes up in 280 ms from 88% of its size, settling gently, opaque a little before it's full size. */
        const val OPEN_MS = 280L
        const val OPEN_FROM = 0.88f
        const val FADE_AHEAD = 1.35f
        val OPEN_CURVE: Interpolator = PathInterpolator(0.2f, 0.8f, 0.2f, 1f)

        /** It goes in 170 ms, to 94% of its size, gathering speed. */
        const val CLOSE_MS = 170L
        const val CLOSE_TO = 0.94f
        val CLOSE_CURVE: Interpolator = PathInterpolator(0.4f, 0f, 1f, 1f)

        /**
         * Where the sheet (`w` × `h` px) goes on a `screenW` × `screenH` px screen for an app's icon at
         * `icon`: its top left. Above the icon and centred on it where there's room (the dock's icons), else
         * beside it, to its right, or to its left if that's where the room is; never nearer than `margin` to
         * the screen's edges, `gap` from the icon. With no icon, at the right of the screen, half way down.
         */
        internal fun spot(icon: Rect?, w: Int, h: Int, screenW: Int, screenH: Int, margin: Int, gap: Int): Point {
            var x: Int
            val y: Int
            if (icon == null) {
                x = screenW - margin - w
                y = (screenH - h) / 2
            } else if (icon.top - gap - h >= margin) {
                x = icon.centerX() - w / 2
                y = icon.top - gap - h
            } else {
                x = icon.right + gap
                if (x + w > screenW - margin) x = icon.left - gap - w
                y = icon.centerY() - h / 2
            }
            return Point(x.coerceIn(margin, max(margin, screenW - margin - w)), y.coerceIn(margin, max(margin, screenH - margin - h)))
        }

        /** The options of the app `packageName`, on Home's tile `key`, by its icon at `icon` on screen. */
        fun open(context: Context, packageName: String, key: String? = null, icon: Rect? = null) =
            start(context, Intent(context, AppOptionsActivity::class.java).putExtra(EXTRA_PACKAGE, packageName).putExtra(EXTRA_KEY, key), icon)

        /** A streaming app's options: the copy the TV has, or Install when it has none. */
        fun open(context: Context, app: StreamingApp, key: String? = null, icon: Rect? = null) =
            start(context, Intent(context, AppOptionsActivity::class.java).putExtra(EXTRA_STREAMING_APP, app.name).putExtra(EXTRA_KEY, key), icon)

        /** The options of a tile with no app behind it (News, Mango's own pages): Edit Home Screen. */
        fun openTile(context: Context, name: String, key: String, icon: Rect? = null) =
            start(context, Intent(context, AppOptionsActivity::class.java).putExtra(EXTRA_NAME, name).putExtra(EXTRA_KEY, key), icon)

        /** A widget's options, by it at `icon` on screen: its sizes, Edit Home Screen, Remove Widget. */
        fun openWidget(context: Context, widget: HomeScreenSettings.Widget, icon: Rect? = null) =
            start(context, Intent(context, AppOptionsActivity::class.java).putExtra(EXTRA_WIDGET, widget.key).putExtra(EXTRA_KEY, widget.key), icon)

        /**
         * Over Home, in its task. The screen is copied first, to frost for the sheet's glass (PanelFrost).
         * NO_ANIMATION: the sheet moves itself.
         */
        private fun start(context: Context, intent: Intent, icon: Rect?) {
            intent.sourceBounds = icon
            intent.putExtra(PanelFrost.EXTRA, PanelFrost.begin(context))
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
    }
}
