package com.mangoscreencast.tv.ui.home

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import com.mangoscreencast.tv.R
import com.mangoscreencast.tv.ui.AppGrid
import com.mangoscreencast.tv.ui.LiquidGlassLayout
import java.util.TimeZone
import kotlin.math.roundToInt

/** A widget's words: white, and a secondary grey (#DADFE7); nothing in an accent colour. */
internal const val WIDGET_TEXT = 0xFFFFFFFF.toInt()
internal const val WIDGET_SECONDARY = 0xFFDADFE7.toInt()

/** The hairline between a widget's halves: #DADFE7 at 40%, which shows on the glass. */
internal const val WIDGET_RULE = 0x66DADFE7

/** A widget's size on Home's 960 x 540 dp page, its corners and its inset. */
internal const val WIDGET_W_DP = 288f
internal const val WIDGET_H_DP = 176f
internal const val WIDGET_RADIUS_DP = 20f
internal const val WIDGET_INSET_DP = 16f

/**
 * A widget's glass: the dock's Liquid Glass (its frost, saturation, tint and lit rim) with the theme's veil
 * over it (GlassTheme.widgetShade), on Apple's continuous corners. It's never focused: Home's focus moves
 * exactly as it did without it.
 */
internal fun LiquidGlassLayout.widgetGlass() {
    val dp = resources.displayMetrics.density
    orientation = LinearLayout.VERTICAL
    live = true
    scale = 0.5f
    blur1440 = AppGrid.DOCK_BLUR_1440
    saturation = AppGrid.DOCK_SATURATION
    brightness = AppGrid.DOCK_BRIGHTNESS
    tint = AppGrid.DOCK_TINT
    rim = true
    shade = GlassTheme.widgetShade(context)
    val r = WIDGET_RADIUS_DP * dp
    continuousRadii = floatArrayOf(r, r, r, r)
    val inset = (WIDGET_INSET_DP * dp).roundToInt()
    setPadding(inset, inset, inset, inset)
    isFocusable = false
    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
}

internal fun widgetText(
    context: Context,
    size: Float,
    @FontRes font: Int = R.font.inter_display_medium,
    color: Int = WIDGET_TEXT,
    spacing: Float = 0f,
) = TextView(context).apply {
    typeface = ResourcesCompat.getFont(context, font)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
    setTextColor(color)
    letterSpacing = spacing
    includeFontPadding = false
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
}

internal fun widgetIcon(context: Context, @DrawableRes res: Int, color: Int = WIDGET_TEXT) = ImageView(context).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(color)
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

internal fun widgetRule(context: Context, dp: Float) = View(context).apply {
    setBackgroundColor(WIDGET_RULE)
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (0.75f * dp).roundToInt().coerceAtLeast(1)).apply {
        topMargin = (10 * dp).roundToInt()
        bottomMargin = (10 * dp).roundToInt()
    }
}

private fun wrap(weight: Float = 0f) =
    if (weight > 0f) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
    else LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

/**
 * The Weather widget, laid out as Apple Weather's medium one: the place and a large, light temperature at the
 * top left; the sky's icon, its words and the day's high and low at the top right; under a hairline, today
 * and the next four days.
 */
class WeatherWidget(private val context: Context) {
    /** The widget on Home: a card of glass. */
    val view = LiquidGlassLayout(context)
    private val dp = context.resources.displayMetrics.density
    private val city = widgetText(context, 13f, R.font.inter_display_semibold)
    private val temperature = widgetText(context, 50f, R.font.inter_display_regular, spacing = -0.04f)
    private val sky = widgetIcon(context, R.drawable.ic_lucide_cloud)
    private val words = widgetText(context, 12f)
    private val highLow = widgetText(context, 12f, color = WIDGET_SECONDARY)
    private val days = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

