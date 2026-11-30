package com.zero.todo.widget

import androidx.room.invalidationTrackerFlow
import androidx.room.withTransaction
import kotlinx.coroutines.flow.flow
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
    readWidgetRows(cloudState().registeredAccount())
}

private suspend fun ZeroDatabase.readWidgetRows(account: String?): WidgetWorkspace {
    if (account == null) return WidgetWorkspace(GUEST_WORKSPACE, emptyList(), emptyList(), emptyList())
    return WidgetWorkspace(account,
        taskDao().getActiveTasksWithTagsSnapshot(), folderDao().getActiveFolders(), tagDao().getActiveTagsSnapshot())
}

// Room emits once at subscription, then only after committed transactions.
internal fun ZeroDatabase.widgetWorkspaces() = flow {
    var previous: WidgetWorkspace? = null
    invalidationTrackerFlow("tasks", "task_tag_cross_ref", "folders", "tags", "cloud_state").collect { tables ->
        val next = withTransaction {
            val account = cloudState().registeredAccount()
            if (previous?.id == (account ?: GUEST_WORKSPACE) && tables.all { it == "cloud_state" }) null
            else readWidgetRows(account)
        }
        if (next != null && next != previous) {
            previous = next
            emit(next)
        }
    }
}

internal suspend fun <T> ZeroDatabase.inWidgetWorkspace(expected: String, action: suspend () -> T): T? =
    withTransaction {
        if (cloudState().registeredAccount() == expected) action() else null
    }
