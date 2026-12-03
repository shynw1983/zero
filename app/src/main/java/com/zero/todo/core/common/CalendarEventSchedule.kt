package com.zero.todo.core.common

import com.zero.todo.domain.model.CalendarEvent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class CalendarEventOccurrence(
    val event: CalendarEvent,
    val occurrenceStartMillis: Long,
    val occurrenceEndMillis: Long
)

private const val MAX_RECURRENCE_ITERATIONS = 4096

internal fun expandCalendarEventsForRange(
    events: List<CalendarEvent>,
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
    zoneId: ZoneId = ZoneId.systemDefault()
): Map<LocalDate, List<CalendarEventOccurrence>> {
    if (rangeEnd.isBefore(rangeStart) || events.isEmpty()) return emptyMap()

    val rangeStartMillis = ZeroDateFormatter.startOfDayMillis(rangeStart, zoneId)
    val rangeEndExclusiveMillis = ZeroDateFormatter.endOfDayExclusiveMillis(rangeEnd, zoneId)
    val byDate = mutableMapOf<LocalDate, MutableList<CalendarEventOccurrence>>()

    for (event in events) {
        if (event.isDeleted) continue
        val rule = RecurrenceRule.parse(event.recurrenceRule)
        if (rule == null) {
            addOccurrenceIfOverlapping(
                byDate = byDate,
                event = event,
                occStart = event.startMillis,
                occEnd = event.endMillis,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd,
                rangeStartMillis = rangeStartMillis,
                rangeEndExclusiveMillis = rangeEndExclusiveMillis,
                zoneId = zoneId
            )
            continue
        }

        val durationMillis = maxOf(0L, event.endMillis - event.startMillis)
        var occStart = event.startMillis
        var iterations = 0
        while (occStart < rangeEndExclusiveMillis && iterations < MAX_RECURRENCE_ITERATIONS) {
            val occEnd = occStart + durationMillis
            addOccurrenceIfOverlapping(
                byDate = byDate,
                event = event,
                occStart = occStart,
                occEnd = occEnd,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd,
                rangeStartMillis = rangeStartMillis,
                rangeEndExclusiveMillis = rangeEndExclusiveMillis,
                zoneId = zoneId
            )
            val nextStart = rule.nextOccurrenceMillis(
                fromMillis = occStart,
                zoneId = zoneId,
                seriesAnchorMillis = event.startMillis
            )
            if (nextStart <= occStart) break
            occStart = nextStart
            iterations++
        }
    }

    val order = compareBy<CalendarEventOccurrence>(
        { !it.event.isAllDay },
        { it.occurrenceStartMillis },
        { it.event.title.lowercase() },
        { it.event.id }
    )
    return byDate.mapValues { (_, list) -> list.sortedWith(order) }
}

private fun addOccurrenceIfOverlapping(
    byDate: MutableMap<LocalDate, MutableList<CalendarEventOccurrence>>,
    event: CalendarEvent,
    occStart: Long,
    occEnd: Long,
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
    rangeStartMillis: Long,
    rangeEndExclusiveMillis: Long,
    zoneId: ZoneId
) {
    if (event.isAllDay) {
        val startDate = Instant.ofEpochMilli(occStart).atZone(zoneId).toLocalDate()
        val endDate = if (occEnd <= occStart) {
            startDate
        } else {
            val endLocal = Instant.ofEpochMilli(occEnd).atZone(zoneId)
            val adjusted = if (endLocal.hour == 0 && endLocal.minute == 0 && endLocal.second == 0 && endLocal.nano == 0) {
                endLocal.toLocalDate().minusDays(1)
            } else {
                endLocal.toLocalDate()
            }
            if (adjusted.isBefore(startDate)) startDate else adjusted
        }
        if (endDate.isBefore(rangeStart) || startDate.isAfter(rangeEnd)) return
        val first = if (startDate.isBefore(rangeStart)) rangeStart else startDate
        val last = if (endDate.isAfter(rangeEnd)) rangeEnd else endDate
        val occurrence = CalendarEventOccurrence(event, occStart, occEnd)
        var cursor = first
        while (!cursor.isAfter(last)) {
            byDate.getOrPut(cursor) { mutableListOf() }.add(occurrence)
            cursor = cursor.plusDays(1)
        }
        return
    }

    val effectiveEnd = if (occEnd <= occStart) occStart + 1L else occEnd
    if (occStart >= rangeEndExclusiveMillis || effectiveEnd <= rangeStartMillis) return

    val firstDate = maxOf(
        rangeStart,
        Instant.ofEpochMilli(occStart).atZone(zoneId).toLocalDate()
    )
    val lastInstant = effectiveEnd - 1L
    val lastDate = minOf(
        rangeEnd,
        Instant.ofEpochMilli(lastInstant).atZone(zoneId).toLocalDate()
    )
    val occurrence = CalendarEventOccurrence(event, occStart, occEnd)
    var cursor = firstDate
    while (!cursor.isAfter(lastDate)) {
        val dayStart = ZeroDateFormatter.startOfDayMillis(cursor, zoneId)
        val dayEnd = ZeroDateFormatter.endOfDayExclusiveMillis(cursor, zoneId)
        if (occStart < dayEnd && effectiveEnd > dayStart) {
            byDate.getOrPut(cursor) { mutableListOf() }.add(occurrence)
        }
        cursor = cursor.plusDays(1)
    }
}

internal fun nextEventReminderMillis(
    event: CalendarEvent,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault()
): Long? {
    if (event.isDeleted) return null
    val minutesBefore = event.reminderMinutesBefore ?: return null
    val offsetMillis = minutesBefore.coerceAtLeast(0).toLong() * 60_000L
    val rule = RecurrenceRule.parse(event.recurrenceRule)
    if (rule == null) {
        val trigger = event.startMillis - offsetMillis
        return trigger.takeIf { it > nowMillis }
    }
    var occStart = event.startMillis
    var iterations = 0
    while (iterations < MAX_RECURRENCE_ITERATIONS) {
        val trigger = occStart - offsetMillis
        if (trigger > nowMillis) return trigger
        val next = rule.nextOccurrenceMillis(
            fromMillis = occStart,
            zoneId = zoneId,
            seriesAnchorMillis = event.startMillis
        )
        if (next <= occStart) return null
        occStart = next
        iterations++
    }
    return null
}

internal fun localDatesToUtcAllDayMillis(
    startDate: LocalDate,
    endDateInclusive: LocalDate
): Pair<Long, Long> {
    val safeEnd = if (endDateInclusive.isBefore(startDate)) startDate else endDateInclusive
    val startUtc = startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val endUtc = safeEnd.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    return startUtc to endUtc
}
