package com.mangoscreencast.tv.ui

/**
 * Home's order, kept as Apple TV keeps its Home screen's (read from tvOS 26.5 with the REA skill: HeadBoard's
 * AppOrder.plist): one list of every tile, the dock's row its first six, the rest the rows under it. A tile
 * Home hasn't placed yet (a new app) goes at the end, as tvOS adds a new app last.
 *
 * Tiles deleted from Home (Delete App) are kept apart, each with when it went, and leave the order.
 *
 * And where a lifted tile goes with each press of the remote's arrows (Edit Home Screen), as tvOS's does:
 * left and right a place at a time, stopping at either end of its row; up and down a whole row, up doing
 * nothing in the top row and down nothing in the last, and down onto a shorter last row landing on its end.
 */
object HomeOrder {
    enum class Direction { LEFT, RIGHT, UP, DOWN }

    /** `tiles` (each tile's key, in Home's own order) in the saved order, the ones it hasn't seen after. */
    fun arrange(tiles: List<String>, saved: List<String>): List<String> {
        val present = tiles.toSet()
        val placed = saved.filter { it in present }.distinct()
        val placedSet = placed.toSet()
        return placed + tiles.filter { it !in placedSet }
    }

    /** Where the tile at `index` of `count` goes a press `direction`; `index` itself where it can't. */
    fun moved(index: Int, direction: Direction, count: Int, columns: Int = AppleTv.COLUMNS): Int {
        if (index !in 0 until count) return index
        val lastRow = (count - 1) / columns
        return when (direction) {
            Direction.LEFT -> if (index % columns == 0) index else index - 1
            Direction.RIGHT -> if (index % columns == columns - 1 || index == count - 1) index else index + 1
            Direction.UP -> if (index < columns) index else index - columns
            Direction.DOWN -> if (index / columns == lastRow) index else minOf(index + columns, count - 1)
        }
    }

    /**
     * The tiles deleted from Home (Delete App) still deleted: one whose app has been installed since it was
     * deleted comes back, at the end, as a newly installed app comes onto Apple TV's Home. `installedAt` is
     * when a tile's app was first installed, null if it has none on the TV.
     */
    fun stillDeleted(deleted: Map<String, Long>, installedAt: (String) -> Long?): Map<String, Long> =
        deleted.filter { (key, at) -> installedAt(key)?.let { it <= at } ?: true }

    /** The deleted tiles as kept in the settings: a key and when it was deleted (ms) a line. */
    fun parseDeleted(saved: String?): Map<String, Long> = pairs(saved).mapNotNull { (key, at) -> at.toLongOrNull()?.let { key to it } }.toMap()

    fun formatDeleted(deleted: Map<String, Long>): String = deleted.entries.joinToString("\n") { "${it.key}\t${it.value}" }

    /** Uninstalls asked for by Delete App, the tile's key and its app's package a line. */
    fun parseDeleting(saved: String?): Map<String, String> = pairs(saved).toMap()

    fun formatDeleting(deleting: Map<String, String>): String = deleting.entries.joinToString("\n") { "${it.key}\t${it.value}" }

    private fun pairs(saved: String?) = parse(saved).mapNotNull { line ->
        val tab = line.lastIndexOf('\t')
        if (tab <= 0) null else line.substring(0, tab) to line.substring(tab + 1)
    }

    /** The saved order as kept in the settings: a key a line. */
    fun parse(saved: String?): List<String> = saved?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()

    fun format(order: List<String>): String = order.joinToString("\n")
}
