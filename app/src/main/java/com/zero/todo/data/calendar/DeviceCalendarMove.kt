package com.zero.todo.data.calendar

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.database.DatabaseUtils
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import com.zero.todo.domain.model.CalendarEventDraft

internal class CalendarOwnerActionRequired : Exception()
internal class CalendarReminderUnsupported : Exception()

private val eventFields = arrayOf(
    Events.TITLE, Events.DESCRIPTION, Events.EVENT_LOCATION, Events.DTSTART, Events.DTEND,
    Events.EVENT_TIMEZONE, Events.EVENT_END_TIMEZONE, Events.ALL_DAY, Events.DURATION, Events.RRULE,
    Events.RDATE, Events.EXRULE, Events.EXDATE, Events.ACCESS_LEVEL, Events.AVAILABILITY,
    Events.STATUS, Events.CUSTOM_APP_PACKAGE, Events.CUSTOM_APP_URI,
    Events.GUESTS_CAN_INVITE_OTHERS, Events.GUESTS_CAN_MODIFY, Events.GUESTS_CAN_SEE_GUESTS
)

private val longFields = arrayOf(Events.DTSTART, Events.DTEND)
private val intFields = arrayOf(
    Events.ALL_DAY, Events.ACCESS_LEVEL, Events.AVAILABILITY, Events.STATUS,
    Events.GUESTS_CAN_INVITE_OTHERS, Events.GUESTS_CAN_MODIFY, Events.GUESTS_CAN_SEE_GUESTS
)

private fun ContentResolver.rows(uri: Uri, columns: Array<String>, where: String?, args: Array<String>?): List<ContentValues> =
    checkNotNull(query(uri, columns, where, args, null)).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(ContentValues().also { DatabaseUtils.cursorRowToContentValues(cursor, it) })
        }
    }

