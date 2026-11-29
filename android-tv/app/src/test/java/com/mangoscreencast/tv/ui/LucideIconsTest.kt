package com.mangoscreencast.tv.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every Lucide icon made for the app draws something (the converter once left a polygon's icon empty). */
class LucideIconsTest {
    @Test
    fun everyLucideIconHasAPath() {
        val drawables = listOf(File("src/main/res/drawable"), File("app/src/main/res/drawable")).first { it.isDirectory }
        val icons = drawables.listFiles { f -> f.name.startsWith("ic_lucide_") }.orEmpty()
        assertTrue("found the icons", icons.size > 10)
        val empty = icons.filter { "<path" !in it.readText() }.map { it.name }
        assertTrue("empty: $empty", empty.isEmpty())
    }
}
