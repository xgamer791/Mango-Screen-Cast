package com.mangoscreencast.tv.ui.skin

import android.app.Application
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The service's own view of the screen made into the tree Mango reads a menu from (SkinNodes): what's on
 * screen, as `uiautomator dump` lists it, so the real dumps in the tests are what's read on the TV.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SkinNodesTest {
    private fun view(name: String, place: Rect, seen: Boolean = true, more: AccessibilityNodeInfo.() -> Unit = {}): AccessibilityNodeInfo =
        AccessibilityNodeInfo().apply {
            className = name
            packageName = "com.android.tv.settings"
            setBoundsInScreen(place)
            isVisibleToUser = seen
            isEnabled = true
            more()
        }

    private fun AccessibilityNodeInfo.holding(vararg children: AccessibilityNodeInfo) = apply { children.forEach { shadowOf(this).addChild(it) } }

    @Test
    fun aViewsNameWordsPlaceAndStateAreKept() {
        val title = view("android.widget.TextView", Rect(354, 348, 480, 390)) {
            text = "Bluetooth"
            viewIdResourceName = "android:id/title"
        }
        val switch = view("android.widget.Switch", Rect(777, 335, 864, 403)) {
            viewIdResourceName = "android:id/switch_widget"
            isCheckable = true
            isChecked = true
            isFocusable = true
        }
        val row = view("android.widget.LinearLayout", Rect(220, 309, 900, 432)) {
            contentDescription = "Bluetooth, ON, Switch"
            isFocusable = true
            isFocused = true
            isClickable = true
            isSelected = true
        }.holding(title, switch)
        val tree = SkinNodes.read(view("android.widget.FrameLayout", Rect(0, 0, 1920, 1080)).holding(row), 1920, 1080)!!

        assertEquals("android.widget.FrameLayout", tree.className)
        assertEquals("com.android.tv.settings", tree.packageName)
        assertEquals(SkinBounds(0, 0, 1920, 1080), tree.bounds)
        val read = tree.children.single()
        assertEquals("Bluetooth, ON, Switch", read.description)
        assertEquals(SkinBounds(220, 309, 900, 432), read.bounds)
        assertTrue(read.focusable && read.focused && read.clickable && read.selected && read.enabled)
        assertFalse(read.checkable)
        assertEquals(listOf("android:id/title", "android:id/switch_widget"), read.children.map { it.viewId })
        assertEquals("Bluetooth", read.children[0].text)
        assertEquals("title", read.children[0].idName)
        assertTrue(read.children[1].checkable && read.children[1].checked && read.children[1].focusable)
        assertNull(read.children[1].range)
    }

    @Test
    fun whatsOutOfSightIsLeftOutAndWhatRunsOffTheScreenIsCutOffAtItsEdge() {
        val hidden = view("android.widget.TextView", Rect(-900, 0, -100, 40), seen = false) { text = "The page before" }
        val pane = view("android.widget.FrameLayout", Rect(1124, -20, 2132, 1100))
        val tree = SkinNodes.read(view("android.widget.FrameLayout", Rect(0, 0, 1920, 1080)).holding(hidden, pane), 1920, 1080)!!
        assertEquals(1, tree.children.size)
        assertEquals(SkinBounds(1124, 0, 1920, 1080), tree.children[0].bounds)
    }

    @Test
    fun aSlidersRangeIsKept() {
        val slider = view("android.widget.SeekBar", Rect(480, 940, 1340, 960)) {
            rangeInfo = AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0f, 100f, 35f)
            isEnabled = false
        }
        val tree = SkinNodes.read(view("android.widget.FrameLayout", Rect(0, 0, 1920, 1080)).holding(slider), 1920, 1080)!!
        val read = tree.children.single()
        assertEquals(SkinRange(0f, 100f, 35f), read.range)
        assertEquals(0.35f, read.range!!.fraction!!, 0.001f)
        assertFalse(read.enabled)
    }

    @Test
    fun aScreenTooBigToBeAMenuIsntRead() {
        val root = view("android.widget.FrameLayout", Rect(0, 0, 1920, 1080))
        repeat(SkinNodes.MAX_NODES + 1) { root.holding(view("android.view.View", Rect(0, 0, 10, 10))) }
        assertNull(SkinNodes.read(root, 1920, 1080))
    }
}
