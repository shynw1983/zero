package com.zero.todo.feature.tasklist

import com.zero.todo.core.designsystem.ZeroActionPill
import com.zero.todo.core.designsystem.ZeroActionPillStyle
import com.zero.todo.domain.model.applyTaskSort
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.PinnableContainer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.common.TaskSchedule
import com.zero.todo.core.designsystem.ZeroDimens
import com.zero.todo.core.designsystem.ZeroMotion
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerBottom
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.core.nlp.ParsedQuickInput
import com.zero.todo.domain.model.AntiMisclickMode
import com.zero.todo.domain.model.Folder
import com.zero.todo.domain.model.FolderBadgeDisplay
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskSortMode
import com.zero.todo.domain.model.TaskSwipeActions
import com.zero.todo.feature.folder.IncludeSubfoldersPill
import com.zero.todo.feature.folder.NavigationDestination
import com.zero.todo.feature.now.DayCapacityRuler
import com.zero.todo.feature.taskdetail.TaskProjectMonthDialog
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun TaskListPane(
    currentDate: LocalDate,
    scheduleNowMillis: Long = System.currentTimeMillis(),
    title: String,
    breadcrumbs: List<Folder>,
    selectedDestination: NavigationDestination,
    includeSubfolders: Boolean,
    isSearchOpen: Boolean,
    searchQuery: String,
    taskSortMode: TaskSortMode,
    scheduledTodayMinutes: Int,
    overdueMinutes: Int = 0,
    weeklyFocusMinutes: Int = 0,
    focusSessions: List<com.zero.todo.domain.model.FocusSession> = emptyList(),
    allTags: List<com.zero.todo.domain.model.TagItem> = emptyList(),
    tagPathById: Map<String, String> = emptyMap(),
    folderTree: List<com.zero.todo.domain.model.FolderNode> = emptyList(),
    folderPaths: Map<String, String> = emptyMap(),
    activeFilter: String? = null,
    onChangeFilter: (String?) -> Unit = {},
    hideCompletedTasks: Boolean = true,
    onSetHideCompletedTasks: (Boolean) -> Unit = {},
    savedFilter: String? = null,
    onSaveFilter: (String) -> Unit = {},
    savedFilters: List<com.zero.todo.data.preferences.SavedVaultFilterView> = emptyList(),
    onSaveNamedFilter: (String, String) -> Unit = { _, json -> onSaveFilter(json) },
    onDeleteSavedFilter: (String) -> Unit = {},
    onApplySavedFilterView: (com.zero.todo.data.preferences.SavedVaultFilterView) -> Unit = { onChangeFilter(it.filterJson) },
    onBatchMove: suspend (List<String>, String?) -> Unit = { _, _ -> },
    onBatchTag: suspend (List<String>, String) -> Unit = { _, _ -> },
    onBatchReschedule: suspend (List<String>, LocalDate) -> Unit = { _, _ -> },
    dailyCapacityMinutes: Int,
    triageCount: Int,
    tasks: List<TaskItem>,
    allActiveTasks: List<TaskItem>,
    folderNameById: Map<String, String>,
    folderBadgeById: Map<String, FolderBadgeDisplay> = emptyMap(),
    selectedTaskId: String?,
    antiMisclickMode: AntiMisclickMode,
    taskSwipeActions: TaskSwipeActions,
    quickInputText: String,
    quickInputPlanDate: LocalDate? = null,
    parsedQuickInput: ParsedQuickInput,
    folderSuggestions: List<FolderPathSuggestion>,
    continuousEntryEnabled: Boolean,
    undoBanner: UndoBannerState?,
    quickInputFocusRequester: FocusRequester,
    showDrawerButton: Boolean,
    showTreeToggleButton: Boolean,
    onOpenDrawer: () -> Unit,
    onToggleTreePanel: () -> Unit,
    onSelectBreadcrumb: (String) -> Unit,
    onToggleIncludeSubfolders: () -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    searchIncludeCompleted: Boolean = true,
    onToggleSearchIncludeCompleted: (Boolean) -> Unit = {},
    currentAccountId: String? = null,
    currentAccountNickname: String? = null,
    onSetSortMode: (TaskSortMode) -> Unit,
    onSetProjectStartMonth: (TaskItem, YearMonth?) -> Unit = { _, _ -> },
    onPlanOverdueForToday: () -> Unit,
    onOpenTriage: () -> Unit,
    onSelectTag: (String) -> Unit,
    onRequestCreateSubfolder: () -> Unit,
    onOpenFocusMode: () -> Unit,
    onToggleTaskComplete: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    onIndentTask: (TaskItem, String) -> Unit,
    onOutdentTask: (TaskItem) -> Unit,
    onSelectTask: (TaskItem) -> Unit,
    onOpenTaskActions: ((TaskItem) -> Unit)? = null,
    onReorderTask: (task: TaskItem, parentTaskId: String?, beforeTaskId: String?) -> Unit,
    onQuickInputEdit: ((String) -> String) -> Unit,
    onQuickInputSubmit: () -> Unit,
    onQuickInputPlanChange: (LocalDate?) -> Unit = {},
    onToggleContinuousEntry: () -> Unit,
    onVoiceInputRecognized: (String) -> Unit,
    aiConfigured: Boolean = false,
    onOpenAiCapture: (initialText: String, autoLaunchCamera: Boolean, autoAnalyze: Boolean) -> Unit = { _, _, _ -> },
    onOpenAiImage: (String, String) -> Unit = { _, _ -> },
    onUndo: (UndoBannerState) -> Unit,
    onUndoTimeout: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()
    val lazyListState = rememberLazyListState()
    val searchFocusRequester = remember { FocusRequester() }

    var draggingTaskId by remember { mutableStateOf<String?>(null) }
    var dragOriginCenter by remember { mutableFloatStateOf(0f) }
    var dragDistance by remember { mutableFloatStateOf(0f) }
    var dragScrollDistance by remember { mutableFloatStateOf(0f) }
    var dragTargets by remember { mutableStateOf<TaskDragTargets?>(null) }
    var draggedItemPin by remember { mutableStateOf<PinnableContainer.PinnedHandle?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showBatch by rememberSaveable { mutableStateOf(false) }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val filter = remember(activeFilter) { VaultFilter.decode(activeFilter) }
    var showCompletedSection by rememberSaveable(selectedDestination.toStorageKey(), filter?.status, hideCompletedTasks) {
        mutableStateOf(true)
    }
    val schedule = remember(scheduleNowMillis) { TaskSchedule(scheduleNowMillis) }
    val allById = remember(allActiveTasks) { allActiveTasks.associateBy { it.id } }
    val filtering = isSearchOpen && searchQuery.isNotBlank()
    val treeDestination = selectedDestination.showsTaskHierarchy && !filtering
    val hierarchical = filter == null && treeDestination
    val treeRows = remember(hierarchical, tasks, allById, hideCompletedTasks) {
        if (hierarchical) buildTaskListRows(tasks.sortedBy { it.isCompleted }, allById, true, hideCompletedTasks)
        else emptyList()
    }
    val source = remember(tasks, allActiveTasks, filter?.currentListOnly, treeDestination, filtering, taskSortMode) {
        when {
            filter == null || filtering -> tasks
            !filter.currentListOnly -> applyTaskSort(allActiveTasks, taskSortMode)
            treeDestination -> applyTaskSort(
                buildTaskListRows(tasks, allById, includeDescendants = true).map { it.task }, taskSortMode
            )
            else -> tasks
        }
    }
    val visibleTasks = remember(source, filter, allTags, schedule, hierarchical, treeRows, hideCompletedTasks, currentAccountId, currentAccountNickname) {
        when {
            filter != null -> filter.matching(source, schedule, allTags.mapTo(hashSetOf()) { it.id }, currentAccountId, currentAccountNickname)
            hierarchical -> treeRows.map { it.task }
            hideCompletedTasks -> source.filterNot { it.isCompleted }
            else -> source
        }
    }
    var showWeekReview by rememberSaveable { mutableStateOf(false) }
    var editingProjectMonthId by rememberSaveable(selectedDestination.toStorageKey()) { mutableStateOf<String?>(null) }
    val onEditProjectMonth: ((TaskItem) -> Unit)? = if (selectedDestination.showsProjectStartMonths) {
        { task -> editingProjectMonthId = task.id }
    } else null
    val projectMonthTask = editingProjectMonthId?.let { id ->
        visibleTasks.firstOrNull { it.id == id && it.rootProjectStartMonth != null }
    }
    projectMonthTask?.let { task ->
        TaskProjectMonthDialog(
            task = task,
            currentDate = currentDate,
            onSave = { month ->
                editingProjectMonthId = null
                onSetProjectStartMonth(task, month)
            },
            onDismiss = { editingProjectMonthId = null }
        )
    }
    if (showFilter) {
        VaultFilterDialog(
            initial = filter,
            tags = allTags,
            tagPaths = tagPathById,
            savedFilter = savedFilter,
            onSaveFilter = onSaveFilter,
            onApply = { onChangeFilter(it); showFilter = false },
            onDismiss = { showFilter = false },
            savedFilters = savedFilters,
            onSaveNamedFilter = onSaveNamedFilter,
            onDeleteSavedFilter = onDeleteSavedFilter
        )
    }
    if (showWeekReview) {
        WeeklyReviewDialog(
            scheduleNowMillis = scheduleNowMillis,
            allTasks = allActiveTasks,
            focusMinutes = weeklyFocusMinutes,
            onOpenTask = onSelectTask,
            onDismiss = { showWeekReview = false },
            focusSessions = focusSessions
        )
    }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val showOverdueSplit = filter == null && selectedDestination == NavigationDestination.Today &&
        (!isSearchOpen || searchQuery.isBlank())

    val activeTasks = remember(visibleTasks) { visibleTasks.filterNot { it.isCompleted } }
    val overdueTasks = remember(activeTasks, showOverdueSplit, schedule) {
        if (showOverdueSplit) {
            activeTasks.filter(schedule::isOverdue)
        } else {
            emptyList()
        }
    }
    val regularActiveTasks = remember(activeTasks, showOverdueSplit, schedule) {
        if (showOverdueSplit) {
            activeTasks.filterNot(schedule::isOverdue)
        } else {
            activeTasks
        }
    }
    val completedTasks = remember(visibleTasks) { visibleTasks.filter { it.isCompleted } }
    val headerCount = if (filter != null) visibleTasks.size else activeTasks.size
    val contextTasks = if (hierarchical || showCompletedSection) visibleTasks else activeTasks
    val currentFolderId = (selectedDestination as? NavigationDestination.FolderView)?.folderId
        ?.takeUnless { filtering || filter?.currentListOnly == false }
    val locations = remember(allActiveTasks, contextTasks, folderBadgeById, folderNameById, currentFolderId, folderPaths) {
        taskCardLocations(allActiveTasks, contextTasks, folderBadgeById, folderNameById, currentFolderId, folderPaths)
    }
    val reorderEnabled = hierarchical && taskSortMode == TaskSortMode.MANUAL

    val overdueRows = remember(overdueTasks, allById) { buildTaskListRows(overdueTasks, allById, false) }
    val activeRows = remember(regularActiveTasks, allById, hierarchical, treeRows) {
        if (hierarchical) treeRows else buildTaskListRows(regularActiveTasks, allById, false)
    }
    val completedRows = remember(completedTasks, allById, hierarchical) {
        if (hierarchical) emptyList() else buildTaskListRows(completedTasks, allById, false)
    }

    fun endDrag(taskId: String) {
        if (draggingTaskId != taskId) return
        draggingTaskId = null
        dragTargets = null
        draggedItemPin?.release()
        draggedItemPin = null
    }

    val draggingId = draggingTaskId
    fun currentDropSlot(): TaskDropSlot? {
        val center = dragOriginCenter + dragDistance
        return dragTargets?.slotAt(center, lazyListState.layoutInfo.visibleItemsInfo.mapNotNull { item ->
            (item.key as? String)?.let { TaskDropPosition(it, item.offset + item.size / 2f) }
        })
    }
    val dropSlot = currentDropSlot()

    val edgePx = with(LocalDensity.current) { 48.dp.toPx() }
    val maxScrollPerFrame = with(LocalDensity.current) { 14.dp.toPx() }
    LaunchedEffect(draggingId, reorderEnabled) {
        if (draggingId == null) return@LaunchedEffect
        if (!reorderEnabled) {
            endDrag(draggingId)
            return@LaunchedEffect
        }
        while (draggingTaskId == draggingId) {
            withFrameNanos { }
            val layout = lazyListState.layoutInfo
            val center = dragOriginCenter + dragDistance
            val top = layout.viewportStartOffset + edgePx
            val bottom = layout.viewportEndOffset - edgePx
            val factor = when {
                center < top && dragDistance < 0f -> ((center - top) / edgePx).coerceAtLeast(-1f)
                center > bottom && dragDistance > 0f -> ((center - bottom) / edgePx).coerceAtMost(1f)
                else -> 0f
            }
            if (factor != 0f) {
                val scrolled = lazyListState.scrollBy(factor * maxScrollPerFrame)
                if (draggingTaskId == draggingId) dragScrollDistance += scrolled
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Minimalist Top Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .hairlineDividerBottom()
                    .padding(horizontal = ZeroDimens.PaneGutter, vertical = ZeroDimens.ToolbarInset)
            ) {
                BoxWithConstraints {
                    val wide = maxWidth >= 520.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val isTodayEditorial = selectedDestination == NavigationDestination.Today && !isSearchOpen && filter == null
                    val showCompactTriagePill = triageCount > 0 && !isSearchOpen && filter == null &&
                        (selectedDestination == NavigationDestination.Today || selectedDestination == NavigationDestination.Inbox)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (showDrawerButton || showTreeToggleButton) {
                            IconButton(modifier = Modifier.size(ZeroDimens.ToolbarControl), onClick = if (showDrawerButton) onOpenDrawer else onToggleTreePanel) {
                                Icon(Icons.Rounded.Menu, stringResource(R.string.cd_open_drawer))
                            }
                        }
                        if (isTodayEditorial) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(title, modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(headerCount.toString().padStart(2, '0'), style = tabular.counter, color = colors.textSecondary)
                            }
                        }
                        if (showCompactTriagePill) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = ZeroDimens.ToolbarControl)
                                    .padding(end = 4.dp)
                                    .clickable {
                                        haptics.confirm()
                                        onOpenTriage()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(com.zero.todo.core.designsystem.ZeroCapsuleShape)
                                        .background(colors.surfaceElevated)
                                        .hairlineBorder(
                                            shape = com.zero.todo.core.designsystem.ZeroCapsuleShape,
                                            color = colors.hairlineBorder
                                        )
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (overdueTasks.isNotEmpty()) colors.priorityUrgent else colors.accent
                                            )
                                    )
                                    Text(
                                        text = stringResource(R.string.triage_pill_compact, triageCount),
                                        style = tabular.dateCompact,
                                        color = colors.textPrimary,
                                        maxLines = 1
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = colors.textMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        if (wide) {
                            ZeroActionPill(
                                label = stringResource(R.string.list_filter),
                                onClick = { showFilter = true },
                                style = if (filter != null) ZeroActionPillStyle.Tinted else ZeroActionPillStyle.Subtle,
                                leadingIcon = Icons.Rounded.FilterList
                            )
                            IconButton(modifier = Modifier.size(ZeroDimens.ToolbarControl), onClick = onOpenFocusMode) { Icon(Icons.Rounded.Timer, stringResource(R.string.cd_enter_focus)) }
                        }
                        IconButton(modifier = Modifier.size(ZeroDimens.ToolbarControl), onClick = { onToggleSearch(!isSearchOpen) }) {
                            Icon(if (isSearchOpen) Icons.Rounded.Close else Icons.Rounded.Search, stringResource(R.string.cd_search_tasks))
                        }
                        Box {
                            IconButton(modifier = Modifier.size(ZeroDimens.ToolbarControl), onClick = { more = true }) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.more_options)) }
                            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(stringResource(R.string.vault_hide_completed))
                                            Text(stringResource(R.string.vault_hide_completed_scope),
                                                style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                        }
                                    },
                                    modifier = Modifier.semantics {
                                        role = Role.Switch
                                        toggleableState = ToggleableState(hideCompletedTasks)
                                    },
                                    trailingIcon = { Switch(checked = hideCompletedTasks, onCheckedChange = null) },
                                    onClick = { onSetHideCompletedTasks(!hideCompletedTasks); more = false }
                                )
                                DropdownMenuItem(text = { Text(stringResource(R.string.list_filter)) },
                                    onClick = { more = false; showFilter = true })
                                if (savedFilters.isNotEmpty()) {
                                    savedFilters.forEach { view ->
                                        DropdownMenuItem(
                                            text = { Text(view.name.ifBlank { stringResource(R.string.vault_saved_filter_short) }) },
                                            trailingIcon = { if (activeFilter == view.filterJson) Icon(Icons.Rounded.Check, null) },
                                            onClick = { more = false; onApplySavedFilterView(view) }
                                        )
                                    }
                                } else if (savedFilter != null) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.vault_saved_filter_short)) },
                                        onClick = { more = false; onChangeFilter(savedFilter) })
                                }
                                DropdownMenuItem(text = { Text(stringResource(R.string.list_select)) },
                                    onClick = { more = false; showBatch = true })
                                DropdownMenuItem(text = { Text(stringResource(R.string.cd_task_sort) + " · " + stringResource(taskSortMode.labelRes)) },
                                    onClick = { more = false; showSortMenu = true })
                                if (selectedDestination is NavigationDestination.FolderView) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.filter_include_subfolders)) },
                                        trailingIcon = { if (includeSubfolders) Icon(Icons.Rounded.Check, null) },
                                        onClick = { more = false; onToggleIncludeSubfolders() })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.cd_create_subfolder)) },
                                        onClick = { more = false; onRequestCreateSubfolder() })
                                }
                                if (!wide) DropdownMenuItem(text = { Text(stringResource(R.string.cd_enter_focus)) },
                                    onClick = { more = false; onOpenFocusMode() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.weekly_review_title)) },
                                    onClick = { more = false; showWeekReview = true })
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                TaskSortMode.entries.filter { selectedDestination.taskSortMode(it) == it }.forEach { mode ->
                                    DropdownMenuItem(text = { Text(stringResource(mode.labelRes)) },
                                        trailingIcon = { if (taskSortMode == mode) Icon(Icons.Rounded.Check, null) },
                                        onClick = { showSortMenu = false; onSetSortMode(mode) })
                                }
                            }
                        }
                    }
                }
                if (filter != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val terms = listOf(stringResource(if (filter.currentListOnly) R.string.vault_filter_current else R.string.nav_all_tasks),
                            stringResource(filter.status.label), stringResource(filter.date.label)) +
                            allTags.filter { it.id in filter.tagIds }.map { tagPathById[it.id] ?: it.name }
                        ZeroActionPill(
                            label = terms.joinToString(" · "),
                            onClick = { showFilter = true },
                            style = ZeroActionPillStyle.Tinted,
                            leadingIcon = Icons.Rounded.FilterList,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onChangeFilter(null) }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) }
                    }
                }
                // Inline Global Search Bar
                AnimatedVisibility(visible = isSearchOpen) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .heightIn(min = ZeroDimens.ToolbarControl)
                                .clip(ZeroSmallShape)
                                .background(colors.surface)
                                .hairlineBorder(
                                    shape = ZeroSmallShape,
                                    color = if (searchQuery.isNotBlank()) colors.accent else colors.hairlineBorder
                                )
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = colors.textMuted,
                                modifier = Modifier.size(15.dp)
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.search_placeholder),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textMuted
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchQueryChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.textPrimary),
                                    cursorBrush = SolidColor(colors.accent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }, modifier = Modifier.size(ZeroDimens.ToolbarControl)) {
                                    Icon(Icons.Rounded.Close, stringResource(R.string.action_clear), tint = colors.textMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        FilterChip(
                            selected = searchIncludeCompleted,
                            onClick = { onToggleSearchIncludeCompleted(!searchIncludeCompleted) },
                            label = { Text(stringResource(R.string.search_include_completed)) }
                        )
                    }
                }

                // Breadcrumb trail for nested folders
                if (breadcrumbs.size > 1 && !isSearchOpen) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.padding(start = if (showDrawerButton || showTreeToggleButton) ZeroDimens.ToolbarControl else 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        breadcrumbs.forEachIndexed { idx, folder ->
                            if (idx > 0) {
                                Text(
                                    text = "/",
                                    style = tabular.dateCompact,
                                    color = colors.textMuted
                                )
                            }
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (idx == breadcrumbs.lastIndex) colors.textSecondary else colors.textMuted,
                                modifier = Modifier.clickable { onSelectBreadcrumb(folder.id) }
                            )
                        }
                    }
                }
            }

            // Task List
            if (showBatch) {
                VaultSelectionPane(scheduleNowMillis, visibleTasks, allTags, tagPathById, folderTree, folderPaths,
                    onBatchMove, onBatchTag, onBatchReschedule, onDismiss = { showBatch = false })
            } else if (visibleTasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = 96.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "00",
                            style = tabular.timerMedium,
                            color = colors.textMuted
                        )
                        Text(
                            text = stringResource(
                                if (filter != null) R.string.vault_filter_no_results else if (isSearchOpen && searchQuery.isNotBlank()) R.string.search_empty_hint
                                else R.string.empty_tasks_hint
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = ZeroDimens.PaneGutter,
                        end = ZeroDimens.PaneGutter,
                        top = 10.dp,
                        bottom = 12.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    // Editorial Header + Precision Micro-Ruler inside Today view
                    if (selectedDestination == NavigationDestination.Today && !isSearchOpen && filter == null) {
                        item(key = "day_capacity_ruler") {
                            val activeLocale = LocalConfiguration.current.locales[0]
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.headlineMedium,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = headerCount.toString().padStart(2, '0'),
                                            style = tabular.counter,
                                            color = colors.accent,
                                            modifier = Modifier.padding(bottom = 4.dp)
                                        )
                                    }
                                    Text(
                                        text = ZeroDateFormatter.formatMonthDayWeekday(currentDate, activeLocale),
                                        style = tabular.dateCompact,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                }
                                DayCapacityRuler(
                                    scheduledMinutes = scheduledTodayMinutes,
                                    capacityMinutes = dailyCapacityMinutes,
                                    taskCount = activeTasks.size,
                                    overdueMinutes = overdueMinutes
                                )
                            }
                        }
                    }

                    // Overdue Section (Today smart view only) — borderless typographic group
                    if (overdueTasks.isNotEmpty()) {
                        item(key = "overdue_section_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(colors.priorityUrgent)
                                    )
                                    Text(
                                        text = stringResource(R.string.section_overdue_tasks),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.priorityUrgent
                                    )
                                    Text(
                                        text = overdueTasks.size.toString().padStart(2, '0'),
                                        style = tabular.dateCompact,
                                        color = colors.priorityUrgent.copy(alpha = 0.8f)
                                    )
                                }
                                if (overdueTasks.any {
                                    it.plannedDate == null || it.plannedDate < currentDate.toString()
                                }) {
                                    ZeroActionPill(
                                        label = stringResource(R.string.plan_overdue_today),
                                        onClick = {
                                            haptics.confirm()
                                            onPlanOverdueForToday()
                                        },
                                        style = ZeroActionPillStyle.Tinted,
                                        leadingIcon = Icons.Rounded.Today
                                    )
                                }
                            }
                        }

                        itemsIndexed(
                            items = overdueRows,
                            key = { _, row -> "overdue_${row.task.id}" }
                        ) { _, row ->
                            val task = row.task
                            AntiMisclickTaskCard(
                                scheduleNowMillis = scheduleNowMillis,
                                task = task,
                                isSelected = task.id == selectedTaskId,
                                isListScrolling = lazyListState.isScrollInProgress,
                                isDragging = false,
                                dragOffsetY = 0f,
                                location = locations[task.id],
                                antiMisclickMode = antiMisclickMode,
                                swipeActions = taskSwipeActions,
                                onToggleComplete = onToggleTaskComplete,
                                onDeleteTask = onDeleteTask,
                                indentParentId = row.indentParentId,
                                onIndent = onIndentTask,
                                onOutdent = onOutdentTask,
                                onSelectTask = onSelectTask,
                                onOpenTaskActions = onOpenTaskActions,
                                onTagClick = onSelectTag,
                                searchQuery = if (filtering) searchQuery else "",
                                modifier = Modifier.animateItem(placementSpec = ZeroMotion.IntOffsetSpring)
                                    .padding(start = taskIndent(row.depth))
                            )
                        }

                        if (regularActiveTasks.isNotEmpty()) {
                            item(key = "today_section_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 14.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.nav_today),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textSecondary
                                    )
                                    Text(
                                        text = regularActiveTasks.size.toString().padStart(2, '0'),
                                        style = tabular.dateCompact,
                                        color = colors.textMuted
                                    )
                                }
                            }
                        }
                    }

                    // Active Tasks
                    itemsIndexed(
                        items = activeRows,
                        key = { _, row -> row.task.id }
                    ) { _, row ->
                        val task = row.task
                        val isDragging = draggingTaskId == task.id
                        val pinnable = LocalPinnableContainer.current
                        val showBeforeMarker = dropSlot?.beforeTaskId == task.id
                        val showAfterMarker = dropSlot != null && dropSlot.beforeTaskId == null &&
                            dragTargets?.lastId == task.id

                        AntiMisclickTaskCard(
                            scheduleNowMillis = scheduleNowMillis,
                            task = task,
                            isSelected = task.id == selectedTaskId,
                            isListScrolling = !isDragging && (lazyListState.isScrollInProgress || draggingId != null),
                            isDragging = isDragging,
                            dragOffsetY = if (isDragging) dragDistance + dragScrollDistance else 0f,
                            location = locations[task.id],
                            antiMisclickMode = antiMisclickMode,
                            swipeActions = taskSwipeActions,
                            onToggleComplete = onToggleTaskComplete,
                            onDeleteTask = onDeleteTask,
                            indentParentId = row.indentParentId,
                            onIndent = onIndentTask,
                            onOutdent = onOutdentTask,
                            onSelectTask = onSelectTask,
                            onOpenTaskActions = onOpenTaskActions,
                            onTagClick = onSelectTag,
                            onEditProjectMonth = onEditProjectMonth,
                            reorderEnabled = reorderEnabled,
                            onReorderDragStart = {
                                val measured = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == task.id }
                                if (measured != null && draggingTaskId == null) {
                                    draggedItemPin = pinnable?.pin()
                                    dragOriginCenter = measured.offset + measured.size / 2f
                                    dragDistance = 0f
                                    dragScrollDistance = 0f
                                    dragTargets = TaskDragTargets(activeRows, task.id, allById)
                                    draggingTaskId = task.id
                                }
                            },
                            onReorderDragDelta = { deltaY ->
                                if (draggingTaskId == task.id) dragDistance += deltaY
                            },
                            onReorderDragEnd = {
                                if (draggingTaskId == task.id) {
                                    val target = currentDropSlot()
                                    endDrag(task.id)
                                    target?.let { onReorderTask(task, it.parentTaskId, it.beforeTaskId) }
                                }
                            },
                            onReorderDragCancel = { endDrag(task.id) },
                            searchQuery = if (filtering) searchQuery else "",
                            modifier = Modifier
                                .animateItem(placementSpec = ZeroMotion.IntOffsetSpring)
                                .zIndex(if (isDragging) 10f else 0f)
                                .then(if (showBeforeMarker || showAfterMarker) Modifier.drawWithContent {
                                    drawContent()
                                    val y = if (showBeforeMarker) 1.dp.toPx() else size.height - 1.dp.toPx()
                                    drawLine(colors.accent, Offset(taskIndent(dropSlot?.depth ?: 0).toPx(), y),
                                        Offset(size.width, y), strokeWidth = 2.dp.toPx())
                                } else Modifier)
                                .padding(start = taskIndent(row.depth))
                        )
                    }

                    // Collapsible Completed Tasks Section for calm OCD visual order
                    if (completedRows.isNotEmpty()) {
                        item(key = "completed_section_header") {
                            val arrowRot by animateFloatAsState(
                                targetValue = if (showCompletedSection) 90f else 0f,
                                animationSpec = ZeroMotion.FloatSpring,
                                label = "completed_chevron"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .heightIn(min = 44.dp)
                                    .clip(ZeroSmallShape)
                                    .clickable {
                                        haptics.reorderTick()
                                        showCompletedSection = !showCompletedSection
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = colors.textMuted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .rotate(arrowRot)
                                )
                                Text(
                                    text = stringResource(R.string.section_completed_tasks),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textMuted
                                )
                                Text(
                                    text = completedTasks.size.toString().padStart(2, '0'),
                                    style = tabular.counter,
                                    color = colors.textMuted
                                )
                            }
                        }

                        if (showCompletedSection) {
                            itemsIndexed(
                                items = completedRows,
                                key = { _, row -> row.task.id }
                            ) { _, row ->
                                val task = row.task
                                AntiMisclickTaskCard(
                                    scheduleNowMillis = scheduleNowMillis,
                                    task = task,
                                    isSelected = task.id == selectedTaskId,
                                    isListScrolling = lazyListState.isScrollInProgress,
                                    isDragging = false,
                                    dragOffsetY = 0f,
                                    location = locations[task.id],
                                    antiMisclickMode = antiMisclickMode,
                                    swipeActions = taskSwipeActions,
                                    onToggleComplete = onToggleTaskComplete,
                                    onDeleteTask = onDeleteTask,
                                    indentParentId = row.indentParentId,
                                    onIndent = onIndentTask,
                                    onOutdent = onOutdentTask,
                                    onSelectTask = onSelectTask,
                                    onOpenTaskActions = onOpenTaskActions,
                                    onTagClick = onSelectTag,
                                    onEditProjectMonth = onEditProjectMonth,
                                    searchQuery = if (filtering) searchQuery else "",
                                    modifier = Modifier.animateItem(placementSpec = ZeroMotion.IntOffsetSpring)
                                        .padding(start = taskIndent(row.depth))
                                )
                            }
                        }
                    }
                }
            }
        }

        // Reserve the measured dock height beneath the scrollable list.
        if (!showBatch) Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = ZeroDimens.PaneGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UndoCapsule(
                banner = undoBanner,
                onUndo = onUndo,
                onTimeout = onUndoTimeout
            )
            QuickInputCapsule(
                text = quickInputText,
                plannedDate = quickInputPlanDate,
                onPlanDateChange = onQuickInputPlanChange,
                parsed = parsedQuickInput,
                folderSuggestions = folderSuggestions,
                continuousEntryEnabled = continuousEntryEnabled,
                focusRequester = quickInputFocusRequester,
                onEditText = onQuickInputEdit,
                onSubmit = onQuickInputSubmit,
                onToggleContinuousEntry = onToggleContinuousEntry,
                onVoiceInputRecognized = onVoiceInputRecognized,
                aiConfigured = aiConfigured,
                onOpenAiCapture = onOpenAiCapture,
                onOpenAiImage = onOpenAiImage,
                currentDate = currentDate
            )
        }
    }
}

private fun taskIndent(depth: Int) = ZeroDimens.TreeIndentPerLevel * depth.coerceAtMost(ZeroDimens.MaxVisibleTreeDepth)
