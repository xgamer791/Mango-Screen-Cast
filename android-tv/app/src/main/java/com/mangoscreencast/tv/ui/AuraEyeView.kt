package com.mangoscreencast.tv.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.os.SystemClock
import android.widget.ImageView

/**
 * The ROG eye on Home's Asus ROG tile, breathing red as Aura's Breathing effect does (AuraBreathing), only
 * while it's on screen: attached, in a visible window. Behind an app, in the screensaver or in standby it
 * holds its last colour and schedules nothing. With Android's animations off it's steady Aura red.
 */
class AuraEyeView(context: Context) : ImageView(context) {
    private var attached = false
    private var shown = false

    /** Whether it's breathing now. */
    var breathing = false
        private set

    private val frame = object : Runnable {
        override fun run() {
            if (!breathing) return
            val moving = ValueAnimator.areAnimatorsEnabled()
            val colour = if (moving) AuraBreathing.colorAt(SystemClock.uptimeMillis()) else AuraBreathing.RED
            imageTintList = ColorStateList.valueOf(colour)
            if (moving) postDelayed(this, AuraBreathing.FRAME_MS)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        shown = windowVisibility == VISIBLE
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

    private fun update() {
        val should = attached && shown
        if (should == breathing) return
        breathing = should
        removeCallbacks(frame)
        if (should) frame.run()
    }
}
