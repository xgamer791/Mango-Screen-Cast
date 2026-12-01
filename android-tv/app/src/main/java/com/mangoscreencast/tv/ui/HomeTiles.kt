package com.mangoscreencast.tv.ui

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.Settings
import com.mangoscreencast.tv.apps.AppLauncher
import com.mangoscreencast.tv.apps.StreamingApp
import com.mangoscreencast.tv.apps.StreamingApps
import com.mangoscreencast.tv.ui.home.HomeGrid
import com.mangoscreencast.tv.ui.home.HomeScreenSettings
import com.mangoscreencast.tv.ui.home.WidgetCard
import com.mangoscreencast.tv.ui.home.WidgetData
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fills the Home screen's grid as Apple TV's is filled: an app icon per tile, first in Home's own order the
 * three shortcuts (News, Emulation, Asus ROG), a tile per streaming app, Mango's own pages as tvOS has its own
 * apps on Home (What to Watch, Featured Free, Live TV, Sports, Search, Streaming Store, Settings), then the
 * TV's other apps; then in the order they were moved into (Edit Home Screen, HomeOrder), a new one last. The
 * shortcuts and pages are drawn as Apple draws its own icons: a colour deepening down the icon under a white
 * glyph. OK on a tile calls its action; holding OK, its options, every tile's with Edit Home Screen and
 * Delete App. A deleted tile is left off until it's put back (the Streaming Store) or its app is installed again.
 * The Asus ROG tile's eye breathes red, as an ROG laptop's logo does (AuraEyeView).
 *
 * The widgets that are on (Weather, the Spurs: the Home Screen page) are items of the grid too, each at its size
 * on its cell (HomeScreenSettings), the apps round them. OK on one opens its page, holding OK its options.
 */
object HomeTiles {
    /** A shortcut: its name, its glyph, and its icon's colours, top to bottom. */
    enum class Shortcut(@StringRes val label: Int, @DrawableRes val icon: Int, val top: Int, val bottom: Int) {
        NEWS(R.string.shortcut_news, R.drawable.ic_tile_news, 0xFFFF6B63.toInt(), 0xFFD6262F.toInt()),
        // RetroArch's invader, on indigo.
        EMULATION(R.string.shortcut_emulation, R.drawable.ic_tile_retroarch, 0xFF8B88FF.toInt(), 0xFF4A47D4.toInt()),
        // Moonlight, the TV's game streaming from GOAT, dressed as GOAT: the ROG eye on black.
        MOONLIGHT(R.string.shortcut_moonlight, R.drawable.ic_tile_rog, 0xFF3C3C3F.toInt(), 0xFF0A0A0B.toInt()),
    }

    /** Mango's own pages, each an app on Home as tvOS's own are: its name, its glyph, its colours and its glyph's. */
    enum class Page(
        @StringRes val label: Int,
        @DrawableRes val icon: Int,
        val top: Int,
        val bottom: Int,
        val glyph: Int = Color.WHITE,
    ) {
        WHAT_TO_WATCH(R.string.menu_what_to_watch, R.drawable.ic_menu_what_to_watch, 0xFF4FA8FF.toInt(), 0xFF0A6AF0.toInt()),
        FEATURED_FREE(R.string.menu_featured_free, R.drawable.ic_menu_featured_free, 0xFF63E281.toInt(), 0xFF1EA845.toInt()),
        LIVE_TV(R.string.menu_live_tv, R.drawable.ic_menu_live_tv, 0xFFFFB84D.toInt(), 0xFFFF7A00.toInt()),
        SPORTS(R.string.menu_sports, R.drawable.ic_menu_sports, 0xFF5CD6E8.toInt(), 0xFF1798B3.toInt()),
        // Search and Settings are grey, as Apple's are; Settings's gear dark on the light grey.
        SEARCH(R.string.menu_search, R.drawable.ic_menu_search, 0xFFA7A7AD.toInt(), 0xFF68686E.toInt()),
        STORE(R.string.menu_store, R.drawable.ic_menu_store, 0xFF3BC4FF.toInt(), 0xFF1166F0.toInt()),
        SETTINGS(R.string.menu_settings, R.drawable.ic_menu_settings, 0xFFE3E3E8.toInt(), 0xFF9A9AA0.toInt(), 0xFF3A3A3E.toInt()),
    }

