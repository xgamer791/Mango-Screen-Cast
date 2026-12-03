package com.mangoscreencast.tv

import android.content.Context
import com.mangoscreencast.tv.display.FrameRateSetting
import com.mangoscreencast.tv.display.ResolutionSetting
import com.mangoscreencast.tv.ui.HomeOrder
import com.mangoscreencast.tv.ui.Profile
import java.util.UUID

enum class LatencyMode {
    /** Show each frame the moment it is decoded. */
    FASTEST,

    /** Show frames as soon as possible, but never two in the same refresh. */
    BALANCED,

    /** Hold one frame back to even out Wi-Fi jitter. */
    SMOOTHEST,
}

/** How a picture wider than the TV (an iPhone in landscape) is shown. Up while mirroring goes down this list. */
enum class WidePictures {
    /** All of it, with black bars above and below. */
    FIT,

    /** Zoomed to the TV's height, covering it; the left and right edges are cut off. */
    FILL,

    /** Pulled out to the whole screen: nothing cut off and no bars, but wider than it is. */
    STRETCH,
}

enum class UpdateMode {
    /** Install new versions on its own while nothing is mirroring. */
    AUTOMATIC,

    /** Show "Update available" and wait for the user. */
    ASK,

    OFF,
}

/** App preferences. Reads and writes go straight to SharedPreferences. */
class Settings(private val context: Context) {
    private val prefs = context.getSharedPreferences("mango", Context.MODE_PRIVATE)

    init {
        // 120 fps took over from 60 as the default. A 60 saved before then was
        // most likely passed on the way to another choice, so it goes, once.
        if (!prefs.getBoolean(KEY_FRAME_RATE_120_DEFAULT, false)) {
            val editor = prefs.edit().putBoolean(KEY_FRAME_RATE_120_DEFAULT, true)
            if (prefs.getString(KEY_FRAME_RATE, null) == FrameRateSetting.FPS_60.name) editor.remove(KEY_FRAME_RATE)
            editor.apply()
        }
    }

