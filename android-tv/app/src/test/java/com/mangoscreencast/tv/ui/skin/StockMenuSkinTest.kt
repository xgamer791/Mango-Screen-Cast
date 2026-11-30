package com.mangoscreencast.tv.ui.skin

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings as SystemSettings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.mangoscreencast.tv.Settings
import com.mangoscreencast.tv.ui.PanelFrost
import com.mangoscreencast.tv.ui.frames
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.Executor

/**
 * When Mango's drawing of one of the TV's menus goes up and comes down (StockMenuSkin): up while their
 * window is in front and reads as a menu, following it as it changes; down at once when another app's is,
 * for a keyboard, and when anything goes wrong; kept a moment while a menu can't be read between two
 * pages; and up before the menu is when Mango opens it itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class StockMenuSkinTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    /** The screen, as the test says it is. */
    private class FakeScreen : StockMenuSkin.Screen {
        var front: String? = null
        var keyboard = false
        var tree: SkinNode? = null
        var closely = false
        var broken = false
        var looks = 0
        var afresh = 0

        /** A window of theirs among the windows on screen. */
        var spot: StockMenuSkin.Spot? = null

        override fun spot() = spot

        /** A picture of the screen, when one is to be had. */
        var shot: android.graphics.Bitmap? = null

        override fun shoot(got: (android.graphics.Bitmap?) -> Unit) = got(shot)

        override fun front() = front

        override fun look(afresh: Boolean): StockMenuSkin.Sight {
            looks++
            if (afresh) this.afresh++
            if (broken) throw IllegalStateException("the screen can't be read")
            val inFront = StockMenuSkin.skinned(front)
            return StockMenuSkin.Sight(front, keyboard, tree.takeIf { inFront || spot != null }, ahead = !inFront && spot != null)
        }

        override fun listen(closely: Boolean) {
            this.closely = closely
        }
    }

    private val screen = FakeScreen()
    private lateinit var skin: StockMenuSkin
    private lateinit var frostWorker: Executor

    private val tv = StockMenuSkin.TV_SETTINGS
    private val window = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
    private val content = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        context.getSharedPreferences("mango", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(StockMenuSkin.KEPT, Context.MODE_PRIVATE).edit().clear().commit()
        // The wallpaper is frosted, and the screen read, where the test is.
        frostWorker = PanelFrost.worker
        PanelFrost.worker = Executor { it.run() }
        skin = StockMenuSkin(context, screen)
        skin.reader = Executor { it.run() }
    }

    @After
    fun tearDown() {
        skin.stop()
        PanelFrost.worker = frostWorker
    }

    /** Their window comes to the front showing `tree`. */
    private fun theirs(tree: SkinNode = TvSettingsViews.network(), pkg: String = tv) {
        screen.front = pkg
        screen.tree = tree
        skin.onEvent(window, pkg)
        frames(60)
    }

    private fun changed(tree: SkinNode) {
        screen.tree = tree
        skin.onEvent(content, screen.front.orEmpty())
        frames(60)
    }

    // ---- Up, and following ----

    @Test
    fun whileTheirMenuIsInFrontItsDrawnOver() {
        assertFalse(skin.showing)
        theirs()
        assertTrue(skin.showing)
        assertEquals("Network & Internet", skin.shown?.title)
        assertEquals("Wi-Fi", skin.shown?.focused?.name)
        assertTrue("it hears everything the menu does", screen.closely)
    }

    @Test
    fun itsWindowIsOverEverythingAndTakesNoKeysOrFocus() {
        theirs()
        val params = skin.drawing!!.layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, params.type)
        val wanted = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        assertEquals(wanted, params.flags and wanted)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.width)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.height)
    }

    @Test
    fun itFollowsTheMenuAsItChanges() {
        theirs()
        changed(TvSettingsViews.network(focus = "Quick connect"))
        assertEquals("Quick connect", skin.shown?.focused?.name)
        changed(TvSettingsViews.network(focus = "Quick connect", wifi = false))
        assertFalse(skin.shown!!.rows[0].on)
        changed(TvSettingsViews.home())
        assertEquals("another page of theirs", "Settings", skin.shown?.title)
    }

    @Test
    fun manyChangesAtOnceAreOneReading() {
        theirs()
        val before = screen.looks
        screen.tree = TvSettingsViews.network(focus = "MangoNet")
        repeat(20) { skin.onEvent(content, tv) }
        frames(32)
        assertEquals(1, screen.looks - before)
        assertEquals("MangoNet", skin.shown?.focused?.name)
    }

    @Test
    fun aMenuThatChangedWithoutSayingSoIsReadAgainAnyway() {
        theirs()
        screen.tree = TvSettingsViews.network(focus = "Add new network")
        val afresh = screen.afresh
        frames(StockMenuSkin.POLL_MS + 100)
        assertTrue("read afresh", screen.afresh > afresh)
        assertEquals("Add new network", skin.shown?.focused?.name)
    }

    /** Their list of `names`, showing the ones from `from` to `to`, the one called `focus` focused. */
    private fun list(names: List<String>, from: Int, to: Int, focus: String): SkinNode {
        val p = TvSettingsViews.MAIN
        val rows = names.subList(from, to).mapIndexed { i, name -> TvSettingsViews.row(p, 270 + i * 128, name, focused = name == focus) }
        return TvSettingsViews.screen(TvSettingsViews.pane(p, TvSettingsViews.PREVIEW, "Developer options", *rows.toTypedArray()), TvSettingsViews.pane(TvSettingsViews.PREVIEW, SCREEN_W, null, frame = "frame2"))
    }

    private val options = (1..10).map { "Option $it" }

    @Test
    fun aRowThatScrollsOutOfTheirListStaysInTheDrawing() {
        theirs(list(options, 0, 6, "Option 4"))
        assertEquals(6, skin.shown!!.rows.size)
        changed(list(options, 1, 7, "Option 5"))
        changed(list(options, 2, 8, "Option 6"))
        assertEquals("the two that went off the top of theirs are still in Mango's", options.take(8), skin.shown!!.rows.map { it.name })
        assertEquals("Option 6", skin.shown?.focused?.name)
    }

    @Test
    fun aRowComingAndGoingAtTheEdgeOfTheirListChangesNothingInTheDrawing() {
        theirs(list(options, 0, 7, "Option 4"))
        val drawn = skin.shown
        // The seventh row, half on their screen, is read and not read by turns.
        changed(list(options, 0, 6, "Option 4"))
        assertSame("the very menu that was drawn: nothing was drawn again", drawn, skin.shown)
        changed(list(options, 0, 7, "Option 4"))
        assertSame(drawn, skin.shown)
    }

    @Test
    fun readingTheSameMenuTwiceASecondDrawsNothingAgain() {
        theirs()
        val drawn = skin.shown
        val looks = screen.looks
        frames(StockMenuSkin.POLL_MS * 3 + 100)
        assertTrue("it was read again", screen.looks >= looks + 3)
        assertSame(drawn, skin.shown)
    }

    @Test
    fun aReadingWithNoMenuInTheMiddleOfAPageChangesNothing() {
        theirs(list(options, 0, 6, "Option 4"))
        changed(list(options, 2, 8, "Option 6"))
        val drawn = skin.shown
        val drawing = skin.drawing
        // For a moment, as their list moves, nothing of it has the focus.
        changed(list(options, 2, 8, "nothing"))
        assertTrue(skin.showing)
        assertSame(drawing, skin.drawing)
        assertSame(drawn, skin.shown)
        changed(list(options, 3, 9, "Option 7"))
        assertEquals("and the page is still remembered", options.take(9), skin.shown!!.rows.map { it.name })
    }

    @Test
    fun whenTheirMenuGoesThePageIsForgotten() {
        theirs(list(options, 0, 6, "Option 4"))
        changed(list(options, 2, 8, "Option 6"))
        screen.front = context.packageName
        skin.onEvent(window, context.packageName)
        assertFalse(skin.showing)
        theirs(list(options, 4, 10, "Option 8"))
        assertEquals("only what's on their screen now", options.subList(4, 10), skin.shown!!.rows.map { it.name })
    }

    @Test
    fun mangosOwnDrawingChangingIsNothingToReadAgain() {
        theirs()
        val before = screen.looks
        skin.onEvent(content, context.packageName)
        frames(32)
        assertEquals(before, screen.looks)
    }

    @Test
    fun hisensesPanelsAreDrawnOverToo() {
        theirs(HisensePanel.picture(), HisensePanel.PKG)
        assertTrue(skin.showing)
        assertEquals(SkinMenu.Layout.PANEL, skin.shown?.layout)
        assertEquals("Brightness", skin.shown?.focused?.name)
    }

    // ---- Down ----

    @Test
    fun itComesDownAtOnceWhenAnotherAppsWindowIsInFront() {
        theirs()
        screen.front = "com.netflix.ninja"
        skin.onEvent(window, "com.netflix.ninja")
        assertFalse("with no frame between", skin.showing)
        assertFalse("and the service hears only windows again", screen.closely)
    }

    @Test
    fun itComesDownWhenMangoComesBackToTheFront() {
        theirs()
        screen.front = context.packageName
        skin.onEvent(window, context.packageName)
        assertFalse(skin.showing)
        assertFalse(screen.closely)
    }

    @Test
    fun aWindowOfAnotherAppsThatIsntInFrontLeavesItUp() {
        // The volume bar comes over their menu, which keeps the focus.
        theirs()
        skin.onEvent(window, "com.android.systemui")
        frames(60)
        assertTrue(skin.showing)
        assertTrue(screen.closely)
    }

    @Test
    fun itComesDownIfTheirWindowLeftWithoutAnyWindowSayingSo() {
        theirs()
        screen.front = "com.netflix.ninja"
        frames(StockMenuSkin.POLL_MS + 100)
        assertFalse(skin.showing)
        assertFalse(screen.closely)
    }

    @Test
    fun aKeyboardTakesItDownAndItComesBackAfter() {
        theirs()
        screen.keyboard = true
        skin.onEvent(AccessibilityEvent.TYPE_WINDOWS_CHANGED, "")
        frames(60)
        assertFalse("the keyboard has to be seen", skin.showing)
        assertTrue("their menu is still followed", screen.closely)
        screen.keyboard = false
        skin.onEvent(AccessibilityEvent.TYPE_WINDOWS_CHANGED, "")
        frames(60)
        assertTrue(skin.showing)
    }

    @Test
    fun whatCantBeReadAsAMenuIsLeftToTheTv() {
        // Their window is in front from the start with nothing to read on it.
        theirs(box(at(0, 0, SCREEN_W, SCREEN_H), words("Loading", at(800, 500, 1100, 560)), pkg = tv))
        assertFalse(skin.showing)
        assertTrue("it's still followed, for when there is", screen.closely)
        changed(TvSettingsViews.network())
        assertTrue(skin.showing)
    }

    @Test
    fun aMomentWithNoMenuBetweenTwoPagesKeepsTheLastDrawing() {
        theirs()
        screen.tree = box(at(0, 0, SCREEN_W, SCREEN_H), pkg = tv)
        skin.onEvent(content, tv)
        frames(100)
        assertTrue("theirs isn't flashed", skin.showing)
        assertEquals("Network & Internet", skin.shown?.title)
        changed(TvSettingsViews.home())
        assertTrue(skin.showing)
        assertEquals("Settings", skin.shown?.title)
    }

    @Test
    fun aMenuThatStaysUnreadableComesDown() {
        theirs()
        screen.tree = box(at(0, 0, SCREEN_W, SCREEN_H), pkg = tv)
        skin.onEvent(content, tv)
        frames(StockMenuSkin.GRACE_MS + 300)
        assertFalse(skin.showing)
        assertTrue(screen.closely)
    }

    @Test
    fun anythingGoingWrongTakesItDown() {
        theirs()
        screen.broken = true
        skin.onEvent(content, tv)
        frames(60)
        assertFalse(skin.showing)
        assertFalse(screen.closely)
    }

    @Test
    fun turnedOffItDoesNothing() {
        Settings(context).rebuiltTvMenus = false
        theirs()
        assertFalse(skin.showing)
        assertFalse(screen.closely)
        assertEquals(0, screen.looks)
    }

    @Test
    fun turnedOffWhileItsUpItComesDown() {
        theirs()
        Settings(context).rebuiltTvMenus = false
        skin.onEvent(content, tv)
        assertFalse(skin.showing)
        assertFalse(screen.closely)
    }

    @Test
    fun itsOnUnlessTurnedOff() {
        assertTrue(Settings(context).rebuiltTvMenus)
    }

    @Test
    fun aMenuAlreadyInFrontWhenTheServiceComesIsDrawnOver() {
        screen.front = tv
        screen.tree = TvSettingsViews.network()
        skin.wake()
        frames(60)
        assertTrue(skin.showing)
        skin.stop()
        screen.front = "com.netflix.ninja"
        skin.wake()
        frames(60)
        assertFalse(skin.showing)
        assertFalse(screen.closely)
    }

    // ---- A menu the remote's own key opens ----

    private val windows = AccessibilityEvent.TYPE_WINDOWS_CHANGED
    private val five = arrayOf("Settings" to "", "Quick Tools" to "", "Sound Mode" to "Theater", "Sleep Timer" to "Off", "Help" to "")
    private val quick = HisensePanel.quickMenu("Settings", *five)

    /** Their quick menu's window is put on screen over an app, which still has the focus. */
    private fun quickMenuAppears(tree: SkinNode = quick, id: Int = 7) {
        screen.front = "com.netflix.ninja"
        screen.tree = tree
        screen.spot = StockMenuSkin.Spot(HisensePanel.PKG, id, HisensePanel.STRIP, false, setOf(1, id))
        skin.onEvent(windows, "")
    }

    @Test
    fun aWindowOfTheirsIsFollowedFromTheMomentItsPutOnScreen() {
        quickMenuAppears()
        frames(16)
        assertTrue("the glass is up where their window is, before anything of it is read", skin.showing)
        assertEquals(SkinMenu.Layout.STRIP, skin.shown?.layout)
        assertTrue(screen.closely)
        frames(60)
        assertEquals("and its tiles are drawn before it has the focus", five.map { it.first }, skin.shown!!.rows.map { it.name })
        // Another app's window saying something meanwhile takes nothing down.
        skin.onEvent(window, "com.netflix.ninja")
        assertTrue(skin.showing)
        // Then it takes the focus, and is followed as any menu of theirs is.
        screen.front = HisensePanel.PKG
        skin.onEvent(window, HisensePanel.PKG)
        frames(StockMenuSkin.EXPECT_MS + 500)
        assertTrue(skin.showing)
        assertEquals(SkinMenu.Layout.STRIP, skin.shown?.layout)
    }

    @Test
    fun aWindowOfTheirsThatNeverTakesTheFocusIsGivenUpOn() {
        quickMenuAppears(box(at(0, 0, SCREEN_W, SCREEN_H), pkg = HisensePanel.PKG))
        frames(16)
        assertTrue("the glass waits for it", skin.showing)
        frames(StockMenuSkin.EXPECT_MS + 300)
        assertFalse("glass with nothing to show comes down", skin.showing)
        assertFalse(screen.closely)
        // It's still there, and something else stirs: it isn't followed again while it lasts.
        skin.onEvent(windows, "")
        frames(60)
        assertFalse(skin.showing)
        assertFalse(screen.closely)
        // Gone, and put on screen again another time, it's followed afresh.
        screen.spot = null
        skin.onEvent(windows, "")
        frames(60)
        quickMenuAppears()
        frames(60)
        assertTrue(skin.showing)
    }

    @Test
    fun theTvsSettingsWindowGetsItsPageOfGlassBeforeItHasTheFocus() {
        screen.front = context.packageName
        screen.tree = TvSettingsViews.network()
        screen.spot = StockMenuSkin.Spot(tv, 9, at(0, 0, SCREEN_W, SCREEN_H), false, setOf(1, 9))
        skin.onEvent(windows, "")
        frames(16)
        assertTrue(skin.showing)
        assertEquals(SkinMenu.Layout.PAGE, skin.shown?.layout)
        frames(60)
        assertEquals("Network & Internet", skin.shown?.title)
    }

    @Test
    fun windowsComingAndGoingWithNoneOfTheirsAreNothing() {
        screen.front = "com.netflix.ninja"
        repeat(5) { skin.onEvent(windows, "") }
        frames(60)
        assertFalse(skin.showing)
        assertFalse(screen.closely)
        assertEquals("nothing is read", 0, screen.looks)
    }

    @Test
    fun aMenuThatComesUpJustAfterTheServiceIsConnectedIsFound() {
        // The system hasn't the screen to hand the moment the service is connected: it's looked at again.
        screen.front = null
        skin.wake()
        frames(100)
        assertFalse(skin.showing)
        screen.front = tv
        screen.tree = TvSettingsViews.network()
        frames(StockMenuSkin.WAKE_MS + 100)
        assertTrue(skin.showing)
        assertEquals("Network & Internet", skin.shown?.title)
    }

    // ---- The quick menu, drawn at once as it was last time ----

    private val nothingYet = box(at(0, 0, SCREEN_W, SCREEN_H), pkg = HisensePanel.PKG)

    /** Their quick menu is opened, followed with the focus moved along it, and closed again. */
    private fun quickMenuWasUp(with: StockMenuSkin = skin) {
        screen.front = HisensePanel.PKG
        screen.tree = quick
        with.onEvent(window, HisensePanel.PKG)
        frames(60)
        screen.tree = HisensePanel.quickMenu("Sound Mode", *five)
        with.onEvent(content, HisensePanel.PKG)
        frames(60)
        screen.front = "com.netflix.ninja"
        with.onEvent(window, "com.netflix.ninja")
        assertFalse(with.showing)
    }

    /** Their window takes the focus again, with nothing of it to be read yet. */
    private fun quickMenuOpens(with: StockMenuSkin = skin) {
        screen.front = HisensePanel.PKG
        screen.tree = nothingYet
        with.onEvent(window, HisensePanel.PKG)
    }

    @Test
    fun theLastQuickMenuIsDrawnTheMomentItsWindowIsHeardOf() {
        quickMenuWasUp()
        quickMenuOpens()
        assertTrue("with no frame and no reading between", skin.showing)
        assertEquals(SkinMenu.Layout.STRIP, skin.shown?.layout)
        assertEquals(five.map { it.first }, skin.shown!!.rows.map { it.name })
        assertEquals("the focus where it was as the menu opened, not where it was left", "Settings", skin.shown?.focused?.name)
        assertEquals("Theater", skin.shown!!.rows[2].value.ifEmpty { skin.shown!!.rows[2].second })
        // Nothing read yet: it waits, and with nothing ever read it comes down.
        frames(500)
        assertTrue(skin.showing)
        frames(StockMenuSkin.EXPECT_MS)
        assertFalse(skin.showing)
    }

    @Test
    fun theFirstReadingPutsTheRememberedStripRight() {
        quickMenuWasUp()
        quickMenuOpens()
        val drawing = skin.drawing
        changed(HisensePanel.quickMenu("Quick Tools", "Settings" to "", "Quick Tools" to "", "Sound Mode" to "Standard", "Sleep Timer" to "30 min", "Help" to ""))
        assertSame("in the same drawing", drawing, skin.drawing)
        assertEquals("Quick Tools", skin.shown?.focused?.name)
        assertEquals("Standard", skin.shown!!.rows[2].second)
        assertEquals("30 min", skin.shown!!.rows[3].second)
    }

    @Test
    fun aReadingThatIsntAStripTakesTheRememberedStripsPlace() {
        quickMenuWasUp()
        quickMenuOpens()
        assertEquals(SkinMenu.Layout.STRIP, skin.shown?.layout)
        changed(HisensePanel.picture())
        assertEquals(SkinMenu.Layout.PANEL, skin.shown?.layout)
        assertEquals("Picture", skin.shown?.title)
    }

    @Test
    fun theRememberedStripIsntDrawnForAMenuMangoOpens() {
        quickMenuWasUp()
        screen.front = context.packageName
        skin.expect(SkinMenu.Layout.PANEL)
        quickMenuOpens()
        frames(60)
        assertEquals("Mango's own glass for what it opened", SkinMenu.Layout.PANEL, skin.shown?.layout)
        assertTrue(skin.shown!!.items.isEmpty())
    }

    @Test
    fun aRememberedStripOlderThanADayIsntDrawn() {
        var now = 1_000_000_000_000L
        skin.today = { now }
        quickMenuWasUp()
        now += StockMenuSkin.STRIP_KEPT_MS + 60_000L
        quickMenuOpens()
        assertFalse("their menu is read first", skin.showing)
        changed(quick)
        assertTrue(skin.showing)
    }

    @Test
    fun theRememberedStripOutlastsMango() {
        quickMenuWasUp()
        skin.stop()
        // Mango's process is started again: the service, and its skin, are new.
        val again = StockMenuSkin(context, screen).also { it.reader = Executor { run -> run.run() } }
        try {
            quickMenuOpens(again)
            assertTrue(again.showing)
            assertEquals(five.map { it.first }, again.shown!!.rows.map { it.name })
            assertEquals(SkinMenu.Layout.STRIP, again.shown?.layout)
        } finally {
            again.stop()
        }
    }

    @Test
    fun noStripIsEverRememberedForTheTvsSettings() {
        theirs()
        screen.front = "com.netflix.ninja"
        skin.onEvent(window, "com.netflix.ninja")
        screen.front = tv
        screen.tree = box(at(0, 0, SCREEN_W, SCREEN_H), pkg = tv)
        skin.onEvent(window, tv)
        assertFalse("its pages are read, each time", skin.showing)
    }

    // ---- Their notice that a menu's coming ----

    private val away = "com.netflix.ninja"

    /** Their notice comes, with another app in front and nothing of theirs on screen yet. */
    private fun theirNotice() {
        screen.front = away
        screen.tree = null
        skin.onNotice(HisensePanel.PKG)
    }

    @Test
    fun theirNoticePutsTheLastStripUpBeforeTheirWindowIsSeen() {
        quickMenuWasUp()
        theirNotice()
        assertTrue("at once", skin.showing)
        assertEquals(SkinMenu.Layout.STRIP, skin.shown?.layout)
        assertEquals(five.map { it.first }, skin.shown!!.rows.map { it.name })
        assertTrue("nothing of theirs on screen to cover yet", skin.shown!!.bounds.empty)
        assertTrue(screen.closely)
        frames(300)
        assertTrue("their window is waited for", skin.showing)
        // It comes, a third of a second later.
        screen.front = HisensePanel.PKG
        screen.tree = quick
        skin.onEvent(window, HisensePanel.PKG)
        frames(60)
        assertTrue(skin.showing)
        assertEquals(HisensePanel.STRIP, skin.shown?.bounds)
        frames(StockMenuSkin.EXPECT_MS + 500)
        assertTrue("and it's followed for as long as it's there", skin.showing)
    }

    @Test
    fun withNoWindowOfTheirsAfterTheirNoticeItComesDown() {
        quickMenuWasUp()
        theirNotice()
        assertTrue(skin.showing)
        frames(StockMenuSkin.EXPECT_MS - 300)
        assertTrue(skin.showing)
        frames(600)
        assertFalse(skin.showing)
        assertFalse(screen.closely)
    }

    @Test
    fun aNoticeWhileMangoIsOpeningAMenuItselfIsNothing() {
        quickMenuWasUp()
        screen.front = context.packageName
        skin.expect(SkinMenu.Layout.PANEL)
        skin.onNotice(HisensePanel.PKG)
        assertEquals("Mango's own glass for what it opened", SkinMenu.Layout.PANEL, skin.shown?.layout)
        assertTrue(skin.shown!!.items.isEmpty())
    }

    @Test
    fun aNoticeWhileAMenuIsFollowedIsNothing() {
        theirs()
        val drawn = skin.shown
        skin.onNotice(HisensePanel.PKG)
        assertSame(drawn, skin.shown)
    }

    @Test
    fun aNoticeWithNoStripRememberedWaitsForTheirWindowAndDrawsIt() {
        theirNotice()
        assertFalse(skin.showing)
        assertTrue(screen.closely)
        screen.front = HisensePanel.PKG
        screen.tree = quick
        skin.onEvent(window, HisensePanel.PKG)
        frames(60)
        assertTrue(skin.showing)
        assertEquals(SkinMenu.Layout.STRIP, skin.shown?.layout)
    }

    @Test
    fun overAnotherAppThePictureTakenOnTheNoticeIsWhatTheStripCoversAndIsOver() {
        quickMenuWasUp()
        screen.shot = android.graphics.Bitmap.createBitmap(SCREEN_W, SCREEN_H, android.graphics.Bitmap.Config.ARGB_8888)
        theirNotice()
        frames(60)
        assertTrue(skin.drawing!!.backdrop != null)
        assertTrue(skin.drawing!!.stripFrost != null)
    }

    @Test
    fun turnedOffTheirNoticeIsNothing() {
        quickMenuWasUp()
        Settings(context).rebuiltTvMenus = false
        theirNotice()
        assertFalse(skin.showing)
        assertFalse(screen.closely)
    }

    @Test
    fun hisensesNoticeThatAMenuIsComingIsKnownFromTheirOthers() {
        val running = android.app.Notification.FLAG_FOREGROUND_SERVICE
        assertTrue(StockMenuSkin.heralds("com.vt.customsettings", "pageservice", 0))
        assertTrue(StockMenuSkin.heralds("com.vt.customsettings", "anything", running))
        assertFalse("one of theirs that says something else", StockMenuSkin.heralds("com.vt.customsettings", "news", 0))
        assertFalse("live TV", StockMenuSkin.heralds("com.vt.tv.tvcenter", "pageservice", running))
        assertFalse(StockMenuSkin.heralds("com.netflix.ninja", "pageservice", running))
        assertFalse(StockMenuSkin.heralds(null, "pageservice", running))
    }

    // ---- A menu Mango opens itself ----

    @Test
    fun theGlassIsUpBeforeAMenuMangoOpens() {
        screen.front = context.packageName
        skin.expect(SkinMenu.Layout.PAGE)
        assertTrue("at once", skin.showing)
        assertEquals(SkinMenu.Layout.PAGE, skin.shown?.layout)
        assertTrue("with nothing on it yet", skin.shown!!.items.isEmpty())
        // Mango's own windows come and go as the menu opens: the glass stays.
        skin.onEvent(window, context.packageName)
        frames(200)
        assertTrue(skin.showing)
        theirs()
        assertEquals("Network & Internet", skin.shown?.title)
    }

    @Test
    fun theGlassGivesUpIfNoMenuComes() {
        screen.front = context.packageName
        skin.expect(SkinMenu.Layout.PANEL)
        assertTrue(skin.showing)
        frames(StockMenuSkin.EXPECT_MS - 300)
        assertTrue(skin.showing)
        frames(600)
        assertFalse(skin.showing)
        assertFalse(screen.closely)
    }

    @Test
    fun theGlassComesDownAtOnceIfAnotherAppOpensInstead() {
        screen.front = context.packageName
        skin.expect(SkinMenu.Layout.PAGE)
        screen.front = "com.google.android.gms"
        skin.onEvent(window, "com.google.android.gms")
        assertFalse(skin.showing)
    }

    @Test
    fun theGlassComesDownIfTheMenuCouldntBeOpened() {
        screen.front = context.packageName
        skin.expect(SkinMenu.Layout.PAGE)
        skin.forget()
        assertFalse(skin.showing)
        assertFalse(screen.closely)
    }

    @Test
    fun theirWindowWithNothingToReadYetKeepsTheGlassWhileItsWaitedFor() {
        // Hisense's panels open through a screen of theirs with nothing on it.
        screen.front = context.packageName
        skin.expect(SkinMenu.Layout.PANEL)
        theirs(box(at(0, 0, SCREEN_W, SCREEN_H), pkg = HisensePanel.PKG), HisensePanel.PKG)
        assertTrue(skin.showing)
        changed(HisensePanel.picture())
        assertEquals("Picture", skin.shown?.title)
    }

    @Test
    fun noGlassIsPutUpWhenItsTurnedOff() {
        Settings(context).rebuiltTvMenus = false
        skin.expect(SkinMenu.Layout.PAGE)
        assertFalse(skin.showing)
    }

    // ---- Whose menus ----

    @Test
    fun theTvsSettingsAndHisensesMenusAreTheOnesDrawnOver() {
        assertTrue(StockMenuSkin.skinned("com.android.tv.settings"))
        assertTrue(StockMenuSkin.skinned("com.vt.customsettings"))
        assertTrue(StockMenuSkin.skinned("com.vt.tv.input"))
        assertFalse("live TV is the picture itself", StockMenuSkin.skinned("com.vt.tv.tvcenter"))
        assertFalse(StockMenuSkin.skinned("com.mangoscreencast.tv"))
        assertFalse(StockMenuSkin.skinned("com.netflix.ninja"))
        assertFalse(StockMenuSkin.skinned("com.google.android.apps.tv.dreamx"))
        assertFalse(StockMenuSkin.skinned(null))
    }

    @Test
    fun mangoKnowsHowAMenuItOpensWillBeLaidOut() {
        fun opened(action: String, pkg: String) = StockMenuSkin.layoutFor(Intent(action).setPackage(pkg))
        assertEquals(SkinMenu.Layout.PAGE, opened(SystemSettings.ACTION_WIFI_SETTINGS, "com.android.tv.settings"))
        assertEquals(SkinMenu.Layout.PANEL, opened(SystemSettings.ACTION_DISPLAY_SETTINGS, "com.vt.customsettings"))
        assertEquals(SkinMenu.Layout.PANEL, opened("com.android.tv.action.VIEW_INPUTS", "com.vt.tv.input"))
        assertEquals("Help is a panel of the TV's settings", SkinMenu.Layout.PANEL, opened("com.android.settings.action.HELP_SETTINGS", "com.android.tv.settings"))
        assertNull("the screensaver is no menu", opened("com.google.android.pano.action.SLEEP", "com.android.tv.settings"))
        assertNull(opened("com.google.android.libraries.tv.smarthome.intent.action.OPEN_SMART_HOME", "com.google.android.apps.tv.dreamx"))
        val byName = Intent("android.settings.SLICE_SETTINGS").setComponent(ComponentName("com.android.tv.settings", "com.android.tv.settings.slice.SliceActivity"))
        assertEquals(SkinMenu.Layout.PAGE, StockMenuSkin.layoutFor(byName))
        assertNull("Mango's own Settings", StockMenuSkin.layoutFor(Intent(SystemSettings.ACTION_SETTINGS).setClassName("com.mangoscreencast.tv", "x")))
    }

    @Test
    fun withoutTheGearsServiceMangoOpensTheirMenusAsBefore() {
        // Nothing is running that could read the screen: expecting a menu is nothing at all.
        StockMenuSkin.expect(context, Intent(SystemSettings.ACTION_WIFI_SETTINGS).setPackage("com.android.tv.settings"))
        StockMenuSkin.forget()
        StockMenuSkin.turnedOff()
        assertFalse(skin.showing)
    }
}
