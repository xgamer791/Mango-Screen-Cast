package com.mangoscreencast.tv.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Rect
import android.os.SystemClock
import android.widget.ImageView

/**
 * The ROG eye on Home's Asus ROG tile, breathing red as Aura's Breathing effect does (AuraBreathing), only
 * while it's seen: attached, in a visible window that has the focus (the gear's panel or an app's options
 * over Home take it, and Home is only frosted behind them), and within the screen. Every new colour redraws
 * Home's whole page, so otherwise it draws nothing: scrolled out of sight it only looks again every
 * [OFF_SCREEN_LOOK_MS]; behind an app, in the screensaver or in standby it schedules nothing. A frame whose
 * colour hasn't moved isn't drawn. With Android's animations off it's steady Aura red.
 */
class AuraEyeView(context: Context) : ImageView(context) {
    private var attached = false
    private var shown = false
    private var focused = false
    private var painted = 0
    private val onScreen = Rect()

    /** Whether it's breathing now. */
    var breathing = false
        private set

    private val frame = object : Runnable {
        override fun run() {
            if (!breathing) return
            if (!ValueAnimator.areAnimatorsEnabled()) {
                paint(AuraBreathing.RED)
                return
            }
            if (getGlobalVisibleRect(onScreen)) {
                paint(AuraBreathing.colorAt(SystemClock.uptimeMillis()))
                postDelayed(this, AuraBreathing.FRAME_MS)
            } else {
                postDelayed(this, OFF_SCREEN_LOOK_MS)
            }
        }
    }

    private fun paint(colour: Int) {
        if (colour == painted) return
        painted = colour
        imageTintList = ColorStateList.valueOf(colour)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        shown = windowVisibility == VISIBLE
        focused = hasWindowFocus()
        update()
    }

    override fun onDetachedFromWindow() {
        attached = false
        update()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        shown = visibility == VISIBLE
        update()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        focused = hasWindowFocus
        update()
    }

    private fun update() {
        val should = attached && shown && focused
        if (should == breathing) return
        breathing = should
        removeCallbacks(frame)
        if (should) frame.run()
    }

    companion object {
        /** How often an eye scrolled out of sight looks whether it's back, drawing nothing meanwhile. */
        const val OFF_SCREEN_LOOK_MS = 250L
    }
}
