package com.mangoscreencast.tv.display

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What an iPhone is offered (DisplayCapabilities.iphoneOffer): a display its own shape as tall as the Resolution
 * picked, so held sideways it sends every row picked and Fill shows exactly the picked size of them.
 */
class IphoneOfferTest {
    /** HEVC and H.264 up to `maxWidth` x `maxHeight`, either way round: a 4K TV's level 5.1 decoder by default. */
    private class FakeDecoders(private val maxWidth: Int = 4096, private val maxHeight: Int = 2304) : DecoderInfo {
        override val hevcAvailable = true
        override fun supportsSize(mime: String, width: Int, height: Int) =
            width <= maxWidth && height <= maxHeight || height <= maxWidth && width <= maxHeight
        override fun canDecode(mime: String, width: Int, height: Int, fps: Int) = true
    }

    private val panel = Panel(3840, 2160, listOf(60f))

    private fun profile(setting: ResolutionSetting, h265: Boolean = true) =
        MirrorProfile(setting.width, setting.height, 60, 60, h265, panel)

    private fun offer(model: String, setting: ResolutionSetting, decoders: DecoderInfo = FakeDecoders()) =
        DisplayCapabilities.iphoneOffer(model, profile(setting), decoders)

    /** The rows an iPhone with a `short` x `long` screen sends held sideways: its screen fitted inside the offer. */
    private fun sidewaysRows(offer: IphoneOffer, short: Int, long: Int) =
        minOf(offer.width.toDouble() / long, offer.height.toDouble() / short) * short

    /** And held upright. */
    private fun uprightRows(offer: IphoneOffer, short: Int, long: Int) =
        minOf(offer.width.toDouble() / short, offer.height.toDouble() / long) * long

    @Test
    fun sidewaysA15ProMaxSendsEveryRowOf1080p1440pAnd720p() {
        // 1290 x 2796. The plain 16:9 offers got 1920 x 886, 2560 x 1181 and 1280 x 590.
        for ((setting, width) in listOf(
            ResolutionSetting.FHD_1080 to 2352, ResolutionSetting.QHD_1440 to 3136, ResolutionSetting.HD_720 to 1568,
        )) {
            val proMax = offer("iPhone16,2", setting)!!
            assertEquals(IphoneOffer(width, setting.height, setting.height, width), proMax)
            assertEquals(setting.name, setting.height.toDouble(), sidewaysRows(proMax, 1290, 2796), 0.01)
            // Wide enough for the TV's own shape of it, which Fill shows.
            assertEquals(true, proMax.width >= setting.width)
        }
    }

    @Test
    fun everyShapeOfIphoneSendsEveryRowPicked() {
        // 16 Pro Max / 17 Pro Max, 15 Pro, 17 Pro, 13 mini, Air, iPhone 8.
        for ((model, short, long) in listOf(
            Triple("iPhone17,2", 1320, 2868), Triple("iPhone16,1", 1179, 2556), Triple("iPhone18,1", 1206, 2622),
            Triple("iPhone14,4", 1080, 2340), Triple("iPhone18,4", 1260, 2736), Triple("iPhone10,4", 750, 1334),
        )) {
            for (setting in listOf(ResolutionSetting.FHD_1080, ResolutionSetting.QHD_1440, ResolutionSetting.HD_720)) {
                val offered = offer(model, setting)!!
                assertEquals("$model $setting", setting.height.toDouble(), sidewaysRows(offered, short, long), 0.01)
                assertEquals("$model $setting", offered.width % 16, 0)
            }
        }
    }

    @Test
    fun uprightItSendsTheFullHeightAsBefore() {
        for (setting in ResolutionSetting.entries) {
            assertEquals(setting.name, setting.height.toDouble(), uprightRows(offer("iPhone16,2", setting)!!, 1290, 2796), 0.01)
        }
    }

    @Test
    fun at4KADecoderThatStopsAt4096GetsTheMostRowsItCanTake() {
        // All 2160 rows would be 4682 x 2160, past HEVC level 5.1; 4096 wide gets 1889 of them, not 3840's 1772.
        val proMax = offer("iPhone16,2", ResolutionSetting.UHD_2160)!!
        assertEquals(IphoneOffer(4096, 2160, 1889, 4688), proMax)
        assertEquals(1889.0, sidewaysRows(proMax, 1290, 2796), 1.0)
    }

    @Test
    fun at4KADecoderThatTakesThePictureGetsEveryRow() {
        val proMax = offer("iPhone16,2", ResolutionSetting.UHD_2160, FakeDecoders(maxWidth = 8192, maxHeight = 4320))!!
        assertEquals(IphoneOffer(4688, 2160, 2160, 4688), proMax)
        assertEquals(2160.0, sidewaysRows(proMax, 1290, 2796), 0.01)
    }

    @Test
    fun aDecoderThatTakesNothingWiderKeepsTheTvsSize() {
        assertNull(offer("iPhone16,2", ResolutionSetting.UHD_2160, FakeDecoders(maxWidth = 3840, maxHeight = 2160)))
    }

    @Test
    fun anIphoneNewerThanTheListGetsTheLargestScreensShape() {
        assertEquals(offer("iPhone17,2", ResolutionSetting.FHD_1080), offer("iPhone19,1", ResolutionSetting.FHD_1080))
    }

    @Test
    fun macsIpadsAndOldIphonesKeepTheTvsSize() {
        for (model in listOf("MacBookPro18,3", "Mac16,13", "iPad13,8", "iPhone9,1", "iPhone")) {
            assertNull(model, offer(model, ResolutionSetting.FHD_1080))
        }
    }

    @Test
    fun withoutHevcOnly1080pAndBelowGetTheirOwnShape() {
        val decoders = FakeDecoders()
        assertEquals(2352, DisplayCapabilities.iphoneOffer("iPhone16,2", profile(ResolutionSetting.FHD_1080, h265 = false), decoders)?.width)
        assertNull(DisplayCapabilities.iphoneOffer("iPhone16,2", profile(ResolutionSetting.QHD_1440, h265 = false), decoders))
    }
}
