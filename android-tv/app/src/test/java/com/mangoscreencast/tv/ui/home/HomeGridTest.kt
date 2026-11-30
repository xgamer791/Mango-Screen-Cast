package com.mangoscreencast.tv.ui.home

import com.mangoscreencast.tv.ui.home.HomeGrid.Cell
import com.mangoscreencast.tv.ui.home.HomeGrid.Direction
import com.mangoscreencast.tv.ui.home.HomeGrid.Placed
import com.mangoscreencast.tv.ui.home.WidgetSize.LARGE
import com.mangoscreencast.tv.ui.home.WidgetSize.MEDIUM
import com.mangoscreencast.tv.ui.home.WidgetSize.SMALL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Home's grid with widgets on it: the dock (row 0) apps alone, widgets above it (rows -1 and -2) or under it,
 * each on the cell its corner is on wherever it fits, else the nearest place it does; apps on the free cells
 * round them in Home's order; moving a widget cell by cell, jumping over another in the way and over the dock;
 * resizing it in place or to the nearest place it fits.
 */
class HomeGridTest {
    private val apps = (1..14).map { "app$it" }

    private fun weather(size: WidgetSize, column: Int, row: Int) = Placed("widget:WEATHER", size, column, row)
    private fun spurs(size: WidgetSize, column: Int, row: Int) = Placed("widget:SPURS", size, column, row)

    @Test
    fun theSizesAndTheCellsTheyTake() {
        assertEquals(listOf(1 to 1, 2 to 1, 2 to 2), WidgetSize.entries.map { it.columns to it.rows })
        assertEquals(listOf(125 to 125, 274 to 125, 274 to 255), WidgetSize.entries.map { it.widthDp to it.heightDp })
    }

    @Test
    fun appsOnlyFillTheRowsInOrder() {
        val layout = HomeGrid.place(emptyList(), apps.take(8))
        assertEquals((0..5).map { Cell(it, 0) } + listOf(Cell(0, 1), Cell(1, 1)), apps.take(8).map { layout.cell(it) })
        assertEquals(2, layout.rows)
        assertEquals(apps.take(8), layout.items.map { it.key })
        assertEquals(0, HomeGrid.place(emptyList(), emptyList()).rows)
    }

    @Test
    fun theFirstTimeTheWidgetsAreUnderTheTimeAndTheAppsFillTheDock() {
        val widgets = HomeScreenSettings.Widget.entries.filter { it.onAtFirst }.map { Placed(it.key, it.size, it.column, it.row) }
        assertEquals(listOf(weather(MEDIUM, 0, -2), spurs(SMALL, 2, -2)), widgets)
        val layout = HomeGrid.place(widgets, apps.take(8))
        assertEquals(widgets, layout.widgets)
        assertEquals((0..5).map { Cell(it, 0) } + listOf(Cell(0, 1), Cell(1, 1)), apps.take(8).map { layout.cell(it) })
        assertEquals(listOf("widget:WEATHER", "widget:SPURS") + apps.take(8), layout.items.map { it.key })
    }

    @Test
    fun widgetsUnderTheDockWithTheAppsFlowingRoundThem() {
        val layout = HomeGrid.place(listOf(weather(LARGE, 0, 1), spurs(MEDIUM, 2, 2)), apps)
        assertEquals((0..5).map { Cell(it, 0) }, apps.take(6).map { layout.cell(it) })
        assertEquals(
            listOf(Cell(2, 1), Cell(3, 1), Cell(4, 1), Cell(5, 1), Cell(4, 2), Cell(5, 2), Cell(0, 3), Cell(1, 3)),
            apps.drop(6).map { layout.cell(it) },
        )
        assertEquals(4, layout.rows)
        assertEquals(HomeGrid.Item("widget:WEATHER", 0, 1, 2, 2), layout.items.first { it.key == "widget:WEATHER" })
    }

    @Test
    fun noWidgetIsEverInTheDock() {
        // Saved in the dock (as Mango before this kept them): to the nearest place out of it, above it first.
        val kept = HomeGrid.place(listOf(weather(MEDIUM, 0, 0), spurs(MEDIUM, 2, 0)), apps.take(6))
        assertEquals(listOf(weather(MEDIUM, 0, -1), spurs(MEDIUM, 2, -1)), kept.widgets)
        assertEquals("the dock all apps", (0..5).map { Cell(it, 0) }, apps.take(6).map { kept.cell(it) })
        // A Large in the dock: under it is nearer than two rows up.
        assertEquals(weather(LARGE, 0, 1), HomeGrid.place(listOf(weather(LARGE, 0, 0)), apps).widgets[0])
        // A Large on row -1 would reach down into the dock: a row up.
        assertEquals(weather(LARGE, 2, -2), HomeGrid.place(listOf(weather(LARGE, 2, -1)), apps).widgets[0])
    }

