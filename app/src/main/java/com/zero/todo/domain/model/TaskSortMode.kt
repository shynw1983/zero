package com.zero.todo.domain.model

import androidx.annotation.StringRes
import com.zero.todo.R

enum class TaskSortMode(@StringRes val labelRes: Int) {
    MANUAL(R.string.sort_manual),
    DUE_DATE(R.string.sort_due_date),
    PRIORITY(R.string.sort_priority),
    CREATED_DESC(R.string.sort_created),
    PROJECT_START_MONTH(R.string.sort_project_month);

    companion object {
        fun fromStorage(raw: String?): TaskSortMode =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

internal fun applyTaskSort(tasks: List<TaskItem>, sortMode: TaskSortMode): List<TaskItem> {
    return when (sortMode) {
        TaskSortMode.MANUAL -> tasks
        TaskSortMode.DUE_DATE -> tasks.sortedWith(
            compareBy<TaskItem>(
                { it.isCompleted },
                { it.dueDate == null },
                { it.dueDate ?: Long.MAX_VALUE },
                { it.priority.value },
                { it.sortOrder }
            )
        )
        TaskSortMode.PRIORITY -> tasks.sortedWith(
            compareBy<TaskItem>(
                { it.isCompleted },
                { it.priority.value },
                { it.dueDate == null },
                { it.dueDate ?: Long.MAX_VALUE },
                { it.sortOrder }
            )
        )
        TaskSortMode.CREATED_DESC -> tasks.sortedWith(
            compareBy<TaskItem>({ it.isCompleted })
                .thenByDescending { it.createdAt }
        )
        TaskSortMode.PROJECT_START_MONTH -> tasks.sortedWith(
            compareByDescending<TaskItem> { it.rootProjectStartMonth }
        )
    }
}
