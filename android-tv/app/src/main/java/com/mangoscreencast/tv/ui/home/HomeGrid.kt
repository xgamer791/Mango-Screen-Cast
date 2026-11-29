package com.mangoscreencast.tv.ui.home

import com.mangoscreencast.tv.ui.AppleTv
import kotlin.math.max

/**
 * Where everything on Home goes, on its grid of [COLUMNS] columns. Row 0 is the dock, and it's apps alone: no
 * widget is ever in it or reaches into it (Chris: "I don't want widgets to be placed in the main bar"). Widgets
 * go above it, on the wallpaper under the time (rows -1 and [TOP_ROW]), or in the rows under it (1 and on),
 * where apps take the free cells around them in Home's order, reading order. A widget keeps the cell its
 * top-left corner is on wherever it fits; one that doesn't (overlapping one placed before it, past the columns,
 * or in the dock) goes to the nearest place it does. Moving a widget is a cell at a time, jumping over a widget
 * in the way and over the dock; resizing keeps its corner when the new size fits there.
 */
object HomeGrid {
    const val COLUMNS = 6

    /** A cell of the grid: its column (0 at the left) and row (0 the dock's, -1 and -2 above it, 1 and on under it). */
    data class Cell(val column: Int, val row: Int)

    /** A widget on Home: its key, its size, and the cell its top-left corner is on. */
    data class Placed(val key: String, val size: WidgetSize, val column: Int, val row: Int) {
        val cell: Cell get() = Cell(column, row)

        val rows: Int get() = size.rows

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

    /** Home laid out: its widgets where they are or the nearest place they fit, then its apps round them. */
    fun place(widgets: List<Placed>, apps: List<String>, columns: Int = COLUMNS, top: Int = TOP_ROW): Layout {
        val placed = mutableListOf<Placed>()
        for (widget in widgets) {
            placed += if (fits(widget, placed, columns, top)) widget else nearest(widget, placed, columns, top)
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
     * null when there's none before the edge (the columns, the [top] row, or [rows] at the bottom). The dock is
     * jumped over too, as is a place above it reaching down into it.
     */
    fun moved(
        widget: Placed,
        direction: Direction,
        others: List<Placed>,
        columns: Int = COLUMNS,
        rows: Int = Int.MAX_VALUE,
        top: Int = TOP_ROW,
    ): Placed? {
        val rest = others.filter { it.key != widget.key }
        var at = widget
        while (true) {
            at = at.copy(column = at.column + direction.columns, row = at.row + direction.rows)
            if (!within(at, columns, top) || at.row + at.rows > rows) return null
            if (!inDock(at) && rest.none { it.overlaps(at) }) return at
        }
    }

    /** [widget] at a new size: on its corner if it fits there, else on the nearest place it does. */
    fun resized(widget: Placed, size: WidgetSize, others: List<Placed>, columns: Int = COLUMNS, top: Int = TOP_ROW): Placed {
        val rest = others.filter { it.key != widget.key }
        val sized = widget.copy(size = size)
        return if (fits(sized, rest, columns, top)) sized else nearest(sized, rest, columns, top)
    }

    /** The place nearest [widget]'s corner where it fits among [others]; of two as near, the higher, then the left. */
    private fun nearest(widget: Placed, others: List<Placed>, columns: Int, top: Int): Placed {
        val lowest = max(widget.row, others.maxOfOrNull { it.row + it.rows } ?: 0) + widget.rows + 1
        val places = (top..lowest).flatMap { row -> (0..columns - widget.size.columns).map { Cell(it, row) } }
            .filter { fits(widget.at(it), others, columns, top) }
        val nearest = places.minWith(
            compareBy<Cell> { square(it.column - widget.column) + square(it.row - widget.row) }.thenBy { it.row }.thenBy { it.column },
        )
        return widget.at(nearest)
    }

    /**
     * Where a new widget goes: the first place it fits in reading order, from the top row under the time down to
     * the one over the dock, then the rows under the dock.
     */
    fun firstFree(size: WidgetSize, others: List<Placed>, columns: Int = COLUMNS, top: Int = TOP_ROW): Cell {
        require(size.columns <= columns) { "a $size widget is wider than $columns columns" }
        val probe = Placed("", size, 0, 0)
        for (row in (top..-1).asSequence() + generateSequence(1) { it + 1 }) {
            for (column in 0..columns - size.columns) {
                if (fits(probe.at(Cell(column, row)), others, columns, top)) return Cell(column, row)
            }
        }
        error("unreachable")
    }

    /**
     * The topmost row above the dock: two fit between the time and the dock, hung from the time (Chris: "move the
     * widgets up closer to the time"): row -2's top at [UNDER_THE_TIME], row -1's a row (130 dp) under it, its
     * bottom at 319, 73 dp over the dock.
     */
    const val TOP_ROW = -2

    /** The top of the rows above the dock, in dp: 16 under the time (30 dp down, its line 18 tall). */
    const val UNDER_THE_TIME = 64f

    /** Where row [row] above the dock starts, in dp from the top of the page. */
    fun aboveDockTop(row: Int) = UNDER_THE_TIME + (row - TOP_ROW) * AppleTv.ROW_PITCH

    /** Inside the columns, and no higher than the [top] row. */
    private fun within(widget: Placed, columns: Int, top: Int) =
        widget.column >= 0 && widget.row >= top && widget.column + widget.size.columns <= columns

    /** In the dock, or reaching into it from above: no widget may be. */
    private fun inDock(widget: Placed) = widget.row <= 0 && widget.row + widget.rows > 0

    private fun fits(widget: Placed, others: List<Placed>, columns: Int, top: Int) =
        within(widget, columns, top) && !inDock(widget) && others.none { it.overlaps(widget) }

    private fun square(n: Int) = n * n
}
