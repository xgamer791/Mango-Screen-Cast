package com.mangoscreencast.tv.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What's written on the panels' Liquid Glass (GlassInk). The glass is the dock's, as light as what's behind
 * it, so its ink is chosen from that: white where the glass comes out dark, near black where it comes out
 * light, by its lightest parts and not by a few light patches.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GlassInkTest {
    private fun over(colour: Int, count: Int = 64) = IntArray(count) { colour }

    @Test
    fun itsTheDocksGlass() {
        assertEquals(AppGrid.DOCK_TINT, PanelGlassDrawable.TINT)
        assertEquals(AppGrid.DOCK_SATURATION, PanelGlassDrawable.SATURATION)
        assertEquals(AppGrid.DOCK_BRIGHTNESS, PanelGlassDrawable.BRIGHTNESS)
    }

    @Test
    fun onDarkGlassItsWhiteAndOnLightGlassNearBlack() {
        assertSame("over black", GlassInk.WHITE, GlassInk.of(over(Color.BLACK)))
        assertSame("over a dark blue", GlassInk.WHITE, GlassInk.of(over(0xFF10283C.toInt())))
        assertSame("over white", GlassInk.BLACK, GlassInk.of(over(Color.WHITE)))
        assertSame("over a pale sky", GlassInk.BLACK, GlassInk.of(over(0xFFDCE6F0.toInt())))
        assertTrue(GlassInk.BLACK.black)
        assertTrue(!GlassInk.WHITE.black)
    }

    @Test
    fun aFewLightPatchesDontTurnItButLightGlassOverAThirdOfItDoes() {
        val tenth = IntArray(100) { if (it < 10) Color.WHITE else Color.BLACK }
        assertSame(GlassInk.WHITE, GlassInk.of(tenth))
        val third = IntArray(100) { if (it < 30) Color.WHITE else Color.BLACK }
        assertSame(GlassInk.BLACK, GlassInk.of(third))
    }

    @Test
    fun withNoFrostTheGlassIsPlainDarkAndItsInkWhite() {
        assertSame(GlassInk.WHITE, GlassInk.over(null))
        assertSame(GlassInk.WHITE, GlassInk.of(IntArray(0)))
    }

    @Test
    fun itsChosenFromThePieceOfTheScreenThePanelIsOver() {
        // The screen's left half dark, its right half light.
        val frost = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        for (y in 0 until 18) for (x in 0 until 32) frost.setPixel(x, y, if (x < 16) Color.BLACK else Color.WHITE)
        assertSame("a panel on the left", GlassInk.WHITE, GlassInk.over(frost, 0f, 0f, 0.5f, 1f))
        assertSame("a panel on the right", GlassInk.BLACK, GlassInk.over(frost, 0.5f, 0f, 1f, 1f))
    }

    @Test
    fun theGlassOverBlackIsTheTintAndOverWhiteWhite() {
        assertEquals("white at 18% over black", Color.rgb(46, 46, 46), GlassInk.glass(Color.BLACK))
        assertEquals(Color.WHITE, GlassInk.glass(Color.WHITE))
        assertEquals(0f, GlassInk.luminance(Color.BLACK), 0.0001f)
        assertEquals(1f, GlassInk.luminance(Color.WHITE), 0.0001f)
    }

    @Test
    fun wordsOnTheFocusPlatterAreNearBlackOnWhiteOnEitherGlass() {
        assertEquals(0xF7FFFFFF.toInt(), GlassInk.FOCUSED)
        assertEquals(0xD9000000.toInt(), GlassInk.ON_FOCUSED)
        assertEquals("black ink is the same near black", GlassInk.ON_FOCUSED, GlassInk.BLACK.content)
        assertEquals(Color.WHITE, GlassInk.WHITE.content)
    }
}
