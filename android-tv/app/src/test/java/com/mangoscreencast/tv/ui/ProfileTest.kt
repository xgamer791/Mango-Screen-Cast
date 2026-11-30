package com.mangoscreencast.tv.ui

import java.io.File
import java.util.Calendar
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The profile in Home's pill (Profile): the time as Apple TV's Home tells it, and what a profile can be. */
class ProfileTest {
    private val at = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 29, 21, 41) }.time

    @Test
    fun twelveHourTimeIsAppleTvs() = assertEquals("9:41 PM", Profile.time(at, false, Locale.US))

    @Test
    fun twentyFourHourTime() = assertEquals("21:41", Profile.time(at, true, Locale.US))

    @Test
    fun theClockFollowsTheTvUnlessTheProfileSaysOtherwise() {
        assertTrue(Profile.twentyFourHour(Profile.Clock.TV, tvSays = true))
        assertFalse(Profile.twentyFourHour(Profile.Clock.TV, tvSays = false))
        assertFalse(Profile.twentyFourHour(Profile.Clock.TWELVE, tvSays = true))
        assertTrue(Profile.twentyFourHour(Profile.Clock.TWENTY_FOUR, tvSays = false))
    }

    @Test
    fun everyEmojiIsOneCodePointAndThereAreNoTwins() {
        assertEquals(Profile.EMOJIS.size, Profile.EMOJIS.toSet().size)
        for (emoji in Profile.EMOJIS) assertEquals("one code point: $emoji", 1, emoji.codePointCount(0, emoji.length))
    }

    @Test
    fun everyEmojiHasItsName() {
        val values = listOf(File("src/main/res/values"), File("app/src/main/res/values")).first { it.isDirectory }
        val strings = File(values, "strings.xml").readText()
        val array = Regex("<string-array name=\"profile_emoji_names\">(.*?)</string-array>", RegexOption.DOT_MATCHES_ALL)
            .find(strings)!!.groupValues[1]
        assertEquals(Profile.EMOJIS.size, Regex("<item>").findAll(array).count())
    }

    @Test
    fun coloursHaveTheirOwnKeysAndTheFirstIsThePhotosPink() {
        assertEquals(Profile.COLOURS.size, Profile.COLOURS.map { it.key }.toSet().size)
        assertEquals("pink", Profile.colour("nothing like it").key)
        assertEquals(0xFFF3CBD8.toInt(), Profile.COLOURS.first().argb)
    }
}
