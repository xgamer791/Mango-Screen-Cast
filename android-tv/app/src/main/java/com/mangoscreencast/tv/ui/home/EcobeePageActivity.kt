package com.mangoscreencast.tv.ui.home

import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.ContinuousRectDrawable
import com.mangoscreencast.tv.ui.GlassInk
import com.mangoscreencast.tv.ui.SettingsMenuActivity
import com.mangoscreencast.tv.ui.home.PageLay.Companion.MATCH
import android.animation.ArgbEvaluator

/**
 * The ecobee's page, opened by OK on its widget (or by adding it in the Home Screen page's gallery while signed out).
 *
 * Signed out, it signs in: Chris's ecobee.com email and password (typed with the TV's keyboard, or the Google TV
 * app's on his phone), and the code ecobee sends if his account asks for one (EcobeeAuth). Mango keeps a token,
 * never the password.
 *
 * Signed in, it's his thermostat, laid out as the Weather page: at the left its name, the temperature inside very
 * large, what it's doing, its comfort setting and the humidity and outside, and each room; at the right what he can
 * change, as glass capsules the remote moves through: what it heats and cools to (Left and Right a degree at a time,
 * sent a moment after the last press, held as ecobee's own setting holds a change), the mode (Heat, Cool, Auto, Off),
 * the comfort setting (Home, Away, Sleep), Resume Schedule while something's held, and Sign Out.
 */
class EcobeePageActivity : WidgetPageActivity<EcobeePageActivity.Shown>() {
    /** What the page shows: signing in, or the thermostat with what's being changed on it. */
    sealed class Shown {
        data class SignIn(val step: EcobeeAuth.Step.Code?, val busy: Boolean, val trouble: String?) : Shown()

        data class Problem(val words: String) : Shown()

        data class Thermostat(
            val t: Ecobee.Thermostat,
            val heat: Int,
            val cool: Int,
            val mode: Ecobee.Mode,
            val comfort: String?,
            val note: String?,
        ) : Shown()
    }

    private val auth get() = data.ecobeeAuth
    private val handler = Handler(Looper.getMainLooper())

    // Signing in: what's typed, kept across the page being drawn again; the step it's at.
    private var email = ""
    private var password = ""
    private var code = ""
    private var codeStep: EcobeeAuth.Step.Code? = null
    private var busy = false
    private var trouble: String? = null

    // The thermostat: what's being changed on it, until ecobee shows it, and a word about it.
    private var pendingHeat: Int? = null
    private var pendingCool: Int? = null
    private var pendingMode: Ecobee.Mode? = null
    private var pendingComfort: String? = null
    private var pendingSince = 0L
    private var note: String? = null

    /** The focused control's name, given back to it when the page is drawn again. */
    private var focusKey: String? = null

