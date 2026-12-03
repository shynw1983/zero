package com.zero.todo.core.common

import com.zero.todo.R
import com.zero.todo.domain.model.CalendarEvent
import com.zero.todo.domain.model.CalendarWeekStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class CalendarEventScheduleTest {
    private val zone = ZoneId.of("Asia/Tokyo")

    @Test
    fun `week start rotates headers and computes week boundaries for Sunday Monday Saturday`() {
        val friday = LocalDate.of(2026, 12, 4)
        assertEquals(LocalDate.of(2026, 11, 29), CalendarWeekStart.SUNDAY.weekStartFor(friday))
        assertEquals(LocalDate.of(2026, 12, 5), CalendarWeekStart.SUNDAY.weekEndFor(friday))
        assertEquals(DayOfWeek.SATURDAY, CalendarWeekStart.SUNDAY.lastDayOfWeek)
        assertEquals(R.string.cal_weekday_sun, CalendarWeekStart.SUNDAY.weekdayHeaderRes().first())
        assertEquals(R.string.cal_weekday_sat, CalendarWeekStart.SUNDAY.weekdayHeaderRes().last())

        assertEquals(LocalDate.of(2026, 11, 30), CalendarWeekStart.MONDAY.weekStartFor(friday))
        assertEquals(R.string.cal_weekday_mon, CalendarWeekStart.MONDAY.weekdayHeaderRes().first())

        assertEquals(LocalDate.of(2026, 11, 28), CalendarWeekStart.SATURDAY.weekStartFor(friday))
        assertEquals(R.string.cal_weekday_sat, CalendarWeekStart.SATURDAY.weekdayHeaderRes().first())
    }

    @Test
    fun `expands multi-day and recurring events across visible range`() {
        val dec02 = LocalDate.of(2026, 12, 2)
        val dec04 = LocalDate.of(2026, 12, 4)
        val trip = CalendarEvent(
            id = "trip",
            title = "Osaka Trip",
            startMillis = dec02.atStartOfDay(zone).toInstant().toEpochMilli(),
            endMillis = LocalDate.of(2026, 12, 4).atStartOfDay(zone).toInstant().toEpochMilli(),
            isAllDay = true,
            location = "Osaka"
        )
        val standup = CalendarEvent(
            id = "standup",
            title = "Standup",
            startMillis = dec02.atTime(9, 30).atZone(zone).toInstant().toEpochMilli(),
            endMillis = dec02.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(),
            recurrenceRule = "FREQ=DAILY"
        )

        val expanded = expandCalendarEventsForRange(
            events = listOf(trip, standup),
            rangeStart = LocalDate.of(2026, 12, 1),
            rangeEnd = dec04,
            zoneId = zone
        )

        assertEquals(listOf("trip", "standup"), expanded[dec02]?.map { it.event.id })
        assertEquals(listOf("trip", "standup"), expanded[LocalDate.of(2026, 12, 3)]?.map { it.event.id })
        // All-day exclusive midnight on Dec 4 means trip ends Dec 3
        assertEquals(listOf("standup"), expanded[dec04]?.map { it.event.id })
    }

    @Test
    fun `computes next reminder timestamp for recurring event`() {
        val start = LocalDate.of(2026, 12, 4).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val event = CalendarEvent(
            id = "sync",
            title = "Weekly Sync",
            startMillis = start,
            endMillis = start + 3_600_000L,
            recurrenceRule = "FREQ=WEEKLY",
            reminderMinutesBefore = 15
        )
        val afterFirstReminder = start - 10 * 60_000L
        val nextTrigger = nextEventReminderMillis(event, afterFirstReminder, zone)
        val expectedNextStart = LocalDate.of(2026, 12, 11).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedNextStart - 15 * 60_000L, nextTrigger)

        assertNull(nextEventReminderMillis(event.copy(reminderMinutesBefore = null), afterFirstReminder, zone))
    }
}
