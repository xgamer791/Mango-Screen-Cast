package com.mangoscreencast.tv.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.Interpolator
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.apps.AppLauncher
import com.mangoscreencast.tv.apps.StreamingApp
import com.mangoscreencast.tv.apps.StreamingApps
import kotlin.math.roundToInt

/**
 * An app's options, which Google TV's home screen gave on holding OK on an app
 * (and a Roku gives on its * button), and which Home lost when Mango took the
 * launcher's place. Holding OK on a tile of Home's wall opens them, on the gear
 * panel's card (SettingsMenuActivity): its colours, corners and place, its slide
 * in and out, and its tiles' light and growth on the row with the focus.
 *
 * In it: the app's icon, name and version, then Open, App info (the TV's own
 * screen for the app: force stop, storage and cache, notifications, permissions)
 * and Uninstall, through the TV's own uninstaller, which asks first. An app the TV
 * came with has Uninstall updates once it's been updated, and no Uninstall before.
 * A streaming app the TV doesn't have gets Install, its app store page, instead.
 */
class AppOptionsActivity : Activity() {
    private lateinit var panel: View
    private lateinit var scrim: View
    private lateinit var rows: LinearLayout
    private var closing = false
    private var motion: ValueAnimator? = null
    private val opener by lazy { Opener(this) }

