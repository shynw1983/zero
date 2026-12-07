package com.zero.todo.feature.tasklist

import com.zero.todo.core.designsystem.ZeroDimens
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.zero.todo.data.preferences.SavedVaultFilterView
import com.zero.todo.domain.model.FocusSession
import com.zero.todo.domain.model.FolderNode
import com.zero.todo.domain.model.TagItem
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.feature.folder.FolderPickerDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

internal enum class FilterStatus(@StringRes val label: Int) {
    ALL(R.string.vault_filter_any_status),
    OPEN(R.string.vault_filter_open),
    COMPLETE(R.string.section_completed_tasks)
}

internal enum class FilterDate(@StringRes val label: Int) {
    ALL(R.string.vault_filter_any_date),
    TODAY(R.string.nav_today),
    WEEK(R.string.nav_next_7_days),
    OVERDUE(R.string.vault_filter_overdue),
    NO_DATE(R.string.vault_filter_no_date)
}

internal data class VaultFilter(
    val status: FilterStatus = FilterStatus.OPEN,
    val date: FilterDate = FilterDate.ALL,
    val tagIds: Set<String> = emptySet(),
    val currentListOnly: Boolean = true,
    val assignedToMeOnly: Boolean = false
) {
    fun encode(): String = JSONObject()
        .put("status", status.name)
        .put("date", date.name)
        .put("tags", JSONArray(tagIds.toList()))
        .put("current", currentListOnly)
        .put("assignedToMe", assignedToMeOnly)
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
                    currentListOnly = json.optBoolean("current", true),
                    assignedToMeOnly = json.optBoolean("assignedToMe", false)
                )
            }.getOrNull()
        }
    }
}

internal fun VaultFilter.matching(
    source: List<TaskItem>,
    schedule: TaskSchedule,
    existingTagIds: Set<String>,
    currentAccountId: String? = null,
    currentAccountNickname: String? = null
): List<TaskItem> {
    val today = schedule.today
    val requiredTags = tagIds.intersect(existingTagIds)
    return source.filter { task ->
        val statusMatches = when (status) {
            FilterStatus.ALL -> true
            FilterStatus.OPEN -> !task.isCompleted
            FilterStatus.COMPLETE -> task.isCompleted
        }
        val due = task.dueDate
        val plan = task.plannedDate
        val dateMatches = when (date) {
            FilterDate.ALL -> true
            FilterDate.TODAY -> schedule.belongsToToday(task)
            FilterDate.WEEK -> schedule.isDatedBetween(task, today, today.plusDays(7))
            FilterDate.OVERDUE -> schedule.isOverdue(task)
            FilterDate.NO_DATE -> due == null && plan == null
        }
        val assignedMatches = !assignedToMeOnly || (
            (!currentAccountId.isNullOrBlank() && task.assigneeId == currentAccountId) ||
                (!currentAccountNickname.isNullOrBlank() && task.assigneeName.equals(currentAccountNickname, ignoreCase = true))
            )
        statusMatches && dateMatches && assignedMatches && requiredTags.all { tagId -> task.tags.any { it.id == tagId } }
    }.distinctBy(TaskItem::id)
}

