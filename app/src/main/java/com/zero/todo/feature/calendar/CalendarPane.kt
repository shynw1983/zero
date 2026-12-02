package com.zero.todo.feature.calendar

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import com.zero.todo.core.designsystem.ZeroDimens
import com.zero.todo.core.designsystem.rememberZeroHaptics
import java.time.temporal.ChronoUnit
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import java.time.LocalTime
import com.zero.todo.feature.taskdetail.TaskPlanDialog
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zero.todo.R
import com.zero.todo.feature.tasklist.TaskSharingMark
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroMotion
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerBottom
import com.zero.todo.core.designsystem.hairlineDividerTop
import com.zero.todo.core.nlp.ParsedQuickInput
import com.zero.todo.data.calendar.GoogleCalendarDay
import com.zero.todo.data.calendar.GoogleCalendarEvent
import com.zero.todo.domain.model.AntiMisclickMode
import com.zero.todo.domain.model.FolderBadgeDisplay
import com.zero.todo.domain.model.TaskSwipeActions
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.feature.tasklist.TaskCardLocation
import com.zero.todo.feature.tasklist.taskCardLocations
import com.zero.todo.feature.tasklist.AntiMisclickTaskCard
import com.zero.todo.feature.tasklist.FolderPathSuggestion
import com.zero.todo.feature.tasklist.QuickInputCapsule
import com.zero.todo.feature.tasklist.UndoBannerState
import com.zero.todo.feature.tasklist.UndoCapsule
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

enum class CalendarViewMode(@StringRes val labelRes: Int) {
    MONTH(R.string.cal_mode_month),
    WEEK(R.string.cal_mode_week),
    DAY(R.string.cal_mode_day)
}

private val WEEKDAY_HEADER_RES = listOf(
    R.string.cal_weekday_mon,
    R.string.cal_weekday_tue,
    R.string.cal_weekday_wed,
    R.string.cal_weekday_thu,
    R.string.cal_weekday_fri,
    R.string.cal_weekday_sat,
    R.string.cal_weekday_sun
)

/**
 * Minimalist Near-Future Calendar View supporting Month / Week / Day switching.
 * Every date, month header, task counter, and hourly slot uses tabular monospace numerals (`tnum`)
 * to guarantee pixel-perfect vertical alignment.
 */
