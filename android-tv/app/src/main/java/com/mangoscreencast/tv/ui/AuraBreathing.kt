package com.mangoscreencast.tv.ui

import android.graphics.Color
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Aura's Breathing effect, as the logo on an ASUS ROG laptop shows it: "pulsating the lights from 0-100%
 * luminosity in your chosen color" (ASUS), in Aura's default red. One breath takes [BREATH_MS] (Armoury
 * Crate's medium speed; ASUS publishes no timing): the luminosity is sin² of the phase, so it's unlit at
 * either end and full red halfway, smooth at both. Unlit is [UNLIT], a graphite a little lighter than the
 * Asus ROG tile, as the lid's logo shows with its light off, so the eye never disappears. The two are
 * mixed in linear light, as an LED fades.
 */
object AuraBreathing {
    const val BREATH_MS = 4_000L

    /**
     * How often the colour moves on: 10 times a second. Each step redraws Home's whole 1440p page, which on
     * the bedroom TV's chip takes about 47 ms; at 30 a second it couldn't keep up and held Mango at about 75%
     * of a core. A 4 s fade at 10 steps still reads as a smooth breath.
     */
    const val FRAME_MS = 100L

    val UNLIT = Color.rgb(0x4A, 0x4A, 0x50)
    val RED = Color.rgb(0xFF, 0x00, 0x00)

    /** The colour `phase` (0 to 1) of the way through a breath. */
    fun colorAt(phase: Float): Int {
        val luminosity = sin(PI * phase).pow(2)
        return Color.rgb(
            mix(Color.red(UNLIT), Color.red(RED), luminosity),
            mix(Color.green(UNLIT), Color.green(RED), luminosity),
            mix(Color.blue(UNLIT), Color.blue(RED), luminosity),
        )
    }

    /** The colour at `nowMs` on the clock: every breath starts on a multiple of [BREATH_MS]. */
    fun colorAt(nowMs: Long): Int = colorAt((nowMs % BREATH_MS).toFloat() / BREATH_MS)

    private fun mix(from: Int, to: Int, t: Double): Int = encode(decode(from) * (1 - t) + decode(to) * t)

    private fun decode(channel: Int): Double {
        val s = channel / 255.0
        return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    private fun encode(linear: Double): Int {
        val s = if (linear <= 0.0031308) 12.92 * linear else 1.055 * linear.pow(1 / 2.4) - 0.055
        return (s * 255).roundToInt().coerceIn(0, 255)
    }
}
