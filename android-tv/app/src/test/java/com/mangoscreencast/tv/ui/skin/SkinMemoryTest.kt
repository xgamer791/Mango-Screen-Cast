package com.mangoscreencast.tv.ui.skin

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What Mango remembers of the page that's up (SkinMemory). The TV's list only has the rows on its screen,
 * so each reading is a window onto the page: laid over what's remembered, it keeps the rows that have only
 * gone out of the TV's view, and lets go of the ones the TV has really taken away.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SkinMemoryTest {
    private val memory = SkinMemory()

    private fun row(name: String, focused: Boolean = false, second: String = "", partial: Boolean = false) =
        SkinItem.Row(name, second = second, opens = true, focused = focused, partial = partial)

    private fun reading(vararg items: SkinItem, title: String = "Developer options", bounds: SkinBounds = SkinBounds(116, 0, 1124, 1080)) =
        SkinMenu(title, items.toList(), "", SkinMenu.Layout.PAGE, bounds)

    /** The TV's list of `all`, with `size` of its rows on screen from the one at `from`, the one at `focus` focused. */
    private fun window(all: List<String>, from: Int, size: Int, focus: Int) =
        reading(*all.subList(from, from + size).mapIndexed { i, name -> row(name, focused = from + i == focus) }.toTypedArray())

    private fun names(menu: SkinMenu) = menu.items.map {
        when (it) {
            is SkinItem.Header -> "[${it.text}]"
            is SkinItem.Note -> "(${it.text})"
            is SkinItem.Row -> if (it.focused) ">${it.name}" else it.name
        }
    }

    private val twelve = (1..12).map { "Row $it" }

    @Test
    fun aRowThatScrollsOutOfTheirListStaysInMangos() {
        var page = memory.merge(window(twelve, 0, 6, 3))
        assertEquals(6, page.items.size)
        for (from in 1..6) {
            page = memory.merge(window(twelve, from, 6, from + 3))
            assertEquals("every row seen so far", twelve.take(from + 6).size, page.items.size)
        }
        assertEquals(twelve.map { if (it == "Row 10") ">$it" else it }, names(page))
    }

    @Test
    fun scrollingBackUpAddsNothingTwice() {
        for (from in 0..6) memory.merge(window(twelve, from, 6, from + 3))
        var page = memory.merge(window(twelve, 6, 6, 9))
        for (from in 5 downTo 0) {
            page = memory.merge(window(twelve, from, 6, from + 2))
            assertEquals(12, page.items.size)
        }
        assertEquals(twelve.map { if (it == "Row 3") ">$it" else it }, names(page))
        assertEquals("one row has the focus", 1, page.rows.count { it.focused })
    }

    @Test
    fun aRowComingAndGoingAtTheEdgeOfTheirListChangesNothing() {
        // The seventh row is half on their screen: now it's read, now it isn't, several times a second.
        val seven = memory.merge(window(twelve, 0, 7, 3))
        val six = memory.merge(window(twelve, 0, 6, 3))
        assertEquals("the same menu, to the last row", seven, six)
        assertEquals(seven, memory.merge(window(twelve, 0, 7, 3)))
        // And at the top, as the list moves on: the first row is read, then not.
        memory.merge(window(twelve, 1, 6, 4))
        val moved = memory.merge(window(twelve, 2, 5, 4))
        assertEquals(twelve.take(7).map { if (it == "Row 5") ">$it" else it }, names(moved))
    }

    @Test
    fun twoRowsOfOneNameAreToldApartByTheirNeighbours() {
        val all = listOf("Bluetooth", "Controller", "Controller", "Remote", "Pair")
        assertEquals(listOf("Bluetooth", ">Controller"), names(memory.merge(window(all, 0, 2, 1))))
        assertEquals(listOf("Bluetooth", "Controller", ">Controller"), names(memory.merge(window(all, 1, 2, 2))))
        assertEquals(listOf("Bluetooth", "Controller", "Controller", ">Remote"), names(memory.merge(window(all, 2, 2, 3))))
        assertEquals(listOf("Bluetooth", "Controller", "Controller", "Remote", ">Pair"), names(memory.merge(window(all, 3, 2, 4))))
        // And back up through them: the focus is on the right one of the two.
        assertEquals(listOf("Bluetooth", "Controller", ">Controller", "Remote", "Pair"), names(memory.merge(window(all, 2, 2, 2))))
        assertEquals(listOf("Bluetooth", ">Controller", "Controller", "Remote", "Pair"), names(memory.merge(window(all, 1, 2, 1))))
        assertEquals(listOf(">Bluetooth", "Controller", "Controller", "Remote", "Pair"), names(memory.merge(window(all, 0, 2, 0))))
    }

    @Test
    fun aRowTheTvTookAwayGoesWhenItsNeighboursAreReadSideBySide() {
        memory.merge(reading(row("Bluetooth"), row("Pair accessory"), SkinItem.Header("ACCESSORIES"), row("Controller", focused = true), row("Headphones"), row("Remote")))
        // The controller is forgotten on the TV: the header and Headphones are next to each other now.
        val page = memory.merge(reading(row("Bluetooth"), row("Pair accessory"), SkinItem.Header("ACCESSORIES"), row("Headphones", focused = true), row("Remote")))
        assertEquals(listOf("Bluetooth", "Pair accessory", "[ACCESSORIES]", ">Headphones", "Remote"), names(page))
    }

    @Test
    fun aRowTheTvAddsGoesInBetweenItsNeighbours() {
        memory.merge(reading(row("Bluetooth", focused = true), SkinItem.Header("ACCESSORIES"), row("Controller"), row("Remote")))
        val page = memory.merge(reading(row("Bluetooth", focused = true), SkinItem.Header("ACCESSORIES"), row("Controller"), row("Headphones"), row("Remote")))
        assertEquals(listOf(">Bluetooth", "[ACCESSORIES]", "Controller", "Headphones", "Remote"), names(page))
    }

    @Test
    fun aRowThatChangesItsNameAtTheEdgeTakesTheOldOnesPlace() {
        memory.merge(reading(row("Connect", focused = true), row("Rename"), row("Forget"), row("Bluetooth address"), title = "Controller"))
        val page = memory.merge(reading(row("Disconnect", focused = true), row("Rename"), row("Forget"), row("Bluetooth address"), title = "Controller"))
        assertEquals(listOf(">Disconnect", "Rename", "Forget", "Bluetooth address"), names(page))
        // And at the list's end.
        val ended = memory.merge(reading(row("Disconnect", focused = true), row("Rename"), row("Forget"), row("Address"), title = "Controller"))
        assertEquals(listOf(">Disconnect", "Rename", "Forget", "Address"), names(ended))
    }

    @Test
    fun aRowCutOffAtTheEdgeKeepsWhatItSaidWhenItWasWhole() {
        memory.merge(reading(row("Pair device"), SkinItem.Header("PAIRED DEVICES"), row("Laptop", focused = true, second = "Currently connected"), row("Desktop", second = "Last used today")))
        // Their list moves on: the laptop's row is half off the top, its second line out of view.
        val cut = memory.merge(reading(row("Laptop", partial = true), row("Desktop", focused = true, second = "Last used today"), row("Phone", second = "Never used")))
        val laptop = cut.rows.single { it.name == "Laptop" }
        assertEquals("Currently connected", laptop.second)
        assertFalse(laptop.focused)
        assertEquals(listOf("Pair device", "[PAIRED DEVICES]", "Laptop", ">Desktop", "Phone"), names(cut))
        assertTrue("nothing that's drawn is marked as cut off", cut.rows.none { it.partial })
        // Read whole again, it says what it says now.
        val whole = memory.merge(reading(row("Laptop", second = "Not connected"), row("Desktop", focused = true, second = "Last used today"), row("Phone", second = "Never used")))
        assertEquals("Not connected", whole.rows.single { it.name == "Laptop" }.second)
    }

    @Test
    fun aRowFirstReadCutOffIsFilledInWhenItsReadWhole() {
        memory.merge(reading(row("One", focused = true), row("Two"), row("Three", partial = true)))
        val page = memory.merge(reading(row("One"), row("Two", focused = true), row("Three", second = "All of it"), row("Four")))
        assertEquals("All of it", page.rows.single { it.name == "Three" }.second)
        assertEquals(listOf("One", ">Two", "Three", "Four"), names(page))
    }

    private fun strip(vararg names: String, focus: String) = SkinMenu(
        "Long press [OK] to adjust the order", names.map { row(it, focused = it == focus) }, "", SkinMenu.Layout.STRIP, SkinBounds(0, 810, 1920, 1080),
    )

    @Test
    fun aTileMovedToAnotherPlaceIsThereAndNotWhereItWas() {
        // Their quick menu's tiles can be put in another order: all of them are on screen, and one changes places.
        memory.merge(strip("Settings", "Quick Tools", "Sound Mode", "Sleep Timer", focus = "Settings"))
        val moved = memory.merge(strip("Quick Tools", "Settings", "Sound Mode", "Sleep Timer", focus = "Settings"))
        assertEquals(listOf("Quick Tools", ">Settings", "Sound Mode", "Sleep Timer"), names(moved))
        val again = memory.merge(strip("Quick Tools", "Sound Mode", "Sleep Timer", "Settings", focus = "Settings"))
        assertEquals(listOf("Quick Tools", "Sound Mode", "Sleep Timer", ">Settings"), names(again))
    }

    @Test
    fun aStripsTilesAreRememberedFromLeftToRight() {
        val all = (1..12).map { "Tile $it" }
        fun shown(from: Int, focus: Int) = strip(*all.subList(from, from + 8).toTypedArray(), focus = all[focus])
        memory.merge(shown(0, 7))
        val page = memory.merge(shown(4, 11))
        assertEquals(all.map { if (it == "Tile 12") ">$it" else it }, names(page))
        assertEquals(SkinBounds(0, 810, 1920, 1080), page.bounds)
    }

    @Test
    fun headersKeepTheirPlacesAmongTheRows() {
        memory.merge(reading(row("Stay awake", focused = true), row("OEM unlocking"), SkinItem.Header("DEBUGGING"), row("USB debugging")))
        val page = memory.merge(reading(row("OEM unlocking"), SkinItem.Header("DEBUGGING"), row("USB debugging", focused = true), row("Wireless debugging"), SkinItem.Header("NETWORKING")))
        assertEquals(listOf("Stay awake", "OEM unlocking", "[DEBUGGING]", ">USB debugging", "Wireless debugging", "[NETWORKING]"), names(page))
    }

    @Test
    fun anotherPageIsReadAfresh() {
        memory.merge(window(twelve, 0, 6, 0))
        val other = memory.merge(reading(row("Device name"), row("Pair device", focused = true), title = "Wireless debugging"))
        assertEquals(listOf("Device name", ">Pair device"), names(other))
        // Back on the first page, it's read afresh too: only what's on their screen is known of it.
        assertEquals(6, memory.merge(window(twelve, 3, 6, 4)).items.size)
    }

    @Test
    fun aPageOfTheSameNameWithNoneOfTheSameRowsIsAnotherPage() {
        memory.merge(reading(row("Wi-Fi", focused = true), row("Ethernet"), row("Proxy"), title = "Settings"))
        val other = memory.merge(reading(row("About", focused = true), row("Storage"), row("Restart"), title = "Settings"))
        assertEquals(listOf(">About", "Storage", "Restart"), names(other))
    }

    @Test
    fun forgottenItStartsAgain() {
        memory.merge(window(twelve, 0, 6, 0))
        memory.merge(window(twelve, 4, 6, 6))
        assertEquals(10, memory.remembered.size)
        memory.forget()
        assertTrue(memory.remembered.isEmpty())
        assertEquals(6, memory.merge(window(twelve, 4, 6, 6)).items.size)
    }

    @Test
    fun whereAPageIsOnTheirScreenMakesNoDifferenceToIt() {
        val one = memory.merge(reading(row("Wi-Fi", focused = true), row("Ethernet"), bounds = SkinBounds(116, 0, 1124, 1080)))
        val two = memory.merge(reading(row("Wi-Fi", focused = true), row("Ethernet"), bounds = SkinBounds(120, 0, 1124, 1080)))
        assertEquals(one, two)
    }

    @Test
    fun aBarIsOnlyEverWhatsReadOfIt() {
        memory.merge(window(twelve, 0, 6, 0))
        val bar = SkinMenu("", listOf(SkinItem.Row("Brightness", value = "50", kind = SkinItem.Kind.SLIDER, fraction = 0.5f, focused = true)), "", SkinMenu.Layout.BAR, SkinBounds(1200, 880, 1920, 1080))
        assertEquals(bar, memory.merge(bar))
        assertTrue(memory.remembered.isEmpty())
    }

    @Test
    fun aRowsStateIsAlwaysTheReadings() {
        fun wifi(on: Boolean) = SkinItem.Row("Wi-Fi", kind = SkinItem.Kind.SWITCH, on = on, focused = true)
        memory.merge(reading(wifi(true), row("Ethernet"), row("Proxy")))
        val off = memory.merge(reading(wifi(false), row("Ethernet"), row("Proxy")))
        assertFalse(off.rows[0].on)
        assertTrue(off.rows[0].focused)
    }
}
