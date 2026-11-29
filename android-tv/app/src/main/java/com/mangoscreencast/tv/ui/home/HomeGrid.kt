package com.mangoscreencast.tv.ui.home

/**
 * Where everything on Home goes, on its grid of [COLUMNS] columns and as many rows as it needs. A widget keeps
 * the cell its top-left corner is on, at any column it fits and any row, the top one included; one overlapping
 * a widget placed before it, or not fitting the columns, goes to the first place in reading order where it
 * fits. Apps take the free cells around the widgets in Home's order, reading order. Moving a widget is a cell
 * at a time, jumping over a widget in the way; resizing keeps its corner when the new size fits there.
 *
 * The top row is the dock: a widget there takes that row alone, whatever its size (a Large too), as the dock
 * grows up to hold it, so nothing under it in row 1 is kept free ([rowsAt]).
 */
object HomeGrid {
    const val COLUMNS = 6

    /** A cell of the grid: its column (0 at the left) and row (0 at the top). */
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

    fun place(widgets: List<Placed>, apps: List<String>, columns: Int = COLUMNS): Layout {
        val placed = mutableListOf<Placed>()
        for (widget in widgets) {
            placed += if (fits(widget, placed, columns)) widget else widget.at(firstFree(widget.size, placed, columns))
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
     * null when there's none before the edge (the columns, the top row, or [rows] at the bottom).
     */
    fun moved(widget: Placed, direction: Direction, others: List<Placed>, columns: Int = COLUMNS, rows: Int = Int.MAX_VALUE): Placed? {
        val rest = others.filter { it.key != widget.key }
        var at = widget
        while (true) {
            at = at.copy(column = at.column + direction.columns, row = at.row + direction.rows)
            if (!inside(at, columns) || at.row + at.rows > rows) return null
            if (rest.none { it.overlaps(at) }) return at
        }
    }

    /** [widget] at a new size: on its corner if it fits there, else on the nearest place it does. */
    fun resized(widget: Placed, size: WidgetSize, others: List<Placed>, columns: Int = COLUMNS): Placed {
        val rest = others.filter { it.key != widget.key }
        val sized = widget.copy(size = size)
        if (fits(sized, rest, columns)) return sized
        val lowest = (rest.maxOfOrNull { it.row + it.rows } ?: 0) + size.rows
        val places = (0..lowest).flatMap { row -> (0..columns - size.columns).map { Cell(it, row) } }
            .filter { fits(sized.at(it), rest, columns) }
        val nearest = places.minWith(
            compareBy<Cell> { square(it.column - widget.column) + square(it.row - widget.row) }.thenBy { it.row }.thenBy { it.column },
        )
        return sized.at(nearest)
    }

    /** The first place in reading order where a widget of [size] fits among [others]: where a new widget goes. */
    fun firstFree(size: WidgetSize, others: List<Placed>, columns: Int = COLUMNS): Cell {
        require(size.columns <= columns) { "a $size widget is wider than $columns columns" }
        val probe = Placed("", size, 0, 0)
        var row = 0
        while (true) {
            for (column in 0..columns - size.columns) {
                if (fits(probe.at(Cell(column, row)), others, columns)) return Cell(column, row)
            }
            row++
        }
    }

    /** The rows a widget of [size] takes with its corner in [row]: the dock's one, else its size's. */
    fun rowsAt(size: WidgetSize, row: Int) = if (row == 0) 1 else size.rows

    private fun inside(widget: Placed, columns: Int) =
        widget.column >= 0 && widget.row >= 0 && widget.column + widget.size.columns <= columns

    private fun fits(widget: Placed, others: List<Placed>, columns: Int) = inside(widget, columns) && others.none { it.overlaps(widget) }

    private fun square(n: Int) = n * n
}
