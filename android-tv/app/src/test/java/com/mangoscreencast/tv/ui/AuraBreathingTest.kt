package com.mangoscreencast.tv.ui

import android.app.Application
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Aura's Breathing in red: unlit, up to full red halfway through the 4 s breath, and back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AuraBreathingTest {
    @Test
    fun unlitAtEachEndAndFullRedHalfway() {
        assertEquals(AuraBreathing.UNLIT, AuraBreathing.colorAt(0f))
        assertEquals(AuraBreathing.RED, AuraBreathing.colorAt(0.5f))
        assertEquals(AuraBreathing.UNLIT, AuraBreathing.colorAt(1f))
    }

    @Test
    fun breathesOutAsItBreathedIn() {
        for (phase in listOf(0.1f, 0.2f, 0.3f, 0.4f))
            assertEquals("phase $phase", AuraBreathing.colorAt(phase), AuraBreathing.colorAt(1f - phase))
    }

    @Test
    fun theRedRisesAndTheGreyFadesToThePeak() {
        val steps = (0..10).map { AuraBreathing.colorAt(it / 20f) }
        for ((a, b) in steps.zipWithNext()) {
            assertTrue("red rises: $a to $b", Color.red(b) > Color.red(a))
            assertTrue("grey fades: $a to $b", Color.green(b) <= Color.green(a))
        }
    }

    @Test
    fun theClockSetsThePhase() {
        assertEquals(AuraBreathing.UNLIT, AuraBreathing.colorAt(nowMs = 0L))
        assertEquals(AuraBreathing.RED, AuraBreathing.colorAt(nowMs = 2_000L))
        assertEquals(AuraBreathing.UNLIT, AuraBreathing.colorAt(nowMs = 4_000L))
        assertEquals(AuraBreathing.RED, AuraBreathing.colorAt(nowMs = 6_000L))
    }
}
