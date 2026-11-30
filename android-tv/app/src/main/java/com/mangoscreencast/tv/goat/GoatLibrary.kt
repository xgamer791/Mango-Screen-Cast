package com.mangoscreencast.tv.goat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import com.mangoscreencast.tv.apps.AppLauncher
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet6Address
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * The games on GOAT, the gaming PC the Asus ROG tile streams from, for the Moonlight page (MoonlightActivity).
 *
 * GOAT publishes them itself (publish-library.mjs there): library.json, and each game's pictures beside it, in
 * Sunshine's web folder, which Sunshine serves to the home network without signing in. Mango finds GOAT the way
 * Moonlight does, by Sunshine's Bonjour name (_nvstream._tcp), and keeps a copy here, so the page opens at once and
 * still works while GOAT is asleep (Moonlight wakes it). A game starts in Moonlight, by its Sunshine app ID.
 */
object GoatLibrary {
    data class Game(
        val key: String,
        val name: String,
        /** Sunshine's ID for the game, which Moonlight starts it by. */
        val appId: String,
        /** Its pictures, as files in the library's folder: the cover, and any others GOAT made of it. */
        val pictures: List<String>,
    )

    /** `storeAppId`: Sunshine's ID for GOAT's Store app, which opens a store's game there (StoreRequest), if GOAT has it. */
    data class Library(val host: String, val uuid: String, val games: List<Game>, val storeAppId: String? = null)

    private const val TAG = "MangoGoat"
    private const val SERVICE_TYPE = "_nvstream._tcp"
    private const val WEB_PORT = 47990
    private const val INFO_PORT = 47989
    private const val PATH = "/assets/goat-library/"
    private const val PREFS = "goat"
    private const val PLAYED = "played:"
    /** Moonlight's screens keep its first name whatever its build is installed as (AppLauncher.MOONLIGHT_PACKAGES). */
    private const val TRAMPOLINE = "com.limelight.ShortcutTrampoline"
    private val PICTURES = listOf("cover", "hero", "wide", "amb")
    private val NAME = Regex("[A-Za-z0-9._-]+")

    private fun dir(context: Context) = File(context.filesDir, "goat").apply { mkdirs() }

    /** The library as GOAT last sent it, word for word; the page reads it as it is. */
    fun file(context: Context): File = File(dir(context), "library.json")

    /** A picture of the library kept on the TV, or null if there's none by that name. */
    fun art(context: Context, name: String): File? =
        if (isName(name)) File(dir(context), name).takeIf { it.isFile } else null

    /** The library as last fetched, if it ever was. */
    fun cached(context: Context): Library? =
        file(context).takeIf { it.isFile }?.let { runCatching { parse(it.readText()) }.getOrNull() }

    fun parse(json: String): Library {
        val o = JSONObject(json)
        val list = o.getJSONArray("games")
        val games = (0 until list.length()).map { i ->
            val g = list.getJSONObject(i)
            Game(
                key = g.getString("key"),
                name = g.getString("name"),
                appId = g.getString("appId"),
                pictures = PICTURES.mapNotNull { g.optString(it).ifEmpty { null } }.map(::safe),
            )
        }
        val store = o.optJSONObject("store")?.optString("appId")?.takeIf { it.matches(Regex("[0-9]{1,10}")) }
        return Library(o.getString("host"), o.getString("uuid"), games, store)
    }

    /** Only a name, so it never leaves the library's folder. */
    private fun isName(name: String) = name.matches(NAME) && !name.startsWith(".")

    private fun safe(name: String): String {
        if (!isName(name)) throw IOException("bad file name: $name")
        return name
    }