@Composable
fun CalendarPane(
    currentDate: LocalDate,
    scheduleNowMillis: Long = System.currentTimeMillis(),
    selectedDate: LocalDate,
    viewMode: CalendarViewMode,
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
    onSelectDate: (LocalDate) -> Unit,
    onPlanTask: (TaskItem, LocalDate?, Int?) -> Unit = { _, _, _ -> },
    onSelectViewMode: (CalendarViewMode) -> Unit,
    onToggleTaskComplete: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    onSelectTask: (TaskItem) -> Unit,
    onOpenTaskActions: ((TaskItem) -> Unit)? = null,
    onSelectTag: (String) -> Unit,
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
    val zoneId = ZoneId.systemDefault()
    val today = currentDate
    val haptics = rememberZeroHaptics()
    var monthExpandedDateIso by rememberSaveable { mutableStateOf<String?>(null) }
    val googleCalendar = rememberGoogleCalendarConnection(selectedDate, zoneId)

    val tasksByDate = remember(allActiveTasks, zoneId) {
        allActiveTasks.flatMap { task ->
            val deadline = task.dueDate?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
            val plan = task.plannedDate?.let(LocalDate::parse)
            setOfNotNull(deadline, plan).map { date -> date to task }
        }.groupBy({ it.first }, { it.second })
    }

    val selectedDayTasks = remember(tasksByDate, selectedDate) {
        tasksByDate[selectedDate].orEmpty()
    }

    val locations = remember(allActiveTasks, selectedDayTasks, folderBadgeById, folderNameById) {
        taskCardLocations(allActiveTasks, selectedDayTasks, folderBadgeById, folderNameById)
    }

    val headerLabel = remember(selectedDate, viewMode) {
        when (viewMode) {
            CalendarViewMode.MONTH -> selectedDate.format(DateTimeFormatter.ofPattern("yyyy.MM"))
            CalendarViewMode.WEEK -> {
                val start = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val end = start.plusDays(6)
                "${start.format(DateTimeFormatter.ofPattern("MM.dd"))} - ${end.format(DateTimeFormatter.ofPattern("MM.dd"))}"
            }
            CalendarViewMode.DAY -> selectedDate.format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
        }
    }

    fun stepPeriod(direction: Long) {
        val next = when (viewMode) {
            CalendarViewMode.MONTH -> {
                monthExpandedDateIso = null
                selectedDate.plusMonths(direction)
            }
            CalendarViewMode.WEEK -> selectedDate.plusWeeks(direction)
            CalendarViewMode.DAY -> selectedDate.plusDays(direction)
        }
        onSelectDate(next)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
            CalendarToolbar(
                period = headerLabel,
                mode = viewMode,
                showDrawer = showDrawerButton,
                showTreeToggle = showTreeToggleButton,
                showToday = selectedDate != today,
                onMenu = if (showDrawerButton) onOpenDrawer else onToggleTreePanel,
                onStep = ::stepPeriod,
                onToday = {
                    onSelectDate(today)
                    if (viewMode == CalendarViewMode.MONTH) {
                        monthExpandedDateIso = today.toString()
                    }
                },
                onMode = onSelectViewMode
            )

            // Main Calendar Content
            when (viewMode) {
                CalendarViewMode.MONTH -> {
                    val expandedDate = remember(monthExpandedDateIso, selectedDate) {
                        monthExpandedDateIso
                            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                            ?.takeIf { YearMonth.from(it) == YearMonth.from(selectedDate) }
                    }
                    MonthAccordionView(
                        selectedDate = selectedDate,
                        expandedDate = expandedDate,
                        today = today,
                        scheduleNowMillis = scheduleNowMillis,
                        tasksByDate = tasksByDate,
                        selectedDayTasks = selectedDayTasks,
                        googleCalendar = googleCalendar,
                        zoneId = zoneId,
                        locations = locations,
                        selectedTaskId = selectedTaskId,
                        antiMisclickMode = antiMisclickMode,
                        taskSwipeActions = taskSwipeActions,
                        onTapDate = { date ->
                            haptics.reorderTick()
                            if (expandedDate == date) {
                                monthExpandedDateIso = null
                            } else {
                                onSelectDate(date)
                                monthExpandedDateIso = date.toString()
                            }
                        },
                        onCollapseDrawer = {
                            haptics.reorderTick()
                            monthExpandedDateIso = null
                        },
                        onToggleTaskComplete = onToggleTaskComplete,
                        onDeleteTask = onDeleteTask,
                        onSelectTask = onSelectTask,
                        onOpenTaskActions = onOpenTaskActions,
                        onSelectTag = onSelectTag,
                        modifier = Modifier.weight(1f)
                    )
                }

                CalendarViewMode.WEEK -> {
                    SelectedDayAgenda(
                        calendar = {
                            WeekStripSection(selectedDate, today, tasksByDate, onSelectDate)
                        },
                        selectedDate = selectedDate,
                        scheduleNowMillis = scheduleNowMillis,
                        tasks = selectedDayTasks,
                        googleCalendar = googleCalendar,
                        zoneId = zoneId,
                        locations = locations,
                        selectedTaskId = selectedTaskId,
                        antiMisclickMode = antiMisclickMode,
                        taskSwipeActions = taskSwipeActions,
                        onToggleTaskComplete = onToggleTaskComplete,
                        onDeleteTask = onDeleteTask,
                        onSelectTask = onSelectTask,
                        onOpenTaskActions = onOpenTaskActions,
                        onSelectTag = onSelectTag,
                        modifier = Modifier.weight(1f)
                    )
                }

                CalendarViewMode.DAY -> {
                    DayTimelineSection(
                        selectedDate = selectedDate,
                        scheduleNowMillis = scheduleNowMillis,
                        tasks = selectedDayTasks,
                        allActiveTasks = allActiveTasks,
                        onPlanTask = onPlanTask,
                        googleCalendar = googleCalendar,
                        locations = locations,
                        selectedTaskId = selectedTaskId,
                        antiMisclickMode = antiMisclickMode,
                        taskSwipeActions = taskSwipeActions,
                        zoneId = zoneId,
                        onSelectTask = onSelectTask,
                        onOpenTaskActions = onOpenTaskActions,
                        onToggleTaskComplete = onToggleTaskComplete,
                        onDeleteTask = onDeleteTask,
                        onSelectTag = onSelectTag,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Reserve the measured dock height below the scrollable calendar.
        Column(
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
                currentDate = today
            )
        }
    }
}

@Composable
internal fun CalendarToolbar(
    period: String,
    mode: CalendarViewMode,
    showDrawer: Boolean,
    showTreeToggle: Boolean,
    showToday: Boolean,
    onMenu: () -> Unit,
    onStep: (Long) -> Unit,
    onToday: () -> Unit,
    onMode: (CalendarViewMode) -> Unit
) {
    val colors = ZeroTheme.colors
    BoxWithConstraints(
        Modifier.fillMaxWidth().hairlineDividerBottom()
            .padding(horizontal = ZeroDimens.PaneGutter, vertical = ZeroDimens.ToolbarInset)
    ) {
        val compact = maxWidth < 480.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val periodControls: @Composable RowScope.() -> Unit = {
            if (showDrawer || showTreeToggle) {
                IconButton(onClick = onMenu, modifier = Modifier.size(ZeroDimens.ToolbarControl)) {
                    Icon(
                        if (showDrawer) Icons.Rounded.Menu else Icons.AutoMirrored.Rounded.ViewSidebar,
                        stringResource(if (showDrawer) R.string.cd_open_drawer else R.string.cd_toggle_tree_panel),
                        modifier = Modifier.size(20.dp), tint = colors.textPrimary
                    )
                }
            }
            IconButton(onClick = { onStep(-1) }, modifier = Modifier.size(ZeroDimens.ToolbarControl)) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.cd_prev_period))
            }
            Text(
                period,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = ZeroTheme.tabularTypography.counter.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
                color = colors.textPrimary
            )
            IconButton(onClick = { onStep(1) }, modifier = Modifier.size(ZeroDimens.ToolbarControl)) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.cd_next_period))
            }
        }
        val modes: @Composable RowScope.() -> Unit = {
            Row(
                Modifier.weight(1f).height(IntrinsicSize.Min).clip(ZeroSmallShape)
                    .background(colors.surfaceElevated).hairlineBorder(shape = ZeroSmallShape)
            ) {
                CalendarViewMode.entries.forEach { item ->
                    val selected = mode == item
                    Box(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = ZeroDimens.ToolbarControl)
                            .selectable(selected, role = Role.Tab, onClick = { onMode(item) })
                            .padding(3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.fillMaxSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) colors.surface else Color.Transparent)
                                .then(
                                    if (selected) Modifier.hairlineBorder(
                                        shape = RoundedCornerShape(6.dp),
                                        color = colors.hairlineBorder.copy(alpha = 0.7f)
                                    ) else Modifier
                                )
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                stringResource(item.labelRes),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) colors.accent else colors.textSecondary
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .heightIn(min = ZeroDimens.ToolbarControl)
                    .widthIn(min = ZeroDimens.ToolbarControl)
                    .clip(ZeroSmallShape)
                    .background(if (showToday) colors.accentSubtle else colors.surface)
                    .hairlineBorder(
                        shape = ZeroSmallShape,
                        color = if (showToday) colors.accent.copy(alpha = 0.55f) else colors.hairlineBorder
                    )
                    .clickable(enabled = showToday, onClick = onToday)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.cal_today_short),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (showToday) colors.accent else colors.textMuted.copy(alpha = 0.45f),
                    maxLines = 1
                )
            }
        }
        if (compact) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = periodControls)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically, content = modes)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, content = periodControls)
                modes()
            }
        }
    }
}