    /**
     * What OK on each kind of tile does, and what holding OK on it does: its options (AppOptionsActivity), given
     * the tile's key, so Edit Home Screen there lifts it; and what holding OK on a widget for three seconds does
     * (the Spurs': straight into the game), if anything.
     */
    class Actions(
        val shortcut: (Shortcut) -> Unit = {},
        val page: (Page) -> Unit = {},
        val app: (StreamingApp) -> Unit = {},
        val other: (AppLauncher.OtherApp) -> Unit = {},
        val shortcutHeld: (Shortcut, String) -> Unit = { _, _ -> },
        val pageHeld: (Page, String) -> Unit = { _, _ -> },
        val appHeld: (StreamingApp, String) -> Unit = { _, _ -> },
        val otherHeld: (AppLauncher.OtherApp, String) -> Unit = { _, _ -> },
        val widget: (HomeScreenSettings.Widget) -> Unit = {},
        val widgetHeld: (HomeScreenSettings.Widget, String) -> Unit = { _, _ -> },
        val widgetHold: (HomeScreenSettings.Widget) -> WidgetCard.Hold? = { null },
    )

    /** Each tile's key in Home's saved order: what it is, never where it is. */
    fun key(shortcut: Shortcut) = "shortcut:${shortcut.name}"
    fun key(page: Page) = "page:${page.name}"
    fun key(app: StreamingApp) = "app:${app.name}"
    fun key(other: AppLauncher.OtherApp) = "$PACKAGE_KEY${other.packageName}"

    /** The key a tile was filled with. */
    fun keyOf(tile: View): String? = tile.getTag(R.id.home_tile_key) as? String

    /** What a key is a tile of. */
    fun shortcutOf(key: String) = Shortcut.entries.firstOrNull { key(it) == key }
    fun pageOf(key: String) = Page.entries.firstOrNull { key(it) == key }
    fun streamingOf(key: String) = StreamingApps.ALL.firstOrNull { key(it) == key }
    fun packageOf(key: String) = key.removePrefix(PACKAGE_KEY).takeIf { key.startsWith(PACKAGE_KEY) }

    private const val PACKAGE_KEY = "pkg:"

    /** One of the TV's other apps: its name and its TV banner (if it has one). */
    class OtherTile(val app: AppLauncher.OtherApp, val label: CharSequence, val banner: Drawable?)

    /** The most of a tile's width a streaming app's logo takes. */
    private const val LOGO_WIDTH = 0.72f

    /** A glyph's box on an icon of Apple's own: this much of the icon's width and height. */
    private const val GLYPH_WIDTH = 0.46f
    private const val GLYPH_HEIGHT = 0.44f

