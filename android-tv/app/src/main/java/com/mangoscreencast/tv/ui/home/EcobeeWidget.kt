package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.LiquidGlassLayout
import com.mangoscreencast.tv.ui.home.WidgetSize.LARGE
import com.mangoscreencast.tv.ui.home.WidgetSize.SMALL

/**
 * The ecobee widget, laid out as the Weather widget is (the thermostat's name and the temperature inside at the top
 * left; at the top right what it's doing, in a Lucide glyph and in words, and its comfort setting), its glass wearing
 * what the system is doing as the Weather's wears the sky: warm while it heats, blue while it cools, ecobee's own
 * teal at rest, slate when it's off. Small: the name, the temperature, and at the bottom what it's doing and its
 * comfort setting with the humidity. Medium: under the top, each room's sensor (its name, its temperature; white
 * where someone is), or the humidity, outside and what's next when there's only the thermostat. Large: what it's
 * set to on a scale with a dot for the temperature now, the rooms, and the humidity, outside and what's next.
 * Signed out, it says so: OK opens the ecobee page, which signs in.
 */
class EcobeeWidget(private val context: Context, val size: WidgetSize = WidgetSize.SMALL) {
    /** The widget: a card of glass, [size] big wherever it's put. */
    val view = LiquidGlassLayout(context)
    private val lay = Lay(context)
    private val name = widgetText(context, 11f, R.font.inter_display_semibold)
    private val temperature = widgetText(context, if (size == LARGE) 40f else 38f, R.font.inter_display_regular, spacing = -0.035f)
    private val glyph = widgetIcon(context, R.drawable.ic_lucide_thermometer)
    private val doing = widgetText(context, if (size == SMALL) 9.5f else 10f)
    private val comfort = widgetText(context, if (size == SMALL) 9.5f else 10f, color = WIDGET_SECONDARY)
    private val rooms = lay.row(Gravity.TOP)
    private val facts = lay.row(Gravity.TOP)
    private val band = RangeBar(context)
    private val bandLow = widgetText(context, 10.5f, color = WIDGET_SECONDARY).apply { gravity = Gravity.END }
    private val bandHigh = widgetText(context, 10.5f)
    private val bandRow = lay.row()
    private val updating: Updating

    init {
        view.widgetGlass()
        if (size == SMALL) {
            view.addView(lay.row().apply {
                addView(name, lay.at(0f, weight = 1f))
                addView(glyph, lay.at(13f, 13f, start = 4f))
            }, lay.at(Lay.MATCH))
            view.addView(temperature, lay.cut(lay.at(top = 4f), temperature, 0.95f))
            view.addView(lay.spacer())
            view.addView(doing, lay.at())
            view.addView(comfort, lay.at(top = 1f))
        } else {
            val left = lay.column().apply {
                addView(name, lay.at())
                addView(temperature, lay.cut(lay.at(top = 3f), temperature, 0.95f))
            }
            val right = lay.column(Gravity.END).apply {
                addView(glyph, lay.at(18f, 18f))
                addView(doing, lay.at(top = 5f))
                addView(comfort, lay.at(top = 3f))
            }
            comfort.gravity = Gravity.END
            doing.gravity = Gravity.END
            view.addView(lay.row(Gravity.TOP).apply {
                addView(left, lay.at(0f, weight = 1f))
                addView(right, lay.at(start = 8f))
            }, lay.at(Lay.MATCH))
            if (size == LARGE) {
                bandRow.addView(widgetText(context, 10.5f).apply { text = SET_TO }, lay.at(44f))
                bandRow.addView(bandLow, lay.at(26f))
                bandRow.addView(band, lay.at(0f, Lay.MATCH, weight = 1f, start = 6f, end = 6f))
                bandRow.addView(bandHigh, lay.at(26f))
                view.addView(bandRow, lay.at(Lay.MATCH, 20f, top = 14f))
                view.addView(rooms, lay.at(Lay.MATCH, top = 14f))
                view.addView(lay.spacer())
                view.addView(facts, lay.at(Lay.MATCH))
            } else {
                view.addView(lay.spacer())
                view.addView(rooms, lay.at(Lay.MATCH))
                view.addView(facts, lay.at(Lay.MATCH))
            }
        }
        updating = Updating(context, view, lay, if (size == SMALL) 9.5f else 10f)
    }

    fun show(t: Ecobee.Thermostat) {
        updating.clear()
        view.wash = wash(t)
        name.text = t.name
        temperature.text = "${t.temperature}°"
        glyph.setImageResource(glyphFor(t))
        doing.text = t.doing
        val humidity = t.humidity?.let { "$it%" }
        comfort.text = if (size == SMALL) listOfNotNull(t.comfortWords, humidity).joinToString(" · ") else t.comfortWords ?: humidity.orEmpty()
        comfort.visibility = if (comfort.text.isEmpty()) View.GONE else View.VISIBLE
        view.contentDescription = listOfNotNull(t.name, "${t.temperature}° inside", t.doing, t.comfortWords, humidity?.let { "humidity $it" }).joinToString(", ")
        if (size == SMALL) return
        val sensors = t.sensors.filter { it.temperature != null }
        rooms.removeAllViews()
        facts.removeAllViews()
        val showRooms = size == LARGE || sensors.size >= 2
        if (showRooms) sensors.take(ROOMS).forEach { rooms.addView(room(it), lay.at(0f, weight = 1f)) }
        rooms.visibility = if (rooms.childCount > 0) View.VISIBLE else View.GONE
        if (size == LARGE || !showRooms) {
            listOfNotNull(
                t.humidity?.let { Triple(R.drawable.ic_lucide_droplets, "Humidity", "$it%") },
                t.outside?.let { Triple(R.drawable.ic_lucide_thermometer, "Outside", "$it°") },
                t.next?.let { next -> Triple(comfortIcon(next.ref), next.name, t.nextAt.orEmpty()) },
            ).forEach { (icon, label, value) -> facts.addView(fact(icon, label, value), lay.at(0f, weight = 1f)) }
        }
        facts.visibility = if (facts.childCount > 0) View.VISIBLE else View.GONE
        if (size == LARGE) showBand(t)
    }

