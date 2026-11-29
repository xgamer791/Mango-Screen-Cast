package com.mangoscreencast.tv.ui.home

import com.mangoscreencast.tv.ui.AppGrid

/**
 * The widgets on Home's grid, kept showing what WidgetData has: Home is one of its users while it's in front
 * ([start], [stop]), and when what's shown changes each widget is drawn again where it is, the grid left as it
 * is. Their glass takes the theme's veil, and frosts what's behind again when that changes (a new wallpaper).
 */
class GridWidgets(private val grid: AppGrid) {
    private val data = WidgetData.of(grid.context)
    private val changed = { show() }

    private val cards: List<WidgetCard> get() = grid.widgets.mapNotNull { it.card as? WidgetCard }

    /** Home's in front: show what's kept, and ask again whenever it's due. */
    fun start() {
        data.addListener(changed)
        data.start(this)
        show()
    }

    fun stop() {
        data.stop(this)
        data.removeListener(changed)
    }

    /** Each widget drawn again from what WidgetData has, in place. */
    fun show() {
        for (card in cards) card.bind(data)
    }

    /** Back from the gear's panel: the theme's veil, and a widget turned on asked for at once. */
    fun applySettings() {
        val shade = GlassTheme.widgetShade(grid.context)
        for (card in cards) card.glass.shade = shade
        data.refresh()
    }

    /** What's behind them changed (a new wallpaper): their glass frosts it again. */
    fun refreshGlass() {
        for (card in cards) card.glass.refresh()
    }
}
