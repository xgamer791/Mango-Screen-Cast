package com.mangoscreencast.tv.ui.skin

import kotlin.math.abs

/**
 * What Mango remembers of the page of the TV's that's up: every header and row it has read there so far,
 * in the TV's order. The TV's own list only has views for the rows on its screen, so each reading is a
 * window onto a longer list, and the rows at the window's edges come and go as the list moves. Drawn as
 * read, Mango's list would lose and regain those rows all the time. So each reading is laid over what's
 * remembered where their rows agree ([merge]): the rows read are brought up to date, rows read for the
 * first time go in beside their neighbours, and a row that has only gone out of the TV's view stays.
 *
 * A row that's read in another place than it was has moved there, and isn't kept where it was. A row does go when the TV has really taken it away: when a reading shows the rows either side of it next
 * to each other without it, or shows something else in its place beside a row that's known. A row cut off
 * at the edge of the TV's list ([SkinItem.Row.partial]) keeps what was read of it when it was whole. The
 * page is forgotten when another page is read (another name, or none of the same rows), and when the TV's
 * menu goes ([forget]).
 */
class SkinMemory {
    private var title: String? = null
    private var layout: SkinMenu.Layout? = null
    private var items: List<SkinItem> = emptyList()

    /** Where in what's remembered the last reading began: a row there twice is the one nearer this. */
    private var window = 0

    /** Everything remembered of the page, in order. */
    val remembered: List<SkinItem> get() = items

    /** The TV's menu has gone, or isn't followed any more. */
    fun forget() {
        title = null
        layout = null
        items = emptyList()
        window = 0
    }

    /** The page as it's known with `reading` laid over it: what to draw. */
    fun merge(reading: SkinMenu): SkinMenu {
        // A bar is one row, the value being set: there's nothing of it to remember.
        if (reading.layout == SkinMenu.Layout.BAR) {
            forget()
            return reading.copy(items = reading.items.map(::whole))
        }
        val read = reading.items
        val same = title == reading.title && layout == reading.layout
        val pairs = if (same) align(items, read, window) else emptyList()
        // Two things in common, or one where there are only one or two: fewer, and it's another page of the same name.
        val enough = pairs.size >= if (minOf(items.size, read.size) <= 2) 1 else 2
        if (!enough) {
            title = reading.title
            layout = reading.layout
            items = read.map(::whole)
            window = 0
            return drawn(reading, items)
        }
        val merged = ArrayList<SkinItem>()
        val first = pairs.first()
        val last = pairs.last()
        // What's read and wasn't where it's read: new, or moved there (their quick menu's tiles can be put in another order).
        val paired = pairs.map { it.second }.toHashSet()
        val moved = read.indices.filter { it !in paired }.map { key(read[it]) }.toMutableList()
        fun stays(item: SkinItem): Boolean = !moved.remove(key(item))
        // Above the reading: what's remembered, but for what the reading now shows something else in place of.
        for (i in 0 until (first.first - first.second).coerceAtLeast(0)) if (stays(items[i])) merged += rested(items[i])
        val start = merged.size
        for (j in 0 until first.second) merged += whole(read[j])
        pairs.forEachIndexed { n, (i, j) ->
            // Between two rows that were known: what's read there is new, and what was known there and isn't read has gone.
            if (n > 0) for (k in pairs[n - 1].second + 1 until j) merged += whole(read[k])
            merged += joined(items[i], read[j])
        }
        // Below the reading, the same.
        val after = read.size - 1 - last.second
        for (j in last.second + 1 until read.size) merged += whole(read[j])
        for (i in last.first + 1 + after until items.size) if (stays(items[i])) merged += rested(items[i])
        items = merged
        window = start
        return drawn(reading, merged)
    }

