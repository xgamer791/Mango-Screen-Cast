package com.mangoscreencast.tv.ui.skin

import com.mangoscreencast.tv.R

/**
 * The glyph on a tile of one of the TV's menus drawn as a strip (Hisense's quick menu): one of Lucide's,
 * picked by a word of the tile's English name, since the TV's own glyphs can't be had. The first word in
 * the list that the name has decides, so "DEVIALET Sound Mode" is music and plain "Sound" a speaker's
 * volume; a name with none of them has the sliders. Each glyph's tile is coloured as an app's icon is, top
 * to bottom ([colours]), the glyph white on it.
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

    /** Grey, as Settings' own icon is: for settings, channels, and what has no glyph of its own; and blue. */
    private val GREY = 0xFF9A9AA0.toInt() to 0xFF6C6C72.toInt()
    private val BLUE = 0xFF3D9BFF.toInt() to 0xFF0A6EE0.toInt()

    /** Each glyph's tile, top and bottom. */
    private val COLOURS: Map<Int, Pair<Int, Int>> = mapOf(
        R.drawable.ic_panel_all_settings to GREY,
        R.drawable.ic_lucide_wrench to (0xFF40C8E0.toInt() to 0xFF1F9BB5.toInt()),
        R.drawable.ic_lucide_music to (0xFFFF4F72.toInt() to 0xFFE0244A.toInt()),
        R.drawable.ic_lucide_timer to (0xFF7472F0.toInt() to 0xFF4B49C8.toInt()),
        R.drawable.ic_lucide_audio_lines to (0xFFFFAD33.toInt() to 0xFFF57A00.toInt()),
        R.drawable.ic_lucide_image to BLUE,
        R.drawable.ic_lucide_volume_2 to (0xFFFF5F55.toInt() to 0xFFE0302A.toInt()),
        R.drawable.ic_panel_help to (0xFF44D870.toInt() to 0xFF24A845.toInt()),
        R.drawable.ic_panel_inputs to (0xFFBF5AF2.toInt() to 0xFF9A35D0.toInt()),
        R.drawable.ic_panel_wifi to BLUE,
        R.drawable.ic_panel_bluetooth to BLUE,
        R.drawable.ic_lucide_tv_minimal to GREY,
        R.drawable.ic_lucide_sliders_horizontal to GREY,
    )

    /** Every glyph a tile can have. */
    val glyphs: List<Int> get() = GLYPHS.map { it.second } + R.drawable.ic_lucide_sliders_horizontal

    /** The glyph for a tile called `name`. */
    fun of(name: String): Int {
        val words = name.lowercase()
        return GLYPHS.firstOrNull { (keys, _) -> keys.any { it in words } }?.second ?: R.drawable.ic_lucide_sliders_horizontal
    }

    /** The colours of the tile `glyph` is on, top and bottom; grey for one not in the list. */
    fun colours(glyph: Int): Pair<Int, Int> = COLOURS[glyph] ?: GREY
}
