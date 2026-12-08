package com.zero.todo.data.repository

import com.zero.todo.core.common.InstallmentRule
import com.zero.todo.data.local.entity.SyncedPreferenceEntity
import com.zero.todo.domain.model.BatchUndoChange
import com.zero.todo.domain.model.PlaceTriggerMode
import com.zero.todo.domain.model.TaskComment
import com.zero.todo.domain.model.TaskCommentKind
import com.zero.todo.domain.model.TaskFileItem
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPlacementChange
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskTemplate
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth

data class TaskOccurrenceChange(val before: List<TaskItem>, val after: List<TaskItem>)

data class CompletionReceipt(
    val taskId: String,
    val completedAt: Long,
    val spawnedRootId: String?,
    val spawnedVersions: Map<String, Long>,
    val spawnedTags: Map<String, Set<String>>
)

interface TaskRepository {
    fun observeInboxTasks(): Flow<List<TaskItem>>
    fun observeTasksByFolder(folderId: String, includeSubfolders: Boolean = false): Flow<List<TaskItem>>
    fun observeSubtasks(parentTaskId: String): Flow<List<TaskItem>>
    fun observeDescendantSubtasks(rootTaskId: String): Flow<List<TaskItem>>
    fun observeTasksDueBetween(startMillis: Long, endMillis: Long): Flow<List<TaskItem>>
    fun observeTodayAndOverdueTasks(todayStartMillis: Long, tomorrowStartMillis: Long): Flow<List<TaskItem>>
    fun observeAllActiveTopLevelTasks(): Flow<List<TaskItem>>
    fun observeAllActiveTasks(): Flow<List<TaskItem>>
    fun observeDeletedTasks(): Flow<List<TaskItem>>
    fun observeTaskWithTags(taskId: String): Flow<TaskItem?>
    fun observeAttachment(taskId: String): Flow<ByteArray?>

    suspend fun createSharedTask(title: String, originalText: String, jpeg: ByteArray?): TaskItem
    suspend fun saveAttachment(taskId: String, jpeg: ByteArray)
    suspend fun deleteAttachment(taskId: String)
    suspend fun duplicateTaskSubtree(taskId: String, copySuffix: String): TaskItem?

    suspend fun reuseChecklist(sourceId: String, title: String, checklist: String): TaskItem?

    suspend fun nextInstallment(source: TaskItem, rule: InstallmentRule, allDayMinutes: Int = 540): TaskItem?

    suspend fun getTaskById(taskId: String): TaskItem?
    suspend fun getDescendantSubtasksSnapshot(rootTaskId: String): List<TaskItem>
    suspend fun getUpcomingReminderTasks(nowMillis: Long): List<TaskItem>

    suspend fun createTask(
        title: String,
        folderId: String? = null,
        parentTaskId: String? = null,
        description: String = "",
        priority: TaskPriority = TaskPriority.NONE,
        dueDate: Long? = null,
        isAllDay: Boolean = true,
        reminderAt: Long? = null,
        recurrenceRule: String? = null,
        firstStep: String? = null,
        estimatedMinutes: Int? = null,
        placeTriggerOverride: PlaceTriggerMode? = null,
        reminderDisabled: Boolean = false,
        recurrenceAnchor: Long? = dueDate,
        plannedDate: LocalDate? = null,
        id: String = java.util.UUID.randomUUID().toString(),
        installmentReminderRule: String? = null,
        extraReminders: List<Long> = emptyList()
    ): TaskItem

