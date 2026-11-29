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
 * Home's grid with widgets in it: each widget on the cell its corner is on (anywhere it fits, the top row
 * included), apps on the free cells around them in Home's order; moving a widget cell by cell, jumping over
 * another in the way; resizing it in place or to the nearest place it fits.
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
    fun theFirstTimeWidgetsInTheTopRowWithAppsAfterThem() {
        val layout = HomeGrid.place(listOf(weather(MEDIUM, 0, 0), spurs(SMALL, 2, 0)), apps.take(5))
        assertEquals(Cell(0, 0), layout.cell("widget:WEATHER"))
        assertEquals(Cell(2, 0), layout.cell("widget:SPURS"))
        assertEquals(listOf(Cell(3, 0), Cell(4, 0), Cell(5, 0), Cell(0, 1), Cell(1, 1)), apps.take(5).map { layout.cell(it) })
        assertEquals(2, layout.rows)
        val weather = layout.items.first { it.key == "widget:WEATHER" }
        assertEquals(2 to 1, weather.columns to weather.rows)
        // Reading order: the widgets where their corners are, among the apps.
        assertEquals(listOf("widget:WEATHER", "widget:SPURS", "app1", "app2", "app3", "app4", "app5"), layout.items.map { it.key })
    }

    @Test
    fun aLargeInTheTopRowTakesTheDockOnlyAndAppsFlowUnderIt() {
        // The top row is the dock: a widget there takes that row alone, whatever its size.
        val layout = HomeGrid.place(listOf(weather(LARGE, 4, 0)), apps.take(10))
        assertEquals(Cell(4, 0), layout.cell("widget:WEATHER"))
        assertEquals(
            listOf(Cell(0, 0), Cell(1, 0), Cell(2, 0), Cell(3, 0), Cell(0, 1), Cell(1, 1), Cell(2, 1), Cell(3, 1), Cell(4, 1), Cell(5, 1)),
            apps.take(10).map { layout.cell(it) },
        )
        assertEquals(2, layout.rows)
        val large = layout.items.first { it.key == "widget:WEATHER" }
        assertEquals(2 to 1, large.columns to large.rows)
        // A Large at the dock's corner leaves row 1 free for apps.
        val corner = HomeGrid.place(listOf(weather(LARGE, 0, 0)), apps.take(5))
        assertEquals(listOf(Cell(2, 0), Cell(3, 0), Cell(4, 0), Cell(5, 0), Cell(0, 1)), apps.take(5).map { corner.cell(it) })
        // Nothing in row 1 overlaps it, so a widget there keeps its cell.
        val under = HomeGrid.place(listOf(weather(LARGE, 0, 0), spurs(SMALL, 0, 1)), emptyList())
        assertEquals(Cell(0, 1), under.cell("widget:SPURS"))
    }

    @Test
    fun aLargeMovedIntoTheDockTakesOneRowAndTwoAgainOutOfIt() {
        // Up from row 1 into the dock: one row there.
        val up = HomeGrid.moved(weather(LARGE, 0, 1), Direction.UP, listOf(spurs(SMALL, 2, 0)))!!
        assertEquals(weather(LARGE, 0, 0), up)
        assertEquals(1, HomeGrid.place(listOf(up), emptyList()).rows)
        // Down out of the dock: two rows again, so a widget under its second row is in the way and is jumped.
        assertEquals(weather(LARGE, 0, 1), HomeGrid.moved(weather(LARGE, 0, 0), Direction.DOWN, emptyList()))
        assertEquals(weather(LARGE, 0, 3), HomeGrid.moved(weather(LARGE, 0, 0), Direction.DOWN, listOf(spurs(SMALL, 1, 2))))
        // A Small under a Large in the dock goes up only as far as row 1.
        assertEquals(spurs(SMALL, 0, 1), HomeGrid.moved(spurs(SMALL, 0, 2), Direction.UP, listOf(weather(LARGE, 0, 0))))
        assertNull(HomeGrid.moved(spurs(SMALL, 0, 1), Direction.UP, listOf(weather(LARGE, 0, 0))))
        // The rows a caller allows count a Large in the dock as one.
        assertEquals(weather(LARGE, 0, 0), HomeGrid.moved(weather(LARGE, 1, 0), Direction.LEFT, emptyList(), rows = 1))
    }

    @Test
    fun resizingAndNewWidgetsInTheDockTakeItsRowAlone() {
        // A Small in the dock made Large keeps its corner with a widget under it in row 1.
        assertEquals(spurs(LARGE, 2, 0), HomeGrid.resized(spurs(SMALL, 2, 0), LARGE, listOf(weather(MEDIUM, 2, 1))))
        // A new Large fits the dock with row 1 under it taken.
        assertEquals(Cell(0, 0), HomeGrid.firstFree(LARGE, listOf(spurs(MEDIUM, 0, 1))))
    }

    @Test
    fun widgetsOnAnyColumnAndRow() {
        val layout = HomeGrid.place(listOf(weather(LARGE, 1, 1), spurs(MEDIUM, 3, 2)), apps.take(12))
        assertEquals(Cell(1, 1), layout.cell("widget:WEATHER"))
        assertEquals(Cell(3, 2), layout.cell("widget:SPURS"))
        assertEquals(
            listOf(
                Cell(0, 0), Cell(1, 0), Cell(2, 0), Cell(3, 0), Cell(4, 0), Cell(5, 0),
                Cell(0, 1), Cell(3, 1), Cell(4, 1), Cell(5, 1),
                Cell(0, 2), Cell(5, 2),
            ),
            apps.take(12).map { layout.cell(it) },
        )
        assertEquals(3, layout.rows)
    }

    @Test
    fun aWidgetBelowTheAppsMakesTheRowsReachIt() {
        val layout = HomeGrid.place(listOf(spurs(SMALL, 5, 3)), apps.take(3))
        assertEquals(Cell(5, 3), layout.cell("widget:SPURS"))
        assertEquals(listOf(Cell(0, 0), Cell(1, 0), Cell(2, 0)), apps.take(3).map { layout.cell(it) })
        assertEquals(4, layout.rows)
        assertEquals(3, HomeGrid.place(listOf(weather(LARGE, 0, 1)), emptyList()).rows)
    }

    @Test
    fun aWidgetOverlappingAnEarlierOneGoesToTheFirstPlaceItFits() {
        val layout = HomeGrid.place(listOf(weather(MEDIUM, 0, 0), spurs(SMALL, 1, 0)), apps.take(2))
        assertEquals(Cell(0, 0), layout.cell("widget:WEATHER"))
        assertEquals(Cell(2, 0), layout.cell("widget:SPURS"))
        assertEquals(listOf(Cell(3, 0), Cell(4, 0)), apps.take(2).map { layout.cell(it) })

        // A Large over the corner of a Large, the dock full: the first place both rows are free.
        val dock = (0..2).map { Placed("w$it", MEDIUM, 2 * it, 0) }
        val large = HomeGrid.place(dock + listOf(weather(LARGE, 0, 1), spurs(LARGE, 1, 2)), emptyList())
        assertEquals(Cell(2, 1), large.cell("widget:SPURS"))
        assertEquals(dock + listOf(weather(LARGE, 0, 1), spurs(LARGE, 2, 1)), large.widgets)
    }

    @Test
    fun aWidgetThatDoesntFitTheColumnsGoesToTheFirstPlaceItFits() {
        val layout = HomeGrid.place(listOf(spurs(SMALL, 0, 0), weather(MEDIUM, 5, 0)), apps.take(1))
        assertEquals(Cell(1, 0), layout.cell("widget:WEATHER"))
        assertEquals(Cell(3, 0), layout.cell("app1"))
        assertEquals(Cell(0, 0), HomeGrid.place(listOf(weather(LARGE, -1, 2)), emptyList()).cell("widget:WEATHER"))
        assertEquals(Cell(0, 0), HomeGrid.place(listOf(weather(SMALL, 2, -1)), emptyList()).cell("widget:WEATHER"))
    }

    @Test
    fun fewerColumns() {
        val layout = HomeGrid.place(listOf(weather(MEDIUM, 1, 0)), apps.take(3), columns = 3)
        assertEquals(listOf(Cell(0, 0), Cell(0, 1), Cell(1, 1)), apps.take(3).map { layout.cell(it) })
    }

    @Test
    fun movingOneCellEachWay() {
        val w = spurs(SMALL, 2, 1)
        assertEquals(spurs(SMALL, 3, 1), HomeGrid.moved(w, Direction.RIGHT, emptyList()))
        assertEquals(spurs(SMALL, 1, 1), HomeGrid.moved(w, Direction.LEFT, emptyList()))
        assertEquals(spurs(SMALL, 2, 0), HomeGrid.moved(w, Direction.UP, emptyList()))
        assertEquals(spurs(SMALL, 2, 2), HomeGrid.moved(w, Direction.DOWN, emptyList()))
        // A wide one moves a cell at a time too.
        assertEquals(weather(LARGE, 1, 0), HomeGrid.moved(weather(LARGE, 0, 0), Direction.RIGHT, emptyList()))
    }

    @Test
    fun movingJumpsOverAWidgetInTheWay() {
        val medium = weather(MEDIUM, 1, 0)
        assertEquals(spurs(SMALL, 3, 0), HomeGrid.moved(spurs(SMALL, 0, 0), Direction.RIGHT, listOf(medium)))
        assertEquals(spurs(SMALL, 0, 0), HomeGrid.moved(spurs(SMALL, 3, 0), Direction.LEFT, listOf(medium)))
        val large = weather(LARGE, 0, 1)
        assertEquals(spurs(SMALL, 0, 3), HomeGrid.moved(spurs(SMALL, 0, 0), Direction.DOWN, listOf(large)))
        assertEquals(spurs(SMALL, 0, 0), HomeGrid.moved(spurs(SMALL, 0, 3), Direction.UP, listOf(large)))
        // A Medium moving up beside a Large: the Large's column only overlaps it there.
        assertEquals(spurs(MEDIUM, 1, 0), HomeGrid.moved(spurs(MEDIUM, 1, 3), Direction.UP, listOf(large)))
    }

    @Test
    fun movingStopsAtTheEdges() {
        assertNull(HomeGrid.moved(spurs(SMALL, 5, 2), Direction.RIGHT, emptyList()))
        assertNull(HomeGrid.moved(weather(MEDIUM, 4, 2), Direction.RIGHT, emptyList()))
        assertNull(HomeGrid.moved(spurs(SMALL, 0, 2), Direction.LEFT, emptyList()))
        assertNull(HomeGrid.moved(spurs(SMALL, 3, 0), Direction.UP, emptyList()))
        // The rows a caller allows: its bottom can't go past them.
        assertNull(HomeGrid.moved(weather(LARGE, 0, 2), Direction.DOWN, emptyList(), rows = 4))
        assertEquals(weather(LARGE, 0, 2), HomeGrid.moved(weather(LARGE, 0, 1), Direction.DOWN, emptyList(), rows = 4))
    }

    @Test
    fun movingCantJumpPastTheEdge() {
        // The only places that way are taken, then the edge.
        assertNull(HomeGrid.moved(spurs(SMALL, 3, 0), Direction.RIGHT, listOf(weather(MEDIUM, 4, 0))))
        assertNull(HomeGrid.moved(spurs(SMALL, 0, 2), Direction.UP, listOf(weather(LARGE, 0, 0), Placed("w", MEDIUM, 0, 1))))
        assertNull(HomeGrid.moved(spurs(SMALL, 0, 0), Direction.DOWN, listOf(weather(LARGE, 0, 1)), rows = 3))
    }

    @Test
    fun movingIgnoresItselfAmongTheOthers() {
        val w = spurs(SMALL, 2, 0)
        assertEquals(spurs(SMALL, 3, 0), HomeGrid.moved(w, Direction.RIGHT, listOf(w, weather(MEDIUM, 0, 0))))
    }

    @Test
    fun resizingKeepsTheCornerWhenTheNewSizeFitsThere() {
        assertEquals(spurs(MEDIUM, 2, 0), HomeGrid.resized(spurs(SMALL, 2, 0), MEDIUM, listOf(weather(MEDIUM, 0, 0))))
        assertEquals(spurs(LARGE, 2, 0), HomeGrid.resized(spurs(SMALL, 2, 0), LARGE, listOf(weather(MEDIUM, 0, 0))))
        assertEquals(weather(SMALL, 0, 0), HomeGrid.resized(weather(LARGE, 0, 0), SMALL, listOf(spurs(SMALL, 2, 0))))
    }

    @Test
    fun resizingMovesToTheNearestPlaceItFits() {
        // At the right edge: a column to the left.
        assertEquals(spurs(MEDIUM, 4, 1), HomeGrid.resized(spurs(SMALL, 5, 1), MEDIUM, emptyList()))
        // A neighbour to the right: the cell below is nearer than the one past the neighbour.
        assertEquals(spurs(MEDIUM, 0, 1), HomeGrid.resized(spurs(SMALL, 0, 0), MEDIUM, listOf(weather(SMALL, 1, 0))))
        // A widget below: the Large goes a column over, where both rows are free.
        assertEquals(weather(LARGE, 1, 2), HomeGrid.resized(weather(MEDIUM, 0, 2), LARGE, listOf(spurs(SMALL, 0, 3), Placed("w", SMALL, 0, 1))))
        // Hemmed in on the top row: below the others.
        val row = (1..5).map { Placed("w$it", SMALL, it, 0) }
        assertEquals(spurs(MEDIUM, 0, 1), HomeGrid.resized(spurs(SMALL, 0, 0), MEDIUM, row))
    }

    @Test
    fun aNewWidgetGoesToTheFirstPlaceItFits() {
        assertEquals(Cell(0, 0), HomeGrid.firstFree(MEDIUM, emptyList()))
        val top = listOf(weather(MEDIUM, 0, 0), spurs(SMALL, 2, 0))
        assertEquals(Cell(3, 0), HomeGrid.firstFree(SMALL, top))
        assertEquals(Cell(3, 0), HomeGrid.firstFree(LARGE, top))
        assertEquals(Cell(0, 1), HomeGrid.firstFree(LARGE, top + Placed("w", MEDIUM, 4, 0)))
        assertEquals(Cell(0, 1), HomeGrid.firstFree(SMALL, (0..5).map { Placed("w$it", SMALL, it, 0) }))
    }

    @Test
    fun aboveTheDockThereIsRoomForTwoRowsOrOneWithALargeInTheDock() {
        assertEquals(-2, HomeGrid.topRow(emptyList()))
        assertEquals(-2, HomeGrid.topRow(listOf(weather(MEDIUM, 0, 0), spurs(SMALL, 2, 0))))
        assertEquals("a Large in the dock grows it up into the second", -1, HomeGrid.topRow(listOf(weather(LARGE, 0, 0))))
        assertEquals("a Large under the dock takes no room above it", -2, HomeGrid.topRow(listOf(weather(LARGE, 0, 1))))
    }

    @Test
    fun widgetsAboveTheDockKeepTheirCellsAndTheAppsStartInTheDock() {
        val layout = HomeGrid.place(listOf(weather(LARGE, 0, -2), spurs(SMALL, 5, -1)), apps.take(7), top = -2)
        assertEquals(listOf(weather(LARGE, 0, -2), spurs(SMALL, 5, -1)), layout.widgets)
        assertEquals((0..5).map { Cell(it, 0) } + Cell(0, 1), apps.take(7).map { layout.cell(it) })
        assertEquals(listOf("widget:WEATHER", "widget:SPURS") + apps.take(7), layout.items.map { it.key })
    }

    @Test
    fun noWidgetAboveTheDockReachesDownIntoItOrAboveTheTopRow() {
        val reaching = HomeGrid.place(listOf(weather(LARGE, 2, -1)), apps.take(3), top = -2)
        assertEquals("to the first place it fits, from the top row", weather(LARGE, 0, -2), reaching.widgets[0])
        val tooHigh = HomeGrid.place(listOf(spurs(SMALL, 3, -3)), apps.take(3), top = -2)
        assertEquals(spurs(SMALL, 0, -2), tooHigh.widgets[0])
        val noRoom = HomeGrid.place(listOf(spurs(SMALL, 3, -1)), apps.take(3))
        assertEquals("with no room above, in the dock", spurs(SMALL, 0, 0), noRoom.widgets[0])
    }

    @Test
    fun movedUpOutOfTheDockOverItsEdgeAndBackDown() {
        assertEquals(spurs(SMALL, 2, -1), HomeGrid.moved(spurs(SMALL, 2, 0), Direction.UP, emptyList(), top = -2))
        assertEquals(spurs(SMALL, 2, -2), HomeGrid.moved(spurs(SMALL, 2, -1), Direction.UP, emptyList(), top = -2))
        assertNull("not above the top row", HomeGrid.moved(spurs(SMALL, 2, -2), Direction.UP, emptyList(), top = -2))
        assertNull("nor above the dock with no room there", HomeGrid.moved(spurs(SMALL, 2, 0), Direction.UP, emptyList()))
        // A Large can't sit in row -1 (it would reach into the dock): up from the dock it goes to row -2, and back.
        assertEquals(weather(LARGE, 0, -2), HomeGrid.moved(weather(LARGE, 0, 0), Direction.UP, emptyList(), top = -2))
        assertEquals(weather(LARGE, 0, 0), HomeGrid.moved(weather(LARGE, 0, -2), Direction.DOWN, emptyList(), top = -2))
        // Across above the dock, jumping a widget in the way.
        assertEquals(spurs(SMALL, 2, -1), HomeGrid.moved(spurs(SMALL, 5, -1), Direction.LEFT, listOf(weather(MEDIUM, 3, -1)), top = -2))
    }

    @Test
    fun resizedAboveTheDockStaysAboveIt() {
        assertEquals(
            "a Large from row -1 would reach into the dock: the nearest place is a row up",
            weather(LARGE, 0, -2),
            HomeGrid.resized(weather(SMALL, 0, -1), LARGE, emptyList(), top = -2),
        )
        assertEquals(weather(MEDIUM, 0, -1), HomeGrid.resized(weather(SMALL, 0, -1), MEDIUM, emptyList(), top = -2))
    }
}
