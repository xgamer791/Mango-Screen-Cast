package com.mangoscreencast.tv.ui.skin

/**
 * Reads one of the TV's own menus out of its views ([SkinNode]s) into a [SkinMenu], for Mango to draw its
 * own way over it. It works from how the menu is built, not from whose it is, so the TV's settings
 * (Android's two panels of rows) and Hisense's panels read the same way; a view's name in its app is only
 * ever a hint:
 *
 * - A **row** is the innermost thing that can take the focus and says something (a name, or a described
 *   glyph), and isn't half the screen tall. What it says on its name's line is its value, what it says
 *   under that its second line; a switch, radio button, check box or slider in it makes it one. A row
 *   cut off at the edge of their list as it scrolls is marked so (SkinMemory keeps what it said whole).
 * - The **list** is the column of rows that holds the focus: from the focused row upwards, as far as every
 *   row underneath is still in line with it, and everything else said there in line with those rows (a
 *   strip of rows side by side counts the same way). Words in the list that aren't a row's are headers,
 *   or notes if they're long.
 * - The **title** is what's written over the first row in that column: the view its app calls a title, or
 *   else the tallest words there, if they're taller than a row's name.
 * - The **aside** is everything said outside that column: the rows of the next level that the TV's
 *   settings preview beside the list, Hisense's box of what a row is for.
 * - It **fills the screen** if tall pieces of it reach right across, or what it says is spread across the
 *   screen from its left side; else it's a panel, or a bar when it's a single row in a strip of the screen
 *   with nothing else said (Hisense's, while one value is being set), or a strip when four or more of its
 *   rows sit side by side (Hisense's quick menu).
 *
 * A screen it can't make sense of (no row, or no telling which row has the focus) gives null, and the TV's
 * own menu is left showing: a wrong menu is worse than theirs.
 */
object SkinExtract {
    /** The TV's settings app: its screens fill the screen even where nothing of them says so. */
    private const val TV_SETTINGS = "com.android.tv.settings"

    /** Things side by side are a strip from this many: fewer are a dialog's buttons. */
    private const val STRIP_FEWEST = 4

    /** A header is a few words; more than this is a note. */
    private const val HEADER_LENGTH = 48

    /** As much as is kept of what's said beside the list. */
    private const val ASIDE_LINES = 12
    private const val ASIDE_LENGTH = 600

    private val NUMBER = Regex("^[+-]?\\d+([.,]\\d+)?\\s*%?$")

    /** The menu in the tree under `root`, on a screen `screenWidth` by `screenHeight` px; null if there's none to be read. */
    fun menu(root: SkinNode, screenWidth: Int, screenHeight: Int): SkinMenu? {
        if (screenWidth <= 0 || screenHeight <= 0) return null
        return try {
            Reading(root, screenWidth, screenHeight).menu()
        } catch (_: RuntimeException) {
            null
        }
    }

    /** A node in its tree: its parent, and where it and the last node under it come in the tree's order. */
    private class At(val node: SkinNode, val parent: At?, val order: Int) {
        val children = ArrayList<At>()
        var last = order

        /** Whether `other` is this node or under it. */
        fun holds(other: At) = other.order in order..last
    }

    private class Reading(root: SkinNode, private val width: Int, private val height: Int) {
        private val all = ArrayList<At>()
        private val top = index(root, null)

        private fun index(node: SkinNode, parent: At?): At {
            val at = At(node, parent, all.size)
            all += at
            for (child in node.children) at.children += index(child, at)
            at.last = all.size - 1
            return at
        }

        private fun under(at: At): List<At> = all.subList(at.order, at.last + 1)

        // ---- What a view is ----

        private fun isSwitch(node: SkinNode) =
            node.checkable && (node.className.contains("Switch") || node.className.contains("Toggle"))

        private fun isRadio(node: SkinNode) = node.checkable && node.className.contains("Radio")

        private fun isSlider(node: SkinNode) =
            node.range != null || node.className.contains("SeekBar") || node.className.contains("Slider")

        /** As big as the screen, near enough: what a menu is in, not a piece of it. */
        private fun wide(bounds: SkinBounds) = bounds.width >= width * 0.9f && bounds.height >= height * 0.9f

        /** What a view says, if it's on screen and its words are its own (a switch's are "ON" and "OFF"). */
        private fun label(at: At): String? {
            val node = at.node
            if (node.bounds.empty || isSwitch(node) || isSlider(node)) return null
            return node.text?.trim()?.takeIf { it.isNotEmpty() }
        }

