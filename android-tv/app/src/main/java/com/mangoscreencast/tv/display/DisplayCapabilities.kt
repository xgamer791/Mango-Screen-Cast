package com.mangoscreencast.tv.display

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaFormat
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.Window
import androidx.annotation.RequiresApi
import com.mangoscreencast.tv.media.DecoderSelection
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Settings → Mirroring → Resolution: the size the TV offers every Mac, iPhone and iPad, so the size they cast
 * at. Largest first, as tvOS lists its formats.
 */
enum class ResolutionSetting(val width: Int, val height: Int) {
    UHD_2160(3840, 2160),
    QHD_1440(2560, 1440),
    FHD_1080(1920, 1080),
    HD_720(1280, 720),
}

/**
 * The most frames per second Apple devices are told they may send, offered
 * exactly as picked. 120 is the default; a screen Android reports at 60 Hz
 * shows 60 of them.
 */
enum class FrameRateSetting(val fps: Int) {
    FPS_120(120),
    FPS_60(60),
    FPS_30(30),
}

/** The physical screen: Android TVs often run their UI at 1080p on a 4K panel. */
data class Panel(val width: Int, val height: Int, val refreshRates: List<Float>)

/** A display mode the TV offers, sideways (width the larger side). */
internal data class ScreenMode(val id: Int, val width: Int, val height: Int, val refreshRate: Float) {
    val pixels: Long get() = width.toLong() * height
}

/** What the TV tells Macs, iPhones and iPads it can show. They size their stream to it. */
data class MirrorProfile(
    val width: Int,
    val height: Int,
    val refreshRate: Int,
    val maxFps: Int,
    val h265: Boolean,
    val panel: Panel,
    /** What the TV can't fully show or decode of the offer, or why it offers less than picked, if anything. */
    val note: String? = null,
) {
    val sizeName: String
        get() = when {
            height >= 2160 -> "4K"
            height >= 1440 -> "1440p"
            else -> "${height}p"
        }

    val codecs: String get() = if (h265) "HEVC + H.264" else "H.264"
}

/**
 * What an iPhone is offered in place of [MirrorProfile]'s size ([DisplayCapabilities.iphoneOffer]): `width` ×
 * `height`, so that held sideways it sends `sidewaysRows` rows; all `height` of them would take `fullWidth`.
 */
data class IphoneOffer(val width: Int, val height: Int, val sidewaysRows: Int, val fullWidth: Int)

/** What the TV's hardware decoders take; an interface so [DisplayCapabilities.choose] can be tested. */
internal interface DecoderInfo {
    val hevcAvailable: Boolean

    /** Either way round. */
    fun supportsSize(mime: String, width: Int, height: Int): Boolean
    fun canDecode(mime: String, width: Int, height: Int, fps: Int): Boolean
}

private object SystemDecoders : DecoderInfo {
    override val hevcAvailable get() = DecoderSelection.hardwareDecoder(MediaFormat.MIMETYPE_VIDEO_HEVC) != null
    override fun supportsSize(mime: String, width: Int, height: Int) = DecoderSelection.supportsSize(mime, width, height)
    override fun canDecode(mime: String, width: Int, height: Int, fps: Int) =
        DecoderSelection.canDecode(mime, width, height, fps)
}

object DisplayCapabilities {
    private const val HEVC = MediaFormat.MIMETYPE_VIDEO_HEVC
    private const val AVC = MediaFormat.MIMETYPE_VIDEO_AVC