@Composable
private fun MonthAccordionView(
    selectedDate: LocalDate,
    expandedDate: LocalDate?,
    today: LocalDate,
    scheduleNowMillis: Long,
    tasksByDate: Map<LocalDate, List<TaskItem>>,
    selectedDayTasks: List<TaskItem>,
    googleCalendar: GoogleCalendarConnection,
    zoneId: ZoneId,
    locations: Map<String, TaskCardLocation>,
    selectedTaskId: String?,
    antiMisclickMode: AntiMisclickMode,
    taskSwipeActions: TaskSwipeActions,
    onTapDate: (LocalDate) -> Unit,
    onCollapseDrawer: () -> Unit,
    onToggleTaskComplete: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    onSelectTask: (TaskItem) -> Unit,
    onOpenTaskActions: ((TaskItem) -> Unit)? = null,
    onSelectTag: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val activeLocale = LocalConfiguration.current.locales[0]
    val yearMonth = YearMonth.from(selectedDate)
    val firstOfMonth = yearMonth.atDay(1)
    val lastOfMonth = yearMonth.atEndOfMonth()
    val gridStart = firstOfMonth.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val gridEnd = lastOfMonth.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    val totalDays = ChronoUnit.DAYS.between(gridStart, gridEnd).toInt() + 1
    val allWeeks = remember(yearMonth) {
        List(totalDays) { offset -> gridStart.plusDays(offset.toLong()) }.chunked(7)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Pinned 7-column weekday header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .hairlineDividerBottom()
                .padding(horizontal = ZeroDimens.PaneGutter, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            WEEKDAY_HEADER_RES.forEach { dayRes ->
                Text(
                    text = stringResource(dayRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val compactRowHeight = ((maxHeight - 140.dp) / allWeeks.size).coerceIn(28.dp, 38.dp)
            val showCompactDots = compactRowHeight >= 34.dp

            Column(modifier = Modifier.fillMaxSize()) {
                allWeeks.forEach { week ->
                    val weekContainsExpanded = expandedDate != null && week.contains(expandedDate)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (expandedDate == null) Modifier.weight(1f)
                                else Modifier.height(compactRowHeight)
                            )
                            .hairlineDividerBottom(
                                color = if (weekContainsExpanded) {
                                    colors.accent.copy(alpha = 0.35f)
                                } else {
                                    colors.hairlineBorder.copy(alpha = 0.55f)
                                }
                            )
                            .padding(horizontal = ZeroDimens.PaneGutter),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        week.forEach { date ->
                            val inMonth = date.month == yearMonth.month
                            val isExpandedDay = expandedDate == date
                            val isToday = date == today
                            val dayTasks = tasksByDate[date].orEmpty()
                            val incompleteTasks = dayTasks.filter { !it.isCompleted }
                            val hasOverdue = incompleteTasks.any { task ->
                                date.isBefore(today) ||
                                    (task.dueDate != null && !task.isAllDay && task.dueDate < scheduleNowMillis)
                            }
                            val activeCount = incompleteTasks.size
                            val hasCompletedOnly = activeCount == 0 && dayTasks.isNotEmpty()

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(ZeroSmallShape)
                                    .clickable { onTapDate(date) }
                                    .padding(horizontal = 1.dp, vertical = if (expandedDate == null) 4.dp else 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = if (expandedDate == null) Arrangement.Top else Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isExpandedDay -> colors.accent
                                                isToday -> colors.accentSubtle
                                                else -> Color.Transparent
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = date.dayOfMonth.toString().padStart(2, '0'),
                                        style = tabular.counter,
                                        color = when {
                                            isExpandedDay -> colors.onAccent
                                            isToday -> colors.accent
                                            inMonth -> colors.textPrimary
                                            else -> colors.textMuted.copy(alpha = 0.4f)
                                        }
                                    )
                                }

                                if (expandedDate == null) {
                                    if (incompleteTasks.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            incompleteTasks.take(2).forEach { task ->
                                                val itemOverdue = date.isBefore(today) ||
                                                    (task.dueDate != null && !task.isAllDay && task.dueDate < scheduleNowMillis)
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(3.dp))
                                                        .background(
                                                            if (itemOverdue) colors.priorityUrgent.copy(alpha = 0.14f)
                                                            else colors.accentSubtle
                                                        )
                                                        .padding(horizontal = 2.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = task.title,
                                                        fontSize = 9.sp,
                                                        lineHeight = 11.sp,
                                                        color = if (itemOverdue) colors.priorityUrgent else colors.accent,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Clip
                                                    )
                                                }
                                            }
                                            if (incompleteTasks.size > 2) {
                                                Text(
                                                    text = "+${incompleteTasks.size - 2}",
                                                    fontSize = 8.sp,
                                                    lineHeight = 10.sp,
                                                    color = colors.textMuted,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    } else if (hasCompletedOnly) {
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(3.5.dp)
                                                .clip(CircleShape)
                                                .background(colors.textMuted.copy(alpha = 0.35f))
                                        )
                                    }
                                } else if (showCompactDots) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(
                                        modifier = Modifier.height(4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (hasOverdue) {
                                            Box(
                                                modifier = Modifier
                                                    .size(3.5.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.priorityUrgent)
                                            )
                                        }
                                        val plannedDots = (activeCount - if (hasOverdue) 1 else 0).coerceIn(0, 2)
                                        repeat(plannedDots) {
                                            Box(
                                                modifier = Modifier
                                                    .size(3.5.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.accent)
                                            )
                                        }
                                        if (isExpandedDay && googleCalendar.events.isNotEmpty()) {
                                            Box(
                                                modifier = Modifier
                                                    .size(3.5.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.textSecondary)
                                            )
                                        } else if (hasCompletedOnly && !hasOverdue) {
                                            Box(
                                                modifier = Modifier
                                                    .size(3.5.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.textMuted.copy(alpha = 0.4f))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (weekContainsExpanded) {
                        val activeDay = expandedDate!!
                        val drawerListState = key(activeDay) { rememberLazyListState() }
                        val dateLabel = remember(activeDay, activeLocale) {
                            ZeroDateFormatter.formatMonthDayWeekday(activeDay, activeLocale)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(colors.surface)
                                .hairlineDividerBottom(color = colors.accent.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = ZeroDimens.PaneGutter,
                                        end = ZeroDimens.PaneGutter - 6.dp,
                                        top = 6.dp,
                                        bottom = 2.dp
                                    ),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = dateLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.cal_pending_count,
                                            selectedDayTasks.count { !it.isCompleted }.toString().padStart(2, '0')
                                        ),
                                        style = tabular.dateCompact,
                                        color = colors.accent
                                    )
                                    IconButton(
                                        onClick = onCollapseDrawer,
                                        modifier = Modifier.size(ZeroDimens.ToolbarControl)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowUp,
                                            contentDescription = stringResource(R.string.cd_collapse_calendar),
                                            tint = colors.textSecondary
                                        )
                                    }
                                }
                            }

                            val canScrollMore by remember(drawerListState) {
                                derivedStateOf { drawerListState.canScrollForward }
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                LazyColumn(
                                    state = drawerListState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = ZeroDimens.PaneGutter,
                                        end = ZeroDimens.PaneGutter,
                                        bottom = 14.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(0.dp)
                                ) {
                                    if (googleCalendar.day !is GoogleCalendarDay.Ready) {
                                        item(key = "inline_gcal_status_$activeDay") {
                                            Box(modifier = Modifier.padding(vertical = 4.dp)) {
                                                GoogleCalendarStatus(googleCalendar)
                                            }
                                        }
                                    }

                                    items(
                                        items = googleCalendar.events,
                                        key = { "inline_gcal_${activeDay}_${it.occurrenceKey}" }
                                    ) { event ->
                                        Box(modifier = Modifier.padding(vertical = 4.dp)) {
                                            GoogleCalendarEventCard(event, activeDay, zoneId)
                                        }
                                    }

                                    items(
                                        items = selectedDayTasks,
                                        key = { "inline_task_${activeDay}_${it.id}" }
                                    ) { task ->
                                        AntiMisclickTaskCard(
                                            scheduleNowMillis = scheduleNowMillis,
                                            task = task,
                                            isSelected = task.id == selectedTaskId,
                                            isListScrolling = drawerListState.isScrollInProgress,
                                            isDragging = false,
                                            dragOffsetY = 0f,
                                            location = locations[task.id],
                                            antiMisclickMode = antiMisclickMode,
                                            swipeActions = taskSwipeActions,
                                            onToggleComplete = onToggleTaskComplete,
                                            onDeleteTask = onDeleteTask,
                                            onSelectTask = onSelectTask,
                                            onOpenTaskActions = onOpenTaskActions,
                                            onTagClick = onSelectTag,
                                            modifier = Modifier.animateItem(placementSpec = ZeroMotion.IntOffsetSpring)
                                        )
                                    }

                                    if (selectedDayTasks.isEmpty() && googleCalendar.events.isEmpty() && googleCalendar.day != GoogleCalendarDay.Loading) {
                                        item(key = "inline_empty_$activeDay") {
                                            Text(
                                                text = stringResource(R.string.cal_day_empty),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.textMuted,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 14.dp)
                                            )
                                        }
                                    }
                                }

                                androidx.compose.animation.AnimatedVisibility(
                                    visible = canScrollMore,
                                    enter = fadeIn(),
                                    exit = fadeOut(),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(24.dp)
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color.Transparent, colors.surface)
                                                )
                                            ),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = colors.textMuted.copy(alpha = 0.72f),
                                            modifier = Modifier
                                                .padding(bottom = 2.dp)
                                                .size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekStripSection(
    selectedDate: LocalDate,
    today: LocalDate,
    tasksByDate: Map<LocalDate, List<TaskItem>>,
    onSelectDate: (LocalDate) -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val weekStart = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val days = remember(weekStart) { List(7) { offset -> weekStart.plusDays(offset.toLong()) } }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hairlineDividerBottom()
            .padding(horizontal = ZeroDimens.PaneGutter, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        days.forEachIndexed { idx, date ->
            val isSelected = date == selectedDate
            val isToday = date == today
            val incompleteCount = tasksByDate[date]?.count { !it.isCompleted } ?: 0

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(ZeroCardShape)
                    .background(if (isSelected) colors.accentSubtle else colors.surface)
                    .hairlineBorder(
                        shape = ZeroCardShape,
                        color = if (isSelected) colors.accent else colors.hairlineBorder
                    )
                    .clickable { onSelectDate(date) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(WEEKDAY_HEADER_RES[idx]),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) colors.accent else colors.textMuted
                )
                Text(
                    text = date.dayOfMonth.toString().padStart(2, '0'),
                    style = tabular.counter.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
                    color = when {
                        isSelected || isToday -> colors.accent
                        else -> colors.textPrimary
                    }
                )
                Text(
                    text = if (incompleteCount > 0) incompleteCount.toString().padStart(2, '0') else "—",
                    style = tabular.dateCompact,
                    color = if (incompleteCount > 0) colors.textSecondary else colors.textMuted
                )
            }
        }
    }
}

@Composable
private fun SelectedDayAgenda(
    calendar: @Composable () -> Unit,
    selectedDate: LocalDate,
    scheduleNowMillis: Long,
    tasks: List<TaskItem>,
    googleCalendar: GoogleCalendarConnection,
    zoneId: ZoneId,
    locations: Map<String, TaskCardLocation>,
    selectedTaskId: String?,
    antiMisclickMode: AntiMisclickMode,
    taskSwipeActions: TaskSwipeActions,
    onToggleTaskComplete: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    onSelectTask: (TaskItem) -> Unit,
    onOpenTaskActions: ((TaskItem) -> Unit)? = null,
    onSelectTag: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val activeLocale = LocalConfiguration.current.locales[0]
    val listState = key(selectedDate) { rememberLazyListState() }
    val dateLabel = remember(selectedDate, activeLocale) {
        ZeroDateFormatter.formatMonthDayWeekday(selectedDate, activeLocale)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        calendar()

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = ZeroDimens.PaneGutter, end = ZeroDimens.PaneGutter, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            item(key = "agenda_heading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = stringResource(
                            R.string.cal_pending_count,
                            tasks.count { !it.isCompleted }.toString().padStart(2, '0')
                        ),
                        style = tabular.dateCompact,
                        color = colors.accent
                    )
                }
            }
            if (googleCalendar.day !is GoogleCalendarDay.Ready) {
                item(key = "google_calendar_status") {
                    Box(modifier = Modifier.padding(bottom = 8.dp)) {
                        GoogleCalendarStatus(googleCalendar)
                    }
                }
            }

            items(items = googleCalendar.events, key = { "google_${it.occurrenceKey}" }) { event ->
                Box(modifier = Modifier.padding(bottom = 8.dp)) {
                    GoogleCalendarEventCard(event, selectedDate, zoneId)
                }
            }

            items(items = tasks, key = { it.id }) { task ->
                AntiMisclickTaskCard(
                    scheduleNowMillis = scheduleNowMillis,
                    task = task,
                    isSelected = task.id == selectedTaskId,
                    isListScrolling = listState.isScrollInProgress,
                    isDragging = false,
                    dragOffsetY = 0f,
                    location = locations[task.id],
                    antiMisclickMode = antiMisclickMode,
                    swipeActions = taskSwipeActions,
                    onToggleComplete = onToggleTaskComplete,
                    onDeleteTask = onDeleteTask,
                    onSelectTask = onSelectTask,
                    onOpenTaskActions = onOpenTaskActions,
                    onTagClick = onSelectTag,
                    modifier = Modifier.animateItem(placementSpec = ZeroMotion.IntOffsetSpring)
                )
            }

            if (tasks.isEmpty() && googleCalendar.events.isEmpty() && googleCalendar.day != GoogleCalendarDay.Loading) {
                item(key = "empty_agenda") {
                    Text(
                        text = stringResource(R.string.cal_day_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp)
                    )
                }
            }
        }
    }
}

