package com.mangoscreencast.tv.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.os.Handler
import android.os.Looper
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import androidx.annotation.DrawableRes
import com.mangoscreencast.tv.R
import java.util.Calendar
import java.util.TimeZone

/**
 * Home's wallpaper: Halloween night through October, the gingerbread men from
 * the day after Thanksgiving through December, and otherwise the three tropical
 * sunsets, a different one every quarter of an hour (on the clock: :00, :15,
 * :30, :45), the new one fading in over the old. `back` shows the wallpaper;
 * `front` sits over it, clear, and carries the next one in. `changed` runs
 * once a new wallpaper has fully faded in (the glass tiles frost it again).
 */
class HomeWallpaper(
    private val back: ImageView,
    private val front: ImageView,
    private val changed: () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val handler = Handler(Looper.getMainLooper())
    @DrawableRes private var showing = 0

    /** The wallpaper up now (0 before [start]). */
    @get:DrawableRes val current: Int get() = showing
    private val turn = Runnable { show(fade = true) }

    /** Shows the wallpaper for now at once (Home coming back on screen), then keeps it turning. */
    fun start() {
        show(fade = false)
    }

    fun stop() {
        handler.removeCallbacks(turn)
        front.animate().cancel()
    }

    private fun show(fade: Boolean) {
        val now = clock()
        val next = at(now)
        if (next != showing) {
            showing = next
            if (fade) fadeTo(next) else {
                front.animate().cancel()
                front.alpha = 0f
                front.setImageDrawable(null)
                back.setImageResource(next)
                changed()
            }
        }
        handler.removeCallbacks(turn)
        handler.postDelayed(turn, TURN_MS - now % TURN_MS + 50)
    }

    private fun fadeTo(@DrawableRes next: Int) {
        front.animate().cancel()
        front.setImageResource(next)
        front.alpha = 0f
        front.animate().alpha(1f).setDuration(FADE_MS).setInterpolator(AccelerateDecelerateInterpolator())
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    back.setImageResource(next)
                    front.alpha = 0f
                    front.setImageDrawable(null)
                    changed()
                }
            })
            .start()
    }

    companion object {
        /** A new tropical sunset every quarter of an hour. */
        const val TURN_MS = 15 * 60 * 1000L

        /** How long the new one takes to fade in over the old. */
        const val FADE_MS = 4000L

        val TROPICAL = intArrayOf(
            R.drawable.home_wallpaper_tropical_1,
            R.drawable.home_wallpaper_tropical_2,
            R.drawable.home_wallpaper_tropical_3,
        )

        /**
         * The wallpaper at `now` (ms since 1970) on the TV's clock: Halloween's all October, the gingerbread
         * men's from the day after Thanksgiving through December, else the quarter hour's sunset.
         */
        @DrawableRes
        fun at(now: Long, zone: TimeZone = TimeZone.getDefault()): Int {
            val day = Calendar.getInstance(zone).apply { timeInMillis = now }
            if (day.get(Calendar.MONTH) == Calendar.OCTOBER) return R.drawable.home_wallpaper_halloween
            if (christmas(day)) return R.drawable.home_wallpaper_christmas
            return TROPICAL[((now / TURN_MS) % TROPICAL.size).toInt()]
        }

        /** From the day after Thanksgiving (November's fourth Thursday) to the end of December. */
        private fun christmas(day: Calendar): Boolean = when (day.get(Calendar.MONTH)) {
            Calendar.DECEMBER -> true
            Calendar.NOVEMBER -> {
                val first = Calendar.getInstance(day.timeZone).apply {
                    clear()
                    set(day.get(Calendar.YEAR), Calendar.NOVEMBER, 1)
                }
                val firstThursday = 1 + (Calendar.THURSDAY - first.get(Calendar.DAY_OF_WEEK) + 7) % 7
                day.get(Calendar.DAY_OF_MONTH) > firstThursday + 21
            }
            else -> false
        }
    }
}