    fun panel(context: Context): Panel {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        if (Build.VERSION.SDK_INT >= 23) {
            val modes = tvShaped(screenModes(display))
            val best = modes.maxBy { it.pixels }
            val rates = modes
                .filter { it.width == best.width && it.height == best.height }
                .map { it.refreshRate }
                .distinctBy { (it * 100).toInt() }
                .sortedDescending()
            return Panel(best.width, best.height, rates)
        }
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)
        return Panel(
            max(metrics.widthPixels, metrics.heightPixels),
            min(metrics.widthPixels, metrics.heightPixels),
            listOf(display.refreshRate),
        )
    }

    /** The fastest refresh rate any of the screen's modes offers. */
    fun maxRefreshRate(context: Context): Float {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        if (Build.VERSION.SDK_INT < 23) return display.refreshRate
        return (display.supportedModes.map { it.refreshRate } + display.refreshRate).max()
    }

    fun profile(
        context: Context, setting: ResolutionSetting, frameRate: FrameRateSetting = FrameRateSetting.FPS_120,
    ): MirrorProfile = choose(setting, frameRate, panel(context), maxRefreshRate(context), SystemDecoders)

    /**
     * The size every Mac, iPhone and iPad is offered: the one picked under
     * Resolution (720p to 4K), exactly as picked, whatever the screen or the
     * decoder's tables report: nothing overrides it.
     *
     * Apple devices scale their screen to fit inside the size offered,
     * keeping its shape (up as well as down): a 4K offer gets about
     * 1000 x 2160 from an iPhone held upright (998 x 2160 from a 15 Pro Max)
     * and 1620 x 2160 from an iPad, where 1080p gets them about 500 x 1080
     * and 810 x 1080, and 720p about 332 x 720. Above 1080p Apple devices
     * only send HEVC, so those sizes go out with HEVC whenever the TV has an
     * HEVC decoder; at 1080p and below they may send either, and HEVC is
     * offered when the decoder takes it at that size. Every TV HEVC decoder
     * that takes a 4K picture is built for 4K60 streaming apps, so up to
     * 60 fps the size check is enough; the frame-rate tables some vendors
     * publish are often too conservative.
     *
     * The frame rate is offered exactly as picked too, 120 included, whatever
     * the screen's mode list or the decoder's tables say: Android TVs often
     * list a single 60 Hz mode for a panel that can do more, and the rate
     * tables are as conservative as the size tables. The note says what the
     * TV can show of it (a screen Android reports at 60 Hz shows 60 of 120)
     * and when the decoder isn't rated for it, so the person can pick 60 if
     * the picture stutters. Apple devices treat the rate as an upper limit.
     */
    internal fun choose(
        resolution: ResolutionSetting, frameRate: FrameRateSetting, panel: Panel, screenMaxHz: Float,
        decoders: DecoderInfo,
    ): MirrorProfile {
        val width = resolution.width
        val height = resolution.height
        val unlisted = !takes(decoders, width, height)
        val refresh = refreshFor(panel)
        fun offer(fps: Int, refreshRate: Int, note: String? = null): MirrorProfile {
            // A size the decoder doesn't list goes out with HEVC whenever there's an HEVC decoder.
            val h265 = decoders.supportsSize(HEVC, width, height) || (unlisted && decoders.hevcAvailable)
            val notes = listOfNotNull(
                if (unlisted) "The TV's video decoder doesn't list $width × $height; it's offered as picked under Resolution."
                else null,
                note,
            )
            return MirrorProfile(width, height, refreshRate, fps, h265, panel, notes.joinToString(" ").ifEmpty { null })
        }

        val wanted = frameRate.fps
        if (wanted <= 60) return offer(wanted, refresh)
        // Above 60: the display goes out at the same rate, so the sender sees a screen that fast.
        val limits = listOfNotNull(
            if (screenMaxHz < wanted - 1.5f)
                "Android reports this TV's screen at ${screenMaxHz.roundToInt()} Hz, so it shows up to " +
                    "${screenMaxHz.roundToInt()} of them."
            else null,
            if (!decodesAt(decoders, width, height, wanted))
                "The TV's video decoder isn't rated for $wanted fps at $width × $height: if the picture stutters, " +
                    "pick 60 fps or a smaller Resolution."
            else null,
        )
        if (limits.isEmpty()) return offer(wanted, wanted)
        return offer(wanted, wanted, "Offering $wanted fps as picked. ${limits.joinToString(" ")} " +
            "What Apple devices send is up to them (Show stats shows it).")
    }

    /**
     * What `model` is offered when it's an iPhone (the 8 or later), so that
     * held sideways it sends exactly the rows picked under Resolution; null
     * for anything else (Macs and iPads get the [MirrorProfile]'s size), and
     * when the TV's decoder takes nothing wider than that size.
     *
     * Apple devices fit their screen inside the size offered, keeping its
     * shape. Sideways an iPhone is wider than the TV (about 19.5:9), so a
     * 16:9 offer's width sets its size: 1080p's 1920 gets 1920 × 886 from a
     * 15 Pro Max, 4K's 3840 gets 3840 × 1772. Offered a display its own shape
     * as tall as the pick (2352 × 1080), it sends every row picked
     * (2341 × 1080), and Fill shows the TV's 1920 × 1080 of them. Upright the
     * height still sets its size, as before (498 × 1080).
     *
     * The picture must fit the TV's decoder. At 4K one in a 15 Pro Max's
     * shape is 4682 × 2160, more than a 4K TV decoder takes (HEVC level 5.1
     * stops at 8.9 million pixels, about 4096 × 2160), so the offer is then
     * the widest the decoder takes and the phone sends as many rows as fit.
     */
    fun iphoneOffer(model: String, profile: MirrorProfile): IphoneOffer? = iphoneOffer(model, profile, SystemDecoders)

    internal fun iphoneOffer(model: String, profile: MirrorProfile, decoders: DecoderInfo): IphoneOffer? {
        val (short, long) = IphoneScreens.nativeSize(model) ?: return null
        val rows = profile.height
        // A multiple of 16 at least `rows` of its shape wide: a pixel narrower would cost the phone a row.
        val full = ((rows.toLong() * long + short - 1) / short).toInt().let { (it + 15) / 16 * 16 }
        if (full <= profile.width) return null
        fun fits(width: Int) = sidewaysDecodable(decoders, profile, width, rows)
        val narrowest = (profile.width / 16 + 1) * 16
        if (!fits(narrowest)) return null
        var width = full
        if (!fits(full)) {
            // The widest multiple of 16 the decoder takes, between `narrowest` (it does) and `full` (it doesn't).
            var lo = narrowest
            var hi = full
            while (hi - lo > 16) {
                val mid = (lo + hi) / 32 * 16
                if (fits(mid)) lo = mid else hi = mid
            }
            width = lo
        }
        val sidewaysRows = minOf(rows.toLong(), width.toLong() * short / long).toInt()
        return IphoneOffer(width, profile.height, sidewaysRows, full)
    }

    /** Whether each codec an iPhone may send at `width` × `rows` decodes: only HEVC above 1080 rows, either below. */
    private fun sidewaysDecodable(decoders: DecoderInfo, profile: MirrorProfile, width: Int, rows: Int): Boolean {
        if (profile.h265 && !decoders.supportsSize(HEVC, width, rows)) return false
        if (rows > 1080) return profile.h265
        return decoders.supportsSize(AVC, width, rows)
    }

    private fun takes(decoders: DecoderInfo, width: Int, height: Int): Boolean {
        if (decoders.supportsSize(HEVC, width, height)) return true
        return height <= 1080 && decoders.supportsSize(AVC, width, height)
    }

    /** At this size Apple devices send HEVC when offered it, else H.264. */
    private fun decodesAt(decoders: DecoderInfo, width: Int, height: Int, fps: Int): Boolean =
        if (decoders.supportsSize(HEVC, width, height)) decoders.canDecode(HEVC, width, height, fps)
        else decoders.canDecode(AVC, width, height, fps)

    /** 60 Hz when the panel has it (as 59.94 or 60), else its fastest rate up to 60. */
    private fun refreshFor(panel: Panel): Int {
        if (panel.refreshRates.any { abs(it - 60f) < 1f || abs(it - 120f) < 1f }) return 60
        return panel.refreshRates.filter { it <= 61f }.maxOrNull()?.toInt()?.takeIf { it > 0 } ?: 60
    }

    /**
     * Best display mode for a stream of `fps` frames per second: the screen's
     * largest 16:9 size, at that rate above 60 when the screen has it there,
     * else at the refresh closest to 60 (or 120). Never a smaller size for
     * the sake of the rate: a 1080p120 mode would turn a 4K panel into a
     * 1080p one.
     */
    fun preferredMode(display: Display, fps: Int = 60): Display.Mode? {
        if (Build.VERSION.SDK_INT < 23) return null
        val id = preferredMode(screenModes(display), fps)?.id ?: return null
        return display.supportedModes.firstOrNull { it.modeId == id }
    }

    internal fun preferredMode(all: List<ScreenMode>, fps: Int): ScreenMode? {
        val modes = tvShaped(all)
        val maxPixels = modes.maxOfOrNull { it.pixels } ?: return null
        val largest = modes.filter { it.pixels == maxPixels }
        if (fps > 60) largest.firstOrNull { abs(it.refreshRate - fps) < 1.5f }?.let { return it }
        return largest
            .minByOrNull { mode ->
                val rate = mode.refreshRate
                // Multiples of 60 show 60 fps evenly; prefer exactly 60 over 120.
                when {
                    abs(rate - 60f) < 1f -> 0f
                    abs(rate - 120f) < 1f -> 1f
                    else -> 10f + abs(rate - 60f)
                }
            }
    }

    /**
     * The TV's top output, for every screen of the app but the mirrored picture: its largest 16:9
     * size at the fastest refresh rate that size has (4K 120 Hz on a 4K 120 Hz panel). AirPlay's
     * Resolution and Frame rate settings don't touch it: they're only for what's mirrored.
     */
    fun topMode(display: Display): Display.Mode? {
        if (Build.VERSION.SDK_INT < 23) return null
        val id = topMode(screenModes(display))?.id ?: return null
        return display.supportedModes.firstOrNull { it.modeId == id }
    }

    internal fun topMode(all: List<ScreenMode>): ScreenMode? {
        val modes = tvShaped(all)
        val maxPixels = modes.maxOfOrNull { it.pixels } ?: return null
        return modes.filter { it.pixels == maxPixels }.maxByOrNull { it.refreshRate }
    }

    /** Asks the TV for its [topMode] while `window` is on screen. */
    fun useTopMode(window: Window) {
        if (Build.VERSION.SDK_INT < 23) return
        val display = window.context.getSystemService(DisplayManager::class.java)
            ?.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        val mode = topMode(display) ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = mode.modeId }
    }

    /**
     * The modes in the TV's own 16:9 shape. Boxes also list 4096 × 2160
     * cinema modes when the TV accepts them, and the TV squeezes those into
     * its 16:9 panel, so everything (the mirrored picture too) shows too
     * narrow. Any other shape only counts when there's no 16:9 mode at all.
     */
    internal fun tvShaped(modes: List<ScreenMode>): List<ScreenMode> =
        modes.filter { abs(it.width.toFloat() / it.height - 16f / 9f) < 0.02f }.ifEmpty { modes }

    @RequiresApi(23)
    private fun screenModes(display: Display): List<ScreenMode> =
        (display.supportedModes.toList() + display.mode).distinctBy { it.modeId }.map {
            ScreenMode(it.modeId, max(it.physicalWidth, it.physicalHeight), min(it.physicalWidth, it.physicalHeight),
                it.refreshRate)
        }
}
