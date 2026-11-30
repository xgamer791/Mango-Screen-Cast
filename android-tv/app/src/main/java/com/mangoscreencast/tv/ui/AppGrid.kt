package com.mangoscreencast.tv.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.PointF
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.home.HomeGrid
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Apple TV's Home screen (tvOS 26's HeadBoardHome): app icons six across, the first row on the dock's
 * Liquid Glass near the bottom of the screen with the top shelf above it, the other rows below. Down into
 * the rows, the whole grid glides up until the dock is at the top, then on a row at a time to keep the
 * focused row on screen; up to the dock, it glides back. The focused icon's name shows under it. Sizes
 * are AppleTv's, in dp of the 960 x 540 dp page; the grid fills the page.
 *
 * Widgets (Weather, the Spurs) are items of the same grid at Apple's sizes, on the cells HomeGrid gives
 * them, the apps on the cells around them. The dock is apps alone (HomeGrid keeps widgets out of it, so it's
 * always an icon tall): above it a widget sits on the wallpaper, its top on its row's, the rows hung from the
 * time (HomeGrid.aboveDockTop); in the rows below, its top is its row's, and the rows never move. A widget takes the
 * focus as an icon does, with no name under it.
 *
 * An item can be lifted and moved, as on tvOS 26.5's Home (Edit Home Screen, or holding OK; read from its
 * Simulator with the REA skill): lifted, it jiggles as tvOS's does, the arrows move it while the items it
 * passes spring into their new places, and OK or Back sets it down there. An app moves through Home's
 * order (HomeOrder); a widget a cell at a time (HomeGrid.moved), the apps flowing round it.
 */
class AppGrid @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {
    private val dp = resources.displayMetrics.density

