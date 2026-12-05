package com.zero.todo.feature.calendar

import android.app.TimePickerDialog
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.android.gms.maps.model.LatLng
import com.zero.todo.BuildConfig
import com.zero.todo.R
import com.zero.todo.core.common.RecurrenceRule
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroActionPill
import com.zero.todo.core.designsystem.ZeroActionPillStyle
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroDimens
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerBottom
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.core.geofence.AmapPlaceSearch
import com.zero.todo.core.geofence.PlaceSearchEngine
import com.zero.todo.core.geofence.PlaceSuggestion
import com.zero.todo.core.geofence.formatPlaceCoordinates
import com.zero.todo.data.calendar.CalendarOwnerActionRequired
import com.zero.todo.data.calendar.CalendarReminderUnsupported
import com.zero.todo.data.calendar.GoogleCalendarEvent
import com.zero.todo.domain.model.AtlasMapProvider
import com.zero.todo.domain.model.AtlasMapSettings
import com.zero.todo.domain.model.CalendarEvent
import com.zero.todo.domain.model.CalendarEventColor
import com.zero.todo.domain.model.CalendarEventDraft
import com.zero.todo.feature.execute.AtlasMainlandBoundary
import com.zero.todo.feature.execute.AtlasMapSettingsSheet
import com.zero.todo.feature.execute.isAtlasAmapSupported
import com.zero.todo.feature.execute.launchMapNavigation
import com.zero.todo.feature.execute.navigationIntents
import com.zero.todo.feature.execute.rememberMainlandBoundary
import com.zero.todo.feature.folder.PlaceMapPickerDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal sealed interface CalendarEventEditorTarget {
    data class New(val initialDate: LocalDate, val initialHour: Int? = null) : CalendarEventEditorTarget
    data class Zero(val event: CalendarEvent) : CalendarEventEditorTarget
    data class System(val event: GoogleCalendarEvent) : CalendarEventEditorTarget
}