        /** What a view with no words is described as (a glyph that's a button). */
        private fun described(at: At): String? =
            under(at).firstNotNullOfOrNull { it.node.description?.trim()?.takeIf { words -> words.isNotEmpty() } }

        private fun says(at: At) = under(at).any { label(it) != null } || described(at) != null

        private fun rowSized(at: At) = !at.node.bounds.empty && at.node.bounds.height <= height * 0.5f

        // ---- The rows ----

        /**
         * The innermost views that pass `test` and say something. A switch, check box or slider with no words
         * of its own, inside something that passes too, is that thing's and never a row itself: in the TV's
         * settings a row's switch takes the focus as well as the row.
         */
        private fun rowsThat(test: (SkinNode) -> Boolean): List<At> {
            val found = ArrayList<At>()
            fun visit(at: At, inside: Boolean): Boolean {
                val mine = test(at.node) && rowSized(at)
                var below = false
                for (child in at.children) if (visit(child, inside || mine)) below = true
                if (below) return true
                if (!mine || !says(at)) return false
                if (inside && label(at) == null && (at.node.checkable || isSlider(at.node))) return false
                found += at
                return true
            }
            visit(top, false)
            return found.sortedBy { it.order }
        }

        /**
         * A list whose rows take no focus of their own (the list keeps it and marks one row selected): the
         * things in the list that say something, where one of them is marked.
         */
        private fun listed(): List<At> {
            val lists = all.filter { at ->
                val name = at.node.className
                name.contains("RecyclerView") || name.contains("ListView") || name.contains("GridView")
            }
            return lists.map { list -> list.children.filter { rowSized(it) && says(it) } }
                .filter { rows -> rows.any(::marked) }
                .maxByOrNull { it.size }
                .orEmpty()
        }

        private fun marked(row: At) = under(row).any { it.node.selected }

        /** The row with the focus: the focused view or the row it's in, or the marked row of a list that has the focus. */
        private fun focusOf(rows: List<At>): At? {
            val focused = all.lastOrNull { it.node.focused } ?: return rows.singleOrNull(::marked)
            rows.firstOrNull { it.holds(focused) }?.let { return it }
            return rows.filter { focused.holds(it) }.firstOrNull(::marked)
        }

        private fun inColumn(a: SkinBounds, b: SkinBounds) = a.sharedAcross(b) * 2 >= minOf(a.width, b.width)

        private fun inStrip(a: SkinBounds, b: SkinBounds) = a.sharedDown(b) * 2 >= minOf(a.height, b.height)

        /**
         * From `anchor` upwards, the highest view under which every row is still in line with it, and every
         * one of `others` (words that aren't a row's) in line with those rows: a box of words off to one side
         * of a list is no part of the list's column.
         */
        private fun lineOf(anchor: At, rows: List<At>, others: List<At>, inLine: (SkinBounds, SkinBounds) -> Boolean): At {
            var at = anchor
            while (true) {
                val parent = at.parent ?: return at
                if (rows.any { parent.holds(it) && !inLine(it.node.bounds, anchor.node.bounds) }) return at
                if (others.isNotEmpty()) {
                    val band = boundsOf(rows.filter { parent.holds(it) })
                    if (others.any { parent.holds(it) && !inLine(it.node.bounds, band) }) return at
                }
                at = parent
            }
        }

        private fun commonTo(nodes: List<At>): At {
            var at = nodes.first()
            while (!nodes.all { at.holds(it) }) at = at.parent ?: return top
            return at
        }

        private fun boundsOf(nodes: List<At>) = nodes.fold(SkinBounds.NONE) { sum, at -> sum.union(at.node.bounds) }

        // ---- A row ----

