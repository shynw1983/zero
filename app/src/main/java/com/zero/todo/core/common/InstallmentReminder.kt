package com.zero.todo.core.common

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A deadline-relative preset or a local clock on a day relative to the deadline. */
internal object InstallmentReminder {
    private val presets = setOf(0, 5, 15, 60, 1440, 10080, 20160)

    fun inherit(due: Long?, alarm: Long?, allDay: Boolean, saved: String?, defaultClock: Int,
                zone: ZoneId = ZoneId.systemDefault()): String? {
        if (alarm == null) return saved.takeIf { due == null }
        val alarmLocal = Instant.ofEpochMilli(alarm).atZone(zone)
        val alarmMinute = alarmLocal.hour * 60 + alarmLocal.minute
        if (due == null) return "clock:0:$alarmMinute"
        if (resolve(saved, due, allDay, zone) == alarm) return saved
        val deadline = Instant.ofEpochMilli(due).atZone(zone)
        val clock = if (allDay) defaultClock.coerceIn(0, 1439) else deadline.hour * 60 + deadline.minute
        val lead = presets.firstOrNull { TaskReminderTiming.trigger(due, allDay, it, clock, zone) == alarm }
        if (lead != null) return "preset:$lead:$clock"
        val days = ChronoUnit.DAYS.between(alarmLocal.toLocalDate(), deadline.toLocalDate())
        return "clock:$days:$alarmMinute"
    }

    fun resolve(rule: String?, due: Long, allDay: Boolean, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val parts = rule?.split(':') ?: return null
        if (parts.size != 3) return null
        val value = parts[1].toIntOrNull() ?: return null
        val clock = parts[2].toIntOrNull()?.takeIf { it in 0..1439 } ?: return null
        return when (parts[0]) {
            "preset" -> value.takeIf { it in presets }?.let { TaskReminderTiming.trigger(due, allDay, it, clock, zone) }
            "clock" -> runCatching {
                Instant.ofEpochMilli(due).atZone(zone).toLocalDate().minusDays(value.toLong())
                    .atTime(LocalTime.ofSecondOfDay(clock * 60L)).atZone(zone).toInstant().toEpochMilli()
            }.getOrNull()
            else -> null
        }
    }
}
