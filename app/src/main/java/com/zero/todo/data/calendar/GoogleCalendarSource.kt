package com.zero.todo.data.calendar

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.common.localDatesToUtcAllDayMillis
import com.zero.todo.domain.model.CalendarEventDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

internal data class DeviceCalendarInfo(
    val id: Long,
    val displayName: String,
    val accountName: String = "",
    val accountType: String = "",
    val ownerAccount: String = "",
    val color: Int? = null,
    val canWrite: Boolean = false,
    val maxReminders: Int? = null,
    val allowedReminders: Set<Int>? = null,
    val isPrimary: Boolean = false
)

internal data class GoogleCalendarEvent(
    val eventId: Long,
    val title: String?,
    val calendarName: String?,
    val beginsAt: Long,
    val endsAt: Long,
    val isAllDay: Boolean,
    val calendarId: Long = 0L,
    val location: String? = null,
    val description: String? = null,
    val rrule: String? = null,
    val color: Int? = null,
    val canWrite: Boolean = false,
    val reminderMinutesBefore: Int? = null
) {
    val occurrenceKey: String get() = "$eventId:$beginsAt"
}

internal sealed interface GoogleCalendarDay {
    data object PermissionRequired : GoogleCalendarDay
    data object Loading : GoogleCalendarDay
    data object NoCalendars : GoogleCalendarDay
    data object Unavailable : GoogleCalendarDay
    data class Ready(val events: List<GoogleCalendarEvent>) : GoogleCalendarDay
}

internal sealed interface GoogleCalendarRange {
    data object PermissionRequired : GoogleCalendarRange
    data object Loading : GoogleCalendarRange
    data object NoCalendars : GoogleCalendarRange
    data object Unavailable : GoogleCalendarRange
    data class Ready(val eventsByDate: Map<LocalDate, List<GoogleCalendarEvent>>) : GoogleCalendarRange
}

internal class CalendarDayWindow(date: LocalDate, zone: ZoneId) {
    private val localStart = ZeroDateFormatter.startOfDayMillis(date, zone)
    private val localEnd = ZeroDateFormatter.endOfDayExclusiveMillis(date, zone)
    // Android encodes all-day dates at UTC midnight, independent of the device time zone.
    private val utcStart = ZeroDateFormatter.startOfDayMillis(date, ZoneOffset.UTC)
    private val utcEnd = ZeroDateFormatter.endOfDayExclusiveMillis(date, ZoneOffset.UTC)

    val queryStart = minOf(localStart, utcStart)
    val queryEnd = maxOf(localEnd, utcEnd)

    fun overlaps(beginsAt: Long, endsAt: Long, isAllDay: Boolean): Boolean {
        val dayStart = if (isAllDay) utcStart else localStart
        val dayEnd = if (isAllDay) utcEnd else localEnd
        return if (endsAt <= beginsAt) {
            beginsAt in dayStart until dayEnd
        } else {
            beginsAt < dayEnd && endsAt > dayStart
        }
    }
}

internal class GoogleCalendarSource(private val resolver: ContentResolver) {

    fun observeDay(date: LocalDate, zone: ZoneId): Flow<GoogleCalendarDay> = observeChanges()
        .map {
            try {
                readDay(date, zone)
            } catch (error: CancellationException) {
                throw error
            } catch (_: SecurityException) {
                GoogleCalendarDay.PermissionRequired
            } catch (_: RuntimeException) {
                GoogleCalendarDay.Unavailable
            }
        }
        .catch { error ->
            when (error) {
                is CancellationException -> throw error
                is SecurityException -> emit(GoogleCalendarDay.PermissionRequired)
                is RuntimeException -> emit(GoogleCalendarDay.Unavailable)
                else -> throw error
            }
        }
        .flowOn(Dispatchers.IO)

    fun observeRange(startDate: LocalDate, endDate: LocalDate, zone: ZoneId): Flow<GoogleCalendarRange> = observeChanges()
        .map {
            try {
                readRange(startDate, endDate, zone)
            } catch (error: CancellationException) {
                throw error
            } catch (_: SecurityException) {
                GoogleCalendarRange.PermissionRequired
            } catch (_: RuntimeException) {
                GoogleCalendarRange.Unavailable
            }
        }
        .catch { error ->
            when (error) {
                is CancellationException -> throw error
                is SecurityException -> emit(GoogleCalendarRange.PermissionRequired)
                is RuntimeException -> emit(GoogleCalendarRange.Unavailable)
                else -> throw error
            }
        }
        .flowOn(Dispatchers.IO)

