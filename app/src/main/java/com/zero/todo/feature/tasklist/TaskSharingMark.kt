package com.zero.todo.feature.tasklist

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroTheme

internal val LocalSharedTaskIds = compositionLocalOf<Set<String>> { emptySet() }
internal val LocalReadOnlyTaskIds = compositionLocalOf<Set<String>> { emptySet() }

@Composable
internal fun TaskSharingMark(taskId: String) {
    if (taskId in LocalSharedTaskIds.current) {
        Icon(
            Icons.Outlined.People,
            contentDescription = stringResource(R.string.task_shared),
            tint = ZeroTheme.colors.textSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}