    /**
     * Fetches the library from GOAT, and any pictures the TV doesn't have yet, and keeps them, dropping pictures no
     * game uses any more. Null if GOAT can't be reached. Slow: off the main thread. One asking at a time.
     */
    @Synchronized
    fun refresh(context: Context): Library? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Where GOAT was last time first: no looking needed unless its address changed.
        val last = prefs.getString("host", null)
        last?.let { host -> tryFetch(context, host)?.let { return it } }
        for (host in discover(context)) {
            if (host == last) continue
            tryFetch(context, host)?.let {
                prefs.edit().putString("host", host).apply()
                return it
            }
        }
        return null
    }

    private fun tryFetch(context: Context, host: String): Library? = try {
        fetch(context, host)
    } catch (e: Exception) {
        Log.i(TAG, "GOAT's games not at $host: ${e.message}")
        null
    }

    private fun fetch(context: Context, host: String): Library {
        val trust = Trust(context, serverId(host))
        val text = get(host, "library.json", trust).toString(Charsets.UTF_8)
        val library = runCatching { parse(text) }.getOrElse { throw IOException("unreadable library", it) }
        trust.keep()
        val folder = dir(context)
        val wanted = library.games.flatMap { it.pictures }.toSet()
        for (name in wanted) {
            val file = File(folder, name)
            if (file.isFile) continue
            val part = File(folder, "$name.part")
            part.writeBytes(get(host, name, trust))
            if (!part.renameTo(file)) throw IOException("couldn't keep $name")
        }
        val json = File(folder, "library.json.part")
        json.writeText(text)
        val kept = file(context)
        if (!json.renameTo(kept)) {
            kept.delete()
            if (!json.renameTo(kept)) throw IOException("couldn't keep the library")
        }
        folder.listFiles()?.filter { it.name != "library.json" && it.name !in wanted }?.forEach { it.delete() }
        return library
    }

    private fun get(host: String, name: String, trust: Trust): ByteArray {
        val conn = URL("https", host, WEB_PORT, PATH + name).openConnection() as HttpsURLConnection
        conn.sslSocketFactory = trust.factory
        conn.hostnameVerifier = trust.verifier
        conn.connectTimeout = 4000
        conn.readTimeout = 15000
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode} for $name")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    /** Sunshine's own ID for the computer at `host` (its uniqueid), asked over plain HTTP, as Moonlight does first. */
    private fun serverId(host: String): String? = try {
        val conn = URL("http", host, INFO_PORT, "/serverinfo").openConnection() as HttpURLConnection
        conn.connectTimeout = 4000
        conn.readTimeout = 6000
        try {
            val xml = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            Regex("<uniqueid>([^<]+)</uniqueid>").find(xml)?.groupValues?.get(1)
        } finally {
            conn.disconnect()
        }
    } catch (e: IOException) {
        null
    }

    /**
     * Sunshine's web server signs its own certificate, so no authority vouches for it. Mango trusts the one it first
     * saw from this Sunshine (by its uniqueid; a reinstall makes a new one), and after that only that one.
     */
    private class Trust(context: Context, serverId: String?) {
        private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        private val key = "cert:${serverId ?: "unknown"}"
        private val known = prefs.getString(key, null)
        @Volatile
        private var seen: String? = null

        private val manager = object : X509TrustManager {
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val print = fingerprint(chain.firstOrNull() ?: throw CertificateException("no certificate"))
                if (known != null && known != print) throw CertificateException("not the certificate GOAT showed before")
                seen = print
            }

            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
                throw CertificateException("not a server")

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val factory = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(manager), SecureRandom()) }.socketFactory!!

        /** The certificate names Sunshine, not an address; what's checked is that it's the one trusted above. */
        val verifier = javax.net.ssl.HostnameVerifier { _, session ->
            val cert = runCatching { session.peerCertificates.firstOrNull() as? X509Certificate }.getOrNull()
            cert != null && fingerprint(cert) == seen
        }

        /** Trusts the certificate from now on, once it has served a library. */
        fun keep() {
            if (known == null) seen?.let { prefs.edit().putString(key, it).apply() }
        }

        private fun fingerprint(cert: X509Certificate) =
            MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /**
     * The addresses of the Sunshine computers on the network, by their Bonjour name: looks for up to `waitMs`, or
     * until a second has gone by with nothing new after the first is found.
     */
    private fun discover(context: Context, waitMs: Long = 5000): List<String> {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return emptyList()
        val found = LinkedBlockingQueue<NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                found.add(info)
            }
            override fun onServiceLost(info: NsdServiceInfo) {}
        }
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: RuntimeException) {
            Log.w(TAG, "discovery failed", e)
            return emptyList()
        }
        val hosts = mutableListOf<String>()
        try {
            val until = System.currentTimeMillis() + waitMs
            while (true) {
                val left = until - System.currentTimeMillis()
                if (left <= 0) break
                val info = found.poll(if (hosts.isEmpty()) left else minOf(left, 1000), TimeUnit.MILLISECONDS) ?: break
                resolve(nsd, info)?.let { if (it !in hosts) hosts += it }
            }
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        return hosts
    }

    /** The address a found service is at (one at a time, as NsdManager resolves), or null. */
    private fun resolve(nsd: NsdManager, info: NsdServiceInfo): String? {
        val result = LinkedBlockingQueue<Result<String>>()
        try {
            @Suppress("DEPRECATION")
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    result.add(Result.failure(IOException("resolve failed: $errorCode")))
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    // IPv4 only: an IPv6 link-local address needs its interface named to be reached.
                    @Suppress("DEPRECATION")
                    val address = info.host?.takeIf { it !is Inet6Address }?.hostAddress
                    result.add(if (address == null) Result.failure(IOException("no IPv4 address")) else Result.success(address))
                }
            })
        } catch (e: RuntimeException) {
            return null
        }
        return result.poll(3, TimeUnit.SECONDS)?.getOrNull()
    }

    /**
     * Starts `game` on GOAT in Moonlight, as a Moonlight shortcut to a game does (its ShortcutTrampoline): straight
     * into the stream, Moonlight's own screens skipped. Moonlight's task starts afresh, so quitting the game comes
     * back to the page that started it, not to Moonlight's lists. HDR is offered as Sunshine offers it; Moonlight's
     * own HDR setting decides. False if the TV has no Moonlight.
     */
    fun play(context: Context, library: Library, game: Game): Boolean {
        if (!launch(context, library, game.appId, game.name)) return false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(PLAYED + game.key, System.currentTimeMillis() / 1000).apply()
        return true
    }

    /** Starts Sunshine's app `appId` on GOAT in Moonlight, straight into the stream (a game, or GOAT's Store). */
    fun launch(context: Context, library: Library, appId: String, appName: String): Boolean {
        for (moonlight in AppLauncher.MOONLIGHT_PACKAGES) {
            val intent = Intent(Intent.ACTION_DEFAULT)
                .setClassName(moonlight, TRAMPOLINE)
                .putExtra("UUID", library.uuid)
                .putExtra("Name", library.host)
                .putExtra("AppId", appId)
                .putExtra("AppName", appName)
                .putExtra("HDR", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            try {
                context.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Not this build of Moonlight: the next.
            } catch (_: SecurityException) {
            }
        }
        return false
    }

    /** When each game was last started from this TV, in seconds, by its key. GOAT knows only of those it saw start. */
    fun played(context: Context): Map<String, Long> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
            .filter { (k, v) -> k.startsWith(PLAYED) && v is Long }
            .map { (k, v) -> k.removePrefix(PLAYED) to v as Long }
            .toMap()
}