    private val dp get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_options)
        panel = findViewById(R.id.options_panel)
        scrim = findViewById(R.id.options_scrim)
        rows = findViewById(R.id.options_rows)
        panel.clipToOutline = true
        // The app went between its tile being filled and now.
        if (!fill()) return finishNow()
        panel.alpha = 0f
        panel.translationX = resources.getDimension(R.dimen.panel_width) + resources.getDimension(R.dimen.panel_margin_end)
        scrim.alpha = 0f
        rows.getChildAt(0)?.requestFocus()
        open()
    }

    override fun onDestroy() {
        motion?.cancel()
        super.onDestroy()
    }

    @Deprecated("Back closes the panel, as it closes the gear's")
    override fun onBackPressed() = close()

    // ---- What's in it ----

    /** The app's head and its rows; false if the TV no longer has it. */
    private fun fill(): Boolean {
        val streaming = intent.getStringExtra(EXTRA_STREAMING_APP)?.let { name -> StreamingApps.ALL.firstOrNull { it.name == name } }
        val packageName = streaming?.let { (opener.launcher.entry(it) as? AppLauncher.Entry.Installed)?.packageName }
            ?: intent.getStringExtra(EXTRA_PACKAGE)
        if (packageName == null) {
            // A streaming app this TV doesn't have: its store page, as OK on its tile opens.
            if (streaming == null) return false
            head(streaming.name, null, getString(R.string.options_not_installed))
            addRow(R.drawable.ic_lucide_download, getString(R.string.options_install)) {
                opener.app(streaming)
                finishNow()
            }
            return true
        }
        val info = try {
            packageManager.getPackageInfo(packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return false
        }
        val app = info.applicationInfo ?: return false
        val name = app.loadLabel(packageManager)
        head(name, app.loadIcon(packageManager), info.versionName?.let { getString(R.string.options_version, it) })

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
        if (!builtIn || updated) {
            val uninstall = getString(if (builtIn) R.string.options_uninstall_updates else R.string.options_uninstall)
            addRow(R.drawable.ic_lucide_trash, uninstall) {
                launch(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null)), uninstall)
            }
        }
        return true
    }

    /** The app's icon (on rounded corners), its name, and a line under it. */
    private fun head(name: CharSequence, icon: Drawable?, line: String?) {
        findViewById<TextView>(R.id.options_name).text = name
        findViewById<TextView>(R.id.options_line).apply {
            text = line
            visibility = if (line == null) View.GONE else View.VISIBLE
        }
        val view = findViewById<ImageView>(R.id.options_icon)
        if (icon == null) {
            view.visibility = View.GONE
            return
        }
        view.setImageDrawable(icon)
        val radius = ICON_RADIUS_DP * dp
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        view.clipToOutline = true
    }

    /** A row as wide as the panel: its Lucide icon, its name and a line under it, lit as the gear panel's tiles are. */
    private fun addRow(icon: Int, name: String, line: String? = null, choose: () -> Unit) {
        val background = GradientDrawable().apply {
            cornerRadius = resources.getDimension(R.dimen.panel_tile_radius)
            setColor(getColor(R.color.panel_tile))
        }
        val image = ImageView(this).apply {
            setImageResource(icon)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val label = text(name, 14f)
        val under = line?.let { text(it, 10f).apply { alpha = 0.72f } }
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            if (under != null) {
                addView(under, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (4 * dp).roundToInt()
                })
            }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((16 * dp).roundToInt(), 0, (12 * dp).roundToInt(), 0)
            this.background = background
            isFocusable = true
            contentDescription = listOfNotNull(name, line).joinToString(". ")
            addView(image, LinearLayout.LayoutParams((20 * dp).roundToInt(), (20 * dp).roundToInt()))
            addView(words, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (12 * dp).roundToInt()
            })
            setOnClickListener { choose() }
        }
        val evaluator = ArgbEvaluator()
        val rest = getColor(R.color.panel_tile)
        val lit = getColor(R.color.panel_tile_focused)
        val content = getColor(R.color.panel_content)
        val textLit = getColor(R.color.panel_content_focused)
        val iconLit = getColor(R.color.panel_icon_focused)
        SettingsMenuActivity.focusMotion(row) { f ->
            background.setColor(evaluator.evaluate(f, rest, lit) as Int)
            val c = evaluator.evaluate(f, content, textLit) as Int
            label.setTextColor(c)
            under?.setTextColor(c)
            image.imageTintList = ColorStateList.valueOf(evaluator.evaluate(f, content, iconLit) as Int)
        }
        val gap = if (rows.childCount > 0) resources.getDimensionPixelSize(R.dimen.panel_tile_gap) else 0
        rows.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, resources.getDimensionPixelSize(R.dimen.panel_tile_height)).apply {
            topMargin = gap
        })
    }

    private fun text(text: String, size: Float) = TextView(this).apply {
        this.text = text
        typeface = ResourcesCompat.getFont(this@AppOptionsActivity, R.font.geist_medium)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(getColor(R.color.panel_content))
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Opens the app or the TV's screen for it, and the panel goes; says so if the TV can't. */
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

    // ---- The slide, as the gear's panel's ----

    /** In from beyond the right edge while its opacity goes to 1 and what's behind dims. */
    private fun open() {
        val fromX = panel.translationX
        animate(SettingsMenuActivity.OPEN_MS, SettingsMenuActivity.OPEN_CURVE) { f ->
            panel.translationX = fromX * (1f - f)
            panel.alpha = f
            scrim.alpha = SettingsMenuActivity.DIM * f
        }
    }

    /** Its own width to the right while it fades out, and the dim goes evenly over the same time. */
    private fun close() {
        if (closing) return
        closing = true
        val fromX = panel.translationX
        val toX = resources.getDimension(R.dimen.panel_width)
        val fromAlpha = panel.alpha
        val fromDim = scrim.alpha
        animate(SettingsMenuActivity.CLOSE_MS, LinearInterpolator(), done = ::finishNow) { t ->
            val f = SettingsMenuActivity.CLOSE_CURVE.getInterpolation(t)
            panel.translationX = fromX + (toX - fromX) * f
            panel.alpha = fromAlpha * (1f - f)
            scrim.alpha = fromDim * (1f - t)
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

        /** The icon's corners, as round to the eye as the panel's. */
        private const val ICON_RADIUS_DP = 10f

        /** The options of the app `packageName`. */
        fun open(context: Context, packageName: String) =
            start(context, Intent(context, AppOptionsActivity::class.java).putExtra(EXTRA_PACKAGE, packageName))

        /** A streaming app's options: the copy the TV has, or Install when it has none. */
        fun open(context: Context, app: StreamingApp) =
            start(context, Intent(context, AppOptionsActivity::class.java).putExtra(EXTRA_STREAMING_APP, app.name))

        /** Over Home, in its task. NO_ANIMATION: the panel moves itself. */
        private fun start(context: Context, intent: Intent) =
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }
}