private sealed interface TimedAgendaEntry {
    val startsAt: Long

    data class Task(val task: TaskItem, override val startsAt: Long) : TimedAgendaEntry
    data class Event(val event: GoogleCalendarEvent, override val startsAt: Long) : TimedAgendaEntry
    data class Plan(val task: TaskItem, override val startsAt: Long, val endsAt: Long) : TimedAgendaEntry
}

@Composable
private fun DayTimelineSection(
    selectedDate: LocalDate,
    scheduleNowMillis: Long,
    tasks: List<TaskItem>,
    allActiveTasks: List<TaskItem>,
    onPlanTask: (TaskItem, LocalDate?, Int?) -> Unit,
    googleCalendar: GoogleCalendarConnection,
    locations: Map<String, TaskCardLocation>,
    selectedTaskId: String?,
    antiMisclickMode: AntiMisclickMode,
    taskSwipeActions: TaskSwipeActions,
    zoneId: ZoneId,
    onSelectTask: (TaskItem) -> Unit,
    onOpenTaskActions: ((TaskItem) -> Unit)? = null,
    onToggleTaskComplete: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    onSelectTag: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val context = androidx.compose.ui.platform.LocalContext.current
    val listState = rememberLazyListState()
    var chosenHour by rememberSaveable(selectedDate) { mutableStateOf<Int?>(null) }
    var editingTaskId by rememberSaveable(selectedDate) { mutableStateOf<String?>(null) }
    chosenHour?.let { hour ->
        CalendarPlanPicker(
            allTasks = allActiveTasks,
            date = selectedDate,
            hour = hour,
            onSelect = onPlanTask,
            onDismiss = { chosenHour = null }
        )
    }
    allActiveTasks.firstOrNull { it.id == editingTaskId && !it.isCompleted }?.let { task ->
        TaskPlanDialog(
            initialDate = task.plannedDate?.let(LocalDate::parse) ?: selectedDate,
            initialStartMinute = task.plannedStartMinute,
            estimatedMinutes = task.estimatedMinutes,
            onSave = { date, minute ->
                onPlanTask(task, date, minute)
                editingTaskId = null
            },
            onClear = {
                onPlanTask(task, null, null)
                editingTaskId = null
            },
            onDismiss = { editingTaskId = null }
        )
    }
    val allDayTasks = remember(tasks, selectedDate, zoneId) {
        buildList {
            tasks.forEach { task ->
                val due = task.dueDate?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
                if (task.isAllDay && due == selectedDate) {
                    add(task to R.string.calendar_deadline_marker)
                }
                if (task.plannedDate == selectedDate.toString() && task.plannedStartMinute == null) {
                    add(task to R.string.calendar_plan_marker)
                }
            }
        }.groupBy({ it.first }, { it.second })
    }
    val allDayEvents = remember(googleCalendar.events) { googleCalendar.events.filter { it.isAllDay } }
    val timedEntriesByHour = remember(tasks, googleCalendar.events, selectedDate, zoneId) {
        val dayStart = ZeroDateFormatter.startOfDayMillis(selectedDate, zoneId)
        buildList<TimedAgendaEntry> {
            tasks.forEach { task ->
                val dueDate = task.dueDate
                if (!task.isAllDay && dueDate != null &&
                    Instant.ofEpochMilli(dueDate).atZone(zoneId).toLocalDate() == selectedDate
                ) {
                    add(TimedAgendaEntry.Task(task, dueDate))
                }
                val startMinute = task.plannedStartMinute
                if (task.plannedDate == selectedDate.toString() && startMinute != null) {
                    val start = selectedDate.atTime(startMinute / 60, startMinute % 60).atZone(zoneId)
                    val minutes = task.estimatedMinutes ?: com.zero.todo.domain.model.EffortTier.DEFAULT_UNSET_MINUTES
                    add(TimedAgendaEntry.Plan(
                        task, start.toInstant().toEpochMilli(), start.plusMinutes(minutes.toLong()).toInstant().toEpochMilli()
                    ))
                }
            }
            googleCalendar.events.filterNot { it.isAllDay }.forEach { event ->
                add(TimedAgendaEntry.Event(event, maxOf(event.beginsAt, dayStart)))
            }
        }.sortedBy { it.startsAt }.groupBy { Instant.ofEpochMilli(it.startsAt).atZone(zoneId).hour }
    }
    val locale = LocalConfiguration.current.locales[0]
    val timeFormatter = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = ZeroDimens.PaneGutter, end = ZeroDimens.PaneGutter, top = 10.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (googleCalendar.day !is GoogleCalendarDay.Ready) {
            item(key = "google_calendar_status") { GoogleCalendarStatus(googleCalendar) }
        }

        // Lightweight All-Day tray (uses AntiMisclickTaskCard — no fragile single-tap complete!)
        item(key = "all_day_tray") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ZeroCardShape)
                    .background(colors.surface)
                    .hairlineBorder(shape = ZeroCardShape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.cal_all_day_header),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted
                    )
                    Text(
                        text = (allDayTasks.size + allDayEvents.size).toString().padStart(2, '0'),
                        style = tabular.counter,
                        color = colors.accent
                    )
                }
                if (allDayTasks.isEmpty() && allDayEvents.isEmpty()) {
                    Text(
                        text = stringResource(R.string.cal_all_day_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted
                    )
                } else {
                    allDayEvents.forEach { event -> GoogleCalendarEventCard(event, selectedDate, zoneId) }
                    allDayTasks.forEach { (task, marker) ->
                        Column {
                            Text(
                                marker.joinToString(" · ") { context.getString(it) },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                            AntiMisclickTaskCard(
                                scheduleNowMillis = scheduleNowMillis,
                                showPlanLabel = false,
                                task = task,
                                isSelected = task.id == selectedTaskId,
                                isListScrolling = listState.isScrollInProgress,
                                isDragging = false,
                                dragOffsetY = 0f,
                                location = locations[task.id],
                                antiMisclickMode = antiMisclickMode,
                                swipeActions = taskSwipeActions,
                                onToggleComplete = onToggleTaskComplete,
                                onDeleteTask = onDeleteTask,
                                onSelectTask = onSelectTask,
                                onOpenTaskActions = onOpenTaskActions,
                                onTagClick = onSelectTag,
                            )
                        }
                    }
                }
            }
        }

        // 24-hour tabular timeline
        items((0..23).toList(), key = { hour -> "hour_$hour" }) { hour ->
            val hourEntries = timedEntriesByHour[hour].orEmpty()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .hairlineDividerTop()
                    .then(
                        if (hourEntries.isEmpty()) {
                            Modifier.heightIn(min = 44.dp).clickable(
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.calendar_plan_empty_hour)
                            ) { chosenHour = hour }
                        } else {
                            Modifier
                        }
                    )
                    .padding(top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "${hour.toString().padStart(2, '0')}:00",
                    style = tabular.timestamp,
                    color = if (hourEntries.isNotEmpty()) colors.accent else colors.textMuted,
                    modifier = Modifier.width(52.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (hourEntries.isEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        IconButton(onClick = { chosenHour = hour }, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Rounded.Add, stringResource(R.string.calendar_plan_empty_hour), tint = colors.accent)
                        }
                        hourEntries.forEach { entry ->
                            when (entry) {
                                is TimedAgendaEntry.Event -> GoogleCalendarEventCard(entry.event, selectedDate, zoneId)
                                is TimedAgendaEntry.Plan -> TimedTaskRow(
                                    task = entry.task,
                                    selected = entry.task.id == selectedTaskId,
                                    timeText = stringResource(
                                        R.string.plan_time_range,
                                        Instant.ofEpochMilli(entry.startsAt).atZone(zoneId).format(timeFormatter),
                                        Instant.ofEpochMilli(entry.endsAt).atZone(zoneId).format(timeFormatter)
                                    ),
                                    kindLabel = stringResource(R.string.calendar_plan_marker),
                                    onClick = { onSelectTask(entry.task) },
                                    onLongClick = onOpenTaskActions?.let { open -> { open(entry.task) } },
                                    onEditPlan = if (entry.task.isCompleted) null else {
                                        { editingTaskId = entry.task.id }
                                    },
                                    onShiftPlan = entry.task.plannedStartMinute?.takeIf { !entry.task.isCompleted }?.let { startMinute ->
                                        { delta ->
                                            onPlanTask(entry.task, selectedDate, (startMinute + delta).coerceIn(0, 23 * 60 + 45))
                                        }
                                    }
                                )
                                is TimedAgendaEntry.Task -> TimedTaskRow(
                                    task = entry.task,
                                    selected = entry.task.id == selectedTaskId,
                                    timeText = Instant.ofEpochMilli(entry.startsAt).atZone(zoneId).format(timeFormatter),
                                    kindLabel = stringResource(R.string.calendar_deadline_marker),
                                    onClick = { onSelectTask(entry.task) },
                                    onLongClick = onOpenTaskActions?.let { open -> { open(entry.task) } }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimedTaskRow(
    task: TaskItem,
    selected: Boolean,
    timeText: String,
    kindLabel: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onEditPlan: (() -> Unit)? = null,
    onShiftPlan: ((Int) -> Unit)? = null
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ZeroSmallShape)
            .background(if (selected) colors.accentSubtle else colors.surface)
            .hairlineBorder(shape = ZeroSmallShape, color = if (selected) colors.accent else colors.hairlineBorder)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(R.string.cd_task_actions)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column {
            Text(text = kindLabel, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            Text(text = timeText, style = ZeroTheme.tabularTypography.dateCompact, color = colors.accent)
        }
        TaskSharingMark(task.id)
        Text(
            text = task.title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (task.isCompleted) colors.textMuted else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (onShiftPlan != null) {
            IconButton(onClick = { onShiftPlan(-30) }, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.calendar_shift_earlier),
                    tint = colors.textSecondary
                )
            }
            IconButton(onClick = { onShiftPlan(30) }, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.calendar_shift_later),
                    tint = colors.textSecondary
                )
            }
        }
        if (onEditPlan != null) {
            IconButton(onClick = onEditPlan, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.calendar_edit_plan),
                    tint = colors.accent
                )
            }
        }
    }
}