// Calendar IDs belong to the sync adapter. Insert under the destination account and retire
// the source in one provider transaction so each account receives its own sync operation.
internal fun ContentResolver.moveDeviceEvent(
    original: GoogleCalendarEvent,
    source: DeviceCalendarInfo,
    destination: DeviceCalendarInfo,
    draft: CalendarEventDraft,
    scheduleChanged: Boolean,
    editedValues: (ContentValues) -> ContentValues
) {
    require(source.id != destination.id && source.canWrite && destination.canWrite)
    val eventUri = ContentUris.withAppendedId(Events.CONTENT_URI, original.eventId)
    val snapshot = rows(eventUri, eventFields + arrayOf(
        Events.CALENDAR_ID, Events.DELETED, Events.IS_ORGANIZER, Events.ORGANIZER,
        Events.ORIGINAL_ID, Events.ORIGINAL_SYNC_ID, Events._SYNC_ID, Events.HAS_EXTENDED_PROPERTIES
    ), null, null).single()
    check(snapshot.getAsLong(Events.CALENDAR_ID) == source.id && snapshot.getAsInteger(Events.DELETED) == 0)
    val selfAccounts = listOf(source.accountName, source.ownerAccount).filter { it.isNotBlank() }
    val organizer = snapshot.getAsString(Events.ORGANIZER)
    val ownsEvent = snapshot.getAsInteger(Events.IS_ORGANIZER)?.let { it == 1 }
        ?: (organizer.isNullOrBlank() || selfAccounts.any { it.equals(organizer, ignoreCase = true) })
    if (!ownsEvent || snapshot.getAsLong(Events.ORIGINAL_ID) != null ||
        !snapshot.getAsString(Events.ORIGINAL_SYNC_ID).isNullOrEmpty() ||
        snapshot.getAsInteger(Events.HAS_EXTENDED_PROPERTIES) == 1) throw CalendarOwnerActionRequired()

    val idArgs = arrayOf(original.eventId.toString())
    val attendeeFilter = "${Attendees.EVENT_ID} = ?"
    val attendees = rows(Attendees.CONTENT_URI, arrayOf(Attendees._ID, Attendees.ATTENDEE_EMAIL,
        Attendees.ATTENDEE_RELATIONSHIP), attendeeFilter, idArgs)
    val allowedEmails = (selfAccounts + listOfNotNull(organizer?.takeIf { it.isNotBlank() })).distinct()
    if (attendees.any {
            val email = it.getAsString(Attendees.ATTENDEE_EMAIL)
            email.isNullOrBlank() || allowedEmails.none { self -> email.equals(self, ignoreCase = true) }
        }) throw CalendarOwnerActionRequired()

    val syncId = snapshot.getAsString(Events._SYNC_ID)
    val exceptionFilter = if (syncId == null) "${Events.ORIGINAL_ID} = ?" else
        "${Events.ORIGINAL_ID} = ? OR (${Events.CALENDAR_ID} = ? AND ${Events.ORIGINAL_SYNC_ID} = ?)"
    val exceptionArgs = if (syncId == null) idArgs else idArgs + arrayOf(source.id.toString(), syncId)
    if (rows(Events.CONTENT_URI, arrayOf(Events._ID), exceptionFilter, exceptionArgs).isNotEmpty()) {
        throw CalendarOwnerActionRequired()
    }

    val reminderFilter = "${Reminders.EVENT_ID} = ?"
    val reminders = rows(Reminders.CONTENT_URI, arrayOf(Reminders._ID, Reminders.MINUTES, Reminders.METHOD), reminderFilter, idArgs)
    val alerts = reminders.map { it.getAsInteger(Reminders.MINUTES) to it.getAsInteger(Reminders.METHOD) }.toMutableList()
    if (original.reminderMinutesBefore != draft.reminderMinutesBefore) {
        val minutes = draft.reminderMinutesBefore
        val index = alerts.indexOfFirst { it.first == original.reminderMinutesBefore }
        when {
            minutes == null -> alerts.clear()
            index < 0 -> alerts.add(minutes to Reminders.METHOD_ALERT)
            else -> alerts[index] = minutes to alerts[index].second
        }
    }
    if (destination.maxReminders?.let { it >= 0 && alerts.size > it } == true ||
        alerts.any { (_, method) -> method != Reminders.METHOD_DEFAULT && destination.allowedReminders?.contains(method) == false }) {
        throw CalendarReminderUnsupported()
    }

    val values = ContentValues(snapshot).apply {
        keySet().toList().filterNot { it in eventFields }.forEach(::remove)
        for (key in longFields) getAsLong(key)?.let { put(key, it) } ?: putNull(key)
        for (key in intFields) getAsInteger(key)?.let { put(key, it) } ?: putNull(key)
        put(Events.CALENDAR_ID, destination.id)
        put(Events.HAS_ALARM, if (alerts.isEmpty()) 0 else 1)
        val edited = editedValues(snapshot)
        if (draft.title != original.title.orEmpty().trim()) put(Events.TITLE, edited.getAsString(Events.TITLE))
        if (draft.location != original.location.orEmpty().trim()) put(Events.EVENT_LOCATION, edited.getAsString(Events.EVENT_LOCATION))
        if (draft.notes != original.description.orEmpty().trim() || draft.url.isNotBlank() || draft.locationLatitude != null) {
            put(Events.DESCRIPTION, edited.getAsString(Events.DESCRIPTION))
        }
        if (scheduleChanged || draft.recurrenceRule != original.rrule) {
            for (key in arrayOf(Events.DTSTART, Events.DTEND)) {
                edited.getAsLong(key)?.let { put(key, it) } ?: putNull(key)
            }
            edited.getAsInteger(Events.ALL_DAY)?.let { put(Events.ALL_DAY, it) } ?: putNull(Events.ALL_DAY)
            for (key in arrayOf(Events.DURATION, Events.RRULE)) {
                edited.getAsString(key)?.let { put(key, it) } ?: putNull(key)
            }
            if (draft.isAllDay != original.isAllDay) {
                edited.getAsString(Events.EVENT_TIMEZONE)?.let { put(Events.EVENT_TIMEZONE, it) } ?: putNull(Events.EVENT_TIMEZONE)
                putNull(Events.EVENT_END_TIMEZONE)
            }
            if (draft.recurrenceRule != original.rrule) {
                putNull(Events.RDATE)
                putNull(Events.EXDATE)
                putNull(Events.EXRULE)
            }
        }
    }

    val operations = arrayListOf(ContentProviderOperation.newAssertQuery(eventUri)
        .withValues(snapshot).withExpectedCount(1).build())
    for (calendar in listOf(source, destination)) {
        operations += ContentProviderOperation.newAssertQuery(Calendars.CONTENT_URI)
            .withSelection("${Calendars._ID} = ? AND ${Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
                arrayOf(calendar.id.toString(), Calendars.CAL_ACCESS_CONTRIBUTOR.toString()))
            .withValue(Calendars.ACCOUNT_NAME, calendar.accountName).withExpectedCount(1).build()
    }
    operations += ContentProviderOperation.newAssertQuery(Events.CONTENT_URI)
        .withSelection(exceptionFilter, exceptionArgs).withExpectedCount(0).build()
    fun assertChildren(uri: Uri, where: String, children: List<ContentValues>) {
        operations += ContentProviderOperation.newAssertQuery(uri).withSelection(where, idArgs).withExpectedCount(children.size).build()
        for (child in children) {
            operations += ContentProviderOperation.newAssertQuery(uri)
                .withSelection("$where AND _id = ?", idArgs + child.getAsString("_id")).withValues(child).withExpectedCount(1).build()
        }
    }
    assertChildren(Attendees.CONTENT_URI, attendeeFilter, attendees)
    assertChildren(Reminders.CONTENT_URI, reminderFilter, reminders)
    val destinationIndex = operations.size
    operations += ContentProviderOperation.newInsert(Events.CONTENT_URI).withValues(values).build()
    for ((minutes, method) in alerts) {
        operations += ContentProviderOperation.newInsert(Reminders.CONTENT_URI)
            .withValueBackReference(Reminders.EVENT_ID, destinationIndex)
            .withValue(Reminders.MINUTES, minutes).withValue(Reminders.METHOD, method).build()
    }
    operations += ContentProviderOperation.newDelete(eventUri).withExpectedCount(1).build()
    applyBatch(CalendarContract.AUTHORITY, operations)
}
