package com.zero.todo.feature.tasklist

import android.app.DatePickerDialog
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.common.TaskSchedule
import com.zero.todo.domain.model.FolderNode
import com.zero.todo.domain.model.TagItem
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.feature.folder.FolderPickerDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

private enum class FilterStatus(@StringRes val label: Int) {
    ALL(R.string.vault_filter_any_status),
    OPEN(R.string.vault_filter_open),
    COMPLETE(R.string.section_completed_tasks)
}

private enum class FilterDate(@StringRes val label: Int) {
    ALL(R.string.vault_filter_any_date),
    TODAY(R.string.nav_today),
    WEEK(R.string.nav_next_7_days),
    OVERDUE(R.string.vault_filter_overdue),
    NO_DATE(R.string.vault_filter_no_date)
}

private data class VaultFilter(
    val status: FilterStatus = FilterStatus.OPEN,
    val date: FilterDate = FilterDate.ALL,
    val tagIds: Set<String> = emptySet(),
    val currentListOnly: Boolean = true
) {
    fun encode(): String = JSONObject()
        .put("status", status.name)
        .put("date", date.name)
        .put("tags", JSONArray(tagIds.toList()))
        .put("current", currentListOnly)
        .toString()

    companion object {
        fun decode(saved: String?): VaultFilter? = saved?.let { value ->
            runCatching {
                val json = JSONObject(value)
                val tags = json.getJSONArray("tags")
                VaultFilter(
                    status = FilterStatus.valueOf(json.getString("status")),
                    date = FilterDate.valueOf(json.getString("date")),
                    tagIds = (0 until tags.length()).mapTo(linkedSetOf()) { tags.getString(it) },
                    currentListOnly = json.optBoolean("current", true)
                )
            }.getOrNull()
        }
    }
}

