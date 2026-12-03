package com.zero.todo.core.common

import android.content.Intent
import android.provider.CalendarContract
import com.zero.todo.domain.model.CalendarEvent
import com.zero.todo.domain.model.TaskItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val ICS_DATE = DateTimeFormatter.BASIC_ISO_DATE
private val ICS_LOCAL_DATETIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
private val ICS_UTC_DATETIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

internal fun escapeIcsText(value: String): String =
    value
        .replace("\\", "\\\\")
        .replace("\r\n", "\n")
        .replace("\r", "\n")
        .replace("\n", "\\n")
        .replace(";", "\\;")
        .replace(",", "\\,")

internal fun exportTasksToIcs(
    tasks: List<TaskItem>,
    zoneId: ZoneId = ZoneId.systemDefault(),
    nowMillis: Long = System.currentTimeMillis(),
    calendarEvents: List<CalendarEvent> = emptyList()
): String {
    val stamp = ICS_UTC_DATETIME.format(Instant.ofEpochMilli(nowMillis))
    val out = StringBuilder()
    fun line(raw: String) {
        out.append(raw).append("\r\n")
    }
    line("BEGIN:VCALENDAR")
    line("VERSION:2.0")
    line("PRODID:-//ZERO//ZERO Todo//EN")
    line("CALSCALE:GREGORIAN")

    for (task in tasks) {
        if (task.isDeleted || task.isCompleted) continue
        val planDate = task.plannedDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (planDate != null) {
            emitEvent(
                uid = "plan-${task.id}@zero.todo",
                stamp = stamp,
                task = task,
                allDay = task.plannedStartMinute == null,
                startDate = planDate,
                startMinute = task.plannedStartMinute,
                durationMinutes = task.estimatedMinutes ?: 15,
                zoneId = zoneId,
                emit = ::line
            )
            continue
        }
        val due = task.dueDate ?: continue
        val dueLocal = Instant.ofEpochMilli(due).atZone(zoneId)
        emitEvent(
            uid = "due-${task.id}@zero.todo",
            stamp = stamp,
            task = task,
            allDay = task.isAllDay,
            startDate = dueLocal.toLocalDate(),
            startMinute = if (task.isAllDay) null else dueLocal.hour * 60 + dueLocal.minute,
            durationMinutes = 30,
            zoneId = zoneId,
            emit = ::line
        )
    }
    for (event in calendarEvents) {
        if (event.isDeleted) continue
        emitCalendarEvent(stamp, event, zoneId, ::line)
    }
    line("END:VCALENDAR")
    return out.toString()
}

private fun emitCalendarEvent(
    stamp: String,
    event: CalendarEvent,
    zoneId: ZoneId,
    emit: (String) -> Unit
) {
    emit("BEGIN:VEVENT")
    emit("UID:event-${event.id}@zero.todo")
    emit("DTSTAMP:$stamp")
    if (event.isAllDay) {
        val startDate = Instant.ofEpochMilli(event.startMillis).atZone(zoneId).toLocalDate()
        val endRaw = Instant.ofEpochMilli(maxOf(event.startMillis, event.endMillis)).atZone(zoneId)
        val endExclusive = if (endRaw.toLocalDate().isAfter(startDate) && endRaw.hour == 0 && endRaw.minute == 0) {
            endRaw.toLocalDate()
        } else {
            maxOf(startDate, endRaw.toLocalDate()).plusDays(1)
        }
        emit("DTSTART;VALUE=DATE:${ICS_DATE.format(startDate)}")
        emit("DTEND;VALUE=DATE:${ICS_DATE.format(endExclusive)}")
    } else {
        val start = Instant.ofEpochMilli(event.startMillis).atZone(zoneId).toLocalDateTime()
        val end = Instant.ofEpochMilli(maxOf(event.startMillis, event.endMillis)).atZone(zoneId).toLocalDateTime()
        emit("DTSTART;TZID=${zoneId.id}:${ICS_LOCAL_DATETIME.format(start)}")
        emit("DTEND;TZID=${zoneId.id}:${ICS_LOCAL_DATETIME.format(end)}")
    }
    emit("SUMMARY:${escapeIcsText(event.title)}")
    if (event.location.isNotBlank()) {
        emit("LOCATION:${escapeIcsText(event.location)}")
    }
    if (event.notes.isNotBlank()) {
        emit("DESCRIPTION:${escapeIcsText(event.notes)}")
    }
    if (event.url.isNotBlank()) {
        emit("URL:${event.url.trim()}")
    }
    RecurrenceRule.parse(event.recurrenceRule)?.let { rule ->
        emit("RRULE:${rule.toRruleString()}")
    }
    event.reminderMinutesBefore?.let { mins ->
        emit("BEGIN:VALARM")
        emit("ACTION:DISPLAY")
        emit("DESCRIPTION:${escapeIcsText(event.title)}")
        emit("TRIGGER:-PT${mins.coerceAtLeast(0)}M")
        emit("END:VALARM")
    }
    emit("END:VEVENT")
}

