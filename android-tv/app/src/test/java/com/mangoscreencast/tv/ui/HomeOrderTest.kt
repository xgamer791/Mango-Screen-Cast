package com.mangoscreencast.tv.ui

import com.mangoscreencast.tv.ui.HomeOrder.Direction.DOWN
import com.mangoscreencast.tv.ui.HomeOrder.Direction.LEFT
import com.mangoscreencast.tv.ui.HomeOrder.Direction.RIGHT
import com.mangoscreencast.tv.ui.HomeOrder.Direction.UP
import org.junit.Assert.assertEquals
import org.junit.Test

/** Home's saved order, and where a lifted tile goes with each arrow, as tvOS 26.5's Home moves an app. */
class HomeOrderTest {
    @Test
    fun theSavedOrderWinsAndANewTileGoesAtTheEnd() {
        val tiles = listOf("a", "b", "c", "d", "new")
        assertEquals(listOf("c", "a", "d", "b", "new"), HomeOrder.arrange(tiles, listOf("c", "a", "d", "b")))
    }

    @Test
    fun aTileThatWentIsForgottenAndNothingSavedKeepsHomesOwnOrder() {
        assertEquals(listOf("b", "a", "c"), HomeOrder.arrange(listOf("a", "b", "c"), listOf("gone", "b", "b")))
        assertEquals(listOf("a", "b", "c"), HomeOrder.arrange(listOf("a", "b", "c"), emptyList()))
    }

    @Test
    fun theOrderSurvivesBeingSaved() {
        val order = listOf("shortcut:NEWS", "app:Netflix", "pkg:com.example.tv")
        assertEquals(order, HomeOrder.parse(HomeOrder.format(order)))
        assertEquals(emptyList<String>(), HomeOrder.parse(null))
    }

    // tvOS 26.5's Home with 11 apps, six across (evidence run9–12): rows 0–5 and 6–10.

    @Test
    fun leftAndRightStopAtTheEndsOfTheRow() {
        assertEquals(6, HomeOrder.moved(6, LEFT, 11))
        assertEquals(0, HomeOrder.moved(0, LEFT, 11))
        assertEquals(2, HomeOrder.moved(3, LEFT, 11))
        assertEquals(4, HomeOrder.moved(3, RIGHT, 11))
        assertEquals(5, HomeOrder.moved(5, RIGHT, 11))
        assertEquals(10, HomeOrder.moved(10, RIGHT, 11))
    }

    @Test
    fun upAndDownGoARowAndDownOntoAShorterRowLandsOnItsEnd() {
        assertEquals(1, HomeOrder.moved(7, UP, 11))
        assertEquals(3, HomeOrder.moved(3, UP, 11))
        assertEquals(7, HomeOrder.moved(1, DOWN, 11))
        assertEquals(10, HomeOrder.moved(5, DOWN, 11))
        assertEquals(8, HomeOrder.moved(8, DOWN, 11))
    }

    @Test
    fun aTileInTheOnlyRowCanOnlyGoSideways() {
        assertEquals(2, HomeOrder.moved(2, UP, 4))
        assertEquals(2, HomeOrder.moved(2, DOWN, 4))
        assertEquals(3, HomeOrder.moved(2, RIGHT, 4))
        assertEquals(3, HomeOrder.moved(3, RIGHT, 4))
    }

    @Test
    fun aDeletedTileStaysDeletedUntilItsAppIsInstalledAgain() {
        val deleted = mapOf("page:SPORTS" to 1_000L, "pkg:com.example.builtin" to 1_000L, "app:Hulu" to 1_000L)
        val installedAt = mapOf("pkg:com.example.builtin" to 10L, "app:Hulu" to 2_000L)
        // Sports has no app; the built-in app was there before it was deleted; Hulu was installed again after.
        assertEquals(setOf("page:SPORTS", "pkg:com.example.builtin"), HomeOrder.stillDeleted(deleted) { installedAt[it] }.keys)
    }

    @Test
    fun theDeletedTilesSurviveBeingSaved() {
        val deleted = mapOf("page:SPORTS" to 1_795_978_000_000L, "app:HBO Max" to 5L)
        assertEquals(deleted, HomeOrder.parseDeleted(HomeOrder.formatDeleted(deleted)))
        val deleting = mapOf("app:Hulu" to "com.hulu.livingroomplus")
        assertEquals(deleting, HomeOrder.parseDeleting(HomeOrder.formatDeleting(deleting)))
        assertEquals(emptyMap<String, Long>(), HomeOrder.parseDeleted(null))
    }
}
