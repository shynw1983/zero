package com.zero.todo.data.repository

import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.data.local.entity.CalendarEventEntity
import com.zero.todo.data.local.entity.FocusSessionEntity
import com.zero.todo.data.local.entity.FolderEntity
import com.zero.todo.data.local.entity.TagEntity
import com.zero.todo.data.local.entity.TagPlaceEntity
import com.zero.todo.data.local.entity.TaskEntity
import com.zero.todo.data.local.entity.TaskWithTags
import com.zero.todo.domain.model.CalendarEvent
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.FocusSession
import com.zero.todo.domain.model.Folder
import com.zero.todo.domain.model.PlaceTriggerMode
import com.zero.todo.domain.model.TagItem
import com.zero.todo.domain.model.TagPlace
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority

fun FolderEntity.toDomain(): Folder = Folder(
    id = id,
    parentId = parentId,
    name = name,
    icon = icon,
    colorHex = colorHex,
    sortOrder = sortOrder,
    isExpanded = isExpanded,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

fun Folder.toEntity(): FolderEntity = FolderEntity(
    id = id,
    parentId = parentId,
    name = name,
    icon = icon,
    colorHex = colorHex,
    sortOrder = sortOrder,
    isExpanded = isExpanded,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

fun TagEntity.toDomain(places: List<TagPlace> = emptyList()): TagItem = TagItem(
    id = id,
    parentId = parentId,
    name = name,
    colorHex = colorHex,
    isExpanded = isExpanded,
    isPlaceTag = isPlaceTag,
    placeTriggerMode = PlaceTriggerMode.fromStorage(placeTriggerMode),
    places = places,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
    sortOrder = sortOrder
)

fun TagPlaceEntity.toDomain(): TagPlace = TagPlace(
    id = id,
    tagId = tagId,
    label = label,
    address = address,
    latitude = latitude,
    longitude = longitude,
    radiusMeters = radiusMeters,
    isEnabled = isEnabled,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun TagPlace.toEntity(): TagPlaceEntity = TagPlaceEntity(
    id = id,
    tagId = tagId,
    label = label,
    address = address,
    latitude = latitude,
    longitude = longitude,
    radiusMeters = radiusMeters,
    isEnabled = isEnabled,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun TaskEntity.toDomain(tags: List<TagItem> = emptyList()): TaskItem = TaskItem(
    id = id,
    folderId = folderId,
    parentTaskId = parentTaskId,
    title = title,
    description = description,
    priority = TaskPriority.fromInt(priority),
    isCompleted = isCompleted,
    completedAt = completedAt,
    dueDate = dueDate,
    isAllDay = isAllDay,
    reminderAt = reminderAt,
    recurrenceRule = recurrenceRule,
    firstStep = firstStep,
    firstStepCompleted = firstStepCompleted,
    estimatedMinutes = estimatedMinutes,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
    placeTriggerOverride = com.zero.todo.domain.model.PlaceTriggerMode.fromStorageOrNull(placeTriggerOverride),
    tags = tags,
    installmentReminderRule = installmentReminderRule,
    reminderDisabled = reminderDisabled,
    recurrenceAnchor = recurrenceAnchor,
    plannedDate = plannedDate,
    plannedStartMinute = plannedStartMinute,
    deferCount = deferCount,
    projectStartMonth = ZeroDateFormatter.parseProjectMonth(projectStartMonth)
)

fun TaskWithTags.toDomain(): TaskItem = task.toDomain(
    tags = tags.filterNot { it.isDeleted }.map { it.toDomain() }
)

fun TaskItem.toEntity(): TaskEntity = TaskEntity(
    id = id,
    folderId = folderId,
    parentTaskId = parentTaskId,
    title = title,
    description = description,
    priority = priority.value,
    isCompleted = isCompleted,
    completedAt = completedAt,
    dueDate = dueDate,
    isAllDay = isAllDay,
    reminderAt = reminderAt,
    recurrenceRule = recurrenceRule,
    firstStep = firstStep,
    firstStepCompleted = firstStepCompleted,
    estimatedMinutes = estimatedMinutes,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
    placeTriggerOverride = placeTriggerOverride?.storageValue,
    installmentReminderRule = installmentReminderRule,
    reminderDisabled = reminderDisabled,
    recurrenceAnchor = recurrenceAnchor,
    plannedDate = plannedDate,
    plannedStartMinute = plannedStartMinute,
    deferCount = deferCount,
    projectStartMonth = projectStartMonth?.toString()
)

fun FocusSessionEntity.toDomain(): FocusSession = FocusSession(
    id = id,
    taskId = taskId,
    durationSeconds = durationSeconds,
    mode = FocusMode.fromStorage(mode),
    completedAt = completedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

fun CalendarEventEntity.toDomain(): CalendarEvent = CalendarEvent(
    id = id,
    title = title,
    startMillis = startMillis,
    endMillis = endMillis,
    isAllDay = isAllDay,
    location = location,
    locationLatitude = locationLatitude,
    locationLongitude = locationLongitude,
    notes = notes,
    url = url,
    colorKey = colorKey,
    recurrenceRule = recurrenceRule,
    reminderMinutesBefore = reminderMinutesBefore,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

fun CalendarEvent.toEntity(): CalendarEventEntity = CalendarEventEntity(
    id = id,
    title = title,
    startMillis = startMillis,
    endMillis = endMillis,
    isAllDay = isAllDay,
    location = location,
    locationLatitude = locationLatitude,
    locationLongitude = locationLongitude,
    notes = notes,
    url = url,
    colorKey = colorKey,
    recurrenceRule = recurrenceRule,
    reminderMinutesBefore = reminderMinutesBefore,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)
