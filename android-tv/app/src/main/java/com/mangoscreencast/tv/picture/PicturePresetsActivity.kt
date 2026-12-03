package com.mangoscreencast.tv.picture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.shell.TvShell
import com.mangoscreencast.tv.ui.PanelFrost
import com.mangoscreencast.tv.ui.PanelTiles
import com.mangoscreencast.tv.ui.skin.SkinBounds
import com.mangoscreencast.tv.ui.skin.SkinItem
import com.mangoscreencast.tv.ui.skin.SkinMenu
import com.mangoscreencast.tv.ui.skin.SkinView
import com.mangoscreencast.tv.ui.skin.StockMenuSkin

/**
 * Picture Presets and Save Preset, from the rows Mango adds to Hisense's Display & Picture (PresetRows). Their
 * panel closes as one of these opens, and this is drawn in its place exactly as the skin draws theirs (SkinView,
 * at their panel's bounds), so it reads as a page of Display & Picture; Back, or a preset chosen or saved, opens
 * Display & Picture again.
 *
 * - Picture Presets: the presets saved, the one last chosen ticked. OK on one sets every picture setting as it
 *   was saved (PictureShell.write). Delete Preset, under them, lists them again to delete one (OK twice).
 * - Save Preset: a name (OK on it brings up the TV's keyboard, with Preset 1, 2… to start from) and Save, which
 *   reads every picture setting as it is now (PictureShell.read) and keeps it under that name.
 */
class PicturePresetsActivity : Activity() {
    private enum class Page { PRESETS, DELETE, SAVE }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var presets: PicturePresets
    private lateinit var skin: SkinView
    private lateinit var field: EditText
    private var bounds = SkinBounds.NONE
    private var page = Page.PRESETS
    private var focus = 0

    /** What a row says while something's under way or done, by the row's name; what's said under the rows. */
    private val status = HashMap<String, String>()
    private var note = ""

    /** The row whose OK was answered with what pairing does: the next OK on it pairs. */
    private var pairAsked: String? = null

    /** A preset whose Delete was pressed once: the next OK on it deletes it. */
    private var deleting: String? = null
    private var busy = false
    private var name = ""

