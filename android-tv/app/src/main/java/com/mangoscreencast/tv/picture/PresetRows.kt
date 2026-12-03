package com.mangoscreencast.tv.picture

import android.view.KeyEvent
import com.mangoscreencast.tv.ui.skin.SkinItem
import com.mangoscreencast.tv.ui.skin.SkinMenu

/**
 * Two rows of Mango's in Hisense's Display & Picture panel, as the skin draws it (StockMenuSkin): Picture Presets
 * at the top, and Save Preset over Reset. Their panel has no such rows, and it's theirs that has the focus and
 * gets the remote's keys, so these are Mango's alone: the gear's service hands each key here first
 * ([key]), and a key that moves onto one of these rows, or is pressed on one, is taken, so theirs never sees it.
 * Their focus stays on the row next to Mango's meanwhile ([beside]); the key that moves off Mango's row the way
 * theirs would go anyway is let through to theirs, and the one that goes back is taken.
 *
 * OK on Picture Presets or Save Preset (as it's let go) opens Mango's own page for it ([open]).
 */
internal class PresetRows(private val words: Words, private val open: (Spot) -> Unit, private val redraw: () -> Unit) {
    /** What the rows say. */
    class Words(val presets: String, val presetsAbout: String, val save: String, val saveAbout: String, val none: () -> String)

    enum class Spot { PRESETS, SAVE }

    /** Mango's row that seems to have the focus, if one does. */
    var spot: Spot? = null
        private set

    /** Their row that really has the focus while one of Mango's seems to. */
    private var beside: String? = null

    /** A key taken as it went down, whose letting go is taken too. */
    private var held: Int? = null

    /** `menu` as it's drawn: with Mango's two rows, when it's Display & Picture. */
    fun decorate(menu: SkinMenu): SkinMenu {
        if (!isDisplayAndPicture(menu)) {
            spot = null
            return menu
        }
        val theirs = menu.focused?.name
        // Their focus moved without a key of ours (it went on its own, or a key came too fast): theirs shows.
        if (spot != null && theirs != null && theirs != beside) spot = null
        val shown = spot
        val items = ArrayList<SkinItem>(menu.items.size + 2)
        var first = true
        for (item in menu.items) {
            if (item is SkinItem.Row && first) {
                first = false
                items += SkinItem.Row(words.presets, value = words.none(), opens = true, focused = shown == Spot.PRESETS)
            }
            if (item is SkinItem.Row && item.name.equals(RESET, ignoreCase = true)) {
                items += SkinItem.Row(words.save, opens = true, focused = shown == Spot.SAVE)
            }
            items += if (item is SkinItem.Row && shown != null && item.focused) item.copy(focused = false) else item
        }
        val aside = when (shown) {
            Spot.PRESETS -> words.presetsAbout
            Spot.SAVE -> words.saveAbout
            null -> menu.aside
        }
        return menu.copy(items = items, aside = aside)
    }

    /** Whether `event` is Mango's, on Display & Picture as `menu` reads now: true takes it from theirs. */
    fun key(event: KeyEvent, menu: SkinMenu?): Boolean {
        val code = event.keyCode
        if (menu == null || !isDisplayAndPicture(menu)) {
            spot = null
            held = null
            return false
        }
        if (event.action == KeyEvent.ACTION_UP) {
            if (held != code) return false
            held = null
            val on = spot
            if (on != null && code in OK && !event.isCanceled) open(on)
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return held == code
        // A key held down repeats: only its first press moves, and the rest go where it went.
        if (event.repeatCount > 0) return held == code
        val rows = menu.rows
        val theirs = menu.focused?.name ?: return false
        val first = rows.firstOrNull()?.name
        val reset = rows.indexOfFirst { it.name.equals(RESET, ignoreCase = true) }
        val overReset = rows.getOrNull(reset - 1)?.name
        val take = when (spot) {
            null -> when {
                code == KeyEvent.KEYCODE_DPAD_UP && theirs == first -> move(Spot.PRESETS, theirs)
                code == KeyEvent.KEYCODE_DPAD_UP && reset >= 0 && theirs == rows[reset].name -> move(Spot.SAVE, theirs)
                code == KeyEvent.KEYCODE_DPAD_DOWN && reset > 0 && theirs == overReset -> move(Spot.SAVE, theirs)
                else -> false
            }
            Spot.PRESETS -> when (code) {
                KeyEvent.KEYCODE_DPAD_DOWN -> leave(take = true)
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> true
                in OK -> true
                else -> leave(take = false)
            }
            Spot.SAVE -> {
                val fromReset = beside.equals(RESET, ignoreCase = true)
                when (code) {
                    // Off Mango's row the way their focus would go from where it is: theirs takes the key.
                    KeyEvent.KEYCODE_DPAD_UP -> leave(take = !fromReset)
                    KeyEvent.KEYCODE_DPAD_DOWN -> leave(take = fromReset)
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> true
                    in OK -> true
                    else -> leave(take = false)
                }
            }
        }
        if (take) held = code
        return take
    }

    /** Back to their rows, as they were: the next reading draws theirs with the focus. */
    fun reset() {
        spot = null
        beside = null
        held = null
    }

    private fun move(to: Spot, theirs: String): Boolean {
        spot = to
        beside = theirs
        redraw()
        return true
    }

    private fun leave(take: Boolean): Boolean {
        spot = null
        beside = null
        redraw()
        return take
    }

    companion object {
        /** Their panel's name for the row Save Preset goes over, and the rows that say a panel is Display & Picture. */
        const val RESET = "Reset"
        private const val PICTURE_MODE = "Picture Mode"

        private val OK = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)

        /** Hisense's Display & Picture: a panel whose rows begin with Picture Mode and include Reset. */
        fun isDisplayAndPicture(menu: SkinMenu): Boolean =
            menu.layout == SkinMenu.Layout.PANEL &&
                menu.rows.firstOrNull()?.name.equals(PICTURE_MODE, ignoreCase = true) &&
                menu.rows.any { it.name.equals(RESET, ignoreCase = true) }
    }
}
