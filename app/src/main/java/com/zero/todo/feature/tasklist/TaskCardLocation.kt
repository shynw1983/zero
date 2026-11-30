package com.zero.todo.feature.tasklist

import com.zero.todo.domain.model.FolderBadgeDisplay
import com.zero.todo.domain.model.TaskItem

data class TaskCardLocation(val project: String?, val folder: FolderBadgeDisplay?)

/** Resolve ancestry from the workspace, and name collisions from this list's displayed tasks. */
internal fun taskCardLocations(
    allTasks: List<TaskItem>,
    visibleTasks: List<TaskItem>,
    folderBadges: Map<String, FolderBadgeDisplay>,
    folderNames: Map<String, String>,
    currentFolderId: String? = null,
    folderPaths: Map<String, String> = emptyMap()
): Map<String, TaskCardLocation> {
    val children = allTasks.filterNot { it.isDeleted }.groupBy { it.parentTaskId }
    val projectByTask = mutableMapOf<String, TaskItem>()
    val pending = ArrayDeque<TaskItem>()
    for (root in children[null].orEmpty()) {
        if (root.title.isBlank() || (root.id !in children && root.rootProjectStartMonth == null)) continue
        pending.add(root)
        while (pending.isNotEmpty()) {
            val task = pending.removeLast()
            projectByTask[task.id] = root
            pending.addAll(children[task.id].orEmpty())
        }
    }
    val ambiguousNames = visibleTasks.mapNotNull { projectByTask[it.id] }.distinctBy { it.id }
        .groupBy { it.title.trim().lowercase() }
        .filterValues { roots -> roots.map { it.folderId }.distinct().size > 1 }.keys

    return buildMap {
        for (task in visibleTasks) {
            val project = projectByTask[task.id]?.takeUnless { it.id == task.id }
            val folderId = when {
                project == null -> task.folderId
                project.title.trim().lowercase() in ambiguousNames -> project.folderId
                else -> null
            }
            val folder = folderId?.takeUnless { it == currentFolderId }?.let { id ->
                val badge = folderBadges[id] ?: folderNames[id]?.let { FolderBadgeDisplay(null, it) }
                if (project != null && id in folderPaths) FolderBadgeDisplay(null, folderPaths.getValue(id), badge?.colorHex)
                else badge
            }
            if (project != null || folder != null) put(task.id, TaskCardLocation(project?.title, folder))
        }
    }
}