    /** Stable id; the AirPlay device id is derived from it. */
    val deviceId: String
        get() = prefs.getString(KEY_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_ID, it).apply()
        }

    /** The name Macs and iPhones show for this TV. */
    var tvName: String
        get() = prefs.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_NAME
        set(value) = prefs.edit().putString(KEY_NAME, value.trim()).apply()

    /**
     * The size Macs, iPhones and iPads cast at (Settings → Mirroring → Resolution), exactly as picked; nothing
     * resets it. 4K unless picked. Kept under a key of its own: from October to December 2026 the server offered
     * 4K whatever the old "resolution" said, so a pick saved there then is never brought back.
     */
    var resolution: ResolutionSetting
        get() = runCatching { ResolutionSetting.valueOf(prefs.getString(KEY_RESOLUTION, null)!!) }
            .getOrDefault(ResolutionSetting.UHD_2160)
        set(value) = prefs.edit().putString(KEY_RESOLUTION, value.name).apply()

    var frameRate: FrameRateSetting
        get() = runCatching { FrameRateSetting.valueOf(prefs.getString(KEY_FRAME_RATE, null)!!) }
            .getOrDefault(FrameRateSetting.FPS_120)
        set(value) = prefs.edit().putString(KEY_FRAME_RATE, value.name).apply()

    var latencyMode: LatencyMode
        get() = runCatching { LatencyMode.valueOf(prefs.getString(KEY_LATENCY, null)!!) }
            .getOrDefault(LatencyMode.BALANCED)
        set(value) = prefs.edit().putString(KEY_LATENCY, value.name).apply()

    /** How an iPhone in landscape is shown. Fill unless changed: black bars read as a fault. */
    var widePictures: WidePictures
        get() = runCatching { WidePictures.valueOf(prefs.getString(KEY_WIDE, null)!!) }.getOrNull()
            // Before Stretch it was a switch: Fill on or off.
            ?: if (prefs.getBoolean(KEY_FILL_WIDE, true)) WidePictures.FILL else WidePictures.FIT
        set(value) = prefs.edit().putString(KEY_WIDE, value.name).apply()

    var soundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUND, true)
        set(value) = prefs.edit().putBoolean(KEY_SOUND, value).apply()

    var showStats: Boolean
        get() = prefs.getBoolean(KEY_STATS, false)
        set(value) = prefs.edit().putBoolean(KEY_STATS, value).apply()

    /**
     * Whether the TV's own menus (its settings, Hisense's Picture, Sound and Inputs) are drawn Mango's way
     * while one is up (ui/skin/StockMenuSkin). On unless turned off, which leaves them as the TV draws them.
     */
    var rebuiltTvMenus: Boolean
        get() = prefs.getBoolean(KEY_REBUILT_MENUS, true)
        set(value) = prefs.edit().putBoolean(KEY_REBUILT_MENUS, value).apply()

    /**
     * Picture Lock: every picture setting stays as Chris left it, put back if anything else moves it
     * (picture/PictureLock). On unless turned off.
     */
    var pictureLock: Boolean
        get() = prefs.getBoolean(KEY_PICTURE_LOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_PICTURE_LOCK, value).apply()

    /** Keep the TV visible to Apple devices after leaving the app (runs a foreground service). */
    var receiveInBackground: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND, false)
        set(value) = prefs.edit().putBoolean(KEY_BACKGROUND, value).apply()

    var updateMode: UpdateMode
        get() = runCatching { UpdateMode.valueOf(prefs.getString(KEY_UPDATES, null)!!) }
            .getOrDefault(UpdateMode.AUTOMATIC)
        set(value) = prefs.edit().putString(KEY_UPDATES, value.name).apply()

    var lastUpdateCheckMs: Long
        get() = prefs.getLong(KEY_UPDATE_CHECK, 0L)
        set(value) = prefs.edit().putLong(KEY_UPDATE_CHECK, value).apply()

    /** Set just before the app installs its own update, so it comes back up afterwards. */
    var reopenAfterUpdate: Boolean
        get() = prefs.getBoolean(KEY_REOPEN, false)
        set(value) {
            // Written synchronously: the installer stops the process right after.
            prefs.edit().putBoolean(KEY_REOPEN, value).commit()
        }

    /**
     * Home's tiles in the order they were last moved into (Edit Home Screen), each tile's key a line, as
     * Apple TV keeps its Home screen's order; empty until one is moved. ui/HomeOrder.kt reads it.
     */
    var homeOrder: List<String>
        get() = HomeOrder.parse(prefs.getString(KEY_HOME_ORDER, null))
        set(value) = prefs.edit().putString(KEY_HOME_ORDER, HomeOrder.format(value)).apply()

    /** The tiles deleted from Home (Delete App), each with when it was deleted. ui/HomeOrder.kt reads it. */
    var homeDeleted: Map<String, Long>
        get() = HomeOrder.parseDeleted(prefs.getString(KEY_HOME_DELETED, null))
        set(value) = prefs.edit().putString(KEY_HOME_DELETED, HomeOrder.formatDeleted(value)).apply()

    /** Uninstalls Delete App asked the TV for: the tile goes once its app has. */
    var homeDeleting: Map<String, String>
        get() = HomeOrder.parseDeleting(prefs.getString(KEY_HOME_DELETING, null))
        set(value) = prefs.edit().putString(KEY_HOME_DELETING, HomeOrder.formatDeleting(value)).apply()

    /** The profile's name (Settings → Profile; ui/Profile.kt); empty until it's given one. */
    var profileName: String
        get() = prefs.getString(KEY_PROFILE_NAME, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_PROFILE_NAME, value.trim()).apply()

    /** The emoji on the profile's disc, in the pill at the top right of Home: one of Profile.EMOJIS. */
    var profileEmoji: String
        get() = prefs.getString(KEY_PROFILE_EMOJI, null)?.takeIf { it in Profile.EMOJIS } ?: Profile.EMOJIS.first()
        set(value) = prefs.edit().putString(KEY_PROFILE_EMOJI, value).apply()

    /** The disc's colour behind the emoji: one of Profile.COLOURS, by its key. */
    var profileColour: String
        get() = prefs.getString(KEY_PROFILE_COLOUR, null)?.takeIf { key -> Profile.COLOURS.any { it.key == key } } ?: Profile.COLOURS.first().key
        set(value) = prefs.edit().putString(KEY_PROFILE_COLOUR, value).apply()

    /** How the pill tells the time: as the TV is set, or 12- or 24-hour whatever it says. */
    var profileClock: Profile.Clock
        get() = runCatching { Profile.Clock.valueOf(prefs.getString(KEY_PROFILE_CLOCK, null)!!) }.getOrDefault(Profile.Clock.TV)
        set(value) = prefs.edit().putString(KEY_PROFILE_CLOCK, value.name).apply()

    private companion object {
        const val DEFAULT_NAME = "Mango Screen Cast For macOS/iOS"
        const val KEY_ID = "device_id"
        const val KEY_NAME = "tv_name"
        const val KEY_RESOLUTION = "mirror_resolution"
        const val KEY_FRAME_RATE = "frame_rate"
        const val KEY_FRAME_RATE_120_DEFAULT = "frame_rate_120_default"
        const val KEY_LATENCY = "latency_mode"
        const val KEY_SOUND = "sound"
        const val KEY_FILL_WIDE = "fill_wide"
        const val KEY_WIDE = "wide_pictures"
        const val KEY_STATS = "show_stats"
        const val KEY_REBUILT_MENUS = "rebuilt_tv_menus"
        const val KEY_PICTURE_LOCK = "picture_lock"
        const val KEY_BACKGROUND = "background"
        const val KEY_UPDATES = "updates"
        const val KEY_UPDATE_CHECK = "update_check"
        const val KEY_REOPEN = "reopen_after_update"
        const val KEY_HOME_ORDER = "home_order"
        const val KEY_HOME_DELETED = "home_deleted"
        const val KEY_HOME_DELETING = "home_deleting"
        const val KEY_PROFILE_NAME = "profile_name"
        const val KEY_PROFILE_EMOJI = "profile_emoji"
        const val KEY_PROFILE_COLOUR = "profile_colour"
        const val KEY_PROFILE_CLOCK = "profile_clock"
    }
}
