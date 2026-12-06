package com.zero.todo.feature.tasklist

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.common.TaskTemplateBuilder
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.domain.model.FolderNode
import com.zero.todo.domain.model.TaskTemplate
import com.zero.todo.feature.folder.FolderPickerDialog
import java.time.LocalDate

@Composable
internal fun SaveTaskTemplateDialog(
    defaultName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(defaultName) { mutableStateOf(defaultName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.template_save_action)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.template_name_label)) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = { onConfirm(name.trim()) }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
internal fun TaskTemplatesDialog(
    templates: List<TaskTemplate>,
    folderTree: List<FolderNode>,
    folderPaths: Map<String, String>,
    defaultFolderId: String?,
    today: LocalDate,
    onInstantiate: (template: TaskTemplate, startDate: LocalDate, folderId: String?) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ZeroTheme.colors
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var selectedTemplate by remember { mutableStateOf<TaskTemplate?>(null) }
    var startDate by remember { mutableStateOf(today) }
    var targetFolderId by remember(defaultFolderId) { mutableStateOf(defaultFolderId) }
    var showFolderPicker by remember { mutableStateOf(false) }

    val activeTemplate = selectedTemplate
    if (activeTemplate == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.templates_title)) },
            text = {
                if (templates.isEmpty()) {
                    Text(
                        text = stringResource(R.string.template_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(templates, key = TaskTemplate::id) { template ->
                            val nodeCount = remember(template.itemsJson) {
                                TaskTemplateBuilder.parseSpecs(template.itemsJson).size
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(ZeroSmallShape)
                                    .background(colors.surface)
                                    .hairlineBorder(shape = ZeroSmallShape)
                                    .clickable {
                                        startDate = today
                                        targetFolderId = defaultFolderId
                                        selectedTemplate = template
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = template.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = buildString {
                                        append(nodeCount)
                                        if (template.description.isNotBlank()) {
                                            append(" · ")
                                            append(template.description)
                                        }
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteTemplate(template.id) },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = colors.priorityUrgent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    } else {
        AlertDialog(
            onDismissRequest = { selectedTemplate = null },
            title = { Text(activeTemplate.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.template_apply_title),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d -> startDate = LocalDate.of(y, m + 1, d) },
                                startDate.year,
                                startDate.monthValue - 1,
                                startDate.dayOfMonth
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, null, modifier = Modifier.size(18.dp))
                        Text(
                            text = " ${stringResource(R.string.template_start_date)}: ${ZeroDateFormatter.formatMonthDayWeekday(startDate, locale)}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { showFolderPicker = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Rounded.Folder, null, modifier = Modifier.size(18.dp))
                        val folderLabel = targetFolderId?.let { folderPaths[it] } ?: stringResource(R.string.nav_inbox)
                        Text(
                            text = " $folderLabel",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onInstantiate(activeTemplate, startDate, targetFolderId)
                        selectedTemplate = null
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.template_apply_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedTemplate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
        if (showFolderPicker) {
            FolderPickerDialog(
                folderTree = folderTree,
                currentFolderId = targetFolderId,
                onSelectFolder = {
                    targetFolderId = it
                    showFolderPicker = false
                },
                onDismiss = { showFolderPicker = false }
            )
        }
    }
}
