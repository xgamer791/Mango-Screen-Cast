package com.mangoscreencast.tv.ui.skin

import com.mangoscreencast.tv.R

/**
 * The glyph on a tile of one of the TV's menus drawn as a strip (Hisense's quick menu): one of Lucide's,
 * picked by a word of the tile's English name, since the TV's own glyphs can't be had. The first word in
 * the list that the name has decides, so "DEVIALET Sound Mode" is music and plain "Sound" a speaker's
 * volume; a name with none of them has the sliders.
 */
object SkinGlyphs {
    private val GLYPHS: List<Pair<List<String>, Int>> = listOf(
        listOf("setting") to R.drawable.ic_panel_all_settings,
        listOf("tool") to R.drawable.ic_lucide_wrench,
        listOf("sound mode", "devialet", "music") to R.drawable.ic_lucide_music,
        listOf("sleep", "timer") to R.drawable.ic_lucide_timer,
        listOf("audio output", "speaker", "output") to R.drawable.ic_lucide_audio_lines,
        listOf("picture", "display", "screen") to R.drawable.ic_lucide_image,
        listOf("sound", "volume") to R.drawable.ic_lucide_volume_2,
        listOf("help") to R.drawable.ic_panel_help,
        listOf("input", "hdmi") to R.drawable.ic_panel_inputs,
        listOf("wi-fi", "network") to R.drawable.ic_panel_wifi,
        listOf("bluetooth") to R.drawable.ic_panel_bluetooth,
        listOf("channel", "tv") to R.drawable.ic_lucide_tv_minimal,
    )

    /** Every glyph a tile can have. */
    val glyphs: List<Int> get() = GLYPHS.map { it.second } + R.drawable.ic_lucide_sliders_horizontal

    /** The glyph for a tile called `name`. */
    fun of(name: String): Int {
        val words = name.lowercase()
        return GLYPHS.firstOrNull { (keys, _) -> keys.any { it in words } }?.second ?: R.drawable.ic_lucide_sliders_horizontal
    }
}