        /**
         * The row at `at`. `under` says where what it's set to goes when the row's own words can't say (it's cut
         * off, so they're squeezed together): under its name, or beside it; null goes by where they are.
         */
        private fun row(at: At, focused: Boolean, under: Boolean? = null): SkinItem.Row? {
            val parts = under(at)
            val labels = parts.filter { label(it) != null }
            val nameAt = labels.firstOrNull { it.node.idName == "title" } ?: labels.firstOrNull()
            val name = nameAt?.let(::label) ?: at.node.text?.trim()?.takeIf { it.isNotEmpty() } ?: described(at) ?: return null
            val toggle = parts.firstOrNull { it.node.checkable }
            val slider = parts.firstOrNull { it.node.range != null } ?: parts.firstOrNull { isSlider(it.node) }
            val kind = when {
                slider != null -> SkinItem.Kind.SLIDER
                toggle == null -> SkinItem.Kind.PLAIN
                isSwitch(toggle.node) -> SkinItem.Kind.SWITCH
                isRadio(toggle.node) -> SkinItem.Kind.RADIO
                else -> SkinItem.Kind.CHECK
            }
            // A slider's number, wherever in the row it is.
            val amount = if (slider == null) null else labels.firstOrNull {
                it !== nameAt && (NUMBER.matches(label(it).orEmpty()) || it.node.idName.contains("value", ignoreCase = true))
            }
            val values = ArrayList<String>()
            val seconds = ArrayList<String>()
            for (other in labels) {
                if (other === nameAt || other === amount) continue
                val words = label(other) ?: continue
                val beside = if (under != null) !under else nameAt != null && inStrip(nameAt.node.bounds, other.node.bounds)
                if (beside) values += words else seconds += words
            }
            val range = slider?.node?.range
            val value = when {
                amount != null -> label(amount).orEmpty()
                range != null && values.isEmpty() -> number(range.current)
                else -> values.joinToString(" ")
            }
            // The glyphs its app calls arrows or chevrons: one at its end says it opens something, a pair that
            // Left and Right change it. Without one, OK on a plain row of settings opens something; a button
            // (a dialog's) or an answer to a question (a guided step's Yes and No) does what it says instead.
            val glyphs = parts.filter { !it.node.bounds.empty && it.node.className.contains("Image") }
            val arrows = glyphs.count {
                it.node.idName.contains("arrow", ignoreCase = true) || it.node.idName.contains("chevron", ignoreCase = true)
            }
            // Hisense's picker has one at each end of its value (indicator_start, indicator_end).
            val ends = glyphs.count { it.node.idName.endsWith("_start") } > 0 && glyphs.count { it.node.idName.endsWith("_end") } > 0
            val steps = arrows >= 2 || ends
            val answer = at.node.className.endsWith("Button") || parts.any { it.node.idName.startsWith("guidedactions_item") }
            return SkinItem.Row(
                name = name.take(120),
                value = value.take(120),
                second = seconds.joinToString(", ").take(240),
                kind = kind,
                on = toggle?.node?.checked == true,
                fraction = range?.fraction,
                opens = !steps && kind == SkinItem.Kind.PLAIN && (arrows == 1 || (at.node.clickable && !answer)),
                steps = steps,
                enabled = at.node.enabled,
                focused = focused,
            )
        }

        private fun number(value: Float): String =
            if (value == Math.rint(value.toDouble()).toFloat()) value.toInt().toString() else value.toString()

        // ---- The menu ----

        fun menu(): SkinMenu? {
            val rows = rowsThat { it.focusable }.ifEmpty { rowsThat { it.clickable } }.ifEmpty { listed() }
            if (rows.isEmpty()) return sliderAlone()
            val anchor = focusOf(rows) ?: return null

            val inRow = BooleanArray(all.size)
            for (row in rows) for (i in row.order..row.last) inRow[i] = true
            fun loose(at: At) = !inRow[at.order] && label(at) != null

            // The list: the column the focused row is in, or the strip it's in when its rows run across.
            var column = lineOf(anchor, rows, all.filter(::loose), ::inColumn)
            var across = false
            if (rows.count { column.holds(it) } < 2) {
                val strip = lineOf(anchor, rows, emptyList(), ::inStrip)
                val beside = anchor.parent?.let { parent -> rows.count { parent.holds(it) } } ?: 0
                if (beside >= 2 && rows.count { strip.holds(it) } >= 2) {
                    column = strip
                    across = true
                }
            }
            val rowSet = rows.toHashSet()
            val active = rows.filter { column.holds(it) }
            val activeSet = active.toHashSet()
            val list = if (active.size >= 2) commonTo(active) else anchor.parent?.takeIf { column.holds(it) } ?: column
            // The title: over the first row, what its app calls a title, or the tallest words if they're taller than a row's name.
            val firstTop = active.minOf { it.node.bounds.top }
            val slack = anchor.node.bounds.height / 4
            val over = under(column).filter { loose(it) && it.node.bounds.bottom <= firstTop + slack }
            // A row's own name and a header are plain "title" in Android's lists; a menu's is something more (decor_title).
            fun titled(at: At) = at.node.idName.contains("title", ignoreCase = true) && at.node.idName != "title"
            val nameHeight = active.mapNotNull { row -> under(row).firstOrNull { label(it) != null }?.node?.bounds?.height }
                .sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }
            val titleAt = over.firstOrNull(::titled)
                ?: over.maxByOrNull { it.node.bounds.height }?.takeIf { it.node.bounds.height * 5 >= nameHeight * 6 && nameHeight > 0 }
                ?: all.firstOrNull { !column.holds(it) && loose(it) && titled(it) }
            val title = titleAt?.let(::label).orEmpty()