private fun emitEvent(
    uid: String,
    stamp: String,
    task: TaskItem,
    allDay: Boolean,
    startDate: LocalDate,
    startMinute: Int?,
    durationMinutes: Int,
    zoneId: ZoneId,
    emit: (String) -> Unit
) {
    emit("BEGIN:VEVENT")
    emit("UID:$uid")
    emit("DTSTAMP:$stamp")
    if (allDay || startMinute == null) {
        emit("DTSTART;VALUE=DATE:${ICS_DATE.format(startDate)}")
        emit("DTEND;VALUE=DATE:${ICS_DATE.format(startDate.plusDays(1))}")
    } else {
        val clamped = startMinute.coerceIn(0, 23 * 60 + 59)
        val start = LocalDateTime.of(startDate, java.time.LocalTime.of(clamped / 60, clamped % 60))
        val end = start.plusMinutes(durationMinutes.coerceAtLeast(15).toLong())
        emit("DTSTART;TZID=${zoneId.id}:${ICS_LOCAL_DATETIME.format(start)}")
        emit("DTEND;TZID=${zoneId.id}:${ICS_LOCAL_DATETIME.format(end)}")
    }
    emit("SUMMARY:${escapeIcsText(task.title)}")
    if (task.description.isNotBlank()) {
        emit("DESCRIPTION:${escapeIcsText(task.description)}")
    }
    emit("END:VEVENT")
}

internal fun buildSystemCalendarIntent(
    task: TaskItem,
    zoneId: ZoneId = ZoneId.systemDefault()
): Intent? {
    val planDate = task.plannedDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val (beginMillis, endMillis, allDay) = when {
        planDate != null && task.plannedStartMinute != null -> {
            val minute = task.plannedStartMinute.coerceIn(0, 23 * 60 + 59)
            val start = planDate.atTime(minute / 60, minute % 60).atZone(zoneId)
            val end = start.plusMinutes((task.estimatedMinutes ?: 30).coerceAtLeast(15).toLong())
            Triple(start.toInstant().toEpochMilli(), end.toInstant().toEpochMilli(), false)
        }
        planDate != null -> {
            val start = planDate.atStartOfDay(zoneId)
            val end = planDate.plusDays(1).atStartOfDay(zoneId)
            Triple(start.toInstant().toEpochMilli(), end.toInstant().toEpochMilli(), true)
        }
        task.dueDate != null -> {
            val startMillis = task.dueDate
            val endMillis = if (task.isAllDay) {
                Instant.ofEpochMilli(startMillis).atZone(zoneId).toLocalDate().plusDays(1)
                    .atStartOfDay(zoneId).toInstant().toEpochMilli()
            } else {
                startMillis + 30L * 60_000L
            }
            Triple(startMillis, endMillis, task.isAllDay)
        }
        else -> return null
    }
    return Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, task.title)
        if (task.description.isNotBlank()) {
            putExtra(CalendarContract.Events.DESCRIPTION, task.description)
        }
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMillis)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
    }
}
