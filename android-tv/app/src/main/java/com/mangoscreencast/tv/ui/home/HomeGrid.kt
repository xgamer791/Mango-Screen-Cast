package com.mangoscreencast.tv.ui.home

import com.mangoscreencast.tv.ui.AppleTv
import kotlin.math.max

/**
 * Where everything on Home goes, on its grid of [COLUMNS] columns and as many rows as it needs. A widget keeps
 * the cell its top-left corner is on, at any column it fits and any row, the top one included; one overlapping
 * a widget placed before it, or not fitting the columns, goes to the first place in reading order where it
 * fits. Apps take the free cells around the widgets in Home's order, reading order. Moving a widget is a cell
 * at a time, jumping over a widget in the way; resizing keeps its corner when the new size fits there.
 *
 * The top row is the dock: a widget there takes that row alone, whatever its size (a Large too), as the dock
 * grows up to hold it, so nothing under it in row 1 is kept free ([rowsAt]).
 *
 * Above the dock, on the wallpaper under the time, are rows for widgets alone, numbered up from -1 ([topRow]
 * says how many there's room for): a widget there stays above the dock, never reaching down into it, and a
 * move jumps it over the dock's edge to the next place it fits. Apps are only ever in the dock and the rows
 * under it.
 */
object HomeGrid {
    const val COLUMNS = 6

    /** A cell of the grid: its column (0 at the left) and row (0 the dock's, -1 and up above it). */
    data class Cell(val column: Int, val row: Int)

    /** A widget on Home: its key, its size, and the cell its top-left corner is on. */
    data class Placed(val key: String, val size: WidgetSize, val column: Int, val row: Int) {
        val cell: Cell get() = Cell(column, row)

        /** The rows it takes where it is: one in the dock, its size's anywhere else. */
        val rows: Int get() = rowsAt(size, row)

        internal fun at(cell: Cell) = copy(column = cell.column, row = cell.row)

        internal fun overlaps(other: Placed) =
            column < other.column + other.size.columns && other.column < column + size.columns &&
                row < other.row + other.rows && other.row < row + rows
    }

    /** An item where it ended up: its corner, and the columns and rows it takes (an app takes one cell). */
    data class Item(val key: String, val column: Int, val row: Int, val columns: Int = 1, val rows: Int = 1)

    /** A Home laid out: its items in reading order, its widgets where they ended up (in the order given), its rows. */
    data class Layout(val items: List<Item>, val widgets: List<Placed>, val rows: Int) {
        fun cell(key: String): Cell? = items.firstOrNull { it.key == key }?.let { Cell(it.column, it.row) }
    }

