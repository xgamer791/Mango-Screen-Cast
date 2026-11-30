package com.mangoscreencast.tv.ui.home

import android.content.Context

/**
 * Light or Dark glass (the Home Screen page's Theme). Light is Mango's clear frosted glass as it always was;
 * Dark lays a smoked veil over the same frost (Liquid Glass's `shade`), the words staying white. It's for
 * Mango's own glass: the gear's panel and its pages, an app's options, Home's dock and widgets.
 */
object GlassTheme {
    /** Dark's veil: #0E1016 at 62%. */
    const val DARK_SHADE = 0x9E0E1016.toInt()

    /** A widget's words sit on the wallpaper's brightest art: even Light glass keeps a little shade (#101420 at 16%). */
    const val LIGHT_WIDGET_SHADE = 0x29101420

    fun dark(context: Context) = HomeScreenSettings(context).dark

    /** The veil over a panel's, a sheet's or the dock's glass. */
    fun shade(context: Context) = if (dark(context)) DARK_SHADE else 0

    /** The veil over a widget's glass. */
    fun widgetShade(context: Context) = if (dark(context)) DARK_SHADE else LIGHT_WIDGET_SHADE

    /**
     * A widget's full-screen page is all words on the glass, white and #DADFE7, over the whole wallpaper: on Light
     * it keeps the mockups' veil (#0E1016 at 38%), so they read over its brightest art.
     */
    const val LIGHT_PAGE_SHADE = 0x610E1016

    /** The veil over a widget's full-screen page. */
    fun pageShade(context: Context) = if (dark(context)) DARK_SHADE else LIGHT_PAGE_SHADE

    /**
     * A widget in the Home Screen page's gallery sits on the panel's glass, which is light over a light wallpaper:
     * on Light it's smoked a little more than on Home (#141A26 at 50%) so its white words always read.
     */
    const val LIGHT_GALLERY_SHADE = 0x80141A26.toInt()

    /** The veil over a widget in the gallery. */
    fun galleryShade(context: Context) = if (dark(context)) DARK_SHADE else LIGHT_GALLERY_SHADE
}