    init {
        view.widgetGlass()
        val place = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(city, wrap())
            addView(widgetIcon(context, R.drawable.ic_lucide_navigation), LinearLayout.LayoutParams((10 * dp).roundToInt(), (10 * dp).roundToInt()).apply {
                marginStart = (5 * dp).roundToInt()
            })
        }
        val left = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(place, wrap())
            addView(temperature, wrap().apply { topMargin = (4 * dp).roundToInt() })
        }
        val right = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            addView(sky, LinearLayout.LayoutParams((24 * dp).roundToInt(), (24 * dp).roundToInt()))
            addView(words, wrap().apply { topMargin = (6 * dp).roundToInt() })
            addView(highLow, wrap().apply { topMargin = (4 * dp).roundToInt() })
        }
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(left, wrap(1f))
            addView(right, wrap())
        }
        view.addView(top, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        view.addView(widgetRule(context, dp))
        view.addView(days, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    fun show(forecast: Weather.Forecast, place: Weather.Place, now: Long) {
        val zone = TimeZone.getTimeZone(place.timeZone)
        city.text = place.name
        temperature.text = "${forecast.temperature}°"
        sky.setImageResource(Weather.icon(forecast.code, forecast.isDay))
        words.text = Weather.words(forecast.code)
        highLow.text = "H:${forecast.high}°  L:${forecast.low}°"
        view.contentDescription = "${place.name}, ${forecast.temperature}°, ${words.text}, high ${forecast.high}°, low ${forecast.low}°"
        days.removeAllViews()
        for (day in forecast.days.take(5)) {
            days.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(widgetText(context, 11f, color = WIDGET_SECONDARY).apply { text = Weather.dayName(day, now, zone) }, wrap())
                addView(widgetIcon(context, Weather.icon(day.code, isDay = true)), LinearLayout.LayoutParams((16 * dp).roundToInt(), (16 * dp).roundToInt()).apply {
                    topMargin = (4 * dp).roundToInt()
                })
                addView(widgetText(context, 12f).apply { text = "${day.high}°" }, wrap().apply { topMargin = (4 * dp).roundToInt() })
                addView(widgetText(context, 11f, color = WIDGET_SECONDARY).apply { text = "${day.low}°" }, wrap().apply { topMargin = (2 * dp).roundToInt() })
            }, wrap(1f))
        }
    }

    /** The temperature as shown (tests). */
    internal val temperatureText: CharSequence get() = temperature.text
}

/**
 * The Spurs widget, laid out as Apple Sports: the Spurs and their opponent facing each other, logo over name
 * over record; between them a small line over one large thing (the tip-off time with its meridiem smaller,
 * or the score); under a hairline, where to watch and the arena.
 */
class SpursWidget(private val context: Context) {
    /** The widget on Home: a card of glass. */
    val view = LiquidGlassLayout(context)
    private val dp = context.resources.displayMetrics.density
    private val spursLogo = ImageView(context)
    private val spursName = widgetText(context, 13f, R.font.inter_display_semibold)
    private val spursRecord = widgetText(context, 11f, color = WIDGET_SECONDARY)
    private val opponentLogo = ImageView(context)
    private val opponentName = widgetText(context, 13f, R.font.inter_display_semibold)
    private val opponentRecord = widgetText(context, 11f, color = WIDGET_SECONDARY)
    private val line = widgetText(context, 12f, R.font.inter_display_semibold, WIDGET_SECONDARY)
    private val big = widgetText(context, 32f, spacing = -0.02f)
    private val small = widgetText(context, 15f, R.font.inter_display_semibold)
    private val watch = widgetText(context, 12f)
    private val venue = widgetText(context, 12f, color = WIDGET_SECONDARY)

    init {
        view.widgetGlass()
        fun side(logo: ImageView, name: TextView, record: TextView) = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(logo, LinearLayout.LayoutParams((46 * dp).roundToInt(), (46 * dp).roundToInt()))
            addView(name, wrap().apply { topMargin = (4 * dp).roundToInt() })
            addView(record, wrap().apply { topMargin = (2 * dp).roundToInt() })
        }
        val middle = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(line, wrap())
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
                addView(big, wrap())
                addView(small, wrap().apply {
                    marginStart = (3 * dp).roundToInt()
                    bottomMargin = (3 * dp).roundToInt()
                })
            }, wrap().apply { topMargin = (4 * dp).roundToInt() })
        }
        val match = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(side(spursLogo, spursName, spursRecord), LinearLayout.LayoutParams((72 * dp).roundToInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(middle, wrap(1f))
            addView(side(opponentLogo, opponentName, opponentRecord), LinearLayout.LayoutParams((72 * dp).roundToInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        view.addView(match, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        view.addView(widgetRule(context, dp))
        view.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(widgetIcon(context, R.drawable.ic_lucide_tv), LinearLayout.LayoutParams((14 * dp).roundToInt(), (14 * dp).roundToInt()).apply {
                marginEnd = (6 * dp).roundToInt()
            })
            addView(watch, wrap(1f))
            addView(venue, wrap().apply { marginStart = (8 * dp).roundToInt() })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    fun show(face: SpursFace, logo: (Spurs.Side) -> Bitmap?) {
        spursName.text = face.spurs.name
        spursRecord.text = face.spursRecord
        opponentName.text = face.opponent.name
        opponentRecord.text = face.opponentRecord
        spursLogo.setImageBitmap(logo(face.spurs))
        opponentLogo.setImageBitmap(logo(face.opponent))
        line.text = face.top
        big.text = face.big
        small.text = face.small.orEmpty()
        small.visibility = if (face.small == null) View.GONE else View.VISIBLE
        watch.text = face.watch
        venue.text = face.venue
        view.contentDescription = listOf(face.spurs.name, face.opponent.name, face.top, listOfNotNull(face.big, face.small).joinToString(" "), face.watch)
            .filter { it.isNotEmpty() }.joinToString(", ")
    }

    /** The large thing and its line, as shown (tests). */
    internal val bigText: CharSequence get() = big.text
    internal val topText: CharSequence get() = line.text
}
