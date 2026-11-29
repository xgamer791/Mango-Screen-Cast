package com.mangoscreencast.tv.ui

import android.view.animation.Interpolator
import android.view.animation.PathInterpolator

/** A row's glide to its next card: off quickly, then a long, gentle settle (the Games page's rows). */
object RowGlide {
    const val MS = 280L
    val CURVE: Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
}
