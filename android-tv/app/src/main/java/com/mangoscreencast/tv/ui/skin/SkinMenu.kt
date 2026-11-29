package com.mangoscreencast.tv.ui.skin

/**
 * One of the TV's own menus as it is on screen now, read out of its views (SkinExtract) and ready to be
 * drawn Mango's way (SkinView): its name, its headers and rows in order, what's said beside the list (the
 * next level's preview in the TV's settings, Hisense's description box), and how the TV's own menu is laid
 * out, so Mango's goes where it is and covers all of it.
 */
data class SkinMenu(
    val title: String,
    val items: List<SkinItem>,
    val aside: String,
    val layout: Layout,
    /** What of the screen the TV's menu takes, in px: Mango's panel or bar covers at least this. */
    val bounds: SkinBounds,
    /** Where the TV's menu says its [aside], when that's a box of its own away from the list; else null. */
    val asideBounds: SkinBounds? = null,
) {
    /** How the TV's own menu sits on the screen. */
    enum class Layout {
        /** It fills the screen (the TV's settings). */
        PAGE,

        /** It's a panel over what was on screen (Hisense's Picture and Sound, a dialog). */
        PANEL,

        /**
         * Its things sit side by side, and Left and Right move between them (Hisense's quick menu along the
         * foot of the screen, a dialog's buttons): [items] are in their order from left to right.
         */
        STRIP,

        /** It's only a small bar with one row in it, a slider mostly, as Hisense's is while a value is being set. */
        BAR,
    }

    val rows: List<SkinItem.Row> get() = items.filterIsInstance<SkinItem.Row>()

    /** The row with the focus, if one has it. */
    val focused: SkinItem.Row? get() = rows.firstOrNull { it.focused }
}

/** What a menu's list is made of. */
sealed interface SkinItem {
    /** A header over the rows under it ("AVAILABLE NETWORKS"). */
    data class Header(val text: String) : SkinItem

    /** A sentence or more among the rows, that isn't one: what a setting above it does. */
    data class Note(val text: String) : SkinItem

    /**
     * A row: its name, its value on the same line, what's written under its name, what kind of thing it
     * is and whether that's on, how far along a slider is (null when the TV doesn't say), and whether OK
     * opens something (`opens`) or Left and Right change it (`steps`), as far as the TV's menu shows.
     */
    data class Row(
        val name: String,
        val value: String = "",
        val second: String = "",
        val kind: Kind = Kind.PLAIN,
        val on: Boolean = false,
        val fraction: Float? = null,
        val opens: Boolean = false,
        val steps: Boolean = false,
        val enabled: Boolean = true,
        val focused: Boolean = false,
        /**
         * Only part of it was on screen, at the edge of the TV's own list as that scrolls: what was read of
         * it may be cut short. SkinMemory keeps what it said when it was whole; it's never true of a row
         * that's drawn.
         */
        val partial: Boolean = false,
    ) : SkinItem

    enum class Kind { PLAIN, SWITCH, CHECK, RADIO, SLIDER }
}
