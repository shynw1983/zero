package com.zero.todo.feature.tasklist

import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.common.RecurrenceRule
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.common.TaskSchedule
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroDimens
import com.zero.todo.core.designsystem.ZeroMotion
import com.zero.todo.core.designsystem.ZeroPriorityBadge
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerBottom
import com.zero.todo.core.designsystem.parseFolderColorHex
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.domain.model.AntiMisclickMode
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskSwipeAction
import com.zero.todo.domain.model.TaskSwipeActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private const val HOLD_TO_COMPLETE_DURATION_MS = 300
private const val SWIPE_POST_THRESHOLD_DAMPING = 0.35f

/**
 * ZERO's Anti-Misclick Task Card:
 * - Strict 3-zone hitbox isolation:
 *   - Left 48.dp: Complete action zone (0.3s short-press with radial fill animation)
 *   - Center: Tap for task details or long-press to reorder in manual lists
 *   - Right 48.dp: Dedicated drag handle for vertical reordering
 * - Scroll Lock: Disables checkbox hold & swipe gestures while `isListScrolling == true`
 * - Configurable swipe actions: Left or right drag >= 30% width with spring resistance
 *   and crisp haptic snap
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun AntiMisclickTaskCard(
    task: TaskItem,
    isSelected: Boolean,
    scheduleNowMillis: Long = System.currentTimeMillis(),
    showPlanLabel: Boolean = true,
    isListScrolling: Boolean,
    isDragging: Boolean,
    dragOffsetY: Float,
    location: TaskCardLocation? = null,
    antiMisclickMode: AntiMisclickMode = AntiMisclickMode.BOTH,
    swipeActions: TaskSwipeActions,
    onToggleComplete: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    indentParentId: String? = null,
    onIndent: (TaskItem, String) -> Unit = { _, _ -> },
    onOutdent: ((TaskItem) -> Unit)? = null,
    onSelectTask: (TaskItem) -> Unit,
    onOpenTaskActions: ((TaskItem) -> Unit)? = null,
    onTagClick: ((tagId: String) -> Unit)? = null,
    onEditProjectMonth: ((TaskItem) -> Unit)? = null,
    reorderEnabled: Boolean = false,
    onReorderDragStart: () -> Unit = {},
    onReorderDragDelta: (Float) -> Unit = {},
    onReorderDragEnd: () -> Unit = {},
    onReorderDragCancel: () -> Unit = {},
    searchQuery: String = "",
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()
    val scope = rememberCoroutineScope()
    val projectMonth = task.rootProjectStartMonth

    val currentTask by rememberUpdatedState(task)
    val scrollingLocked by rememberUpdatedState(isListScrolling)
    val reorderInProgress by rememberUpdatedState(isDragging)
    val currentMode by rememberUpdatedState(antiMisclickMode)
    val currentHaptics by rememberUpdatedState(haptics)
    val toggleCompleteCallback by rememberUpdatedState(onToggleComplete)
    val deleteTaskCallback by rememberUpdatedState(onDeleteTask)
    val indentCallback by rememberUpdatedState(onIndent)
    val outdentCallback by rememberUpdatedState(onOutdent)
    val reorderStart by rememberUpdatedState(onReorderDragStart)
    val reorderDelta by rememberUpdatedState(onReorderDragDelta)
    val reorderEnd by rememberUpdatedState(onReorderDragEnd)
    val reorderCancel by rememberUpdatedState(onReorderDragCancel)

    var cardWidthPx by remember { mutableFloatStateOf(0f) }
    var swipeOffsetX by remember(task.id) { mutableFloatStateOf(0f) }
    val holdProgress = remember(task.id) { Animatable(0f) }
    var holdTriggered by remember(task.id) { mutableStateOf(false) }

    val priorityColor = when (task.priority) {
        TaskPriority.URGENT -> colors.priorityUrgent
        TaskPriority.HIGH -> colors.priorityHigh
        TaskPriority.MEDIUM -> colors.priorityMedium
        TaskPriority.NONE -> colors.textMuted
    }
    val isReadOnly = task.id in LocalReadOnlyTaskIds.current

    val swipeAction = swipeActions.actionForOffset(swipeOffsetX)
    val canIndent = indentParentId != null && !isReadOnly
    val canOutdent = task.parentTaskId != null && onOutdent != null && !isReadOnly
    val stage = taskCardSwipeStage(swipeOffsetX, cardWidthPx, canIndent, canOutdent)
    val showIndent = canIndent && swipeOffsetX > 0f && stage != TaskCardSwipeStage.FULL
    val showOutdent = canOutdent && swipeOffsetX < 0f && stage != TaskCardSwipeStage.FULL
    val swipeRatio = if (cardWidthPx > 0f) {
        (abs(swipeOffsetX) / (cardWidthPx * FULL_TASK_SWIPE_FRACTION)).coerceIn(0f, 1f)
    } else {
        0f
    }
    val swipeArmedVisual = stage != TaskCardSwipeStage.BELOW_THRESHOLD
    val swipeModifier = if (!isReadOnly && antiMisclickMode.allowSwipe && (swipeActions.hasEnabledAction || canIndent || canOutdent)) {
        Modifier.pointerInput(task.id, swipeActions, indentParentId, canOutdent) {
            fun canStart(offset: Float) = swipeActions.actionForOffset(offset) != TaskSwipeAction.NONE ||
                (canIndent && offset > 0f) || (canOutdent && offset < 0f)

            var settleJob: Job? = null
            try {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    holdTriggered = false
                    if (scrollingLocked || reorderInProgress || cardWidthPx <= 0f) return@awaitEachGesture

                    var overSlop = 0f
                    val firstDrag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, distance ->
                        if (!scrollingLocked && !reorderInProgress && !holdTriggered && canStart(distance)) {
                            change.consume()
                            overSlop = distance
                        }
                    } ?: return@awaitEachGesture

                    settleJob?.cancel()
                    swipeOffsetX = 0f
                    var rawDrag = 0f
                    var swipeInterrupted = false

                    fun dragBy(distance: Float) {
                        rawDrag += distance
                        val threshold = cardWidthPx * FULL_TASK_SWIPE_FRACTION
                        val previousStage = taskCardSwipeStage(swipeOffsetX, cardWidthPx, canIndent, canOutdent)
                        val absRaw = abs(rawDrag)
                        swipeOffsetX = when {
                            !canStart(rawDrag) -> 0f
                            absRaw <= threshold -> rawDrag
                            else -> sign(rawDrag) * (threshold + (absRaw - threshold) * SWIPE_POST_THRESHOLD_DAMPING)
                                .coerceAtMost(cardWidthPx * 0.48f)
                        }
                        val nextStage = taskCardSwipeStage(swipeOffsetX, cardWidthPx, canIndent, canOutdent)
                        if (nextStage != previousStage && nextStage != TaskCardSwipeStage.BELOW_THRESHOLD &&
                            (nextStage != TaskCardSwipeStage.FULL || swipeActions.actionForOffset(rawDrag) != TaskSwipeAction.NONE)
                        ) currentHaptics.reorderTick()
                    }

                    dragBy(overSlop)
                    val released = horizontalDrag(firstDrag.id) { change ->
                        val distance = change.positionChange().x
                        change.consume()
                        swipeInterrupted = swipeInterrupted || scrollingLocked || reorderInProgress || holdTriggered
                        if (!swipeInterrupted) dragBy(distance)
                    }

                    if (released && !swipeInterrupted && !scrollingLocked && !reorderInProgress && !holdTriggered) {
                        when (taskCardSwipeStage(swipeOffsetX, cardWidthPx, canIndent, canOutdent)) {
                            TaskCardSwipeStage.INDENT -> indentParentId?.let { indentCallback(currentTask, it) }
                            TaskCardSwipeStage.OUTDENT -> outdentCallback?.invoke(currentTask)
                            TaskCardSwipeStage.FULL -> when (swipeActions.actionForOffset(swipeOffsetX)) {
                                TaskSwipeAction.COMPLETE -> {
                                    currentHaptics.taskComplete()
                                    toggleCompleteCallback(currentTask)
                                }
                                TaskSwipeAction.DELETE -> {
                                    currentHaptics.heavyClick()
                                    deleteTaskCallback(currentTask)
                                }
                                TaskSwipeAction.NONE -> Unit
                            }
                            TaskCardSwipeStage.BELOW_THRESHOLD -> Unit
                        }
                    }

                    settleJob = scope.launch {
                        animate(swipeOffsetX, 0f, animationSpec = ZeroMotion.FloatSpring) { value, _ ->
                            swipeOffsetX = value
                        }
                    }
                }
            } finally {
                settleJob?.cancel()
                swipeOffsetX = 0f
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .offset { IntOffset(0, dragOffsetY.roundToInt()) }
            .onSizeChanged { cardWidthPx = it.width.toFloat() }
            .clip(ZeroCardShape)
    ) {
        if ((showIndent || showOutdent || swipeAction != TaskSwipeAction.NONE) && abs(swipeOffsetX) > 1f) {
            val deleting = !showIndent && !showOutdent && swipeAction == TaskSwipeAction.DELETE
            val actionColor = if (deleting) colors.priorityUrgent else colors.accent
            val actionBackground = if (deleting) actionColor.copy(alpha = 0.14f) else colors.accentSubtle
            val contentColor = if (swipeArmedVisual || deleting) actionColor else colors.textSecondary
            val revealWidth = with(LocalDensity.current) { abs(swipeOffsetX).toDp() }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(if (swipeArmedVisual) actionBackground else colors.surfaceElevated)
                    .hairlineBorder(
                        shape = ZeroCardShape,
                        color = if (swipeArmedVisual) actionColor else colors.hairlineBorder
                    ),
                contentAlignment = if (swipeOffsetX > 0f) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight
            ) {
                Column(
                    modifier = Modifier.width(revealWidth).padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = when {
                            deleting -> Icons.Rounded.DeleteOutline
                            showIndent -> Icons.Rounded.SubdirectoryArrowRight
                            showOutdent -> Icons.AutoMirrored.Rounded.KeyboardArrowLeft
                            task.isCompleted -> Icons.AutoMirrored.Rounded.Undo
                            else -> Icons.Rounded.Check
                        },
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = when {
                            !swipeArmedVisual -> stringResource(R.string.swipe_progress, (swipeRatio * 100).roundToInt())
                            deleting -> stringResource(R.string.swipe_release_delete)
                            showIndent -> stringResource(R.string.swipe_indent_task)
                            showOutdent -> stringResource(R.string.swipe_outdent_task)
                            task.isCompleted -> stringResource(R.string.swipe_release_restore)
                            else -> stringResource(R.string.swipe_release_complete)
                        },
                        style = tabular.dateCompact,
                        color = contentColor,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
            }
        }

        // Foreground Row Surface (open-canvas hairlines by default; elevated surface when selected/dragging)
        val borderColor by animateColorAsState(
            targetValue = when {
                isDragging -> colors.accent
                isSelected -> colors.hairlineBorder
                else -> Color.Transparent
            },
            animationSpec = ZeroMotion.ColorSpring,
            label = "task_card_border"
        )
        val surfaceColor by animateColorAsState(
            targetValue = when {
                isDragging -> colors.surfaceElevated
                isSelected -> colors.surfaceElevated
                else -> Color.Transparent
            },
            animationSpec = ZeroMotion.ColorSpring,
            label = "task_card_surface"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .absoluteOffset { IntOffset(swipeOffsetX.roundToInt(), 0) }
                .then(
                    if (isSelected || isDragging) {
                        Modifier
                            .clip(ZeroCardShape)
                            .background(surfaceColor)
                            .hairlineBorder(shape = ZeroCardShape, color = borderColor)
                    } else {
                        Modifier
                            .background(surfaceColor)
                            .hairlineDividerBottom(
                                startIndent = ZeroDimens.CompleteHitboxWidth,
                                color = colors.hairlineBorder.copy(alpha = if (colors.isDark) 0.55f else 0.78f)
                            )
                    }
                )
                .then(swipeModifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val completeLabel = stringResource(if (task.isCompleted) R.string.cd_reopen_task else R.string.cd_complete_task)
            var completionFocused by remember(task.id) { mutableStateOf(false) }
            fun activateCompletion(): Boolean {
                if (isReadOnly || scrollingLocked || reorderInProgress) return false
                toggleCompleteCallback(currentTask)
                return true
            }
            // ZONE 1: Left 48.dp Complete Action Zone (0.3s short press with radial fill)
            Box(
                modifier = Modifier
                    .width(ZeroDimens.CompleteHitboxWidth)
                    .height(56.dp)
                    .semantics {
                        contentDescription = task.title
                        role = Role.Checkbox
                        toggleableState = ToggleableState(task.isCompleted)
                        onClick(label = completeLabel, action = ::activateCompletion)
                    }
                    .onFocusChanged { completionFocused = it.isFocused }
                    .onKeyEvent { event ->
                        if (isReadOnly || (event.key != Key.Enter && event.key != Key.NumPadEnter &&
                            event.key != Key.Spacebar && event.key != Key.DirectionCenter)
                        ) return@onKeyEvent false
                        if (event.type == KeyEventType.KeyUp) activateCompletion()
                        true
                    }
                    .focusable()
                    .then(if (completionFocused) Modifier.hairlineBorder(ZeroSmallShape, colors.accent) else Modifier)
                    .pointerInput(task.id, isReadOnly) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            if (isReadOnly || scrollingLocked || !currentMode.allowHoldConfirm) {
                                waitForUpOrCancellation()
                                return@awaitEachGesture
                            }

                            var completed = false
                            val fillJob = scope.launch {
                                holdProgress.snapTo(0f)
                                holdProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = HOLD_TO_COMPLETE_DURATION_MS,
                                        easing = LinearEasing
                                    )
                                )
                                if (!scrollingLocked) {
                                    completed = true
                                    holdTriggered = true
                                    currentHaptics.taskComplete()
                                    toggleCompleteCallback(currentTask)
                                }
                            }

                            try {
                                waitForUpOrCancellation()
                            } finally {
                                if (!completed) {
                                    fillJob.cancel(CancellationException("Released before 300ms"))
                                }
                                scope.launch {
                                    holdProgress.animateTo(0f, animationSpec = ZeroMotion.FloatSpring)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                RadialHoldCheckbox(
                    isCompleted = task.isCompleted,
                    holdProgress = holdProgress.value,
                    ringColor = if (task.priority == TaskPriority.NONE) colors.textMuted else priorityColor,
                    showPriorityDot = !task.isCompleted && task.priority != TaskPriority.NONE,
                    accentColor = colors.accent,
                    checkIconColor = colors.onAccent
                )
            }

            // ZONE 2: Center Detail Tap Zone
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(if (reorderEnabled) Modifier.pointerInput(task.id) {
                        try {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    currentHaptics.reorderTick()
                                    reorderStart()
                                },
                                onDragEnd = { reorderEnd() },
                                onDragCancel = { reorderCancel() },
                                onDrag = { change, amount ->
                                    change.consume()
                                    reorderDelta(amount.y)
                                }
                            )
                        } finally {
                            reorderCancel()
                        }
                    } else Modifier)
                    .then(
                        if (onOpenTaskActions != null && !reorderEnabled) {
                            Modifier.combinedClickable(
                                enabled = !isListScrolling,
                                onClick = { onSelectTask(task) },
                                onLongClickLabel = stringResource(R.string.cd_task_actions),
                                onLongClick = {
                                    haptics.reorderTick()
                                    onOpenTaskActions(task)
                                }
                            )
                        } else {
                            Modifier.clickable(enabled = !isListScrolling) {
                                if (!reorderInProgress) onSelectTask(task)
                            }
                        }
                    )
                    .padding(
                        vertical = if (projectMonth != null && onEditProjectMonth != null) 6.dp else 12.dp,
                        horizontal = 4.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (projectMonth != null && onEditProjectMonth != null) {
                    TaskCardTitleWithProjectMonth(
                        task = task,
                        month = projectMonth,
                        enabled = !isListScrolling && !isDragging,
                        onEdit = {
                            haptics.reorderTick()
                            onEditProjectMonth(task)
                        }
                    )
                } else {
                    TaskCardTitle(task)
                }

                if (showPlanLabel && task.plannedDate != null) {
                    val locale = LocalConfiguration.current.locales[0]
                    val day = ZeroDateFormatter.formatMonthDayWeekday(
                        java.time.LocalDate.parse(task.plannedDate), locale
                    )
                    val label = task.plannedStartMinute?.let { minute ->
                        val time = java.time.LocalTime.of(minute / 60, minute % 60).format(
                            java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT)
                                .withLocale(locale)
                        )
                        stringResource(R.string.plan_date_and_time, day, time)
                    } ?: day
                    Text(
                        text = stringResource(R.string.quick_plan_date, label),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (task.isCompleted) colors.textMuted else colors.accent
                    )
                }

                val searchSnippet = remember(task, searchQuery) {
                    val q = searchQuery.trim().lowercase()
                    if (q.isEmpty() || task.title.lowercase().contains(q)) {
                        null
                    } else {
                        val candidateLines = buildList {
                            task.firstStep?.takeIf { it.isNotBlank() }?.let(::add)
                            addAll(task.description.lines().filter { it.isNotBlank() })
                            task.assigneeName?.takeIf { it.isNotBlank() }?.let { add("@$it") }
                        }
                        candidateLines.firstOrNull { it.lowercase().contains(q) }?.trim()
                    }
                }
                if (!searchSnippet.isNullOrBlank()) {
                    Text(
                        text = searchSnippet,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val parsedRecurrence = remember(task.recurrenceRule) { RecurrenceRule.parse(task.recurrenceRule) }
                val hasMetadata = task.dueDate != null ||
                    parsedRecurrence != null ||
                    task.priority != TaskPriority.NONE ||
                    location != null ||
                    task.tags.isNotEmpty() ||
                    !task.assigneeName.isNullOrBlank() ||
                    isReadOnly

                if (hasMetadata) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val aligned = Modifier.align(Alignment.CenterVertically)
                        if (task.priority != TaskPriority.NONE) {
                            ZeroPriorityBadge(
                                priority = task.priority,
                                color = priorityColor,
                                modifier = aligned
                            )
                        }

                        if (task.dueDate != null) {
                            val activeLocale = LocalConfiguration.current.locales[0]
                            val overdue = remember(task, scheduleNowMillis) {
                                TaskSchedule(scheduleNowMillis).isOverdue(task)
                            }
                            Text(
                                text = ZeroDateFormatter.formatDueDate(
                                    dueDateMillis = task.dueDate,
                                    isAllDay = task.isAllDay,
                                    locale = activeLocale
                                ),
                                style = tabular.dateCompact,
                                modifier = aligned,
                                color = if (overdue) colors.priorityUrgent else colors.textSecondary
                            )
                        }

                        if (parsedRecurrence != null) {
                            val activeLocale = LocalConfiguration.current.locales[0]
                            Icon(
                                imageVector = Icons.Rounded.Repeat,
                                contentDescription = parsedRecurrence.toDisplayLabel(activeLocale),
                                tint = if (task.isCompleted) colors.textMuted else colors.textSecondary,
                                modifier = aligned.size(12.dp)
                            )
                        }

                        if (task.reminderAt != null && !task.isCompleted) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = aligned.size(12.dp)
                            )
                        }

                        task.assigneeName?.takeIf { it.isNotBlank() }?.let { assignee ->
                            Text(
                                text = "@$assignee",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent,
                                modifier = aligned
                            )
                        }
                        if (isReadOnly) {
                            Text(
                                text = stringResource(R.string.cloud_viewer),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                modifier = aligned
                            )
                        }

                        location?.project?.let { title ->
                            TaskLocationBadge(title, isProject = true, modifier = aligned)
                        }
                        location?.folder?.let { folder ->
                            TaskLocationBadge(folder.leaf, isProject = false, modifier = aligned,
                                prefix = folder.prefix, colorHex = folder.colorHex)
                        }

                        task.tags.take(2).forEach { tag ->
                            Text(
                                text = "#${tag.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                modifier = aligned
                                    .clip(ZeroSmallShape)
                                    .background(colors.surfaceElevated)
                                    .then(
                                        if (onTagClick != null) {
                                            Modifier.clickable { onTagClick(tag.id) }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            if (reorderEnabled) {
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .height(56.dp)
                        .pointerInput(task.id) {
                            try {
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        currentHaptics.reorderTick()
                                        reorderStart()
                                    },
                                    onDragEnd = { reorderEnd() },
                                    onDragCancel = { reorderCancel() },
                                    onVerticalDrag = { change, amount ->
                                        change.consume()
                                        reorderDelta(amount)
                                    }
                                )
                            } finally {
                                reorderCancel()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = stringResource(R.string.cd_drag_reorder),
                        tint = if (isDragging) colors.accent else colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskLocationBadge(
    name: String,
    isProject: Boolean,
    modifier: Modifier,
    prefix: String? = null,
    colorHex: String? = null
) {
    val colors = ZeroTheme.colors
    val description = stringResource(if (isProject) R.string.task_card_project else R.string.task_card_folder,
        prefix.orEmpty() + name)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            if (isProject) ImageVector.vectorResource(R.drawable.ic_task_project_branch) else Icons.Outlined.Folder,
            contentDescription = null,
            tint = parseFolderColorHex(colorHex) ?: colors.textMuted,
            modifier = Modifier.size(13.dp)
        )
        val label = buildAnnotatedString {
            withStyle(SpanStyle(color = colors.textMuted.copy(alpha = 0.65f))) { append(prefix.orEmpty()) }
            append(name)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TaskCardTitle(task: TaskItem, modifier: Modifier = Modifier) {
    val colors = ZeroTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TaskSharingMark(task.id)
        Text(
            text = task.title,
            style = MaterialTheme.typography.bodyLarge.copy(
                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
            ),
            color = if (task.isCompleted) colors.textMuted else colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).testTag("task-card-title")
        )
    }
}

@Composable
internal fun TaskCardTitleWithProjectMonth(
    task: TaskItem,
    month: YearMonth,
    enabled: Boolean,
    onEdit: () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 156.dp * fontScale.coerceAtLeast(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TaskCardTitle(task, Modifier.weight(1f))
                ProjectMonthBadge(month, enabled, onEdit)
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                TaskCardTitle(task)
                ProjectMonthBadge(month, enabled, onEdit, Modifier.align(Alignment.End))
            }
        }
    }
}

@Composable
private fun ProjectMonthBadge(
    month: YearMonth,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = ZeroDateFormatter.formatProjectMonth(month, LocalConfiguration.current.locales[0])
    val description = stringResource(R.string.project_month_value, label)
    Box(
        modifier = modifier
            .widthIn(min = 44.dp)
            .heightIn(min = 44.dp)
            .clip(ZeroSmallShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Text(
            text = label,
            style = ZeroTheme.tabularTypography.dateCompact,
            color = ZeroTheme.colors.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun RadialHoldCheckbox(
    isCompleted: Boolean,
    holdProgress: Float,
    ringColor: Color,
    showPriorityDot: Boolean = false,
    accentColor: Color,
    checkIconColor: Color
) {
    Box(
        modifier = Modifier.size(22.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val strokePx = 1.5.dp.toPx()
            val inset = strokePx / 2f
            val diameter = size.minDimension - strokePx

            if (isCompleted) {
                drawCircle(
                    color = accentColor,
                    radius = size.minDimension / 2f
                )
            } else {
                // Base hairline ring
                drawCircle(
                    color = if (showPriorityDot) ringColor.copy(alpha = 0.45f) else ringColor,
                    radius = diameter / 2f,
                    style = Stroke(width = strokePx)
                )
                if (showPriorityDot && holdProgress == 0f) {
                    drawCircle(
                        color = ringColor,
                        radius = 3.2.dp.toPx()
                    )
                }
            }

            // Radial fill arc while holding 0.3s
            if (holdProgress > 0f) {
                if (!isCompleted) {
                    drawCircle(
                        color = accentColor.copy(alpha = 0.20f * holdProgress),
                        radius = (diameter / 2f) * holdProgress
                    )
                }
                drawArc(
                    color = accentColor,
                    startAngle = -90f,
                    sweepAngle = 360f * holdProgress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(diameter, diameter),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        if (isCompleted) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.action_completed),
                tint = checkIconColor,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}
