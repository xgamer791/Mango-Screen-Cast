package com.mangoscreencast.tv.picture

import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Runs in the TV's own shell (app_process, uid 2000), not in Mango's app. The TV's picture settings are kept by
 * Hisense's AV service (vendor.vt.hs_av_service), which only the TV's own apps and its shell may call: its
 * SELinux rules let the shell find it and call it, and it call the shell back. Mango's line to the shell
 * (TvShell, PictureShell) starts this with Hisense's client library (com.hsp.rod, one of the TV's shared
 * libraries) on the boot class path, where its native half may load what it needs:
 *
 *   BOOTCLASSPATH=$BOOTCLASSPATH:/system/framework/com.hsp.rod.jar CLASSPATH=<Mango's APK> \
 *       app_process /system/bin com.mangoscreencast.tv.picture.PictureHelper read
 *
 * The library is reached by reflection, as Mango is built without it. A call is a capability's name
 * ("getBrightness.vt_hs_av_service") and its arguments as an Archive, which for one number is 4 then the
 * number (little-endian ints); the answer to a get is the same. Hisense's library only runs once it's been told
 * what's to be called (subscribe), and with no broker to find the service by (the shell may not call Hisense's
 * "ocean"), it calls the service at its own address.
 *
 *   read                 every setting as it is: {"signal": {...}, "values": {"PictureMode": 0, ...}}
 *   write <base64 json>  sets the settings in it that differ, picture mode first; answers as read does after,
 *                        with "failed": the settings that didn't take
 *   watch <base64 json>  holds the settings in it (Picture Lock), or with {} the settings as they are: any that
 *                        changes is put back. Lines on stdin: "pause" (let them be), "adopt" (hold them as they
 *                        are now), "hold <base64 json>", "quit". It says {"held": ...} each time what's held
 *                        is taken from the TV, and {"moved": ...} each time something is put back.
 *   call <cap> [number]  one call, its return code and answer as they are
 */
object PictureHelper {
    private const val PROVIDER = ".vt_hs_av_service"

    /** Mango's name to Hisense's library, which won't run without one (any will do: with no broker it isn't checked). */
    private const val TOKEN = "MANGOPICTURE0000000000000000000A"
    private const val UPDATE = 3
    private const val TIMEOUT_MS = 2000

    /**
     * The settings that are saved and held, each read with get<Name> and set with set<Name>. Picture mode, and
     * whether settings go to every source, come first: what the rest are set to belongs to the mode.
     */
    val SETTINGS = listOf(
        "PictureSettingsToAllSource", "PictureMode",
        "BacklightPercent", "Brightness", "Contrast", "Saturation", "Tint", "Sharpness", "ColorTemperature",
        "LocalDimming", "DynamicBacklight", "ActiveContrast", "Memc", "MemcJudderReduction", "MemcBlurReduction",
        "MotionClearnessEnable", "NoiseReduction", "MpegNoiseReduction", "GammaAdjustment", "ColorSpace",
        "HdmiDynamicRange", "LowBlueLight", "LightSensorEnable", "LightSensorMin", "EnergySavingEnable",
        "AutoWhiteBalance", "AutoColorTempEnable", "EnhancedViewingAngleEnable", "WhiteLevel", "BlackLevel",
        "DynamicToneMappingEnable", "DarkDetail", "GradientSmooth", "SuperResolution", "Peaking",
        "FilmmakerDetectionEnable", "AIPQDetectSwitch",
        "WhiteBalanceGainRed", "WhiteBalanceGainGreen", "WhiteBalanceGainBlue",
        "WhiteBalanceOffsetRed", "WhiteBalanceOffsetGreen", "WhiteBalanceOffsetBlue",
        "MultiPointWhiteBalanceEnable",
    )

    /** Settings with one value per colour or level: which one is meant is chosen first, with set<selector>. */
    class Group(val selector: String, val values: List<String>, val levels: () -> IntRange)

