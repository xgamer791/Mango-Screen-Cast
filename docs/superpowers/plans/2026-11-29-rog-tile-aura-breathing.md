# The Asus ROG tile breathes red: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The ROG eye on Home's Asus ROG tile breathes from unlit graphite to Aura red and back every 4 seconds while Home is on screen (spec: `docs/superpowers/specs/2026-11-29-rog-tile-aura-breathing-design.md`).

**Architecture:** `AuraBreathing` holds the colour maths (pure: a phase of the breath to a colour, mixed in linear light). `AuraEyeView`, an `ImageView`, tints itself with it every 33 ms while it's attached and its window is visible, and schedules nothing otherwise. `HomeTiles` makes the Moonlight tile's glyph an `AuraEyeView`; every other glyph stays a plain `ImageView`.

**Tech Stack:** Kotlin, Android views, Robolectric 4 tests (`@Config(sdk = [34], application = Application::class)`), Gradle (`android-tv/`).

Run Gradle from `android-tv/` with JDK 17 or 21: `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`.

---

## File structure

- Create `android-tv/app/src/main/java/com/mangoscreencast/tv/ui/AuraBreathing.kt`: the breath's colour at a phase or a time, and its constants.
- Create `android-tv/app/src/main/java/com/mangoscreencast/tv/ui/AuraEyeView.kt`: the ImageView that breathes while on screen.
- Modify `android-tv/app/src/main/java/com/mangoscreencast/tv/ui/HomeTiles.kt`: `appleIcon`, `image` and `boxed` take the glyph view's constructor; the Moonlight shortcut passes `::AuraEyeView`.
- Create tests `android-tv/app/src/test/java/com/mangoscreencast/tv/ui/AuraBreathingTest.kt`, `AuraEyeViewTest.kt`, `HomeTilesAuraTest.kt`.

---

### Task 1: The breath's colour

**Files:**
- Create: `android-tv/app/src/main/java/com/mangoscreencast/tv/ui/AuraBreathing.kt`
- Test: `android-tv/app/src/test/java/com/mangoscreencast/tv/ui/AuraBreathingTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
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
```

- [ ] **Step 2: Run it to see it fail**

Run: `./gradlew -q :app:testDebugUnitTest --tests '*AuraBreathingTest*'`
Expected: compilation fails, `Unresolved reference: AuraBreathing`.

- [ ] **Step 3: Write the colour maths**

```kotlin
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

    /** How often the colour moves on: 30 times a second is plenty for a 4 s fade. */
    const val FRAME_MS = 33L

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
```

- [ ] **Step 4: Run the test to see it pass**

Run: `./gradlew -q :app:testDebugUnitTest --tests '*AuraBreathingTest*'`
Expected: 4 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add android-tv/app/src/main/java/com/mangoscreencast/tv/ui/AuraBreathing.kt android-tv/app/src/test/java/com/mangoscreencast/tv/ui/AuraBreathingTest.kt
git commit -m "TV app: Aura's Breathing colour, unlit to red and back every 4 seconds"
```

### Task 2: The eye that breathes while it's on screen

**Files:**
- Create: `android-tv/app/src/main/java/com/mangoscreencast/tv/ui/AuraEyeView.kt`
- Test: `android-tv/app/src/test/java/com/mangoscreencast/tv/ui/AuraEyeViewTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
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
        // Robolectric leaves the activity's window GONE; on the TV the window manager shows Home's window.
        eye.dispatchWindowVisibilityChanged(View.VISIBLE)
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
}
```

- [ ] **Step 2: Run it to see it fail**

Run: `./gradlew -q :app:testDebugUnitTest --tests '*AuraEyeViewTest*'`
Expected: compilation fails, `Unresolved reference: AuraEyeView`.

- [ ] **Step 3: Write the view**

```kotlin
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
```

- [ ] **Step 4: Run the test to see it pass**

Run: `./gradlew -q :app:testDebugUnitTest --tests '*AuraEyeViewTest*'`
Expected: 3 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add android-tv/app/src/main/java/com/mangoscreencast/tv/ui/AuraEyeView.kt android-tv/app/src/test/java/com/mangoscreencast/tv/ui/AuraEyeViewTest.kt
git commit -m "TV app: an eye that breathes Aura red while it's on screen, and stops when it isn't"
```

### Task 3: Home's Asus ROG tile uses it