            // A row cut off at the top or foot of their list, as the list scrolls: less tall than their rows are, at
            // its edge. Its words are cut off with it, and squeezed onto one line, so where the list's whole rows
            // have what they're set to (under the name in most, or beside it) is where its own goes.
            val usual = active.map { it.node.bounds.height }.sorted().let { it[it.size / 2] }
            val edges = list.node.bounds
            fun cutOff(row: At): Boolean {
                val place = row.node.bounds
                if (across || place.height * 5 >= usual * 4) return false
                return place.top <= edges.top + 1 || place.bottom >= edges.bottom - 1 || place.top <= 1 || place.bottom >= height - 1
            }
            val uncut = active.filter { !cutOff(it) }.mapNotNull { row(it, false) }
            val linesUnder = uncut.count { it.second.isNotEmpty() }
            val linesBeside = uncut.count { it.value.isNotEmpty() }
            val usualPlace = if (linesUnder > linesBeside) true else if (linesBeside > linesUnder) false else null
            // Where their rows' names are views called "title" (Android's lists are), a row cut off from the top down
            // to the line under its name has no name to be read: what's left of it isn't one, and it's left out.
            fun named(row: At) = under(row).any { label(it) != null && it.node.idName == "title" }
            val titled = active.count { !cutOff(it) && named(it) } * 2 > active.count { !cutOff(it) }

            // The list's items, in its order: its rows, and between them its headers and notes.
            val items = ArrayList<SkinItem>()
            var focusedRow: SkinItem.Row? = null
            var i = list.order
            var block = ArrayList<String>()
            var blockOf: At? = null
            fun closeBlock() {
                if (block.isEmpty()) return
                val words = block
                block = ArrayList()
                items += when {
                    words.size >= 2 -> SkinItem.Row(words[0].take(120), second = words.drop(1).joinToString(", ").take(240))
                    words[0].length <= HEADER_LENGTH -> SkinItem.Header(words[0])
                    else -> SkinItem.Note(words[0].take(ASIDE_LENGTH))
                }
            }
            while (i <= list.last) {
                val at = all[i]
                if (at in activeSet) {
                    closeBlock()
                    val cut = cutOff(at)
                    if (cut && titled && !named(at) && at !== anchor) {
                        i = at.last + 1
                        continue
                    }
                    val read = row(at, at === anchor, if (cut) usualPlace else null)?.copy(partial = cut)
                    if (read != null) {
                        items += read
                        if (at === anchor) focusedRow = read
                    }
                    i = at.last + 1
                    continue
                }
                if (loose(at) && at !== titleAt) {
                    // Words that share a piece of the list are one thing: a header, or a row that takes no focus.
                    var branch = at
                    while (branch.parent != null && branch.parent !== list && list.holds(branch.parent!!)) branch = branch.parent!!
                    if (branch !== blockOf) closeBlock()
                    blockOf = branch
                    block += label(at).orEmpty()
                }
                i++
            }
            closeBlock()
            val focused = focusedRow ?: return null

            // Beside the list: what's said in its column outside the list, and everything said outside its column.
            val pieces = ArrayList<String>()
            val asideAt = ArrayList<At>()
            val others = rows.filter { !column.holds(it) }
            val otherSet = others.toHashSet()
            fun say(words: String?, at: At) {
                val text = words?.trim().orEmpty()
                if (text.isEmpty() || text.equals(title, ignoreCase = true) || text.equals(focused.name, ignoreCase = true)) return
                if (pieces.lastOrNull() == text) return
                pieces += text
                if (!column.holds(at)) asideAt += at
            }
            i = 0
            while (i < all.size) {
                val at = all[i]
                if (list.holds(at)) {
                    i = list.last + 1
                    continue
                }
                if (at in otherSet) {
                    // A list beside this one is named row by row, and a row of it that only says something (it's
                    // turned off: an address, a version) with what it says; a single thing there is said in full.
                    if (others.size >= 2) {
                        val read = row(at, false)
                        if (read != null) {
                            val more = read.value.ifEmpty { read.second }
                            say(if (!read.enabled && more.isNotEmpty()) read.name + ": " + more else read.name, at)
                        }
                    } else {
                        under(at).forEach { say(label(it), at) }
                    }
                    i = at.last + 1
                    continue
                }
                if (loose(at) && at !== titleAt) say(label(at), at)
                i++
            }
            val aside = pieces.take(ASIDE_LINES).joinToString("\n").take(ASIDE_LENGTH)