    /** The dock's glass, under the first row. */
    val dock = LiquidGlassLayout(context).apply {
        live = true
        scale = 0.5f
        blur1440 = DOCK_BLUR_1440
        saturation = DOCK_SATURATION
        brightness = DOCK_BRIGHTNESS
        tint = DOCK_TINT
        rim = true
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** The focused icon's name, under it. */
    internal val title = TextView(context).apply {
        typeface = ResourcesCompat.getFont(context, R.font.inter_display_medium)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, AppleTv.CALLOUT)
        setTextColor(0xFFFFFFFF.toInt())
        setShadowLayer(4 * dp, 0f, 1 * dp, 0x59000000)
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_HORIZONTAL
        alpha = 0f
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** A widget on the grid: its card, and where it is and its size (moved, somewhere new). */
    class Widget(val card: AppleTvCard, placed: HomeGrid.Placed) {
        var placed = placed
            internal set
    }

    private val apps = mutableListOf<AppleTvCard>()
    private val placedWidgets = mutableListOf<Widget>()

    /** Every item in reading order, and the cells each takes (HomeGrid). */
    private var reading: List<AppleTvCard> = emptyList()
    private val cells = HashMap<AppleTvCard, HomeGrid.Item>()

    /** The rows under the dock with a widget in them: the next row is further under one of these ([pitchAfter]). */
    private var widgetRows: Set<Int> = emptySet()

    /** The grid's app tiles in Home's order: the dock's first. */
    val tiles: List<AppleTvCard> get() = apps

    /** The grid's widgets, where they are. */
    val widgets: List<Widget> get() = placedWidgets

    /** Everything on the grid, apps and widgets, in reading order. */
    val items: List<AppleTvCard> get() = reading

    /** The item with the focus last, or null. */
    var focusedItem: AppleTvCard? = null
        private set

    /** The app tile with the focus last (its place among [tiles]), or -1 (none, or a widget). */
    val focused: Int get() = apps.indexOf(focusedItem)

    /** As the grid glides: 0 with the dock at the bottom of the screen, 1 with it at the top. */
    var onScrolled: ((Float) -> Unit)? = null

    private var glide: ValueAnimator? = null
    private var destination = 0

    /** The item lifted to be moved (Edit Home Screen), or null. */
    var liftedItem: AppleTvCard? = null
        private set

    /** The app tile lifted (its place among [tiles]), or -1 (none, or a widget). */
    val lifted: Int get() = apps.indexOf(liftedItem)

    /** A lifted item was set down: the apps are in their new order, the widgets on their new cells. */
    var onDropped: (() -> Unit)? = null

    /** The item jiggling, or settling as it's set down, and its jiggle now: px, px and degrees. */
    private var jiggled: AppleTvCard? = null
    private var jiggleX = 0f
    private var jiggleY = 0f
    private var jiggleR = 0f
    private var jiggleStart = 0L
    private var settleStart = -1L
    private var settleFrom = FloatArray(3)

    /** Items on their way to new places: each move adds its own slide, as tvOS adds its animations. */
    private class Slide(val tile: AppleTvCard, val dx: Float, val dy: Float, val start: Long, val curve: (Float) -> Float)
    private val slides = mutableListOf<Slide>()

    /** The dock's top on its way to a new height (a widget moved into or out of it): px from it, and since when. */
    private var dockFrom = 0f
    private var dockSince = -1L

    /** The OK or Back that set an item down: its release does nothing else. */
    private var swallowUp = 0

    /** Drives the jiggle, the settle and the slides, a frame at a time. */
    private val motion = TimeAnimator().apply { setTimeListener { _, _, _ -> frame() } }

    /** How far the dock has grown out at its left and right ends (0 to 1), for an end item with the focus. */
    private var growLeft = 0f
    private var growRight = 0f
    private var growing: ValueAnimator? = null

    /** The focus leaving the grid takes the name with it. */
    private val focusWatch = ViewTreeObserver.OnGlobalFocusChangeListener { _, now ->
        if (now == null || reading.none { it === now }) {
            title.animate().alpha(0f).setDuration(AppleTv.FOCUS_OUT_MS).start()
            dockEnds(null)
        }
    }

    init {
        clipChildren = false
        clipToPadding = false
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        addView(dock)
        addView(title)
    }

    /** The grid's app tiles (in Home's order) and its widgets, in place of any before. */
    fun setTiles(tiles: List<AppleTvCard>, widgets: List<Widget> = emptyList()) {
        liftedItem = null
        jiggled = null
        settleStart = -1L
        slides.clear()
        dockSince = -1L
        motion.cancel()
        reading.forEach { removeView(it) }
        apps.clear()
        apps += tiles
        placedWidgets.clear()
        placedWidgets += widgets
        place()
        // In reading order, which is the order the focus finds them in.
        for (item in reading) addView(item, indexOfChild(title))
        dock.visibility = if (reading.isEmpty()) GONE else VISIBLE
        if (focusedItem !in reading) focusedItem = null
        requestLayout()
    }

    /** Where everything goes now (HomeGrid): each item's cells, and the widgets where they ended up. */
    private fun place() {
        val widgets = placedWidgets.map { it.placed }
        val layout = HomeGrid.place(widgets, apps.indices.map { "$APP$it" })
        layout.widgets.forEachIndexed { i, placed -> placedWidgets[i].placed = placed }
        widgetRows = layout.widgets.flatMapTo(HashSet()) { it.row until it.row + it.rows }
        val byKey = placedWidgets.associateBy({ it.placed.key }, { it.card })
        cells.clear()
        reading = layout.items.map { item ->
            val card = if (item.key.startsWith(APP)) apps[item.key.substring(APP.length).toInt()] else byKey.getValue(item.key)
            cells[card] = item
            card
        }
    }

    private fun widgetOf(item: AppleTvCard?) = placedWidgets.firstOrNull { it.card === item }

    /** An item's size in dp: an icon's, or its widget's. */
    private fun widthOf(item: AppleTvCard) = widgetOf(item)?.placed?.size?.widthDp?.toFloat() ?: AppleTv.ICON_W
    private fun heightOf(item: AppleTvCard) = widgetOf(item)?.placed?.size?.heightDp?.toFloat() ?: AppleTv.ICON_H

    /** The dock's tallest item in dp: an icon, or a widget in the top row. */
    private fun dockTallest(): Float = max(AppleTv.ICON_H, reading.filter { cells[it]?.row == 0 }.maxOfOrNull(::heightOf) ?: 0f)

    /** The dock's top in dp: it grows up from where its bottom always is, 20 dp round its tallest item. */
    private fun dockTop(tallest: Float = dockTallest()) = AppleTv.DOCK_ROW_TOP - AppleTv.DOCK_PADDING - (tallest - AppleTv.ICON_H)

    /**
     * Where `item` goes, in px: in the dock centred in its height, in a row under it on the row's top, and above
     * it on the wallpaper with its bottom on its lowest row's, row -1's a gap over the dock (as tall as it is).
     */
    private fun spot(item: AppleTvCard, tallest: Float): PointF {
        val cell = cells.getValue(item)
        val x = AppleTv.SIDE + cell.column * (AppleTv.ICON_W + AppleTv.ICON_GAP)
        val y = when {
            cell.row == 0 -> dockTop(tallest) + AppleTv.DOCK_PADDING + (tallest - heightOf(item)) / 2f
            cell.row < 0 -> HomeGrid.aboveDockTop(cell.row)
            else -> rowTop(cell.row)
        }
        return PointF((x * dp).roundToInt().toFloat(), (y * dp).roundToInt().toFloat())
    }

    /**
     * A row under the dock's top in dp: the first just peeking at the foot of the screen (AppleTv.UNDER_DOCK_TOP),
     * each one after as far under the row before as that one's [pitchAfter].
     */
    private fun rowTop(row: Int): Float {
        var top = AppleTv.UNDER_DOCK_TOP
        for (above in 1 until row) top += pitchAfter(above)
        return top
    }

    /**
     * How far the row under row `row` starts under its top, in dp. Under a row of apps alone, as far as the first
     * row is under the dock's (AppleTv.UNDER_DOCK_PITCH), so the gaps between Home's rows of apps are all the same.
     * Under a row with a widget in it, the grid's whole pitch: a widget is taller than an icon, and a Large's
     * second row has to be where its lower half is.
     */
    private fun pitchAfter(row: Int) = if (row in widgetRows) AppleTv.ROW_PITCH else AppleTv.UNDER_DOCK_PITCH

    private fun spots(): Map<AppleTvCard, PointF> {
        val tallest = dockTallest()
        return reading.associateWith { spot(it, tallest) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalFocusChangeListener(focusWatch)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalFocusChangeListener(focusWatch)
        glide?.cancel()
        growing?.cancel()
        motion.cancel()
        super.onDetachedFromWindow()
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        val item = reading.firstOrNull { it === child }
        if (item != null) focusMoved(item)
    }

    private fun focusMoved(item: AppleTvCard) {
        focusedItem = item
        glideTo(scrollFor(item))
        if (quiet) return
        dockEnds(item)
        name(item)
    }

    /** Whether Home's dock is covered by one of the TV's menus drawn as it ([quiet]). */
    private var quiet = false

    /**
     * One of the TV's menus is drawn as Home's own dock over it (ui/skin/StockMenuSkin, Hisense's quick menu):
     * the focused app's name goes, and the dock's ends come in, at once, so the copy Mango takes of Home to put
     * round that dock has neither, and no name shows beside the menu's own. Given back (`on` false), the name
     * and the ends come again as the focus has them.
     */
    fun quiet(on: Boolean) {
        if (quiet == on) return
        quiet = on
        title.animate().cancel()
        if (on) {
            title.alpha = 0f
            growing?.cancel()
            growing = null
            growLeft = 0f
            growRight = 0f
            layoutDock()
            invalidate()
            return
        }
        val item = focusedItem?.takeIf { it.isFocused } ?: return
        dockEnds(item)
        name(item)
    }

    /**
     * Where the grid is scrolled to with an app tile in row `row` focused, in px: the dock at the top, then a
     * whole row further for as long as the focused icon, grown, and its name under it would run into the bottom
     * [BOTTOM_SAFE] of the screen. Rows under it can run off the bottom; the focused one never does.
     */
    fun scrollFor(row: Int): Int {
        title.measure(MeasureSpec.makeMeasureSpec((TITLE_WIDTH * dp).roundToInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        return scrollBelow(row, (AppleTv.ICON_H + AppleTv.ICON_FOCUSED_H) / 2 + TITLE_GAP + title.measuredHeight / dp)
    }

    /** Where the grid is scrolled to with `item` focused, in px: as [scrollFor] a row, a widget's whole height grown kept on screen. */
    fun scrollFor(item: AppleTvCard): Int {
        val cell = cells[item] ?: return 0
        val widget = widgetOf(item) ?: return scrollFor(cell.row)
        return scrollBelow(cell.row, widget.placed.size.heightDp * (1f + item.focusScaleY) / 2f)
    }

    /** The scroll that keeps `below` dp under row `row`'s top above the bottom [BOTTOM_SAFE], a whole row at a time. */
    private fun scrollBelow(row: Int, below: Float): Int {
        if (row <= 0) return 0
        val page = (if (height > 0) height else resources.displayMetrics.heightPixels) / dp
        val bottom = rowTop(row) + below + BOTTOM_SAFE
        // The rows under the dock go off the top one at a time, each by as much as the next one is under it.
        var scroll = gridScroll()
        var gone = 1
        while (bottom - scroll > page) scroll += pitchAfter(gone++)
        return (scroll * dp).roundToInt()
    }

    /**
     * How far down the grid goes to put the dock at the top of the screen, in dp: a dock grown for a widget less
     * by as much as it grew, so its top is where an icons-only dock's is and none of it runs off the screen.
     */
    private fun gridScroll() = GRID_SCROLL - (dockTallest() - AppleTv.ICON_H)

    /** The name of app tile `item`, faded in under it at its focused size; a widget shows none. */
    private fun name(item: AppleTvCard) {
        title.animate().cancel()
        title.alpha = 0f
        if (widgetOf(item) != null) return
        title.text = item.contentDescription
        placeTitle()
        title.animate().alpha(1f).setStartDelay(TITLE_DELAY_MS).setDuration(AppleTv.FOCUS_IN_MS).start()
    }

    private fun placeTitle() {
        val tile = focusedItem?.takeIf { it in apps } ?: return
        val w = (TITLE_WIDTH * dp).roundToInt()
        title.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val cx = (tile.left + tile.right) / 2
        val top = tile.top + tile.height / 2 + (AppleTv.ICON_FOCUSED_H / 2 + TITLE_GAP) * dp
        title.layout(cx - w / 2, top.roundToInt(), cx + w / 2, top.roundToInt() + title.measuredHeight)
        follow(tile)
    }

    // ---- Lifting and moving an item, as tvOS 26.5's Home does ----

    /** Lifts app tile `at` to be moved. */
    fun lift(at: Int) {
        lift(apps.getOrNull(at) ?: return)
    }

    /** Lifts `item` to be moved: it keeps the focus and its focused size, and jiggles until it's set down. */
    fun lift(item: AppleTvCard) {
        if (item !in reading) return
        if (liftedItem != null) drop()
        if (!item.isFocused) item.requestFocus()
        liftedItem = item
        jiggled = item
        settleStart = -1L
        jiggleStart = AnimationUtils.currentAnimationTimeMillis()
        if (!motion.isStarted) motion.start()
        frame()
    }

    /** Sets the lifted item down where it is: its jiggle settles, and Home is told of the new places. */
    fun drop() {
        if (liftedItem == null) return
        liftedItem = null
        settleFrom = floatArrayOf(jiggleX, jiggleY, jiggleR)
        settleStart = AnimationUtils.currentAnimationTimeMillis()
        frame()
        onDropped?.invoke()
    }

    /** Moves the lifted item a press of an arrow `direction`; true if one's lifted, whether or not it could go. */
    fun move(direction: HomeOrder.Direction): Boolean {
        val item = liftedItem ?: return false
        val widget = widgetOf(item)
        val before = spots()
        val dockBefore = dockTop()
        if (widget == null) {
            val from = apps.indexOf(item)
            val to = HomeOrder.moved(from, direction, apps.size)
            if (to == from) return true
            apps.add(to, apps.removeAt(from))
        } else {
            val others = placedWidgets.filter { it !== widget }.map { it.placed }
            // As far as a row past everything else, no further: below that would be empty rows.
            val rows = HomeGrid.place(others, apps.indices.map { "$APP$it" }).rows + widget.placed.size.rows
            widget.placed = HomeGrid.moved(widget.placed, HomeGrid.Direction.valueOf(direction.name), others, rows = rows) ?: return true
        }
        place()
        val now = AnimationUtils.currentAnimationTimeMillis()
        for ((other, at) in spots()) {
            val was = before[other] ?: continue
            if (was == at) continue
            // From its old place to its new one: the lifted item glides, the others spring (tvOS's animations).
            slides += Slide(other, was.x - at.x, was.y - at.y, now, if (other === item) { t -> glideCurve(t) } else { t -> springCurve(t) })
        }
        val dockNow = dockTop()
        if (dockNow != dockBefore) {
            // The dock grows or shrinks with the move, gliding as the lifted item does.
            dockFrom = (dockBefore - dockNow) * dp + dockShift()
            dockSince = now
        }
        if (!motion.isStarted) motion.start()
        frame()
        requestLayout()
        glideTo(scrollFor(item))
        dockEnds(item, MOVE_MS, EASE_IN_OUT)
        return true
    }

    /**
     * A key while an item is lifted: the arrows move it, OK or Back set it down, and Play/Pause and Menu do
     * nothing, as on tvOS; anything else (the volume) goes on as ever. True if the key was the lifted item's,
     * or the release of the press that set one down.
     */
    fun liftedKey(event: KeyEvent): Boolean {
        if (liftedItem == null) {
            if (swallowUp != 0 && event.keyCode == swallowUp) {
                if (event.action == KeyEvent.ACTION_UP) swallowUp = 0
                return true
            }
            return false
        }
        if (event.keyCode !in LIFTED_KEYS) return false
        if (event.action != KeyEvent.ACTION_DOWN) return true
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> move(HomeOrder.Direction.LEFT)
            KeyEvent.KEYCODE_DPAD_RIGHT -> move(HomeOrder.Direction.RIGHT)
            KeyEvent.KEYCODE_DPAD_UP -> move(HomeOrder.Direction.UP)
            KeyEvent.KEYCODE_DPAD_DOWN -> move(HomeOrder.Direction.DOWN)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BACK -> if (event.repeatCount == 0) {
                // The OK that lifted it, still held, isn't one that sets it down.
                drop()
                swallowUp = event.keyCode
            }
        }
        return true
    }

    /** How far the dock's top still is from where it's going, in px. */
    private fun dockShift(): Float {
        if (dockSince < 0) return 0f
        val t = min(1f, (AnimationUtils.currentAnimationTimeMillis() - dockSince) / MOVE_MS.toFloat())
        return dockFrom * (1f - glideCurve(t))
    }

    /** A frame of the jiggle, the settle, the slides and the dock's new height; stops itself once there are none. */
    private fun frame() {
        val now = AnimationUtils.currentAnimationTimeMillis()
        val tile = jiggled
        if (tile != null) {
            if (liftedItem != null) {
                jiggleAt(((now - jiggleStart) % JIGGLE_MS) / JIGGLE_MS.toFloat())
            } else {
                // Set down: from where the jiggle was straight back to rest (tvOS's 0.0875 s, linear).
                val left = 1f - min(1f, (now - settleStart) / DROP_SETTLE_MS)
                jiggleX = settleFrom[0] * left
                jiggleY = settleFrom[1] * left
                jiggleR = settleFrom[2] * left
                if (left == 0f) jiggled = null
            }
        }
        slides.removeAll { now - it.start >= MOVE_MS }
        reading.forEach(::follow)
        if (tile != null && jiggled == null) follow(tile)
        if (dockSince >= 0) {
            if (now - dockSince >= MOVE_MS) dockSince = -1L
            layoutDock()
        }
        if (jiggled == null && slides.isEmpty() && dockSince < 0) motion.cancel()
        invalidate()
    }

    /** tvOS's HB-Jiggle-Position and HB-Jiggle-Transform at `f` of a loop: keyframes, linear between them. */
    private fun jiggleAt(f: Float) {
        val p = f * (JIGGLE_POSITION.size - 1)
        val i = min(p.toInt(), JIGGLE_POSITION.size - 2)
        val t = p - i
        val pt = dp / 2
        jiggleX = (JIGGLE_POSITION[i][0] + (JIGGLE_POSITION[i + 1][0] - JIGGLE_POSITION[i][0]) * t) * pt
        jiggleY = (JIGGLE_POSITION[i][1] + (JIGGLE_POSITION[i + 1][1] - JIGGLE_POSITION[i][1]) * t) * pt
        val r = f * (JIGGLE_ROTATION.size - 1)
        val j = min(r.toInt(), JIGGLE_ROTATION.size - 2)
        jiggleR = Math.toDegrees((JIGGLE_ROTATION[j] + (JIGGLE_ROTATION[j + 1] - JIGGLE_ROTATION[j]) * (r - j)).toDouble()).toFloat()
    }

    /** Puts `tile` where its slides and jiggle have it now, and its name with it if it's the focused one. */
    private fun follow(tile: AppleTvCard) {
        val now = AnimationUtils.currentAnimationTimeMillis()
        var x = 0f
        var y = 0f
        for (slide in slides) if (slide.tile === tile) {
            val left = 1f - slide.curve(min(1f, (now - slide.start) / MOVE_MS.toFloat()))
            x += slide.dx * left
            y += slide.dy * left
        }
        val jiggling = tile === jiggled
        tile.translationX = x + if (jiggling) jiggleX else 0f
        tile.translationY = y + if (jiggling) jiggleY else 0f
        tile.rotation = if (jiggling) jiggleR else 0f
        if (focusedItem === tile && tile in apps) {
            // The name is part of the icon on tvOS: it moves and turns with it.
            title.translationX = tile.translationX
            title.translationY = tile.translationY
            title.pivotX = (tile.left + tile.right) / 2f - title.left
            title.pivotY = (tile.top + tile.bottom) / 2f - title.top
            title.rotation = tile.rotation
        }
    }

    /** An item at an end of the dock grows the dock out that way, its corners there tighter (tvOS's dock). */
    private fun dockEnds(item: AppleTvCard?, ms: Long = AppleTv.FOCUS_IN_MS, curve: Interpolator = AppleTv.FOCUS_CURVE) {
        val cell = item?.let { cells[it] }?.takeIf { it.row == 0 }
        val left = if (cell != null && cell.column == 0) 1f else 0f
        val right = if (cell != null && cell.column + cell.columns == AppleTv.COLUMNS) 1f else 0f
        if (left == growLeft && right == growRight && growing == null) return
        growing?.cancel()
        val fromL = growLeft
        val fromR = growRight
        growing = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = curve
            addUpdateListener {
                val f = it.animatedValue as Float
                growLeft = fromL + (left - fromL) * f
                growRight = fromR + (right - fromR) * f
                layoutDock()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (growing === animation) growing = null
                }
            })
            start()
        }
    }

