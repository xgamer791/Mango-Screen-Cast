package com.mangoscreencast.tv.ui

import com.mangoscreencast.tv.display.ResolutionSetting
import org.junit.Assert.assertEquals
import org.junit.Test

/** Settings → Mirroring → Resolution's value (ResolutionLabel): each size by its name and its pixels. */
class ResolutionLabelTest {
    @Test
    fun eachPickReadsAsItsSize() {
        assertEquals(
            listOf("4K (3840 × 2160)", "1440p (2560 × 1440)", "1080p (1920 × 1080)", "720p (1280 × 720)"),
            ResolutionSetting.entries.map(ResolutionLabel::of),
        )
    }
}