    private val GROUPS = listOf(
        // Red, Green, Blue, Yellow, Cyan, Magenta, Flesh tone (Hisense's Color Tuner).
        Group("ColorTunerColor", listOf("ColorTunerHue", "ColorTunerSaturation", "ColorTunerBrightness")) { 0..6 },
        // 20-point white balance: 5% to 100%, as levels 0 to 19.
        Group("MultiPointWhiteBalanceLevel", listOf("MultiPointWhiteBalanceRed", "MultiPointWhiteBalanceGreen", "MultiPointWhiteBalanceBlue")) { 0..19 },
        Group("GammaCalibrationLevel", listOf("GammaCalibrationGain")) {
            val low = get("GammaCalibrationLevelMin")
            val high = get("GammaCalibrationLevelMax")
            if (low == null || high == null || high < low || high - low > 40) IntRange.EMPTY else low..high
        },
    )

    /** What kind of picture is coming in: each kind (SDR, HDR10, HDR10+, Dolby Vision) has its own picture modes. */
    private val SIGNAL = listOf("isHDR", "isHDR10Plus", "isDolby", "isGame")

    private lateinit var rod: Class<*>
    private lateinit var buffer: Class<*>

    @JvmStatic
    fun main(args: Array<String>) {
        var token = TOKEN
        val rest = ArrayList<String>()
        var i = 0
        while (i < args.size) {
            if (args[i] == "-t" && i + 1 < args.size) token = args[++i] else rest += args[i]
            i++
        }
        try {
            start(token)
            when (rest.firstOrNull()) {
                "read" -> println(reading(readAll()))
                "write" -> {
                    val wanted = JSONObject(String(Base64.decode(rest[1], Base64.DEFAULT))).let { it.optJSONObject("values") ?: it }
                    val failed = write(wanted)
                    println(reading(readAll()).put("failed", org.json.JSONArray(failed)))
                }
                "watch" -> watch(JSONObject(String(Base64.decode(rest[1], Base64.DEFAULT))).let { it.optJSONObject("values") ?: it })
                "call" -> {
                    val (ret, bytes) = call(rest[1], rest.getOrNull(2)?.toIntOrNull())
                    println("${rest[1]} ret=$ret bytes=[${bytes.joinToString(" ") { "%02x".format(it) }}] value=${valueOf(ret, bytes)}")
                }
                else -> println("usage: read | write <base64 json> | watch <base64 json> | call <cap> [number]")
            }
        } catch (e: Throwable) {
            println(JSONObject().put("error", "${e.javaClass.simpleName}: ${e.message ?: e.cause?.message}"))
        }
        System.out.flush()
        System.exit(0)
    }

    // ---- Hisense's library ----

    private fun start(token: String) {
        rod = Class.forName("com.hsp.rod.Rod")
        buffer = Class.forName("com.hsp.rod.HSPBuffer")
        val listener = Class.forName("com.hsp.rod.IRodListener")
        rod.getMethod("commonInterface", String::class.java, String::class.java, Int::class.java, Int::class.java, buffer)
            .invoke(null, "hsp.opt.v1", "", 0, 0, null)
        // Everything this may call, by name, as Hisense's own apps tell the library before it runs.
        val names = LinkedHashSet<String>()
        for (name in SETTINGS) {
            names += "get$name"
            names += "set$name"
        }
        for (group in GROUPS) {
            names += "set${group.selector}"
            names += "get${group.selector}"
            for (name in group.values) {
                names += "get$name"
                names += "set$name"
            }
        }
        names += listOf("getGammaCalibrationLevelMin", "getGammaCalibrationLevelMax")
        names += SIGNAL
        rod.getMethod("subscribe", Array<String>::class.java, Boolean::class.java).invoke(null, names.toTypedArray(), true)
        rod.getMethod("run", String::class.java, listener).invoke(null, token, listener.getConstructor().newInstance())
    }

