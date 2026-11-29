package com.mangoscreencast.tv.ui.home

/**
 * A widget's size on Home, Apple's three (REA, iPadOS 26.5): the cells of Home's grid it takes, and its size
 * there. Apple's sizes scaled to the TV's grid (tiles 125 dp wide, 24 dp apart; rows 130 dp apart): Large is a
 * little short of square as the TV's rows are shorter.
 */
enum class WidgetSize(val columns: Int, val rows: Int, val widthDp: Int, val heightDp: Int) {
    SMALL(1, 1, 125, 125),
    MEDIUM(2, 1, 274, 125),
    LARGE(2, 2, 274, 255),
}
