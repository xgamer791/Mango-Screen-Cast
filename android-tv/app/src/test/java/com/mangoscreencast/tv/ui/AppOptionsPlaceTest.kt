package com.mangoscreencast.tv.ui

import android.app.Application
import android.graphics.Point
import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where an app's options open (AppOptionsActivity.spot): by the icon OK was held on, as tvOS's menus
 * are. Above it and centred on it where there's room (the dock's icons), else beside it; always whole
 * on screen. Here on the TV's 1920 x 1080 px, the sheet 528 x 460 px, 40 px from the edges at least
 * and 28 px from the icon.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppOptionsPlaceTest {
    private fun spot(icon: Rect?) = AppOptionsActivity.spot(icon, 528, 460, 1920, 1080, 40, 28)

    @Test
    fun overAnIconOnTheDockItsAboveItAndCentredOnIt() {
        // The dock's fourth icon, grown with the focus.
        assertEquals(Point(1109 - 264, 807 - 28 - 460), spot(Rect(957, 807, 1261, 990)))
    }

    @Test
    fun overTheDocksEndIconsItStaysOnScreen() {
        assertEquals("the first: as far left as the margin", Point(40, 807 - 28 - 460), spot(Rect(62, 807, 368, 990)))
        assertEquals("the last: as far right as the margin", Point(1920 - 40 - 528, 807 - 28 - 460), spot(Rect(1552, 807, 1858, 990)))
    }

    @Test
    fun withNoRoomAboveItsBesideTheIconOnItsRight() {
        // A row at the top of the screen, once the grid has glided up.
        assertEquals(Point(1261 + 28, 40), spot(Rect(957, 60, 1261, 244)))
        assertEquals("half way down the icon, lower on the screen", Point(1261 + 28, 492 - 230), spot(Rect(957, 400, 1261, 584)))
    }

    @Test
    fun besideAnIconNearTheRightEdgeItsOnItsLeft() {
        assertEquals(Point(1552 - 28 - 528, 40), spot(Rect(1552, 60, 1858, 244)))
    }

    @Test
    fun withNoIconItsAtTheRightOfTheScreenHalfWayDown() {
        assertEquals(Point(1920 - 40 - 528, (1080 - 460) / 2), spot(null))
    }
}