private enum class DatePickField { START, END }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CalendarEventEditorDialog(
    target: CalendarEventEditorTarget,
    zoneId: ZoneId,
    mapSettings: AtlasMapSettings,
    googleCalendar: GoogleCalendarConnection,
    onSaveMapSettings: (AtlasMapSettings) -> Unit,
    onSaveZeroEvent: (CalendarEvent) -> Unit,
    onMoveCalendarEvent: suspend (CalendarEvent, suspend () -> Unit) -> Result<Unit>,
    onDeleteZeroEvent: (CalendarEvent) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    val boundary by rememberMainlandBoundary()

    val isReadOnly = target is CalendarEventEditorTarget.System &&
        (!target.event.canWrite || !googleCalendar.canWriteCalendar)

    val initialTimes = remember(target, zoneId) {
        when (target) {
            is CalendarEventEditorTarget.New -> {
                val startDate = target.initialDate
                val hour = (target.initialHour ?: 9).coerceIn(0, 23)
                val startTime = LocalTime.of(hour, 0)
                val endDateTime = LocalDateTime.of(startDate, startTime).plusHours(1)
                InitialEditorState(
                    title = "",
                    isAllDay = false,
                    startDate = startDate,
                    startTime = startTime,
                    endDate = endDateTime.toLocalDate(),
                    endTime = endDateTime.toLocalTime(),
                    location = "",
                    lat = null,
                    lng = null,
                    notes = "",
                    url = "",
                    colorKey = CalendarEventColor.ACCENT.storageValue,
                    recurrenceRule = null,
                    reminderMinutesBefore = 15,
                    systemCalendarId = null
                )
            }
            is CalendarEventEditorTarget.Zero -> {
                val ev = target.event
                val startZoned = Instant.ofEpochMilli(ev.startMillis).atZone(zoneId)
                val endZoned = Instant.ofEpochMilli(maxOf(ev.startMillis, ev.endMillis)).atZone(zoneId)
                val startDate = startZoned.toLocalDate()
                val endDate = if (ev.isAllDay) {
                    if (endZoned.toLocalDate().isAfter(startDate) && endZoned.hour == 0 && endZoned.minute == 0) {
                        endZoned.toLocalDate().minusDays(1)
                    } else {
                        maxOf(startDate, endZoned.toLocalDate())
                    }
                } else {
                    endZoned.toLocalDate()
                }
                InitialEditorState(
                    title = ev.title,
                    isAllDay = ev.isAllDay,
                    startDate = startDate,
                    startTime = startZoned.toLocalTime(),
                    endDate = endDate,
                    endTime = endZoned.toLocalTime(),
                    location = ev.location,
                    lat = ev.locationLatitude,
                    lng = ev.locationLongitude,
                    notes = ev.notes,
                    url = ev.url,
                    colorKey = ev.colorKey,
                    recurrenceRule = ev.recurrenceRule,
                    reminderMinutesBefore = ev.reminderMinutesBefore,
                    systemCalendarId = null
                )
            }
            is CalendarEventEditorTarget.System -> {
                val ev = target.event
                val sourceZone = if (ev.isAllDay) ZoneOffset.UTC else zoneId
                val startZoned = Instant.ofEpochMilli(ev.beginsAt).atZone(sourceZone)
                val endZoned = Instant.ofEpochMilli(maxOf(ev.beginsAt, ev.endsAt)).atZone(sourceZone)
                val startDate = startZoned.toLocalDate()
                val endDate = if (ev.isAllDay) {
                    if (endZoned.toLocalDate().isAfter(startDate) && endZoned.hour == 0 && endZoned.minute == 0) {
                        endZoned.toLocalDate().minusDays(1)
                    } else {
                        maxOf(startDate, endZoned.toLocalDate())
                    }
                } else {
                    endZoned.toLocalDate()
                }
                InitialEditorState(
                    title = ev.title.orEmpty(),
                    isAllDay = ev.isAllDay,
                    startDate = startDate,
                    startTime = if (ev.isAllDay) LocalTime.of(9, 0) else startZoned.toLocalTime(),
                    endDate = endDate,
                    endTime = if (ev.isAllDay) LocalTime.of(10, 0) else endZoned.toLocalTime(),
                    location = ev.location.orEmpty(),
                    lat = null,
                    lng = null,
                    notes = ev.description.orEmpty(),
                    url = "",
                    colorKey = CalendarEventColor.ACCENT.storageValue,
                    recurrenceRule = ev.rrule,
                    reminderMinutesBefore = ev.reminderMinutesBefore,
                    systemCalendarId = ev.calendarId
                )
            }
        }
    }

    var title by remember(target) { mutableStateOf(initialTimes.title) }
    var isAllDay by remember(target) { mutableStateOf(initialTimes.isAllDay) }
    var startDate by remember(target) { mutableStateOf(initialTimes.startDate) }
    var startTime by remember(target) { mutableStateOf(initialTimes.startTime) }
    var endDate by remember(target) { mutableStateOf(initialTimes.endDate) }
    var endTime by remember(target) { mutableStateOf(initialTimes.endTime) }
    var location by remember(target) { mutableStateOf(initialTimes.location) }
    var locationLat by remember(target) { mutableStateOf(initialTimes.lat) }
    var locationLng by remember(target) { mutableStateOf(initialTimes.lng) }
    var notes by remember(target) { mutableStateOf(initialTimes.notes) }
    var url by remember(target) { mutableStateOf(initialTimes.url) }
    var colorKey by remember(target) { mutableStateOf(initialTimes.colorKey) }
    var recurrenceRule by remember(target) { mutableStateOf(initialTimes.recurrenceRule) }
    var reminderMinutesBefore by remember(target) { mutableStateOf(initialTimes.reminderMinutesBefore) }
    var selectedSystemCalendarId by remember(target) { mutableStateOf(initialTimes.systemCalendarId) }

    val calendarAppError = stringResource(R.string.cal_event_no_editor)
    var choosingCalendar by remember(target) { mutableStateOf(false) }
    val isMoving = target !is CalendarEventEditorTarget.New && selectedSystemCalendarId != initialTimes.systemCalendarId
    val validTitle = title.isNotBlank() || (isMoving && target is CalendarEventEditorTarget.System && initialTimes.title.isBlank())
    var pickingDateFor by remember { mutableStateOf<DatePickField?>(null) }
    var showMapPicker by remember { mutableStateOf(false) }
    var providerToConfigure by remember { mutableStateOf<AtlasMapProvider?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var currentPoint by remember(target) { mutableStateOf<LatLng?>(null) }
    var locationSuggestions by remember(target) { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var isSearchingLocation by remember(target) { mutableStateOf(false) }
    var isResolvingSuggestion by remember(target) { mutableStateOf(false) }
    var locationSearchEmpty by remember(target) { mutableStateOf(false) }
    var googlePlacesNotEnabled by remember(target) { mutableStateOf(false) }
    var suppressNextAutocomplete by remember(target) { mutableStateOf(true) }
    var autocompleteSessionToken by remember(target) { mutableStateOf(UUID.randomUUID().toString()) }

    val amapKey = mapSettings.effectiveAmapKey(BuildConfig.AMAP_API_KEY)
        .takeIf { mapSettings.amapPrivacyAccepted && isAtlasAmapSupported() }

    fun amapSearcher(region: AtlasMainlandBoundary): AmapPlaceSearch? =
        amapKey?.let { AmapPlaceSearch(context, it, region) }

    suspend fun locateUserPoint(): LatLng? =
        currentPoint ?: withTimeoutOrNull(1_800L) {
            PlaceSearchEngine.fetchCurrentLocation(context)?.let { (lat, lng) ->
                LatLng(lat, lng).also { currentPoint = it }
            }
        }

    LaunchedEffect(target, isReadOnly) {
        if (!isReadOnly && currentPoint == null) {
            withTimeoutOrNull(2_500L) {
                PlaceSearchEngine.fetchCurrentLocation(context)?.let { (lat, lng) ->
                    currentPoint = LatLng(lat, lng)
                }
            }
        }
    }

    LaunchedEffect(location, isReadOnly, suppressNextAutocomplete) {
        if (isReadOnly || suppressNextAutocomplete) return@LaunchedEffect
        val trimmed = location.trim()
        if (trimmed.length < 2) {
            locationSuggestions = emptyList()
            locationSearchEmpty = false
            return@LaunchedEffect
        }
        delay(300L)
        isSearchingLocation = true
        locationSearchEmpty = false
        try {
            val user = locateUserPoint()
            val region = boundary ?: AtlasMainlandBoundary.load(context)
            val direct = PlaceSearchEngine.parseCoordinateOrMapUrl(trimmed)?.let { (lat, lng) -> LatLng(lat, lng) }
            val useAmap = mapSettings.prefersAmap(
                (user != null && region.contains(user)) || (direct != null && region.contains(direct))
            )
            val amapEngine = if (useAmap) amapSearcher(region) else null
            if (amapEngine != null) {
                val results = amapEngine.search(trimmed, user).take(6)
                locationSuggestions = results.map { res ->
                    PlaceSuggestion(
                        label = res.label,
                        address = res.address,
                        latitude = res.latitude,
                        longitude = res.longitude,
                        distanceMeters = res.distanceMeters
                    )
                }
                googlePlacesNotEnabled = false
            } else {
                val lookup = PlaceSearchEngine.suggestPlaces(
                    context = context,
                    query = trimmed,
                    biasLat = user?.latitude,
                    biasLng = user?.longitude,
                    sessionToken = autocompleteSessionToken
                )
                locationSuggestions = lookup.suggestions
                googlePlacesNotEnabled = lookup.googlePlacesNotEnabled
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep typing fluid on transient lookup failure
        } catch (_: LinkageError) {
            // Ignore optional map SDK linkage errors
        } finally {
            isSearchingLocation = false
        }
    }

    fun triggerExplicitLocationSearch() {
        val trimmed = location.trim()
        if (isReadOnly || trimmed.isEmpty() || isSearchingLocation) return
        focusManager.clearFocus()
        keyboardController?.hide()
        suppressNextAutocomplete = true
        isSearchingLocation = true
        locationSearchEmpty = false
        scope.launch {
            try {
                val user = locateUserPoint()
                val region = boundary ?: AtlasMainlandBoundary.load(context)
                val direct = PlaceSearchEngine.parseCoordinateOrMapUrl(trimmed)?.let { (lat, lng) -> LatLng(lat, lng) }
                val useAmap = mapSettings.prefersAmap(
                    (user != null && region.contains(user)) || (direct != null && region.contains(direct))
                )
                val amapEngine = if (useAmap) amapSearcher(region) else null
                if (amapEngine != null) {
                    val results = amapEngine.search(trimmed, user).take(8)
                    locationSuggestions = results.map { res ->
                        PlaceSuggestion(
                            label = res.label,
                            address = res.address,
                            latitude = res.latitude,
                            longitude = res.longitude,
                            distanceMeters = res.distanceMeters
                        )
                    }
                    googlePlacesNotEnabled = false
                } else {
                    val response = PlaceSearchEngine.searchPlacesWithStatus(
                        context = context,
                        query = trimmed,
                        biasLat = user?.latitude,
                        biasLng = user?.longitude
                    )
                    locationSuggestions = response.results.take(8).map { res ->
                        PlaceSuggestion(
                            label = res.label,
                            address = res.address,
                            latitude = res.latitude,
                            longitude = res.longitude,
                            distanceMeters = res.distanceMeters
                        )
                    }
                    googlePlacesNotEnabled = response.googlePlacesNotEnabled
                }
                locationSearchEmpty = locationSuggestions.isEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                locationSuggestions = emptyList()
                locationSearchEmpty = true
            } catch (_: LinkageError) {
                locationSuggestions = emptyList()
                locationSearchEmpty = true
            } finally {
                isSearchingLocation = false
            }
        }
    }

    fun selectLocationSuggestion(suggestion: PlaceSuggestion) {
        if (isResolvingSuggestion) return
        focusManager.clearFocus()
        keyboardController?.hide()
        suppressNextAutocomplete = true
        locationSuggestions = emptyList()
        locationSearchEmpty = false
        isResolvingSuggestion = true
        scope.launch {
            try {
                val user = currentPoint
                val resolved = PlaceSearchEngine.resolveSuggestion(
                    context = context,
                    suggestion = suggestion,
                    biasLat = user?.latitude,
                    biasLng = user?.longitude,
                    sessionToken = autocompleteSessionToken
                )
                autocompleteSessionToken = UUID.randomUUID().toString()
                if (resolved != null) {
                    suppressNextAutocomplete = true
                    location = PlaceSearchEngine.formatPlaceForEventLocation(resolved.label, resolved.address)
                    locationLat = resolved.latitude
                    locationLng = resolved.longitude
                } else {
                    suppressNextAutocomplete = true
                    location = PlaceSearchEngine.formatPlaceForEventLocation(suggestion.label, suggestion.address)
                    locationLat = suggestion.latitude
                    locationLng = suggestion.longitude
                }
                haptics.confirm()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                isResolvingSuggestion = false
            }
        }
    }

    val timeFormatter = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }
    val saveErrorText = stringResource(R.string.cal_event_save_error)
    val deleteErrorText = stringResource(R.string.cal_event_delete_error)

    val ownerActionText = stringResource(R.string.cal_event_move_owner_action)
    val unsupportedReminderText = stringResource(R.string.cal_event_move_alert_unsupported)

    fun saveToCalendar(sysCalId: Long?) {
        if (saving || !validTitle) return
        val startMillis = if (isAllDay) {
            startDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
        } else {
            LocalDateTime.of(startDate, startTime).atZone(zoneId).toInstant().toEpochMilli()
        }
        val rawEndMillis = if (isAllDay) {
            maxOf(startDate, endDate).plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        } else {
            LocalDateTime.of(endDate, endTime).atZone(zoneId).toInstant().toEpochMilli()
        }
        val endMillis = maxOf(startMillis, rawEndMillis)
        if (sysCalId != null) {
            val draft = CalendarEventDraft(
                title = title.trim(),
                startMillis = startMillis,
                endMillis = endMillis,
                isAllDay = isAllDay,
                location = location.trim(),
                locationLatitude = locationLat,
                locationLongitude = locationLng,
                notes = notes.trim(),
                url = url.trim(),
                colorKey = colorKey,
                recurrenceRule = recurrenceRule,
                reminderMinutesBefore = reminderMinutesBefore
            )
            saving = true
            errorMessage = null
            scope.launch {
                val result = if (target is CalendarEventEditorTarget.Zero) {
                    onMoveCalendarEvent(target.event) {
                        googleCalendar.onTransferEvent(target.event.id, sysCalId, draft)
                    }
                } else if (target is CalendarEventEditorTarget.System && target.event.calendarId != sysCalId) {
                    val scheduleChanged = isAllDay != initialTimes.isAllDay || startDate != initialTimes.startDate ||
                        startTime != initialTimes.startTime || endDate != initialTimes.endDate || endTime != initialTimes.endTime
                    googleCalendar.onMoveSystemEvent(target.event, sysCalId, draft, scheduleChanged)
                } else {
                    val existingId = (target as? CalendarEventEditorTarget.System)?.event?.eventId
                    googleCalendar.onSaveSystemEvent(existingId, sysCalId, draft)
                }
                result.onSuccess {
                    haptics.confirm()
                    onDismiss()
                }.onFailure {
                    haptics.reject()
                    errorMessage = when (it) {
                        is CalendarOwnerActionRequired -> ownerActionText
                        is CalendarReminderUnsupported -> unsupportedReminderText
                        else -> saveErrorText
                    }
                }
                saving = false
            }
        } else {
            val existing = (target as? CalendarEventEditorTarget.Zero)?.event
            val saved = CalendarEvent(
                id = existing?.id ?: UUID.randomUUID().toString(),
                title = title.trim(),
                startMillis = startMillis,
                endMillis = endMillis,
                isAllDay = isAllDay,
                location = location.trim(),
                locationLatitude = locationLat,
                locationLongitude = locationLng,
                notes = notes.trim(),
                url = url.trim(),
                colorKey = colorKey,
                recurrenceRule = recurrenceRule,
                reminderMinutesBefore = reminderMinutesBefore,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                isDeleted = false
            )
            haptics.confirm()
            onSaveZeroEvent(saved)
            onDismiss()
        }
    }

    fun shiftEndPreservingDuration(newStartDate: LocalDate, newStartTime: LocalTime) {
        val prevStart = LocalDateTime.of(startDate, startTime)
        val prevEnd = LocalDateTime.of(endDate, endTime)
        val duration = Duration.between(prevStart, prevEnd).let {
            if (it.isNegative || it.isZero) Duration.ofHours(1) else it
        }
        val nextStart = LocalDateTime.of(newStartDate, newStartTime)
        val nextEnd = nextStart.plus(duration)
        startDate = newStartDate
        startTime = newStartTime
        endDate = nextEnd.toLocalDate()
        endTime = nextEnd.toLocalTime()
    }

    fun openTimePicker(initial: LocalTime, onPicked: (LocalTime) -> Unit) {
        TimePickerDialog(
            context,
            { _, hour, minute -> onPicked(LocalTime.of(hour, minute)) },
            initial.hour,
            initial.minute,
            DateFormat.is24HourFormat(context)
        ).show()
    }

    fun launchDirections() {
        val lat = locationLat
        val lng = locationLng
        if (lat != null && lng != null) {
            val pt = LatLng(lat, lng)
            val inMainland = boundary?.contains(pt) == true
            val useAmap = mapSettings.prefersAmap(inMainland)
            val intents = navigationIntents(
                point = pt,
                name = location.ifBlank { title.ifBlank { "Destination" } },
                useAmap = useAmap,
                destinationInMainland = inMainland
            )
            launchMapNavigation(context, intents)
        } else if (location.isNotBlank()) {
            val query = Uri.encode(location.trim())
            val intents = listOf(
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$query")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$query")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            launchMapNavigation(context, intents)
        }
    }

    pickingDateFor?.let { field ->
        ZeroMiniCalendarDialog(
            selectedDate = if (field == DatePickField.START) startDate else endDate,
            onSelectDate = { picked ->
                if (field == DatePickField.START) {
                    shiftEndPreservingDuration(picked, startTime)
                } else {
                    endDate = if (picked.isBefore(startDate)) startDate else picked
                }
                pickingDateFor = null
            },
            onDismiss = { pickingDateFor = null }
        )
    }

    if (showMapPicker) {
        val existingPoint = if (locationLat != null && locationLng != null) {
            LatLng(locationLat!!, locationLng!!)
        } else null
        PlaceMapPickerDialog(
            settings = mapSettings,
            darkTheme = colors.isDark,
            boundary = boundary,
            initialPoint = existingPoint ?: currentPoint,
            userPoint = currentPoint,
            onSetUp = { providerToConfigure = it },
            initialRadius = 150,
            onSelect = { point, _ ->
                val coordLabel = formatPlaceCoordinates(point)
                val shouldPopulateName = location.isBlank() ||
                    PlaceSearchEngine.parseCoordinateOrMapUrl(location) != null
                locationLat = point.latitude
                locationLng = point.longitude
                suppressNextAutocomplete = true
                locationSuggestions = emptyList()
                locationSearchEmpty = false
                if (shouldPopulateName) {
                    location = coordLabel
                }
                showMapPicker = false
                if (shouldPopulateName) {
                    scope.launch {
                        val resolved = runCatching {
                            val region = boundary ?: AtlasMainlandBoundary.load(context)
                            val useAmap = mapSettings.prefersAmap(
                                region.contains(point) || currentPoint?.let(region::contains) == true
                            )
                            val amapEngine = if (useAmap) amapSearcher(region) else null
                            amapEngine?.reverse(point) ?: PlaceSearchEngine.reverseGeocode(
                                context,
                                point.latitude,
                                point.longitude
                            )
                        }.getOrNull()
                        if (resolved != null && location == coordLabel) {
                            val formatted = PlaceSearchEngine.formatPlaceForEventLocation(
                                resolved.first,
                                resolved.second
                            )
                            if (formatted.isNotBlank()) {
                                suppressNextAutocomplete = true
                                location = formatted
                            }
                        }
                    }
                }
            },
            onDismiss = { showMapPicker = false }
        )
    }

    providerToConfigure?.let { provider ->
        AtlasMapSettingsSheet(
            settings = mapSettings,
            initialProviderConfig = provider,
            onSave = {
                onSaveMapSettings(it)
                providerToConfigure = null
            },
            onDismiss = { providerToConfigure = null }
        )
    }

    val calendarPicker: @Composable () -> Unit = {
        EditorSectionCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionTitleRow(Icons.Rounded.CalendarMonth, stringResource(R.string.cal_event_calendar_source))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (target !is CalendarEventEditorTarget.System) SelectChip(
                        label = stringResource(R.string.cal_event_source_zero),
                        selected = selectedSystemCalendarId == null,
                        enabled = !saving,
                        onClick = { selectedSystemCalendarId = null }
                    )
                    googleCalendar.writableCalendars.forEach { cal ->
                        val name = cal.displayName.ifBlank { cal.accountName }
                        SelectChip(
                            label = if (cal.accountName.isNotBlank() && cal.accountName != name) {
                                stringResource(R.string.cal_event_calendar_account, name, cal.accountName)
                            } else name,
                            selected = selectedSystemCalendarId == cal.id,
                            enabled = !saving,
                            onClick = { selectedSystemCalendarId = cal.id; errorMessage = null }
                        )
                    }
                }
                if (choosingCalendar) errorMessage?.let { Text(it, color = colors.priorityUrgent, style = MaterialTheme.typography.bodySmall) }
                if (isMoving) {
                    ZeroActionPill(
                        label = stringResource(R.string.cal_event_move),
                        onClick = { saveToCalendar(selectedSystemCalendarId) },
                        enabled = !saving && validTitle,
                        style = ZeroActionPillStyle.Tinted
                    )
                    Text(stringResource(R.string.cal_event_move_hint), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                } else if (googleCalendar.canWriteCalendar && googleCalendar.writableCalendars.none { it.id != (target as? CalendarEventEditorTarget.System)?.event?.calendarId }) {
                    Text(stringResource(R.string.cal_event_move_no_target), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                if (!googleCalendar.canWriteCalendar) {
                    Text(
                        text = stringResource(R.string.cal_event_write_permission_needed),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    ZeroActionPill(
                        label = stringResource(R.string.cal_event_grant_write),
                        onClick = googleCalendar.onRequestWritePermission,
                        style = ZeroActionPillStyle.Subtle
                    )
                }
            }
        }
    }

    if (showDeleteConfirm) {
        val displayName = title.ifBlank { stringResource(R.string.cal_google_untitled) }
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.cal_event_delete_confirm_title)) },
            text = { Text(stringResource(R.string.cal_event_delete_confirm_body, displayName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        when (target) {
                            is CalendarEventEditorTarget.Zero -> {
                                haptics.confirm()
                                onDeleteZeroEvent(target.event)
                                onDismiss()
                            }
                            is CalendarEventEditorTarget.System -> {
                                scope.launch {
                                    saving = true
                                    googleCalendar.onDeleteSystemEvent(target.event.eventId)
                                        .onSuccess {
                                            haptics.confirm()
                                            onDismiss()
                                        }
                                        .onFailure {
                                            haptics.reject()
                                            errorMessage = deleteErrorText
                                        }
                                    saving = false
                                }
                            }
                            is CalendarEventEditorTarget.New -> onDismiss()
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = colors.priorityUrgent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(ZeroCardShape)
                .background(colors.surfaceElevated)
                .hairlineBorder(shape = ZeroCardShape)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .hairlineDividerBottom()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onDismiss, enabled = !saving, modifier = Modifier.size(ZeroDimens.ToolbarControl)) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.action_cancel), tint = colors.textSecondary)
                }
                Text(
                    text = stringResource(
                        when {
                            isReadOnly -> R.string.cal_event_detail
                            target is CalendarEventEditorTarget.New -> R.string.cal_event_new
                            else -> R.string.cal_event_edit
                        }
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (!isReadOnly) {
                    ZeroActionPill(
                        label = stringResource(R.string.action_save),
                        onClick = { saveToCalendar(selectedSystemCalendarId) },
                        enabled = !saving && title.isNotBlank() && !isMoving,
                        style = ZeroActionPillStyle.Tinted,
                        leadingIcon = Icons.Rounded.Check
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isReadOnly) {
                    Text(
                        text = stringResource(R.string.cal_event_read_only_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ZeroSmallShape)
                            .background(colors.surface)
                            .hairlineBorder(shape = ZeroSmallShape)
                            .padding(10.dp)
                    )
                    if (target.event.canWrite && !googleCalendar.canWriteCalendar) {
                        ZeroActionPill(
                            label = stringResource(R.string.cal_event_grant_write),
                            onClick = googleCalendar.onRequestWritePermission,
                            style = ZeroActionPillStyle.Tinted
                        )
                    }
                }

                if (!choosingCalendar) errorMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.priorityUrgent
                    )
                }

                // Title
                EditorSectionCard {
                    BasicTextField(
                        value = title,
                        onValueChange = { if (!isReadOnly) title = it },
                        readOnly = isReadOnly,
                        textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            if (title.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.cal_event_title_placeholder),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textMuted
                                )
                            }
                            inner()
                        }
                    )
                }

                if (target is CalendarEventEditorTarget.New) calendarPicker()

                // Location + Live Autocomplete + Search + Map / Directions
                EditorSectionCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Place, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                            BasicTextField(
                                value = location,
                                onValueChange = { next ->
                                    if (!isReadOnly) {
                                        suppressNextAutocomplete = false
                                        location = next
                                        locationLat = null
                                        locationLng = null
                                        locationSearchEmpty = false
                                    }
                                },
                                readOnly = isReadOnly,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { triggerExplicitLocationSearch() }),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                                cursorBrush = SolidColor(colors.accent),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (location.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.cal_event_location_placeholder),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    inner()
                                }
                            )
                            if (!isReadOnly && location.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        suppressNextAutocomplete = true
                                        location = ""
                                        locationLat = null
                                        locationLng = null
                                        locationSuggestions = emptyList()
                                        locationSearchEmpty = false
                                        googlePlacesNotEnabled = false
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cal_event_location_clear),
                                        tint = colors.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (!isReadOnly) {
                                val canSearch = location.isNotBlank() && !isSearchingLocation && !isResolvingSuggestion
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(ZeroSmallShape)
                                        .background(if (location.isNotBlank()) colors.accent else colors.background)
                                        .hairlineBorder(
                                            shape = ZeroSmallShape,
                                            color = if (location.isNotBlank()) colors.accent else colors.hairlineBorder
                                        )
                                        .clickable(enabled = canSearch) { triggerExplicitLocationSearch() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSearchingLocation || isResolvingSuggestion) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = if (location.isNotBlank()) colors.onAccent else colors.accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = stringResource(R.string.place_search_btn),
                                            tint = if (location.isNotBlank()) colors.onAccent else colors.textMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (!isReadOnly && locationSuggestions.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.cal_event_location_results_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                locationSuggestions.take(6).forEach { suggestion ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(ZeroSmallShape)
                                            .background(colors.background)
                                            .hairlineBorder(shape = ZeroSmallShape)
                                            .clickable(enabled = !isResolvingSuggestion) {
                                                selectLocationSuggestion(suggestion)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.LocationOn,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = suggestion.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (suggestion.address.isNotBlank() &&
                                                !suggestion.address.equals(suggestion.label, ignoreCase = true)
                                            ) {
                                                Text(
                                                    text = suggestion.address,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.textMuted,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        suggestion.distanceMeters?.let { dist ->
                                            Text(
                                                text = stringResource(R.string.place_distance_away, dist),
                                                style = tabular.dateCompact,
                                                color = colors.accent
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (!isReadOnly && locationSearchEmpty) {
                            Text(
                                text = stringResource(R.string.place_search_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        }

                        if (!isReadOnly && googlePlacesNotEnabled && (location.isNotBlank() || locationSuggestions.isNotEmpty())) {
                            Text(
                                text = stringResource(R.string.place_google_api_fallback_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isReadOnly) {
                                ZeroActionPill(
                                    label = stringResource(R.string.cal_event_pick_map),
                                    onClick = { showMapPicker = true },
                                    style = ZeroActionPillStyle.Subtle,
                                    leadingIcon = Icons.Rounded.AddLocationAlt
                                )
                            }
                            if (location.isNotBlank() || (locationLat != null && locationLng != null)) {
                                ZeroActionPill(
                                    label = stringResource(R.string.cal_event_directions),
                                    onClick = { launchDirections() },
                                    style = ZeroActionPillStyle.Tinted,
                                    leadingIcon = Icons.Rounded.Directions
                                )
                            }
                        }
                    }
                }

                // All-day & Start / End Time
                EditorSectionCard {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .hairlineDividerBottom()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Schedule, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = stringResource(R.string.cal_event_all_day),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary
                                )
                            }
                            Switch(
                                checked = isAllDay,
                                onCheckedChange = { if (!isReadOnly) isAllDay = it },
                                enabled = !isReadOnly,
                                colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent)
                            )
                        }

                        DateTimeRow(
                            label = stringResource(R.string.cal_event_starts),
                            dateText = ZeroDateFormatter.formatMonthDayWeekday(startDate, locale),
                            timeText = if (isAllDay) null else startTime.format(timeFormatter),
                            enabled = !isReadOnly,
                            onPickDate = { pickingDateFor = DatePickField.START },
                            onPickTime = {
                                openTimePicker(startTime) { picked -> shiftEndPreservingDuration(startDate, picked) }
                            }
                        )

                        Box(modifier = Modifier.fillMaxWidth().hairlineDividerBottom())

                        DateTimeRow(
                            label = stringResource(R.string.cal_event_ends),
                            dateText = ZeroDateFormatter.formatMonthDayWeekday(endDate, locale),
                            timeText = if (isAllDay) null else endTime.format(timeFormatter),
                            enabled = !isReadOnly,
                            onPickDate = { pickingDateFor = DatePickField.END },
                            onPickTime = {
                                openTimePicker(endTime) { picked ->
                                    val candidate = LocalDateTime.of(endDate, picked)
                                    val startDt = LocalDateTime.of(startDate, startTime)
                                    if (candidate.isBefore(startDt)) {
                                        endDate = startDt.toLocalDate()
                                        endTime = startDt.toLocalTime()
                                    } else {
                                        endTime = picked
                                    }
                                }
                            }
                        )

                        if (!isAllDay && !isReadOnly) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(30L to "30m", 60L to "1h", 120L to "2h").forEach { (mins, label) ->
                                    val startDt = LocalDateTime.of(startDate, startTime)
                                    val endDt = startDt.plusMinutes(mins)
                                    val active = LocalDateTime.of(endDate, endTime) == endDt
                                    Box(
                                        modifier = Modifier
                                            .clip(ZeroSmallShape)
                                            .background(if (active) colors.accentSubtle else colors.background)
                                            .hairlineBorder(
                                                shape = ZeroSmallShape,
                                                color = if (active) colors.accent else colors.hairlineBorder
                                            )
                                            .clickable {
                                                endDate = endDt.toLocalDate()
                                                endTime = endDt.toLocalTime()
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(label, style = tabular.dateCompact, color = if (active) colors.accent else colors.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }

                // Repeat
                EditorSectionCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SectionTitleRow(Icons.Rounded.Repeat, stringResource(R.string.cal_event_repeat))
                        val repeatOptions = listOf(
                            null to stringResource(R.string.recur_none),
                            RecurrenceRule.PRESET_DAILY.toRruleString() to stringResource(R.string.recur_daily),
                            RecurrenceRule.PRESET_WEEKDAYS.toRruleString() to stringResource(R.string.recur_weekdays),
                            RecurrenceRule.PRESET_WEEKLY.toRruleString() to stringResource(R.string.recur_weekly),
                            RecurrenceRule.PRESET_MONTHLY.toRruleString() to stringResource(R.string.recur_monthly),
                            RecurrenceRule.PRESET_MONTH_END.toRruleString() to stringResource(R.string.recur_month_end),
                            RecurrenceRule.PRESET_YEARLY.toRruleString() to stringResource(R.string.cal_recur_yearly)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            repeatOptions.forEach { (rruleValue, label) ->
                                val selected = recurrenceRule == rruleValue
                                SelectChip(
                                    label = label,
                                    selected = selected,
                                    enabled = !isReadOnly,
                                    onClick = { recurrenceRule = rruleValue }
                                )
                            }
                        }
                    }
                }

                // Alert
                EditorSectionCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SectionTitleRow(Icons.Rounded.NotificationsNone, stringResource(R.string.cal_event_alert))
                        val alertOptions = listOf(
                            null to stringResource(R.string.cal_event_alert_none),
                            0 to stringResource(R.string.cal_event_alert_at_time),
                            5 to stringResource(R.string.cal_event_alert_minutes, 5),
                            15 to stringResource(R.string.cal_event_alert_minutes, 15),
                            30 to stringResource(R.string.cal_event_alert_minutes, 30),
                            60 to stringResource(R.string.cal_event_alert_hour),
                            1440 to stringResource(R.string.cal_event_alert_day)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            alertOptions.forEach { (mins, label) ->
                                SelectChip(
                                    label = label,
                                    selected = reminderMinutesBefore == mins,
                                    enabled = !isReadOnly,
                                    onClick = { reminderMinutesBefore = mins }
                                )
                            }
                        }
                    }
                }

                if (selectedSystemCalendarId == null && target !is CalendarEventEditorTarget.System) {
                    EditorSectionCard {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.cal_event_color),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CalendarEventColor.entries.forEach { swatch ->
                                    val swatchColor = if (swatch == CalendarEventColor.ACCENT) {
                                        colors.accent
                                    } else {
                                        Color(swatch.argb(colors.isDark))
                                    }
                                    val selected = colorKey == swatch.storageValue
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(swatchColor)
                                            .then(
                                                if (selected) Modifier.hairlineBorder(CircleShape, colors.textPrimary)
                                                else Modifier
                                            )
                                            .clickable {
                                                haptics.reorderTick()
                                                colorKey = swatch.storageValue
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = colors.onAccent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // URL
                EditorSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Link, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        BasicTextField(
                            value = url,
                            onValueChange = { if (!isReadOnly) url = it },
                            readOnly = isReadOnly,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (url.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.cal_event_url_placeholder),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textMuted
                                    )
                                }
                                inner()
                            }
                        )
                        if (url.trim().startsWith("http://", true) || url.trim().startsWith("https://", true)) {
                            ZeroActionPill(
                                label = stringResource(R.string.cal_event_open_url),
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                },
                                style = ZeroActionPillStyle.Tinted,
                                leadingIcon = Icons.AutoMirrored.Rounded.OpenInNew
                            )
                        }
                    }
                }

                // Notes
                EditorSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Notes,
                            null,
                            tint = colors.textSecondary,
                            modifier = Modifier.padding(top = 2.dp).size(18.dp)
                        )
                        BasicTextField(
                            value = notes,
                            onValueChange = { if (!isReadOnly) notes = it },
                            readOnly = isReadOnly,
                            minLines = 2,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (notes.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.cal_event_notes_placeholder),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textMuted
                                    )
                                }
                                inner()
                            }
                        )
                    }
                }

                if (target is CalendarEventEditorTarget.Zero || (target is CalendarEventEditorTarget.System && target.event.canWrite)) {
                    ZeroActionPill(
                        label = stringResource(R.string.cal_event_move_to_calendar),
                        onClick = {
                            choosingCalendar = !choosingCalendar
                            selectedSystemCalendarId = initialTimes.systemCalendarId
                            errorMessage = null
                        },
                        enabled = !saving,
                        style = ZeroActionPillStyle.Subtle
                    )
                }

                if (choosingCalendar) calendarPicker()

                if (choosingCalendar && target is CalendarEventEditorTarget.System && target.event.canWrite) {
                    ZeroActionPill(
                        label = stringResource(R.string.cal_event_edit_in_calendar),
                        onClick = {
                            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, target.event.eventId)
                            val intent = Intent(Intent.ACTION_EDIT, uri)
                            runCatching { context.startActivity(intent) }
                                .onSuccess { onDismiss() }
                                .onFailure { errorMessage = calendarAppError }
                        },
                        enabled = !saving && initialTimes == InitialEditorState(
                            title, isAllDay, startDate, startTime, endDate, endTime, location, locationLat,
                            locationLng, notes, url, colorKey, recurrenceRule, reminderMinutesBefore, initialTimes.systemCalendarId
                        ),
                        style = ZeroActionPillStyle.Subtle
                    )
                }

                // Delete action
                if (target !is CalendarEventEditorTarget.New && !isReadOnly) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(ZeroSmallShape)
                            .background(colors.priorityUrgent.copy(alpha = 0.10f))
                            .hairlineBorder(ZeroSmallShape, colors.priorityUrgent.copy(alpha = 0.35f))
                            .clickable(enabled = !saving) { showDeleteConfirm = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = colors.priorityUrgent, modifier = Modifier.size(18.dp))
                            Text(
                                text = stringResource(R.string.cal_event_delete),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.priorityUrgent
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class InitialEditorState(
    val title: String,
    val isAllDay: Boolean,
    val startDate: LocalDate,
    val startTime: LocalTime,
    val endDate: LocalDate,
    val endTime: LocalTime,
    val location: String,
    val lat: Double?,
    val lng: Double?,
    val notes: String,
    val url: String,
    val colorKey: String,
    val recurrenceRule: String?,
    val reminderMinutesBefore: Int?,
    val systemCalendarId: Long?
)

@Composable
private fun EditorSectionCard(content: @Composable () -> Unit) {
    val colors = ZeroTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ZeroSmallShape)
            .background(colors.surface)
            .hairlineBorder(shape = ZeroSmallShape)
    ) {
        content()
    }
}

@Composable
private fun SectionTitleRow(icon: ImageVector, label: String) {
    val colors = ZeroTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
    }
}

@Composable
private fun DateTimeRow(
    label: String,
    dateText: String,
    timeText: String?,
    enabled: Boolean,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(ZeroSmallShape)
                .background(colors.background)
                .hairlineBorder(shape = ZeroSmallShape)
                .clickable(enabled = enabled, onClick = onPickDate)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = dateText,
                style = tabular.dateCompact,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (timeText != null) {
            Box(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(ZeroSmallShape)
                    .background(colors.background)
                    .hairlineBorder(shape = ZeroSmallShape)
                    .clickable(enabled = enabled, onClick = onPickTime)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = timeText,
                    style = tabular.timestamp,
                    color = colors.accent,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SelectChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(ZeroSmallShape)
            .background(if (selected) colors.accentSubtle else colors.background)
            .hairlineBorder(
                shape = ZeroSmallShape,
                color = if (selected) colors.accent else colors.hairlineBorder
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.accent else colors.textPrimary,
            maxLines = 2
        )
    }
}
