package com.mangoscreencast.tv.ui.skin

import android.app.Application
import com.mangoscreencast.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The glyph on each tile of the TV's quick menu as Mango draws it (SkinGlyphs): one of Lucide's, picked by
 * a word of the tile's name, the first that fits.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SkinGlyphsTest {
    @Test
    fun theQuickMenusEightTilesEachHaveTheirOwnGlyph() {
        val glyphs = listOf(
            "Settings" to R.drawable.ic_panel_all_settings,
            "Quick Tools" to R.drawable.ic_lucide_wrench,
            "DEVIALET Sound Mode" to R.drawable.ic_lucide_music,
            "Sleep Timer" to R.drawable.ic_lucide_timer,
            "Audio Output" to R.drawable.ic_lucide_audio_lines,
            "Display & Picture" to R.drawable.ic_lucide_image,
            "Sound" to R.drawable.ic_lucide_volume_2,
            "Help" to R.drawable.ic_panel_help,
        )
        for ((name, glyph) in glyphs) assertEquals(name, glyph, SkinGlyphs.of(name))
        assertEquals("eight different glyphs", 8, glyphs.map { SkinGlyphs.of(it.first) }.distinct().size)
    }

    @Test
    fun theFirstWordThatFitsDecidesWhateverItsCase() {
        assertEquals("a sound mode is music, though it says sound", R.drawable.ic_lucide_music, SkinGlyphs.of("sound MODE"))
        assertEquals(R.drawable.ic_lucide_volume_2, SkinGlyphs.of("VOLUME"))
        assertEquals(R.drawable.ic_lucide_audio_lines, SkinGlyphs.of("TV Speaker"))
        assertEquals(R.drawable.ic_panel_inputs, SkinGlyphs.of("HDMI 1"))
        assertEquals(R.drawable.ic_panel_wifi, SkinGlyphs.of("Network & Internet"))
        assertEquals(R.drawable.ic_panel_bluetooth, SkinGlyphs.of("Bluetooth"))
        assertEquals(R.drawable.ic_lucide_tv_minimal, SkinGlyphs.of("Channels"))
        assertEquals(R.drawable.ic_lucide_image, SkinGlyphs.of("Screen Off"))
    }

    @Test
    fun eachTileIsColouredAsAnAppsIconIsTopToBottom() {
        val colours = listOf(
            "Settings" to (0xFF9A9AA0 to 0xFF6C6C72),
            "Quick Tools" to (0xFF40C8E0 to 0xFF1F9BB5),
            "DEVIALET Sound Mode" to (0xFFFF4F72 to 0xFFE0244A),
            "Sleep Timer" to (0xFF7472F0 to 0xFF4B49C8),
            "Audio Output" to (0xFFFFAD33 to 0xFFF57A00),
            "Display & Picture" to (0xFF3D9BFF to 0xFF0A6EE0),
            "Sound" to (0xFFFF5F55 to 0xFFE0302A),
            "Help" to (0xFF44D870 to 0xFF24A845),
            "HDMI 1" to (0xFFBF5AF2 to 0xFF9A35D0),
            "Network" to (0xFF3D9BFF to 0xFF0A6EE0),
            "Bluetooth" to (0xFF3D9BFF to 0xFF0A6EE0),
            "Channels" to (0xFF9A9AA0 to 0xFF6C6C72),
            "Eco" to (0xFF9A9AA0 to 0xFF6C6C72),
        )
        for ((name, pair) in colours) {
            assertEquals(name, pair.first.toInt() to pair.second.toInt(), SkinGlyphs.colours(SkinGlyphs.of(name)))
        }
    }

    @Test
    fun everyGlyphATileCanHaveHasItsOwnColours() {
        val grey = 0xFF9A9AA0.toInt() to 0xFF6C6C72.toInt()
        val greys = setOf(R.drawable.ic_panel_all_settings, R.drawable.ic_lucide_tv_minimal, R.drawable.ic_lucide_sliders_horizontal)
        for (glyph in SkinGlyphs.glyphs) {
            if (glyph !in greys) assertNotEquals("glyph $glyph is coloured", grey, SkinGlyphs.colours(glyph))
        }
    }

    @Test
    fun aNameWithNoneOfTheWordsHasTheSliders() {
        assertEquals(R.drawable.ic_lucide_sliders_horizontal, SkinGlyphs.of("Eco"))
        assertEquals(R.drawable.ic_lucide_sliders_horizontal, SkinGlyphs.of(""))
    }
}
