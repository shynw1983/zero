package com.zero.todo.feature.calendar

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroActionPill
import com.zero.todo.core.designsystem.ZeroActionPillStyle
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.data.calendar.DeviceCalendarInfo
import com.zero.todo.data.calendar.GoogleCalendarDay
import com.zero.todo.data.calendar.GoogleCalendarEvent
import com.zero.todo.data.calendar.GoogleCalendarRange
import com.zero.todo.data.calendar.GoogleCalendarSource
import com.zero.todo.domain.model.CalendarEventDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class GoogleCalendarConnection(
    val day: GoogleCalendarDay,
    val monthEventsByDate: Map<LocalDate, List<GoogleCalendarEvent>>,
    val permissionDenied: Boolean,
    val canWriteCalendar: Boolean,
    val writableCalendars: List<DeviceCalendarInfo>,
    val onConnect: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onRequestWritePermission: () -> Unit,
    val onRetry: () -> Unit,
    val onSaveSystemEvent: suspend (existingEventId: Long?, calendarId: Long, draft: CalendarEventDraft) -> Result<Unit>,
    val onMoveSystemEvent: suspend (GoogleCalendarEvent, Long, CalendarEventDraft, Boolean) -> Result<Unit>,
    val onTransferEvent: suspend (String, Long, CalendarEventDraft) -> Unit,
    val onDeleteSystemEvent: suspend (eventId: Long) -> Result<Unit>
) {
    val events: List<GoogleCalendarEvent> get() = (day as? GoogleCalendarDay.Ready)?.events.orEmpty()
}

@Composable
internal fun rememberGoogleCalendarConnection(
    date: LocalDate,
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
    zone: ZoneId
): GoogleCalendarConnection {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val source = remember(context) { GoogleCalendarSource(context.contentResolver) }
    var permissionGranted by remember(context) { mutableStateOf(context.canReadCalendar()) }
    var writeGranted by remember(context) { mutableStateOf(context.canWriteCalendar()) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    var retryCount by remember { mutableIntStateOf(0) }
    var day by remember(date, zone, permissionGranted, retryCount) {
        mutableStateOf<GoogleCalendarDay>(GoogleCalendarDay.Loading)
    }
    var rangeEvents by remember(rangeStart, rangeEnd, zone, permissionGranted, retryCount) {
        mutableStateOf<Map<LocalDate, List<GoogleCalendarEvent>>>(emptyMap())
    }
    var writableCalendars by remember(permissionGranted, writeGranted, retryCount) {
        mutableStateOf<List<DeviceCalendarInfo>>(emptyList())
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val readOk = results[Manifest.permission.READ_CALENDAR] ?: context.canReadCalendar()
        val writeOk = results[Manifest.permission.WRITE_CALENDAR] ?: context.canWriteCalendar()
        permissionGranted = readOk
        writeGranted = writeOk
        permissionDenied = !readOk || !writeOk
        if (readOk || writeOk) retryCount++
    }

    LaunchedEffect(date, zone, lifecycle, source, permissionGranted, retryCount) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val canRead = context.canReadCalendar()
            val canWrite = context.canWriteCalendar()
            if (permissionGranted != canRead || writeGranted != canWrite) {
                permissionGranted = canRead
                writeGranted = canWrite
                if (canRead && canWrite) permissionDenied = false
            }
            if (canRead) {
                if (canWrite) {
                    writableCalendars = withContext(Dispatchers.IO) { source.listWritableCalendars() }
                }
                source.observeDay(date, zone).collect { day = it }
            }
        }
    }

    LaunchedEffect(rangeStart, rangeEnd, zone, lifecycle, source, permissionGranted, retryCount) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (context.canReadCalendar()) {
                source.observeRange(rangeStart, rangeEnd, zone).collect { range ->
                    if (range is GoogleCalendarRange.Ready) {
                        rangeEvents = range.eventsByDate
                    }
                }
            } else {
                rangeEvents = emptyMap()
            }
        }
    }

    fun openAppSettings() {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    return GoogleCalendarConnection(
        day = if (permissionGranted) day else GoogleCalendarDay.PermissionRequired,
        monthEventsByDate = if (permissionGranted) rangeEvents else emptyMap(),
        permissionDenied = permissionDenied,
        canWriteCalendar = permissionGranted && writeGranted,
        writableCalendars = if (permissionGranted && writeGranted) writableCalendars else emptyList(),
        onConnect = {
            if (permissionDenied) {
                openAppSettings()
            } else {
                launcher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
            }
        },
        onOpenSettings = ::openAppSettings,
        onRequestWritePermission = {
            if (permissionDenied) openAppSettings() else launcher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
        },
        onRetry = { retryCount++ },
        onSaveSystemEvent = { existingEventId, calendarId, draft ->
            val result = if (existingEventId == null) {
                source.insertEvent(calendarId, draft, zone).map { Unit }
            } else {
                source.updateEvent(existingEventId, calendarId, draft, zone)
            }
            if (result.isSuccess) retryCount++
            result
        },
        onMoveSystemEvent = { original, calendarId, draft, scheduleChanged ->
            source.moveEvent(original, calendarId, draft, scheduleChanged, zone).onSuccess { retryCount++ }
        },
        onTransferEvent = { zeroId, calendarId, draft ->
            source.transferEvent(zeroId, calendarId, draft, zone)
            retryCount++
        },
        onDeleteSystemEvent = { eventId ->
            val result = source.deleteEvent(eventId)
            if (result.isSuccess) retryCount++
            result
        }
    )
}

