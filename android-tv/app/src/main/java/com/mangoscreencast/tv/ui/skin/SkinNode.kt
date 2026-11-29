package com.mangoscreencast.tv.ui.skin

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** A piece of the screen, in px: where one of the TV's own views is. */
data class SkinBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = (right - left).coerceAtLeast(0)
    val height get() = (bottom - top).coerceAtLeast(0)

    /** Nothing of it is on screen. */
    val empty get() = right <= left || bottom <= top

    /** The smallest piece that holds this one and `other`; one that's empty adds nothing. */
    fun union(other: SkinBounds): SkinBounds = when {
        empty -> other
        other.empty -> this
        else -> SkinBounds(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))
    }

    /** Whether all of `other` is inside it. */
    fun holds(other: SkinBounds) =
        !other.empty && other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    /** How many px across, and down, it shares with `other`. */
    fun sharedAcross(other: SkinBounds) = (minOf(right, other.right) - maxOf(left, other.left)).coerceAtLeast(0)
    fun sharedDown(other: SkinBounds) = (minOf(bottom, other.bottom) - maxOf(top, other.top)).coerceAtLeast(0)

    /** It, `by` px bigger on every side, kept on a screen `width` by `height`. */
    fun grown(by: Int, width: Int, height: Int) = SkinBounds(
        (left - by).coerceAtLeast(0), (top - by).coerceAtLeast(0), (right + by).coerceAtMost(width), (bottom + by).coerceAtMost(height),
    )

    companion object {
        val NONE = SkinBounds(0, 0, 0, 0)
    }
}

/** What a slider can be set to, and what it's at. */
data class SkinRange(val min: Float, val max: Float, val current: Float) {
    /** How far along it is, 0 to 1; null for a range that makes no sense. */
    val fraction: Float?
        get() {
            val span = max - min
            if (span.isNaN() || current.isNaN() || span <= 0f) return null
            return ((current - min) / span).coerceIn(0f, 1f)
        }
}

/**
 * One view of one of the TV's own menus, as the accessibility service sees it: what kind of view it is,
 * its name in its app, what it says, where it is, and what state it's in. A menu's views make a tree
 * ([children]), which is all Mango knows of the menu it re-draws (SkinExtract reads it; StockMenuSkin
 * shows what it read). It holds nothing of Android's, so a test can make one by hand, or from a
 * `uiautomator dump` of the real menu.
 */
class SkinNode(
    val className: String = "",
    /** Its view's name, as "package:id/name", where its app gives one. */
    val viewId: String? = null,
    val text: String? = null,
    val description: String? = null,
    val bounds: SkinBounds = SkinBounds.NONE,
    val focusable: Boolean = false,
    val focused: Boolean = false,
    val clickable: Boolean = false,
    val checkable: Boolean = false,
    val checked: Boolean = false,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    /** A slider's range; null for anything else (and for every node of a `uiautomator dump`, which has none). */
    val range: SkinRange? = null,
    val packageName: String? = null,
    val children: List<SkinNode> = emptyList(),
) {
    /** The view's own name, without its package: "title" for "android:id/title". */
    val idName: String get() = viewId?.substringAfterLast('/').orEmpty()
}

/**
 * Makes the tree of [SkinNode]s from the accessibility service's own nodes: the views that are on screen,
 * as `uiautomator dump` lists them (ones out of sight left out, each one's place cut off at the screen's
 * edge), so what the service reads on the TV is what the real dumps in the tests are.
 */
object SkinNodes {
    /** A menu is a few hundred views at most; a tree bigger or deeper than this isn't read at all. */
    const val MAX_NODES = 1500
    const val MAX_DEPTH = 80

    /** The tree under `root`, on a screen `width` by `height` px; null if it's too big to be a menu. */
    fun read(root: AccessibilityNodeInfo, width: Int, height: Int): SkinNode? {
        val left = intArrayOf(MAX_NODES)
        val node = read(root, width, height, 0, left)
        return if (left[0] < 0) null else node
    }

    private fun read(info: AccessibilityNodeInfo, width: Int, height: Int, depth: Int, left: IntArray): SkinNode? {
        if (--left[0] < 0 || depth > MAX_DEPTH) {
            left[0] = -1
            return null
        }
        val children = ArrayList<SkinNode>()
        for (at in 0 until info.childCount) {
            val child = info.getChild(at) ?: continue
            if (!child.isVisibleToUser) continue
            val read = read(child, width, height, depth + 1, left) ?: return null
            children += read
        }
        val place = Rect()
        info.getBoundsInScreen(place)
        return SkinNode(
            className = info.className?.toString().orEmpty(),
            viewId = info.viewIdResourceName,
            text = info.text?.toString(),
            description = info.contentDescription?.toString(),
            bounds = SkinBounds(
                place.left.coerceIn(0, width), place.top.coerceIn(0, height),
                place.right.coerceIn(0, width), place.bottom.coerceIn(0, height),
            ),
            focusable = info.isFocusable,
            focused = info.isFocused,
            clickable = info.isClickable,
            checkable = info.isCheckable,
            checked = info.isChecked,
            selected = info.isSelected,
            enabled = info.isEnabled,
            range = info.rangeInfo?.let { SkinRange(it.min, it.max, it.current) },
            packageName = info.packageName?.toString(),
            children = children,
        )
    }
}