            // How it sits on the screen, and what of the screen it takes.
            val content = all.filter { it in rowSet || loose(it) }
            val everything = boundsOf(content)
            val paged = fillsTheScreen(everything)
            val single = rows.size == 1 && title.isEmpty() && aside.isEmpty() && everything.height <= height * 0.3f
            val layout = when {
                paged -> SkinMenu.Layout.PAGE
                single -> SkinMenu.Layout.BAR
                // Many things side by side are drawn side by side: what the remote's Left and Right do is what's seen.
                // Two or three (a dialog's buttons under what it asks) are a panel's rows.
                across && active.size >= STRIP_FEWEST -> SkinMenu.Layout.STRIP
                else -> SkinMenu.Layout.PANEL
            }
            val whole = boxOf(commonTo(content)) { true }
            if (!wide(whole.node.bounds)) return SkinMenu(title.take(120), items, aside, layout, whole.node.bounds)
            val mine = content.filter { column.holds(it) }
            // Their panel: from the list upwards, as far as it's still a piece of the screen with nothing but the list's column in it.
            val box = boxOf(list) { parent -> content.none { parent.holds(it) && !column.holds(it) } }
            val bounds = if (wide(box.node.bounds)) boundsOf(mine) else box.node.bounds.union(boundsOf(mine))
            val asideBounds = asideAt
                .map { at -> boxOf(at) { parent -> !parent.holds(column) }.node.bounds.takeUnless(::wide) ?: at.node.bounds }
                .fold(SkinBounds.NONE) { sum, piece -> sum.union(piece) }
                .takeUnless { it.empty || bounds.holds(it) }
            return SkinMenu(title.take(120), items, aside, layout, bounds, asideBounds)
        }

        /** From `at` upwards, the highest view that isn't as big as the screen and that `may` be gone up to. */
        private fun boxOf(at: At, may: (At) -> Boolean): At {
            var box = at
            while (true) {
                val parent = box.parent ?: return box
                if (wide(parent.node.bounds) || !may(parent)) return box
                box = parent
            }
        }

        /**
         * Whether the menu fills the screen: its tall pieces (panes, columns) reach right across it, or what
         * it says is spread across it from its left side. The TV's settings app fills it unless all it shows is a
         * panel down the right of the screen.
         */
        private fun fillsTheScreen(everything: SkinBounds): Boolean {
            val tall = all.map { it.node.bounds }
                .filter { !it.empty && it.height >= height * 0.6f && !wide(it) }
                .sortedBy { it.left }
            var covered = 0
            var reached = 0
            for (piece in tall) {
                val from = maxOf(piece.left, reached)
                if (piece.right > from) covered += piece.right - from
                reached = maxOf(reached, piece.right)
            }
            val across = covered.toFloat() / width
            if (across >= 0.85f) return true
            if (everything.left <= width * 0.15f && everything.width >= width * 0.8f && everything.height >= height * 0.6f) return true
            // The TV's settings: a page, unless all there is of them is down the right of the screen (Help's panel).
            return top.node.packageName == TV_SETTINGS && (across < 0.05f || tall.first().left < width * 0.4f)
        }

        /**
         * No rows, but a slider and its name: Hisense's bar while a value is being set, which takes the
         * remote's keys without anything in it having the focus.
         */
        private fun sliderAlone(): SkinMenu? {
            val slider = all.firstOrNull { isSlider(it.node) && !it.node.bounds.empty } ?: return null
            val labels = all.filter { label(it) != null }
            val nameAt = labels.firstOrNull { !NUMBER.matches(label(it).orEmpty()) } ?: return null
            val amount = labels.firstOrNull { it !== nameAt && NUMBER.matches(label(it).orEmpty()) }
            val range = slider.node.range
            val content = labels + slider
            val everything = boundsOf(content)
            val whole = boxOf(commonTo(content)) { true }
            val row = SkinItem.Row(
                name = label(nameAt).orEmpty().take(120),
                value = amount?.let(::label) ?: range?.let { number(it.current) }.orEmpty(),
                kind = SkinItem.Kind.SLIDER,
                fraction = range?.fraction,
                enabled = slider.node.enabled,
                focused = true,
            )
            val layout = if (everything.height <= height * 0.3f) SkinMenu.Layout.BAR else SkinMenu.Layout.PANEL
            return SkinMenu("", listOf(row), "", layout, if (wide(whole.node.bounds)) everything else whole.node.bounds)
        }
    }
}
