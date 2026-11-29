package com.mangoscreencast.tv.ui.skin

import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/** The TV's screen, in px: 960 x 540 dp at 2 px a dp. */
internal const val SCREEN_W = 1920
internal const val SCREEN_H = 1080

internal fun at(left: Int, top: Int, right: Int, bottom: Int) = SkinBounds(left, top, right, bottom)

/** Words on screen: a TextView. */
internal fun words(text: String, place: SkinBounds, id: String? = null) =
    SkinNode(className = "android.widget.TextView", viewId = id, text = text, bounds = place)

/** A view that only holds others. */
internal fun box(place: SkinBounds, vararg children: SkinNode, id: String? = null, cls: String = "android.widget.FrameLayout", pkg: String? = null) =
    SkinNode(className = cls, viewId = id, bounds = place, packageName = pkg, children = children.toList())

/**
 * The trees of the TV's menus as `uiautomator dump` wrote them on the TV (src/test/resources/skin), read
 * the way the service reads the screen: a dump has every view on screen, each with its place there.
 */
internal object SkinDump {
    fun read(name: String): SkinNode {
        val stream = SkinDump::class.java.getResourceAsStream("/skin/$name") ?: error("no dump called $name")
        val document = stream.use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
        val windows = children(document.documentElement)
        return windows.singleOrNull() ?: SkinNode(bounds = at(0, 0, SCREEN_W, SCREEN_H), children = windows)
    }

    private fun children(parent: Element): List<SkinNode> {
        val found = ArrayList<SkinNode>()
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val child = nodes.item(i) as? Element ?: continue
            if (child.tagName == "node") found += node(child)
        }
        return found
    }

    private fun node(element: Element): SkinNode {
        fun said(name: String) = element.getAttribute(name).takeIf { it.isNotEmpty() }
        fun flag(name: String) = element.getAttribute(name) == "true"
        val place = Regex("\\[(-?\\d+),(-?\\d+)]\\[(-?\\d+),(-?\\d+)]").find(element.getAttribute("bounds"))
            ?.destructured?.let { (l, t, r, b) -> at(l.toInt(), t.toInt(), r.toInt(), b.toInt()) } ?: SkinBounds.NONE
        return SkinNode(
            className = element.getAttribute("class"),
            viewId = said("resource-id"),
            text = said("text"),
            description = said("content-desc"),
            bounds = place,
            focusable = flag("focusable"),
            focused = flag("focused"),
            clickable = flag("clickable"),
            checkable = flag("checkable"),
            checked = flag("checked"),
            selected = flag("selected"),
            enabled = flag("enabled"),
            packageName = said("package"),
            children = children(element),
        )
    }
}

/**
 * The TV's settings app (com.android.tv.settings) as its views are laid out, from its own layouts
 * (leanback_preference.xml, leanback_preference_category.xml, leanback_preference_fragment.xml and
 * two_panel_settings_fragment.xml, read with the REA skill), a picture of its Network & Internet screen on
 * the TV and the dumps of its Remotes & Accessories: panes 504 dp wide side by side, the first after a
 * 58 dp strip, each with its name (decor_title) over a list whose rows hold an icon, a title, a summary
 * under it and a widget. The names here stand in for the real network's.
 */
internal object TvSettingsViews {
    const val PKG = "com.android.tv.settings"

    /** The first pane's and the preview pane's places across the screen. */
    const val MAIN = 116
    const val PREVIEW = 1124

    /** A row of the pane that starts at `pane`, `top` px down: leanback_preference.xml. */
    fun row(
        pane: Int, top: Int, title: String, summary: String? = null, widget: SkinNode? = null,
        focused: Boolean = false, enabled: Boolean = true,
    ): SkinNode {
        val left = pane + 104
        val right = left + 680
        val lines = ArrayList<SkinNode>()
        lines += words(title, at(left + 144, top + (if (summary == null) 40 else 22), left + 144 + title.length * 15, top + (if (summary == null) 80 else 62)), "android:id/title")
        if (summary != null) lines += words(summary, at(left + 144, top + 66, left + 144 + summary.length * 12, top + 98), "android:id/summary")
        return SkinNode(
            className = "android.widget.LinearLayout", viewId = "$PKG:id/container", bounds = at(left, top, right, top + 120),
            focusable = true, clickable = true, focused = focused, enabled = enabled,
            children = listOf(
                box(at(left + 40, top + 20, left + 120, top + 100), SkinNode(className = "android.widget.ImageView", viewId = "android:id/icon", bounds = at(left + 40, top + 20, left + 120, top + 100)), id = "$PKG:id/icon_frame"),
                box(at(left + 144, top + 20, right - 130, top + 100), *lines.toTypedArray(), cls = "android.widget.LinearLayout"),
                box(at(right - 120, top, right - 40, top + 120), *listOfNotNull(widget).toTypedArray(), id = "android:id/widget_frame", cls = "android.widget.LinearLayout"),
            ),
        )
    }