    /** Until when a Back is the one that just put the keyboard away, not one that leaves the page. */
    private var typedUntil = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        presets = PicturePresets(this)
        bounds = intent.getIntArrayExtra(EXTRA_BOUNDS)?.takeIf { it.size == 4 }?.let { SkinBounds(it[0], it[1], it[2], it[3]) }
            ?: SkinBounds.NONE
        page = if (intent.getStringExtra(EXTRA_PAGE) == PAGE_SAVE) Page.SAVE else Page.PRESETS
        name = presets.nextName(getString(R.string.picture_preset_word))
        val root = FrameLayout(this)
        skin = SkinView(this)
        handed?.let { skin.behind = it }
        handed = null
        PanelFrost.wallpaper(this) { frost -> skin.wallpaper = frost }
        root.addView(skin, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // The name is typed into this, with the TV's keyboard; what's drawn is the Name row, which says what's in it.
        field = object : EditText(this) {
            override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
                if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) main.post { doneTyping(save = false) }
                return super.onKeyPreIme(keyCode, event)
            }
        }.apply {
            alpha = 0f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(InputFilter.LengthFilter(PicturePresets.MAX_NAME))
            isFocusable = false
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (isFocused) {
                        name = s?.toString().orEmpty()
                        draw()
                    }
                }
            })
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE || action == EditorInfo.IME_NULL) {
                    doneTyping(save = true)
                    true
                } else {
                    false
                }
            }
        }
        root.addView(field, FrameLayout.LayoutParams(1, 1))
        setContentView(root)
        draw()
        // Theirs is still drawn over this until it's here: it comes down once this has drawn itself.
        skin.viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                val drawn = this
                skin.post {
                    skin.viewTreeObserver.removeOnDrawListener(drawn)
                    StockMenuSkin.handedOver()
                }
            }
        })
    }

    // ---- What's on the page ----

    private fun rows(): List<SkinItem> {
        val items = ArrayList<SkinItem>()
        when (page) {
            Page.PRESETS -> {
                val all = presets.all
                val current = presets.current
                for (preset in all) {
                    items += SkinItem.Row(preset.name, value = status[preset.name].orEmpty(), kind = SkinItem.Kind.CHECK, on = preset.name == current)
                }
                if (all.isEmpty()) items += SkinItem.Note(getString(R.string.picture_presets_none))
                else items += SkinItem.Row(getString(R.string.picture_preset_delete), opens = true)
            }
            Page.DELETE -> {
                for (preset in presets.all) {
                    val asking = deleting == preset.name
                    items += SkinItem.Row(preset.name, value = if (asking) getString(R.string.picture_preset_delete_again) else "")
                }
            }
            Page.SAVE -> {
                items += SkinItem.Row(getString(R.string.picture_preset_name), value = name, opens = true)
                items += SkinItem.Row(getString(R.string.picture_preset_save_row), value = status[SAVE_KEY].orEmpty())
            }
        }
        val rows = items.filterIsInstance<SkinItem.Row>()
        focus = focus.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        val focused = rows.getOrNull(focus)
        return items.map { if (it is SkinItem.Row && it === focused) it.copy(focused = true) else it }
    }

    private fun title() = getString(
        when (page) {
            Page.PRESETS -> R.string.picture_presets
            Page.DELETE -> R.string.picture_preset_delete
            Page.SAVE -> R.string.picture_preset_save
        },
    )

    private fun about(): String = note.ifEmpty {
        getString(
            when (page) {
                Page.PRESETS -> R.string.picture_presets_about
                Page.DELETE -> R.string.picture_preset_delete_about
                Page.SAVE -> R.string.picture_preset_save_about
            },
        )
    }

    private fun draw() {
        skin.show(SkinMenu(title(), rows(), about(), SkinMenu.Layout.PANEL, bounds))
    }

    private fun turnTo(next: Page) {
        page = next
        focus = 0
        deleting = null
        note = ""
        status.clear()
        draw()
    }

    // ---- Keys ----

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (busy) return true
                val count = rows().count { it is SkinItem.Row }
                val next = (focus + if (keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1).coerceIn(0, (count - 1).coerceAtLeast(0))
                if (next != focus) {
                    focus = next
                    deleting = null
                    draw()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> return true
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                event.startTracking()
                return true
            }
            KeyEvent.KEYCODE_BACK -> {
                event.startTracking()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isCanceled) return super.onKeyUp(keyCode, event)
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (!busy) choose()
                return true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (busy || android.os.SystemClock.uptimeMillis() < typedUntil) return true
                if (page == Page.DELETE) turnTo(Page.PRESETS) else backToTheirs()
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun choose() {
        when (page) {
            Page.PRESETS -> {
                val all = presets.all
                val preset = all.getOrNull(focus)
                if (preset == null) {
                    if (all.isNotEmpty()) turnTo(Page.DELETE)
                    return
                }
                apply(preset)
            }
            Page.DELETE -> {
                val preset = presets.all.getOrNull(focus) ?: return
                if (deleting != preset.name) {
                    deleting = preset.name
                    draw()
                    return
                }
                presets.delete(preset.name)
                deleting = null
                if (presets.all.isEmpty()) turnTo(Page.PRESETS) else draw()
            }
            Page.SAVE -> if (focus == 0) startTyping() else save()
        }
    }

    // ---- Choosing, saving ----

    /**
     * Before Mango has paired with the TV for its line to the shell, the first OK says what pairing does (the TV's
     * Developer options open and close by themselves) and waits for another; true while it's waiting.
     */
    private fun askingToPair(row: String): Boolean {
        if (TvShell.paired(this) || pairAsked == row) return false
        pairAsked = row
        status.clear()
        note = getString(R.string.picture_preset_pair_first)
        draw()
        return true
    }

    /** What a row says while its work is under way: Pairing… the first time, while Mango pairs. */
    private fun working(doing: Int): String = getString(if (TvShell.paired(this)) doing else R.string.picture_preset_pairing)

    private fun apply(preset: PicturePresets.Preset) {
        if (askingToPair(preset.name)) return
        busy = true
        note = ""
        status.clear()
        status[preset.name] = working(R.string.picture_preset_applying)
        draw()
        PictureShell.write(this, preset.values) { result ->
            busy = false
            when (result) {
                is PictureShell.Result.Done -> {
                    presets.current = preset.name
                    PictureLock.held(this, result.values)
                    status[preset.name] = getString(R.string.picture_preset_applied)
                    draw()
                    main.postDelayed({ backToTheirs() }, DONE_MS)
                }
                else -> failed(preset.name, result)
            }
        }
    }

    private fun save() {
        val named = name.trim()
        if (named.isEmpty()) {
            focus = 0
            startTyping()
            return
        }
        if (askingToPair(SAVE_KEY)) return
        busy = true
        note = ""
        status[SAVE_KEY] = working(R.string.picture_preset_saving)
        draw()
        PictureShell.read(this) { result ->
            busy = false
            when (result) {
                is PictureShell.Result.Done -> {
                    presets.save(named, result.values)
                    PictureLock.held(this, result.values)
                    status[SAVE_KEY] = getString(R.string.picture_preset_saved)
                    draw()
                    main.postDelayed({ backToTheirs() }, DONE_MS)
                }
                else -> failed(SAVE_KEY, result)
            }
        }
    }

    private fun failed(row: String, result: PictureShell.Result) {
        status.remove(row)
        note = when (result) {
            PictureShell.Result.NotPaired -> getString(R.string.picture_preset_not_paired)
            is PictureShell.Result.Failed -> getString(R.string.picture_preset_failed, result.why)
            is PictureShell.Result.Done -> ""
        }
        draw()
    }

    private fun startTyping() {
        field.isFocusable = true
        field.isFocusableInTouchMode = true
        field.setText(name)
        field.setSelection(name.length)
        field.requestFocus()
        getSystemService(InputMethodManager::class.java)?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        draw()
    }

    private fun doneTyping(save: Boolean) {
        if (!field.isFocused) return
        typedUntil = android.os.SystemClock.uptimeMillis() + TYPED_MS
        name = field.text.toString().trim().take(PicturePresets.MAX_NAME)
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
        field.clearFocus()
        field.isFocusable = false
        if (save) focus = 1
        draw()
    }

    /** Display & Picture again: theirs, with the skin's glass up before it is. */
    private fun backToTheirs() {
        if (isFinishing) return
        val tile = PanelTiles.all.firstOrNull { it.label == R.string.panel_picture }?.open
        val again = tile?.invoke()?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (again != null) {
            try {
                StockMenuSkin.expect(this, again)
                startActivity(again)
            } catch (_: RuntimeException) {
                StockMenuSkin.forget()
            }
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_PAGE = "page"
        const val EXTRA_BOUNDS = "bounds"
        const val PAGE_PRESETS = "presets"
        const val PAGE_SAVE = "save"
        private const val SAVE_KEY = "save"

        /** How long a preset's Applied or Saved shows before Display & Picture comes back. */
        private const val DONE_MS = 700L
        private const val TYPED_MS = 400L

        /** The frost the skin's glass was drawn over, handed on so this is the same glass. */
        internal var handed: Bitmap? = null

        /** Opens `page` (PAGE_PRESETS or PAGE_SAVE) where their panel is, at `bounds`. */
        fun open(context: Context, page: String, bounds: SkinBounds?, frost: Bitmap?) {
            handed = frost
            val intent = Intent(context, PicturePresetsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(EXTRA_PAGE, page)
            if (bounds != null && !bounds.empty) intent.putExtra(EXTRA_BOUNDS, intArrayOf(bounds.left, bounds.top, bounds.right, bounds.bottom))
            context.startActivity(intent)
        }
    }
}
