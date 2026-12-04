package com.zero.todo.core.common

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object TaskReminderTiming {
    private val dayLeads = setOf(1L, 7L, 14L)

    fun trigger(due: Long, allDay: Boolean, minutesBefore: Int, allDayMinutes: Int, zone: ZoneId): Long {
        val deadline = Instant.ofEpochMilli(due).atZone(zone)
        val clock = if (allDay) LocalTime.ofSecondOfDay(allDayMinutes.coerceIn(0, 1439) * 60L) else deadline.toLocalTime()
        val days = minutesBefore / 1440L
        if (minutesBefore % 1440 == 0 && days in dayLeads) {
            return deadline.toLocalDate().minusDays(days).atTime(clock).atZone(zone).toInstant().toEpochMilli()
        }
        val base = if (allDay) deadline.toLocalDate().atTime(clock).atZone(zone).toInstant().toEpochMilli() else due
        return base - minutesBefore * 60_000L
    }

    /** Preserve a day-based reminder's local clock across daylight-saving transitions. */
    fun moved(oldDue: Long, reminder: Long, newDue: Long, oldAllDay: Boolean, newAllDay: Boolean,
              allDayMinutes: Int = 540, zone: ZoneId = ZoneId.systemDefault()): Long {
        val old = Instant.ofEpochMilli(oldDue).atZone(zone)
        val alarm = Instant.ofEpochMilli(reminder).atZone(zone)
        val days = ChronoUnit.DAYS.between(alarm.toLocalDate(), old.toLocalDate())
        if (days in dayLeads) {
            if (oldAllDay && newAllDay) {
                return Instant.ofEpochMilli(newDue).atZone(zone).toLocalDate().minusDays(days)
                    .atTime(alarm.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
            }
            val minutes = (days * 1440).toInt()
            if (trigger(oldDue, oldAllDay, minutes, allDayMinutes, zone) == reminder) {
                return trigger(newDue, newAllDay, minutes, allDayMinutes, zone)
            }
        }
        return newDue - (oldDue - reminder)
    }
}
