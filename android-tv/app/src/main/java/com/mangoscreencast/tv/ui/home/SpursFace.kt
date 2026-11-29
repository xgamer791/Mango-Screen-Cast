package com.mangoscreencast.tv.ui.home

import java.util.Calendar
import java.util.TimeZone

/**
 * What the Spurs widget shows, as Apple Sports does: the Spurs and their opponent facing each other with
 * their records, and between them one large thing under a small line. Before the game its day and time;
 * during it the score and the period and clock; after it the result, until 6 the next morning (from the
 * last of it Mango saw, `lastPlayed`, once ESPN has moved on to the next game). Under them where to watch
 * and the arena.
 */
data class SpursFace(
    val spurs: Spurs.Side,
    val spursRecord: String,
    val opponent: Spurs.Side,
    val opponentRecord: String,
    val top: String,
    val big: String,
    val small: String?,
    val watch: String,
    val venue: String,
) {
    companion object {
        fun of(team: Spurs.Team, opponentRecord: String?, lastPlayed: Spurs.Game?, now: Long, zone: TimeZone): SpursFace? {
            val next = team.game
            val shown = if (lastPlayed != null && lastPlayed.id != next?.id && now < sixNextMorning(lastPlayed.start, zone)) {
                lastPlayed.copy(state = Spurs.State.FINAL)
            } else {
                next ?: return null
            }
            val score = "${shown.spurs.score ?: 0}–${shown.opponent.score ?: 0}"
            val (top, big, small) = when (shown.state) {
                Spurs.State.PRE -> {
                    val (time, meridiem) = Spurs.timeWords(shown.start, zone)
                    Triple(Spurs.dayWords(shown.start, now, zone), time, meridiem)
                }
                Spurs.State.LIVE -> Triple(Spurs.liveWords(shown.period, shown.clock, shown.statusName), score, null)
                Spurs.State.FINAL -> Triple(Spurs.finalWords(shown.spurs.score ?: 0, shown.opponent.score ?: 0), score, null)
            }
            return SpursFace(
                spurs = shown.spurs,
                spursRecord = team.record.orEmpty(),
                opponent = shown.opponent,
                opponentRecord = opponentRecord.orEmpty(),
                top = top,
                big = big,
                small = small,
                watch = shown.watch.joinToString(" · "),
                venue = shown.venue,
            )
        }

        /** 6 in the morning of the day after the game's own day. */
        private fun sixNextMorning(start: Long, zone: TimeZone): Long =
            Calendar.getInstance(zone).apply {
                timeInMillis = start
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 6)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
    }
}