    override val name: String get() = data.thermostat?.name ?: EcobeeWidget.NAME

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        email = auth.email.orEmpty()
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, now ->
            (now?.tag as? String)?.let { focusKey = it }
        }
    }

    override fun onStart() {
        data.ecobeeWatched = true
        super.onStart()
        if (auth.signedIn) data.ecobeeNow()
    }

    override fun onStop() {
        data.ecobeeWatched = false
        handler.removeCallbacksAndMessages(null)
        super.onStop()
    }

    override fun shown(): Shown? {
        if (!auth.signedIn) return Shown.SignIn(codeStep, busy, trouble)
        val t = data.thermostat ?: return data.ecobeeTrouble?.let { Shown.Problem(it) }
        // What's being changed shows until ecobee does, or for a minute at most.
        if (System.currentTimeMillis() - pendingSince > PENDING_MS) clearPending()
        if (pendingHeat == t.heat && pendingCool == t.cool) {
            pendingHeat = null
            pendingCool = null
        }
        if (pendingMode == t.mode) pendingMode = null
        if (pendingComfort != null && pendingComfort == t.comfort?.ref && t.hold != null) pendingComfort = null
        return Shown.Thermostat(t, pendingHeat ?: t.heat, pendingCool ?: t.cool, pendingMode ?: t.mode, pendingComfort ?: t.comfort?.ref, note)
    }

    private fun clearPending() {
        pendingHeat = null
        pendingCool = null
        pendingMode = null
        pendingComfort = null
    }

    override fun make(shown: Shown): View = when (shown) {
        is Shown.SignIn -> signInPage(shown)
        is Shown.Problem -> problemPage(shown.words)
        is Shown.Thermostat -> thermostatPage(shown)
    }

    override fun afterDraw(view: View) {
        val again = focusKey?.let { view.findViewWithTag<View>(it) }?.takeIf { it.isShown && it.isFocusable }
        (again ?: firstFocusable(view))?.requestFocus()
    }

    private fun firstFocusable(view: View): View? {
        if (view.isFocusable && view.visibility == View.VISIBLE && view !is ViewGroup) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) firstFocusable(view.getChildAt(i))?.let { return it }
        return if (view.isFocusable) view else null
    }

    // ---- Signing in ----

    private fun signInPage(shown: Shown.SignIn): View {
        val lay = PageLay(this)
        val page = lay.row(Gravity.NO_GRAVITY).apply { setPadding(lay.px(48f), lay.px(40f), lay.px(48f), lay.px(36f)) }
        page.addView(lay.column().apply {
            addView(lay.icon(R.drawable.ic_lucide_thermometer), lay.at(40f, 40f))
            addView(lay.text(40f, R.font.inter_display_semibold, words = "ecobee", spacing = -0.02f), lay.at(top = 16f))
            addView(paragraph(lay, "Sign in with your ecobee account to see your thermostat on Home and set it from here."), lay.at(MATCH, top = 12f))
            addView(paragraph(lay, "Mango keeps a sign-in from ecobee on this TV, never your password.", WIDGET_SECONDARY, 14f), lay.at(MATCH, top = 14f))
        }, lay.at(300f, MATCH))
        val form = lay.column()
        page.addView(form, lay.at(0f, MATCH, weight = 1f, start = 64f))
        val code = shown.step
        if (code == null) {
            form.addView(label(lay, "Email"), lay.at(bottom = 6f))
            form.addView(field("email", email, "you@example.com", R.drawable.ic_lucide_mail, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, EditorInfo.IME_ACTION_NEXT) { email = it.trim() }, lay.at(MATCH, ROW_DP))
            form.addView(label(lay, "Password"), lay.at(top = 16f, bottom = 6f))
            form.addView(field("password", password, "Password", null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_ACTION_DONE) { password = it }, lay.at(MATCH, ROW_DP))
            form.addView(button("sign-in", if (shown.busy) "Signing In…" else "Sign In", R.drawable.ic_lucide_arrow_up_right) { signIn() }, lay.at(MATCH, ROW_DP, top = 22f))
        } else {
            form.addView(label(lay, "Code"), lay.at(bottom = 6f))
            form.addView(paragraph(lay, "ecobee sent a code to check it's you, by ${code.sentBy}. Type it here.", WIDGET_SECONDARY, 14f), lay.at(MATCH, bottom = 10f))
            form.addView(field("code", this.code, "123456", null, InputType.TYPE_CLASS_NUMBER, EditorInfo.IME_ACTION_DONE) { this.code = it.trim() }, lay.at(MATCH, ROW_DP))
            form.addView(button("verify", if (shown.busy) "Checking…" else "Verify", R.drawable.ic_lucide_check) { verify() }, lay.at(MATCH, ROW_DP, top = 22f))
            form.addView(button("start-over", "Start Over", R.drawable.ic_lucide_undo_2) {
                codeStep = null
                trouble = null
                this.code = ""
                drawAgain()
            }, lay.at(MATCH, ROW_DP, top = 8f))
        }
        shown.trouble?.let { form.addView(paragraph(lay, it, WIDGET_TEXT, 14f), lay.at(MATCH, top = 16f)) }
        return page
    }

    private fun signIn() {
        if (busy) return
        if (email.isEmpty() || password.isEmpty()) {
            trouble = "Type your ecobee email and password."
            drawAgain()
            return
        }
        busy = true
        trouble = null
        drawAgain()
        val (e, p) = email to password
        data.background({ auth.signIn(e, p) }) { result -> stepped(result) }
    }

    private fun verify() {
        val at = codeStep ?: return
        if (busy || code.isEmpty()) return
        busy = true
        trouble = null
        drawAgain()
        val c = code
        data.background({ auth.verify(at, c) }) { result -> stepped(result) }
    }

    private fun stepped(result: EcobeeAuth.Step) {
        busy = false
        when (result) {
            is EcobeeAuth.Step.Done -> {
                password = ""
                code = ""
                codeStep = null
                trouble = null
                focusKey = null
                HomeScreenSettings(this).turn(HomeScreenSettings.Widget.ECOBEE, true)
                data.accountsChanged()
                data.ecobeeNow()
            }
            is EcobeeAuth.Step.Code -> {
                codeStep = result
                trouble = null
                focusKey = "code"
            }
            is EcobeeAuth.Step.Failed -> trouble = result.words
        }
        if (!isDestroyed) drawAgain()
    }

    private fun problemPage(words: String): View {
        val lay = PageLay(this)
        return lay.column(Gravity.CENTER).apply {
            addView(lay.text(20f, R.font.inter_display_semibold, words = name), lay.at())
            addView(lay.text(16f, color = WIDGET_SECONDARY, words = words, gravity = Gravity.CENTER).apply { maxLines = 3 }, lay.at(top = 6f))
            addView(lay.text(14f, color = WIDGET_SECONDARY, words = "Mango tries again in a minute."), lay.at(top = 4f))
            addView(button("sign-out", "Sign Out of ecobee", R.drawable.ic_lucide_log_out) { signOut() }, lay.at(260f, ROW_DP, top = 24f))
        }
    }

    // ---- The thermostat ----

    private fun thermostatPage(shown: Shown.Thermostat): View {
        val t = shown.t
        val lay = PageLay(this)
        val page = lay.row(Gravity.NO_GRAVITY).apply { setPadding(lay.px(48f), lay.px(40f), lay.px(48f), lay.px(30f)) }
        page.addView(now(lay, t), lay.at(300f, MATCH))
        page.addView(controls(lay, shown), lay.at(0f, MATCH, weight = 1f, start = 48f))
        page.contentDescription = "${t.name}, ${t.temperature}° inside, ${t.doing}"
        return page
    }

    /** The left: the thermostat now, and its rooms. */
    private fun now(lay: PageLay, t: Ecobee.Thermostat) = lay.column().apply {
        addView(lay.row().apply {
            addView(lay.text(17f, R.font.inter_display_semibold, words = t.name), lay.at())
            addView(lay.icon(EcobeeWidget.glyphFor(t)), lay.at(15f, 15f, start = 7f))
        }, lay.at())
        val temperature = lay.text(118f, R.font.inter_display_regular, words = "${t.temperature}°", spacing = -0.035f)
        addView(temperature, lay.cut(lay.at(top = 10f), temperature, 0.95f))
        addView(lay.text(20f, words = t.doing), lay.at(top = 9f))
        val more = listOfNotNull(t.comfortWords, t.humidity?.let { "Humidity $it%" }, t.outside?.let { "Outside $it°" })
        if (more.isNotEmpty()) addView(lay.text(16f, color = WIDGET_SECONDARY, words = more.joinToString(" · ")), lay.at(top = 7f))
        addView(lay.spacer())
        val rooms = t.sensors.filter { it.temperature != null }
        if (rooms.size > 1) {
            addView(lay.text(12f, R.font.inter_display_semibold, WIDGET_SECONDARY, "Rooms"), lay.at(bottom = 4f))
            for (room in rooms.take(MAX_ROOMS)) {
                addView(lay.row().apply {
                    addView(lay.text(14f, if (room.occupied == true) R.font.inter_display_semibold else R.font.inter_display_medium,
                        if (room.occupied == true) WIDGET_TEXT else WIDGET_SECONDARY, room.name), lay.at(0f, weight = 1f))
                    addView(lay.text(14f, words = "${room.temperature}°"), lay.at(start = 8f))
                }, lay.at(MATCH, 24f))
            }
        }
        t.next?.let { next ->
            addView(lay.row().apply {
                addView(lay.icon(EcobeeWidget.comfortIcon(next.ref), WIDGET_SECONDARY), lay.at(13f, 13f))
                addView(lay.text(14f, color = WIDGET_SECONDARY, words = "${next.name} at ${t.nextAt}"), lay.at(start = 6f))
            }, lay.at(top = 10f))
        }
    }

    /** The right: what can be changed. */
    private fun controls(lay: PageLay, shown: Shown.Thermostat) = lay.column().apply {
        val t = shown.t
        val mode = shown.mode
        if (mode != Ecobee.Mode.OFF) {
            addView(label(lay, "Temperature"), lay.at(bottom = 6f))
            if (mode.heats) addView(setpoint(lay, "heat", R.drawable.ic_lucide_flame, if (mode == Ecobee.Mode.AUTO) "Heat to" else "Keep at", shown.heat) { step(t, shown, heating = true, by = it) }, lay.at(MATCH, ROW_DP, bottom = 8f))
            if (mode.cools) addView(setpoint(lay, "cool", R.drawable.ic_lucide_snowflake, if (mode == Ecobee.Mode.AUTO) "Cool to" else "Keep at", shown.cool) { step(t, shown, heating = false, by = it) }, lay.at(MATCH, ROW_DP, bottom = 8f))
        }
        addView(label(lay, "Mode"), lay.at(top = 8f, bottom = 6f))
        addView(choices(lay, "mode", listOf(Ecobee.Mode.HEAT, Ecobee.Mode.COOL, Ecobee.Mode.AUTO, Ecobee.Mode.OFF).map { it.api to it.words }, mode.api) { api ->
            val picked = Ecobee.Mode.of(api)
            pendingMode = picked
            pendingSince = System.currentTimeMillis()
            send(Ecobee.modeBody(t, picked), "Mode: ${picked.words}")
        }, lay.at(MATCH, ROW_DP))
        val comforts = t.comforts.sortedBy { COMFORT_ORDER.indexOf(it.ref).let { i -> if (i < 0) 99 else i } }.take(MAX_COMFORTS)
        if (comforts.isNotEmpty() && mode != Ecobee.Mode.OFF) {
            addView(label(lay, "Comfort"), lay.at(top = 16f, bottom = 6f))
            addView(choices(lay, "comfort", comforts.map { it.ref to it.name }, shown.comfort) { ref ->
                pendingComfort = ref
                pendingSince = System.currentTimeMillis()
                send(Ecobee.comfortBody(t, ref), comforts.firstOrNull { it.ref == ref }?.name)
            }, lay.at(MATCH, ROW_DP))
        }
        if (t.hold != null) {
            addView(button("resume", "Resume Schedule", R.drawable.ic_lucide_rotate_ccw) {
                clearPending()
                send(Ecobee.resumeBody(t), "Schedule resumed")
            }, lay.at(MATCH, ROW_DP, top = 16f))
        }
        addView(lay.spacer())
        shown.note?.let { addView(lay.text(14f, color = WIDGET_SECONDARY, words = it), lay.at(bottom = 8f)) }
        addView(lay.row().apply {
            addView(lay.text(13f, color = WIDGET_SECONDARY, words = auth.email?.let { "Signed in as $it" } ?: "Signed in to ecobee"), lay.at(0f, weight = 1f))
            addView(button("sign-out", "Sign Out", R.drawable.ic_lucide_log_out, small = true) { signOut() }, lay.at(150f, SMALL_ROW_DP, start = 12f))
        }, lay.at(MATCH))
    }

    /** Heat or cool a degree [by] (Left or Right), shown at once and sent a moment after the last press. */
    private fun step(t: Ecobee.Thermostat, shown: Shown.Thermostat, heating: Boolean, by: Int) {
        val (heat, cool) = Ecobee.moved(t, shown.heat, shown.cool, heating, (if (heating) shown.heat else shown.cool) + by)
        pendingHeat = heat
        pendingCool = cool
        pendingSince = System.currentTimeMillis()
        note = null
        drawAgain()
        handler.removeCallbacks(sendHold)
        handler.postDelayed(sendHold, SEND_AFTER_MS)
    }

    private val sendHold = Runnable {
        val t = data.thermostat ?: return@Runnable
        val heat = pendingHeat ?: return@Runnable
        val cool = pendingCool ?: return@Runnable
        send(Ecobee.holdBody(t, heat, cool), holdWords(t))
    }

    /** How long ecobee holds a change, as its own setting says. */
    private fun holdWords(t: Ecobee.Thermostat) = when (t.holdAction) {
        "indefinite" -> "Held until you resume the schedule"
        "useEndTime2hour" -> "Held for 2 hours"
        "useEndTime4hour" -> "Held for 4 hours"
        else -> "Held until ${t.next?.name ?: "the schedule's next change"}${t.nextAt?.let { " at $it" }.orEmpty()}"
    }

    private fun send(body: String, done: String?) {
        note = "Sending to ecobee…"
        drawAgain()
        data.ecobeeChange(body) { problem ->
            note = problem ?: done
            if (problem != null) clearPending()
            if (!isDestroyed) drawAgain()
        }
    }

    private fun signOut() {
        auth.signOut()
        clearPending()
        note = null
        focusKey = null
        data.accountsChanged()
        drawAgain()
    }

    // ---- Controls: glass capsules, white with the focus ----

    private fun label(lay: PageLay, words: String) = lay.text(12f, R.font.inter_display_semibold, WIDGET_SECONDARY, words)

    private fun paragraph(lay: PageLay, words: String, color: Int = WIDGET_TEXT, size: Float = 16f) =
        lay.text(size, color = color, words = words).apply {
            maxLines = 4
            setLineSpacing(0f, 1.2f)
        }

    /** A capsule's glass at rest and lit, and its words' colour, with the panel's focus motion. */
    private fun capsule(view: View, background: ContinuousRectDrawable, texts: List<TextView>, icons: List<ImageView>, chosen: Boolean = false) {
        val evaluator = ArgbEvaluator()
        val rest = if (chosen) CHOSEN else GlassInk.WHITE.platter
        background.rimWidth = if (chosen) resources.displayMetrics.density * 1.5f else 0f
        background.rimColor = CHOSEN_RIM
        SettingsMenuActivity.focusMotion(view) { f ->
            background.color = evaluator.evaluate(f, rest, GlassInk.FOCUSED) as Int
            val c = evaluator.evaluate(f, WIDGET_TEXT, GlassInk.ON_FOCUSED) as Int
            for (text in texts) text.setTextColor(c)
            for (icon in icons) icon.imageTintList = ColorStateList.valueOf(c)
        }
    }

    private fun button(key: String, words: String, @DrawableRes icon: Int, small: Boolean = false, press: () -> Unit): View {
        val lay = PageLay(this)
        val height = if (small) SMALL_ROW_DP else ROW_DP
        val background = ContinuousRectDrawable(GlassInk.WHITE.platter, lay.px(height).toFloat() / 2f)
        val text = lay.text(if (small) 14f else 16f, words = words)
        val glyph = lay.icon(icon)
        return lay.row().apply {
            tag = key
            this.background = background
            isFocusable = true
            contentDescription = words
            setPadding(lay.px(18f), 0, lay.px(18f), 0)
            addView(text, lay.at(0f, weight = 1f))
            addView(glyph, lay.at(16f, 16f, start = 8f))
            setOnClickListener { press() }
            capsule(this, background, listOf(text), listOf(glyph))
        }
    }

    /** A setpoint: its glyph and name, then − the degrees + ; Left and Right move it. */
    private fun setpoint(lay: PageLay, key: String, @DrawableRes icon: Int, words: String, value: Int, move: (Int) -> Unit): View {
        val background = ContinuousRectDrawable(GlassInk.WHITE.platter, lay.px(ROW_DP).toFloat() / 2f)
        val glyph = lay.icon(icon)
        val name = lay.text(16f, words = words)
        val minus = lay.icon(R.drawable.ic_lucide_minus)
        val degrees = lay.text(20f, R.font.inter_display_semibold, words = "$value°", gravity = Gravity.CENTER)
        val plus = lay.icon(R.drawable.ic_lucide_plus)
        return lay.row().apply {
            tag = key
            this.background = background
            isFocusable = true
            contentDescription = "$words $value°. Left or right to change."
            setPadding(lay.px(18f), 0, lay.px(18f), 0)
            addView(glyph, lay.at(17f, 17f, end = 10f))
            addView(name, lay.at(0f, weight = 1f))
            addView(minus, lay.at(16f, 16f))
            addView(degrees, lay.at(64f))
            addView(plus, lay.at(16f, 16f))
            setOnKeyListener { _, keyCode, event ->
                if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { move(-1); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { move(1); true }
                    else -> false
                }
            }
            capsule(this, background, listOf(name, degrees), listOf(glyph, minus, plus))
        }
    }

    /** A row of choices (the modes, the comfort settings), the one in use outlined; OK picks one. */
    private fun choices(lay: PageLay, key: String, options: List<Pair<String, String>>, chosen: String?, pick: (String) -> Unit): View = lay.row().apply {
        options.forEachIndexed { i, (value, words) ->
            val background = ContinuousRectDrawable(GlassInk.WHITE.platter, lay.px(ROW_DP).toFloat() / 2f)
            val text = lay.text(15f, if (value == chosen) R.font.inter_display_semibold else R.font.inter_display_medium, words = words, gravity = Gravity.CENTER)
            val option = android.widget.FrameLayout(this@EcobeePageActivity).apply {
                tag = "$key:$value"
                this.background = background
                isFocusable = true
                contentDescription = if (value == chosen) "$words, chosen" else words
                addView(text, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
                setOnClickListener { if (value != chosen) pick(value) }
            }
            capsule(option, background, listOf(text), emptyList(), chosen = value == chosen)
            addView(option, lay.at(0f, MATCH, weight = 1f, start = if (i == 0) 0f else 8f))
        }
    }

    /** A field: a capsule holding words typed with the TV's keyboard; OK opens the keyboard. */
    private fun field(key: String, value: String, hint: String, @DrawableRes icon: Int?, type: Int, action: Int, typed: (String) -> Unit): View {
        val lay = PageLay(this)
        val background = ContinuousRectDrawable(GlassInk.WHITE.platter, lay.px(ROW_DP).toFloat() / 2f)
        return EditText(this).apply {
            tag = key
            this.background = background
            setText(value)
            setSelection(value.length)
            this.hint = hint
            inputType = type
            imeOptions = action or EditorInfo.IME_FLAG_NO_FULLSCREEN
            setSingleLine()
            typeface = ResourcesCompat.getFont(this@EcobeePageActivity, R.font.inter_display_medium)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(lay.px(18f), 0, lay.px(18f), 0)
            gravity = Gravity.CENTER_VERTICAL
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = typed(s?.toString().orEmpty())
            })
            setOnEditorActionListener { _, id, _ ->
                when (id) {
                    EditorInfo.IME_ACTION_DONE -> {
                        if (key == "code") verify() else signIn()
                        true
                    }
                    else -> false
                }
            }
            val evaluator = ArgbEvaluator()
            SettingsMenuActivity.focusMotion(this) { f ->
                background.color = evaluator.evaluate(f, GlassInk.WHITE.platter, GlassInk.FOCUSED) as Int
                setTextColor(evaluator.evaluate(f, WIDGET_TEXT, GlassInk.ON_FOCUSED) as Int)
                setHintTextColor(evaluator.evaluate(f, HINT, GlassInk.ON_FOCUSED_SECONDARY) as Int)
            }
        }
    }

    private companion object {
        const val ROW_DP = 44f
        const val SMALL_ROW_DP = 36f
        const val MAX_ROOMS = 6
        const val MAX_COMFORTS = 4
        const val SEND_AFTER_MS = 1_200L
        const val PENDING_MS = 60_000L
        val COMFORT_ORDER = listOf("home", "away", "sleep")

        /** The choice in use: brighter glass, a hairline rim. */
        const val CHOSEN = 0x4DFFFFFF
        const val CHOSEN_RIM = 0x99FFFFFF.toInt()
        const val HINT = 0x99FFFFFF.toInt()
    }
}