    /** A switch in a row's widget frame; it says ON or OFF itself. */
    fun switch(pane: Int, top: Int, on: Boolean) = SkinNode(
        className = "android.widget.Switch", viewId = "android:id/switch_widget", text = if (on) "ON" else "OFF",
        bounds = at(pane + 104 + 574, top + 30, pane + 104 + 660, top + 90), checkable = true, checked = on,
    )

    fun radio(pane: Int, top: Int, on: Boolean) = SkinNode(
        className = "android.widget.RadioButton", viewId = "$PKG:id/button",
        bounds = at(pane + 104 + 574, top + 30, pane + 104 + 660, top + 90), checkable = true, checked = on,
    )

    fun checkBox(pane: Int, top: Int, on: Boolean) = SkinNode(
        className = "android.widget.CheckBox", viewId = "android:id/checkbox",
        bounds = at(pane + 104 + 574, top + 30, pane + 104 + 660, top + 90), checkable = true, checked = on,
    )

    /** A header among a pane's rows: leanback_preference_category.xml. */
    fun category(pane: Int, top: Int, title: String) =
        box(at(pane + 104, top, pane + 784, top + 66), words(title, at(pane + 144, top + 24, pane + 144 + title.length * 10, top + 48), "android:id/title"))

    /** A pane from `left` to `right`: its name over its list. leanback_preference_fragment.xml in one of the frames. */
    fun pane(left: Int, right: Int, title: String?, vararg items: SkinNode, frame: String = "frame1"): SkinNode {
        val name = listOfNotNull(title?.let { words(it, at(left + 144, 120, minOf(right, left + 144 + it.length * 34), 206), "$PKG:id/decor_title") })
        return box(
            at(left, 0, right, SCREEN_H),
            box(
                at(left, 0, right, SCREEN_H),
                box(at(left + 104, 120, right, 230), *name.toTypedArray(), id = "$PKG:id/decor_title_container", cls = "android.widget.RelativeLayout"),
                SkinNode(
                    className = "androidx.recyclerview.widget.RecyclerView", viewId = "$PKG:id/list", bounds = at(left + 104, 246, right, SCREEN_H),
                    focusable = true, children = items.toList(),
                ),
                id = "$PKG:id/main_frame", cls = "android.widget.LinearLayout",
            ),
            id = "$PKG:id/$frame",
        )
    }

    /** The whole screen: the strip, then the panes. two_panel_settings_fragment.xml. */
    fun screen(vararg panes: SkinNode): SkinNode {
        val whole = at(0, 0, SCREEN_W, SCREEN_H)
        return box(
            whole,
            box(
                whole,
                box(
                    whole,
                    box(whole, box(at(0, 0, MAIN, SCREEN_H)), *panes, id = "$PKG:id/linearlayout", cls = "android.widget.LinearLayout"),
                    id = "$PKG:id/scrollview", cls = "android.widget.HorizontalScrollView",
                ),
                id = "$PKG:id/two_panel_fragment_container", cls = "android.widget.LinearLayout",
            ),
            pkg = PKG,
        )
    }

