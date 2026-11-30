package com.mangoscreencast.tv.ui.skin

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.GlassInk
import com.mangoscreencast.tv.ui.frames
import com.mangoscreencast.tv.ui.home.HomeScreenSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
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
import kotlin.math.roundToInt

/**
 * Mango's drawing of one of the TV's own menus (SkinView). A menu that fills the screen is laid out as
 * Settings' own pages are, to the px (checked against a dump of Mango's Settings page on the TV: its
 * name 58 px down, its rows 760 px wide from 1060, the first 154 px down, its glyph's platter 436 by 420
 * at 307, 262); a panel is the gear panel's glass, over all of theirs; a bar is a bar where theirs is.
 * The focus passes from row to row on tvOS's timing, and a new menu comes in over the one before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class SkinViewTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val view by lazy { SkinView(context) }

    @Before
    fun framesWithTheClock() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    @After
    fun lightGlass() {
        HomeScreenSettings(context).dark = false
    }

    /** Lays the drawing out on the TV's screen, as its window does. */
    private fun lay() {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(SCREEN_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(SCREEN_H, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, SCREEN_W, SCREEN_H)
    }

    private fun show(menu: SkinMenu) {
        view.show(menu)
        lay()
    }

    /** Where `target` is on the screen. */
    private fun place(target: View): Rect {
        var x = 0
        var y = 0
        var at = target
        while (at !== view) {
            x += at.left
            y += at.top
            at = at.parent as View
        }
        return Rect(x, y, x + target.width, y + target.height)
    }

    private fun read(tree: SkinNode) = SkinExtract.menu(tree, SCREEN_W, SCREEN_H)!!

    private fun network(focus: String = "Wi-Fi", wifi: Boolean = true) = read(TvSettingsViews.network(focus, wifi))

    private val scene get() = view.scene!!
    private val rows get() = scene.list!!.rows

    // ---- A page ----

    @Test
    fun aMenuThatFillsTheScreenIsLaidOutAsSettingsIs() {
        show(network())
        assertEquals(SkinMenu.Layout.PAGE, scene.layout)
        assertEquals(1920, context.resources.displayMetrics.widthPixels)
        assertEquals("Network & Internet", scene.heading!!.text.toString())
        val heading = place(scene.heading!!)
        assertEquals("its name 29 dp down", 58, heading.top)
        assertEquals("centred", 960f, heading.exactCenterX(), 1f)
        assertEquals("the list", Rect(1012, 132, 1868, 1080), place(scene.list!!))
        assertEquals("the first row: 380 dp wide, 50 dp in from the right, 77 dp down", Rect(1060, 154, 1820, 220), place(rows[0]))
        assertEquals("the glyph's platter: 218 by 210 dp", Rect(307, 262, 743, 682), place(scene.art!!))
        val about = place(scene.about!!)
        assertEquals(150, about.left)
        assertEquals("17 dp under the platter", 716, about.top)
        assertEquals(750, about.width())
        assertEquals("the page is all glass", Rect(0, 0, SCREEN_W, SCREEN_H), place(scene.glassView))
    }

    @Test
    fun itsRowsAreCapsules6dpApartUnderTheirHeaders() {
        show(network())
        assertEquals(listOf("Wi-Fi", "MangoNet", "Quick connect", "Add new network", "Scanning always available"), rows.map { it.shownName.toString() })
        assertEquals(listOf("Available networks", "Other options"), scene.list!!.headers.map { it.toString() })
        // Wi-Fi, then a header's 39.5 dp, then the network under it.
        assertEquals(Rect(1060, 311, 1820, 377), place(rows[1]))
        assertEquals("the next row is 6 dp under the one before", 12, place(rows[3]).top - place(rows[2]).bottom)
        assertTrue(rows.all { it.height == 66 })
    }

    @Test
    fun theRowWithTheFocusIsLitAtOnceAsTheMenuFirstShows() {
        show(network())
        assertTrue(rows[0].focusedRow)
        assertEquals(1f, rows[0].lit)
        assertTrue(rows.drop(1).all { it.lit == 0f && !it.focusedRow })
        assertEquals("the first menu is there at once: it's what hides theirs", 1, view.sceneCount)
        assertEquals(1f, scene.root.alpha)
    }

    @Test
    fun theFocusPassesFromRowToRowOnTvOSsTiming() {
        show(network())
        val first = scene
        show(network(focus = "MangoNet"))
        assertSame("the same menu, changed", first, scene)
        assertEquals(1, view.sceneCount)
        frames(100)
        assertTrue("going from the row it left: ${rows[0].lit}", rows[0].lit > 0f && rows[0].lit < 1f)
        assertTrue("coming to the row it went to: ${rows[1].lit}", rows[1].lit > 0f && rows[1].lit < 1f)
        frames(300)
        assertEquals(0f, rows[0].lit)
        assertEquals(1f, rows[1].lit)
        assertTrue(rows[1].focusedRow && !rows[0].focusedRow)
    }

    @Test
    fun aSwitchSaysOnOrOffWhereAValueGoes() {
        show(network(wifi = true))
        assertEquals("On", rows[0].shownValue.toString())
        assertEquals("a switch opens nothing", 0, rows[0].endGlyph)
        show(network(wifi = false))
        assertEquals("Off", rows[0].shownValue.toString())
    }

    @Test
    fun aSecondLineThatFitsGoesBesideTheNameAndTheRowStaysACapsule() {
        show(network())
        assertEquals("Connected", rows[1].shownValue.toString())
        assertEquals("", rows[1].shownSecond.toString())
        assertFalse(rows[1].twoLine)
        assertEquals(66, rows[1].height)
    }

    @Test
    fun aLongSecondLineStaysUnderTheNameOnATallerRow() {
        val p = TvSettingsViews.MAIN
        val long = "Channels, external inputs, and what each of the TV's inputs is called"
        show(
            read(
                TvSettingsViews.screen(
                    TvSettingsViews.pane(
                        p, TvSettingsViews.PREVIEW, "Settings",
                        TvSettingsViews.row(p, 270, "Channels & Inputs", long, focused = true),
                        TvSettingsViews.row(p, 398, "Display & Sound"),
                    ),
                ),
            ),
        )
        assertTrue(rows[0].twoLine)
        assertEquals(long, rows[0].shownSecond.toString())
        assertEquals("", rows[0].shownValue.toString())
        assertEquals(SkinMenu.Layout.PAGE, scene.layout)
        assertEquals("50 dp tall", 100, rows[0].height)
        assertEquals("the next row is still 6 dp under it", 12, place(rows[1]).top - place(rows[0]).bottom)
    }

    @Test
    fun aRowThatOpensSomethingEndsInNoArrowAndTheChosenOneInACheck() {
        show(network())
        assertEquals("no arrow, as Apple TV's Settings", 0, rows[2].endGlyph)
        assertEquals(0, rows[1].endGlyph)
        val p = TvSettingsViews.MAIN
        show(
            read(
                TvSettingsViews.screen(
                    TvSettingsViews.pane(
                        p, TvSettingsViews.PREVIEW, "Screen saver",
                        TvSettingsViews.row(p, 270, "Ambient mode", widget = TvSettingsViews.radio(p, 270, true)),
                        TvSettingsViews.row(p, 398, "Turn screen off", widget = TvSettingsViews.radio(p, 398, false), focused = true),
                    ),
                ),
            ),
        )
        frames(SkinView.TURN_MS + 60)
        assertEquals(R.drawable.ic_lucide_check, rows[0].endGlyph)
        assertEquals("the one that isn't chosen ends in nothing", 0, rows[1].endGlyph)
    }

    @Test
    fun aNewMenuComesInOverTheOneBeforeWhichStaysUntilItsIn() {
        show(network())
        val before = scene
        show(read(TvSettingsViews.home()))
        assertNotSame(before, scene)
        assertEquals("both are on screen", 2, view.sceneCount)
        assertEquals("the one before is still whole under it", 1f, before.root.alpha)
        assertEquals(0f, scene.root.alpha)
        frames(SkinView.TURN_MS / 2)
        assertTrue(scene.root.alpha > 0f && scene.root.alpha < 1f)
        frames(SkinView.TURN_MS)
        assertEquals(1, view.sceneCount)
        assertEquals(1f, scene.root.alpha)
        assertEquals("Settings", scene.heading!!.text.toString())
        assertEquals("Channels\nExternal inputs\nParental Control", scene.about!!.text.toString())
    }

    @Test
    fun aRowTurnedOffInTheirMenuIsStillThere() {
        val p = TvSettingsViews.MAIN
        show(
            read(
                TvSettingsViews.screen(
                    TvSettingsViews.pane(
                        p, TvSettingsViews.PREVIEW, "Captions",
                        TvSettingsViews.row(p, 270, "Display", widget = TvSettingsViews.checkBox(p, 270, false), focused = true),
                        TvSettingsViews.row(p, 398, "Text size", "Normal", enabled = false),
                    ),
                ),
            ),
        )
        assertEquals(listOf("Display", "Text size"), rows.map { it.shownName.toString() })
        assertEquals("Normal", rows[1].shownValue.toString())
        assertEquals("a check box that's off ends in nothing", 0, rows[0].endGlyph)
    }

    @Test
    fun theSameMenuAgainTouchesNothing() {
        // Their menu is read again whenever anything of it stirs, and twice a second besides.
        show(network())
        show(network(focus = "MangoNet"))
        frames(80)
        val first = scene
        val views = rows.toList()
        val going = rows[0].lit
        val coming = rows[1].lit
        assertTrue("the focus is on its way: $going, $coming", going > 0f && going < 1f && coming > 0f && coming < 1f)
        view.show(network(focus = "MangoNet"))
        assertSame(first, scene)
        assertEquals(1, view.sceneCount)
        assertEquals("the same row views", views, rows)
        assertEquals("the focus isn't started again", going, rows[0].lit)
        assertEquals(coming, rows[1].lit)
        frames(400)
        assertEquals(0f, rows[0].lit)
        assertEquals(1f, rows[1].lit)
    }

    @Test
    fun onlyTheRowsThatChangedAreDrawnAgain() {
        fun apps(focus: Int, third: String = "") = SkinMenu(
            "Apps",
            (1..5).map { SkinItem.Row("App $it", value = if (it == 3) third else "", opens = true, focused = it == focus) },
            "", SkinMenu.Layout.PAGE, SkinBounds.NONE,
        )
        show(apps(1))
        show(apps(2))
        frames(400)
        // The third row's value changes while the focus stays: no row's focus moves, and nothing else is touched.
        show(apps(2, third = "Updating"))
        assertEquals("Updating", rows[2].shownValue.toString())
        assertEquals(listOf(0f, 1f, 0f, 0f, 0f), rows.map { it.lit })
        assertTrue(rows.all { it.alpha == 1f && it.translationY == 0f })
    }

    @Test
    fun aRowStillFadingInIsntSentBackToTheStartByTheNextReading() {
        fun apps(count: Int) = SkinMenu(
            "Apps", (1..count).map { SkinItem.Row("App $it", opens = true, focused = it == 1) }, "", SkinMenu.Layout.PAGE, SkinBounds.NONE,
        )
        show(apps(3))
        show(apps(4))
        assertEquals("a new row comes in from nothing", 0f, rows[3].alpha)
        frames(100)
        val partly = rows[3].alpha
        assertTrue("on its way in: $partly", partly > 0f && partly < 1f)
        // Another row is read before the first has finished coming in.
        show(apps(5))
        assertTrue("it goes on from where it was: ${rows[3].alpha}", rows[3].alpha >= partly)
        frames(400)
        assertTrue(rows.all { it.alpha == 1f })
        assertEquals(5, rows.size)
    }

    @Test
    fun everyRowOfAListHasItsSecondLineTheSameWay() {
        // One row's second line is too long to go beside its name, so every row's goes under.
        val long = "Debug mode when USB is connected, and for as long as it stays connected"
        show(
            SkinMenu(
                "Developer options",
                listOf(
                    SkinItem.Row("Stay awake", second = "Screen will never sleep", kind = SkinItem.Kind.SWITCH, focused = true),
                    SkinItem.Row("Picture color mode", second = "Use sRGB", opens = true),
                    SkinItem.Row("USB debugging", second = long, opens = true),
                    SkinItem.Row("Revoke authorizations", opens = true),
                ),
                "", SkinMenu.Layout.PAGE, SkinBounds.NONE,
            ),
        )
        assertEquals(listOf(true, true, true, false), rows.map { it.twoLine })
        assertEquals("Use sRGB", rows[1].shownSecond.toString())
        assertEquals("", rows[1].shownValue.toString())
        assertEquals(listOf(100, 100, 100, 66), rows.map { it.height })
    }

    @Test
    fun theListScrollsToKeepTheRowWithTheFocusInView() {
        fun apps(focus: Int) = SkinMenu(
            "Apps", (1..14).map { SkinItem.Row("App $it", opens = true, focused = it == focus) }, "", SkinMenu.Layout.PAGE, SkinBounds.NONE,
        )
        show(apps(1))
        val list = scene.list!!
        assertEquals(0f, list.scrolled)
        show(apps(14))
        frames(400)
        lay()
        assertTrue("scrolled on: ${list.scrolled}", list.scrolled > 0f)
        val last = rows[13]
        assertEquals(1f, last.lit)
        assertTrue("all of it is on screen", place(last).bottom + last.translationY <= SCREEN_H)
        assertTrue(place(last).top + last.translationY >= place(list).top)
        show(apps(1))
        frames(400)
        lay()
        assertEquals("and back to the top", 0f, list.scrolled)
    }

    // ---- A panel ----

    @Test
    fun beforeTheirPanelIsKnownTheGlassIsInTheGearPanelsPlace() {
        view.expect(SkinMenu.Layout.PANEL)
        lay()
        assertEquals(SkinMenu.Layout.PANEL, scene.layout)
        assertEquals("272 dp wide, 24 dp from the right, 16 dp from top and bottom", Rect(1328, 32, 1872, 1048), place(scene.glassView))
        assertTrue(rows.isEmpty())
    }

    @Test
    fun aPanelsGlassCoversAllOfTheirsAndRunsOffTheEdgesTheirsReaches() {
        show(read(HisensePanel.picture()))
        val glass = place(scene.glassView)
        assertEquals("theirs is 272 dp down the right edge: Mango's starts where the gear's panel does", 1328, glass.left)
        assertTrue("off the screen's top, right and bottom, as theirs reaches them: $glass", glass.top < 0 && glass.right > SCREEN_W && glass.bottom > SCREEN_H)
        assertEquals("Picture", scene.heading!!.text.toString())
        assertEquals(listOf("Picture Mode", "Brightness", "Apply Picture Settings"), rows.map { it.shownName.toString() })
        val row = place(rows[0])
        assertEquals("its rows are 12 dp in from its sides", 1352, row.left)
        assertEquals(SCREEN_W - 24, row.right)
        assertTrue("under its name: $row", row.top > place(scene.heading!!).bottom)
        assertEquals("a panel's rows are 36 dp capsules", 72, rows[1].height)
    }

    @Test
    fun aPanelsRowsShowTheirValuesAndASlidersTrack() {
        show(read(HisensePanel.picture()))
        assertTrue("what it's set to is on it", (rows[0].shownValue.toString() + rows[0].shownSecond).contains("Energy Saving"))
        assertEquals("Left and Right change it", R.drawable.ic_lucide_arrow_left_right, rows[0].endGlyph)
        assertTrue(rows[1].showsTrack)
        assertEquals(0.5f, rows[1].trackFraction, 0.001f)
        assertEquals("50", rows[1].shownValue.toString())
        assertEquals(1f, rows[1].lit)
        assertFalse(rows[0].showsTrack)
        assertEquals(0, rows[2].endGlyph)
    }

    @Test
    fun whatTheirPanelSaysInABoxOfItsOwnIsInABoxOfGlassThere() {
        show(read(HisensePanel.picture()))
        val card = scene.card!!
        assertEquals(View.VISIBLE, card.visibility)
        assertEquals("their box, 6 dp bigger on every side", Rect(928, 288, 1362, 532), place(card))
        assertEquals("Adjust the overall brightness of the picture.", scene.about!!.text.toString())
        assertTrue("the words are in the box", generateSequence(scene.about!!.parent) { it.parent }.any { it === card })
    }

    @Test
    fun whatAPanelSaysWithNoBoxOfItsOwnIsAtThePanelsFoot() {
        val menu = read(HisensePanel.picture()).copy(asideBounds = null)
        show(menu)
        assertEquals(View.GONE, scene.card!!.visibility)
        assertEquals("Adjust the overall brightness of the picture.", scene.about!!.text.toString())
        val foot = place(scene.about!!)
        assertTrue("under the rows: $foot", foot.top > place(rows.last()).bottom)
        assertTrue(foot.bottom <= SCREEN_H)
    }

    @Test
    fun aPanelFollowsItsMenuInPlace() {
        show(read(HisensePanel.picture()))
        val first = scene
        val moved = HisensePanel.screen(
            "How the picture is tuned for what's on.",
            HisensePanel.picker(136, "Picture Mode", "Standard", focused = true),
            HisensePanel.progress(256, "Brightness", 55),
            HisensePanel.row(376, "Apply Picture Settings", "All Sources"),
        )
        show(read(moved))
        frames(400)
        assertSame(first, scene)
        assertTrue((rows[0].shownValue.toString() + rows[0].shownSecond).contains("Standard"))
        assertEquals(1f, rows[0].lit)
        assertEquals(0f, rows[1].lit)
        assertEquals("the track follows the TV's slider", 0.55f, rows[1].trackFraction, 0.001f)
        assertEquals("How the picture is tuned for what's on.", scene.about!!.text.toString())
    }

    @Test
    fun aPanelsInkIsItsGlasssAndWhiteOnDarkGlass() {
        // Over something light, the glass is light and takes near black ink; the Dark theme's glass is smoked, and takes white.
        val light = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        view.behind = light
        show(read(HisensePanel.picture()))
        assertSame(GlassInk.BLACK, scene.ink)
        // The ink is taken again as the glass's frost comes: over the same light screen, Dark glass is written on in white.
        HomeScreenSettings(context).dark = true
        view.behind = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertSame(GlassInk.WHITE, scene.ink)
    }

    // ---- A strip: Home's dock ----

    private val eight = listOf("Settings", "Quick Tools", "DEVIALET Sound Mode", "Sleep Timer", "Audio Output", "Display & Picture", "Sound", "Help")

    /** A picture of what was behind their menu, as it's copied when it opens. */
    private val home by lazy { Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888) }

    /** Their quick menu's tiles, with a picture of what was behind it unless `pictured` is false. */
    private fun tiles(count: Int, focus: Int, hint: String = "Long press [OK] to adjust the order", pictured: Boolean = true, theirs: SkinBounds = at(0, 810, SCREEN_W, SCREEN_H)): SkinMenu {
        view.backdrop = if (pictured) home else null
        return SkinMenu(
            hint,
            (1..count).map {
                SkinItem.Row(eight.getOrElse(it - 1) { _ -> "Tile $it" }, second = if (it == 3) "Standard" else "", opens = true, focused = it == focus)
            },
            "", SkinMenu.Layout.STRIP, theirs,
        )
    }

    private val strip get() = scene.strip!!

    /** Where a view is drawn on the screen: its place, moved as it's moved. */
    private fun drawn(tile: View) = place(tile).also { it.offset(tile.translationX.roundToInt(), 0) }

    /** Every piece of text in the scene. */
    private fun texts(at: View): List<android.widget.TextView> = when (at) {
        is android.widget.TextView -> listOf(at)
        is android.view.ViewGroup -> (0 until at.childCount).flatMap { texts(at.getChildAt(it)) }
        else -> emptyList()
    }

    @Test
    fun aStripIsHomesDockToThePx() {
        show(tiles(8, 1))
        assertEquals(SkinMenu.Layout.STRIP, scene.layout)
        // AppGrid's dock at rest: 25 dp in from each side, 392 dp down, an icon and 20 dp round it tall.
        assertEquals(Rect(50, 784, 1870, 1014), place(scene.glassView))
        assertEquals("its tiles along the dock's row, inside its padding", Rect(90, 824, 1830, 974), place(strip))
    }

    @Test
    fun itsTilesAreSquaresAsTallAsTheDocksIconsSpreadAcrossIt() {
        show(tiles(8, 1))
        val places = strip.tiles.map(::drawn)
        assertTrue("75 dp squares: $places", places.all { it.width() == 150 && it.height() == 150 })
        assertEquals("from one end of the dock's row", 90, places.first().left)
        assertEquals("to the other", 1830, places.last().right)
        val gaps = places.zipWithNext { a, b -> b.left - a.right }
        assertTrue("spread evenly, 24 to 48 dp apart: $gaps", gaps.all { it in 76..78 })
        // Fewer tiles are as far apart as they may be, and centred.
        val few = SkinView(context)
        few.show(tiles(4, 1))
        few.measure(View.MeasureSpec.makeMeasureSpec(SCREEN_W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SCREEN_H, View.MeasureSpec.EXACTLY))
        few.layout(0, 0, SCREEN_W, SCREEN_H)
        val four = few.scene!!.strip!!.tiles.map { Rect(90 + it.left, 824 + it.top, 90 + it.right, 824 + it.bottom) }
        assertEquals(listOf(96, 96, 96), four.zipWithNext { a, b -> b.left - a.right })
        assertEquals("centred", SCREEN_W, four.first().left + four.last().right)
    }

    @Test
    fun eachTileIsColouredByItsGlyph() {
        show(tiles(8, 1))
        assertEquals(eight.map(SkinGlyphs::of), strip.tiles.map { it.shownGlyph })
        assertEquals(eight.map { SkinGlyphs.colours(SkinGlyphs.of(it)) }, strip.tiles.map { it.shownColours })
        assertEquals(0xFFFF4F72.toInt() to 0xFFE0244A.toInt(), strip.tiles[2].shownColours)
    }

    @Test
    fun onlyTheFocusedTileHasANameWhereHomeWritesTheFocusedApps() {
        show(tiles(8, 3))
        val texts = texts(scene.root)
        assertEquals("one piece of text in all of it", 1, texts.size)
        assertEquals("DEVIALET Sound Mode  Standard", texts[0].text.toString())
        val tile = drawn(strip.tiles[2])
        val name = place(texts[0])
        assertEquals("320 dp wide, room for the value", 640, name.width())
        assertEquals("centred under the tile", tile.centerX(), name.centerX())
        assertEquals("9 dp under the tile at its focused size", 824 + 75 + 2 * (46 + 9), name.top)
        assertEquals(1f, texts[0].alpha)
        // What it's set to is white at 72%, after the name.
        val spans = (texts[0].text as android.text.Spanned).getSpans(0, texts[0].text.length, android.text.style.ForegroundColorSpan::class.java)
        assertEquals(listOf(SkinView.VALUE), spans.map { it.foregroundColor })
    }

    @Test
    fun theNameFollowsTheFocusAndFadesInAsHomesDoes() {
        show(tiles(8, 1))
        assertEquals("Settings", scene.heading!!.text.toString())
        show(tiles(8, 2))
        assertEquals("Quick Tools", scene.heading!!.text.toString())
        assertEquals("gone at once, to come again", 0f, scene.heading!!.alpha)
        frames(400)
        assertEquals(1f, scene.heading!!.alpha)
        assertEquals(drawn(strip.tiles[1]).centerX(), place(scene.heading!!).centerX())
    }

    @Test
    fun everythingOnItIsWhiteWhateverItsOver() {
        // The glass over a white wallpaper is light; the dock's icons and names are white all the same.
        view.wallpaper = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        show(tiles(8, 1))
        assertSame(GlassInk.WHITE, scene.ink)
        assertEquals(Color.WHITE, scene.heading!!.currentTextColor)
    }

    @Test
    fun theFocusedTileGrowsAndLiftsAsADockIconDoesAndNothingElseMoves() {
        show(tiles(8, 1))
        frames(400)
        val grown = com.mangoscreencast.tv.ui.AppleTv.ICON_FOCUSED_H / com.mangoscreencast.tv.ui.AppleTv.ICON_H
        assertEquals(1f, strip.tiles[0].light)
        assertEquals(grown, strip.tiles[0].scaleX, 0.001f)
        assertTrue(strip.tiles.drop(1).all { it.light == 0f && it.scaleX == 1f })
        val first = scene
        val views = strip.tiles.toList()
        val places = views.map(::drawn)
        show(tiles(8, 2))
        assertSame(first, scene)
        assertEquals("the same tiles", views, strip.tiles)
        frames(100)
        assertTrue("going: ${strip.tiles[0].light}", strip.tiles[0].light > 0f && strip.tiles[0].light < 1f)
        assertTrue("coming: ${strip.tiles[1].light}", strip.tiles[1].light > 0f && strip.tiles[1].light < 1f)
        frames(400)
        assertEquals(0f, strip.tiles[0].light)
        assertEquals(1f, strip.tiles[1].light)
        assertEquals(1f, strip.tiles[0].scaleX, 0.001f)
        assertEquals(grown, strip.tiles[1].scaleX, 0.001f)
        assertEquals("nothing else moves", places, strip.tiles.map(::drawn))
    }

    @Test
    fun moreTilesThanFitScrollAlongInTheDockWhichStaysPut() {
        show(tiles(12, 1))
        assertEquals(Rect(50, 784, 1870, 1014), place(scene.glassView))
        assertEquals(0f, strip.scrolled)
        show(tiles(12, 12))
        frames(400)
        lay()
        assertTrue("scrolled along: ${strip.scrolled}", strip.scrolled > 0f)
        val last = drawn(strip.tiles[11])
        assertTrue("all of it, grown, is on the dock: $last", last.left - 17 >= 50 && last.right + 17 <= 1870)
        assertEquals("at the end of the dock's row", 1830, last.right)
        assertTrue("its name under it", kotlin.math.abs(last.centerX() - place(scene.heading!!).centerX()) <= 1)
        assertEquals(Rect(50, 784, 1870, 1014), place(scene.glassView))
        show(tiles(12, 1))
        frames(400)
        lay()
        assertEquals("and back to the start", 0f, strip.scrolled)
    }

    @Test
    fun withAPictureOfWhatWasBehindTheirStripIsCoveredWithItAndNothingElse() {
        show(tiles(8, 1))
        val under = scene.shade!!
        assertEquals(View.VISIBLE, under.visibility)
        assertEquals("exactly where theirs is", Rect(0, 810, SCREEN_W, SCREEN_H), place(under))
        assertTrue("what was behind it", under.background != null)
        assertEquals("and the dock where it is", Rect(50, 784, 1870, 1014), place(scene.glassView))
    }

    @Test
    fun withNoPictureTheGlassIsOneSheetOverAllOfTheirStrip() {
        show(tiles(8, 1, pictured = false))
        val sheet = place(scene.glassView)
        assertTrue("off the screen's sides and foot, as theirs reaches them: $sheet", sheet.left < 0 && sheet.right > SCREEN_W && sheet.bottom > SCREEN_H)
        assertEquals("from the dock's top, and 6 dp over", 784 - 12, sheet.top)
        assertEquals("nothing is drawn under it", null, scene.shade!!.background)
        assertEquals(Rect(0, 810, SCREEN_W, SCREEN_H), place(scene.shade!!))
        assertEquals("the tiles where the dock's icons are", Rect(90, 824, 1830, 974), place(strip))
        // The picture comes a moment later: then it's the dock.
        view.backdrop = home
        lay()
        assertEquals(Rect(50, 784, 1870, 1014), place(scene.glassView))
        assertTrue(scene.shade!!.background != null)
    }

    @Test
    fun beforeTheirStripIsKnownToBeThereNothingIsDrawnForIt() {
        view.expect(SkinMenu.Layout.STRIP)
        lay()
        assertEquals(View.GONE, scene.shade!!.visibility)
        assertEquals(Rect(50, 784, 1870, 1014), place(scene.glassView))
        assertEquals(0f, scene.heading!!.alpha)
    }

    @Test
    fun aStripWhoseHintChangesIsStillTheSameStrip() {
        show(tiles(8, 1))
        val first = scene
        show(tiles(8, 1, hint = "Press [OK] to finish"))
        assertSame(first, scene)
        assertEquals(1, view.sceneCount)
    }

    // ---- A bar ----

    @Test
    fun aBarIsABarOfGlassWhereTheirsIs() {
        val strip = at(460, 900, 1460, 1000)
        val menu = SkinMenu(
            "", listOf(SkinItem.Row("Brightness", value = "62", kind = SkinItem.Kind.SLIDER, fraction = 0.62f, focused = true)), "",
            SkinMenu.Layout.BAR, strip,
        )
        show(menu)
        assertEquals(SkinMenu.Layout.BAR, scene.layout)
        assertEquals("theirs, 6 dp bigger on every side", Rect(448, 888, 1472, 1012), place(scene.glassView))
        assertEquals("Brightness", scene.heading!!.text.toString())
        assertEquals("62", scene.about!!.text.toString())
        assertEquals(0.62f, scene.track!!.fraction, 0.001f)
        // The next value takes the last one's place, in the same bar.
        val first = scene
        show(menu.copy(items = listOf(SkinItem.Row("Brightness", value = "70", kind = SkinItem.Kind.SLIDER, fraction = 0.7f, focused = true))))
        frames(300)
        assertSame(first, scene)
        assertEquals("70", scene.about!!.text.toString())
        assertEquals(0.7f, scene.track!!.fraction, 0.001f)
    }

    // ---- Where the glass goes ----

    private val gear = SkinPlace.gear(SCREEN_W, SCREEN_H, 544, 48, 32)

    @Test
    fun theGearPanelsPlaceIs272dpWideAtTheRight() {
        assertEquals(at(1328, 32, 1872, 1048), gear)
    }

    @Test
    fun aPanelWhoseBoundsArentKnownGoesInTheGearPanelsPlace() {
        val place = SkinPlace.panel(SkinBounds.NONE, SCREEN_W, SCREEN_H, gear, 12, 4)
        assertEquals(gear, place.rect)
        assertFalse(place.left || place.top || place.right || place.bottom)
    }

    @Test
    fun aPanelAtTheRightCoversTheirsAndTheGearPanelsPlace() {
        // Theirs is smaller than the gear's panel: Mango's is still the gear panel's size.
        val small = SkinPlace.panel(at(1400, 100, 1860, 900), SCREEN_W, SCREEN_H, gear, 12, 4)
        assertEquals(at(1328, 32, 1872, 1048), small.rect)
        // An island at the foot of the screen is no panel down its side: it's covered where it is, no bigger.
        val island = SkinPlace.panel(at(1200, 880, SCREEN_W, SCREEN_H), SCREEN_W, SCREEN_H, gear, 12, 4)
        assertEquals(at(1188, 868, SCREEN_W, SCREEN_H), island.rect)
        // Theirs fills the right of the screen: Mango's covers all of it, and runs off the edges it reaches.
        val big = SkinPlace.panel(at(1084, 0, SCREEN_W, SCREEN_H), SCREEN_W, SCREEN_H, gear, 12, 4)
        assertEquals(at(1072, 0, SCREEN_W, SCREEN_H), big.rect)
        assertTrue(big.top && big.right && big.bottom)
        assertFalse(big.left)
    }

    @Test
    fun aBoxInTheMiddleOfTheScreenIsCoveredWhereItIs() {
        val place = SkinPlace.panel(at(560, 340, 1360, 740), SCREEN_W, SCREEN_H, gear, 12, 4)
        assertEquals(at(548, 328, 1372, 752), place.rect)
        assertFalse(place.left || place.top || place.right || place.bottom)
    }

    @Test
    fun aBarIsNeverTooSmallToRead() {
        assertEquals(at(448, 888, 1472, 1012), SkinPlace.bar(at(460, 900, 1460, 1000), SCREEN_W, SCREEN_H, 560, 88, 12))
        val small = SkinPlace.bar(at(900, 1000, 1000, 1020), SCREEN_W, SCREEN_H, 560, 88, 12)
        assertEquals(560, small.width)
        assertEquals(88, small.height)
        assertTrue("it holds theirs", small.holds(at(900, 1000, 1000, 1020)))
        assertTrue("on the screen", small.left >= 0 && small.right <= SCREEN_W && small.bottom <= SCREEN_H)
    }
}