    /** Glides the grid to `target` px down, quick at first, settling gently; a glide on its way turns there. */
    private fun glideTo(target: Int) {
        if (target == (if (glide != null) destination else scrollY)) return
        destination = target
        glide?.cancel()
        glide = ValueAnimator.ofInt(scrollY, target).apply {
            duration = GLIDE_MS
            interpolator = GLIDE
            addUpdateListener { scrollTo(0, it.animatedValue as Int) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (glide === animation) glide = null
                }
            })
            start()
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        onScrolled?.invoke((t / (gridScroll() * dp)).coerceIn(0f, 1f))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        for (item in reading) {
            item.measure(
                MeasureSpec.makeMeasureSpec((widthOf(item) * dp).roundToInt(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((heightOf(item) * dp).roundToInt(), MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for ((item, at) in spots()) {
            item.layout(at.x.toInt(), at.y.toInt(), at.x.toInt() + item.measuredWidth, at.y.toInt() + item.measuredHeight)
        }
        layoutDock()
        placeTitle()
    }

    /**
     * The dock: 40 pt round its row of icons, from one side's inset to the other's, grown out at a focused end;
     * as tall as its tallest item and 20 dp round it, its bottom always where an icons-only dock's is.
     */
    private fun layoutDock() {
        val left = (AppleTv.SIDE - AppleTv.DOCK_PADDING - AppleTv.DOCK_EDGE_GROWTH * growLeft) * dp
        val right = width - (AppleTv.SIDE - AppleTv.DOCK_PADDING - AppleTv.DOCK_EDGE_GROWTH * growRight) * dp
        val bottom = (AppleTv.DOCK_ROW_TOP + AppleTv.ICON_H + AppleTv.DOCK_PADDING) * dp
        val top = dockTop() * dp + dockShift()
        val w = (right - left).roundToInt()
        val h = (bottom - top).roundToInt()
        dock.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        dock.layout(left.roundToInt(), top.roundToInt(), left.roundToInt() + w, top.roundToInt() + h)
        val l = (AppleTv.DOCK_RADIUS + (AppleTv.DOCK_EDGE_RADIUS - AppleTv.DOCK_RADIUS) * growLeft) * dp
        val r = (AppleTv.DOCK_RADIUS + (AppleTv.DOCK_EDGE_RADIUS - AppleTv.DOCK_RADIUS) * growRight) * dp
        dock.continuousRadii = floatArrayOf(l, r, r, l)
    }

    /** Each lit item's shadow, under the items; a lifted (or settling) item over the others. */
    override fun dispatchDraw(canvas: Canvas) {
        val dockAt = indexOfChild(dock)
        if (dock.visibility == VISIBLE) drawChild(canvas, dock, drawingTime)
        for (item in reading) CardShadow.draw(canvas, item)
        val above = jiggled
        for (i in 0 until childCount) if (i != dockAt) {
            val child = getChildAt(i)
            if (child === above || child === title) continue
            if (child.visibility == VISIBLE || child.animation != null) drawChild(canvas, child, drawingTime)
        }
        if (above != null) drawChild(canvas, above, drawingTime)
        drawChild(canvas, title, drawingTime)
    }

    companion object {
        /** The key an app takes in HomeGrid's layout: its place among the tiles (keys can't clash with a widget's). */
        private const val APP = "#"

        /**
         * Scrolled into the rows, the dock's icons sit 106 pt from the top (measured on tvOS 26's Home), so the
         * grid has moved up 824 - 106 pt; rows up to the third are then on screen with room for the focused
         * one's name, and each further one moves it a row more (scrollFor).
         */
        const val GRID_SCROLL = AppleTv.DOCK_ROW_TOP - 53f

        /** tvOS's safe area at the bottom of the screen (60 pt), kept clear under the focused icon's name. */
        const val BOTTOM_SAFE = 30f

        /** The grid's glide to a row. */
        const val GLIDE_MS = 420L
        val GLIDE: Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

        /** The name: Callout, 18 pt under the focused icon, wide enough for a long one. */
        const val TITLE_GAP = 9f
        const val TITLE_WIDTH = 220f
        const val TITLE_DELAY_MS = 60L

        /**
         * The dock's Liquid Glass (DesignLibrary's dock glass; tvOS's TV materials: blur 50 pt, saturation up to
         * 1.8, light tint), over the wallpaper: frosted by 25 dp (67 px of the 1440p page), saturated, a white
         * tint and the specular rim.
         */
        const val DOCK_BLUR_1440 = 66f
        const val DOCK_SATURATION = 1.8f
        const val DOCK_BRIGHTNESS = 1.0f
        const val DOCK_TINT = 0x2EFFFFFF

        /**
         * A lifted tile's jiggle, tvOS 26.5's own (HB-Jiggle-Position, HB-Jiggle-Transform): over 0.325 s,
         * again and again, linear, these offsets in Apple's points (a dp is two) and turns in radians.
         */
        const val JIGGLE_MS = 325L
        val JIGGLE_POSITION = arrayOf(floatArrayOf(-1f, 1f), floatArrayOf(-1f, -2f), floatArrayOf(-1f, 0f), floatArrayOf(1f, -1f), floatArrayOf(-1f, 1f))
        val JIGGLE_ROTATION = floatArrayOf(-0.02820452f, 0.02820452f, -0.02820452f)

        /** The keys a lifted item takes. */
        private val LIFTED_KEYS = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MENU)

        /** Set down, the jiggle goes straight back to rest in 0.0875 s, linear. */
        const val DROP_SETTLE_MS = 87.5f

        /**
         * A move: 0.3 s. The lifted tile glides (ease in, ease out); each tile it passes springs, tvOS's
         * critically damped spring (mass 1, stiffness 438.6491, damping 41.8879: response 0.3 s), cut off at
         * 0.3 s as Core Animation cuts it; the dock's ends grow with the lifted tile, ease in and out.
         */
        const val MOVE_MS = 300L
        val EASE_IN_OUT: Interpolator = PathInterpolator(0.42f, 0f, 0.58f, 1f)
        private val SPRING_OMEGA = sqrt(438.6491f)

        fun glideCurve(t: Float) = EASE_IN_OUT.getInterpolation(t)

        fun springCurve(t: Float): Float {
            val wt = SPRING_OMEGA * t * MOVE_MS / 1000f
            return 1f - (1f + wt) * exp(-wt)
        }
    }
}