    /**
     * Fills `grid`, its tiles in the `saved` order (keys), the ones not in it after in Home's own order, and
     * none of the `deleted` (Delete App); and the `widgets` that are on, where they are, each showing what
     * WidgetData has.
     */
    fun fill(
        grid: AppGrid, others: List<OtherTile>, actions: Actions, saved: List<String> = emptyList(), deleted: Set<String> = emptySet(),
        widgets: List<HomeGrid.Placed> = emptyList(),
    ) {
        val context = grid.context
        val tiles = mutableListOf<AppleTvCard>()
        for (shortcut in Shortcut.entries) {
            val key = key(shortcut)
            val glyph: (Context) -> ImageView = if (shortcut == Shortcut.MOONLIGHT) ::AuraEyeView else ::ImageView
            tiles += appleIcon(context, shortcut.top, shortcut.bottom, shortcut.icon, Color.WHITE, context.getString(shortcut.label), glyph).apply {
                setTag(R.id.home_tile_key, key)
                setOnClickListener { actions.shortcut(shortcut) }
                setOnLongClickListener { actions.shortcutHeld(shortcut, key); true }
            }
        }
        for (app in StreamingApps.ALL) {
            val key = key(app)
            tiles += card(context, app.name).apply {
                setTag(R.id.home_tile_key, key)
                setBackgroundResource(app.tile)
                addView(image(context, app.logo, LOGO_WIDTH, app.logoHeight))
                setOnClickListener { actions.app(app) }
                setOnLongClickListener { actions.appHeld(app, key); true }
            }
        }
        for (page in Page.entries) {
            val key = key(page)
            tiles += appleIcon(context, page.top, page.bottom, page.icon, page.glyph, context.getString(page.label)).apply {
                setTag(R.id.home_tile_key, key)
                setOnClickListener { actions.page(page) }
                setOnLongClickListener { actions.pageHeld(page, key); true }
            }
        }
        for (other in others) {
            val key = key(other.app)
            tiles += card(context, other.label.toString()).apply {
                setTag(R.id.home_tile_key, key)
                val banner = other.banner
                if (banner != null) {
                    // The app's own TV banner across the icon, on the colour of its edge.
                    background = ColorDrawable(edgeColour(banner))
                    addView(ImageView(context).apply {
                        setImageDrawable(banner)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                } else {
                    setBackgroundResource(R.drawable.tile_bg_dark)
                }
                setOnClickListener { actions.other(other.app) }
                setOnLongClickListener { actions.otherHeld(other.app, key); true }
            }
        }
        tiles.removeAll { keyOf(it) in deleted }
        val byKey = tiles.associateBy { keyOf(it) }
        val data = WidgetData.of(context)
        val cards = widgets.mapNotNull { placed ->
            val widget = HomeScreenSettings.Widget.of(placed.key) ?: return@mapNotNull null
            AppGrid.Widget(WidgetCard(context, widget, placed.size).apply {
                setTag(R.id.home_tile_key, widget.key)
                bind(data)
                setOnClickListener { actions.widget(widget) }
                setOnLongClickListener { actions.widgetHeld(widget, widget.key); true }
                hold = actions.widgetHold(widget)
            }, placed)
        }
        // Home's order is the apps': a widget's place is its cell.
        val order = saved.filterNot { it.startsWith(HomeScreenSettings.Widget.KEY_PREFIX) }
        grid.setTiles(HomeOrder.arrange(tiles.mapNotNull(::keyOf), order).mapNotNull(byKey::get), cards)
    }

    /** Keeps Home as it's been left (Edit Home Screen): the apps' order, and each widget's cell and size. */
    fun keep(grid: AppGrid) {
        Settings(grid.context).homeOrder = grid.tiles.mapNotNull(::keyOf)
        val widgets = HomeScreenSettings(grid.context)
        for (widget in grid.widgets) widgets.save(widget.placed)
    }

    private fun card(context: Context, name: String) = AppleTvCard(context).apply { contentDescription = name }

    /** An icon drawn as Apple draws its own: `top` deepening to `bottom` down it, under a glyph in `glyph`. */
    private fun appleIcon(
        context: Context, top: Int, bottom: Int, @DrawableRes icon: Int, glyph: Int, name: String,
        view: (Context) -> ImageView = ::ImageView,
    ) =
        card(context, name).apply {
            background = ContinuousRectDrawable().apply { gradient = intArrayOf(top, bottom) }
            addView(image(context, icon, GLYPH_WIDTH, GLYPH_HEIGHT, view).apply {
                imageTintList = ColorStateList.valueOf(glyph)
            })
        }

    /** `res` centred on an icon, as large as fits `width` and `height` of it (fractions), keeping its shape. */
    private fun image(context: Context, @DrawableRes res: Int, width: Float, height: Float, view: (Context) -> ImageView = ::ImageView): ImageView {
        val density = context.resources.displayMetrics.density
        return boxed(context, res, AppleTv.ICON_W * density * width, AppleTv.ICON_H * density * height, view)
    }

    /** `res` centred, as large as fits a `boxW` x `boxH` px box, keeping its shape. */
    private fun boxed(context: Context, @DrawableRes res: Int, boxW: Float, boxH: Float, make: (Context) -> ImageView = ::ImageView): ImageView {
        val view = make(context).apply {
            setImageResource(res)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val drawable = view.drawable
        val w = drawable?.intrinsicWidth?.toFloat()?.takeIf { it > 0 } ?: boxW
        val h = drawable?.intrinsicHeight?.toFloat()?.takeIf { it > 0 } ?: boxH
        val scale = min(boxW / w, boxH / h)
        view.layoutParams = FrameLayout.LayoutParams((w * scale).roundToInt(), (h * scale).roundToInt(), Gravity.CENTER)
        return view
    }

    // ---- Deleted tiles, as the Streaming Store shows them to put back ----

    /**
     * The packages that can be behind tile `key`: its own, its streaming app's, or its shortcut's (emulation,
     * Moonlight); none for News and Mango's pages.
     */
    fun packagesOf(key: String): List<String> =
        packageOf(key)?.let(::listOf)
            ?: streamingOf(key)?.packages
            ?: when (shortcutOf(key)) {
                Shortcut.EMULATION -> AppLauncher.EMULATION_PACKAGES
                Shortcut.MOONLIGHT -> AppLauncher.MOONLIGHT_PACKAGES
                else -> emptyList()
            }

    /** Tile `key`'s name, or null if there's no such tile now (its app has gone, and the TV didn't come with it). */
    fun name(context: Context, key: String): String? {
        shortcutOf(key)?.let { return context.getString(it.label) }
        pageOf(key)?.let { return context.getString(it.label) }
        streamingOf(key)?.let { return it.name }
        val packageName = packageOf(key) ?: return null
        return try {
            context.packageManager.getApplicationInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES)
                .loadLabel(context.packageManager).toString()
        } catch (_: Exception) {
            null
        }
    }

    /** Draws tile `key` into `frame` (`w` x `h` px) as Home draws it; false if there's no such tile now. */
    fun dress(frame: FrameLayout, key: String, w: Int, h: Int): Boolean {
        val context = frame.context
        val shortcut = shortcutOf(key)
        val page = pageOf(key)
        if (shortcut != null || page != null) {
            frame.background = ContinuousRectDrawable().apply {
                gradient = intArrayOf(shortcut?.top ?: page!!.top, shortcut?.bottom ?: page!!.bottom)
            }
            frame.addView(boxed(context, shortcut?.icon ?: page!!.icon, w * GLYPH_WIDTH, h * GLYPH_HEIGHT).apply {
                imageTintList = ColorStateList.valueOf(page?.glyph ?: Color.WHITE)
            })
            return true
        }
        streamingOf(key)?.let { app ->
            frame.setBackgroundResource(app.tile)
            frame.addView(boxed(context, app.logo, w * LOGO_WIDTH, h * app.logoHeight))
            return true
        }
        val packageName = packageOf(key) ?: return false
        val pm = context.packageManager
        val banner = try {
            pm.getApplicationInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES).let { it.loadBanner(pm) ?: it.loadIcon(pm) }
        } catch (_: Exception) {
            return false
        }
        frame.background = ColorDrawable(edgeColour(banner))
        frame.addView(ImageView(context).apply {
            setImageDrawable(banner)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        return true
    }

    /** The colour round a banner's edge (its corners, averaged), to fill the icon above and below it. */
    internal fun edgeColour(banner: Drawable): Int {
        val bitmap = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        banner.setBounds(0, 0, 32, 18)
        banner.draw(Canvas(bitmap))
        val corners = listOf(bitmap.getPixel(0, 0), bitmap.getPixel(31, 0), bitmap.getPixel(0, 17), bitmap.getPixel(31, 17))
        bitmap.recycle()
        return Color.rgb(corners.sumOf { Color.red(it) } / 4, corners.sumOf { Color.green(it) } / 4, corners.sumOf { Color.blue(it) } / 4)
    }
}
