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
 * Hisense's menus (com.vt.customsettings) as its own layouts lay them out, read from its APK with the REA
 * skill (leanback_settings_fragment, onepanel_preference_fragment, onepanel_preference and its _for_picker
 * and _for_progress with their widgets, onepanel_popup_layout, island_preference_fragment and
 * bottom_settings_fragment): a pane 272 dp wide down the right edge, its name over rows that hold a title,
 * a summary and a widget, as Android's do; a row whose value is picked has it under its name between a
 * glyph at each end; a row with a number has it at the end of its name's line and a bar under it; and
 * what the row with the focus is for is a tip 205 dp wide beside the pane, in a window of its own. They
 * haven't been seen on the TV yet: the places here are worked out from the layouts' sizes.
 */
internal object HisensePanel {
    const val PKG = "com.vt.customsettings"

    /** The pane, and the tip beside it. */
    val PANEL = at(1376, 0, SCREEN_W, SCREEN_H)
    val BOX = at(940, 300, 1350, 520)

    private val whole = at(0, 0, SCREEN_W, SCREEN_H)

    private fun said(text: String, place: SkinBounds, id: String) = words(text, place, "$PKG:id/$id")

    private fun glyph(id: String, place: SkinBounds) = SkinNode(className = "android.widget.ImageView", viewId = "$PKG:id/$id", bounds = place)

    private fun container(top: Int, tall: Int, focused: Boolean, vararg children: SkinNode) = SkinNode(
        className = "android.widget.LinearLayout", viewId = "$PKG:id/container", bounds = at(1392, top, 1904, top + tall),
        focusable = true, clickable = true, focused = focused, children = children.toList(),
    )

    /** A plain row, its summary under its name: onepanel_preference.xml. */
    fun row(top: Int, name: String, summary: String? = null, focused: Boolean = false) = container(
        top, 96, focused,
        box(
            at(1424, top + 12, 1872, top + 84),
            *listOfNotNull(
                said(name, at(1424, top + 14, 1424 + name.length * 14, top + 46), "title"),
                summary?.let { said(it, at(1424, top + 52, 1424 + it.length * 12, top + 80), "summary") },
            ).toTypedArray(),
            cls = "android.widget.LinearLayout",
        ),
    )

    /** A row whose value Left and Right pick, under its name: onepanel_preference_for_picker.xml and its widget. */
    fun picker(top: Int, name: String, value: String, focused: Boolean = false) = container(
        top, 112, focused,
        said(name, at(1424, top + 12, 1424 + name.length * 14, top + 44), "title"),
        box(
            at(1424, top + 56, 1872, top + 100),
            glyph("indicator_start", at(1424, top + 62, 1456, top + 94)),
            said(value, at(1456, top + 58, 1840, top + 98), "indicator"),
            glyph("indicator_end", at(1840, top + 62, 1872, top + 94)),
            id = "$PKG:id/widget_root", cls = "android.widget.LinearLayout",
        ),
    )

    /** A row with a number at the end of its name's line and a bar under it: onepanel_preference_for_progress.xml. */
    fun progress(top: Int, name: String, value: Int, focused: Boolean = false) = container(
        top, 112, focused,
        said(name, at(1424, top + 12, 1424 + name.length * 14, top + 44), "title"),
        said(value.toString(), at(1820, top + 12, 1872, top + 44), "summary"),
        SkinNode(
            className = "android.widget.ProgressBar", viewId = "$PKG:id/preference_progress_view", bounds = at(1424, top + 64, 1872, top + 96),
            range = SkinRange(0f, 100f, value.toFloat()),
        ),
    )

