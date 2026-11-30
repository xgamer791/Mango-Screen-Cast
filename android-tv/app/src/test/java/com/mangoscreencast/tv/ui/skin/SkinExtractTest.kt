package com.mangoscreencast.tv.ui.skin

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Reading one of the TV's own menus out of its views (SkinExtract), so Mango can draw it its own way: the
 * TV's settings as Android's two panels lay them out, a panel as Hisense's Picture is, a bar with one
 * slider, a dialog; and what can't be read as a menu, which gives nothing, so the TV's own stays showing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SkinExtractTest {
    private fun read(tree: SkinNode) = SkinExtract.menu(tree, SCREEN_W, SCREEN_H)

    private fun names(menu: SkinMenu) = menu.items.map {
        when (it) {
            is SkinItem.Header -> "[${it.text}]"
            is SkinItem.Note -> "(${it.text})"
            is SkinItem.Row -> it.name
        }
    }

    // ---- The TV's settings ----

    @Test
    fun networkAndInternetIsReadAsItIsOnTheTv() {
        val menu = read(TvSettingsViews.network())!!
        assertEquals("Network & Internet", menu.title)
        assertEquals(
            listOf(
                "Wi-Fi", "[Available networks]", "MangoNet", "[Other options]", "Quick connect", "Add new network",
                "Scanning always available",
            ),
            names(menu),
        )
        assertEquals(SkinMenu.Layout.PAGE, menu.layout)
        assertEquals("nothing is previewed beside the list", "", menu.aside)
    }

    @Test
    fun aRowWithASwitchIsOneThatsOnOrOffAndItsOnAndOffArentItsWords() {
        val on = read(TvSettingsViews.network(wifi = true))!!.rows[0]
        assertEquals(SkinItem.Kind.SWITCH, on.kind)
        assertTrue(on.on)
        assertEquals("the switch's own ON isn't a value", "", on.value)
        assertEquals("", on.second)
        assertFalse("OK turns it; it opens nothing", on.opens)
        assertFalse(read(TvSettingsViews.network(wifi = false))!!.rows[0].on)
    }

    @Test
    fun whatsWrittenUnderARowsNameIsItsSecondLine() {
        val network = read(TvSettingsViews.network())!!.rows[1]
        assertEquals("MangoNet", network.name)
        assertEquals("Connected", network.second)
        assertEquals("", network.value)
        assertEquals(SkinItem.Kind.PLAIN, network.kind)
        assertTrue("OK on a plain row opens something", network.opens)
    }

    @Test
    fun theRowWithTheFocusIsTheTvs() {
        assertEquals("Wi-Fi", read(TvSettingsViews.network())!!.focused?.name)
        val moved = read(TvSettingsViews.network(focus = "Quick connect"))!!
        assertEquals("Quick connect", moved.focused?.name)
        assertEquals("one row has it", 1, moved.rows.count { it.focused })
    }

    @Test
    fun theSettingsFirstPageHasItsHeaderItsRowsAndThePreviewBesideThem() {
        val menu = read(TvSettingsViews.home())!!
        assertEquals("Settings", menu.title)
        assertEquals(
            listOf("[General Settings]", "Channels & Inputs", "Display & Sound", "Network & Internet", "Accounts & Profiles", "Privacy", "Apps"),
            names(menu),
        )
        assertEquals("Channels, external inputs", menu.rows[0].second)
        assertEquals("MangoNet", menu.rows[2].second)
        assertEquals("Channels & Inputs", menu.focused?.name)
        // The next level, previewed in the pane beside the list: its rows, not its name again.
        assertEquals("Channels\nExternal inputs\nParental Control", menu.aside)
        assertEquals(SkinMenu.Layout.PAGE, menu.layout)
    }

    @Test
    fun thePreviewsRowsAreNeverTheLists() {
        val menu = read(TvSettingsViews.home())!!
        assertFalse("Channels" in names(menu))
        assertFalse("Parental Control" in names(menu))
    }

    @Test
    fun aListOfChoicesHasTheChosenOneOn() {
        val p = TvSettingsViews.MAIN
        val menu = read(
            TvSettingsViews.screen(
                TvSettingsViews.pane(
                    p, TvSettingsViews.PREVIEW, "Screen saver",
                    TvSettingsViews.row(p, 270, "Ambient mode", widget = TvSettingsViews.radio(p, 270, true)),
                    TvSettingsViews.row(p, 398, "Turn screen off", widget = TvSettingsViews.radio(p, 398, false), focused = true),
                ),
            ),
        )!!
        assertEquals(listOf(SkinItem.Kind.RADIO, SkinItem.Kind.RADIO), menu.rows.map { it.kind })
        assertEquals(listOf(true, false), menu.rows.map { it.on })
        assertEquals("Turn screen off", menu.focused?.name)
        assertFalse(menu.rows.any { it.opens })
    }

    @Test
    fun aCheckBoxIsACheckAndARowTurnedOffIsntEnabled() {
        val p = TvSettingsViews.MAIN
        val menu = read(
            TvSettingsViews.screen(
                TvSettingsViews.pane(
                    p, TvSettingsViews.PREVIEW, "Captions",
                    TvSettingsViews.row(p, 270, "Display", widget = TvSettingsViews.checkBox(p, 270, true), focused = true),
                    TvSettingsViews.row(p, 398, "Text size", "Normal", enabled = false),
                ),
            ),
        )!!
        assertEquals(SkinItem.Kind.CHECK, menu.rows[0].kind)
        assertTrue(menu.rows[0].on)
        assertTrue(menu.rows[0].enabled)
        assertFalse(menu.rows[1].enabled)
    }

    @Test
    fun aSliderHasHowFarAlongItIsAndItsNumber() {
        val p = TvSettingsViews.MAIN
        val slider = SkinNode(
            className = "android.widget.SeekBar", viewId = "${TvSettingsViews.PKG}:id/seekbar", bounds = at(p + 250, 320, p + 600, 350),
            range = SkinRange(0f, 100f, 35f),
        )
        val value = words("35", at(p + 620, 316, p + 660, 354), "${TvSettingsViews.PKG}:id/seekbar_value")
        val row = SkinNode(
            className = "android.widget.LinearLayout", bounds = at(p + 104, 270, p + 784, 390), focusable = true, clickable = true, focused = true,
            children = listOf(words("Volume", at(p + 144, 280, p + 300, 310), "android:id/title"), slider, value),
        )
        val menu = read(TvSettingsViews.screen(TvSettingsViews.pane(p, TvSettingsViews.PREVIEW, "System sounds", row)))!!
        val read = menu.rows.single()
        assertEquals(SkinItem.Kind.SLIDER, read.kind)
        assertEquals(0.35f, read.fraction!!, 0.001f)
        assertEquals("35", read.value)
        assertEquals("Volume", read.name)
        assertFalse(read.opens)
    }

    @Test
    fun aSlidersRangeIsReadFromEndToEnd() {
        assertEquals(0f, SkinRange(0f, 100f, 0f).fraction!!, 0f)
        assertEquals(1f, SkinRange(0f, 100f, 100f).fraction!!, 0f)
        assertEquals(0.5f, SkinRange(-50f, 50f, 0f).fraction!!, 0f)
        assertEquals("beyond its end is its end", 1f, SkinRange(0f, 10f, 12f).fraction!!, 0f)
        assertNull("a range of nothing says nothing", SkinRange(5f, 5f, 5f).fraction)
    }

    @Test
    fun aLongSentenceAmongTheRowsIsANoteAndNotAHeader() {
        val p = TvSettingsViews.MAIN
        val sentence = "Lets Google's location service and other apps scan for networks, even when Wi-Fi is off."
        val menu = read(
            TvSettingsViews.screen(
                TvSettingsViews.pane(
                    p, TvSettingsViews.PREVIEW, "Scanning",
                    TvSettingsViews.row(p, 270, "Scanning always available", widget = TvSettingsViews.switch(p, 270, true), focused = true),
                    box(at(p + 104, 402, p + 784, 500), words(sentence, at(p + 144, 410, p + 760, 490), "android:id/title")),
                ),
            ),
        )!!
        assertEquals(listOf("Scanning always available", "($sentence)"), names(menu))
    }

    // ---- What isn't a menu ----

    @Test
    fun aScreenWithNoRowsIsNoMenu() {
        val p = TvSettingsViews.MAIN
        assertNull(read(TvSettingsViews.screen(TvSettingsViews.pane(p, TvSettingsViews.PREVIEW, "Loading"))))
        assertNull(read(SkinNode()))
        assertNull(read(box(at(0, 0, SCREEN_W, SCREEN_H), words("Just words", at(100, 100, 400, 140)))))
    }

    @Test
    fun rowsWithTheFocusSomewhereElseAreNoMenu() {
        // The focus is in a box to type in, which isn't a row: the TV's own screen has to be seen.
        val p = TvSettingsViews.MAIN
        val typing = SkinNode(className = "android.widget.EditText", bounds = at(1300, 300, 1800, 380), focusable = true, focused = true)
        val tree = box(
            at(0, 0, SCREEN_W, SCREEN_H),
            TvSettingsViews.pane(p, TvSettingsViews.PREVIEW, "Device name", TvSettingsViews.row(p, 270, "Living room"), TvSettingsViews.row(p, 398, "Bedroom")),
            typing,
        )
        assertNull(read(tree))
    }

    @Test
    fun rowsWithNoFocusAtAllAreNoMenu() {
        val p = TvSettingsViews.MAIN
        val tree = TvSettingsViews.screen(
            TvSettingsViews.pane(p, TvSettingsViews.PREVIEW, "System", TvSettingsViews.row(p, 270, "About"), TvSettingsViews.row(p, 398, "Storage")),
        )
        assertNull(read(tree))
    }

    @Test
    fun aScreenWithNoSizeIsNoMenu() {
        assertNull(SkinExtract.menu(TvSettingsViews.network(), 0, 0))
    }

    // ---- A panel, a bar, a dialog ----

    @Test
    fun aPanelAtTheRightIsAPanelWhereItIs() {
        val menu = read(HisensePanel.picture())!!
        assertEquals(SkinMenu.Layout.PANEL, menu.layout)
        assertEquals("Picture", menu.title)
        assertEquals(listOf("Picture Mode", "Brightness", "Apply Picture Settings"), names(menu))
        assertEquals("all of their panel is covered", HisensePanel.PANEL, menu.bounds)
    }

    @Test
    fun aBoxOfWordsBesideAPanelIsItsAsideWithItsOwnPlace() {
        val menu = read(HisensePanel.picture())!!
        assertEquals("Adjust the overall brightness of the picture.", menu.aside)
        assertEquals(HisensePanel.BOX, menu.asideBounds)
        assertFalse("it's none of the list", menu.aside in names(menu))
    }

    @Test
    fun aPanelsRowsHaveWhatTheyreSetTo() {
        val rows = read(HisensePanel.picture())!!.rows
        // A value that's picked is under its name, a glyph at each end of it: Left and Right change it.
        assertEquals("Energy Saving", rows[0].second)
        assertEquals("", rows[0].value)
        assertTrue(rows[0].steps)
        assertFalse(rows[0].opens)
        // A number is at the end of its name's line, over its bar.
        assertEquals(SkinItem.Kind.SLIDER, rows[1].kind)
        assertEquals(0.5f, rows[1].fraction!!, 0.001f)
        assertEquals("50", rows[1].value)
        assertEquals("", rows[1].second)
        assertTrue(rows[1].focused)
        assertEquals("All Sources", rows[2].second)
        assertTrue(rows[2].opens)
        assertFalse(rows[2].steps)
    }

    @Test
    fun aPanelWithNothingBesideItHasNoAside() {
        val menu = read(HisensePanel.screen(null, HisensePanel.picker(136, "Picture Mode", "Standard", focused = true), HisensePanel.row(256, "Backlight")))!!
        assertEquals("", menu.aside)
        assertNull(menu.asideBounds)
        assertEquals(SkinMenu.Layout.PANEL, menu.layout)
        assertEquals("their pane, though its window is the whole screen", HisensePanel.PANEL, menu.bounds)
    }

    @Test
    fun hisensesIslandIsABarWhereItIs() {
        val menu = read(HisensePanel.island("Backlight", 80))!!
        assertEquals(SkinMenu.Layout.BAR, menu.layout)
        assertEquals(HisensePanel.ISLAND, menu.bounds)
        val row = menu.rows.single()
        assertEquals("Backlight", row.name)
        assertEquals("80", row.value)
        assertEquals(0.8f, row.fraction!!, 0.001f)
        assertTrue(row.focused)
    }

    @Test
    fun hisensesQuickMenuIsItsTilesInOrderInItsStrip() {
        val menu = read(HisensePanel.quickMenu("Sound Mode", "Settings" to "", "Picture Mode" to "Standard", "Sound Mode" to "Theater", "Sleep Timer" to "Off"))!!
        assertEquals(listOf("Settings", "Picture Mode", "Sound Mode", "Sleep Timer"), names(menu))
        assertEquals("Sound Mode", menu.focused?.name)
        assertEquals("Theater", menu.focused?.second)
        assertEquals(SkinMenu.Layout.STRIP, menu.layout)
        assertEquals(HisensePanel.STRIP, menu.bounds)
        assertNull(menu.asideBounds)
    }

    private val eight = listOf("Settings", "Quick Tools", "Sound Mode", "Picture Mode", "Sleep Timer", "Audio Output", "Inputs", "Screen Off")

    @Test
    fun eightTilesSideBySideAreAStripInTheirOrderFromLeftToRight() {
        val tiles = eight.map { it to "" }.toTypedArray()
        val menu = read(HisensePanel.quickMenu("Settings", *tiles, hint = "Long press [OK] to adjust the order"))!!
        assertEquals(SkinMenu.Layout.STRIP, menu.layout)
        assertEquals(eight, menu.rows.map { it.name })
        assertEquals("Settings", menu.focused?.name)
        assertTrue("what it says of itself is its name or beside it, never a tile", (menu.title + menu.aside).contains("Long press [OK] to adjust the order"))
        assertEquals(8, menu.items.size)
        // Right on the remote: the focus is on the next tile along.
        val moved = read(HisensePanel.quickMenu("Quick Tools", *tiles, hint = "Long press [OK] to adjust the order"))!!
        assertEquals("Quick Tools", moved.focused?.name)
        assertEquals(eight, moved.rows.map { it.name })
    }

    @Test
    fun theTvsSettingsWithOnePaneAreStillAPage() {
        val p = TvSettingsViews.MAIN
        val one = TvSettingsViews.screen(TvSettingsViews.pane(p, TvSettingsViews.PREVIEW, "System", TvSettingsViews.row(p, 270, "About", focused = true)))
        assertEquals(SkinMenu.Layout.PAGE, read(one)!!.layout)
    }

    @Test
    fun oneSliderInAStripOfTheScreenIsABar() {
        val strip = at(460, 900, 1460, 1000)
        val row = SkinNode(
            className = "android.widget.LinearLayout", bounds = at(480, 910, 1440, 990), focusable = true, focused = true,
            children = listOf(
                words("Brightness", at(500, 930, 700, 970)),
                SkinNode(className = "android.widget.SeekBar", bounds = at(720, 940, 1340, 960), range = SkinRange(0f, 100f, 62f)),
                words("62", at(1360, 930, 1420, 970)),
            ),
        )
        val menu = read(box(at(0, 0, SCREEN_W, SCREEN_H), box(strip, row), pkg = HisensePanel.PKG))!!
        assertEquals(SkinMenu.Layout.BAR, menu.layout)
        assertEquals(strip, menu.bounds)
        val read = menu.rows.single()
        assertEquals("Brightness", read.name)
        assertEquals("62", read.value)
        assertEquals(0.62f, read.fraction!!, 0.001f)
        assertTrue(read.focused)
    }

    @Test
    fun aSliderThatTakesNoFocusIsStillABar() {
        val strip = at(460, 900, 1460, 1000)
        val tree = box(
            at(0, 0, SCREEN_W, SCREEN_H),
            box(
                strip,
                words("Backlight", at(500, 930, 700, 970)),
                SkinNode(className = "android.widget.ProgressBar", bounds = at(720, 940, 1340, 960), range = SkinRange(0f, 100f, 80f)),
                words("80", at(1360, 930, 1420, 970)),
            ),
            pkg = HisensePanel.PKG,
        )
        val menu = read(tree)!!
        assertEquals(SkinMenu.Layout.BAR, menu.layout)
        assertEquals(strip, menu.bounds)
        assertEquals("Backlight", menu.rows.single().name)
        assertEquals("80", menu.rows.single().value)
        assertEquals(0.8f, menu.rows.single().fraction!!, 0.001f)
    }

    private fun dialog(pkg: String): SkinNode {
        fun button(text: String, left: Int, focused: Boolean) = SkinNode(
            className = "android.widget.Button", text = text, bounds = at(left, 640, left + 160, 700), focusable = true, clickable = true,
            focused = focused,
        )
        return box(
            at(0, 0, SCREEN_W, SCREEN_H),
            box(
                at(560, 340, 1360, 740),
                words("Forget network?", at(600, 370, 900, 420), "android:id/alertTitle"),
                words("This TV will no longer join MangoNet by itself.", at(600, 450, 1320, 520), "android:id/message"),
                box(at(560, 620, 1360, 720), button("Cancel", 1000, false), button("Forget", 1180, true), cls = "android.widget.LinearLayout"),
                cls = "android.widget.LinearLayout",
            ),
            pkg = pkg,
        )
    }

    @Test
    fun aDialogsButtonsAreItsRowsSideBySide() {
        val menu = read(dialog(HisensePanel.PKG))!!
        assertEquals(listOf("Cancel", "Forget"), names(menu))
        assertEquals("Forget", menu.focused?.name)
        assertEquals("This TV will no longer join MangoNet by itself.", menu.aside)
        assertEquals("one box of theirs to cover", at(560, 340, 1360, 740), menu.bounds)
        assertNull(menu.asideBounds)
        assertEquals("two buttons under what's asked are a panel's rows, not a dock of tiles", SkinMenu.Layout.PANEL, menu.layout)
    }

    @Test
    fun theTvsSettingsFillTheScreenEvenWhenLittleOfThemSaysSo() {
        // Their windows are opaque: a page of Mango's hides them, where a panel would leave them showing round it.
        assertEquals(SkinMenu.Layout.PAGE, read(dialog(TvSettingsViews.PKG))!!.layout)
    }

    // ---- The TV's real screens, as uiautomator dumped them on the TV (src/test/resources/skin) ----

    private val remotes = listOf(
        "Bluetooth", "Pair accessory", "[ACCESSORIES]", "Xbox Wireless Controller", "[REMOTE CONTROL]", "Smart RC 001 setting",
        "Pair Remote Control",
    )

    @Test
    fun theTvsRemotesAndAccessoriesIsReadWhole() {
        val menu = read(SkinDump.read("tv-remotes.xml"))
        assertNotNull(menu)
        assertEquals("Remotes & Accessories", menu!!.title)
        assertEquals(remotes, names(menu))
        assertEquals(SkinMenu.Layout.PAGE, menu.layout)
        assertEquals("Bluetooth has the focus, and previews nothing", "", menu.aside)
        assertEquals("Bluetooth", menu.focused?.name)
        assertEquals("Connected", menu.rows.single { it.name == "Xbox Wireless Controller" }.second)
        assertTrue(menu.rows.single { it.name == "Pair accessory" }.opens)
    }

    @Test
    fun aRowsSwitchThatTakesTheFocusItselfIsNoRowOfItsOwn() {
        // On the TV the switch in Bluetooth's row can take the focus, as the row can.
        val menu = read(SkinDump.read("tv-remotes.xml"))!!
        assertEquals(5, menu.rows.size)
        val bluetooth = menu.rows[0]
        assertEquals("Bluetooth", bluetooth.name)
        assertEquals(SkinItem.Kind.SWITCH, bluetooth.kind)
        assertTrue(bluetooth.on)
        assertTrue(bluetooth.focused)
        assertEquals("", bluetooth.value)
        assertFalse(bluetooth.opens)
    }

    @Test
    fun theNextLevelPreviewedBesideTheListIsTheAside() {
        val menu = read(SkinDump.read("tv-remotes-preview.xml"))!!
        assertEquals("Remotes & Accessories", menu.title)
        assertEquals(remotes, names(menu))
        assertEquals("Xbox Wireless Controller", menu.focused?.name)
        assertEquals("Disconnected", menu.focused?.second)
        // Its rows by name, and the one that only says something with what it says; not its own name again.
        assertEquals("Connect\nRename\nForget\nBluetooth address: 00:11:22:33:44:55", menu.aside)
        assertEquals(SkinMenu.Layout.PAGE, menu.layout)
    }

    @Test
    fun aQuestionWithItsAnswersIsAPageOfTwoRows() {
        // Android's guided step: what's asked on the left, Yes and No on the right.
        val menu = read(SkinDump.read("tv-disconnect.xml"))!!
        assertEquals("Disconnect from Xbox Wireless Controller", menu.title)
        assertEquals(listOf("Yes", "No"), names(menu))
        assertEquals("Yes", menu.focused?.name)
        assertEquals("", menu.aside)
        assertEquals(SkinMenu.Layout.PAGE, menu.layout)
        assertFalse("an answer does what it says; it opens nothing", menu.rows.any { it.opens })
    }

    @Test
    fun developerOptionsIsReadWithItsSwitchesAndTheRowThatsTurnedOff() {
        val menu = read(SkinDump.read("tv-developer.xml"))!!
        assertEquals("Developer options", menu.title)
        // The row cut off at the foot of the screen, with none of its words showing, is left out.
        assertEquals(
            listOf(
                "Stay awake", "Enable Bluetooth HCI snoop log", "OEM unlocking", "Picture color mode", "[DEBUGGING]", "USB debugging",
                "Revoke USB debugging authorizations",
            ),
            names(menu),
        )
        assertEquals(SkinMenu.Layout.PAGE, menu.layout)
        val focused = menu.focused!!
        assertEquals("Picture color mode", focused.name)
        assertEquals(SkinItem.Kind.SWITCH, focused.kind)
        assertFalse(focused.on)
        assertEquals("Use sRGB", focused.second)
        val awake = menu.rows[0]
        assertEquals(SkinItem.Kind.SWITCH, awake.kind)
        assertEquals("Screen will never sleep", awake.second)
        val log = menu.rows[1]
        assertEquals(SkinItem.Kind.PLAIN, log.kind)
        assertEquals("Disabled", log.second)
        assertTrue(log.opens)
        val oem = menu.rows[2]
        assertFalse("turned off in the TV's menu", oem.enabled)
        assertEquals(SkinItem.Kind.SWITCH, oem.kind)
        assertTrue(menu.rows.filter { it !== oem }.all { it.enabled })
    }

    @Test
    fun wirelessDebuggingKeepsEveryRowTheOnesThatOnlySaySomethingToo() {
        val menu = read(SkinDump.read("tv-wireless-debugging.xml"))!!
        assertEquals("Wireless debugging", menu.title)
        assertEquals(
            listOf(
                "Pair device with pairing code", "Device name", "IP address & Port", "[PAIRED DEVICES]", "someone@LAPTOP",
                "someone@MacBook-Air.local",
            ),
            names(menu),
        )
        assertEquals(SkinMenu.Layout.PAGE, menu.layout)
        assertTrue(menu.rows[0].opens)
        // The TV's name and address take no focus: they're rows all the same, that open nothing.
        assertEquals("Living Room TV", menu.rows[1].second)
        assertEquals("192.168.1.20:40001", menu.rows[2].second)
        assertFalse(menu.rows[1].opens || menu.rows[1].focused || menu.rows[2].opens)
        assertEquals("someone@LAPTOP", menu.focused?.name)
        assertEquals("Currently connected", menu.focused?.second)
        assertEquals("Currently connected", menu.rows[4].second)
    }

    @Test
    fun aPairingCodeShownBesideTheListIsSaidBesideIt() {
        val p = TvSettingsViews.MAIN
        val q = TvSettingsViews.PREVIEW
        val tree = TvSettingsViews.screen(
            TvSettingsViews.pane(p, q, "Wireless debugging", TvSettingsViews.row(p, 270, "Pair device with pairing code", focused = true)),
            TvSettingsViews.pane(
                q, SCREEN_W, "Pair with device",
                words("482913", at(q + 144, 300, q + 500, 400), "${TvSettingsViews.PKG}:id/pairing_code"),
                words("192.168.1.20:37145", at(q + 144, 420, q + 500, 460), "${TvSettingsViews.PKG}:id/ip_address_port"),
                frame = "frame2",
            ),
        )
        val menu = read(tree)!!
        assertEquals("Wireless debugging", menu.title)
        assertEquals(listOf("Pair device with pairing code"), names(menu))
        assertEquals("Pair with device\n482913\n192.168.1.20:37145", menu.aside)
    }

    @Test
    fun aScreenThatOnlyShowsAPairingCodeIsLeftToTheTv() {
        // Its code and its address, and nothing that takes the focus: never an empty drawing over it.
        val p = TvSettingsViews.MAIN
        fun fact(top: Int, title: String, summary: String) = box(
            at(p + 104, top, p + 784, top + 120),
            words(title, at(p + 144, top + 22, p + 500, top + 62), "android:id/title"),
            words(summary, at(p + 144, top + 66, p + 500, top + 98), "android:id/summary"),
            cls = "android.widget.LinearLayout",
        )
        val tree = TvSettingsViews.screen(
            TvSettingsViews.pane(
                p, TvSettingsViews.PREVIEW, "Pair with device",
                fact(270, "Wi-Fi pairing code", "482913"), fact(398, "IP address & Port", "192.168.1.20:37145"),
            ),
        )
        assertNull(read(tree))
    }

    @Test
    fun aRowCutOffAtTheEdgeOfTheirListIsMarkedSo() {
        // Developer options on the TV: Stay awake is half under the page's name, the rest are whole.
        val menu = read(SkinDump.read("tv-developer.xml"))!!
        assertTrue(menu.rows[0].partial)
        assertEquals("Stay awake", menu.rows[0].name)
        assertTrue(menu.rows.drop(1).none { it.partial })
        assertTrue(read(SkinDump.read("tv-remotes.xml"))!!.rows.none { it.partial })
    }

    @Test
    fun aCutOffRowsWordsGoWhereTheWholeRowsDo() {
        // Its name and what's under it are squeezed onto one line by the list's edge: under the name, as in the rows above.
        val p = TvSettingsViews.MAIN
        val cut = SkinNode(
            className = "android.widget.LinearLayout", bounds = at(p + 104, 1046, p + 784, SCREEN_H), focusable = true, clickable = true,
            children = listOf(
                words("Desktop", at(p + 248, 1046, p + 420, SCREEN_H), "android:id/title"),
                words("Currently connected", at(p + 248, 1050, p + 480, SCREEN_H), "android:id/summary"),
            ),
        )
        val menu = read(
            TvSettingsViews.screen(
                TvSettingsViews.pane(
                    p, TvSettingsViews.PREVIEW, "Wireless debugging",
                    TvSettingsViews.row(p, 270, "Laptop", "Currently connected", focused = true),
                    TvSettingsViews.row(p, 398, "Phone", "Never used"),
                    cut,
                ),
            ),
        )!!
        val desktop = menu.rows[2]
        assertTrue(desktop.partial)
        assertEquals("Currently connected", desktop.second)
        assertEquals("", desktop.value)
        assertFalse(menu.rows[0].partial || menu.rows[1].partial)
    }

    @Test
    fun aRowCutOffDownToTheLineUnderItsNameIsLeftOut() {
        // Their list has moved on: all that shows of the first row is what's under its name, which isn't a name.
        val p = TvSettingsViews.MAIN
        val cut = SkinNode(
            className = "android.widget.LinearLayout", bounds = at(p + 104, 246, p + 784, 286), focusable = true, clickable = true,
            children = listOf(words("Screen will never sleep", at(p + 248, 250, p + 520, 282), "android:id/summary")),
        )
        val menu = read(
            TvSettingsViews.screen(
                TvSettingsViews.pane(
                    p, TvSettingsViews.PREVIEW, "Developer options",
                    cut,
                    TvSettingsViews.row(p, 294, "Enable Bluetooth HCI snoop log", "Disabled"),
                    TvSettingsViews.row(p, 422, "Picture color mode", "Use sRGB", focused = true),
                ),
            ),
        )!!
        assertEquals(listOf("Enable Bluetooth HCI snoop log", "Picture color mode"), names(menu))
    }

    @Test
    fun aDumpKeepsEachViewsPlaceAndState() {
        val screen = SkinDump.read("tv-remotes.xml")
        assertEquals("com.android.tv.settings", screen.packageName)
        assertEquals(at(0, 0, SCREEN_W, SCREEN_H), screen.bounds)
        fun all(node: SkinNode): List<SkinNode> = listOf(node) + node.children.flatMap(::all)
        val row = all(screen).single { it.description == "Bluetooth, ON, Switch" }
        assertTrue(row.focusable && row.focused && row.clickable)
        assertEquals(at(220, 309, 900, 432), row.bounds)
        val switch = all(screen).single { it.idName == "switch_widget" }
        assertTrue(switch.checkable && switch.checked && switch.focusable)
        assertEquals("android:id/switch_widget", switch.viewId)
        assertEquals("Remotes & Accessories", all(screen).single { it.idName == "decor_title" }.text)
    }
}
