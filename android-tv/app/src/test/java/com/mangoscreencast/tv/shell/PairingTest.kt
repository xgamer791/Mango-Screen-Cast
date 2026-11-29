package com.mangoscreencast.tv.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pairing's steps through the TV's settings, on screens as Android TV's settings lay them out (read from the TV's
 * own TvSettings: Developer options' Wireless debugging, a plain row; Wireless debugging's Disabled and Enabled,
 * radio buttons, then Pair device with pairing code; its pairing screen's pairing_code and ip_address_port).
 */
class PairingTest {
    private val labels = Pairing.Labels("Wireless debugging", "Pair device with pairing code")

    private class Fake(
        override val text: String? = null,
        override val viewId: String? = null,
        override val clickable: Boolean = false,
        override val checkable: Boolean = false,
        override val scrollable: Boolean = false,
        kids: List<Fake> = emptyList(),
    ) : Pairing.Node {
        override var parent: Pairing.Node? = null
        override val children: List<Pairing.Node> = kids
        var clicks = 0

        init {
            kids.forEach { it.parent = this }
        }

        override fun click(): Boolean {
            clicks++
            return true
        }

        override fun scrollForward() = true
    }

    /** A preference row: clickable, its title in it, and a radio button or switch when it has one. */
    private fun row(title: String, checkable: Boolean = false) =
        Fake(clickable = true, kids = listOfNotNull(Fake(text = title), if (checkable) Fake(checkable = true) else null))

    private fun screen(vararg rows: Fake, title: String? = null) =
        Fake(kids = listOfNotNull(title?.let { Fake(text = it) }, Fake(scrollable = true, kids = rows.toList())))

    @Test
    fun onDeveloperOptionsItPressesWirelessDebugging() {
        val wireless = row("Wireless debugging")
        val step = Pairing.next(screen(row("USB debugging", checkable = true), wireless, row("Revoke USB debugging authorizations")), labels)
        assertTrue(step is Pairing.Step.Press)
        assertSame(wireless, (step as Pairing.Step.Press).node)
    }

    @Test
    fun onWirelessDebuggingItPressesPairWithCodeNeverDisabled() {
        val pair = row("Pair device with pairing code")
        val step = Pairing.next(screen(row("Disabled", checkable = true), row("Enabled", checkable = true), pair,
            row("Device name"), title = "Wireless debugging"), labels)
        assertSame(pair, (step as Pairing.Step.Press).node)
    }

    @Test
    fun aSwitchCalledWirelessDebuggingIsNeverPressed() {
        val step = Pairing.next(screen(row("Wireless debugging", checkable = true), row("Device name")), labels)
        assertEquals(Pairing.Step.Wait, step)
    }

    @Test
    fun theTitleAloneIsNotPressed() {
        val step = Pairing.next(screen(row("Disabled", checkable = true), title = "Wireless debugging"), labels)
        assertEquals(Pairing.Step.Wait, step)
    }

    @Test
    fun withWirelessDebuggingOutOfSightItScrolls() {
        val list = Fake(scrollable = true, kids = listOf(row("Stay awake", checkable = true), row("Bug report")))
        val step = Pairing.next(Fake(kids = listOf(list)), labels)
        assertSame(list, (step as Pairing.Step.Scroll).node)
    }

    @Test
    fun thePairingScreenGivesItsPortAndCode() {
        val root = Fake(kids = listOf(
            Fake(text = "Wi‑Fi pairing code", viewId = "com.android.tv.settings:id/pairing_code_title"),
            Fake(text = "482915", viewId = "com.android.tv.settings:id/pairing_code"),
            Fake(text = "IP address & Port", viewId = "com.android.tv.settings:id/ip_address_port_title"),
            Fake(text = "192.168.1.69:41237", viewId = "com.android.tv.settings:id/ip_address_port"),
        ))
        assertEquals(Pairing.Step.Pair(41237, "482915"), Pairing.next(root, labels))
    }

    @Test
    fun withoutViewNamesItStillReadsThem() {
        val root = Fake(kids = listOf(Fake(text = "Wi‑Fi pairing code"), Fake(text = "482 915"), Fake(text = "192.168.1.69:41237")))
        assertEquals(Pairing.Step.Pair(41237, "482915"), Pairing.next(root, labels))
    }

    @Test
    fun wirelessDebuggingsOwnPortIsNeverTakenForThePairingOne() {
        val pair = row("Pair device with pairing code")
        val root = Fake(kids = listOf(
            Fake(text = "Wireless debugging", viewId = "android:id/title"),
            Fake(text = "IP address & Port", viewId = "android:id/title"),
            Fake(text = "192.168.1.69:36817", viewId = "android:id/summary"),
            Fake(text = "Device name", viewId = "android:id/title"),
            Fake(text = "424242", viewId = "android:id/summary"),
            pair,
        ))
        assertSame(pair, (Pairing.next(root, labels) as Pairing.Step.Press).node)
    }

    @Test
    fun codesAndPorts() {
        assertEquals("123456", Pairing.code("123456"))
        assertNull(Pairing.code("12345"))
        assertNull(Pairing.code("1234567"))
        assertNull(Pairing.code("12a456"))
        assertEquals(37145, Pairing.port("192.168.1.69:37145"))
        assertEquals(5555, Pairing.port("[fe80::1]:5555"))
        assertNull(Pairing.port("IP address & Port"))
        assertNull(Pairing.port("12:30"))
        assertNull(Pairing.port("192.168.1.69:99999"))
    }
}
