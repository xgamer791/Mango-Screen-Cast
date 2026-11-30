package com.mangoscreencast.tv.ui.skin

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.AppGrid
import com.mangoscreencast.tv.ui.AppleTv
import com.mangoscreencast.tv.ui.ContinuousRectDrawable
import com.mangoscreencast.tv.ui.GlassInk
import com.mangoscreencast.tv.ui.GlassPageDrawable
import com.mangoscreencast.tv.ui.PanelGlassDrawable
import com.mangoscreencast.tv.ui.home.GlassTheme
import kotlin.math.roundToInt

/**
 * Where Mango's glass goes over one of the TV's own panels, so that nothing of theirs shows round it. All
 * in px, on a screen `width` by `height`.
 */
internal object SkinPlace {
    /** A panel's place: its piece of the screen, and the sides on which it runs off the screen's edge. */
    data class Panel(val rect: SkinBounds, val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean)

    /** The gear panel's own place (SettingsMenuActivity): `panelWidth` wide, in from the right, top and bottom. */
    fun gear(width: Int, height: Int, panelWidth: Int, marginEnd: Int, marginVertical: Int) =
        SkinBounds(width - marginEnd - panelWidth, marginVertical, width - marginEnd, height - marginVertical)

    /**
     * A panel over theirs at `theirs`: the gear panel's place when theirs isn't known yet; theirs, `grow`
     * bigger on every side (which covers its corners, however square, under Mango's rounder ones), and,
     * when theirs runs down the gear's side of the screen (Hisense's is the gear panel's own 272 dp, hard
     * against the right edge), at least the gear panel's place too. A side within `snap` of the screen's
     * edge runs off it.
     */
    fun panel(theirs: SkinBounds, width: Int, height: Int, gear: SkinBounds, grow: Int, snap: Int): Panel {
        var rect = if (theirs.empty) gear else theirs.grown(grow, width, height)
        val downTheSide = !gear.empty && theirs.left >= width * 0.4f && theirs.sharedAcross(gear) > 0 && theirs.height >= height * 0.5f
        if (!theirs.empty && downTheSide) rect = rect.union(gear)
        val left = rect.left <= snap
        val top = rect.top <= snap
        val right = rect.right >= width - snap
        val bottom = rect.bottom >= height - snap
        return Panel(
            SkinBounds(if (left) 0 else rect.left, if (top) 0 else rect.top, if (right) width else rect.right, if (bottom) height else rect.bottom),
            left, top, right, bottom,
        )
    }

    /**
     * A bar over theirs at `theirs`, `grow` bigger on every side and never smaller than `minWidth` by
     * `minHeight`; across the foot of the screen when theirs isn't known.
     */
    fun bar(theirs: SkinBounds, width: Int, height: Int, minWidth: Int, minHeight: Int, grow: Int): SkinBounds {
        if (theirs.empty) return SkinBounds(width / 4, height - 3 * minHeight, width - width / 4, height - 2 * minHeight)
        val grown = theirs.grown(grow, width, height)
        val wide = maxOf(grown.width, minWidth).coerceAtMost(width)
        val tall = maxOf(grown.height, minHeight).coerceAtMost(height)
        val left = (grown.left - (wide - grown.width) / 2).coerceIn(0, width - wide)
        val top = (grown.top - (tall - grown.height) / 2).coerceIn(0, height - tall)
        return SkinBounds(left, top, left + wide, top + tall)
    }
}

/**
 * One of the TV's own menus, drawn Mango's way from what was read of it ([SkinMenu]), over the TV's own,
 * which goes on working underneath. It's a picture of that menu and nothing more: it takes no keys and no
 * focus (StockMenuSkin puts it in a window that can't), and follows the menu as it's read again ([show]).
 *
 * A menu that fills the screen is a page of Settings (SettingsActivity's layout): the dock's glass over
 * Home's wallpaper, its name centred at the top, its rows on the right, and on the left a glyph on its
 * platter over what the TV's menu says beside its list. A panel is a panel of the gear's glass where
 * theirs is, at least as big, its name over its rows and what's said beside them small at its foot, or
 * in a box of glass where theirs has one. A bar with one slider is a bar of glass where theirs is, and a
 * menu whose things sit side by side is Home's own dock, its things the dock's icons, so Left and Right
 * look as they do. A
 * panel's and a bar's glass are Light or Dark as the gear panel's is (GlassTheme).
 *
 * A reading that's the same as the last changes nothing at all. Between two readings of one menu that
 * differ, only what differs is drawn again: the focus passes on tvOS's timing (SkinList). A new
 * menu comes in over the one before it, which stays whole underneath until the new one is, so the TV's
 * own never shows through.
 */