    /** The pane's window: all the screen, the pane down its right edge. */
    fun pane(vararg rows: SkinNode): SkinNode = box(
        whole,
        box(
            PANEL,
            box(
                PANEL,
                box(at(1376, 0, SCREEN_W, 120), said("Picture", at(1392, 36, 1904, 84), "decor_title"), id = "$PKG:id/decor_title_container", cls = "android.widget.LinearLayout"),
                SkinNode(
                    className = "androidx.recyclerview.widget.RecyclerView", viewId = "$PKG:id/list", bounds = at(1376, 120, SCREEN_W, SCREEN_H),
                    focusable = true, children = rows.toList(),
                ),
                id = "$PKG:id/main_frame", cls = "android.widget.LinearLayout",
            ),
            id = "$PKG:id/settings_preference_fragment_container",
        ),
        id = "$PKG:id/settings_dialog_container", pkg = PKG,
    )

    /** The tip's window: onepanel_popup_layout.xml. */
    fun tip(text: String): SkinNode = box(
        BOX,
        glyph("popup_img", at(940, 300, 1350, 430)),
        said(text, at(960, 440, 1330, 500), "popup_text"),
        cls = "android.widget.LinearLayout", pkg = PKG,
    )

    /** The pane, and beside it the tip saying `aside`: two windows of theirs, as the service reads them together. */
    fun screen(aside: String?, vararg rows: SkinNode): SkinNode =
        if (aside == null) pane(*rows) else SkinNode(bounds = whole, packageName = PKG, children = listOf(pane(*rows), tip(aside)))

    fun picture(): SkinNode = screen(
        "Adjust the overall brightness of the picture.",
        picker(136, "Picture Mode", "Energy Saving"),
        progress(256, "Brightness", 50, focused = true),
        row(376, "Apply Picture Settings", "All Sources"),
    )

    /** The island: one row in a box 360 by 100 dp at the foot of the screen's right, while its value is set. */
    val ISLAND = at(1200, 880, SCREEN_W, SCREEN_H)

    fun island(name: String, value: Int): SkinNode = box(
        whole,
        box(
            ISLAND,
            SkinNode(
                className = "android.widget.LinearLayout", viewId = "$PKG:id/container", bounds = at(1216, 944, 1904, 1016),
                focusable = true, clickable = true, focused = true,
                children = listOf(
                    said(name, at(1232, 960, 1232 + name.length * 14, 1000), "title"),
                    SkinNode(
                        className = "android.widget.ProgressBar", viewId = "$PKG:id/preference_progress_view", bounds = at(1500, 964, 1800, 996),
                        range = SkinRange(0f, 100f, value.toFloat()),
                    ),
                    said(value.toString(), at(1820, 960, 1880, 1000), "summary"),
                ),
            ),
            id = "$PKG:id/main_frame",
        ),
        pkg = PKG,
    )

    /** The quick menu: a strip 135 dp tall along the foot of the screen, its tiles 110 dp wide side by side. */
    val STRIP = at(0, 810, SCREEN_W, SCREEN_H)

    fun quickMenu(focus: String, vararg tiles: Pair<String, String>, hint: String? = null): SkinNode = box(
        whole,
        *listOfNotNull(hint?.let { said(it, at(60, 742, 60 + it.length * 16, 794), "info_bar") }).toTypedArray(),
        box(
            STRIP,
            SkinNode(
                className = "androidx.recyclerview.widget.RecyclerView", bounds = at(60, 810, SCREEN_W, SCREEN_H), focusable = true,
                children = tiles.mapIndexed { i, (name, value) ->
                    val left = 60 + i * 228
                    SkinNode(
                        className = "android.widget.RelativeLayout", viewId = "$PKG:id/container", bounds = at(left, 826, left + 220, 1064),
                        focusable = true, clickable = true, focused = name == focus,
                        children = listOf(
                            glyph("icon", at(left + 68, 846, left + 152, 930)),
                            said(name, at(left + 20, 946, left + 200, 986), "title"),
                            *listOfNotNull(value.takeIf { it.isNotEmpty() }?.let { said(it, at(left + 20, 992, left + 200, 1028), "summary") }).toTypedArray(),
                        ),
                    )
                },
            ),
            id = "$PKG:id/main_list_container", cls = "android.widget.RelativeLayout",
        ),
        pkg = PKG,
    )
}
