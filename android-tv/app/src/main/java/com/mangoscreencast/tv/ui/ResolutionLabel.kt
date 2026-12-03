package com.mangoscreencast.tv.ui

import com.mangoscreencast.tv.display.ResolutionSetting

/** Settings → Mirroring → Resolution's value, and each size on its page: by its name and its pixels. */
object ResolutionLabel {
    fun of(setting: ResolutionSetting): String = when (setting) {
        ResolutionSetting.UHD_2160 -> "4K (3840 × 2160)"
        ResolutionSetting.QHD_1440 -> "1440p (2560 × 1440)"
        ResolutionSetting.FHD_1080 -> "1080p (1920 × 1080)"
        ResolutionSetting.HD_720 -> "720p (1280 × 720)"
    }
}
