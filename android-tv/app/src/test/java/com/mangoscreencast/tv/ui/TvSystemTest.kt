package com.mangoscreencast.tv.ui

import android.app.Application
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The TV's own settings that Settings shows and changes on its own pages (TvSystem): the global settings
 * the TV's Developer options and Date & time screens change, as those screens set them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TvSystemTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val settings get() = context.contentResolver

    @Test
    fun aSwitchIsAGlobalSettingThatsOneOrNought() {
        assertFalse("off until it's set", TvSystem.on(context, TvSystem.ADB_WIFI))
        TvSystem.turn(context, TvSystem.ADB_WIFI, true)
        assertEquals(1, Settings.Global.getInt(settings, "adb_wifi_enabled", 0))
        assertTrue(TvSystem.on(context, TvSystem.ADB_WIFI))
        TvSystem.turn(context, TvSystem.ADB_WIFI, false)
        assertEquals(0, Settings.Global.getInt(settings, "adb_wifi_enabled", 1))
    }

    @Test
    fun stayAwakeIsOnAnyPowerAsTheTvsOwnSwitchSetsIt() {
        TvSystem.stayAwake(context, true)
        assertEquals(7, Settings.Global.getInt(settings, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0))
        assertTrue(TvSystem.staysAwake(context))
        TvSystem.stayAwake(context, false)
        assertEquals(0, Settings.Global.getInt(settings, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 7))
        assertFalse(TvSystem.staysAwake(context))
    }

    @Test
    fun anAnimationScaleIsOneUntilItsSetAndNamedAsARowSaysIt() {
        val key = Settings.Global.WINDOW_ANIMATION_SCALE
        assertEquals(1f, TvSystem.scale(context, key), 0.0001f)
        TvSystem.setScale(context, key, 0.5f)
        assertEquals(0.5f, TvSystem.scale(context, key), 0.0001f)
        assertEquals(listOf(0f, 0.5f, 1f, 1.5f, 2f, 5f, 10f), TvSystem.SCALES)
        assertEquals(
            listOf("Off", "0.5×", "1×", "1.5×", "2×", "5×", "10×"),
            TvSystem.SCALES.map { TvSystem.scaleName(it, "Off") },
        )
    }

    @Test
    fun storageUsedIsWhatsNotFree() {
        val storage = TvSystem.Storage(total = 16_000L, free = 6_000L)
        assertEquals(10_000L, storage.used)
        assertEquals("never less than nothing", 0L, TvSystem.Storage(total = 1L, free = 2L).used)
    }
}