    /** Large: what it's set to (heat to cool in Auto) on a scale a few degrees past it, with a dot for now. */
    private fun showBand(t: Ecobee.Thermostat) {
        if (t.mode == Ecobee.Mode.OFF) {
            bandRow.visibility = View.GONE
            return
        }
        bandRow.visibility = View.VISIBLE
        val low = if (t.mode.heats) t.heat else t.cool
        val high = if (t.mode.cools) t.cool else t.heat
        band.low = low
        band.high = high
        band.min = minOf(low, t.temperature) - BAND_MARGIN
        band.max = maxOf(high, t.temperature) + BAND_MARGIN
        band.now = t.temperature
        band.invalidate()
        bandLow.text = "$low°"
        bandHigh.text = "$high°"
    }

    /** Shows what [data] has; false when it has nothing to show (signed out, or no answer yet). */
    fun bind(data: WidgetData): Boolean {
        val t = data.thermostat
        if (t == null) {
            view.wash = null
            if (data.ecobeeAuth.signedIn) updating.show(NAME) else updating.show(NAME, SIGN_IN)
            return false
        }
        show(t)
        return true
    }

    /** A room: its name small (white where someone is, else grey), its temperature under it. */
    private fun room(sensor: Ecobee.Sensor) = lay.column(Gravity.CENTER_HORIZONTAL).apply {
        val label = if (sensor.occupied == true) widgetText(context, 8.5f, R.font.inter_display_semibold) else widgetText(context, 8.5f, color = WIDGET_SECONDARY)
        label.maxWidth = lay.px(52f)
        addView(label.apply { text = sensor.name }, lay.at())
        addView(widgetText(context, 10.5f).apply { text = "${sensor.temperature}°" }, lay.at(top = 3f))
    }

    /** A fact: its glyph and name small and grey, its value under them. */
    private fun fact(@DrawableRes icon: Int, label: String, value: String) = lay.column().apply {
        addView(lay.row().apply {
            addView(widgetIcon(context, icon, WIDGET_SECONDARY), lay.at(10f, 10f))
            addView(widgetText(context, 8.5f, color = WIDGET_SECONDARY).apply { text = label }, lay.at(start = 3f))
        }, lay.at())
        addView(widgetText(context, 10.5f).apply { text = value }, lay.at(top = 3f))
    }

    internal companion object {
        const val NAME = "ecobee"
        const val SIGN_IN = "Sign in to see your thermostat"
        const val SET_TO = "Set to"
        const val ROOMS = 5
        const val BAND_MARGIN = 4

        /** A comfort setting's Lucide glyph: Sleep the moon, Away the open door, Home and the rest the house. */
        @DrawableRes
        fun comfortIcon(ref: String): Int = when (ref) {
            "sleep" -> R.drawable.ic_lucide_moon
            "away" -> R.drawable.ic_lucide_door_open
            else -> R.drawable.ic_lucide_house
        }

        /** What the system is doing as a Lucide glyph. */
        @DrawableRes
        fun glyphFor(t: Ecobee.Thermostat): Int = when {
            t.running == Ecobee.Running.HEATING -> R.drawable.ic_lucide_flame
            t.running == Ecobee.Running.COOLING -> R.drawable.ic_lucide_snowflake
            t.mode == Ecobee.Mode.OFF -> R.drawable.ic_lucide_power
            t.running == Ecobee.Running.FAN -> R.drawable.ic_lucide_fan
            else -> R.drawable.ic_lucide_thermometer
        }

        /**
         * The glass's wash, as the Weather's wears the sky: one muted family, deeper at the top and thinning to the
         * frost. Heating a warm amber, cooling a clear blue, at rest ecobee's own deep teal (its app's widget), off
         * or offline slate.
         */
        fun wash(t: Ecobee.Thermostat): IntArray {
            val tone = when {
                !t.connected || t.mode == Ecobee.Mode.OFF -> OFF
                t.running == Ecobee.Running.HEATING -> HEATING
                t.running == Ecobee.Running.COOLING -> COOLING
                else -> RESTING
            }
            return intArrayOf((WeatherWidget.TOP_ALPHA shl 24) or tone, (WeatherWidget.BOTTOM_ALPHA shl 24) or tone)
        }

        const val HEATING = 0xC0662A
        const val COOLING = 0x2D6DB5
        const val RESTING = 0x2C6A62
        const val OFF = 0x4A5160
    }
}
