package com.zero.todo.data.calendar

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import androidx.room.Room
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.repository.CalendarEventRepositoryImpl
import com.zero.todo.domain.model.CalendarEvent
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.domain.model.CalendarEventDraft
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoogleCalendarSourceTest {
    private val date = LocalDate.of(2026, 6, 1)
    private val zone = ZoneId.of("Asia/Tokyo")
    private val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver

    @Test
    fun `reads only visible calendar occurrences overlapping the selected day`() {
        val provider = TestCalendarProvider().apply {
            rows = listOf(
                event(1, "Recurring appointment", "2026-06-01T04:00:00Z", "2026-06-01T05:00:00Z", location = "Room A", rrule = "FREQ=WEEKLY"),
                event(1, "Recurring appointment", "2026-06-01T01:00:00Z", "2026-06-01T02:00:00Z", location = "Room A", rrule = "FREQ=WEEKLY"),
                event(2, "All day", "2026-06-01T00:00:00Z", "2026-06-02T00:00:00Z", allDay = true),
                event(3, "Overnight", "2026-05-31T14:00:00Z", "2026-05-31T16:00:00Z"),
                event(4, "Previous all day", "2026-05-31T00:00:00Z", "2026-06-01T00:00:00Z", allDay = true),
                event(5, "Next local day", "2026-06-01T15:00:00Z", "2026-06-01T16:00:00Z"),
                event(6, "Canceled", "2026-06-01T02:00:00Z", "2026-06-01T03:00:00Z", status = Events.STATUS_CANCELED),
                event(7, "Other calendar", "2026-06-01T02:00:00Z", "2026-06-01T03:00:00Z", calendarId = 9)
            )
        }
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)

        val day = GoogleCalendarSource(resolver).readDay(date, zone) as GoogleCalendarDay.Ready

        assertEquals(listOf("All day", "Overnight", "Recurring appointment", "Recurring appointment"), day.events.map { it.title })
        assertEquals(4, day.events.map { it.occurrenceKey }.distinct().size)
        assertTrue(day.events.all { it.calendarName == "Personal" && it.canWrite })
        assertEquals("Room A", day.events.last().location)
        assertEquals(millis("2026-05-31T15:00:00Z"), provider.queryStart)
        assertEquals(millis("2026-06-02T00:00:00Z"), provider.queryEnd)
    }

    @Test
    fun `refreshes when the system calendar provider reports a change`() = runBlocking {
        val provider = TestCalendarProvider()
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
        val updates = Channel<GoogleCalendarDay>(Channel.BUFFERED)
        val observer = launch { GoogleCalendarSource(resolver).observeDay(date, zone).collect { updates.send(it) } }
        try {
            withTimeout(5_000L) {
                assertEquals(GoogleCalendarDay.Ready(emptyList()), updates.receive())
                provider.rows = listOf(event(1, "New meeting", "2026-06-01T02:00:00Z", "2026-06-01T03:00:00Z"))
                resolver.notifyChange(Events.CONTENT_URI, null)
                val refreshed = updates.receive() as GoogleCalendarDay.Ready
                assertEquals("New meeting", refreshed.events.single().title)
            }
        } finally {
            observer.cancel()
        }
    }

    @Test
    fun `writes all-day UTC, recurring RRULE with DURATION, updates and deletes system events`() = runBlocking {
        val provider = TestCalendarProvider()
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
        val source = GoogleCalendarSource(resolver)

        val writable = source.listWritableCalendars()
        assertEquals(1, writable.size)
        assertEquals(4L, writable.single().id)

        // All-day event stored at UTC midnight
        val allDayDraft = CalendarEventDraft(
            title = "Holiday",
            startMillis = LocalDate.of(2026, 6, 1).atStartOfDay(zone).toInstant().toEpochMilli(),
            endMillis = LocalDate.of(2026, 6, 2).atStartOfDay(zone).toInstant().toEpochMilli(),
            isAllDay = true,
            location = "Tokyo",
            reminderMinutesBefore = 30
        )
        val insertedId = source.insertEvent(4L, allDayDraft, zone).getOrThrow()
        assertEquals(77L, insertedId)
        val inserted = checkNotNull(provider.lastInsertedEvent)
        assertEquals("UTC", inserted.getAsString(Events.EVENT_TIMEZONE))
        assertEquals(1, inserted.getAsInteger(Events.ALL_DAY))
        assertEquals(millis("2026-06-01T00:00:00Z"), inserted.getAsLong(Events.DTSTART))
        assertEquals(millis("2026-06-02T00:00:00Z"), inserted.getAsLong(Events.DTEND))
        assertEquals("Tokyo", inserted.getAsString(Events.EVENT_LOCATION))
        assertEquals(30, provider.lastInsertedReminder?.getAsInteger(Reminders.MINUTES))

        // Recurring timed event strips X-ZERO-FROM and sets DURATION instead of DTEND
        val recurringDraft = CalendarEventDraft(
            title = "Weekly Review",
            startMillis = millis("2026-06-01T01:00:00Z"),
            endMillis = millis("2026-06-01T02:00:00Z"),
            isAllDay = false,
            recurrenceRule = "FREQ=WEEKLY;X-ZERO-FROM=COMPLETION",
            reminderMinutesBefore = 10
        )
        source.updateEvent(77L, 4L, recurringDraft, zone).getOrThrow()
        val updated = checkNotNull(provider.lastUpdatedEvent)
        assertEquals("FREQ=WEEKLY", updated.getAsString(Events.RRULE))
        assertEquals("PT60M", updated.getAsString(Events.DURATION))
        assertNull(updated.getAsLong(Events.DTEND))

        val shortMeeting = recurringDraft.copy(endMillis = recurringDraft.startMillis + 5 * 60_000L)
        source.updateEvent(77L, 4L, shortMeeting, zone).getOrThrow()
        assertEquals("PT5M", provider.lastUpdatedEvent?.getAsString(Events.DURATION))

        source.deleteEvent(77L).getOrThrow()
        assertEquals(77L, provider.lastDeletedEventId)
    }

    @Test
    fun `move keeps the source on failure and reuses a provider row after an interrupted transfer`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ZeroDatabase::class.java).build()
        try {
            val repo = CalendarEventRepositoryImpl(db)
            val provider = TestCalendarProvider()
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
            val source = GoogleCalendarSource(resolver)
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = date.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
            val event = repo.saveEvent(CalendarEvent("source-id", "Workshop", start, end, isAllDay = true))
            val draft = CalendarEventDraft(
                title = "Edited workshop", startMillis = start, endMillis = end, isAllDay = true,
                recurrenceRule = "FREQ=WEEKLY;COUNT=3", reminderMinutesBefore = 10080,
                location = "Hall", locationLatitude = 35.0, locationLongitude = 139.0,
                notes = "Bring notes", url = "https://example.test/"
            )
            val denied = runCatching {
                repo.moveToDevice(event) { source.transferEvent(event.id, 9L, draft, zone) }
            }
            assertTrue(denied.isFailure)
            assertEquals(event, repo.getEventById(event.id))
            assertEquals(0, provider.inserts)

            // Simulate a provider commit followed by rollback of the local transaction.
            val interrupted = runCatching {
                repo.moveToDevice(event) {
                    source.transferEvent(event.id, 4L, draft, zone)
                    error("Interrupted before local commit")
                }
            }
            assertTrue(interrupted.isFailure)
            assertEquals(event, repo.getEventById(event.id))
            assertEquals(1, provider.inserts)
            assertEquals(77L, provider.lastInsertedReminder?.getAsLong(Reminders.EVENT_ID))
            assertEquals(10080, provider.lastInsertedReminder?.getAsInteger(Reminders.MINUTES))
            repo.moveToDevice(event) { source.transferEvent(event.id, 4L, draft, zone) }
            assertTrue(checkNotNull(repo.getEventById(event.id)).isDeleted)
            assertEquals(1, provider.inserts)
            val saved = checkNotNull(provider.lastUpdatedEvent)
            assertEquals(4L, saved.getAsLong(Events.CALENDAR_ID))
            assertEquals("Edited workshop", saved.getAsString(Events.TITLE))
            assertEquals("Hall", saved.getAsString(Events.EVENT_LOCATION))
            assertTrue(saved.getAsString(Events.DESCRIPTION).contains("Bring notes"))
            assertTrue(saved.getAsString(Events.DESCRIPTION).contains("35.0,139.0"))
            assertTrue(saved.getAsString(Events.DESCRIPTION).contains("https://example.test/"))
            assertEquals("FREQ=WEEKLY;COUNT=3", saved.getAsString(Events.RRULE))
            assertEquals("P2D", saved.getAsString(Events.DURATION))
            var wroteAgain = false
            assertTrue(runCatching { repo.moveToDevice(event) { wroteAgain = true } }.isFailure)
            assertFalse(wroteAgain)

            // Restoring the same zeroId later lets it transfer to a different writable calendar.
            repo.restoreEvent(event)
            val restored = checkNotNull(repo.getEventById(event.id))
            provider.extraCalendar = true
            repo.moveToDevice(restored) { source.transferEvent(restored.id, 5L, draft, zone) }
            assertEquals(2, provider.inserts)
            assertEquals(5L, provider.lastInsertedEvent?.getAsLong(Events.CALENDAR_ID))
        } finally {
            db.close()
        }
    }

    @Test
    fun `transferEvent rejects calendars that disallow alert reminders`() = runBlocking {
        val provider = TestCalendarProvider().apply {
            maxReminders = 0
        }
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
        val source = GoogleCalendarSource(resolver)
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val draft = CalendarEventDraft("Checkup", start, start + 3600_000L, reminderMinutesBefore = 15)
        val error = runCatching { source.transferEvent("z-1", 4L, draft, zone) }.exceptionOrNull()
        assertTrue(error is CalendarReminderUnsupported)
        assertEquals(0, provider.inserts)

        provider.maxReminders = 5
        provider.allowedReminders = "0"
        val disallowed = runCatching { source.transferEvent("z-1", 4L, draft, zone) }.exceptionOrNull()
        assertTrue(disallowed is CalendarReminderUnsupported)
        assertEquals(0, provider.inserts)
    }

    @Test
    fun `day boundaries use local midnight for timed events and UTC for all-day dates`() {
        val window = CalendarDayWindow(LocalDate.of(2026, 3, 8), ZoneId.of("America/Los_Angeles"))
        val localStart = millis("2026-03-08T08:00:00Z")
        val localEnd = millis("2026-03-09T07:00:00Z")
        val utcStart = millis("2026-03-08T00:00:00Z")
        val utcEnd = millis("2026-03-09T00:00:00Z")

        assertEquals(utcStart, window.queryStart)
        assertEquals(localEnd, window.queryEnd)
        assertTrue(window.overlaps(utcStart, utcEnd, isAllDay = true))
        assertFalse(window.overlaps(utcStart, localStart, isAllDay = false))
        assertTrue(window.overlaps(localStart, localStart, isAllDay = false))
        assertFalse(window.overlaps(localEnd, localEnd, isAllDay = false))
        assertTrue(window.overlaps(localEnd - 1, localEnd + 1, isAllDay = false))
    }

    private class TestCalendarProvider : ContentProvider() {
        @Volatile var rows = emptyList<Array<Any?>>()
        var inserts = 0
        var extraCalendar = false
        var maxReminders: Int? = null
        var allowedReminders: String? = null
        var queryStart = 0L
        var queryEnd = 0L
        var lastInsertedEvent: ContentValues? = null
        var lastInsertedReminder: ContentValues? = null
        var lastUpdatedEvent: ContentValues? = null
        var lastDeletedEventId: Long? = null

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            val cols = projection ?: arrayOf(Events._ID)
            return MatrixCursor(cols).apply {
                when {
                    uri == Calendars.CONTENT_URI -> {
                        assertTrue(requireNotNull(selection).contains("${Calendars.VISIBLE} = 1"))
                        fun addCalendar(id: Long, name: String, account: String) {
                            addRow(cols.map { col ->
                                when (col) {
                                    Calendars._ID -> id
                                    Calendars.CALENDAR_DISPLAY_NAME -> name
                                    Calendars.ACCOUNT_NAME -> account
                                    Calendars.ACCOUNT_TYPE -> "com.google"
                                    Calendars.OWNER_ACCOUNT -> account
                                    Calendars.CALENDAR_ACCESS_LEVEL -> Calendars.CAL_ACCESS_OWNER
                                    Calendars.CALENDAR_COLOR -> 0xFF476996.toInt()
                                    Calendars.IS_PRIMARY -> if (id == 4L) 1 else 0
                                    Calendars.MAX_REMINDERS -> maxReminders
                                    Calendars.ALLOWED_REMINDERS -> allowedReminders
                                    else -> null
                                }
                            }.toTypedArray())
                        }
                        addCalendar(4L, "Personal", "me@example.com")
                        if (extraCalendar) addCalendar(5L, "Work", "work@example.com")
                    }
                    uri == Events.CONTENT_URI -> {
                        val stored = lastInsertedEvent
                        if (stored != null &&
                            selectionArgs?.getOrNull(0) == stored.getAsLong(Events.CALENDAR_ID)?.toString() &&
                            selectionArgs?.getOrNull(2) == stored.getAsString(Events.CUSTOM_APP_URI)
                        ) {
                            addRow(cols.map { if (it == Events._ID) 77L else stored.getAsLong(it) }.toTypedArray())
                        }
                    }
                    uri == Reminders.CONTENT_URI -> Unit
                    else -> {
                        assertEquals(Instances.CONTENT_URI.pathSegments, uri.pathSegments.dropLast(2))
                        assertEquals(listOf("4"), selectionArgs?.toList())
                        queryStart = uri.pathSegments[uri.pathSegments.lastIndex - 1].toLong()
                        queryEnd = uri.pathSegments.last().toLong()
                        rows.forEach(::addRow)
                    }
                }
            }
        }

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            return when (uri) {
                Events.CONTENT_URI -> {
                    inserts++
                    lastInsertedEvent = values
                    ContentUris.withAppendedId(Events.CONTENT_URI, 77L)
                }
                Reminders.CONTENT_URI -> {
                    lastInsertedReminder = values
                    ContentUris.withAppendedId(Reminders.CONTENT_URI, 88L)
                }
                else -> error("Unexpected insert uri $uri")
            }
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            lastUpdatedEvent = values
            return 1
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            if (uri == Reminders.CONTENT_URI) return 0
            lastDeletedEventId = ContentUris.parseId(uri)
            return 1
        }
    }

    private fun event(
        id: Long,
        title: String,
        start: String,
        end: String,
        allDay: Boolean = false,
        status: Int = Events.STATUS_CONFIRMED,
        calendarId: Long = 4L,
        location: String? = null,
        description: String? = null,
        rrule: String? = null,
        color: Int? = null
    ): Array<Any?> = arrayOf(
        id, calendarId, title, millis(start), millis(end), if (allDay) 1 else 0, status,
        location, description, rrule, color
    )

    private fun millis(instant: String): Long = Instant.parse(instant).toEpochMilli()
}
