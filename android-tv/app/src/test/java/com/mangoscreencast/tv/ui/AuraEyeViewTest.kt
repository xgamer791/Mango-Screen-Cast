package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Duration

/** The eye breathes while it's on screen, and schedules nothing once it isn't. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AuraEyeViewTest {
    private fun shown(): Pair<FrameLayout, AuraEyeView> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val holder = FrameLayout(activity)
        val eye = AuraEyeView(activity)
        holder.addView(eye)
        activity.setContentView(holder)
        idle(0)
        // Robolectric leaves the activity's window GONE and unfocused; on the TV, Home's window is shown and has
        // the focus while it's in front.
        eye.dispatchWindowVisibilityChanged(View.VISIBLE)
        eye.dispatchWindowFocusChanged(true)
        return holder to eye
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun tint(eye: AuraEyeView) = eye.imageTintList!!.defaultColor

    @Test
    fun breathesWhileOnScreen() {
        val (_, eye) = shown()
        assertTrue(eye.breathing)
        val first = tint(eye)
        idle(1_000)
        assertNotEquals(first, tint(eye))
    }

    @Test
    fun stopsWhileItsWindowIsHiddenAndStartsAgainWhenShown() {
        val (_, eye) = shown()
        eye.dispatchWindowVisibilityChanged(View.GONE)
        assertFalse(eye.breathing)
        val held = tint(eye)
        idle(1_000)
        assertEquals(held, tint(eye))
        eye.dispatchWindowVisibilityChanged(View.VISIBLE)
        assertTrue(eye.breathing)
    }

    @Test
    fun stopsOnceItsTakenOffTheScreen() {
        val (holder, eye) = shown()
        holder.removeView(eye)
        assertFalse(eye.breathing)
        val held = tint(eye)
        idle(1_000)
        assertEquals(held, tint(eye))
    }

    @Test
    fun stopsWhileSomethingElseHasTheFocus() {
        // The gear's panel or an app's options over Home take the focus; Home stays visible behind them.
        val (_, eye) = shown()
        eye.dispatchWindowFocusChanged(false)
        assertFalse(eye.breathing)
        val held = tint(eye)
        idle(1_000)
        assertEquals(held, tint(eye))
        eye.dispatchWindowFocusChanged(true)
        assertTrue(eye.breathing)
    }

    @Test
    fun drawsNothingWhileScrolledOutOfSight() {
        val (_, eye) = shown()
        val before = tint(eye)
        eye.translationY = 100_000f
        idle(1_000)
        assertEquals("no tint change off screen", before, tint(eye))
        eye.translationY = 0f
        idle(1_000)
        assertNotEquals(before, tint(eye))
    }
}
