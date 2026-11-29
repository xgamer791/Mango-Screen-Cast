package com.mangoscreencast.tv.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.text.format.Formatter
import android.view.inputmethod.InputMethodManager
import java.net.Inet4Address

/**
 * The TV's own settings that Settings (SettingsActivity) shows and changes on pages of its own, on the
 * glass, instead of opening the TV's screen for them: the ones an app may read, and may change once it
 * holds WRITE_SECURE_SETTINGS (granted over adb, as it is for Mango's line to the TV's shell). They're
 * the same global and secure settings the TV's own Developer options, Date & time and Keyboard screens
 * change, and the system acts on them as it does there.
 */
internal object TvSystem {
    /** Wireless debugging, and whether apps installed over adb are checked: global settings without a public name. */
    const val ADB_WIFI = "adb_wifi_enabled"
    const val VERIFY_ADB_INSTALLS = "verifier_verify_adb_installs"

    /** Stay awake is "on any power": mains, USB and wireless (BatteryManager's BATTERY_PLUGGED_*), as the TV's own switch sets it. */
    const val AWAKE_ON_ANY_POWER = 7

    /** The animation scales the TV's own screen offers: off, then these times as long. */
    val SCALES = listOf(0f, 0.5f, 1f, 1.5f, 2f, 5f, 10f)

    /** Whether Mango may change the TV's settings. Without that, Settings opens the TV's own screens for them. */
    fun canChange(context: Context) =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Whether a global setting that's 0 or 1 is on. */
    fun on(context: Context, key: String): Boolean = Settings.Global.getInt(context.contentResolver, key, 0) != 0

    /** Turns a global setting that's 0 or 1 on or off; false if the TV wouldn't have it. */
    fun turn(context: Context, key: String, on: Boolean): Boolean =
        put { Settings.Global.putInt(context.contentResolver, key, if (on) 1 else 0) }

    fun staysAwake(context: Context): Boolean = on(context, Settings.Global.STAY_ON_WHILE_PLUGGED_IN)

    fun stayAwake(context: Context, on: Boolean): Boolean =
        put { Settings.Global.putInt(context.contentResolver, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, if (on) AWAKE_ON_ANY_POWER else 0) }

    /** An animation scale (Settings.Global.WINDOW_ANIMATION_SCALE and its two fellows): 1 unless it's been set. */
    fun scale(context: Context, key: String): Float = Settings.Global.getFloat(context.contentResolver, key, 1f)

    fun setScale(context: Context, key: String, scale: Float): Boolean =
        put { Settings.Global.putFloat(context.contentResolver, key, scale) }

    /** A scale as a row says it: "Off", "0.5×", "1×". */
    fun scaleName(scale: Float, off: String): String = when {
        scale == 0f -> off
        scale == scale.toInt().toFloat() -> "${scale.toInt()}×"
        else -> "$scale×"
    }

    /** A keyboard the TV has turned on: its id, and its name as the TV shows it. */
    data class Keyboard(val id: String, val name: String)

    /** The keyboards to choose between: the ones turned on that can be typed on (not the one that only listens). */
    fun keyboards(context: Context): List<Keyboard> = try {
        val manager = context.getSystemService(InputMethodManager::class.java)
        manager?.enabledInputMethodList.orEmpty()
            .filterNot { ime -> ime.subtypeCount > 0 && (0 until ime.subtypeCount).all { ime.getSubtypeAt(it).mode == "voice" } }
            .map { Keyboard(it.id, it.loadLabel(context.packageManager).toString()) }
    } catch (_: RuntimeException) {
        emptyList()
    }

    /** The keyboard that comes up now: its id. */
    fun keyboard(context: Context): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()

    fun setKeyboard(context: Context, id: String): Boolean =
        put { Settings.Secure.putString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, id) }

    /** The TV's own storage, in bytes. */
    class Storage(val total: Long, val free: Long) {
        val used: Long get() = (total - free).coerceAtLeast(0)
    }

    fun storage(): Storage = try {
        val data = StatFs(Environment.getDataDirectory().path)
        Storage(data.totalBytes, data.availableBytes)
    } catch (_: RuntimeException) {
        Storage(0, 0)
    }

    /** Bytes as the TV says them: "12 GB". */
    fun size(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

    /** The TV's address on the network it's using (IPv4), or null if it isn't on one. */
    fun address(context: Context): String? = try {
        val network = context.getSystemService(ConnectivityManager::class.java)
        network?.getLinkProperties(network.activeNetwork)?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    } catch (_: RuntimeException) {
        null
    }

    /** A change the TV may refuse (the permission's gone, or it won't have the value): false then. */
    private inline fun put(change: () -> Boolean): Boolean = try {
        change()
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}
