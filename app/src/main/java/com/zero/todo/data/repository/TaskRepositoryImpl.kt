package com.zero.todo.data.repository

import com.zero.todo.data.cloud.batchReadOnlyIds
import androidx.room.withTransaction
import com.zero.todo.core.common.TaskReminderTiming
import com.zero.todo.core.common.InstallmentReminder
import com.zero.todo.core.common.InstallmentRule
import com.zero.todo.core.common.InstallmentTitle
import com.zero.todo.core.common.FractionalIndex
import com.zero.todo.core.common.RecurrenceRule
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.local.dao.FolderDao
import com.zero.todo.data.local.dao.TaskDao
import com.zero.todo.data.local.entity.SyncedPreferenceEntity
import com.zero.todo.data.local.entity.TaskCommentEntity
import com.zero.todo.data.local.entity.TaskEntity
import com.zero.todo.data.local.entity.TaskAttachmentEntity
import com.zero.todo.data.local.entity.TaskFileEntity
import com.zero.todo.data.local.entity.TaskTagCrossRef
import com.zero.todo.data.local.entity.TaskTemplateEntity
import com.zero.todo.domain.model.BatchUndoChange
import com.zero.todo.domain.model.PlaceTriggerMode
import com.zero.todo.domain.model.TaskComment
import com.zero.todo.domain.model.TaskCommentKind
import com.zero.todo.domain.model.TaskDeadlineSnapshot
import com.zero.todo.domain.model.TaskFileItem
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPlacement
import com.zero.todo.domain.model.TaskPlacementChange
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskTemplate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TaskRepositoryImpl @Inject constructor(
    private val database: ZeroDatabase,
    private val taskDao: TaskDao,
    private val folderDao: FolderDao
) : TaskRepository {

    override fun observeInboxTasks(): Flow<List<TaskItem>> =
        taskDao.observeInboxTasks().map { list -> list.map { it.toDomain() } }

    override fun observeTasksByFolder(
        folderId: String,
        includeSubfolders: Boolean
    ): Flow<List<TaskItem>> {
        val source = if (includeSubfolders) {
            taskDao.observeTasksInFolderSubtree(folderId)
        } else {
            taskDao.observeTasksByFolder(folderId)
        }
        return source.map { list -> list.map { it.toDomain() } }
    }

    override fun observeSubtasks(parentTaskId: String): Flow<List<TaskItem>> =
        taskDao.observeSubtasks(parentTaskId).map { list -> list.map { it.toDomain() } }

    override fun observeDescendantSubtasks(rootTaskId: String): Flow<List<TaskItem>> =
        taskDao.observeDescendantSubtasks(rootTaskId).map { list -> list.map { it.toDomain() } }

    override fun observeTasksDueBetween(startMillis: Long, endMillis: Long): Flow<List<TaskItem>> =
        taskDao.observeTasksDueBetween(startMillis, endMillis).map { list -> list.map { it.toDomain() } }

    override fun observeTodayAndOverdueTasks(
        todayStartMillis: Long,
        tomorrowStartMillis: Long
    ): Flow<List<TaskItem>> =
        taskDao.observeTodayAndOverdueTasks(todayStartMillis, tomorrowStartMillis)
            .map { list -> list.map { it.toDomain() } }

    override fun observeAllActiveTopLevelTasks(): Flow<List<TaskItem>> =
        taskDao.observeAllActiveTopLevelTasks().map { list -> list.map { it.toDomain() } }

    override fun observeAllActiveTasks(): Flow<List<TaskItem>> =
        taskDao.observeAllActiveTasks().map { list -> list.map { it.toDomain() } }

    override fun observeDeletedTasks(): Flow<List<TaskItem>> =
        taskDao.observeDeletedTasks().map { list -> list.map { it.toDomain() } }

    override fun observeTaskWithTags(taskId: String): Flow<TaskItem?> =
        taskDao.observeTaskWithTags(taskId).map { it?.toDomain() }

    override suspend fun getTaskById(taskId: String): TaskItem? =
        taskDao.getTaskWithTags(taskId)?.toDomain()

    override suspend fun getDescendantSubtasksSnapshot(rootTaskId: String): List<TaskItem> =
        taskDao.getDescendantSubtasksSnapshot(rootTaskId).map { it.toDomain() }

    override suspend fun getUpcomingReminderTasks(nowMillis: Long): List<TaskItem> =
        taskDao.getUpcomingReminderTasks(nowMillis).map { it.toDomain() }

    override fun observeAttachment(taskId: String): Flow<ByteArray?> = taskDao.observeAttachment(taskId)

    override suspend fun createSharedTask(title: String, originalText: String, jpeg: ByteArray?): TaskItem =
        database.withTransaction {
            val task = createTask(title = title, description = originalText)
            if (jpeg != null) {
                require(jpeg.isNotEmpty() && jpeg.size <= TaskAttachmentEntity.MAX_BYTES)
                taskDao.saveAttachment(TaskAttachmentEntity(task.id, jpeg))
            }
            task
        }

    override suspend fun saveAttachment(taskId: String, jpeg: ByteArray) {
        require(jpeg.isNotEmpty() && jpeg.size <= TaskAttachmentEntity.MAX_BYTES)
        taskDao.saveAttachment(TaskAttachmentEntity(taskId, jpeg))
    }

    override suspend fun deleteAttachment(taskId: String) {
        taskDao.deleteAttachment(taskId)
    }

    override suspend fun duplicateTaskSubtree(taskId: String, copySuffix: String): TaskItem? =
        database.withTransaction {
            val root = taskDao.getTaskWithTags(taskId)?.toDomain() ?: return@withTransaction null
            val sources = listOf(root) + getDescendantSubtasksSnapshot(taskId)
            val clonedIds = mutableMapOf<String, String>()
            val tagDao = database.tagDao()
            var rootCopy: TaskItem? = null
            sources.forEach { source ->
                val isRoot = source.id == taskId
                val copy = createTask(
                    title = if (isRoot) source.title + copySuffix else source.title,
                    folderId = source.folderId,
                    parentTaskId = if (isRoot) source.parentTaskId else clonedIds.getValue(source.parentTaskId!!),
                    description = source.description,
                    priority = source.priority,
                    dueDate = null,
                    isAllDay = true,
                    reminderAt = null,
                    recurrenceRule = source.recurrenceRule,
                    firstStep = source.firstStep,
                    estimatedMinutes = source.estimatedMinutes,
                    placeTriggerOverride = source.placeTriggerOverride,
                    reminderDisabled = source.reminderDisabled,
                    recurrenceAnchor = null,
                    plannedDate = null
                )
                source.tags.forEach { tag -> tagDao.attachTagToTask(TaskTagCrossRef(copy.id, tag.id)) }
                taskDao.getAttachment(source.id)?.let { jpeg ->
                    taskDao.saveAttachment(TaskAttachmentEntity(copy.id, jpeg))
                }
                database.taskFileDao().getFilesForTask(source.id).take(TaskFileEntity.MAX_FILES_PER_TASK).forEach { file ->
                    database.taskFileDao().upsertFile(
                        file.copy(
                            id = UUID.randomUUID().toString(),
                            taskId = copy.id,
                            createdAt = System.currentTimeMillis()
                        )
                    )
                }
                clonedIds[source.id] = copy.id
                if (isRoot) rootCopy = copy
            }
            rootCopy?.let { taskDao.getTaskWithTags(it.id)?.toDomain() ?: it }
        }

    override suspend fun reuseChecklist(sourceId: String, title: String, checklist: String): TaskItem? =
        database.withTransaction {
            val source = taskDao.getTaskById(sourceId) ?: return@withTransaction null
            createTask(title = title, folderId = source.folderId, parentTaskId = source.parentTaskId, description = checklist)
        }

    override suspend fun nextInstallment(source: TaskItem, rule: InstallmentRule, allDayMinutes: Int): TaskItem? =
        database.withTransaction {
            val current = getTaskById(source.id) ?: return@withTransaction null
            if (current.title != source.title || current.parentTaskId != source.parentTaskId || current.folderId != source.folderId) {
                return@withTransaction null
            }
            val title = InstallmentTitle(current.title).preview(rule)?.next ?: return@withTransaction null
            val target = InstallmentTitle(title).comparableOccurrence(rule)
            val existing = taskDao.getSiblingTasks(current.folderId, current.parentTaskId)
                .firstOrNull { InstallmentTitle(it.title).comparableOccurrence(rule) == target }
            if (existing != null) return@withTransaction getTaskById(existing.id)
            val disabled = current.reminderDisabled || (current.dueDate != null && current.reminderAt == null)
            val reminder = if (disabled) null else InstallmentReminder.inherit(current.dueDate, current.reminderAt,
                current.isAllDay, current.installmentReminderRule, allDayMinutes)
            val next = createTask(title, folderId = current.folderId, parentTaskId = current.parentTaskId,
                priority = current.priority, firstStep = current.firstStep, estimatedMinutes = current.estimatedMinutes,
                placeTriggerOverride = current.placeTriggerOverride, reminderDisabled = disabled, installmentReminderRule = reminder)
            val tagDao = database.tagDao()
            current.tags.forEach { tag -> tagDao.attachTagToTask(TaskTagCrossRef(next.id, tag.id)) }
            getTaskById(next.id)
        }

    override suspend fun createTask(
        title: String,
        folderId: String?,
        parentTaskId: String?,
        description: String,
        priority: TaskPriority,
        dueDate: Long?,
        isAllDay: Boolean,
        reminderAt: Long?,
        recurrenceRule: String?,
        firstStep: String?,
        estimatedMinutes: Int?,
        placeTriggerOverride: PlaceTriggerMode?,
        reminderDisabled: Boolean,
        recurrenceAnchor: Long?,
        plannedDate: LocalDate?,
        id: String,
        installmentReminderRule: String?,
        extraReminders: List<Long>
    ): TaskItem {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Task title must not be blank" }

        return database.withTransaction {
            val targetFolder = if (parentTaskId == null) folderId else {
                requireNotNull(taskDao.getTaskById(parentTaskId)) {
                    "Parent task does not exist or is deleted: $parentTaskId"
                }.folderId
            }
            if (targetFolder != null) {
                requireNotNull(folderDao.getFolderById(targetFolder)) {
                    "Target folder does not exist or is deleted: $targetFolder"
                }
            }
            val now = System.currentTimeMillis()
            val maxSortOrder = taskDao.getMaxSortOrder(targetFolder, parentTaskId)
            val sortOrder = if (maxSortOrder == null) {
                FractionalIndex.first()
            } else {
                FractionalIndex.after(maxSortOrder)
            }
            val entity = TaskEntity(
                id = id,
                folderId = targetFolder,
                parentTaskId = parentTaskId,
                title = trimmedTitle,
                description = description,
                priority = priority.value,
                isCompleted = false,
                completedAt = null,
                dueDate = dueDate,
                isAllDay = isAllDay,
                reminderAt = reminderAt,
                recurrenceRule = recurrenceRule,
                firstStep = firstStep,
                estimatedMinutes = estimatedMinutes,
                sortOrder = sortOrder,
                createdAt = now,
                updatedAt = now,
                isDeleted = false,
                placeTriggerOverride = placeTriggerOverride?.storageValue,
                reminderDisabled = reminderDisabled,
                installmentReminderRule = installmentReminderRule,
                extraReminders = encodeExtraReminders(extraReminders.filter { it != reminderAt }),
                recurrenceAnchor = recurrenceAnchor.takeIf { recurrenceRule != null },
                plannedDate = plannedDate?.toString()
            )
            taskDao.upsertTask(entity)
            entity.toDomain()
        }
    }

    override suspend fun updateTask(taskId: String, edit: (TaskItem) -> TaskItem): TaskItem? =
        database.withTransaction {
            val current = taskDao.getTaskById(taskId)?.toDomain() ?: return@withTransaction null
            val edited = edit(current)
            val trimmedTitle = edited.title.trim()
            require(trimmedTitle.isNotEmpty()) { "Task title must not be blank" }
            val updated = edited.copy(
                title = trimmedTitle,
                updatedAt = System.currentTimeMillis()
            )
            taskDao.updateTask(updated.toEntity())
            updated
        }

    override suspend fun setTaskCompleted(taskId: String, isCompleted: Boolean) {
        val now = System.currentTimeMillis()
        taskDao.updateCompletion(
            taskId = taskId,
            isCompleted = isCompleted,
            completedAt = if (isCompleted) now else null,
            updatedAt = now
        )
    }

    override suspend fun setProjectStartMonth(taskId: String, month: YearMonth?) {
        require(month == null || month.year in 1..9999)
        taskDao.updateProjectStartMonth(taskId, month?.toString(), System.currentTimeMillis())
    }

    override suspend fun completeTask(taskId: String, today: LocalDate): List<TaskItem>? =
        database.withTransaction {
            val task = taskDao.getTaskWithTags(taskId)?.toDomain() ?: return@withTransaction null
            if (task.isCompleted) return@withTransaction null
            setTaskCompleted(taskId, true)
            val rule = RecurrenceRule.parse(task.recurrenceRule) ?: return@withTransaction emptyList()
            val zone = ZoneId.systemDefault()
            val todayStart = ZeroDateFormatter.startOfDayMillis(today, zone)
            val baseForShift = task.dueDate ?: todayStart
            val nextDueMillis = rule.nextDueOnComplete(task.dueDate, today, task.recurrenceAnchor, zone)
            fun dateOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
            val days = ChronoUnit.DAYS.between(dateOf(baseForShift), dateOf(nextDueMillis))
            fun shiftDate(millis: Long?): Long? = millis?.let {
                Instant.ofEpochMilli(it).atZone(zone).plusDays(days).toInstant().toEpochMilli()
            }
            val nextSeriesAnchor = if (rule.scheduleMode == RecurrenceRule.ScheduleMode.AFTER_COMPLETION) {
                nextDueMillis
            } else {
                task.recurrenceAnchor ?: baseForShift
            }

            val seriesId = task.id.replaceFirst(Regex("^zr1:[0-9]+:"), "")
            val occurrenceId = "zr1:$nextDueMillis:$seriesId"
            if (taskDao.getTaskById(occurrenceId) != null || taskDao.isTrashed(occurrenceId)) {
                return@withTransaction emptyList()
            }
            val sources = listOf(task) + getDescendantSubtasksSnapshot(taskId)
            val clonedIds = mutableMapOf<String, String>()
            val tagDao = database.tagDao()
            sources.map { source ->
                val root = source.id == taskId
                val due = if (root) nextDueMillis else shiftDate(source.dueDate)
                val inherited = due?.let { InstallmentReminder.resolve(source.installmentReminderRule, it, source.isAllDay, zone) }
                val reminder = when {
                    source.reminderDisabled -> null
                    inherited != null -> inherited
                    source.reminderAt == null -> null
                    source.dueDate != null && due != null -> TaskReminderTiming.moved(
                        source.dueDate, source.reminderAt, due, source.isAllDay, source.isAllDay, zone = zone)
                    else -> shiftDate(source.reminderAt)
                }
                val shiftedExtra = if (source.reminderDisabled) emptyList() else source.extraReminders.mapNotNull { rem ->
                    when {
                        source.dueDate != null && due != null -> TaskReminderTiming.moved(
                            source.dueDate, rem, due, source.isAllDay, source.isAllDay, zone = zone)
                        else -> shiftDate(rem)
                    }
                }.filter { it != reminder }
                val copy = createTask(
                    id = if (root) occurrenceId else UUID.randomUUID().toString(),
                    title = source.title,
                    folderId = source.folderId,
                    parentTaskId = if (root) source.parentTaskId else clonedIds.getValue(source.parentTaskId!!),
                    description = source.description,
                    priority = source.priority,
                    dueDate = due,
                    isAllDay = source.isAllDay,
                    reminderAt = reminder,
                    recurrenceRule = source.recurrenceRule,
                    firstStep = source.firstStep,
                    estimatedMinutes = source.estimatedMinutes,
                    placeTriggerOverride = source.placeTriggerOverride,
                    reminderDisabled = source.reminderDisabled,
                    installmentReminderRule = source.installmentReminderRule,
                    extraReminders = shiftedExtra,
                    recurrenceAnchor = if (root) nextSeriesAnchor else source.recurrenceAnchor?.let(::shiftDate) ?: due
                )
                source.tags.forEach { tag -> tagDao.attachTagToTask(TaskTagCrossRef(copy.id, tag.id)) }
                clonedIds[source.id] = copy.id
                copy
            }
        }

    override suspend fun completeWithReceipt(taskId: String): Pair<CompletionReceipt, List<TaskItem>>? =
        database.withTransaction {
            val copies = completeTask(taskId) ?: return@withTransaction null
            val completedAt = requireNotNull(taskDao.getTaskById(taskId)?.completedAt)
            val tags = copies.associate { copy ->
                copy.id to taskDao.getTaskWithTags(copy.id)?.tags.orEmpty().mapTo(hashSetOf()) { it.id }
            }
            CompletionReceipt(taskId, completedAt, copies.firstOrNull()?.id, copies.associate { it.id to it.updatedAt }, tags) to copies
        }

    override suspend fun undoCompletion(receipt: CompletionReceipt): Boolean = database.withTransaction {
        val task = taskDao.getTaskById(receipt.taskId) ?: return@withTransaction false
        if (task.isDeleted || !task.isCompleted || task.completedAt != receipt.completedAt) return@withTransaction false
        receipt.spawnedRootId?.let { root ->
            val ids = taskDao.getDescendantTaskIdsIncludingDeleted(root)
            if (ids.toSet() != receipt.spawnedVersions.keys ||
                ids.any { id ->
                    val current = taskDao.getTaskWithTags(id)
                    current == null || current.task.updatedAt != receipt.spawnedVersions[id] ||
                        current.tags.mapTo(hashSetOf()) { it.id } != receipt.spawnedTags[id]
                }) return@withTransaction false
            taskDao.permanentlyDeleteTasks(ids)
        }
        setTaskCompleted(task.id, false)
        true
    }

    override suspend fun trashTreeIds(taskId: String) = taskDao.getDescendantTaskIdsIncludingDeleted(taskId).toSet()

    override suspend fun deleteConfirmedTree(taskId: String, expectedIds: Set<String>): Boolean = database.withTransaction {
        if (!taskDao.isTrashed(taskId)) return@withTransaction false
        val ids = taskDao.getDescendantTaskIdsIncludingDeleted(taskId)
        if (ids.toSet() != expectedIds) return@withTransaction false
        taskDao.permanentlyDeleteTasks(ids)
        true
    }

    override suspend fun skipTaskOccurrence(expected: TaskItem, today: LocalDate): TaskOccurrenceChange? =
        database.withTransaction {
            val taskId = expected.id
            val task = taskDao.getTaskById(taskId)?.toDomain() ?: return@withTransaction null
            if (task.isCompleted || task.dueDate != expected.dueDate) return@withTransaction null
            val rule = RecurrenceRule.parse(task.recurrenceRule) ?: return@withTransaction null
            val zone = ZoneId.systemDefault()
            val todayStart = ZeroDateFormatter.startOfDayMillis(today, zone)
            val anchor = task.dueDate ?: task.reminderAt ?: todayStart
            val nextDue = rule.nextDueOnSkip(task.dueDate ?: task.reminderAt, today, task.recurrenceAnchor, zone)
            val nextSeriesAnchor = if (rule.scheduleMode == RecurrenceRule.ScheduleMode.AFTER_COMPLETION) {
                nextDue
            } else {
                task.recurrenceAnchor ?: anchor
            }
            val oldDate = Instant.ofEpochMilli(anchor).atZone(zone).toLocalDate()
            val newDate = Instant.ofEpochMilli(nextDue).atZone(zone).toLocalDate()
            val days = ChronoUnit.DAYS.between(oldDate, newDate)
            fun shift(millis: Long?): Long? =
                millis?.let { Instant.ofEpochMilli(it).atZone(zone).plusDays(days).toInstant().toEpochMilli() }

            val before = listOf(task) + getDescendantSubtasksSnapshot(taskId)
            val now = System.currentTimeMillis()
            val after = before.map { current ->
                val due = if (current.id == taskId) nextDue else shift(current.dueDate)
                val inherited = due?.let { InstallmentReminder.resolve(current.installmentReminderRule, it, current.isAllDay, zone) }
                val newReminder = if (current.reminderDisabled) null else inherited ?: shift(current.reminderAt)
                val newExtra = if (current.reminderDisabled) emptyList() else current.extraReminders.mapNotNull { rem ->
                    when {
                        current.dueDate != null && due != null -> TaskReminderTiming.moved(
                            current.dueDate, rem, due, current.isAllDay, current.isAllDay, zone = zone)
                        else -> shift(rem)
                    }
                }.filter { it != newReminder }
                current.copy(
                    dueDate = due,
                    reminderAt = newReminder,
                    extraReminders = newExtra,
                    recurrenceAnchor = if (current.id == taskId) nextSeriesAnchor else current.recurrenceAnchor?.let(::shift),
                    deferCount = if (current.id == taskId) current.deferCount + 1 else current.deferCount,
                    isCompleted = false,
                    completedAt = null,
                    firstStepCompleted = false,
                    updatedAt = now
                )
            }
            after.forEach { taskDao.updateTask(it.toEntity()) }
            TaskOccurrenceChange(before, after)
        }

    override suspend fun undoSkipTaskOccurrence(change: TaskOccurrenceChange): Boolean =
        database.withTransaction {
            if (change.after.any { taskDao.getTaskById(it.id) != it.toEntity() }) return@withTransaction false
            val now = System.currentTimeMillis()
            change.before.forEach { taskDao.updateTask(it.copy(updatedAt = now).toEntity()) }
            true
        }

    override suspend fun reorderTask(
        taskId: String,
        targetFolderId: String?,
        targetParentTaskId: String?,
        beforeTaskId: String?,
        afterTaskId: String?
    ) {
        database.withTransaction {
            val task = requireNotNull(taskDao.getTaskById(taskId)) { "Task not found: $taskId" }
            if (targetFolderId != null) {
                requireNotNull(folderDao.getFolderById(targetFolderId)) {
                    "Target folder does not exist or is deleted: $targetFolderId"
                }
            }
            val siblings = taskDao.getSiblingTasks(targetFolderId, targetParentTaskId)
                .map { it.id to it.sortOrder }
            val update = FractionalIndex.computeMoveBetween(
                orderedSiblings = siblings,
                movingId = taskId,
                beforeId = beforeTaskId,
                afterId = afterTaskId
            )
            applyTaskOrderUpdate(
                taskId = taskId,
                targetFolderId = targetFolderId,
                targetParentTaskId = task.parentTaskId,
                update = update
            )
        }
    }

    override suspend fun placeTaskInList(
        taskId: String,
        parentTaskId: String?,
        beforeTaskId: String?,
        acrossFolders: Boolean
    ): TaskPlacementChange? = database.withTransaction {
        val task = taskDao.getTaskById(taskId) ?: return@withTransaction null
        if (!canAssignParent(taskId, parentTaskId)) return@withTransaction null
        val nesting = parentTaskId != null && parentTaskId != task.parentTaskId
        val folder = if (nesting) requireNotNull(taskDao.getTaskById(parentTaskId!!)).folderId else task.folderId
        val siblings = if (parentTaskId == null && acrossFolders) taskDao.getRootTasksInManualOrder()
        else taskDao.getSiblingTasks(folder, parentTaskId)
        if (beforeTaskId != null && (beforeTaskId == taskId || siblings.none { it.id == beforeTaskId })) {
            return@withTransaction null
        }
        val currentIndex = siblings.indexOfFirst { it.id == taskId }
        if (currentIndex >= 0 && siblings.getOrNull(currentIndex + 1)?.id == beforeTaskId) return@withTransaction null

        val update = FractionalIndex.computeMoveBetween(siblings.map { it.id to it.sortOrder }, taskId, null, beforeTaskId)
        val rebalancedSiblings = if (update is FractionalIndex.OrderUpdate.Rebalanced) {
            siblings.mapNotNull { sibling ->
                val newOrder = update.sortOrders[sibling.id]
                if (sibling.id == taskId || newOrder == null || newOrder == sibling.sortOrder) return@mapNotNull null
                val previous = sibling.placement()
                sibling.id to (previous to previous.copy(sortOrder = newOrder))
            }.toMap()
        } else emptyMap()
        val newOrder = applyTaskOrderUpdate(taskId, folder, parentTaskId, update)
        val descendantFolders = if (nesting) {
            val previous = taskDao.getDescendantFolders(taskId).associate { it.id to it.folderId }
            changeFolders(previous.filterValues { it != folder }.keys, folder)
            previous
        } else null
        TaskPlacementChange(taskId, task.placement(), TaskPlacement(folder, parentTaskId, newOrder), rebalancedSiblings, descendantFolders)
    }

    override suspend fun outdentTask(taskId: String): TaskPlacementChange? = database.withTransaction {
        val task = taskDao.getTaskById(taskId) ?: return@withTransaction null
        val currentParentId = task.parentTaskId ?: return@withTransaction null
        val parent = taskDao.getTaskById(currentParentId) ?: return@withTransaction null
        val acrossFolders = parent.parentTaskId == null && task.folderId != parent.folderId
        val siblings = if (acrossFolders) taskDao.getRootTasksInManualOrder()
        else taskDao.getSiblingTasks(parent.folderId, parent.parentTaskId)
        val index = siblings.indexOfFirst { it.id == parent.id }
        if (index < 0) return@withTransaction null
        placeTaskInList(task.id, parent.parentTaskId, siblings.getOrNull(index + 1)?.id, acrossFolders)
    }

    override suspend fun undoTaskPlacement(change: TaskPlacementChange): Boolean = database.withTransaction {
        undoTaskPlacementInTx(change)
    }

    override suspend fun undoBatchTaskPlacements(changes: List<TaskPlacementChange>): Boolean = database.withTransaction {
        var restoredAny = false
        for (change in changes.asReversed()) {
            if (undoTaskPlacementInTx(change)) {
                restoredAny = true
            }
        }
        restoredAny
    }

    private suspend fun undoTaskPlacementInTx(change: TaskPlacementChange): Boolean {
        val task = taskDao.getTaskById(change.taskId) ?: return false
        if (task.placement() != change.after) return false
        val previous = change.before
        if (previous.folderId != null && folderDao.getFolderById(previous.folderId) == null) return false
        if (!canAssignParent(task.id, previous.parentTaskId)) return false
        for ((siblingId, placements) in change.rebalancedSiblings) {
            if (taskDao.getTaskById(siblingId)?.placement() != placements.second) return false
        }
        change.descendantFoldersBefore?.let { folders ->
            val current = taskDao.getDescendantFolders(task.id)
            if (current.size != folders.size || current.any { it.id !in folders || it.folderId != change.after.folderId }) {
                return false
            }
            val restore = folders.filterValues { it != change.after.folderId }.entries.groupBy({ it.value }, { it.key })
            for (folder in restore.keys) {
                if (folder != null && folderDao.getFolderById(folder) == null) return false
            }
            for ((folder, ids) in restore) changeFolders(ids, folder)
        }
        val now = System.currentTimeMillis()
        taskDao.updateTaskPlacement(task.id, previous.folderId, previous.parentTaskId, previous.sortOrder, now)
        for ((siblingId, placements) in change.rebalancedSiblings) {
            taskDao.updateSortOrder(siblingId, placements.first.sortOrder, now)
        }
        return true
    }

    private fun TaskEntity.placement() = TaskPlacement(folderId, parentTaskId, sortOrder)

    private suspend fun canAssignParent(taskId: String, parentTaskId: String?): Boolean {
        val visited = hashSetOf(taskId)
        var ancestorId = parentTaskId
        while (ancestorId != null) {
            if (!visited.add(ancestorId)) return false
            val ancestor = taskDao.getTaskById(ancestorId) ?: return false
            ancestorId = ancestor.parentTaskId
        }
        return true
    }

    override suspend fun moveTaskToFolder(taskId: String, targetFolderId: String?) {
        database.withTransaction {
            moveTaskToFolderInTx(taskId, targetFolderId)
        }
    }

    override suspend fun moveTaskToFolderWithUndo(taskId: String, targetFolderId: String?): TaskPlacementChange? =
        database.withTransaction {
            val task = taskDao.getTaskById(taskId) ?: return@withTransaction null
            if (task.folderId == targetFolderId) return@withTransaction null
            val before = task.placement()
            val descendantFoldersBefore = taskDao.getDescendantFolders(taskId).associate { it.id to it.folderId }
            moveTaskToFolderInTx(taskId, targetFolderId)
            val after = taskDao.getTaskById(taskId)?.placement() ?: return@withTransaction null
            TaskPlacementChange(
                taskId = taskId,
                before = before,
                after = after,
                descendantFoldersBefore = descendantFoldersBefore
            )
        }

    private suspend fun moveTaskToFolderInTx(taskId: String, targetFolderId: String?) {
        val task = requireNotNull(taskDao.getTaskById(taskId)) { "Task not found: $taskId" }
        if (targetFolderId != null) {
            requireNotNull(folderDao.getFolderById(targetFolderId)) {
                "Target folder does not exist or is deleted: $targetFolderId"
            }
        }
        val newOrder = if (task.parentTaskId == null) {
            nextSortOrder(targetFolderId, parentTaskId = null)
        } else {
            task.sortOrder
        }
        val now = System.currentTimeMillis()
        taskDao.moveTaskToFolder(
            taskId = taskId,
            folderId = targetFolderId,
            sortOrder = newOrder,
            updatedAt = now
        )
        val descendants = taskDao.getDescendantTaskIds(taskId).filter { it != taskId }
        changeFolders(descendants, targetFolderId)
    }

    override suspend fun moveTasksToFolder(taskIds: List<String>, targetFolderId: String?) {
        moveTasksToFolderWithUndo(taskIds, targetFolderId)
    }

    override suspend fun moveTasksToFolderWithUndo(
        taskIds: List<String>,
        targetFolderId: String?
    ): List<TaskPlacementChange> = database.withTransaction {
        val readOnly = taskDao.batchReadOnlyIds()
        val moving = taskIds.distinct().filterNot(readOnly::contains).mapNotNull { taskDao.getTaskById(it) }
            .filterNot { it.isDeleted }
        val covered = HashSet<String>()
        val eligible = moving.filter { task ->
            val branch = taskDao.getDescendantTaskIds(task.id)
            if (branch.any(readOnly::contains)) false else {
                covered.addAll(branch.filterNot { it == task.id })
                true
            }
        }
        val changes = mutableListOf<TaskPlacementChange>()
        eligible.filter { it.id !in covered && it.folderId != targetFolderId }.forEach { task ->
            val before = task.placement()
            val descendantFoldersBefore = taskDao.getDescendantFolders(task.id).associate { it.id to it.folderId }
            if (task.parentTaskId != null) promoteSubtaskToTopLevel(task.id)
            moveTaskToFolderInTx(task.id, targetFolderId)
            val after = taskDao.getTaskById(task.id)?.placement()
            if (after != null) {
                changes.add(
                    TaskPlacementChange(
                        taskId = task.id,
                        before = before,
                        after = after,
                        descendantFoldersBefore = descendantFoldersBefore
                    )
                )
            }
        }
        changes
    }

    override suspend fun moveTaskUnderParent(taskId: String, parentTaskId: String): Boolean =
        database.withTransaction {
            val task = taskDao.getTaskById(taskId) ?: return@withTransaction false
            if (task.parentTaskId == parentTaskId) return@withTransaction true
            placeTaskInList(taskId, parentTaskId) != null
        }

    override suspend fun rescheduleTasksToDate(taskIds: List<String>, targetDate: LocalDate) {
        rescheduleTasksToDateWithUndo(taskIds, targetDate)
    }

    override suspend fun rescheduleTasksToDateWithUndo(
        taskIds: List<String>,
        targetDate: LocalDate
    ): BatchUndoChange.RescheduledTasks? {
        if (taskIds.isEmpty()) return null
        val zoneId = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        return database.withTransaction {
            val readOnly = taskDao.batchReadOnlyIds()
            val snapshots = mutableListOf<TaskDeadlineSnapshot>()
            val afterDueMillis = linkedMapOf<String, Long?>()
            for (taskId in taskIds.distinct()) {
                if (taskId in readOnly) continue
                val entity = taskDao.getTaskById(taskId) ?: continue
                if (entity.isDeleted) continue
                val newDueMillis = if (entity.isAllDay || entity.dueDate == null) {
                    ZeroDateFormatter.startOfDayMillis(targetDate, zoneId)
                } else {
                    val existingTime = Instant.ofEpochMilli(entity.dueDate).atZone(zoneId).toLocalTime()
                    LocalDateTime.of(targetDate, existingTime).atZone(zoneId).toInstant().toEpochMilli()
                }
                val inherited = InstallmentReminder.resolve(entity.installmentReminderRule, newDueMillis, entity.isAllDay, zoneId)
                val newReminder = if (entity.reminderDisabled) null else if (inherited != null) inherited else if (entity.reminderAt != null && entity.dueDate != null) {
                    TaskReminderTiming.moved(entity.dueDate, entity.reminderAt, newDueMillis,
                        entity.isAllDay, entity.isAllDay, zone = zoneId)
                } else {
                    entity.reminderAt
                }
                val oldExtra = decodeExtraReminders(entity.extraReminders)
                val newExtra = if (entity.reminderDisabled) emptyList() else {
                    if (entity.dueDate != null) {
                        oldExtra.map { rem ->
                            TaskReminderTiming.moved(entity.dueDate, rem, newDueMillis, entity.isAllDay, entity.isAllDay, zone = zoneId)
                        }
                    } else oldExtra
                }.filter { it != newReminder }
                val newEncodedExtra = encodeExtraReminders(newExtra)
                if (entity.dueDate == newDueMillis &&
                    entity.reminderAt == newReminder &&
                    entity.extraReminders == newEncodedExtra
                ) {
                    continue
                }
                snapshots.add(
                    TaskDeadlineSnapshot(
                        taskId = entity.id,
                        dueDate = entity.dueDate,
                        reminderAt = entity.reminderAt,
                        extraReminders = oldExtra,
                        deferCount = entity.deferCount
                    )
                )
                afterDueMillis[entity.id] = newDueMillis
                taskDao.updateTask(
                    entity.copy(
                        dueDate = newDueMillis,
                        reminderAt = newReminder,
                        extraReminders = newEncodedExtra,
                        deferCount = if (entity.dueDate != null && newDueMillis > entity.dueDate) {
                            entity.deferCount + 1
                        } else {
                            entity.deferCount
                        },
                        updatedAt = now
                    )
                )
            }
            if (snapshots.isEmpty()) null else BatchUndoChange.RescheduledTasks(snapshots, afterDueMillis)
        }
    }

    override suspend fun undoBatchReschedule(change: BatchUndoChange.RescheduledTasks): List<String> =
        database.withTransaction {
            val now = System.currentTimeMillis()
            val restoredIds = mutableListOf<String>()
            for (snap in change.before) {
                val current = taskDao.getTaskById(snap.taskId) ?: continue
                if (current.isDeleted || current.dueDate != change.afterDueMillis[snap.taskId]) continue
                taskDao.updateTask(
                    current.copy(
                        dueDate = snap.dueDate,
                        reminderAt = snap.reminderAt,
                        extraReminders = encodeExtraReminders(snap.extraReminders),
                        deferCount = snap.deferCount,
                        updatedAt = now
                    )
                )
                restoredIds.add(snap.taskId)
            }
            restoredIds
        }

    override suspend fun planOverdueTasksForToday(
        taskIds: List<String>, schedule: com.zero.todo.core.common.TaskSchedule
    ) {
        val today = schedule.today.toString()
        database.withTransaction {
            for (id in taskIds.distinct()) {
                val task = taskDao.getTaskById(id) ?: continue
                val due = task.dueDate ?: continue
                if (!task.isDeleted && !task.isCompleted &&
                    (task.plannedDate == null || task.plannedDate < today) &&
                    schedule.isOverdue(due, task.isAllDay)
                ) {
                    taskDao.updateTask(task.copy(
                        plannedDate = today,
                        plannedStartMinute = null,
                        updatedAt = schedule.nowMillis
                    ))
                }
            }
        }
    }

    override suspend fun promoteSubtaskToTopLevel(subtaskId: String): TaskItem? {
        return database.withTransaction {
            val subtask = taskDao.getTaskById(subtaskId) ?: return@withTransaction null
            if (subtask.parentTaskId == null) return@withTransaction subtask.toDomain()

            val targetFolder = subtask.folderId
            val newOrder = nextSortOrder(targetFolder, parentTaskId = null)
            val now = System.currentTimeMillis()
            taskDao.promoteSubtaskToTopLevel(
                taskId = subtaskId,
                targetFolderId = targetFolder,
                sortOrder = newOrder,
                updatedAt = now
            )
            taskDao.getTaskById(subtaskId)?.toDomain()
        }
    }

    override suspend fun softDeleteTask(taskId: String): List<String> =
        database.withTransaction {
            val ids = taskDao.getDescendantTaskIds(taskId)
            if (ids.isNotEmpty()) taskDao.softDeleteTasks(ids, System.currentTimeMillis())
            ids
        }

    override suspend fun restoreTask(taskId: String) {
        database.withTransaction {
            val ids = taskDao.getDescendantTaskIdsIncludingDeleted(taskId)
            if (ids.isEmpty()) return@withTransaction
            taskDao.restoreTasks(ids, System.currentTimeMillis())
        }
    }

    override suspend fun permanentlyDeleteTask(taskId: String) {
        database.withTransaction {
            val ids = taskDao.getDescendantTaskIdsIncludingDeleted(taskId)
            if (ids.isEmpty()) return@withTransaction
            taskDao.permanentlyDeleteTasks(ids)
        }
    }

    override suspend fun emptyTrash() {
        taskDao.emptyTrash()
    }

    private suspend fun changeFolders(ids: Collection<String>, folder: String?) {
        val now = System.currentTimeMillis()
        for (batch in ids.chunked(900)) taskDao.updateFolderForTasks(batch, folder, now)
    }

    private suspend fun nextSortOrder(folderId: String?, parentTaskId: String?): Double =
        taskDao.getMaxSortOrder(folderId, parentTaskId)?.let(FractionalIndex::after) ?: FractionalIndex.first()

    private suspend fun applyTaskOrderUpdate(
        taskId: String,
        targetFolderId: String?,
        targetParentTaskId: String?,
        update: FractionalIndex.OrderUpdate
    ): Double {
        val now = System.currentTimeMillis()
        return when (update) {
            is FractionalIndex.OrderUpdate.Single -> {
                taskDao.updateTaskPlacement(
                    taskId = taskId,
                    folderId = targetFolderId,
                    parentTaskId = targetParentTaskId,
                    sortOrder = update.sortOrder,
                    updatedAt = now
                )
                update.sortOrder
            }
            is FractionalIndex.OrderUpdate.Rebalanced -> {
                for ((id, newSortOrder) in update.sortOrders) {
                    if (id == taskId) {
                        taskDao.updateTaskPlacement(
                            taskId = id,
                            folderId = targetFolderId,
                            parentTaskId = targetParentTaskId,
                            sortOrder = newSortOrder,
                            updatedAt = now
                        )
                    } else {
                        taskDao.updateSortOrder(
                            taskId = id,
                            sortOrder = newSortOrder,
                            updatedAt = now
                        )
                    }
                }
                update.sortOrders.getValue(taskId)
            }
        }
    }

    override fun observeTaskFiles(taskId: String): Flow<List<TaskFileItem>> =
        database.taskFileDao().observeFilesForTask(taskId).map { list -> list.map { it.toDomain() } }

    override suspend fun addTaskFile(taskId: String, fileName: String, mimeType: String, data: ByteArray): TaskFileItem? {
        require(data.isNotEmpty() && data.size <= TaskFileEntity.MAX_FILE_BYTES)
        val dao = database.taskFileDao()
        val entity = TaskFileEntity(
            id = UUID.randomUUID().toString(),
            taskId = taskId,
            fileName = fileName.ifBlank { "attachment" },
            mimeType = mimeType.ifBlank { "application/octet-stream" },
            sizeBytes = data.size,
            data = data,
            createdAt = System.currentTimeMillis()
        )
        return database.withTransaction {
            if (dao.countForTask(taskId) >= TaskFileEntity.MAX_FILES_PER_TASK) return@withTransaction null
            dao.upsertFile(entity)
            entity.toDomain()
        }
    }

    override suspend fun deleteTaskFile(fileId: String) {
        database.taskFileDao().deleteFile(fileId)
    }

    override fun observeTaskTemplates(): Flow<List<TaskTemplate>> =
        database.taskTemplateDao().observeActiveTemplates().map { list -> list.map { it.toDomain() } }

    override suspend fun saveTaskTemplate(template: TaskTemplate) {
        val now = System.currentTimeMillis()
        database.taskTemplateDao().upsertTemplate(
            TaskTemplateEntity(
                id = template.id.ifBlank { UUID.randomUUID().toString() },
                name = template.name,
                description = template.description,
                itemsJson = template.itemsJson,
                createdAt = if (template.createdAt > 0L) template.createdAt else now,
                updatedAt = now,
                isDeleted = template.isDeleted
            )
        )
    }

    override suspend fun deleteTaskTemplate(templateId: String) {
        database.taskTemplateDao().softDeleteTemplate(templateId, System.currentTimeMillis())
    }

    override fun observeSyncedPreferences(): Flow<List<SyncedPreferenceEntity>> =
        database.syncedPreferenceDao().observeAll()

    override suspend fun upsertSyncedPreference(id: String, valueJson: String, updatedAt: Long) {
        database.syncedPreferenceDao().upsert(SyncedPreferenceEntity(id = id, payload = valueJson, updatedAt = updatedAt))
    }

    override fun observeTaskComments(taskId: String): Flow<List<TaskComment>> =
        database.taskCommentDao().observeCommentsForTask(taskId).map { list -> list.map { it.toDomain() } }

    override fun observeAllActiveComments(): Flow<List<TaskComment>> =
        database.taskCommentDao().observeAllActiveComments().map { list -> list.map { it.toDomain() } }

    override fun observeRecentComments(sinceMillis: Long): Flow<List<TaskComment>> =
        database.taskCommentDao().observeRecentComments(sinceMillis).map { list -> list.map { it.toDomain() } }

    override suspend fun addTaskComment(taskId: String, authorName: String, body: String, kind: TaskCommentKind) {
        val clean = body.trim()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        database.taskCommentDao().upsertComment(
            TaskCommentEntity(
                id = UUID.randomUUID().toString(),
                taskId = taskId,
                authorName = authorName.ifBlank { "ZERO" },
                body = clean,
                kind = kind.storageValue,
                createdAt = now,
                updatedAt = now,
                isDeleted = false
            )
        )
    }

    override suspend fun deleteTaskComment(commentId: String) {
        database.taskCommentDao().softDeleteComment(commentId, System.currentTimeMillis())
    }
}
