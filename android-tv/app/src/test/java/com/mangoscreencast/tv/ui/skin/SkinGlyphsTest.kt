package com.mangoscreencast.tv.ui.skin

import android.app.Application
import com.mangoscreencast.tv.R
import org.junit.Assert.assertEquals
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
    fun aNameWithNoneOfTheWordsHasTheSliders() {
        assertEquals(R.drawable.ic_lucide_sliders_horizontal, SkinGlyphs.of("Eco"))
        assertEquals(R.drawable.ic_lucide_sliders_horizontal, SkinGlyphs.of(""))
    }
}
