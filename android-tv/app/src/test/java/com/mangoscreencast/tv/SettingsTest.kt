package com.mangoscreencast.tv

import android.app.Application
import android.content.Context
import com.mangoscreencast.tv.display.FrameRateSetting
import com.mangoscreencast.tv.display.ResolutionSetting
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsTest {
    private lateinit var context: Context
    private val prefs get() = context.getSharedPreferences("mango", Context.MODE_PRIVATE)

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        prefs.edit().clear().commit()
    }

    @Test
    fun frameRateIs120ByDefault() {
        assertEquals(FrameRateSetting.FPS_120, Settings(context).frameRate)
    }

    @Test
    fun sixtySavedBeforeTheNewDefaultBecomes120() {
        prefs.edit().putString("frame_rate", "FPS_60").commit()
        assertEquals(FrameRateSetting.FPS_120, Settings(context).frameRate)
    }

    @Test
    fun otherChoicesSavedBeforeAreKept() {
        prefs.edit().putString("frame_rate", "FPS_30").commit()
        assertEquals(FrameRateSetting.FPS_30, Settings(context).frameRate)
    }

    @Test
    fun sixtyChosenNowIsKept() {
        Settings(context).frameRate = FrameRateSetting.FPS_60
        assertEquals(FrameRateSetting.FPS_60, Settings(context).frameRate)
    }

    @Test
    fun settingsCyclesFrom120() {
        assertEquals(listOf(120, 60, 30), FrameRateSetting.entries.map { it.fps })
    }

    @Test
    fun resolutionIs4KByDefault() {
        assertEquals(ResolutionSetting.UHD_2160, Settings(context).resolution)
    }

    @Test
    fun eachResolutionPickedIsKept() {
        for (picked in ResolutionSetting.entries) {
            Settings(context).resolution = picked
            assertEquals(picked, Settings(context).resolution)
            assertEquals("$picked, opened again", picked, Settings(context).resolution)
        }
    }

    @Test
    fun aPickUnderTheOldResolutionKeyIsNotBroughtBack() {
        // The server offered 4K whatever it said from October to December 2026.
        for (old in listOf("AUTO", "FHD_1080", "QHD_1440")) {
            prefs.edit().clear().putString("resolution", old).commit()
            assertEquals(old, ResolutionSetting.UHD_2160, Settings(context).resolution)
        }
    }

    @Test
    fun aResolutionThatNoLongerExistsIs4K() {
        prefs.edit().putString("mirror_resolution", "AUTO").commit()
        assertEquals(ResolutionSetting.UHD_2160, Settings(context).resolution)
    }

    @Test
    fun aLandscapeIPhoneFillsTheScreenUnlessChanged() {
        assertEquals(WidePictures.FILL, Settings(context).widePictures)
        for (chosen in WidePictures.entries) {
            Settings(context).widePictures = chosen
            assertEquals(chosen, Settings(context).widePictures)
        }
    }

    @Test
    fun fillTurnedOffBeforeStretchCameIsFit() {
        prefs.edit().putBoolean("fill_wide", false).commit()
        assertEquals(WidePictures.FIT, Settings(context).widePictures)
    }

    @Test
    fun upGoesFromFitToFillToStretch() {
        assertEquals(listOf("FIT", "FILL", "STRETCH"), WidePictures.entries.map { it.name })
    }

    @Test
    fun resolutionListsTheStandardSizesFrom4KDownTo720p() {
        assertEquals(
            listOf(2160, 1440, 1080, 720),
            ResolutionSetting.entries.map { it.height },
        )
        for (size in ResolutionSetting.entries) assertEquals(size.name, size.width * 9, size.height * 16)
    }
}
