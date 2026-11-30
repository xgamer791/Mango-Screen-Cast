package com.mangoscreencast.tv.ui

import com.mangoscreencast.tv.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Who's watching (the owner's call, 2026-11-29: "add a Liquid Glass pill that contains the time and the user profile
 * emoji; clicking the profile emoji takes the user to their profile settings, which can easily be changed, mostly
 * simple settings", with a photo of Apple TV's Home: the time and the profile's Memoji on a pink disc, on glass at
 * its top right). The profile is a name, an emoji on a disc of one of a few soft colours (as Apple TV's Memoji sit on
 * one), and how the pill tells the time, kept in Settings (profileName, profileEmoji, profileColour, profileClock),
 * changed on Settings' Profile page (SettingsActivity), shown at the top right of Home (HomeActivity, ProfileFace).
 */
object Profile {
    /** How the pill tells the time: as the TV is set (Settings → System → Date & Time), or 12- or 24-hour. */
    enum class Clock { TV, TWELVE, TWENTY_FOUR }

    /**
     * The emoji a profile can have, the first by default; their names, in the same order, are the string array
     * profile_emoji_names. Single code points only (no joined sequences), so every Android TV's emoji font has them.
     */
    val EMOJIS = listOf(
        "🙂", // slightly smiling face
        "😎", // sunglasses
        "🤩", // star-struck
        "😄", // grinning, smiling eyes
        "🥳", // partying face
        "🤓", // nerd
        "😇", // halo
        "🧔", // beard
        "👩", // woman
        "👨", // man
        "🦊", // fox
        "🐶", // dog
        "🐱", // cat
        "🐼", // panda
        "🦁", // lion
        "🐸", // frog
        "🤖", // robot
        "👽", // alien
        "🎮", // video game
    )

    /** A disc's colour: its key (what's kept), its name, and the colour. */
    class Colour(val key: String, val name: Int, val argb: Int)

    /**
     * The discs' colours, soft as Memoji backgrounds are; the first by default, the pink of the owner's photo
     * (its disc measured 243, 203, 216).
     */
    val COLOURS = listOf(
        Colour("pink", R.string.profile_colour_pink, 0xFFF3CBD8.toInt()),
        Colour("peach", R.string.profile_colour_peach, 0xFFF8D2B4.toInt()),
        Colour("yellow", R.string.profile_colour_yellow, 0xFFF5E3A0.toInt()),
        Colour("green", R.string.profile_colour_green, 0xFFCDE6B8.toInt()),
        Colour("mint", R.string.profile_colour_mint, 0xFFB9E4D8.toInt()),
        Colour("sky", R.string.profile_colour_sky, 0xFFBDDCF4.toInt()),
        Colour("lavender", R.string.profile_colour_lavender, 0xFFD7CCF2.toInt()),
        Colour("grey", R.string.profile_colour_grey, 0xFFD9D9DE.toInt()),
    )

    /** The colour kept under `key`, or the first. */
    fun colour(key: String): Colour = COLOURS.firstOrNull { it.key == key } ?: COLOURS.first()

    /** Whether the pill tells the time 24-hour: `clock`'s way, or the TV's (`tvSays`) for [Clock.TV]. */
    fun twentyFourHour(clock: Clock, tvSays: Boolean) = when (clock) {
        Clock.TV -> tvSays
        Clock.TWELVE -> false
        Clock.TWENTY_FOUR -> true
    }

    /** The time as Apple TV's Home tells it: "9:41 AM", or "21:41". */
    fun time(now: Date, twentyFourHour: Boolean, locale: Locale = Locale.getDefault()): String =
        SimpleDateFormat(if (twentyFourHour) "H:mm" else "h:mm a", locale).format(now)

    // The pill, in dp (a dp is two of Apple's points), measured on the owner's photo against the time's capitals:
    // the pill 3.7 of them tall, the disc 3.1, the time 1.6 in from the pill's left end and 1.1 from the disc. On
    // Home the time is Callout, 15.5 sp of Inter Display, whose capitals are 11.3 dp.

    /** The pill's height, and its right edge on the grid's (AppleTv.SIDE); its top as the update's capsule's. */
    const val PILL_H = 42f
    const val PILL_TOP = 24f

    /** The time's start from the pill's left end, and its gap to the disc. */
    const val TIME_IN = 18f
    const val TIME_GAP = 12.5f

    /** The disc, 3.5 dp in from the pill's edge; with the focus it grows by [FOCUS_GROW], as tvOS lifts a focused button. */
    const val DISC = 35f
    const val DISC_IN = 3.5f
    const val FOCUS_GROW = 1.1f

    /** The emoji's size on its disc. */
    const val EMOJI_OF_DISC = 0.62f
}