    private fun observeChanges(): Flow<Unit> = callbackFlow<Unit> {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        trySend(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    internal fun listCalendars(): List<DeviceCalendarInfo>? {
        return resolver.query(
            Calendars.CONTENT_URI,
            arrayOf(
                Calendars._ID,
                Calendars.CALENDAR_DISPLAY_NAME,
                Calendars.ACCOUNT_NAME,
                Calendars.ACCOUNT_TYPE,
                Calendars.OWNER_ACCOUNT,
                Calendars.CALENDAR_ACCESS_LEVEL,
                Calendars.CALENDAR_COLOR,
                Calendars.IS_PRIMARY, Calendars.MAX_REMINDERS, Calendars.ALLOWED_REMINDERS
            ),
            "${Calendars.VISIBLE} = 1",
            null,
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(Calendars._ID)
            val nameIdx = cursor.getColumnIndex(Calendars.CALENDAR_DISPLAY_NAME)
            if (idIdx < 0 || nameIdx < 0) return@use emptyList()
            val acctNameIdx = cursor.getColumnIndex(Calendars.ACCOUNT_NAME)
            val acctTypeIdx = cursor.getColumnIndex(Calendars.ACCOUNT_TYPE)
            val ownerIdx = cursor.getColumnIndex(Calendars.OWNER_ACCOUNT)
            val accessIdx = cursor.getColumnIndex(Calendars.CALENDAR_ACCESS_LEVEL)
            val colorIdx = cursor.getColumnIndex(Calendars.CALENDAR_COLOR)
            val primaryIdx = cursor.getColumnIndex(Calendars.IS_PRIMARY)

            buildList<DeviceCalendarInfo> {
                while (cursor.moveToNext()) {
                    val access = cursor.optInt(accessIdx, Calendars.CAL_ACCESS_READ)
                    val accountType = cursor.optString(acctTypeIdx).orEmpty()
                    add(
                        DeviceCalendarInfo(
                            id = cursor.getLong(idIdx),
                            displayName = cursor.optString(nameIdx).orEmpty(),
                            accountName = cursor.optString(acctNameIdx).orEmpty(),
                            accountType = accountType,
                            ownerAccount = cursor.optString(ownerIdx).orEmpty(),
                            color = cursor.optNullableInt(colorIdx),
                            canWrite = access >= Calendars.CAL_ACCESS_CONTRIBUTOR,
                            maxReminders = cursor.optNullableInt(cursor.getColumnIndex(Calendars.MAX_REMINDERS)),
                            allowedReminders = cursor.optString(cursor.getColumnIndex(Calendars.ALLOWED_REMINDERS))
                                ?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.toSet(),
                            isPrimary = cursor.optInt(primaryIdx, 0) == 1
                        )
                    )
                }
            }.sortedWith(
                compareByDescending<DeviceCalendarInfo> { it.accountType == "com.google" }
                    .thenByDescending { it.isPrimary }
                    .thenBy { it.displayName.lowercase() }
            )
        }
    }

    internal fun listWritableCalendars(): List<DeviceCalendarInfo> =
        runCatching { listCalendars().orEmpty().filter { it.canWrite } }.getOrDefault(emptyList())

    internal fun readDay(date: LocalDate, zone: ZoneId): GoogleCalendarDay {
        val calendars = listCalendars() ?: return GoogleCalendarDay.Unavailable
        if (calendars.isEmpty()) return GoogleCalendarDay.NoCalendars
        val events = queryInstances(calendars.associateBy { it.id }, date, date, zone)
            ?: return GoogleCalendarDay.Unavailable
        val window = CalendarDayWindow(date, zone)
        val filtered = events.filter { window.overlaps(it.beginsAt, it.endsAt, it.isAllDay) }
        return GoogleCalendarDay.Ready(
            filtered.sortedWith(
                compareBy<GoogleCalendarEvent> { !it.isAllDay }.thenBy { it.beginsAt }.thenBy { it.eventId }
            )
        )
    }

    internal fun readRange(startDate: LocalDate, endDate: LocalDate, zone: ZoneId): GoogleCalendarRange {
        if (endDate.isBefore(startDate)) return GoogleCalendarRange.Ready(emptyMap())
        val calendars = listCalendars() ?: return GoogleCalendarRange.Unavailable
        if (calendars.isEmpty()) return GoogleCalendarRange.NoCalendars
        val events = queryInstances(calendars.associateBy { it.id }, startDate, endDate, zone)
            ?: return GoogleCalendarRange.Unavailable
        val order = compareBy<GoogleCalendarEvent>({ !it.isAllDay }, { it.beginsAt }, { it.eventId })
        val byDate = mutableMapOf<LocalDate, MutableList<GoogleCalendarEvent>>()
        var day = startDate
        while (!day.isAfter(endDate)) {
            val window = CalendarDayWindow(day, zone)
            val dayEvents = events.filter { window.overlaps(it.beginsAt, it.endsAt, it.isAllDay) }
            if (dayEvents.isNotEmpty()) {
                byDate[day] = dayEvents.sortedWith(order).toMutableList()
            }
            day = day.plusDays(1)
        }
        return GoogleCalendarRange.Ready(byDate)
    }

    private fun queryInstances(
        calendarsById: Map<Long, DeviceCalendarInfo>,
        startDate: LocalDate,
        endDate: LocalDate,
        zone: ZoneId
    ): List<GoogleCalendarEvent>? {
        val startWindow = CalendarDayWindow(startDate, zone)
        val endWindow = CalendarDayWindow(endDate, zone)
        val uri = Instances.CONTENT_URI.buildUpon().apply {
            ContentUris.appendId(this, startWindow.queryStart)
            ContentUris.appendId(this, endWindow.queryEnd)
        }.build()
        val calendarIds = calendarsById.keys.map(Long::toString).toTypedArray()
        val selection = "${Instances.CALENDAR_ID} IN (${calendarIds.joinToString { "?" }})"

        val events = resolver.query(
            uri,
            arrayOf(
                Instances.EVENT_ID,
                Instances.CALENDAR_ID,
                Instances.TITLE,
                Instances.BEGIN,
                Instances.END,
                Instances.ALL_DAY,
                Instances.STATUS,
                Instances.EVENT_LOCATION,
                Instances.DESCRIPTION,
                Instances.RRULE,
                Instances.DISPLAY_COLOR
            ),
            selection,
            calendarIds,
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(Instances.EVENT_ID)
            val calIdx = cursor.getColumnIndex(Instances.CALENDAR_ID)
            val titleIdx = cursor.getColumnIndex(Instances.TITLE)
            val beginIdx = cursor.getColumnIndex(Instances.BEGIN)
            val endIdx = cursor.getColumnIndex(Instances.END)
            val allDayIdx = cursor.getColumnIndex(Instances.ALL_DAY)
            val statusIdx = cursor.getColumnIndex(Instances.STATUS)
            if (idIdx < 0 || calIdx < 0 || beginIdx < 0) return@use emptyList()
            val locIdx = cursor.getColumnIndex(Instances.EVENT_LOCATION)
            val descIdx = cursor.getColumnIndex(Instances.DESCRIPTION)
            val rruleIdx = cursor.getColumnIndex(Instances.RRULE)
            val colorIdx = cursor.getColumnIndex(Instances.DISPLAY_COLOR)

            buildList<GoogleCalendarEvent> {
                while (cursor.moveToNext()) {
                    val calendarId = cursor.getLong(calIdx)
                    val calInfo = calendarsById[calendarId] ?: continue
                    if (statusIdx >= 0 && cursor.getInt(statusIdx) == Events.STATUS_CANCELED) continue
                    val beginsAt = cursor.getLong(beginIdx)
                    val endsAt = if (endIdx < 0 || cursor.isNull(endIdx)) beginsAt else cursor.getLong(endIdx)
                    val allDay = allDayIdx >= 0 && cursor.getInt(allDayIdx) != 0
                    val eventId = cursor.getLong(idIdx)
                    add(
                        GoogleCalendarEvent(
                            eventId = eventId,
                            title = cursor.optString(titleIdx),
                            calendarName = calInfo.displayName,
                            beginsAt = beginsAt,
                            endsAt = endsAt,
                            isAllDay = allDay,
                            calendarId = calendarId,
                            location = cursor.optString(locIdx),
                            description = cursor.optString(descIdx),
                            rrule = cursor.optString(rruleIdx),
                            color = cursor.optNullableInt(colorIdx) ?: calInfo.color,
                            canWrite = calInfo.canWrite
                        )
                    )
                }
            }
        } ?: return null

        val remindersByEventId = readReminderMinutes(events.map { it.eventId }.distinct())
        return if (remindersByEventId.isEmpty()) events else events.map { event ->
            event.copy(reminderMinutesBefore = remindersByEventId[event.eventId])
        }
    }

    private fun readReminderMinutes(eventIds: List<Long>): Map<Long, Int> {
        if (eventIds.isEmpty()) return emptyMap()
        val placeholders = eventIds.joinToString { "?" }
        val args = eventIds.map(Long::toString).toTypedArray()
        return runCatching {
            resolver.query(
                Reminders.CONTENT_URI,
                arrayOf(Reminders.EVENT_ID, Reminders.MINUTES),
                "${Reminders.EVENT_ID} IN ($placeholders)",
                args,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(Reminders.EVENT_ID)
                val minIdx = cursor.getColumnIndex(Reminders.MINUTES)
                if (idIdx < 0 || minIdx < 0) return@use emptyMap()
                buildMap {
                    while (cursor.moveToNext()) {
                        val eventId = cursor.getLong(idIdx)
                        val mins = cursor.getInt(minIdx)
                        if (mins >= 0 && eventId !in this) {
                            put(eventId, mins)
                        }
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyMap())
    }

    // The marker lets a retry find a committed provider row if the app stopped before Room committed.
    suspend fun transferEvent(zeroId: String, calendarId: Long, draft: CalendarEventDraft, zone: ZoneId) {
        withContext(Dispatchers.IO) {
            val destination = listWritableCalendars().firstOrNull { it.id == calendarId }
                ?: error("Calendar is no longer writable")
            if (draft.reminderMinutesBefore != null &&
                (destination.maxReminders?.let { it >= 0 && it < 1 } == true ||
                    destination.allowedReminders?.contains(Reminders.METHOD_ALERT) == false)
            ) {
                throw CalendarReminderUnsupported()
            }
            val marker = Uri.Builder().scheme("zero").authority("calendar-event").appendPath(zeroId).build().toString()
            val match = "${Events.CALENDAR_ID} = ? AND ${Events.CUSTOM_APP_PACKAGE} = ? AND ${Events.CUSTOM_APP_URI} = ? AND ${Events.DELETED} = 0"
            val args = arrayOf(calendarId.toString(), "com.zero.todo", marker)
            val existingId = checkNotNull(resolver.query(Events.CONTENT_URI, arrayOf(Events._ID), match, args, null)).use {
                if (it.moveToFirst()) it.getLong(0) else null
            }
            val values = buildEventContentValues(calendarId, draft, zone).apply {
                put(Events.CUSTOM_APP_PACKAGE, "com.zero.todo")
                put(Events.CUSTOM_APP_URI, marker)
            }
            val operations = arrayListOf<ContentProviderOperation>()
            if (existingId == null) {
                operations += ContentProviderOperation.newAssertQuery(Events.CONTENT_URI)
                    .withSelection(match, args).withExpectedCount(0).build()
                operations += ContentProviderOperation.newInsert(Events.CONTENT_URI).withValues(values).build()
            } else {
                val uri = ContentUris.withAppendedId(Events.CONTENT_URI, existingId)
                operations += ContentProviderOperation.newUpdate(uri).withSelection(match, args)
                    .withValues(values).withExpectedCount(1).build()
                operations += ContentProviderOperation.newDelete(Reminders.CONTENT_URI)
                    .withSelection("${Reminders.EVENT_ID} = ?", arrayOf(existingId.toString())).build()
            }
            draft.reminderMinutesBefore?.let { minutes ->
                val reminder = ContentProviderOperation.newInsert(Reminders.CONTENT_URI)
                    .withValue(Reminders.MINUTES, minutes.coerceAtLeast(0))
                    .withValue(Reminders.METHOD, Reminders.METHOD_ALERT)
                if (existingId == null) reminder.withValueBackReference(Reminders.EVENT_ID, 1)
                else reminder.withValue(Reminders.EVENT_ID, existingId)
                operations += reminder.build()
            }
            resolver.applyBatch(CalendarContract.AUTHORITY, operations)
        }
    }

    suspend fun moveEvent(
        event: GoogleCalendarEvent, calendarId: Long, draft: CalendarEventDraft, scheduleChanged: Boolean, zone: ZoneId
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val calendars = listWritableCalendars().associateBy { it.id }
            val source = calendars.getValue(event.calendarId)
            val destination = calendars.getValue(calendarId)
            resolver.moveDeviceEvent(event, source, destination, draft, scheduleChanged) { master ->
                // Apply edits to the master in its event time zone, even when the editor shows a later occurrence across DST.
                val clearingSeries = event.rrule != null && draft.recurrenceRule == null
                val rdateOnly = !clearingSeries && draft.recurrenceRule == null && event.rrule == null &&
                    !master.getAsString(Events.RDATE).isNullOrBlank()
                val adjusted = if (clearingSeries) {
                    draft
                } else {
                    val masterStart = master.getAsLong(Events.DTSTART)
                    val sourceZone = if (event.isAllDay) ZoneOffset.UTC else
                        master.getAsString(Events.EVENT_TIMEZONE)?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
                    val masterTime = Instant.ofEpochMilli(masterStart).atZone(sourceZone)
                    val occurrenceTime = Instant.ofEpochMilli(event.beginsAt).atZone(sourceZone)
                    if (event.isAllDay || draft.isAllDay) {
                        val days = masterTime.toLocalDate().toEpochDay() - occurrenceTime.toLocalDate().toEpochDay()
                        fun shift(value: Long) = Instant.ofEpochMilli(value).atZone(zone).plusDays(days).toInstant().toEpochMilli()
                        draft.copy(startMillis = shift(draft.startMillis), endMillis = shift(draft.endMillis))
                    } else {
                        val editedTime = Instant.ofEpochMilli(draft.startMillis).atZone(sourceZone)
                        val delta = java.time.Duration.between(occurrenceTime.toLocalDateTime(), editedTime.toLocalDateTime())
                        val start = if (event.beginsAt == masterStart) draft.startMillis else
                            masterTime.toLocalDateTime().plus(delta).atZone(sourceZone).toInstant().toEpochMilli()
                        draft.copy(startMillis = start, endMillis = start + (draft.endMillis - draft.startMillis))
                    }
                }
                // RDATE-only series also require DURATION when their time changes.
                val schedule = if (rdateOnly) adjusted.copy(recurrenceRule = "FREQ=DAILY") else adjusted
                buildEventContentValues(calendarId, schedule, zone).apply { if (rdateOnly) putNull(Events.RRULE) }
            }
        }
    }

    suspend fun insertEvent(
        calendarId: Long,
        draft: CalendarEventDraft,
        zone: ZoneId = ZoneId.systemDefault()
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val values = buildEventContentValues(calendarId, draft, zone)
            val inserted = resolver.insert(Events.CONTENT_URI, values)
                ?: error("System calendar insert returned null")
            val eventId = ContentUris.parseId(inserted)
            syncSystemReminder(eventId, draft.reminderMinutesBefore)
            eventId
        }
    }

    suspend fun updateEvent(
        eventId: Long,
        calendarId: Long,
        draft: CalendarEventDraft,
        zone: ZoneId = ZoneId.systemDefault()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val values = buildEventContentValues(calendarId, draft, zone)
            val uri = ContentUris.withAppendedId(Events.CONTENT_URI, eventId)
            val updated = resolver.update(uri, values, null, null)
            if (updated <= 0) error("System calendar update affected 0 rows")
            syncSystemReminder(eventId, draft.reminderMinutesBefore)
        }
    }

    suspend fun deleteEvent(eventId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = ContentUris.withAppendedId(Events.CONTENT_URI, eventId)
            val deleted = resolver.delete(uri, null, null)
            if (deleted <= 0) error("System calendar delete affected 0 rows")
        }
    }

    private fun buildEventContentValues(
        calendarId: Long,
        draft: CalendarEventDraft,
        zone: ZoneId
    ): ContentValues {
        val cleanRrule = sanitizeSystemRrule(draft.recurrenceRule)
        val (dtStart, dtEnd, timezone) = if (draft.isAllDay) {
            val startDate = Instant.ofEpochMilli(draft.startMillis).atZone(zone).toLocalDate()
            val endDate = if (draft.endMillis <= draft.startMillis) {
                startDate
            } else {
                val endZoned = Instant.ofEpochMilli(draft.endMillis).atZone(zone)
                val candidate = if (endZoned.hour == 0 && endZoned.minute == 0 && endZoned.second == 0 && endZoned.nano == 0) {
                    endZoned.toLocalDate().minusDays(1)
                } else {
                    endZoned.toLocalDate()
                }
                if (candidate.isBefore(startDate)) startDate else candidate
            }
            val (utcStart, utcEnd) = localDatesToUtcAllDayMillis(startDate, endDate)
            Triple(utcStart, utcEnd, "UTC")
        } else {
            val safeEnd = maxOf(draft.startMillis, draft.endMillis)
            Triple(draft.startMillis, safeEnd, zone.id)
        }

        val description = buildString {
            append(draft.notes.trim())
            if (draft.locationLatitude != null && draft.locationLongitude != null) {
                if (isNotEmpty()) append("\n\n")
                append("https://maps.google.com/?q=${draft.locationLatitude},${draft.locationLongitude}")
            }
            val url = draft.url.trim()
            if (url.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append(url)
            }
        }

        return ContentValues().apply {
            put(Events.CALENDAR_ID, calendarId)
            put(Events.TITLE, draft.title.trim())
            put(Events.DESCRIPTION, description)
            put(Events.EVENT_LOCATION, draft.location.trim())
            put(Events.DTSTART, dtStart)
            put(Events.ALL_DAY, if (draft.isAllDay) 1 else 0)
            put(Events.EVENT_TIMEZONE, timezone)
            put(Events.HAS_ALARM, if (draft.reminderMinutesBefore != null) 1 else 0)
            if (cleanRrule != null) {
                val seconds = (dtEnd - dtStart) / 1000L
                val durationStr = when {
                    draft.isAllDay -> "P${(seconds / 86400L).coerceAtLeast(1L)}D"
                    seconds % 60L == 0L -> "PT${seconds / 60L}M"
                    else -> "PT${seconds}S"
                }
                put(Events.RRULE, cleanRrule)
                put(Events.DURATION, durationStr)
                putNull(Events.DTEND)
            } else {
                putNull(Events.RRULE)
                putNull(Events.DURATION)
                put(Events.DTEND, dtEnd)
            }
        }
    }

    private fun syncSystemReminder(eventId: Long, minutesBefore: Int?) {
        resolver.delete(Reminders.CONTENT_URI, "${Reminders.EVENT_ID} = ?", arrayOf(eventId.toString()))
        if (minutesBefore != null) {
            resolver.insert(
                Reminders.CONTENT_URI,
                ContentValues().apply {
                    put(Reminders.EVENT_ID, eventId)
                    put(Reminders.MINUTES, minutesBefore.coerceAtLeast(0))
                    put(Reminders.METHOD, Reminders.METHOD_ALERT)
                }
            )
        }
    }

    private fun sanitizeSystemRrule(raw: String?): String? {
        val cleaned = raw?.trim()?.removePrefix("RRULE:")?.takeIf { it.isNotEmpty() } ?: return null
        val filtered = cleaned.split(';')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("X-ZERO-", ignoreCase = true) }
        return filtered.takeIf { it.isNotEmpty() }?.joinToString(";")
    }

    private fun Cursor.optString(index: Int): String? =
        if (index < 0 || isNull(index)) null else getString(index)

    private fun Cursor.optInt(index: Int, fallback: Int): Int =
        if (index < 0 || isNull(index)) fallback else getInt(index)

    private fun Cursor.optNullableInt(index: Int): Int? =
        if (index < 0 || isNull(index)) null else getInt(index)
}