class SkinView(context: Context) : FrameLayout(context) {
    private val dp = resources.displayMetrics.density
    private val screenWidth get() = resources.displayMetrics.widthPixels
    private val screenHeight get() = resources.displayMetrics.heightPixels
    private val bold = ResourcesCompat.getFont(context, R.font.inter_display_bold)
    private val semibold = ResourcesCompat.getFont(context, R.font.inter_display_semibold)
    private val medium = ResourcesCompat.getFont(context, R.font.inter_display_medium)

    /** The scenes on screen, the one being shown last; the ones before it go as it finishes coming in. */
    private val scenes = ArrayList<Scene>()
    private var turning: ValueAnimator? = null

    /** Home's wallpaper frosted (PanelFrost.wallpaper): what a page's glass is over, and a panel's without [behind]. */
    var wallpaper: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            scenes.forEach { it.frosted() }
        }

    /** The screen as it was before the TV's menu opened, frosted (PanelFrost): what a panel's glass is over. */
    var behind: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            scenes.forEach { it.frosted() }
        }

    /**
     * What a strip's glass is over when another app is behind the TV's menu: the screen as it was before their
     * menu came, frosted. Over Home there's none, and the strip's glass is the wallpaper's, as Home's dock is.
     */
    var stripFrost: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            scenes.forEach { it.frosted() }
        }

    /**
     * A picture of what was behind the TV's menu before it came (the page of Mango's that's behind, Home mostly,
     * or the screen as it was), as it is, when one is had: what a strip puts over the TV's own strip, so its
     * dock floats on what was there as if theirs weren't.
     */
    var backdrop: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            scenes.forEach { it.laidAgain() }
        }

    /** The scene being shown. */
    internal val scene: Scene? get() = scenes.lastOrNull()

    /** How many scenes are on screen: more than one while a new menu comes in. */
    internal val sceneCount get() = scenes.size

    /** The menu it shows. */
    val menu: SkinMenu? get() = scene?.menu

    init {
        // Nothing of it is for any accessibility service, Mango's own least of all: it would read its own picture.
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        isFocusable = false
    }

    /** The glass alone, laid out as `layout` (over `bounds`, where theirs is known to be), before the TV's menu is there to be read. */
    fun expect(layout: SkinMenu.Layout, bounds: SkinBounds = SkinBounds.NONE) = show(SkinMenu("", emptyList(), "", layout, bounds))

    /** Shows `menu`: in place if it's the menu that's up, changed; else as a new one, which comes in over it. */
    fun show(menu: SkinMenu) {
        val current = scene
        // The menu is read again whenever anything of theirs stirs, and twice a second besides: the same menu is nothing to do.
        if (current != null && current.menu == menu) return
        if (current != null && current.takes(menu)) {
            current.bind(menu, glide = true)
            return
        }
        val next = when (menu.layout) {
            SkinMenu.Layout.PAGE -> Page()
            SkinMenu.Layout.PANEL -> Panel()
            SkinMenu.Layout.STRIP -> Strip()
            SkinMenu.Layout.BAR -> Bar()
        }
        next.bind(menu, glide = false)
        addView(next.root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        scenes += next
        turning?.cancel()
        // The first is there at once: it's what hides the TV's own menu.
        if (current == null) return settle()
        next.root.alpha = 0f
        turning = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = TURN_MS
            interpolator = AppleTv.FOCUS_CURVE
            addUpdateListener { next.root.alpha = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (scene === next) settle()
                }
            })
            start()
        }
    }

    /** The scene being shown is all there: the ones under it go. */
    private fun settle() {
        val last = scene ?: return
        last.root.alpha = 1f
        while (scenes.size > 1) removeView(scenes.removeAt(0).root)
    }

    override fun onDetachedFromWindow() {
        turning?.cancel()
        super.onDetachedFromWindow()
    }

    private fun px(dimen: Int) = resources.getDimensionPixelSize(dimen)

    /**
     * The ink for a panel's glass over the piece of `frost` at `rect`: as the gear's panel takes its own. Dark glass
     * (GlassTheme, which PanelGlassDrawable draws as a smoked veil over the frost) is written on in white,
     * whatever's behind it.
     */
    private fun panelInk(frost: Bitmap?, rect: SkinBounds?): GlassInk {
        if (GlassTheme.dark(context)) return GlassInk.WHITE
        if (rect == null) return GlassInk.over(frost)
        val width = screenWidth.toFloat()
        val height = screenHeight.toFloat()
        return GlassInk.over(frost, rect.left / width, rect.top / height, rect.right / width, rect.bottom / height)
    }

    private fun words(size: Float, face: android.graphics.Typeface?, lines: Int = 1) = TextView(context).apply {
        typeface = face
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        includeFontPadding = false
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
    }

    /** The glyph beside a page's list, one of Lucide's, picked by what the page is called; the TV's settings' own otherwise. */
    private fun glyphFor(title: String): Int {
        val name = title.lowercase()
        return GLYPHS.firstOrNull { (keys, _) -> keys.any { it in name } }?.second ?: R.drawable.ic_panel_all_settings
    }

    /** One menu on screen: its views, and how it takes the menu as it changes. */
    internal abstract inner class Scene(val layout: SkinMenu.Layout) {
        val root = FrameLayout(context)

        /** The menu it shows, and the ink of its glass. */
        var menu: SkinMenu? = null
            protected set
        var ink = GlassInk.WHITE
            protected set

        /** Its name and its list, where it has them; what it says beside or under its list; and its glass. */
        open val heading: TextView? = null
        open val list: SkinList? = null
        open val about: TextView? = null
        abstract val glassView: View

        /** A page's glyph on its platter; a panel's box of what's said beside its rows; a bar's track. */
        open val art: View? = null
        open val card: View? = null
        open val track: SkinTrack? = null

        /** A strip's tiles, and what's put where the TV's own strip is: Home's picture of that piece of the screen, over Home. */
        open val strip: SkinStrip? = null
        open val shade: View? = null

        /** Whether `menu` is this menu, changed, and not another. */
        open fun takes(menu: SkinMenu) = menu.layout == layout && menu.title == this.menu?.title

        abstract fun bind(menu: SkinMenu, glide: Boolean)

        /** The frost under its glass came or changed: its glass, and the ink that shows on it. */
        abstract fun frosted()

        /** What's behind the TV's menu is known now, or isn't any more: a scene that's laid out by that lays itself out again. */
        open fun laidAgain() {}
    }

    /** A menu that fills the screen: a page of Settings (res/layout/activity_settings.xml's numbers). */
    private inner class Page : Scene(SkinMenu.Layout.PAGE) {
        private val glass = GlassPageDrawable()
        override val heading = words(AppleTv.TITLE_2, bold).apply { letterSpacing = -0.005f }
        override val list = SkinList(context, SkinStyle.PAGE)
        override val about = words(AppleTv.BODY, medium, lines = 9).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setLineSpacing(0f, 1.12f)
        }
        override val art = FrameLayout(context)
        private val artIcon = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        private val artPlatter = ContinuousRectDrawable(ink.platter, ART_RADIUS * dp).apply {
            rimWidth = dp
            rimColor = ART_RIM
        }
        override val glassView: View get() = root

        init {
            root.background = glass
            art.background = artPlatter
            art.addView(artIcon, FrameLayout.LayoutParams((96 * dp).roundToInt(), (96 * dp).roundToInt(), Gravity.CENTER))
            root.addView(heading, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = (29 * dp).roundToInt()
            })
            // The preview column: the glyph on its platter, and under it what's said beside the list.
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(art, LinearLayout.LayoutParams((ART_W * dp).roundToInt(), (ART_H * dp).roundToInt()))
                addView(about, LinearLayout.LayoutParams((375 * dp).roundToInt(), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (17 * dp).roundToInt()
                })
            }
            root.addView(column, FrameLayout.LayoutParams((435 * dp).roundToInt(), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = (45 * dp).roundToInt()
                topMargin = (131 * dp).roundToInt()
            })
            // The list: its rows 380 dp wide and 50 dp in from the right edge, the first 77 dp down.
            root.addView(list, FrameLayout.LayoutParams((428 * dp).roundToInt(), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT).apply {
                topMargin = (66 * dp).roundToInt()
                rightMargin = (26 * dp).roundToInt()
            })
            frosted()
        }

        override fun bind(menu: SkinMenu, glide: Boolean) {
            this.menu = menu
            heading.text = menu.title
            about.text = menu.aside
            artIcon.setImageResource(glyphFor(menu.title))
            list.show(menu.items, (ROWS_W * dp).roundToInt(), glide)
        }

        override fun frosted() {
            glass.frost = wallpaper
            ink = GlassInk.over(wallpaper)
            for (text in listOf(heading, about)) {
                text.setTextColor(ink.content)
                ink.shade(text)
            }
            artPlatter.color = ink.platter
            artIcon.imageTintList = ColorStateList.valueOf(ink.content)
            list.ink = ink
        }
    }

    /**
     * A menu that's a panel: the gear panel's glass where theirs is, its name over its rows (as the gear
     * panel's Sleep timer page has them), and what's said beside the rows at its foot, or in a box of
     * glass of its own where the TV's menu has one.
     */
    private inner class Panel : Scene(SkinMenu.Layout.PANEL) {
        private val radius = resources.getDimension(R.dimen.panel_corner_radius)
        private val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        private val glass = PanelGlassDrawable(panel, radius)
        override val heading = words(16f, medium).apply { gravity = Gravity.CENTER }
        override val list = SkinList(context, SkinStyle.PANEL)
        private val foot = words(AppleTv.CAPTION_2, medium, lines = 5).apply { setLineSpacing(0f, 1.15f) }
        override val card = FrameLayout(context)
        private val cardGlass = PanelGlassDrawable(card, CARD_RADIUS * dp)
        private val cardWords = words(AppleTv.CAPTION_1, medium, lines = 8).apply { setLineSpacing(0f, 1.15f) }
        private var place: SkinPlace.Panel? = null
        private var boxed = false
        override val about: TextView get() = if (boxed) cardWords else foot
        override val glassView: View get() = panel

        init {
            val inset = px(R.dimen.panel_inset)
            panel.background = glass
            panel.clipToOutline = true
            panel.elevation = resources.getDimension(R.dimen.panel_elevation)
            panel.addView(heading, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (16 * dp).roundToInt()
                leftMargin = inset
                rightMargin = inset
            })
            panel.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = (10 * dp).roundToInt()
            })
            panel.addView(foot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = inset + (SkinStyle.PANEL.inset * dp).roundToInt()
                rightMargin = inset + (SkinStyle.PANEL.inset * dp).roundToInt()
                bottomMargin = (16 * dp).roundToInt()
            })
            card.background = cardGlass
            card.clipToOutline = true
            card.elevation = resources.getDimension(R.dimen.panel_elevation) / 2f
            val pad = (12 * dp).roundToInt()
            card.setPadding(pad, pad, pad, pad)
            card.addView(cardWords, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL))
            root.addView(card, FrameLayout.LayoutParams(0, 0))
            root.addView(panel, FrameLayout.LayoutParams(0, 0))
        }

        override fun bind(menu: SkinMenu, glide: Boolean) {
            this.menu = menu
            val width = screenWidth
            val height = screenHeight
            val grow = (GROW * dp).roundToInt()
            val gear = SkinPlace.gear(width, height, px(R.dimen.panel_width), px(R.dimen.panel_margin_end), px(R.dimen.panel_margin_vertical))
            val next = SkinPlace.panel(menu.bounds, width, height, gear, grow, (SNAP * dp).roundToInt())
            val moved = next != place
            if (moved) {
                place = next
                // A side that runs off the screen's edge runs off it by a corner, so no corner shows there.
                val out = radius.roundToInt()
                val left = if (next.left) out else 0
                val top = if (next.top) out else 0
                val right = if (next.right) out else 0
                val bottom = if (next.bottom) out else 0
                panel.layoutParams = FrameLayout.LayoutParams(next.rect.width + left + right, next.rect.height + top + bottom, Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = next.rect.left - left
                    topMargin = next.rect.top - top
                }
                panel.setPadding(left, top, right, bottom)
            }
            // What's said beside the rows: in a box of glass where theirs is a box of its own, else at the panel's foot.
            val box = menu.asideBounds?.takeIf { menu.aside.isNotEmpty() }?.grown(grow, width, height)
            boxed = box != null
            if (box != null) {
                val params = card.layoutParams as FrameLayout.LayoutParams
                if (params.width != box.width || params.height != box.height || params.leftMargin != box.left || params.topMargin != box.top) {
                    card.layoutParams = FrameLayout.LayoutParams(box.width, box.height, Gravity.TOP or Gravity.LEFT).apply {
                        leftMargin = box.left
                        topMargin = box.top
                    }
                }
                cardWords.text = menu.aside
            }
            card.visibility = if (boxed) View.VISIBLE else View.GONE
            foot.text = if (boxed) "" else menu.aside
            foot.visibility = if (boxed || menu.aside.isEmpty()) View.GONE else View.VISIBLE
            heading.text = menu.title
            heading.visibility = if (menu.title.isEmpty()) View.GONE else View.VISIBLE
            frosted()
            list.show(menu.items, next.rect.width - 2 * (SkinStyle.PANEL.side * dp).roundToInt(), glide && !moved)
        }

        override fun frosted() {
            val frost = behind ?: wallpaper
            glass.frost = frost
            cardGlass.frost = frost
            ink = panelInk(frost, place?.rect)
            heading.setTextColor(ink.content)
            ink.shade(heading)
            foot.setTextColor(ink.secondary)
            ink.shade(foot)
            list.ink = ink
            // The box is glass over its own piece of the screen.
            val boxInk = menu?.asideBounds?.let { panelInk(frost, it) } ?: ink
            cardWords.setTextColor(boxInk.content)
            boxInk.shade(cardWords)
            panel.invalidate()
            card.invalidate()
        }
    }

    /**
     * A menu whose things sit side by side (Hisense's quick menu): Home's own dock. The bar is the dock's place,
     * size and glass to the dp (AppleTv's numbers, as AppGrid lays the dock out), so over Home it sits exactly
     * on Home's dock and hides it, and its glass is the wallpaper frosted as the dock's is ([wallpaper]); over
     * another app, the screen as it was before their menu came ([stripFrost]), or the wallpaper. Its tiles are
     * the dock's icons: square, as tall as them, coloured by their glyphs, spread across the dock and lifting
     * with the focus as an icon does (SkinStrip). Everything on it is white; only the focused tile has a name,
     * under it where Home writes the focused app's, with what it's set to after it. What the TV's menu says of
     * itself (its hint) isn't drawn.
     *
     * The TV's own strip is under it, and is hidden without anything dark being added: where it is, the page
     * that's behind (Home, mostly) or the screen as it was before ([backdrop]), as it is, so the dock floats
     * on what was there. With no picture to be had, the glass is one sheet over all of their strip, its rim
     * along its top, with the same tiles where the dock's icons are.
     */
    private inner class Strip : Scene(SkinMenu.Layout.STRIP) {
        private val bar = View(context)
        private val glass = PanelGlassDrawable(bar, AppleTv.DOCK_RADIUS * dp)
        override val strip = SkinStrip(context)
        private val under = View(context)
        private val name = TextView(context).apply {
            // As Home writes the focused app's name (AppGrid.title).
            typeface = medium
            setTextSize(TypedValue.COMPLEX_UNIT_SP, AppleTv.CALLOUT)
            setTextColor(NAME)
            setShadowLayer(4 * dp, 0f, 1 * dp, NAME_SHADOW)
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_HORIZONTAL
            alpha = 0f
        }
        private var named: SkinItem.Row? = null
        private var theirs: SkinBounds? = null
        private var over: Bitmap? = null
        override val heading: TextView get() = name
        override val glassView: View get() = bar
        override val shade: View get() = under

        init {
            // A lit tile's growth and shadow, and the name, go beyond the dock.
            root.clipChildren = false
            root.addView(under, FrameLayout.LayoutParams(0, 0))
            bar.background = glass
            root.addView(bar, FrameLayout.LayoutParams(0, 0))
            root.addView(strip, FrameLayout.LayoutParams(0, 0))
            root.addView(name, FrameLayout.LayoutParams((NAME_WIDTH * dp).roundToInt(), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT))
            strip.moved = ::placeName
            ink = GlassInk.WHITE
            // Where Home's dock's icons are: inside its padding, along its row.
            strip.layoutParams = FrameLayout.LayoutParams(
                screenWidth - 2 * (AppleTv.SIDE * dp).roundToInt(), (AppleTv.ICON_H * dp).roundToInt(), Gravity.TOP or Gravity.LEFT,
            ).apply {
                leftMargin = (AppleTv.SIDE * dp).roundToInt()
                topMargin = (AppleTv.DOCK_ROW_TOP * dp).roundToInt()
            }
        }

        /** A strip is a strip, whatever its hint says now: its tiles are followed in place. */
        override fun takes(menu: SkinMenu) = menu.layout == layout

        override fun laidAgain() {
            val shown = menu ?: return
            theirs = null
            bind(shown, glide = false)
        }

        override fun bind(menu: SkinMenu, glide: Boolean) {
            this.menu = menu
            val box = menu.bounds
            val picture = backdrop
            if (box != theirs || picture !== over) {
                theirs = box
                over = picture
                val dock = dockPlace()
                val place = if (box.empty || picture != null) {
                    SkinPlace.Panel(dock, left = false, top = false, right = false, bottom = false)
                } else {
                    // One sheet of the glass over all of theirs and the dock, off the screen's edges it reaches.
                    SkinPlace.panel(box.union(dock), screenWidth, screenHeight, SkinBounds.NONE, (GROW * dp).roundToInt(), (SNAP * dp).roundToInt())
                }
                // A side that runs off the screen's edge runs off it by a corner, so no corner shows there.
                val out = (AppleTv.DOCK_RADIUS * dp).roundToInt()
                val left = if (place.left) out else 0
                val top = if (place.top) out else 0
                val right = if (place.right) out else 0
                val bottom = if (place.bottom) out else 0
                bar.layoutParams = FrameLayout.LayoutParams(place.rect.width + left + right, place.rect.height + top + bottom, Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = place.rect.left - left
                    topMargin = place.rect.top - top
                }
                // Where theirs is: what was there before it came, when that's known.
                under.visibility = if (box.empty) View.GONE else View.VISIBLE
                under.background = if (picture != null && !box.empty) ScreenPiece(picture, box, screenWidth, screenHeight) else null
                if (!box.empty) {
                    under.layoutParams = FrameLayout.LayoutParams(box.width, box.height, Gravity.TOP or Gravity.LEFT).apply {
                        leftMargin = box.left
                        topMargin = box.top
                    }
                }
            }
            frosted()
            strip.show(menu.rows, glide)
            nameFocused(glide)
        }

        /** The dock's place on the screen, as AppGrid lays Home's dock out at rest. */
        private fun dockPlace(): SkinBounds {
            val side = ((AppleTv.SIDE - AppleTv.DOCK_PADDING) * dp).roundToInt()
            val top = ((AppleTv.DOCK_ROW_TOP - AppleTv.DOCK_PADDING) * dp).roundToInt()
            return SkinBounds(side, top, screenWidth - side, top + ((AppleTv.ICON_H + 2 * AppleTv.DOCK_PADDING) * dp).roundToInt())
        }

        /** The focused tile's name, and what it's set to after it; faded in as Home fades in an app's. */
        private fun nameFocused(glide: Boolean) {
            val row = strip.focused?.row
            if (row?.name == named?.name && row?.value == named?.value && row?.second == named?.second) return placeName()
            named = row
            name.animate().cancel()
            if (row == null) {
                name.alpha = 0f
                return
            }
            val set = row.value.ifEmpty { row.second }
            name.text = if (set.isEmpty()) row.name else SpannableString(row.name + "  " + set).apply {
                setSpan(ForegroundColorSpan(VALUE), row.name.length + 2, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            placeName()
            if (!glide) {
                name.alpha = 1f
                return
            }
            name.alpha = 0f
            name.animate().alpha(1f).setStartDelay(AppGrid.TITLE_DELAY_MS).setDuration(AppleTv.FOCUS_IN_MS).start()
        }

        /** Puts the name under the focused tile, where Home puts the focused app's: 9 dp under its focused size. */
        private fun placeName() {
            val tile = strip.focused ?: return
            val params = name.layoutParams as FrameLayout.LayoutParams
            val cx = strip.left + (tile.left + tile.right) / 2f + tile.translationX
            val left = (cx - NAME_WIDTH * dp / 2f).roundToInt()
            val top = (strip.top + tile.top + tile.height / 2f + (AppleTv.ICON_FOCUSED_H / 2f + AppGrid.TITLE_GAP) * dp).roundToInt()
            if (params.leftMargin == left && params.topMargin == top) return
            params.leftMargin = left
            params.topMargin = top
            name.layoutParams = params
        }

        override fun frosted() {
            glass.frost = stripFrost ?: wallpaper
            // White, always: the dock's icons and names are, whatever's behind.
            ink = GlassInk.WHITE
            bar.invalidate()
        }
    }

    /** The piece of a picture of the whole screen that's at `place`, drawn where it was. */
    private class ScreenPiece(private val picture: Bitmap, private val place: SkinBounds, private val width: Int, private val height: Int) : Drawable() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val from = Rect()

        override fun draw(canvas: Canvas) {
            if (picture.isRecycled || width <= 0 || height <= 0) return
            from.set(
                place.left * picture.width / width, place.top * picture.height / height,
                place.right * picture.width / width, place.bottom * picture.height / height,
            )
            canvas.drawBitmap(picture, from, bounds, paint)
        }

        override fun setAlpha(alpha: Int) {}

        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }

    /** A menu that's a bar with one row in it, a slider mostly: a bar of the gear panel's glass where theirs is. */    /** A menu that's a bar with one row in it, a slider mostly: a bar of the gear panel's glass where theirs is. */    /** A menu that's a bar with one row in it, a slider mostly: a bar of the gear panel's glass where theirs is. */
    private inner class Bar : Scene(SkinMenu.Layout.BAR) {
        private val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        private var glass: PanelGlassDrawable? = null
        private var place: SkinBounds? = null
        override val heading = words(SkinStyle.PANEL.text, semibold)
        override val about = words(SkinStyle.PANEL.text, medium)
        override val track = SkinTrack(context)
        override val glassView: View get() = bar

        init {
            val pad = (BAR_INSET * dp).roundToInt()
            bar.setPadding(pad, 0, pad, 0)
            bar.clipToOutline = true
            bar.elevation = resources.getDimension(R.dimen.panel_elevation)
            bar.addView(heading, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            bar.addView(track, LinearLayout.LayoutParams(0, (12 * dp).roundToInt(), 1f).apply {
                leftMargin = (14 * dp).roundToInt()
                rightMargin = (14 * dp).roundToInt()
            })
            bar.addView(about, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            root.addView(bar, FrameLayout.LayoutParams(0, 0))
        }

        /** A bar is a bar, whatever it's setting: the next value's takes the place of the last's. */
        override fun takes(menu: SkinMenu) = menu.layout == layout

        override fun bind(menu: SkinMenu, glide: Boolean) {
            this.menu = menu
            val next = SkinPlace.bar(
                menu.bounds, screenWidth, screenHeight, (BAR_MIN_W * dp).roundToInt(), (BAR_MIN_H * dp).roundToInt(), (GROW * dp).roundToInt(),
            )
            val moved = next != place
            if (moved) {
                place = next
                bar.layoutParams = FrameLayout.LayoutParams(next.width, next.height, Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = next.left
                    topMargin = next.top
                }
                heading.maxWidth = next.width / 2
                // Its corners: the gear panel's, or a capsule's if it isn't tall enough for them.
                val radius = minOf(resources.getDimension(R.dimen.panel_corner_radius), next.height / 2f)
                glass = PanelGlassDrawable(bar, radius).also { bar.background = it }
                frosted()
            }
            val row = menu.rows.firstOrNull()
            heading.text = row?.name.orEmpty()
            about.text = when {
                row == null -> ""
                row.kind == SkinItem.Kind.SWITCH -> context.getString(if (row.on) R.string.on else R.string.off)
                else -> row.value.ifEmpty { row.second }
            }
            val fraction = row?.fraction
            track.visibility = if (fraction == null) View.INVISIBLE else View.VISIBLE
            if (fraction != null) track.moveTo(fraction, glide && !moved)
        }

        override fun frosted() {
            val frost = behind ?: wallpaper
            glass?.frost = frost
            ink = panelInk(frost, place)
            heading.setTextColor(ink.content)
            about.setTextColor(ink.secondary)
            ink.shade(heading)
            ink.shade(about)
            track.fillColor = ink.content
            track.trackColor = ink.faint
            bar.invalidate()
        }
    }

    companion object {
        /** A new menu comes in over the one before it in 180 ms. */
        const val TURN_MS = 180L

        /** A page's rows are 380 dp wide (tvOS's 760 pt). */
        const val ROWS_W = 380f

        /** The glyph's platter beside a page's list, as Settings': 218 by 210 dp, its corners and its rim (white at 28%). */
        const val ART_W = 218f
        const val ART_H = 210f
        const val ART_RADIUS = 48f
        const val ART_RIM = 0x47FFFFFF

        /**
         * Mango's glass is 6 dp bigger on every side than what of theirs it covers: its corners are rounder
         * than theirs may be, and that much covers a square corner under the gear panel's 28.5 dp one.
         * A side within 2 dp of the screen's edge runs off it.
         */
        const val GROW = 6f
        const val SNAP = 2f

        /** The box of what's said beside a panel's rows: a module's corners (tvOS's 33 pt). */
        const val CARD_RADIUS = AppleTv.CELL_RADIUS

        /** A strip's focused tile's name: white, on the shadow Home's names have (black at 35%), what it's set to white at 72%. */
        const val NAME = 0xFFFFFFFF.toInt()

        /** The focused tile's name and value: wider than Home's app names (AppGrid.TITLE_WIDTH), so a value fits whole. */
        const val NAME_WIDTH = 320f
        const val NAME_SHADOW = 0x59000000
        const val VALUE = 0xB8FFFFFF.toInt()

        /** A bar: never smaller than 280 by 44 dp, its words 18 dp in from its ends. */
        const val BAR_MIN_W = 280f
        const val BAR_MIN_H = 44f
        const val BAR_INSET = 18f

        /**
         * The glyph for a page, by a word of its English name; the TV's settings in another language, and
         * any page not here, have the settings' own glyph.
         */
        private val GLYPHS: List<Pair<List<String>, Int>> = listOf(
            listOf("network", "wi-fi", "internet") to R.drawable.ic_panel_wifi,
            listOf("picture", "display", "screen") to R.drawable.ic_panel_picture,
            listOf("sound", "audio") to R.drawable.ic_panel_sound,
            listOf("input", "channel") to R.drawable.ic_panel_inputs,
            listOf("account", "profile") to R.drawable.ic_panel_account,
            listOf("privacy") to R.drawable.ic_lucide_shield,
            listOf("accessib") to R.drawable.ic_panel_accessibility,
            listOf("remote", "bluetooth", "accessor") to R.drawable.ic_panel_bluetooth,
            listOf("help", "feedback") to R.drawable.ic_panel_help,
            listOf("about") to R.drawable.ic_lucide_info,
            listOf("apps") to R.drawable.ic_lucide_layout_grid,
            listOf("system") to R.drawable.ic_lucide_tv_minimal,
        )
    }
}
