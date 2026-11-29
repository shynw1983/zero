package com.zero.todo.widget

import androidx.room.withTransaction
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.local.entity.FolderEntity
import com.zero.todo.data.local.entity.TagEntity
import com.zero.todo.data.local.entity.TaskWithTags

internal const val GUEST_WORKSPACE = "guest"

internal data class WidgetWorkspace(
    val id: String,
    val tasks: List<TaskWithTags>,
    val folders: List<FolderEntity>,
    val tags: List<TagEntity>
)

// A sign-in swaps both the account and its rows in a single Room transaction.
internal suspend fun ZeroDatabase.widgetWorkspace() = withTransaction {
    val account = cloudState().registeredAccount() ?: return@withTransaction WidgetWorkspace(GUEST_WORKSPACE, emptyList(), emptyList(), emptyList())
    WidgetWorkspace(account,
        taskDao().getActiveTasksWithTagsSnapshot(), folderDao().getActiveFolders(), tagDao().getActiveTagsSnapshot())
}

internal suspend fun <T> ZeroDatabase.inWidgetWorkspace(expected: String, action: suspend () -> T): T? =
    withTransaction {
        if (cloudState().registeredAccount() == expected) action() else null
    }