    /**
     * The reading with all that's remembered as its list. A page takes the whole screen wherever theirs is,
     * so its place is left out: two readings of a page that differ only in that are the same menu.
     */
    private fun drawn(reading: SkinMenu, all: List<SkinItem>): SkinMenu =
        if (reading.layout == SkinMenu.Layout.PAGE) reading.copy(items = all, bounds = SkinBounds.NONE, asideBounds = null)
        else reading.copy(items = all)

    /** A row as it's kept: all of it. */
    private fun whole(item: SkinItem): SkinItem = if (item is SkinItem.Row && item.partial) item.copy(partial = false) else item

    /** A row that's remembered and not in the reading: it's out of the TV's view, so it hasn't the focus. */
    private fun rested(item: SkinItem): SkinItem = if (item is SkinItem.Row && item.focused) item.copy(focused = false) else item

    /**
     * A row that's remembered, as it's read now. Read whole, it's what was read. Read cut off at the list's
     * edge, it keeps the words it had (its value and second line may not have been in view) and takes only
     * its state from the reading.
     */
    private fun joined(known: SkinItem, read: SkinItem): SkinItem {
        if (read !is SkinItem.Row || known !is SkinItem.Row || !read.partial) return whole(read)
        return known.copy(focused = read.focused, on = read.on, enabled = read.enabled, fraction = read.fraction ?: known.fraction)
    }

    private companion object {
        /** What tells one thing in a list from another: what it is, and its name. */
        fun key(item: SkinItem): String = when (item) {
            is SkinItem.Header -> "h:" + item.text
            is SkinItem.Note -> "n:" + item.text
            is SkinItem.Row -> "r:" + item.name
        }

        /**
         * One way of laying a reading over what's known, as far as its last pair (`known`, `read`): how many
         * agree, how much of what's known it loses (what it skips between pairs, and what the reading's start
         * would take the place of before the first pair), and where it starts.
         */
        private class Way(val length: Int, val lost: Int, val first: Int, val before: Way?, val known: Int, val read: Int)

        /**
         * Lays `read` over `known`: the pairs (place in known, place in read) of things that are the same,
         * in order. Of all the ways, the one in which the most agree; of those, the one that loses the least
         * of what's known (a reading is a run of the list, so rows of one name are told apart by their
         * neighbours); of those, the one that starts nearest `near`, where the last reading did.
         */
        fun align(known: List<SkinItem>, read: List<SkinItem>, near: Int): List<Pair<Int, Int>> {
            val knownKeys = known.map(::key)
            val readKeys = read.map(::key)
            // Every way that ends in each pair that agrees, in the order of the reading and then of what's known.
            val ways = ArrayList<Way>()
            var best: Way? = null
            var bestLost = 0
            for (j in readKeys.indices) {
                for (i in knownKeys.indices) {
                    if (knownKeys[i] != readKeys[j]) continue
                    // Begun here, what's read before it takes the place of as much of what's known before it.
                    var way = Way(1, minOf(i, j), i, null, i, j)
                    for (before in ways) {
                        if (before.known >= i || before.read >= j) continue
                        val next = Way(before.length + 1, before.lost + (i - before.known - 1), before.first, before, i, j)
                        if (better(next, way, near)) way = next
                    }
                    ways += way
                    // Ended here, what's read after it takes the place of as much of what's known after it.
                    val lost = way.lost + minOf(known.size - 1 - i, read.size - 1 - j)
                    val leader = best
                    val wins = leader == null || way.length > leader.length ||
                        (way.length == leader.length && (lost < bestLost || (lost == bestLost && abs(way.first - near) < abs(leader.first - near))))
                    if (wins) {
                        best = way
                        bestLost = lost
                    }
                }
            }
            val pairs = ArrayList<Pair<Int, Int>>()
            var at = best
            while (at != null) {
                pairs += at.known to at.read
                at = at.before
            }
            return pairs.asReversed()
        }

        private fun better(a: Way, b: Way, near: Int): Boolean = when {
            a.length != b.length -> a.length > b.length
            a.lost != b.lost -> a.lost < b.lost
            else -> abs(a.first - near) < abs(b.first - near)
        }
    }
}