    /** The service's answer to `cap` with one number or none: its return code and the bytes it sent. */
    private fun call(cap: String, arg: Int?): Pair<Int, ByteArray> {
        val bytes = if (arg == null) ByteArray(0) else int(4) + int(arg)
        val param = buffer.getConstructor(ByteArray::class.java, Int::class.java).newInstance(bytes, bytes.size)
        val name = if (cap.contains('.')) cap else cap + PROVIDER
        val got = rod.getMethod("call", Int::class.java, String::class.java, buffer, Int::class.java)
            .invoke(null, UPDATE, name, param, TIMEOUT_MS) ?: return -100 to ByteArray(0)
        val ret = buffer.getMethod("getRetCode").invoke(got) as Int
        val out = buffer.getMethod("getBytes").invoke(got) as ByteArray?
        val length = buffer.getMethod("getLength").invoke(got) as Int
        return ret to (out?.copyOf(length.coerceIn(0, out.size)) ?: ByteArray(0))
    }

    /** The number in an answer: 4, then the number; null when the call failed or said something else. */
    private fun valueOf(ret: Int, bytes: ByteArray): Int? =
        if (ret == 0 && bytes.size >= 8 && readInt(bytes, 0) == 4) readInt(bytes, 4) else null

    private fun get(name: String): Int? {
        val (ret, bytes) = call("get$name", null)
        return valueOf(ret, bytes)
    }

    /** Sets `name` to `value`: whether the call went through (what it did is read back after). */
    private fun set(name: String, value: Int): Boolean = call("set$name", value).first == 0

    // ---- Reading and writing ----

    private fun key(name: String, level: Int) = "$name@$level"

    private fun signal(): JSONObject {
        val out = JSONObject()
        for (name in SIGNAL) {
            val (ret, bytes) = call(name, null)
            valueOf(ret, bytes)?.let { out.put(name, it) }
        }
        return out
    }

    private fun readScalars(into: JSONObject = JSONObject()): JSONObject {
        for (name in SETTINGS) get(name)?.let { into.put(name, it) }
        return into
    }

    private fun readGroups(into: JSONObject) {
        for (group in GROUPS) {
            val was = get(group.selector)
            val levels = group.levels()
            if (levels.isEmpty()) continue
            for (level in levels) {
                if (!set(group.selector, level)) continue
                for (name in group.values) get(name)?.let { into.put(key(name, level), it) }
            }
            if (was != null) set(group.selector, was)
        }
    }

    private fun readAll(): JSONObject = readScalars().also { readGroups(it) }

    private fun reading(values: JSONObject) = JSONObject().put("signal", signal()).put("values", values)

    /**
     * Sets what in `wanted` differs from how it is, picture mode first, and reads it all back: the names of the
     * settings that aren't as wanted after.
     */
    private fun write(wanted: JSONObject): List<String> {
        var now = readScalars()
        for (first in listOf("PictureSettingsToAllSource", "PictureMode")) {
            if (!wanted.has(first)) continue
            val value = wanted.getInt(first)
            if (now.optInt(first, Int.MIN_VALUE) != value) {
                set(first, value)
                // A mode has settings of its own: what's there to change is read again.
                now = readScalars()
            }
        }
        for (name in SETTINGS.drop(2)) {
            if (!wanted.has(name) || !now.has(name)) continue
            val value = wanted.getInt(name)
            if (now.getInt(name) != value) set(name, value)
        }
        for (group in GROUPS) {
            val levels = group.levels()
            if (levels.isEmpty() || group.values.none { name -> levels.any { wanted.has(key(name, it)) } }) continue
            val was = get(group.selector)
            for (level in levels) {
                val here = group.values.filter { wanted.has(key(it, level)) }
                if (here.isEmpty() || !set(group.selector, level)) continue
                for (name in here) {
                    val value = wanted.getInt(key(name, level))
                    if (get(name) != value) set(name, value)
                }
            }
            if (was != null) set(group.selector, was)
        }
        val after = readScalars()
        if (GROUPS.any { group -> group.values.any { name -> wanted.keys().asSequence().any { it.startsWith("$name@") } } }) readGroups(after)
        return wanted.keys().asSequence().filter { after.has(it) && after.get(it) != wanted.get(it) }.toList()
    }

