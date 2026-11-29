package com.mangoscreencast.tv.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * The gear's panel, a copy of the one the Hisense's gear opened (Google TV's
 * dashboard, launcherx DashboardActivity, read from the TV's own launcher and
 * measured on its screen): a rounded panel 272 dp wide, 24 dp from the right
 * edge and 16 dp from the top and bottom, over whatever is on screen. It's
 * Liquid Glass, the same as Home's dock (PanelGlassDrawable): what's on screen
 * behind it frosted, whether that's Home or another app (PanelFrost), and as
 * light as that is, so what's in it is written in the ink that shows on it
 * (GlassInk): white on dark glass, near black on light.
 *
 * It opens as the dashboard does: in 300 ms on PathInterpolator(0.12, 1, 0.4, 1)
 * it comes in from beyond the right edge (its width and margin, 296 dp) while
 * its opacity goes from 0 to 1 and what's behind dims by a quarter. It closes as the
 * dashboard's window leaves: in 500 ms on PathInterpolator(0.4, 1, 0.12, 1) it
 * moves its own width right while fading out, and the dim goes evenly over the
 * same time. The gear while it's closing brings it back.
 *
 * In it: the date and time, All settings (which has the focus as it opens) and
 * the account, the setting tiles (PanelTiles) four down a column and two
 * columns in view, a dot for each place the tiles can scroll to, the TV's
 * notifications (PanelNotifications), and Help at the foot.
 * A tile with the focus grows to 1.025 and turns light in 300 ms; each opens
 * the TV's own screen for its setting, and the panel goes as that opens. The
 * Sleep timer opens a page of times in the panel (SleepTimer).
 */
class SettingsMenuActivity : Activity() {
    private lateinit var panel: View
    private lateinit var scrim: View
    private lateinit var gridHolder: FrameLayout
    private lateinit var grid: FrameLayout
    private lateinit var dotsView: LinearLayout
    private lateinit var sleepPage: View
    private var closing = false
    private var motion: ValueAnimator? = null
    private var sleepTile: View? = null
    private var sleepLeft: TextView? = null

    /** The first column in view. */
    private var scroll = 0
    private var columns = 0

    /** What the panel is written in: its glass's ink, known once its frost is. */
    private var ink = GlassInk.WHITE

    /** Everything in the panel that's drawn in the ink, to draw again when the ink turns. */
    private val dress = mutableListOf<() -> Unit>()