    enum class Direction(val columns: Int, val rows: Int) { UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0) }

    /** Home laid out, with [top] the topmost row above the dock there's room for (0 for none). */
    fun place(widgets: List<Placed>, apps: List<String>, columns: Int = COLUMNS, top: Int = 0): Layout {
        val placed = mutableListOf<Placed>()
        for (widget in widgets) {
            placed += if (fits(widget, placed, columns, top)) widget else widget.at(firstFree(widget.size, placed, columns, top))
        }
        val taken = HashSet<Cell>()
        for (w in placed) for (c in 0 until w.size.columns) for (r in 0 until w.rows) taken += Cell(w.column + c, w.row + r)
        val items = placed.mapTo(mutableListOf()) { Item(it.key, it.column, it.row, it.size.columns, it.rows) }
        var next = 0
        for (app in apps) {
            while (Cell(next % columns, next / columns) in taken) next++
            items += Item(app, next % columns, next / columns)
            next++
        }
        val rows = items.maxOfOrNull { it.row + it.rows } ?: 0
        return Layout(items.sortedWith(compareBy({ it.row }, { it.column })), placed, rows)
    }

    /**
     * [widget] moved a cell [direction]: onto the next place that way it fits, jumping over the widgets in the way;
     * null when there's none before the edge (the columns, the [top] row, or [rows] at the bottom). A place
     * reaching from above the dock down into it is jumped over too.
     */
    fun moved(
        widget: Placed,
        direction: Direction,
        others: List<Placed>,
        columns: Int = COLUMNS,
        rows: Int = Int.MAX_VALUE,
        top: Int = 0,
    ): Placed? {
        val rest = others.filter { it.key != widget.key }
        var at = widget
        while (true) {
            at = at.copy(column = at.column + direction.columns, row = at.row + direction.rows)
            if (!within(at, columns, top) || at.row + at.rows > rows) return null
            if (!straddles(at) && rest.none { it.overlaps(at) }) return at
        }
    }

    /** [widget] at a new size: on its corner if it fits there, else on the nearest place it does. */
    fun resized(widget: Placed, size: WidgetSize, others: List<Placed>, columns: Int = COLUMNS, top: Int = 0): Placed {
        val rest = others.filter { it.key != widget.key }
        val sized = widget.copy(size = size)
        if (fits(sized, rest, columns, top)) return sized
        val lowest = (rest.maxOfOrNull { it.row + it.rows } ?: 0) + size.rows
        val places = (top..lowest).flatMap { row -> (0..columns - size.columns).map { Cell(it, row) } }
            .filter { fits(sized.at(it), rest, columns, top) }
        val nearest = places.minWith(
            compareBy<Cell> { square(it.column - widget.column) + square(it.row - widget.row) }.thenBy { it.row }.thenBy { it.column },
        )
        return sized.at(nearest)
    }

    /**
     * The first place in reading order, from row [from], where a widget of [size] fits among [others]: where a
     * new widget goes (from the dock), or one that no longer fits where it was (from the [top][topRow] row).
     */
    fun firstFree(size: WidgetSize, others: List<Placed>, columns: Int = COLUMNS, from: Int = 0): Cell {
        require(size.columns <= columns) { "a $size widget is wider than $columns columns" }
        val probe = Placed("", size, 0, 0)
        var row = from
        while (true) {
            for (column in 0..columns - size.columns) {
                if (fits(probe.at(Cell(column, row)), others, columns, from)) return Cell(column, row)
            }
            row++
        }
    }

    /**
     * The topmost row above the dock there's room for under the time with [widgets] where they are (-2, or -1
     * with a Large in the dock, as the dock grows up to hold it), as a row number: 0 for none.
     */
    fun topRow(widgets: List<Placed>): Int {
        val tallest = max(AppleTv.ICON_H, widgets.filter { it.row == 0 }.maxOfOrNull { it.size.heightDp.toFloat() } ?: 0f)
        val dockTop = AppleTv.DOCK_ROW_TOP - AppleTv.DOCK_PADDING - (tallest - AppleTv.ICON_H)
        var rows = 0
        while (dockTop - ABOVE_DOCK_GAP - rows * AppleTv.ROW_PITCH - WidgetSize.SMALL.heightDp >= UNDER_THE_TIME) rows++
        return -rows
    }

    /** Between the dock and the widgets just above it, in dp: the grid's gap between icons. */
    const val ABOVE_DOCK_GAP = AppleTv.ICON_GAP

    /** The highest a widget's top goes, in dp: under the time (30 dp down, its line about 20). */
    const val UNDER_THE_TIME = 56f

    /** The rows a widget of [size] takes with its corner in [row]: the dock's one, else its size's. */
    fun rowsAt(size: WidgetSize, row: Int) = if (row == 0) 1 else size.rows

    /** Inside the columns, and no higher than the [top] row. */
    private fun within(widget: Placed, columns: Int, top: Int) =
        widget.column >= 0 && widget.row >= top && widget.column + widget.size.columns <= columns

    /** Above the dock but reaching down into it, which no widget may. */
    private fun straddles(widget: Placed) = widget.row < 0 && widget.row + widget.rows > 0

    private fun fits(widget: Placed, others: List<Placed>, columns: Int, top: Int) =
        within(widget, columns, top) && !straddles(widget) && others.none { it.overlaps(widget) }

    private fun square(n: Int) = n * n
}