@Composable
internal fun VaultFilterDialog(
    initial: VaultFilter?,
    tags: List<TagItem>,
    tagPaths: Map<String, String>,
    savedFilter: String?,
    onSaveFilter: (String) -> Unit,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
    savedFilters: List<SavedVaultFilterView> = emptyList(),
    onSaveNamedFilter: (String, String) -> Unit = { _, json -> onSaveFilter(json) },
    onDeleteSavedFilter: (String) -> Unit = {}
) {
    var filter by remember { mutableStateOf(initial ?: VaultFilter()) }
    var viewName by remember { mutableStateOf("") }
    var showTags by remember { mutableStateOf(false) }
    val existingTagIds = tags.mapTo(hashSetOf()) { it.id }
    fun update(value: VaultFilter) { filter = value }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.list_filter)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = filter.currentListOnly,
                        onClick = { update(filter.copy(currentListOnly = true)) },
                        label = { Text(stringResource(R.string.vault_filter_current)) }
                    )
                    FilterChip(
                        selected = !filter.currentListOnly,
                        onClick = { update(filter.copy(currentListOnly = false)) },
                        label = { Text(stringResource(R.string.nav_all_tasks)) }
                    )
                }
                FilterChip(
                    selected = filter.assignedToMeOnly,
                    onClick = { update(filter.copy(assignedToMeOnly = !filter.assignedToMeOnly)) },
                    label = { Text(stringResource(R.string.filter_assigned_to_me)) }
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterStatus.entries.forEach { status ->
                        FilterChip(
                            selected = status == filter.status,
                            onClick = { update(filter.copy(status = status)) },
                            label = { Text(stringResource(status.label)) }
                        )
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterDate.entries.forEach { date ->
                        FilterChip(
                            selected = date == filter.date,
                            onClick = { update(filter.copy(date = date)) },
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
                                        update(filter.copy(tagIds = updated))
                                    }
                                )
                            }
                        }
                    }
                    if (savedFilters.isEmpty() && savedFilter != null) {
                        TextButton(onClick = { VaultFilter.decode(savedFilter)?.let(::update) }) {
                            Text(stringResource(R.string.vault_filter_load))
                        }
                    }
                }
                OutlinedTextField(
                    value = viewName,
                    onValueChange = { viewName = it.take(48) },
                    placeholder = { Text(stringResource(R.string.vault_filter_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = {
                    onSaveNamedFilter(viewName, filter.encode())
                    viewName = ""
                }) {
                    Text(stringResource(R.string.vault_filter_save))
                }
                if (savedFilters.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.vault_saved_views_section),
                        style = MaterialTheme.typography.labelMedium
                    )
                    savedFilters.forEach { saved ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    VaultFilter.decode(saved.filterJson)?.let(::update)
                                    viewName = saved.name
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = saved.name.ifBlank { stringResource(R.string.vault_saved_filter_short) },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            IconButton(
                                onClick = { onDeleteSavedFilter(saved.id) },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.vault_filter_delete_view),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(filter.encode()) }) { Text(stringResource(R.string.action_apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
internal fun VaultSelectionPane(
    scheduleNowMillis: Long, visible: List<TaskItem>, tags: List<TagItem>, tagPaths: Map<String, String>,
    folderTree: List<FolderNode>, folderPaths: Map<String, String>,
    onMove: suspend (List<String>, String?) -> Unit, onAddTag: suspend (List<String>, String) -> Unit,
    onReschedule: suspend (List<String>, LocalDate) -> Unit, onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showActions by remember { mutableStateOf(false) }
    var chooseMoveTarget by remember { mutableStateOf(false) }
    var chooseTagToAdd by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val today = remember(scheduleNowMillis) { TaskSchedule(scheduleNowMillis).today }
    val scope = rememberCoroutineScope()
    var processing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Int?>(null) }
    BackHandler { if (!processing) onDismiss() }
    val readOnly = LocalReadOnlyTaskIds.current
    val visibleIds = remember(visible, readOnly) { visible.map(TaskItem::id).filterNot(readOnly::contains).toSet() }
    val selectedIds = visibleIds.filter(selected::contains)
    LaunchedEffect(visibleIds) {
        selected = selected.intersect(visibleIds)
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

    Column(Modifier.fillMaxSize().padding(horizontal = ZeroDimens.PaneGutter)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss, enabled = !processing) { Text(stringResource(R.string.action_close)) }
            TextButton(
                onClick = {
                    selected = if (selectedIds.size == visibleIds.size) emptySet() else visibleIds
                },
                enabled = visibleIds.isNotEmpty() && !processing
            ) {
                Text(stringResource(
                    if (visible.isNotEmpty() && selectedIds.size == visibleIds.size) {
                        R.string.vault_batch_clear_selection
                    } else {
                        R.string.vault_batch_select_all
                    }
                ))
            }
        }
        val status = if (processing) R.string.vault_batch_working else feedback
        if (status != null) {
            Text(stringResource(status), style = MaterialTheme.typography.labelMedium)
        }
        if (visible.isEmpty()) {
            Text(stringResource(R.string.vault_filter_no_results))
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(visible, key = TaskItem::id) { task ->
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val editable = task.id !in readOnly
                        val checked = editable && task.id in selected
                        Checkbox(checked = checked, enabled = editable && !processing, onCheckedChange = {
                            selected = if (it) selected + task.id else selected - task.id
                        })
                        Text(
                            if (editable) task.title else task.title + " · " + stringResource(R.string.task_read_only_badge),
                            modifier = Modifier.weight(1f).clickable(enabled = editable && !processing) {
                                selected = if (checked) selected - task.id else selected + task.id
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (selectedIds.isNotEmpty()) {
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
        }
    }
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
    focusMinutes: Int,
    onOpenTask: (TaskItem) -> Unit,
    onDismiss: () -> Unit,
    focusSessions: List<FocusSession> = emptyList()
) {
    val schedule = remember(scheduleNowMillis) { TaskSchedule(scheduleNowMillis) }
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    val weekStart = schedule.today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val monthStart = schedule.today.withDayOfMonth(1)
    val start = if (activeTab == 1) ZeroDateFormatter.startOfDayMillis(monthStart)
        else ZeroDateFormatter.startOfDayMillis(weekStart)
    val end = if (activeTab == 1) ZeroDateFormatter.startOfDayMillis(monthStart.plusMonths(1))
        else ZeroDateFormatter.startOfDayMillis(weekStart.plusWeeks(1))
    val locale = LocalConfiguration.current.locales[0]
    val calibration = remember(allTasks, focusSessions, start, end) {
        buildWeeklyFocusCalibration(allTasks, focusSessions, start, end)
    }
    val completed = allTasks.filter { it.isCompleted && (it.completedAt ?: 0) in start until end }
        .sortedByDescending { it.completedAt }
    val periodFocusMinutes = remember(focusSessions, start, end) {
        focusSessions.filter { !it.isDeleted && (it.completedAt in start until end) }
            .sumOf { (it.durationSeconds / 60).coerceAtLeast(if (it.durationSeconds > 0) 1 else 0) }
    }
    val zoneId = remember { ZoneId.systemDefault() }
    val archiveMonths = remember(allTasks, focusSessions) {
        val doneByMonth = allTasks
            .filter { it.isCompleted && it.completedAt != null }
            .groupBy { YearMonth.from(Instant.ofEpochMilli(it.completedAt!!).atZone(zoneId)) }
        val focusByMonth = focusSessions
            .filter { !it.isDeleted && it.completedAt > 0L }
            .groupBy { YearMonth.from(Instant.ofEpochMilli(it.completedAt).atZone(zoneId)) }
        (doneByMonth.keys + focusByMonth.keys)
            .distinct()
            .sortedDescending()
            .map { ym ->
                val tasks = doneByMonth[ym].orEmpty().sortedByDescending { it.completedAt }
                val mins = focusByMonth[ym].orEmpty().sumOf { it.durationSeconds / 60 }
                Triple(ym, tasks, mins)
            }
    }
    val deferred = allTasks.filter { !it.isCompleted && it.deferCount >= 2 }.sortedByDescending { it.deferCount }
    val byId = allTasks.associateBy(TaskItem::id)
    val parentIds = allTasks.mapNotNullTo(hashSetOf()) { it.parentTaskId }
    val overdue = allTasks.filter(schedule::isOverdue)
    val grouped = overdue.groupBy { task ->
        var root = task
        val visited = mutableSetOf(task.id)
        while (true) {
            val parent = byId[root.parentTaskId] ?: break
            if (!visited.add(parent.id)) break
            root = parent
        }
        root.takeIf { it.id in parentIds || it.rootProjectStartMonth != null }
    }
    val projects = grouped.entries.filter { it.key != null }.sortedByDescending { it.value.size }
    val singles = grouped[null].orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.weekly_review_title)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item(key = "review_tabs") {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            R.string.review_tab_week,
                            R.string.review_tab_month,
                            R.string.review_tab_archive
                        ).forEachIndexed { idx, labelRes ->
                            FilterChip(
                                selected = activeTab == idx,
                                onClick = { activeTab = idx },
                                label = { Text(stringResource(labelRes)) }
                            )
                        }
                    }
                }
                if (activeTab == 2) {
                    if (archiveMonths.isEmpty()) {
                        item { Text(stringResource(R.string.review_archive_empty)) }
                    } else {
                        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", locale)
                        archiveMonths.forEach { (ym, monthTasks, monthFocusMins) ->
                            item(key = "arch_hdr_$ym") {
                                Text(
                                    text = stringResource(
                                        R.string.review_archive_month_row,
                                        ym.format(ymFormatter),
                                        monthTasks.size,
                                        monthFocusMins
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            items(monthTasks.take(25), key = { "arch_${ym}_${it.id}" }) { task ->
                                TextButton(onClick = { onOpenTask(task); onDismiss() }) { Text(task.title) }
                            }
                        }
                    }
                } else {
                item {
                    val rangeStart = if (activeTab == 1) monthStart else weekStart
                    val rangeEnd = if (activeTab == 1) monthStart.plusMonths(1).minusDays(1) else weekStart.plusDays(6)
                    val shownMinutes = if (activeTab == 1) periodFocusMinutes else focusMinutes
                    Text(stringResource(
                        R.string.weekly_review_dates,
                        ZeroDateFormatter.formatMonthDayWeekday(rangeStart, locale),
                        ZeroDateFormatter.formatMonthDayWeekday(rangeEnd, locale)
                    ))
                    Text(stringResource(R.string.weekly_review_summary, completed.size, shownMinutes))
                }
                item {
                    Text(stringResource(R.string.weekly_review_calibration_title), style = MaterialTheme.typography.titleSmall)
                }
                if (calibration.entries.isEmpty()) {
                    item { Text(stringResource(R.string.weekly_review_calibration_empty), style = MaterialTheme.typography.bodySmall) }
                } else {
                    item {
                        val bias = calibration.biasPercent ?: 0
                        val biasLabel = if (bias > 0) "+$bias%" else "$bias%"
                        Text(
                            stringResource(
                                R.string.weekly_review_calibration_summary,
                                calibration.totalEstimatedMinutes,
                                calibration.totalActualMinutes,
                                biasLabel
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    items(calibration.entries, key = { "cal_" + it.task.id }) { entry ->
                        TextButton(onClick = { onOpenTask(entry.task); onDismiss() }) {
                            Text(stringResource(
                                R.string.weekly_review_calibration_item,
                                entry.task.title,
                                entry.estimatedMinutes,
                                entry.actualMinutes
                            ))
                        }
                    }
                }
                item {
                    Text(stringResource(R.string.weekly_review_focus_breakdown), style = MaterialTheme.typography.titleSmall)
                }
                if (calibration.projectBreakdown.isEmpty()) {
                    item { Text(stringResource(R.string.weekly_review_none)) }
                } else {
                    items(calibration.projectBreakdown, key = { "focus_proj_" + it.rootTask.id }) { entry ->
                        TextButton(onClick = { onOpenTask(entry.rootTask); onDismiss() }) {
                            Text(stringResource(R.string.weekly_review_focus_item, entry.rootTask.title, entry.minutes))
                        }
                    }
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
                if (projects.isEmpty()) item { Text(stringResource(R.string.weekly_review_none)) }
                items(projects, key = { "project_" + it.key!!.id }) { (project, tasks) ->
                    val root = requireNotNull(project)
                    TextButton(onClick = { onOpenTask(root); onDismiss() }) {
                        Text(stringResource(R.string.weekly_review_project_item, root.title, tasks.size))
                    }
                }
                if (singles.isNotEmpty()) item { Text(stringResource(R.string.review_single), style = MaterialTheme.typography.titleSmall) }
                items(singles, key = { "single_" + it.id }) { task ->
                    TextButton(onClick = { onOpenTask(task); onDismiss() }) { Text(task.title) }
                }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } }
    )
}