**Files:**
- Modify: `android-tv/app/src/main/java/com/mangoscreencast/tv/ui/HomeTiles.kt` (`fill`'s shortcut loop, `appleIcon`, `image`, `boxed`)
- Test: `android-tv/app/src/test/java/com/mangoscreencast/tv/ui/HomeTilesAuraTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.mangoscreencast.tv.ui

import android.app.Activity
import android.app.Application
import android.view.ViewGroup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** On Home, only the Asus ROG tile's eye breathes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class HomeTilesAuraTest {
    @Test
    fun onlyTheAsusRogEyeBreathes() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val grid = AppGrid(activity)
        activity.setContentView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        HomeTiles.fill(grid, emptyList(), HomeTiles.Actions())
        val byKey = grid.tiles.associateBy { HomeTiles.keyOf(it) }
        assertTrue(breathes(byKey.getValue(HomeTiles.key(HomeTiles.Shortcut.MOONLIGHT))))
        for (other in listOf(HomeTiles.Shortcut.NEWS, HomeTiles.Shortcut.EMULATION))
            assertFalse(other.name, breathes(byKey.getValue(HomeTiles.key(other))))
    }

    /** Whether anything in `view` is a breathing eye. */
    private fun breathes(view: android.view.View): Boolean =
        view is AuraEyeView || (view is ViewGroup && (0 until view.childCount).any { breathes(view.getChildAt(it)) })
}
```

- [ ] **Step 2: Run it to see it fail**

Run: `./gradlew -q :app:testDebugUnitTest --tests '*HomeTilesAuraTest*'`
Expected: FAIL, `onlyTheAsusRogEyeBreathes` (the ROG glyph is a plain ImageView).

- [ ] **Step 3: Give `appleIcon`, `image` and `boxed` the glyph's view, and the ROG tile an AuraEyeView**

In `HomeTiles.fill`, the shortcut loop's icon:

```kotlin
            val glyph: (Context) -> ImageView = if (shortcut == Shortcut.MOONLIGHT) ::AuraEyeView else ::ImageView
            tiles += appleIcon(context, shortcut.top, shortcut.bottom, shortcut.icon, Color.WHITE, context.getString(shortcut.label), glyph).apply {
```

`appleIcon`:

```kotlin
    private fun appleIcon(
        context: Context, top: Int, bottom: Int, @DrawableRes icon: Int, glyph: Int, name: String,
        view: (Context) -> ImageView = ::ImageView,
    ) =
        card(context, name).apply {
            background = ContinuousRectDrawable().apply { gradient = intArrayOf(top, bottom) }
            addView(image(context, icon, GLYPH_WIDTH, GLYPH_HEIGHT, view).apply {
                imageTintList = ColorStateList.valueOf(glyph)
            })
        }
```

`image` and `boxed`:

```kotlin
    private fun image(context: Context, @DrawableRes res: Int, width: Float, height: Float, view: (Context) -> ImageView = ::ImageView): ImageView {
        val density = context.resources.displayMetrics.density
        return boxed(context, res, AppleTv.ICON_W * density * width, AppleTv.ICON_H * density * height, view)
    }

    private fun boxed(context: Context, @DrawableRes res: Int, boxW: Float, boxH: Float, make: (Context) -> ImageView = ::ImageView): ImageView {
        val view = make(context).apply {
```

(the rest of `boxed` unchanged). Add a line to `HomeTiles`'s doc comment: "The Asus ROG tile's eye breathes red (AuraEyeView)."

- [ ] **Step 4: Run the test to see it pass**

Run: `./gradlew -q :app:testDebugUnitTest --tests '*HomeTilesAuraTest*'`
Expected: 1 test, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add android-tv/app/src/main/java/com/mangoscreencast/tv/ui/HomeTiles.kt android-tv/app/src/test/java/com/mangoscreencast/tv/ui/HomeTilesAuraTest.kt
git commit -m "TV app: Home's Asus ROG tile breathes red, as an ROG laptop's logo does"
```

### Task 4: Ship and check it on the TV

- [ ] **Step 1: Every unit test**

Run: `./gradlew -q :app:testDebugUnitTest`, then count results in `app/build/test-results/testDebugUnitTest/*.xml`.
Expected: 0 failures, 0 errors.

- [ ] **Step 2: On main**

Tell the other Mango session (Mango Screen One) first. Then `git fetch origin main && git rebase origin/main`, run the unit tests again if main moved, and `git push origin HEAD:main` (a fast-forward; never force). The push runs `.github/workflows/android.yml`, which publishes `v1.2.<run>` as releases/latest.

- [ ] **Step 3: The TV takes it**

Watch the run (`gh run watch`), then the release's `MangoScreenCast.apk` download count and `dumpsys package com.mangoscreencast.tv | grep versionName` over adb.

- [ ] **Step 4: See it breathe**

With Home on screen and nobody using the remote: `adb exec-out screencap -p` twice, 2 s apart, and compare the eye's colour (one near unlit, one near red); `dumpsys gfxinfo com.mangoscreencast.tv` for janky frames while it breathes.