    @Test
    fun aWidgetThatDoesntFitGoesToTheNearestPlaceItDoes() {
        val overlapping = HomeGrid.place(listOf(weather(MEDIUM, 0, -1), spurs(SMALL, 1, -1)), apps)
        assertEquals("as near up as right: the higher", spurs(SMALL, 1, -2), overlapping.widgets[1])
        assertEquals("never above the top row", spurs(SMALL, 3, -2), HomeGrid.place(listOf(spurs(SMALL, 3, -3)), apps).widgets[0])
        assertEquals("never past the columns", weather(MEDIUM, 4, 1), HomeGrid.place(listOf(weather(MEDIUM, 5, 1)), apps).widgets[0])
    }

    @Test
    fun movedACellAtATimeJumpingOverTheDock() {
        assertEquals(spurs(SMALL, 2, -2), HomeGrid.moved(spurs(SMALL, 2, -1), Direction.UP, emptyList()))
        assertNull("not above the top row", HomeGrid.moved(spurs(SMALL, 2, -2), Direction.UP, emptyList()))
        assertEquals("down over the dock", spurs(SMALL, 2, 1), HomeGrid.moved(spurs(SMALL, 2, -1), Direction.DOWN, emptyList()))
        assertEquals("and back up over it", spurs(SMALL, 2, -1), HomeGrid.moved(spurs(SMALL, 2, 1), Direction.UP, emptyList()))
        assertEquals(spurs(SMALL, 2, 2), HomeGrid.moved(spurs(SMALL, 2, 1), Direction.DOWN, emptyList()))
        // A Large can't be on row -1 (it would reach into the dock): from under the dock up to row -2, and back.
        assertEquals(weather(LARGE, 0, -2), HomeGrid.moved(weather(LARGE, 0, 1), Direction.UP, emptyList()))
        assertEquals(weather(LARGE, 0, 1), HomeGrid.moved(weather(LARGE, 0, -2), Direction.DOWN, emptyList()))
    }

    @Test
    fun movedAcrossJumpingAWidgetInTheWayButNeverPastTheEdges() {
        assertEquals(spurs(SMALL, 2, -1), HomeGrid.moved(spurs(SMALL, 5, -1), Direction.LEFT, listOf(weather(MEDIUM, 3, -1))))
        assertNull(HomeGrid.moved(weather(MEDIUM, 4, -1), Direction.RIGHT, emptyList()))
        assertNull(HomeGrid.moved(spurs(SMALL, 0, 1), Direction.LEFT, emptyList()))
        assertNull("no further than the rows given", HomeGrid.moved(spurs(SMALL, 0, 2), Direction.DOWN, emptyList(), rows = 3))
        assertEquals(
            "down past a widget under it",
            spurs(SMALL, 0, 3),
            HomeGrid.moved(spurs(SMALL, 0, 1), Direction.DOWN, listOf(weather(SMALL, 0, 2))),
        )
    }

    @Test
    fun resizedOnItsCornerOrTheNearestPlaceItFits() {
        assertEquals(weather(MEDIUM, 0, -1), HomeGrid.resized(weather(SMALL, 0, -1), MEDIUM, emptyList()))
        assertEquals("a Large from row -1 would reach into the dock: a row up", weather(LARGE, 0, -2), HomeGrid.resized(weather(SMALL, 0, -1), LARGE, emptyList()))
        assertEquals(weather(MEDIUM, 4, 1), HomeGrid.resized(weather(SMALL, 5, 1), MEDIUM, emptyList()))
        assertEquals(weather(LARGE, 0, 1), HomeGrid.resized(weather(MEDIUM, 0, 1), LARGE, listOf(spurs(SMALL, 2, 1))))
        assertEquals(
            "round a widget in the way: as near left as down, the higher",
            weather(MEDIUM, 1, 1),
            HomeGrid.resized(weather(SMALL, 2, 1), MEDIUM, listOf(spurs(SMALL, 3, 1))),
        )
    }

    @Test
    fun aNewWidgetGoesUnderTheTimeFirst() {
        assertEquals(Cell(0, -2), HomeGrid.firstFree(MEDIUM, emptyList()))
        assertEquals(Cell(2, -2), HomeGrid.firstFree(SMALL, listOf(weather(MEDIUM, 0, -2))))
        assertEquals("then the row under it", Cell(0, -1), HomeGrid.firstFree(MEDIUM, listOf(0, 2, 4).map { weather(MEDIUM, it, -2).copy(key = "w$it") }))
        assertEquals("a Large takes both rows above", Cell(0, -2), HomeGrid.firstFree(LARGE, emptyList()))
        val above = listOf(0, 2, 4).flatMap { c -> listOf(weather(MEDIUM, c, -1).copy(key = "a$c"), weather(MEDIUM, c, -2).copy(key = "b$c")) }
        assertEquals("with no room above, under the dock", Cell(0, 1), HomeGrid.firstFree(SMALL, above))
    }
}