    private val dp get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings_menu)
        panel = findViewById(R.id.menu_panel)
        scrim = findViewById(R.id.menu_scrim)
        gridHolder = findViewById(R.id.panel_pages)
        dotsView = findViewById(R.id.panel_dots)
        sleepPage = findViewById(R.id.panel_sleep_page)
        // The dock's Liquid Glass: what's on screen behind it, frosted (PanelFrost), for the panel
        // and for the Sleep timer page that covers it.
        val radius = resources.getDimension(R.dimen.panel_corner_radius)
        val glass = listOf(panel, sleepPage).map { view -> PanelGlassDrawable(view, radius).also { view.background = it } }
        panel.clipToOutline = true
        panel.elevation = resources.getDimension(R.dimen.panel_elevation)
        header()
        tiles()
        notifications()
        footer()
        panel.alpha = 0f
        panel.translationX = openTravel()
        scrim.alpha = 0f
        findViewById<View>(R.id.panel_all_settings).requestFocus()
        // Its glass first (a moment at most) and the ink for it, then it slides in.
        val frosted = { frost: Bitmap? ->
            glass.forEach { it.frost = frost }
            write(inkOver(frost))
        }
        PanelFrost.whenReady(intent.getIntExtra(PanelFrost.EXTRA, -1), ready = { frost ->
            if (!isDestroyed) {
                frosted(frost)
                if (!closing) open()
            }
        }, late = { frost -> if (!isDestroyed) frosted(frost) })
    }

    /** The ink for the glass over the panel's place on screen. */
    private fun inkOver(frost: Bitmap?): GlassInk {
        val screen = resources.displayMetrics
        val right = screen.widthPixels - resources.getDimension(R.dimen.panel_margin_end)
        val left = right - resources.getDimension(R.dimen.panel_width)
        val inset = resources.getDimension(R.dimen.panel_margin_vertical)
        return GlassInk.over(
            frost, left / screen.widthPixels, inset / screen.heightPixels,
            right / screen.widthPixels, 1f - inset / screen.heightPixels,
        )
    }

    /** Writes everything in the panel in `next`, if that's not its ink already. */
    private fun write(next: GlassInk) {
        if (next === ink) return
        ink = next
        dress.forEach { it() }
    }

    override fun onResume() {
        super.onResume()
        FrontSettings.shown(this)
        showSleepLeft()
    }

    override fun onPause() {
        FrontSettings.hidden(this)
        super.onPause()
    }

    override fun onDestroy() {
        motion?.cancel()
        super.onDestroy()
    }

    /** The gear (GearKeyService): closes the panel, or brings it back if it's on its way out. */
    fun gear() = if (closing) open() else close()

    @Deprecated("Back leaves the Sleep timer page, or closes the panel, as the gear does")
    override fun onBackPressed() {
        if (sleepPage.visibility == View.VISIBLE) leaveSleepPage() else close()
    }

    /** How far the panel starts beyond its place: its width and its margin, off the right edge. */
    private fun openTravel() = resources.getDimension(R.dimen.panel_width) + resources.getDimension(R.dimen.panel_margin_end)

    /** How far it moves as it closes: its own width (dashboard_slide_out_translation_x, 100%). */
    private fun closeTravel() = resources.getDimension(R.dimen.panel_width)

    private fun open() {
        closing = false
        val fromX = panel.translationX
        val fromAlpha = panel.alpha
        val fromDim = scrim.alpha
        // From part way (turned round while closing), the rest of the way in the rest of the time.
        val share = 1f - fromAlpha
        animate((OPEN_MS * share).roundToLong(), OPEN_CURVE) { f ->
            panel.translationX = fromX * (1f - f)
            panel.alpha = fromAlpha + (1f - fromAlpha) * f
            scrim.alpha = fromDim + (DIM - fromDim) * f
            moved()
        }
    }

    /** The panel is somewhere new: its glass is the piece of the screen it's over now. */
    private fun moved() {
        panel.invalidate()
        if (sleepPage.visibility == View.VISIBLE) sleepPage.invalidate()
    }

    private fun close() {
        if (closing) return
        closing = true
        val fromX = panel.translationX
        val toX = closeTravel()
        val fromAlpha = panel.alpha
        val fromDim = scrim.alpha
        animate(CLOSE_MS, LinearInterpolator(), done = ::finishNow) { t ->
            val f = CLOSE_CURVE.getInterpolation(t)
            panel.translationX = fromX + (toX - fromX) * f
            panel.alpha = fromAlpha * (1f - f)
            scrim.alpha = fromDim * (1f - t)
            moved()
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

    /** Opens one of the TV's screens over what's on screen, and the panel goes. */
    private fun launch(intent: Intent, name: CharSequence) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            motion?.cancel()
            finishNow()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, getString(R.string.panel_open_failed, name), Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, getString(R.string.panel_open_failed, name), Toast.LENGTH_SHORT).show()
        }
    }

    // ---- The head and foot ----

    private fun header() {
        val allSettings = findViewById<View>(R.id.panel_all_settings)
        val icon = findViewById<ImageView>(R.id.panel_all_settings_icon)
        val label = findViewById<TextView>(R.id.panel_all_settings_label)
        val date = findViewById<TextView>(R.id.panel_date)
        val time = findViewById<TextView>(R.id.panel_time)
        val sleepTitle = findViewById<TextView>(R.id.panel_sleep_title)
        val paint = {
            allSettings.background = roundButton()
            tintButton(icon, allSettings.isFocused)
            date.setTextColor(ink.secondary)
            label.setTextColor(ink.secondary)
            for (text in listOf(time, sleepTitle)) text.setTextColor(ink.content)
            for (text in listOf(date, time, label, sleepTitle)) ink.shade(text)
        }
        paint()
        dress += paint
        allSettings.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
            tintButton(icon, focused)
            label.animate().alpha(if (focused) 1f else 0f).setDuration(LABEL_MS).start()
        }
        allSettings.setOnClickListener { launch(PanelTiles.allSettings(this), getString(R.string.panel_all_settings)) }

        findViewById<View>(R.id.panel_account).setOnClickListener {
            launch(PanelTiles.account(), getString(R.string.panel_account))
        }
    }

    private fun footer() {
        val help = findViewById<View>(R.id.panel_help)
        val icon = findViewById<ImageView>(R.id.panel_help_icon)
        val more = findViewById<ImageView>(R.id.panel_more)
        val paint = {
            help.background = roundButton()
            tintButton(icon, help.isFocused)
            more.imageTintList = ColorStateList.valueOf(ink.content)
        }
        paint()
        dress += paint
        help.onFocusChangeListener = View.OnFocusChangeListener { _, focused -> tintButton(icon, focused) }
        help.setOnClickListener { launch(PanelTiles.help(), getString(R.string.panel_help)) }
    }

    private fun tintButton(icon: ImageView, focused: Boolean) {
        icon.imageTintList = ColorStateList.valueOf(if (focused) GlassInk.ON_FOCUSED else ink.content)
    }

    /** A round button's disc (All settings, Help), as Control Center's: a platter at rest, white with the focus. */
    private fun roundButton() = StateListDrawable().apply {
        fun disc(colour: Int) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(colour)
        }
        addState(intArrayOf(android.R.attr.state_focused), disc(GlassInk.FOCUSED))
        addState(intArrayOf(), disc(ink.platter))
    }

    // ---- The tiles ----

    private val step get() = px(R.dimen.panel_tile_width) + px(R.dimen.panel_tile_gap)

    private fun tiles() {
        grid = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        val all = PanelTiles.columns()
        columns = all.size
        all.forEachIndexed { column, tiles ->
            tiles.forEachIndexed { row, tile ->
                val view = tileView(tile)
                val params = FrameLayout.LayoutParams(px(R.dimen.panel_tile_width), px(R.dimen.panel_tile_height))
                params.leftMargin = column * step
                params.topMargin = row * (px(R.dimen.panel_tile_height) + px(R.dimen.panel_tile_gap))
                grid.addView(view, params)
                view.setOnFocusChangeListener(chain(view.onFocusChangeListener) { focused -> if (focused) bringIntoView(column) })
            }
        }
        gridHolder.addView(grid, FrameLayout.LayoutParams(columns * step, ViewGroup.LayoutParams.MATCH_PARENT))
        // Columns out of view are cut off at the box's edge (clipChildren only keeps each child in its own bounds).
        gridHolder.outlineProvider = ViewOutlineProvider.BOUNDS
        gridHolder.clipToOutline = true
        dots()
        dress += ::dots
    }

    private fun chain(first: View.OnFocusChangeListener?, then: (Boolean) -> Unit) =
        View.OnFocusChangeListener { v, focused ->
            first?.onFocusChange(v, focused)
            then(focused)
        }

    /**
     * Scrolls a column into view as a tile in it gets the focus, as the dashboard's grid
     * does: in to the right with a quick glide (85 ms, slowing), back to the left at once.
     */
    private fun bringIntoView(column: Int) {
        val to = when {
            column >= scroll + PanelTiles.COLUMNS_SHOWN -> column - PanelTiles.COLUMNS_SHOWN + 1
            column < scroll -> column
            else -> return
        }
        val forward = to > scroll
        scroll = to
        val x = (-to * step).toFloat()
        grid.animate().cancel()
        if (forward) {
            grid.animate().translationX(x).setDuration(SCROLL_MS).setInterpolator(DecelerateInterpolator()).start()
        } else {
            grid.translationX = x
        }
        dots()
    }

    /** A dot for each place the tiles can scroll to; the one for where they are is in full ink, the rest faint. */
    private fun dots() {
        dotsView.removeAllViews()
        val places = (columns - PanelTiles.COLUMNS_SHOWN + 1).coerceAtLeast(1)
        dotsView.visibility = if (places < 2) View.INVISIBLE else View.VISIBLE
        if (places < 2) return
        val size = (DOT_DP * dp).roundToInt()
        for (i in 0 until places) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (i == scroll) ink.content else ink.faint)
                }
            }
            dotsView.addView(dot, LinearLayout.LayoutParams(size, size).apply {
                marginStart = (DOT_GAP_DP * dp / 2).roundToInt()
                marginEnd = (DOT_GAP_DP * dp / 2).roundToInt()
            })
        }
    }

    private fun tileView(tile: PanelTiles.Tile): View {
        val name = getString(tile.label)
        val view = if (tile === PanelTiles.SCREENSAVER) screensaverTile(name) else plainTile(tile, name)
        view.isFocusable = true
        view.contentDescription = name
        val open = tile.open
        view.setOnClickListener { if (open != null) launch(open(), name) else showSleepPage() }
        return view
    }

    private fun plainTile(tile: PanelTiles.Tile, name: String): View {
        val background = ContinuousRectDrawable(ink.platter, resources.getDimension(R.dimen.panel_tile_radius))
        val icon = ImageView(this).apply {
            tile.icon?.let(::setImageResource)
            val pad = (2 * dp).roundToInt()
            setPadding(pad, pad, pad, pad)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val label = label(name)
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
        }
        // The Sleep timer tile says how long is left while it runs.
        val left = if (tile === PanelTiles.SLEEP_TIMER) {
            label(text = "").apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                visibility = View.GONE
            }.also { words.addView(it) }
        } else {
            null
        }
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * dp).roundToInt(), 0, (8 * dp).roundToInt(), 0)
            this.background = background
            addView(icon, LinearLayout.LayoutParams((20 * dp).roundToInt(), (20 * dp).roundToInt()))
            addView(words, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (4 * dp).roundToInt()
            })
        }
        if (left != null) {
            sleepTile = view
            sleepLeft = left
        }
        val evaluator = ArgbEvaluator()
        dress += focusMotion(view) { f ->
            background.color = evaluator.evaluate(f, ink.platter, GlassInk.FOCUSED) as Int
            val text = evaluator.evaluate(f, ink.content, GlassInk.ON_FOCUSED) as Int
            for (line in listOfNotNull(label, left)) {
                line.setTextColor(text)
                ink.shade(line, f)
            }
            icon.imageTintList = ColorStateList.valueOf(text)
        }
        return view
    }

    /**
     * The Screensaver tile: its name over a moonlit range of hills, a sunset with the
     * focus (the dashboard's screensaver_unfocused and screensaver_focused), with a
     * white rim while it has the focus.
     */
    private fun screensaverTile(name: String): View {
        val rest = ImageView(this).apply {
            setImageResource(R.drawable.panel_screensaver)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        val lit = ImageView(this).apply {
            setImageResource(R.drawable.panel_screensaver_focused)
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0f
        }
        val radius = resources.getDimension(R.dimen.panel_tile_radius)
        val rim = View(this).apply {
            background = ContinuousRectDrawable(radius = radius).apply {
                rimWidth = 2 * dp
                rimColor = getColor(android.R.color.white)
            }
            alpha = 0f
        }
        val label = label(name).apply { gravity = Gravity.CENTER }
        val view = FrameLayout(this).apply {
            outlineProvider = ContinuousCorners.outline { radius }
            clipToOutline = true
            addView(rest, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(lit, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(label, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            addView(rim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        // Its name is over its picture, not the glass: white whatever the ink.
        val evaluator = ArgbEvaluator()
        val white = getColor(android.R.color.white)
        GlassInk.WHITE.shade(label)
        focusMotion(view) { f ->
            lit.alpha = f
            rim.alpha = f
            label.setTextColor(evaluator.evaluate(f, PICTURE_NAME, white) as Int)
        }
        return view
    }

    private fun label(text: String, size: Float = 12f) = TextView(this).apply {
        this.text = text
        typeface = ResourcesCompat.getFont(this@SettingsMenuActivity, R.font.inter_display_medium)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(ink.content)
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    // ---- The sleep timer ----

    private fun showSleepLeft() {
        val left = sleepLeft ?: return
        val text = SleepTimer.left(this)
        left.text = text.orEmpty()
        left.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    /** The Sleep timer page: the times, and Turn off timer first while one runs. */
    private fun showSleepPage() {
        val list = findViewById<LinearLayout>(R.id.panel_sleep_choices)
        list.removeAllViews()
        val rows = mutableListOf<Pair<String, () -> Unit>>()
        if (SleepTimer.end(this) != null) rows += getString(R.string.panel_sleep_off) to { SleepTimer.cancel(this) }
        for (minutes in SleepTimer.CHOICES) rows += SleepTimer.name(resources, minutes) to { SleepTimer.set(this, minutes) }
        for ((name, choose) in rows) {
            list.addView(sleepRow(name, choose), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (SLEEP_ROW_DP * dp).roundToInt()).apply {
                bottomMargin = (8 * dp).roundToInt()
            })
        }
        findViewById<View>(R.id.panel_scroll).visibility = View.INVISIBLE
        findViewById<View>(R.id.panel_footer).visibility = View.INVISIBLE
        sleepPage.visibility = View.VISIBLE
        list.getChildAt(0)?.requestFocus()
    }

    private fun leaveSleepPage() {
        sleepPage.visibility = View.GONE
        findViewById<View>(R.id.panel_scroll).visibility = View.VISIBLE
        findViewById<View>(R.id.panel_footer).visibility = View.VISIBLE
        showSleepLeft()
        sleepTile?.requestFocus()
    }

    private fun sleepRow(name: String, choose: () -> Unit): View {
        // A capsule, as tvOS's one-line cells are (33 pt corners on 66 pt): its height's half.
        val background = ContinuousRectDrawable(ink.platter, SLEEP_ROW_DP * dp / 2f)
        val text = label(name, size = 14f)
        val view = FrameLayout(this).apply {
            this.background = background
            isFocusable = true
            contentDescription = name
            setPadding((12 * dp).roundToInt(), 0, (12 * dp).roundToInt(), 0)
            addView(text, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL))
            setOnClickListener {
                choose()
                leaveSleepPage()
            }
        }
        // Made each time the page opens, in the ink of then: nothing to draw again when the ink turns.
        val evaluator = ArgbEvaluator()
        focusMotion(view) { f ->
            background.color = evaluator.evaluate(f, ink.platter, GlassInk.FOCUSED) as Int
            text.setTextColor(evaluator.evaluate(f, ink.content, GlassInk.ON_FOCUSED) as Int)
            ink.shade(text, f)
        }
        return view
    }

    // ---- The notifications ----

    /** The notifications, a little dimmed while the focus is elsewhere in the panel, as there. */
    private fun notifications() {
        val list = findViewById<LinearLayout>(R.id.panel_notifications)
        list.alpha = NOTIFICATIONS_DIMMED
        list.viewTreeObserver.addOnGlobalFocusChangeListener { _, now ->
            val inside = now != null && generateSequence(now.parent) { it.parent }.any { it === list }
            list.animate().alpha(if (inside) 1f else NOTIFICATIONS_DIMMED).setDuration(FOCUS_OUT_MS).start()
        }
        list.removeAllViews()
        val listed = PanelNotifications.current()
        listed.cards.forEach { addNotification(list, notificationView(it)) }
        if (listed.rest.isNotEmpty()) {
            // All notifications, with how many: it opens out into their cards.
            lateinit var row: View
            row = allNotificationsRow(listed.rest.size) {
                val at = list.indexOfChild(row)
                list.removeView(row)
                listed.rest.forEachIndexed { i, item -> addNotification(list, notificationView(item), at + i) }
                list.getChildAt(at)?.requestFocus()
            }
            addNotification(list, row)
        }
    }

    private fun addNotification(list: LinearLayout, view: View, at: Int = -1) {
        list.addView(view, at, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (NOTIFICATION_GAP_DP * dp).roundToInt()
        })
    }

    private fun allNotificationsRow(count: Int, open: () -> Unit): View {
        val number = label(count.toString(), size = 11f).apply { gravity = Gravity.CENTER }
        val view = notificationView(PanelNotifications.Item(getString(R.string.panel_all_notifications), "", null), number)
        (view as LinearLayout).addView(number, LinearLayout.LayoutParams((20 * dp).roundToInt(), ViewGroup.LayoutParams.WRAP_CONTENT))
        view.contentDescription = getString(R.string.panel_all_notifications) + ", " + count
        view.setOnClickListener { open() }
        return view
    }

    /** A notification's card; `count` is a number the card ends with (All notifications), in its ink too. */
    private fun notificationView(item: PanelNotifications.Item, count: TextView? = null): View {
        val background = ContinuousRectDrawable(ink.card, resources.getDimension(R.dimen.panel_tile_radius))
        val disc = GradientDrawable().apply { shape = GradientDrawable.OVAL }
        val icon = ImageView(this).apply {
            // Lucide's bell for every notification: the app's icons are Lucide only.
            setImageResource(R.drawable.ic_panel_notification)
            val pad = (8 * dp).roundToInt()
            setPadding(pad, pad, pad, pad)
            this.background = disc
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        // Notifications in Callout-sized Inter, a little smaller to fit the dashboard's lines.
        val title = label(item.title, size = 11f)
        val text = label(item.text, size = 10f)
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            if (item.text.isNotEmpty()) {
                addView(text, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (4 * dp).roundToInt()
                })
            }
        }
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // 54 dp for a line, 56 for two, as the dashboard's cards.
            minimumHeight = (54 * dp).roundToInt()
            setPadding((11 * dp).roundToInt(), (10 * dp).roundToInt(), (11 * dp).roundToInt(), (10 * dp).roundToInt())
            this.background = background
            isFocusable = true
            contentDescription = listOf(item.title, item.text).filter { it.isNotEmpty() }.joinToString(". ")
            addView(icon, LinearLayout.LayoutParams((32 * dp).roundToInt(), (32 * dp).roundToInt()))
            addView(words, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (8 * dp).roundToInt()
            })
        }
        val evaluator = ArgbEvaluator()
        dress += focusMotion(view) { f ->
            background.color = evaluator.evaluate(f, ink.card, GlassInk.FOCUSED) as Int
            disc.setColor(evaluator.evaluate(f, ink.platter, FOCUSED_DISC) as Int)
            val c = evaluator.evaluate(f, ink.content, GlassInk.ON_FOCUSED) as Int
            for (line in listOfNotNull(title, count)) {
                line.setTextColor(c)
                ink.shade(line, f)
            }
            text.setTextColor(evaluator.evaluate(f, ink.secondary, GlassInk.ON_FOCUSED_SECONDARY) as Int)
            ink.shade(text, f)
            icon.imageTintList = ColorStateList.valueOf(c)
        }
        view.setOnClickListener {
            if (item.open()) {
                motion?.cancel()
                finishNow()
            }
        }
        return view
    }

    private fun px(dimen: Int) = resources.getDimensionPixelSize(dimen)

    companion object {
        /** The dashboard's slide in: 300 ms (its integer 0x7f0c0026) on its curve (anim 0x7f01006f). */
        const val OPEN_MS = 300L
        val OPEN_CURVE: Interpolator = PathInterpolator(0.12f, 1f, 0.4f, 1f)

        /** Its window's exit: 500 ms (config_longAnimTime) on the reverse curve (anim 0x7f010070). */
        const val CLOSE_MS = 500L
        val CLOSE_CURVE: Interpolator = PathInterpolator(0.4f, 1f, 0.12f, 1f)

        /**
         * What's behind is dimmed by a quarter, so the panel stands off it; its glass isn't, which is
         * the dock's, as bright as what it's over.
         */
        const val DIM = 0.25f

        /** dashboard_tile_scale and the tiles' focus timing. */
        const val TILE_SCALE = 1.025f
        const val FOCUS_IN_MS = 300L
        const val FOCUS_OUT_MS = 200L

        /** The tiles' glide a column to the right, as measured on the TV. */
        const val SCROLL_MS = 85L

        const val LABEL_MS = 150L
        const val DOT_DP = 6f
        const val DOT_GAP_DP = 4f
        const val NOTIFICATION_GAP_DP = 8f

        /** The dashboard dimmed them to 60%; on glass this light that leaves their words too faint. */
        const val NOTIFICATIONS_DIMMED = 0.85f

        /** The Screensaver tile's name at rest, over its picture: white at 90%. */
        const val PICTURE_NAME = 0xE6FFFFFF.toInt()

        /** A notification's disc on its focused card: black at 8%. */
        const val FOCUSED_DISC = 0x14000000

        /** A Sleep timer row's height: a capsule. */
        const val SLEEP_ROW_DP = 50f

        /**
         * Something with the focus grows to 1.025 and lights up in 300 ms (decelerating), and
         * goes back in 200 ms (accelerating), as the dashboard's tiles do. `paint` gets how lit it is.
         * An app's options (AppOptionsActivity) light their rows the same way. What it gives back
         * paints it again as lit as it is now, for when its colours change (the glass's ink).
         */
        internal fun focusMotion(view: View, paint: (Float) -> Unit): () -> Unit {
            var lit = 0f
            var animator: ValueAnimator? = null
            paint(0f)
            view.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
                animator?.cancel()
                animator = ValueAnimator.ofFloat(lit, if (focused) 1f else 0f).apply {
                    duration = if (focused) FOCUS_IN_MS else FOCUS_OUT_MS
                    interpolator = if (focused) DecelerateInterpolator() else AccelerateInterpolator()
                    addUpdateListener {
                        lit = it.animatedValue as Float
                        val scale = 1f + (TILE_SCALE - 1f) * lit
                        view.scaleX = scale
                        view.scaleY = scale
                        paint(lit)
                    }
                    start()
                }
            }
            return { paint(lit) }
        }

        /**
         * Opens the panel over whatever is on screen, which is copied first, to frost for the panel's
         * glass (PanelFrost). NO_ANIMATION: the panel moves itself.
         */
        fun open(context: Context) {
            context.startActivity(
                Intent(context, SettingsMenuActivity::class.java)
                    .putExtra(PanelFrost.EXTRA, PanelFrost.begin(context))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            )
        }
    }
}
