package com.zero.todo.domain.model

data class TaskPlacement(val folderId: String?, val parentTaskId: String?, val sortOrder: Double)

data class TaskPlacementChange(
    val taskId: String,
    val before: TaskPlacement,
    val after: TaskPlacement,
    val rebalancedSiblings: Map<String, Pair<TaskPlacement, TaskPlacement>> = emptyMap(),
    val descendantFoldersBefore: Map<String, String?>? = null
)

data class FolderPlacement(val parentId: String?, val sortOrder: Double)

data class FolderPlacementChange(
    val folderId: String,
    val folderName: String,
    val before: Map<String, FolderPlacement>,
    val after: Map<String, FolderPlacement>
)

data class TagPlacement(val parentId: String?, val sortOrder: Int?)

data class TagPlacementChange(
    val tagId: String,
    val tagName: String,
    val parentChanged: Boolean,
    val before: Map<String, TagPlacement>,
    val after: Map<String, TagPlacement>
)

data class TaskDeadlineSnapshot(
    val taskId: String,
    val dueDate: Long?,
    val reminderAt: Long?,
    val extraReminders: List<Long>,
    val deferCount: Int
)

sealed interface BatchUndoChange {
    data class MovedTasks(val changes: List<TaskPlacementChange>) : BatchUndoChange
    data class RescheduledTasks(
        val before: List<TaskDeadlineSnapshot>,
        val afterDueMillis: Map<String, Long?>
    ) : BatchUndoChange
    data class TaggedTasks(val tagId: String, val addedTaskIds: List<String>) : BatchUndoChange
}
