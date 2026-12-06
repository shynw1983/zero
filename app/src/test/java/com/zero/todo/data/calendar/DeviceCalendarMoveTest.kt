package com.zero.todo.data.calendar

import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.domain.model.CalendarEventDraft
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceCalendarMoveTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val anchor = Instant.parse("2026-10-26T13:00:00Z").toEpochMilli()
    private val later = Instant.parse("2026-11-09T14:00:00Z").toEpochMilli()
    private val occurrence = GoogleCalendarEvent(21, "Planning", "Personal", later, later + 300_000, false,
        calendarId = 1, rrule = "FREQ=WEEKLY", canWrite = true, reminderMinutesBefore = 10)
    private val draft = CalendarEventDraft("Planning", later, later + 300_000,
        recurrenceRule = "FREQ=WEEKLY", reminderMinutesBefore = 10)
    private val provider = CalendarProvider(anchor)
    private val source = GoogleCalendarSource(ApplicationProvider.getApplicationContext<Context>().contentResolver)

    init {
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
    }

    @Test fun `moves a later occurrence between accounts in both directions without losing series or alarms`() = runBlocking {
        val calendars = source.listWritableCalendars()
        assertEquals(listOf("first@example.test", "second@example.test"), calendars.map { it.accountName })
        source.moveEvent(occurrence, 2, draft, false, zone).getOrThrow()
        val destId = provider.activeEvent()
        assertEquals(2L, provider.number("SELECT calendar_id FROM events WHERE _id=$destId"))
        assertEquals(anchor, provider.number("SELECT dtstart FROM events WHERE _id=$destId"))
        assertEquals("America/New_York", provider.string("SELECT eventTimezone FROM events WHERE _id=$destId"))
        assertEquals("PT5M", provider.string("SELECT duration FROM events WHERE _id=$destId"))
        assertEquals("FREQ=WEEKLY", provider.string("SELECT rrule FROM events WHERE _id=$destId"))
        assertEquals("20261228T140000Z", provider.string("SELECT exdate FROM events WHERE _id=$destId"))
        assertEquals(2L, provider.number("SELECT count(*) FROM reminders WHERE event_id=$destId"))
        assertEquals(1L, provider.number("SELECT count(*) FROM reminders WHERE event_id=$destId AND minutes=1440 AND method=2"))
        assertTrue(source.moveEvent(occurrence, 2, draft, false, zone).isFailure)
        val second = occurrence.copy(eventId = destId, calendarId = 2)
        source.moveEvent(second, 1, draft.copy(title = "Edited", startMillis = later + 3600000,
            endMillis = later + 3900000), true, zone).getOrThrow()
        val back = provider.activeEvent()
        assertEquals(1L, provider.number("SELECT calendar_id FROM events WHERE _id=$back"))
        assertEquals("Edited", provider.string("SELECT title FROM events WHERE _id=$back"))
        assertEquals(anchor + 3600000, provider.number("SELECT dtstart FROM events WHERE _id=$back"))
        assertEquals(2L, provider.number("SELECT count(*) FROM reminders WHERE event_id=$back"))
    }

    @Test fun `failure to write destination alarm rolls back even after inserting destination`() = runBlocking {
        provider.failReminder = true
        assertTrue(source.moveEvent(occurrence, 2, draft, false, zone).isFailure)
        assertEquals(21L, provider.activeEvent())
        assertEquals(1L, provider.number("SELECT count(*) FROM events"))
        provider.failReminder = false
        source.moveEvent(occurrence, 2, draft, false, zone).getOrThrow()
        assertNotEquals(21L, provider.activeEvent())
    }

    @Test fun `permissions guests calendar limits and exceptions preserve the original`() = runBlocking {
        provider.db.execSQL("UPDATE calendars SET calendar_access_level=200 WHERE _id=2")
        assertTrue(source.moveEvent(occurrence, 2, draft, false, zone).isFailure)
        provider.db.execSQL("UPDATE calendars SET calendar_access_level=700, maxReminders=1 WHERE _id=2")
        assertTrue(source.moveEvent(occurrence, 2, draft, false, zone).exceptionOrNull() is CalendarReminderUnsupported)
        provider.db.execSQL("UPDATE calendars SET maxReminders=5 WHERE _id=2")
        provider.db.execSQL("INSERT INTO attendees(event_id,attendeeEmail,attendeeRelationship) VALUES(21,'guest@example.test',1)")
        assertTrue(source.moveEvent(occurrence, 2, draft, false, zone).exceptionOrNull() is CalendarOwnerActionRequired)
        provider.db.execSQL("DELETE FROM attendees")
        provider.db.execSQL("INSERT INTO events(calendar_id,original_id) VALUES(1,21)")
        assertTrue(source.moveEvent(occurrence, 2, draft, false, zone).exceptionOrNull() is CalendarOwnerActionRequired)
        assertEquals(0L, provider.number("SELECT deleted FROM events WHERE _id=21"))
        assertEquals(0L, provider.number("SELECT count(*) FROM events WHERE calendar_id=2"))
    }

    @Test fun `moves secondary-calendar events without eventColor and preserves typed schedule fields`() = runBlocking {
        provider.db.execSQL("UPDATE calendars SET ownerAccount='team@group.calendar.google.com' WHERE _id=1")
        provider.db.execSQL("UPDATE events SET isOrganizer=NULL, organizer='team@group.calendar.google.com', eventColor=123456 WHERE _id=21")
        provider.db.execSQL("INSERT INTO attendees(event_id,attendeeEmail,attendeeRelationship) VALUES(21,'first@example.test',1)")

        source.moveEvent(occurrence, 2, draft, false, zone).getOrThrow()
        val inserted = checkNotNull(provider.lastInsertedEventValues)
        assertFalse(inserted.containsKey(Events.EVENT_COLOR))
        assertTrue(inserted.get(Events.DTSTART) is Long)
        assertTrue(inserted.get(Events.ALL_DAY) is Int)
    }

    @Test fun `clearing recurrence on a later occurrence moves as a single event at the opened occurrence time`() = runBlocking {
        val singleDraft = draft.copy(recurrenceRule = null)
        source.moveEvent(occurrence, 2, singleDraft, false, zone).getOrThrow()
        val destId = provider.activeEvent()
        assertEquals(later, provider.number("SELECT dtstart FROM events WHERE _id=$destId"))
        assertEquals(later + 300_000, provider.number("SELECT dtend FROM events WHERE _id=$destId"))
        assertNull(provider.stringNullable("SELECT rrule FROM events WHERE _id=$destId"))
        assertNull(provider.stringNullable("SELECT duration FROM events WHERE _id=$destId"))
    }

    private class CalendarProvider(anchor: Long) : ContentProvider() {
        val db = SQLiteDatabase.create(null)
        var failReminder = false
        var lastInsertedEventValues: ContentValues? = null
        init {
            db.execSQL("CREATE TABLE calendars (_id INTEGER PRIMARY KEY,calendar_displayName,account_name,account_type,ownerAccount,calendar_access_level INTEGER,calendar_color,isPrimary,visible,maxReminders INTEGER,allowedReminders)")
            val textFields = listOf(Events.TITLE, Events.DESCRIPTION, Events.EVENT_LOCATION, Events.EVENT_TIMEZONE,
                Events.EVENT_END_TIMEZONE, Events.DURATION, Events.RRULE, Events.RDATE, Events.EXRULE, Events.EXDATE,
                Events.CUSTOM_APP_PACKAGE, Events.CUSTOM_APP_URI, Events.ORGANIZER, Events._SYNC_ID, Events.ORIGINAL_SYNC_ID)
            val numberFields = listOf(Events.CALENDAR_ID, Events.DTSTART, Events.DTEND, Events.ALL_DAY,
                Events.ACCESS_LEVEL, Events.AVAILABILITY, Events.STATUS, Events.EVENT_COLOR, Events.ORIGINAL_ID,
                Events.HAS_ALARM, Events.HAS_EXTENDED_PROPERTIES, Events.GUESTS_CAN_INVITE_OTHERS, Events.GUESTS_CAN_MODIFY, Events.GUESTS_CAN_SEE_GUESTS)
            val columns = textFields.map { "$it TEXT" } + numberFields.map { "$it INTEGER" }
            db.execSQL("CREATE TABLE events (_id INTEGER PRIMARY KEY,deleted INTEGER DEFAULT 0,isOrganizer INTEGER DEFAULT 1,${columns.joinToString()})")
            db.execSQL("CREATE TABLE reminders (_id INTEGER PRIMARY KEY,event_id INTEGER,minutes INTEGER,method INTEGER)")
            db.execSQL("CREATE TABLE attendees (_id INTEGER PRIMARY KEY,event_id INTEGER,attendeeEmail TEXT,attendeeRelationship INTEGER)")
            for ((id,name) in listOf("first", "second").withIndex()) {
                db.execSQL("INSERT INTO calendars VALUES(?, 'Personal', ?, 'com.google', ?, 700, 0, 1, 1, 5, '0,1,2')", arrayOf(id + 1,"$name@example.test","$name@example.test"))
            }
            db.execSQL("INSERT INTO events (_id,calendar_id,title,dtstart,allDay,eventTimezone,duration,rrule,exdate,organizer,_sync_id) VALUES (21,1,'Planning',?,0,'America/New_York','PT5M','FREQ=WEEKLY','20261228T140000Z','first@example.test','remote-id')",arrayOf(anchor))
            db.execSQL("INSERT INTO reminders(event_id,minutes,method) VALUES(21,10,1),(21,1440,2)")
        }
        fun number(sql: String) = db.rawQuery(sql,null).use { check(it.moveToFirst()); it.getLong(0) }
        fun string(sql: String) = db.rawQuery(sql,null).use { check(it.moveToFirst()); it.getString(0) }
        fun stringNullable(sql: String) = db.rawQuery(sql,null).use { check(it.moveToFirst()); if (it.isNull(0)) null else it.getString(0) }
        fun activeEvent(): Long {
            assertEquals(1L,number("SELECT count(*) FROM events WHERE deleted=0"))
            return number("SELECT _id FROM events WHERE deleted=0")
        }
        override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
            db.beginTransaction()
            return try { super.applyBatch(operations).also { db.setTransactionSuccessful() } } finally { db.endTransaction() }
        }
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            val id = uri.pathSegments.getOrNull(1)?.toLong()
            val where = if (id != null) "_id=$id" else selection
            return db.query(uri.pathSegments.first(),projection,where,selectionArgs,null,null,sortOrder)
        }
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            if (failReminder && uri == Reminders.CONTENT_URI) error("Reminder rejected by destination")
            if (uri == Events.CONTENT_URI && values != null) lastInsertedEventValues = ContentValues(values)
            return ContentUris.withAppendedId(uri,db.insertOrThrow(uri.pathSegments.first(),null,values))
        }
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
            db.update("events", ContentValues().apply { put(Events.DELETED,1) }, "_id=?", arrayOf(uri.lastPathSegment))
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = error("Unexpected update")
        override fun getType(uri: Uri): String? = null
        override fun onCreate() = true
    }
}
