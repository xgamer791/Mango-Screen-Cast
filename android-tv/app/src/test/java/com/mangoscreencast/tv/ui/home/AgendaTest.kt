package com.mangoscreencast.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** Calendars' iCal files read as the Calendar widget shows them, repeats laid out over the days kept. */
class AgendaTest {
    private val chicago = TimeZone.getTimeZone("America/Chicago")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0, zone: TimeZone = chicago) =
        Calendar.getInstance(zone).apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }.timeInMillis

    /** Saturday 28 November 2026 to five weeks on, as WidgetData keeps them. */
    private val from = at(2026, 11, 28)
    private val until = from + 36 * Agenda.DAY_MS

    private fun ics(vararg events: String) = (listOf("BEGIN:VCALENDAR", "VERSION:2.0") +
        events.flatMap { listOf("BEGIN:VEVENT") + it.trimIndent().lines() + "END:VEVENT" } + "END:VCALENDAR").joinToString("\r\n")

    private fun read(vararg events: String) = Agenda.parse(ics(*events), from, until, chicago)

    @Test
    fun aTimedEventInItsZoneWithItsPlace() {
        val events = read("""
            UID:1
            DTSTART;TZID=America/Chicago:20261130T140000
            DTEND;TZID=America/Chicago:20261130T150000
            SUMMARY:Dentist
            LOCATION:Main St\, Suite 2
        """)
        assertEquals(listOf(Agenda.Event("Dentist", at(2026, 11, 30, 14), at(2026, 11, 30, 15), false, "Main St, Suite 2")), events)
    }

    @Test
    fun utcTimesFloatingTimesAndAllDayOnes() {
        val events = read(
            """
            UID:2
            DTSTART:20261201T180000Z
            DURATION:PT1H30M
            SUMMARY:Call
            """,
            """
            UID:3
            DTSTART;VALUE=DATE:20261203
            DTEND;VALUE=DATE:20261204
            SUMMARY:Holiday
            """,
        )
        assertEquals(at(2026, 12, 1, 18, zone = TimeZone.getTimeZone("UTC")), events[0].start)
        assertEquals(events[0].start + 90 * 60_000L, events[0].end)
        assertFalse(events[0].allDay)
        assertEquals(Agenda.Event("Holiday", at(2026, 12, 3), at(2026, 12, 4), true, null), events[1])
    }

    @Test
    fun foldedLinesAndEscapesAreJoined() {
        val events = Agenda.parse("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:4\r\nDTSTART:20261202T150000Z\r\nSUMMARY:Spurs watch\r\n  party\\; bring chips\r\nEND:VEVENT\r\nEND:VCALENDAR", from, until, chicago)
        assertEquals("Spurs watch party; bring chips", events.single().title)
        assertNull(events.single().place)
    }

    @Test
    fun weeklyOnTwoDaysForACount() {
        val events = read("""
            UID:5
            DTSTART;TZID=America/Chicago:20261130T090000
            DTEND;TZID=America/Chicago:20261130T093000
            RRULE:FREQ=WEEKLY;BYDAY=MO,WE;COUNT=4
            SUMMARY:Standup
        """)
        assertEquals(listOf(at(2026, 11, 30, 9), at(2026, 12, 2, 9), at(2026, 12, 7, 9), at(2026, 12, 9, 9)), events.map { it.start })
    }

    @Test
    fun monthlyOnTheSecondTuesdayAndYearlyFromLongAgo() {
        val events = read(
            """
            UID:6
            DTSTART;TZID=America/Chicago:20260113T190000
            RRULE:FREQ=MONTHLY;BYDAY=2TU
            SUMMARY:Book club
            """,
            """
            UID:7
            DTSTART;VALUE=DATE:19901205
            RRULE:FREQ=YEARLY
            SUMMARY:Birthday
            """,
        )
        assertEquals(listOf("Birthday" to at(2026, 12, 5), "Book club" to at(2026, 12, 8, 19), "Book club" to at(2027, 1, 12, 19)).filter { it.second < until },
            events.map { it.title to it.start })
    }

    @Test
    fun dailyFromYearsBackSkipsItsExceptionsAndItsMovedOne() {
        val events = read(
            """
            UID:8
            DTSTART;TZID=America/Chicago:20200101T080000
            DTEND;TZID=America/Chicago:20200101T081500
            RRULE:FREQ=DAILY;UNTIL=20261203T235959Z
            EXDATE;TZID=America/Chicago:20261201T080000
            SUMMARY:Walk
            """,
            """
            UID:8
            RECURRENCE-ID;TZID=America/Chicago:20261202T080000
            DTSTART;TZID=America/Chicago:20261202T100000
            DTEND;TZID=America/Chicago:20261202T101500
            SUMMARY:Walk (late)
            """,
        )
        assertEquals(
            listOf(
                "Walk" to at(2026, 11, 28, 8),
                "Walk" to at(2026, 11, 29, 8),
                "Walk" to at(2026, 11, 30, 8),
                "Walk (late)" to at(2026, 12, 2, 10),
                "Walk" to at(2026, 12, 3, 8),
            ),
            events.map { it.title to it.start },
        )
    }

    @Test
    fun cancelledEventsAreLeftOut() {
        val events = read("""
            UID:9
            DTSTART:20261202T150000Z
            STATUS:CANCELLED
            SUMMARY:Gone
        """)
        assertTrue(events.isEmpty())
    }

    @Test
    fun keptRowsReadBack() {
        val events = listOf(Agenda.Event("A", 1L, 2L, false, "Here"), Agenda.Event("B", 3L, 4L, true, null))
        assertEquals(events, Agenda.fromJson(Agenda.toJson(events)))
        assertEquals("https://p01-caldav.icloud.com/published/2/x", Agenda.address("webcal://p01-caldav.icloud.com/published/2/x"))
    }
}
