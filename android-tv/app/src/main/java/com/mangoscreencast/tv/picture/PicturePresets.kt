package com.mangoscreencast.tv.picture

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The picture presets Chris saves from Display & Picture: each a name and every picture setting as it was
 * (PictureHelper's reading, setting by setting), in the order they were saved. Kept in Mango's own storage.
 */
internal class PicturePresets(context: Context) {
    class Preset(val name: String, val values: JSONObject)

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val all: List<Preset>
        get() {
            val array = try {
                JSONArray(prefs.getString(KEY_ALL, "[]"))
            } catch (_: JSONException) {
                JSONArray()
            }
            return (0 until array.length()).mapNotNull { at ->
                val item = array.optJSONObject(at) ?: return@mapNotNull null
                val values = item.optJSONObject("values") ?: return@mapNotNull null
                Preset(item.optString("name"), values)
            }
        }

    /** The preset last chosen or saved, by name; empty for none (or once it's deleted). */
    var current: String
        get() = prefs.getString(KEY_CURRENT, "").orEmpty().takeIf { name -> all.any { it.name == name } }.orEmpty()
        set(value) = prefs.edit().putString(KEY_CURRENT, value).apply()

    /** Saves `values` as `name`: in place of the preset of that name if there's one, else after the others. */
    fun save(name: String, values: JSONObject) {
        val kept = all.toMutableList()
        val at = kept.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        val preset = Preset(name, values)
        if (at >= 0) kept[at] = preset else kept += preset
        write(kept)
        current = name
    }

    fun delete(name: String) {
        write(all.filterNot { it.name == name })
        if (prefs.getString(KEY_CURRENT, "") == name) current = ""
    }

    /** A name for the next preset that no preset has yet: Preset 1, Preset 2… */
    fun nextName(word: String): String {
        val taken = all.map { it.name.lowercase() }.toSet()
        var n = all.size + 1
        while ("$word $n".lowercase() in taken) n++
        return "$word $n"
    }

    private fun write(presets: List<Preset>) {
        val array = JSONArray()
        for (preset in presets) array.put(JSONObject().put("name", preset.name).put("values", preset.values))
        prefs.edit().putString(KEY_ALL, array.toString()).apply()
    }

    companion object {
        private const val PREFS = "picture_presets"
        private const val KEY_ALL = "presets"
        private const val KEY_CURRENT = "current"
        const val MAX_NAME = 32
    }
}
