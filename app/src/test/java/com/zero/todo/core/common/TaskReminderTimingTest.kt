package com.zero.todo.core.common

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TaskReminderTimingTest {
    private val zone = ZoneId.of("America/New_York")
    private fun time(local: String) = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

    @Test fun weekPresetsUseLocalCalendarDaysAcrossClockChanges() {
        val due = time("2027-03-16T00:00")
        val early = TaskReminderTiming.trigger(due, true, 14 * 1440, 8 * 60 + 30, zone)
        assertEquals(time("2027-03-02T08:30"), early)
        assertEquals(time("2027-03-16T08:30"), TaskReminderTiming.moved(due, early,
            time("2027-03-30T00:00"), true, true, zone = zone))
        val timed = time("2027-11-09T16:45")
        val week = TaskReminderTiming.trigger(timed, false, 7 * 1440, 540, zone)
        assertEquals(time("2027-11-02T16:45"), week)
        assertEquals(time("2027-11-09T14:00"), TaskReminderTiming.moved(timed, week,
            time("2027-11-16T14:00"), false, false, zone = zone))
        assertEquals(timed - 300_000L, TaskReminderTiming.trigger(timed, false, 5, 540, zone))
    }
}