    /** Network & Internet as it is on the TV (tv-shots/theirs/01.png): Wi-Fi with the focus, and nothing in the preview pane. */
    fun network(focus: String = "Wi-Fi", wifi: Boolean = true): SkinNode = screen(
        pane(
            MAIN, PREVIEW, "Network & Internet",
            row(MAIN, 270, "Wi-Fi", widget = switch(MAIN, 270, wifi), focused = focus == "Wi-Fi"),
            category(MAIN, 402, "Available networks"),
            row(MAIN, 494, "MangoNet", "Connected", focused = focus == "MangoNet"),
            category(MAIN, 650, "Other options"),
            row(MAIN, 720, "Quick connect", focused = focus == "Quick connect"),
            row(MAIN, 848, "Add new network", focused = focus == "Add new network"),
            row(MAIN, 976, "Scanning always available", widget = switch(MAIN, 976, true), focused = focus == "Scanning always available"),
        ),
        pane(PREVIEW, SCREEN_W, null, frame = "frame2"),
    )

    /** The settings' first page as it is on the TV, the row with the focus previewed beside it. */
    fun home(): SkinNode = screen(
        pane(
            MAIN, PREVIEW, "Settings",
            category(MAIN, 250, "General Settings"),
            row(MAIN, 320, "Channels & Inputs", "Channels, external inputs", focused = true),
            row(MAIN, 448, "Display & Sound"),
            row(MAIN, 576, "Network & Internet", "MangoNet"),
            row(MAIN, 704, "Accounts & Profiles", "someone@example.com"),
            row(MAIN, 832, "Privacy"),
            row(MAIN, 960, "Apps"),
        ),
        pane(
            PREVIEW, SCREEN_W, "Channels & Inputs",
            row(PREVIEW, 270, "Channels"),
            row(PREVIEW, 398, "External inputs"),
            row(PREVIEW, 526, "Parental Control"),
            frame = "frame2",
        ),
    )
}

/**
 * A panel as Hisense's Picture is described (com.vt.customsettings): at the right over the picture, its
 * name over capsule rows, a value with an arrow each side of it on some, and to its left a box that says
 * what the row with the focus is for. Its real tree isn't known yet; this is the shape of it.
 */
internal object HisensePanel {
    const val PKG = "com.vt.customsettings"
    val PANEL = at(1084, 0, SCREEN_W, SCREEN_H)
    val BOX = at(520, 300, 1040, 470)

    fun row(top: Int, name: String, value: String? = null, arrows: Boolean = false, focused: Boolean = false, slider: SkinRange? = null): SkinNode {
        val children = ArrayList<SkinNode>()
        children += words(name, at(1164, top + 30, 1164 + name.length * 16, top + 70), "$PKG:id/title")
        if (arrows) children += SkinNode(className = "android.widget.ImageView", viewId = "$PKG:id/start_arrow", bounds = at(1500, top + 34, 1532, top + 66))
        if (slider != null) children += SkinNode(className = "android.widget.SeekBar", viewId = "$PKG:id/slider", bounds = at(1480, top + 40, 1760, top + 60), range = slider)
        if (value != null) children += words(value, at(1560, top + 30, 1560 + value.length * 16, top + 70), "$PKG:id/tv_value")
        if (arrows) children += SkinNode(className = "android.widget.ImageView", viewId = "$PKG:id/end_arrow", bounds = at(1820, top + 34, 1852, top + 66))
        return SkinNode(
            className = "android.widget.LinearLayout", bounds = at(1124, top, 1880, top + 100), focusable = true, clickable = true,
            focused = focused, children = children,
        )
    }

    fun screen(aside: String?, vararg rows: SkinNode): SkinNode {
        val pieces = ArrayList<SkinNode>()
        if (aside != null) pieces += box(BOX, words(aside, at(550, 330, 1010, 440), "$PKG:id/description"), cls = "android.widget.LinearLayout")
        pieces += box(
            PANEL,
            words("Picture", at(1164, 70, 1360, 130), "$PKG:id/decor_title"),
            SkinNode(className = "androidx.recyclerview.widget.RecyclerView", bounds = at(1084, 170, SCREEN_W, SCREEN_H), focusable = true, children = rows.toList()),
            cls = "android.widget.LinearLayout",
        )
        return box(at(0, 0, SCREEN_W, SCREEN_H), *pieces.toTypedArray(), pkg = PKG)
    }

    fun picture(): SkinNode = screen(
        "Adjust the overall brightness of the picture.",
        row(180, "Picture Mode", "Energy Saving", arrows = true),
        row(290, "Brightness", "50", focused = true, slider = SkinRange(0f, 100f, 50f)),
        row(400, "Apply Picture Settings", "All Sources"),
    )
}
