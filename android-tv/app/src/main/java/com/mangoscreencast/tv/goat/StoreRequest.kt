package com.mangoscreencast.tv.goat

import android.os.SystemClock
import android.util.Log
import org.json.JSONObject
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * A game the Moonlight page asked GOAT to open in its store (the Xbox app, or Steam), held here for GOAT to collect.
 *
 * GOAT's firewall lets in only Sunshine, so nothing on the TV can reach it with a request. Instead the page starts
 * GOAT's Store app in Moonlight (MoonlightActivity, Mango.store), and that app's prep-cmd on GOAT (tv-tiles.ps1
 * -Tile Store) asks the TV it's streaming to, http://<the TV>:47130/goat/store-request, which game to open before
 * the stream starts. The answer is the last request, for three minutes after it was made; nothing else is served,
 * and nothing is taken in.
 */
object StoreRequest {
    const val PORT = 47130
    private const val TAG = "MangoStore"
    private const val PATH = "/goat/store-request"
    private const val FRESH_MS = 180_000L

    @Volatile
    private var json: String? = null
    @Volatile
    private var at = 0L
    private var server: ServerSocket? = null

    /** Holds `kind` (xbox, steam-install or steam-store), `id` (its store's ID for it) and its name, and answers for it. */
    fun put(kind: String, id: String, name: String) {
        json = JSONObject().put("kind", kind).put("id", id).put("name", name).toString()
        at = SystemClock.elapsedRealtime()
        serve()
    }

    @Synchronized
    private fun serve() {
        if (server != null) return
        val socket = try {
            ServerSocket(PORT)
        } catch (e: IOException) {
            Log.w(TAG, "can't listen on $PORT: $e")
            return
        }
        server = socket
        thread(name = "StoreRequest", isDaemon = true) {
            while (true) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    break
                }
                try {
                    client.use(::answer)
                } catch (e: Exception) {
                    Log.d(TAG, "an asking failed: $e")
                }
            }
        }
    }

    private fun answer(client: Socket) {
        client.soTimeout = 3000
        val reader = client.getInputStream().bufferedReader()
        val path = reader.readLine()?.split(' ')?.getOrNull(1) ?: return
        // The rest of the asking (its headers) is read, so closing doesn't cut the answer off.
        var lines = 0
        while (lines++ < 64) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
        }
        val body = json?.takeIf { path.substringBefore('?') == PATH && SystemClock.elapsedRealtime() - at < FRESH_MS }
        val bytes = (body ?: "").toByteArray()
        val head = if (body != null) "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" else "HTTP/1.1 404 Not Found\r\n"
        client.getOutputStream().apply {
            write((head + "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
            write(bytes)
            flush()
        }
        Log.i(TAG, "${client.inetAddress.hostAddress} asked for $path: ${if (body != null) body else "nothing to give"}")
    }
}