private fun Context.canReadCalendar(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

private fun Context.canWriteCalendar(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GoogleCalendarStatus(connection: GoogleCalendarConnection) {
    val message = when (connection.day) {
        GoogleCalendarDay.PermissionRequired -> if (connection.permissionDenied) {
            R.string.cal_google_permission_denied
        } else {
            R.string.cal_google_connect_description
        }
        GoogleCalendarDay.Loading -> R.string.cal_google_loading
        GoogleCalendarDay.NoCalendars -> R.string.cal_google_no_calendars
        GoogleCalendarDay.Unavailable -> R.string.cal_google_unavailable
        is GoogleCalendarDay.Ready -> return
    }

    val colors = ZeroTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ZeroSmallShape)
            .background(colors.surface)
            .hairlineBorder(shape = ZeroSmallShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = stringResource(R.string.cal_google_title),
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary
        )
        Text(
            text = stringResource(message),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
        )
        when (connection.day) {
            GoogleCalendarDay.PermissionRequired -> ZeroActionPill(
                label = stringResource(if (connection.permissionDenied) R.string.cal_google_open_settings else R.string.cal_google_connect),
                onClick = connection.onConnect,
                style = ZeroActionPillStyle.Tinted,
                leadingIcon = Icons.Rounded.CalendarMonth,
                minTouchHeight = 48.dp
            )
            GoogleCalendarDay.NoCalendars -> FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ZeroActionPill(
                    label = stringResource(R.string.cal_google_retry),
                    onClick = connection.onRetry,
                    style = ZeroActionPillStyle.Tinted,
                    leadingIcon = Icons.Rounded.Refresh,
                    minTouchHeight = 48.dp
                )
                ZeroActionPill(
                    label = stringResource(R.string.cal_google_open_settings),
                    onClick = connection.onOpenSettings,
                    style = ZeroActionPillStyle.Subtle,
                    leadingIcon = Icons.Rounded.CalendarMonth,
                    minTouchHeight = 48.dp
                )
            }
            GoogleCalendarDay.Unavailable -> ZeroActionPill(
                label = stringResource(R.string.cal_google_retry),
                onClick = connection.onRetry,
                style = ZeroActionPillStyle.Tinted,
                leadingIcon = Icons.Rounded.Refresh,
                minTouchHeight = 48.dp
            )
            else -> Unit
        }
    }
}

@Composable
internal fun GoogleCalendarEventCard(
    event: GoogleCalendarEvent,
    date: LocalDate,
    zone: ZoneId,
    onClick: (() -> Unit)? = null
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val locale = LocalConfiguration.current.locales[0]
    val time = if (event.isAllDay) {
        stringResource(R.string.cal_google_all_day)
    } else {
        val starts = Instant.ofEpochMilli(event.beginsAt).atZone(zone)
        val ends = Instant.ofEpochMilli(event.endsAt).atZone(zone)
        val timeFormatter = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }
        val dateTimeFormatter = remember(locale) { DateTimeFormatter.ofPattern("MM/dd HH:mm", locale) }
        val startLabel = starts.format(if (starts.toLocalDate() == date) timeFormatter else dateTimeFormatter)
        val endLabel = ends.format(if (ends.toLocalDate() == date) timeFormatter else dateTimeFormatter)
        if (event.endsAt <= event.beginsAt) startLabel
        else stringResource(R.string.cal_google_time_range, startLabel, endLabel)
    }
    val stripeColor = event.color?.let(::Color) ?: colors.accent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(ZeroSmallShape)
            .background(colors.surfaceElevated)
            .hairlineBorder(shape = ZeroSmallShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(stripeColor)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = event.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.cal_google_untitled),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!event.rrule.isNullOrBlank()) {
                    Icon(
                        imageVector = Icons.Rounded.Repeat,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Text(text = time, style = tabular.dateCompact, color = stripeColor)
            val metaParts = listOfNotNull(
                event.location?.takeIf { it.isNotBlank() },
                event.calendarName?.takeIf { it.isNotBlank() }
            )
            if (metaParts.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!event.location.isNullOrBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Place,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Event,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