    // ---- Picture Lock ----

    /**
     * Holds `held` until told otherwise on stdin: every five seconds the settings are read, and any that has moved
     * from what's held is put back (a line on stdout says which). "pause" lets them be (Chris is changing them in
     * the TV's menu), "hold <base64 json>" holds new ones (what he left them at), "resume" holds on again.
     * Settings of a colour or level are looked at every five minutes, as they're many (and the TV logs every call).
     */
    private fun watch(start: JSONObject) {
        var held = if (start.length() == 0) adopted() else start
        val paused = AtomicBoolean(false)
        val adopt = AtomicBoolean(false)
        val quit = AtomicBoolean(false)
        val next = AtomicReference<JSONObject?>(null)
        Thread {
            val input = BufferedReader(InputStreamReader(System.`in`))
            while (!quit.get()) {
                val line = try {
                    input.readLine()
                } catch (_: Exception) {
                    null
                } ?: break
                val words = line.trim().split(' ', limit = 2)
                when (words[0]) {
                    "pause" -> paused.set(true)
                    "resume" -> paused.set(false)
                    "adopt" -> {
                        adopt.set(true)
                        paused.set(false)
                    }
                    "hold" -> words.getOrNull(1)?.let {
                        next.set(JSONObject(String(Base64.decode(it, Base64.DEFAULT))).let { j -> j.optJSONObject("values") ?: j })
                        paused.set(false)
                    }
                    "quit" -> quit.set(true)
                }
            }
            // Mango's line to the shell is gone: so is the lock.
            quit.set(true)
        }.apply { isDaemon = true }.start()
        println(JSONObject().put("watching", held.length()))
        System.out.flush()
        var turn = 0
        // Settings the TV wouldn't take back (a picture mode this kind of picture hasn't), and the kind of picture
        // then: they're left until it changes, rather than asked for again every few seconds.
        var stuck = emptySet<String>()
        var stuckOn = ""
        while (!quit.get()) {
            next.getAndSet(null)?.let {
                held = it
                stuck = emptySet()
            }
            if (adopt.getAndSet(false)) {
                held = adopted()
                stuck = emptySet()
            }
            if (!paused.get()) {
                val now = readScalars()
                if (turn % 60 == 0) readGroups(now)
                val moved = JSONObject()
                for (name in held.keys()) {
                    if (now.has(name) && now.get(name) != held.get(name)) moved.put(name, JSONObject().put("from", held.get(name)).put("to", now.get(name)))
                }
                if (moved.length() > 0 && !paused.get()) {
                    val kind = signal()
                    if (kind.toString() != stuckOn) stuck = emptySet()
                    val names = moved.keys().asSequence().filter { it !in stuck }.toList()
                    if (names.isNotEmpty()) {
                        // Picture mode first: the rest belong to it.
                        val failed = write(JSONObject().apply { for (name in names) put(name, held.get(name)) })
                        stuck = stuck + failed
                        stuckOn = kind.toString()
                        println(JSONObject().put("moved", moved).put("signal", kind).put("failed", org.json.JSONArray(failed)))
                        System.out.flush()
                    }
                }
            }
            turn++
            Thread.sleep(WATCH_MS)
        }
    }

    /** The settings as they are now, said on stdout as what's held. */
    private fun adopted(): JSONObject {
        val now = readAll()
        println(JSONObject().put("held", now))
        System.out.flush()
        return now
    }

    private const val WATCH_MS = 5000L

    private fun int(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    private fun readInt(b: ByteArray, at: Int) =
        (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8) or ((b[at + 2].toInt() and 0xff) shl 16) or
            ((b[at + 3].toInt() and 0xff) shl 24)
}
