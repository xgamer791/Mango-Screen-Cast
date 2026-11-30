package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.util.Base64
import com.mangoscreencast.tv.BuildConfig
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Mango signed in to Chris's ecobee account, as ecobee's own website signs in (ecobee no longer gives developers
 * keys; Home Assistant signs in this way since 2026.3): ecobee's login pages (Auth0, auth.ecobee.com) are walked
 * as a browser would, his email, then his password, then a code if his account asks for one, and the code they
 * end in is exchanged (with PKCE) for an access token and a refresh token. Only the tokens are kept on the TV,
 * never the password; the refresh token gets a new access token each hour. If ecobee stops taking it (Chris
 * changed his password, or signed Mango out on ecobee.com), Mango is signed out and the widget asks again.
 * Everything here is network work: call it off the main thread.
 */
class EcobeeAuth(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val signedIn: Boolean get() = prefs.getString(REFRESH, null) != null

    /** The account's email, as it was signed in with. */
    val email: String? get() = prefs.getString(EMAIL, null)

    fun signOut() {
        prefs.edit().clear().apply()
    }

    /** Where signing in got to. */
    sealed class Step {
        /** Signed in. */
        object Done : Step()

        /** The account asks for a code (sent by text or email, or from an authenticator app); [verify] it. */
        class Code(internal val url: String, internal val state: String, internal val verifier: String, internal val cookies: Map<String, String>, val sentBy: String) : Step()

        /** It didn't work: why, in words for the page. */
        class Failed(val words: String) : Step()
    }

    /** Signs in with [email] and [password]. */
    fun signIn(email: String, password: String): Step {
        return try {
            walkIn(email, password)
        } catch (e: Exception) {
            Step.Failed(trouble(e))
        }
    }

    private fun walkIn(email: String, password: String): Step {
        val web = Web()
        val verifier = token(64)
        val challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()), B64)
        val start = web.walk(web.ask("$AUTH/authorize?" + form(
            "response_type" to "code",
            "client_id" to CLIENT_ID,
            "redirect_uri" to REDIRECT,
            "audience" to AUDIENCE,
            "scope" to SCOPE,
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
        )))
        if ("/u/login/identifier" !in start.url) throw IOException("ecobee's sign-in page moved (${start.url})")
        val named = web.walk(web.ask(start.url, form("state" to state(start.url), "username" to email)))
        when {
            "/u/login/password" in named.url -> Unit
            "captcha" in named.body.lowercase() -> return Step.Failed(CAPTCHA)
            else -> return Step.Failed("ecobee didn't take that email. Check it and try again.")
        }
        val passed = web.walk(web.ask(named.url, form("state" to state(named.url), "username" to email, "password" to password)))
        return landed(web, passed, verifier, email)
    }

    /** Sends the [code] the account asked for. */
    fun verify(step: Step.Code, code: String): Step {
        return try {
            val web = Web()
            web.cookies.putAll(step.cookies)
            val answer = web.ask(step.url, form("state" to step.state, "code" to code.trim(), "action" to "default"))
            if (answer.code == 400) {
                Step.Failed(WRONG_CODE)
            } else {
                val passed = web.walk(answer)
                if ("/u/mfa-" in passed.url && passed.leaving == null) Step.Failed(WRONG_CODE) else landed(web, passed, step.verifier, email = null)
            }
        } catch (e: Exception) {
            Step.Failed(trouble(e))
        }
    }

    /** Where ecobee's pages sent Mango after the password or the code. */
    private fun landed(web: Web, page: Web.Answer, verifier: String, email: String?): Step {
        page.leaving?.let { callback ->
            val code = query(callback, "code") ?: return Step.Failed("ecobee didn't finish signing in. Try again.")
            exchange(code, verifier)
            if (email != null) prefs.edit().putString(EMAIL, email).apply()
            return Step.Done
        }
        val url = page.url
        return when {
            "/u/mfa-" in url && "name=\"code\"" in page.body -> {
                val by = when {
                    "sms" in url -> "text message"
                    "email" in url -> "email"
                    else -> "authenticator app"
                }
                Step.Code(url, state(url), verifier, web.cookies.toMap(), by)
            }
            "/u/mfa-" in url -> Step.Failed("Your ecobee account checks sign-ins in a way Mango can't show here. Turn on text-message or app codes at ecobee.com, then try again.")
            "/u/login/password" in url -> Step.Failed("ecobee didn't take that password. Check it and try again.")
            "/u/custom-prompt" in url -> Step.Failed("ecobee wants you to accept something first. Sign in at ecobee.com once, then try again.")
            "captcha" in page.body.lowercase() -> Step.Failed(CAPTCHA)
            else -> Step.Failed("ecobee didn't finish signing in. Try again.")
        }.also { if (it is Step.Code && email != null) prefs.edit().putString(EMAIL, email).apply() }
    }

    /** The code ecobee's pages ended in, for tokens. */
    private fun exchange(code: String, verifier: String) {
        val json = post("$AUTH/oauth/token", form(
            "grant_type" to "authorization_code",
            "code" to code,
            "code_verifier" to verifier,
            "client_id" to CLIENT_ID,
            "redirect_uri" to REDIRECT,
        ))
        keep(JSONObject(json))
    }

    private fun keep(answer: JSONObject) {
        val access = answer.getString("access_token")
        val refresh = answer.optString("refresh_token").ifEmpty { prefs.getString(REFRESH, null) } ?: throw IOException("ecobee gave no refresh token")
        val lasts = answer.optLong("expires_in", 3600L) * 1000L
        prefs.edit()
            .putString(ACCESS, access)
            .putString(REFRESH, refresh)
            .putLong(ACCESS_UNTIL, System.currentTimeMillis() + lasts - 5 * 60_000L)
            .apply()
    }

    /** An access token that works now, a new one asked for when it's due; null when signed out. */
    fun access(fresh: Boolean = false): String? {
        val refresh = prefs.getString(REFRESH, null) ?: return null
        val access = prefs.getString(ACCESS, null)
        if (!fresh && access != null && System.currentTimeMillis() < prefs.getLong(ACCESS_UNTIL, 0L)) return access
        try {
            keep(JSONObject(post("$AUTH/oauth/token", form("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to CLIENT_ID))))
        } catch (e: Refused) {
            // ecobee no longer takes the refresh token: Mango is signed out, and the widget asks again.
            signOut()
            return null
        }
        return prefs.getString(ACCESS, null)
    }

    /** ecobee's API, signed in: [body] posted, else a GET. A token ecobee calls expired is renewed once. */
    fun api(url: String, body: String? = null): String {
        for (attempt in 0..1) {
            val token = access(fresh = attempt > 0) ?: throw SignedOut()
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json;charset=UTF-8")
                setRequestProperty("User-Agent", USER_AGENT)
                if (body != null) {
                    requestMethod = "POST"
                    doOutput = true
                    outputStream.use { it.write(body.toByteArray()) }
                }
            }
            try {
                val code = connection.responseCode
                val text = (if (code >= 400) connection.errorStream else connection.inputStream)?.use { it.readBytes().decodeToString() }.orEmpty()
                if (code == HttpURLConnection.HTTP_OK) return text
                // ecobee's status 14 is an expired token, 1 and 16 one it won't take.
                val status = runCatching { JSONObject(text).getJSONObject("status").getInt("code") }.getOrNull()
                if (status == 14 && attempt == 0) continue
                if (status == 1 || status == 16) {
                    if (attempt == 0) continue
                    signOut()
                    throw SignedOut()
                }
                throw IOException("HTTP $code from ecobee: ${text.take(200)}")
            } finally {
                connection.disconnect()
            }
        }
        throw SignedOut()
    }

    /** Not signed in to ecobee (any more). */
    class SignedOut : IOException("Not signed in to ecobee")

    /** ecobee's sign-in said no to a token (400 invalid_grant). */
    private class Refused : IOException("ecobee refused the token")

    /** A POST of a form to ecobee's sign-in, its JSON answer. */
    private fun post(url: String, body: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", USER_AGENT)
            outputStream.use { it.write(body.toByteArray()) }
        }
        try {
            val code = connection.responseCode
            val text = (if (code >= 400) connection.errorStream else connection.inputStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            if (code == HttpURLConnection.HTTP_OK) return text
            if (code in 400..403 && "invalid_grant" in text) throw Refused()
            throw IOException("HTTP $code from ecobee's sign-in: ${text.take(200)}")
        } finally {
            connection.disconnect()
        }
    }

    /**
     * ecobee's sign-in pages, as a browser walks them: their cookies kept and sent back, and their redirects
     * followed by hand while they stay on auth.ecobee.com. The one that leaves (to ecobee.com's callback, with the
     * code) isn't asked for: it's where signing in ends.
     */
    private class Web {
        val cookies = LinkedHashMap<String, String>()

        /** A page: where it was, its status, its body, where it redirects, and the address that leaves ecobee's sign-in. */
        class Answer(val url: String, val code: Int, val body: String, val location: String?, val leaving: String? = null)

        fun ask(url: String, form: String? = null): Answer {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                if (cookies.isNotEmpty()) setRequestProperty("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
                if (form != null) {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    setRequestProperty("Origin", AUTH)
                    setRequestProperty("Referer", url)
                    outputStream.use { it.write(form.toByteArray()) }
                }
            }
            try {
                val code = connection.responseCode
                for ((name, values) in connection.headerFields) {
                    if (name == null || !name.equals("Set-Cookie", ignoreCase = true)) continue
                    for (value in values) {
                        val pair = value.substringBefore(';')
                        val key = pair.substringBefore('=').trim()
                        val v = pair.substringAfter('=', "").trim()
                        if (key.isEmpty()) continue
                        if (v.isEmpty() || value.contains("Max-Age=0", ignoreCase = true)) cookies.remove(key) else cookies[key] = v
                    }
                }
                val location = connection.getHeaderField("Location")?.let { URL(URL(url), it).toString() }
                val body = runCatching {
                    (if (code >= 400) connection.errorStream else connection.inputStream)?.use { it.readBytes().decodeToString() }
                }.getOrNull().orEmpty()
                return Answer(url, code, body, location)
            } finally {
                connection.disconnect()
            }
        }

        /** Follows [first]'s redirects on auth.ecobee.com to the page they end at, or to the address that leaves it. */
        fun walk(first: Answer): Answer {
            var page = first
            repeat(12) {
                val next = page.location ?: return page
                if (page.code !in 300..399) return page
                if (!next.startsWith(AUTH)) return Answer(page.url, page.code, page.body, next, leaving = next)
                page = ask(next)
            }
            throw IOException("ecobee's sign-in redirected too many times")
        }
    }

    companion object {
        private const val PREFS = "ecobee_auth"
        private const val ACCESS = "access"
        private const val ACCESS_UNTIL = "access_until"
        private const val REFRESH = "refresh"
        private const val EMAIL = "email"

        /** ecobee's website's own sign-in (pyecobee's constants, as Home Assistant uses them). */
        const val AUTH = "https://auth.ecobee.com"
        const val CLIENT_ID = "183eORFPlXyz9BbDZwqexHPBQoVjgadh"
        const val REDIRECT = "https://www.ecobee.com/home/authCallback"
        const val AUDIENCE = "https://prod.ecobee.com/api/v1"
        const val SCOPE = "openid offline_access smartWrite piiWrite piiRead smartRead deleteGrants"

        private val USER_AGENT = "MangoScreenCast/${BuildConfig.VERSION_NAME} (Android TV)"
        private const val B64 = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        private const val CAPTCHA = "ecobee wants to be sure you're a person. Sign in at ecobee.com once, then try again."
        private const val WRONG_CODE = "That code didn't work. Check it and try again."

        private fun token(bytes: Int): String = Base64.encodeToString(ByteArray(bytes).also { SecureRandom().nextBytes(it) }, B64)

        internal fun form(vararg fields: Pair<String, String>) =
            fields.joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }

        /** A query parameter of [url], decoded. */
        internal fun query(url: String, name: String): String? =
            Regex("[?&]" + Regex.escape(name) + "=([^&#]*)").find(url)?.groupValues?.get(1)?.let { URLDecoder.decode(it, "UTF-8") }

        private fun state(url: String) = query(url, "state").orEmpty()

        private fun trouble(e: Exception): String = when (e) {
            is java.net.UnknownHostException, is java.net.SocketTimeoutException, is java.net.ConnectException ->
                "Mango couldn't reach ecobee. Check the TV's internet and try again."
            else -> "Signing in didn't work (${e.message?.take(80) ?: e.javaClass.simpleName}). Try again."
        }
    }
}