    suspend fun updateTask(taskId: String, edit: (TaskItem) -> TaskItem): TaskItem?
    suspend fun setProjectStartMonth(taskId: String, month: YearMonth?)
    suspend fun setTaskCompleted(taskId: String, isCompleted: Boolean)
    suspend fun completeTask(taskId: String, today: LocalDate = LocalDate.now()): List<TaskItem>?
    suspend fun completeWithReceipt(taskId: String): Pair<CompletionReceipt, List<TaskItem>>?
    suspend fun undoCompletion(receipt: CompletionReceipt): Boolean
    suspend fun trashTreeIds(taskId: String): Set<String>
    suspend fun deleteConfirmedTree(taskId: String, expectedIds: Set<String>): Boolean
    suspend fun skipTaskOccurrence(expected: TaskItem, today: LocalDate): TaskOccurrenceChange?
    suspend fun undoSkipTaskOccurrence(change: TaskOccurrenceChange): Boolean

    suspend fun reorderTask(
        taskId: String,
        targetFolderId: String?,
        targetParentTaskId: String? = null,
        beforeTaskId: String? = null,
        afterTaskId: String? = null
    )

    suspend fun placeTaskInList(
        taskId: String,
        parentTaskId: String?,
        beforeTaskId: String? = null,
        acrossFolders: Boolean = false
    ): TaskPlacementChange?
    suspend fun outdentTask(taskId: String): TaskPlacementChange?
    suspend fun undoTaskPlacement(change: TaskPlacementChange): Boolean
    suspend fun undoBatchTaskPlacements(changes: List<TaskPlacementChange>): Boolean

    suspend fun moveTaskToFolder(taskId: String, targetFolderId: String?)
    suspend fun moveTaskToFolderWithUndo(taskId: String, targetFolderId: String?): TaskPlacementChange?
    suspend fun moveTasksToFolder(taskIds: List<String>, targetFolderId: String?)
    suspend fun moveTasksToFolderWithUndo(taskIds: List<String>, targetFolderId: String?): List<TaskPlacementChange>
    suspend fun moveTaskUnderParent(taskId: String, parentTaskId: String): Boolean

    /**
     * Reschedules a list of tasks to [targetDate], preserving specific clock times on timed tasks.
     */
    suspend fun rescheduleTasksToDate(taskIds: List<String>, targetDate: LocalDate)
    suspend fun rescheduleTasksToDateWithUndo(taskIds: List<String>, targetDate: LocalDate): BatchUndoChange.RescheduledTasks?
    suspend fun undoBatchReschedule(change: BatchUndoChange.RescheduledTasks): List<String>
    suspend fun planOverdueTasksForToday(taskIds: List<String>, schedule: com.zero.todo.core.common.TaskSchedule)

    /**
     * Promotes a nested subtask (at any depth) to an independent top-level task,
     * preserving the root ancestor task's folder placement.
     */
    suspend fun promoteSubtaskToTopLevel(subtaskId: String): TaskItem?
    suspend fun softDeleteTask(taskId: String): List<String>
    suspend fun restoreTask(taskId: String)
    suspend fun permanentlyDeleteTask(taskId: String)
    suspend fun emptyTrash()

    fun observeTaskFiles(taskId: String): Flow<List<TaskFileItem>>
    suspend fun addTaskFile(taskId: String, fileName: String, mimeType: String, data: ByteArray): TaskFileItem?
    suspend fun deleteTaskFile(fileId: String)

    fun observeTaskTemplates(): Flow<List<TaskTemplate>>
    suspend fun saveTaskTemplate(template: TaskTemplate)
    suspend fun deleteTaskTemplate(templateId: String)

    fun observeSyncedPreferences(): Flow<List<SyncedPreferenceEntity>>
    suspend fun upsertSyncedPreference(id: String, valueJson: String, updatedAt: Long = System.currentTimeMillis())

    fun observeTaskComments(taskId: String): Flow<List<TaskComment>>
    fun observeAllActiveComments(): Flow<List<TaskComment>>
    fun observeRecentComments(sinceMillis: Long): Flow<List<TaskComment>>
    suspend fun addTaskComment(taskId: String, authorName: String, body: String, kind: TaskCommentKind = TaskCommentKind.COMMENT)
    suspend fun deleteTaskComment(commentId: String)
}