@Composable
fun VaultBatchDialog(
    scheduleNowMillis: Long,
    listTasks: List<TaskItem>,
    allTasks: List<TaskItem>,
    tags: List<TagItem>,
    tagPaths: Map<String, String>,
    folderTree: List<FolderNode>,
    folderPaths: Map<String, String>,
    savedFilter: String?,
    openSavedFilter: Boolean = false,
    onSaveFilter: (String) -> Unit,
    onMove: suspend (List<String>, String?) -> Unit,
    onAddTag: suspend (List<String>, String) -> Unit,
    onReschedule: suspend (List<String>, LocalDate) -> Unit,
    onOpenTask: (TaskItem) -> Unit,
    onDismiss: () -> Unit
) {
    var filter by remember { mutableStateOf(
        VaultFilter.decode(savedFilter).takeIf { openSavedFilter } ?: VaultFilter()
    ) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showTags by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    var chooseMoveTarget by remember { mutableStateOf(false) }
    var chooseTagToAdd by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val schedule = remember(scheduleNowMillis) { TaskSchedule(scheduleNowMillis) }
    val today = schedule.today
    val scope = rememberCoroutineScope()
    var processing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Int?>(null) }
    val existingTagIds = tags.mapTo(hashSetOf()) { it.id }
    val visible = remember(listTasks, allTasks, filter, schedule, tags) {
        val source = if (filter.currentListOnly) listTasks else allTasks
        val requiredTags = filter.tagIds.intersect(existingTagIds)
        source.filter { task ->
            val statusMatches = when (filter.status) {
                FilterStatus.ALL -> true
                FilterStatus.OPEN -> !task.isCompleted
                FilterStatus.COMPLETE -> task.isCompleted
            }
            val due = task.dueDate
            val plan = task.plannedDate
            val dateMatches = when (filter.date) {
                FilterDate.ALL -> true
                FilterDate.TODAY -> schedule.belongsToToday(task)
                FilterDate.WEEK -> schedule.isDatedBetween(task, today, today.plusDays(7))
                FilterDate.OVERDUE -> schedule.isOverdue(task)
                FilterDate.NO_DATE -> due == null && plan == null
            }
            statusMatches && dateMatches && requiredTags.all { tagId -> task.tags.any { it.id == tagId } }
        }.distinctBy(TaskItem::id)
    }
    val selectedIds = visible.mapNotNull { it.id.takeIf(selected::contains) }
    val visibleIds = remember(visible) { visible.mapTo(HashSet(), TaskItem::id) }
    LaunchedEffect(visibleIds) {
        selected = selected.intersect(visibleIds)
    }

    fun setFilter(updated: VaultFilter) {
        if (!processing) filter = updated
    }

    fun perform(@StringRes success: Int, action: suspend () -> Unit) {
        if (processing) return
        processing = true
        feedback = null
        scope.launch {
            try {
                action()
                feedback = success
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                feedback = R.string.vault_batch_error
            } finally {
                processing = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!processing) onDismiss() },
        title = { Text(stringResource(R.string.vault_batch_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = filter.currentListOnly,
                        onClick = { setFilter(filter.copy(currentListOnly = true)) },
                        label = { Text(stringResource(R.string.vault_filter_current)) }
                    )
                    FilterChip(
                        selected = !filter.currentListOnly,
                        onClick = { setFilter(filter.copy(currentListOnly = false)) },
                        label = { Text(stringResource(R.string.nav_all_tasks)) }
                    )
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterStatus.entries.forEach { status ->
                        FilterChip(
                            selected = status == filter.status,
                            onClick = { setFilter(filter.copy(status = status)) },
                            label = { Text(stringResource(status.label)) }
                        )
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterDate.entries.forEach { date ->
                        FilterChip(
                            selected = date == filter.date,
                            onClick = { setFilter(filter.copy(date = date)) },
                            label = { Text(stringResource(date.label)) }
                        )
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.Box {
                        TextButton(onClick = { showTags = true }, enabled = tags.isNotEmpty()) {
                            Text(stringResource(R.string.vault_filter_tags, filter.tagIds.intersect(existingTagIds).size))
                        }
                        DropdownMenu(expanded = showTags, onDismissRequest = { showTags = false }) {
                            tags.forEach { tag ->
                                DropdownMenuItem(
                                    text = { Text(tagPaths[tag.id] ?: tag.name) },
                                    leadingIcon = { Checkbox(checked = tag.id in filter.tagIds, onCheckedChange = null) },
                                    onClick = {
                                        val updated = if (tag.id in filter.tagIds) filter.tagIds - tag.id else filter.tagIds + tag.id
                                        setFilter(filter.copy(tagIds = updated))
                                    }
                                )
                            }
                        }
                    }
                    TextButton(onClick = { onSaveFilter(filter.encode()) }) {
                        Text(stringResource(R.string.vault_filter_save))
                    }
                    TextButton(onClick = { VaultFilter.decode(savedFilter)?.let(::setFilter) }, enabled = savedFilter != null) {
                        Text(stringResource(R.string.vault_filter_load))
                    }
                }
                TextButton(
                    onClick = {
                        selected = if (selectedIds.size == visible.size) emptySet() else visible.mapTo(hashSetOf()) { it.id }
                    },
                    enabled = visible.isNotEmpty() && !processing
                ) {
                    Text(stringResource(
                        if (visible.isNotEmpty() && selectedIds.size == visible.size) {
                            R.string.vault_batch_clear_selection
                        } else {
                            R.string.vault_batch_select_all
                        }
                    ))
                }
                val status = if (processing) R.string.vault_batch_working else feedback
                if (status != null) {
                    Text(stringResource(status), style = MaterialTheme.typography.labelMedium)
                }
                if (visible.isEmpty()) {
                    Text(stringResource(R.string.vault_filter_no_results))
                } else {
                    LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(visible, key = TaskItem::id) { task ->
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = task.id in selected,
                                    enabled = !processing,
                                    onCheckedChange = { checked ->
                                        selected = if (checked) selected + task.id else selected - task.id
                                    }
                                )
                                Text(
                                    task.title,
                                    modifier = Modifier.weight(1f).clickable(enabled = !processing) {
                                        onOpenTask(task)
                                        onDismiss()
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.foundation.layout.Box {
                TextButton(onClick = { showActions = true }, enabled = selectedIds.isNotEmpty() && !processing) {
                    Text(stringResource(R.string.vault_batch_actions, selectedIds.size))
                }
                DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                    DropdownMenuItem(
                        text = {
                            val hasSubtasks = visible.any { it.id in selectedIds && it.parentTaskId != null }
                            Text(stringResource(if (hasSubtasks) R.string.vault_batch_move_subtasks else R.string.vault_batch_move))
                        },
                        onClick = {
                            showActions = false
                            chooseMoveTarget = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.vault_batch_reschedule)) },
                        onClick = {
                            showActions = false
                            DatePickerDialog(context, { _, year, month, day ->
                                val date = LocalDate.of(year, month + 1, day)
                                perform(R.string.vault_batch_deadlines_saved) { onReschedule(selectedIds, date) }
                            }, today.year, today.monthValue - 1, today.dayOfMonth).show()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.vault_batch_tag)) },
                        enabled = tags.isNotEmpty(),
                        onClick = {
                            showActions = false
                            chooseTagToAdd = true
                        }
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !processing) { Text(stringResource(R.string.action_close)) }
        }
    )
    if (chooseMoveTarget) {
        FolderPickerDialog(
            folderTree = folderTree,
            currentFolderId = null,
            folderFullPathById = folderPaths,
            onSelectFolder = { folderId ->
                chooseMoveTarget = false
                perform(R.string.vault_batch_tasks_moved) { onMove(selectedIds, folderId) }
            },
            onDismiss = { chooseMoveTarget = false }
        )
    }
    if (chooseTagToAdd) {
        AlertDialog(
            onDismissRequest = { chooseTagToAdd = false },
            title = { Text(stringResource(R.string.vault_batch_tag)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(tags, key = TagItem::id) { tag ->
                        TextButton(onClick = {
                            chooseTagToAdd = false
                            perform(R.string.vault_batch_tags_saved) { onAddTag(selectedIds, tag.id) }
                        }) {
                            Text(tagPaths[tag.id] ?: tag.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { chooseTagToAdd = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
fun WeeklyReviewDialog(
    scheduleNowMillis: Long,
    allTasks: List<TaskItem>,
    folderPaths: Map<String, String>,
    focusMinutes: Int,
    onOpenTask: (TaskItem) -> Unit,
    onDismiss: () -> Unit
) {
    val schedule = remember(scheduleNowMillis) { TaskSchedule(scheduleNowMillis) }
    val weekStart = schedule.today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val start = ZeroDateFormatter.startOfDayMillis(weekStart)
    val end = ZeroDateFormatter.startOfDayMillis(weekStart.plusWeeks(1))
    val locale = LocalConfiguration.current.locales[0]
    val completed = allTasks.filter { it.isCompleted && (it.completedAt ?: 0) in start until end }
        .sortedByDescending { it.completedAt }
    val deferred = allTasks.filter { !it.isCompleted && it.deferCount >= 2 }.sortedByDescending { it.deferCount }
    val overdueProjects = allTasks.filter(schedule::isOverdue)
        .mapNotNull { it.folderId }.groupingBy { it }.eachCount().entries
        .sortedByDescending { it.value }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.weekly_review_title)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Text(stringResource(
                        R.string.weekly_review_dates,
                        ZeroDateFormatter.formatMonthDayWeekday(weekStart, locale),
                        ZeroDateFormatter.formatMonthDayWeekday(weekStart.plusDays(6), locale)
                    ))
                    Text(stringResource(R.string.weekly_review_summary, completed.size, focusMinutes))
                }
                item { Text(stringResource(R.string.section_completed_tasks), style = MaterialTheme.typography.titleSmall) }
                if (completed.isEmpty()) item { Text(stringResource(R.string.weekly_review_none)) }
                items(completed, key = { "done_" + it.id }) { task ->
                    TextButton(onClick = { onOpenTask(task); onDismiss() }) { Text(task.title) }
                }
                item { Text(stringResource(R.string.weekly_review_deferred), style = MaterialTheme.typography.titleSmall) }
                if (deferred.isEmpty()) item { Text(stringResource(R.string.weekly_review_none)) }
                items(deferred, key = { "deferred_" + it.id }) { task ->
                    TextButton(onClick = { onOpenTask(task); onDismiss() }) {
                        Text(stringResource(R.string.weekly_review_deferred_item, task.title, task.deferCount))
                    }
                }
                item {
                    Text(stringResource(R.string.weekly_review_projects), style = MaterialTheme.typography.titleSmall)
                }
                if (overdueProjects.isEmpty()) item { Text(stringResource(R.string.weekly_review_none)) }
                items(overdueProjects, key = { "project_" + it.key }) { (id, count) ->
                    val folder = folderPaths[id]
                    if (folder != null) Text(stringResource(R.string.weekly_review_project_item, folder, count))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } }
    )
}
