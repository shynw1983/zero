package com.zero.todo.feature.triage

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import com.zero.todo.core.designsystem.ZeroActionPill
import com.zero.todo.core.designsystem.ZeroActionPillStyle
import com.zero.todo.core.designsystem.ZeroDimens
import androidx.compose.material3.*
import androidx.compose.material.icons.rounded.SkipNext
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroCapsuleShape
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroMotion
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerBottom
import com.zero.todo.core.designsystem.parseFolderColorHex
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.domain.model.Folder
import com.zero.todo.domain.model.FolderBadgeDisplay
import com.zero.todo.domain.model.FolderNode
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.feature.folder.FolderPickerDialog
import com.zero.todo.feature.tasklist.UndoBannerState
import com.zero.todo.feature.tasklist.UndoCapsule
import com.zero.todo.feature.tasklist.UndoType
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * ZERO 2.0 Lightning Triage Deck ("30 秒闪电清仓"):
 * Turns overwhelming Inbox & Overdue piles into a calm, 1-card-at-a-time thumb deck:
 * - Swipe UP / Tap "Today" -> Put on Today's Runway
 * - Swipe RIGHT / Tap "Tomorrow" -> Defer cleanly to Tomorrow
 * - Swipe LEFT / Tap "Let Go" -> Guilt-free discard to Trash
 * - Tap any Folder pill below -> File directly into that folder
 * - Tap "Skip for now" -> Continue with the next card in this session
 */
@Composable
fun TriageDeckOverlay(
    queue: List<TaskItem>,
    hasRemainingTasks: Boolean,
    currentDate: LocalDate,
    isFiling: Boolean,
    filingFailed: Boolean,
    quickFolders: List<Folder>,
    folderTree: List<FolderNode>,
    folderColorHexById: Map<String, String>,
    folderFullPathById: Map<String, String>,
    undoBanner: UndoBannerState?,
    onUndo: (UndoBannerState) -> Unit,
    onUndoTimeout: (Long) -> Unit,
    folderBadgeById: Map<String, FolderBadgeDisplay> = emptyMap(),
    onScheduleToday: (TaskItem) -> Unit,
    onDeferTomorrow: (TaskItem) -> Unit,
    onChangeDeadline: (TaskItem, LocalDate) -> Unit,
    onMoveToFolder: (TaskItem, String?) -> Unit,
    onSkip: (TaskItem) -> Unit,
    onDiscardTask: (TaskItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onDismiss)

    val currentTask = queue.firstOrNull()
    var openFolderPicker by rememberSaveable(currentTask?.id) { mutableStateOf(false) }
    var latestDiscardedTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    val offsetX = remember(currentTask?.id) { Animatable(0f) }
    val offsetY = remember(currentTask?.id) { Animatable(0f) }

    val latestScheduleToday by rememberUpdatedState(onScheduleToday)
    val latestDeferTomorrow by rememberUpdatedState(onDeferTomorrow)
    val latestSkip by rememberUpdatedState(onSkip)
    var more by remember(currentTask?.id) { mutableStateOf(false) }
    val latestDiscard by rememberUpdatedState<(TaskItem) -> Unit> { task ->
        latestDiscardedTaskId = task.id
        onDiscardTask(task)
    }

    if (openFolderPicker && currentTask != null) {
        FolderPickerDialog(
            folderTree = folderTree,
            currentFolderId = currentTask.folderId,
            folderColorHexById = folderColorHexById,
            folderFullPathById = folderFullPathById,
            onSelectFolder = { folderId ->
                openFolderPicker = false
                onMoveToFolder(currentTask, folderId)
            },
            onDismiss = { openFolderPicker = false }
        )
    }

    LaunchedEffect(currentTask?.id, isFiling) {
        offsetX.snapTo(0f)
        offsetY.snapTo(0f)
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = colors.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .hairlineDividerBottom()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                    )
                    Text(
                        text = stringResource(R.string.triage_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    Text(
                        text = queue.size.toString().padStart(2, '0'),
                        style = tabular.counter,
                        color = colors.accent
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .hairlineBorder(shape = CircleShape, color = colors.hairlineBorder.copy(alpha = 0.75f))
                        .clickable {
                            haptics.reorderTick()
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (currentTask == null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .clip(ZeroCardShape)
                            .background(colors.surface)
                            .hairlineBorder(shape = ZeroCardShape)
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "00",
                            style = tabular.timerHero,
                            color = colors.accent
                        )
                        Text(
                            text = if (hasRemainingTasks) {
                                stringResource(R.string.triage_session_done_title)
                            } else {
                                stringResource(R.string.triage_all_clear_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (hasRemainingTasks) {
                                stringResource(R.string.triage_session_done_desc)
                            } else {
                                stringResource(R.string.triage_all_clear_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .clip(ZeroCapsuleShape)
                                .background(colors.accent)
                                .clickable {
                                    haptics.confirm()
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(
                                    if (hasRemainingTasks) R.string.action_close else R.string.triage_enter_now
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onAccent
                            )
                        }
                    }
                }
            } else {
                // Live Gesture Hint Banner
                val activeGestureLabel = when {
                    filingFailed -> stringResource(R.string.triage_file_failed) to colors.priorityUrgent
                    offsetY.value < -110f && abs(offsetY.value) > abs(offsetX.value) ->
                        stringResource(R.string.triage_action_today) to colors.accent
                    offsetX.value > 110f ->
                        stringResource(R.string.triage_action_tomorrow) to colors.priorityHigh
                    offsetX.value < -110f ->
                        stringResource(R.string.triage_action_skip) to colors.textSecondary
                    else -> stringResource(R.string.triage_gesture_hint) to colors.textMuted
                }

                Text(
                    text = activeGestureLabel.first,
                    style = MaterialTheme.typography.labelMedium,
                    color = activeGestureLabel.second,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 6.dp)
                )

                // Draggable Triage Card
                val triageCardShape = RoundedCornerShape(20.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .padding(horizontal = ZeroDimens.PaneGutter, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (queue.size > 1) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .height(28.dp)
                                .align(Alignment.BottomCenter)
                                .offset(y = (-8).dp)
                                .clip(triageCardShape)
                                .background(colors.surface.copy(alpha = 0.45f))
                                .hairlineBorder(shape = triageCardShape, color = colors.hairlineBorder.copy(alpha = 0.45f))
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
                            .graphicsLayer {
                                rotationZ = (offsetX.value / 35f).coerceIn(-8f, 8f)
                            }
                            .clip(triageCardShape)
                            .background(colors.surface)
                            .hairlineBorder(
                                shape = triageCardShape,
                                color = if (abs(offsetX.value) > 110f || offsetY.value < -110f) {
                                    activeGestureLabel.second
                                } else {
                                    colors.hairlineBorder.copy(alpha = 0.8f)
                                }
                            )
                            .pointerInput(currentTask.id, isFiling) {
                                if (isFiling) return@pointerInput
                                detectDragGestures(
                                    onDragEnd = {
                                        val dx = offsetX.value
                                        val dy = offsetY.value
                                        when {
                                            dy < -130f && abs(dy) > abs(dx) -> {
                                                haptics.confirm()
                                                latestScheduleToday(currentTask)
                                            }
                                            dx > 130f -> {
                                                haptics.reorderTick()
                                                latestDeferTomorrow(currentTask)
                                            }
                                            dx < -130f -> {
                                                haptics.confirm()
                                                latestSkip(currentTask)
                                            }
                                            else -> {
                                                scope.launch {
                                                    offsetX.animateTo(0f, ZeroMotion.FloatSpring)
                                                }
                                                scope.launch {
                                                    offsetY.animateTo(0f, ZeroMotion.FloatSpring)
                                                }
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        scope.launch { offsetX.animateTo(0f, ZeroMotion.FloatSpring) }
                                        scope.launch { offsetY.animateTo(0f, ZeroMotion.FloatSpring) }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        scope.launch {
                                            offsetX.snapTo(offsetX.value + dragAmount.x)
                                            offsetY.snapTo(offsetY.value + dragAmount.y)
                                        }
                                    }
                                )
                            }
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val dueDate = currentTask.dueDate
                        Text(
                            text = if (dueDate == null) {
                                stringResource(R.string.triage_reason_unfiled)
                            } else {
                                stringResource(
                                    R.string.triage_reason_overdue,
                                    ZeroDateFormatter.formatDueDateWithContext(
                                        dueDateMillis = dueDate,
                                        isAllDay = currentTask.isAllDay,
                                        now = currentDate.atStartOfDay(),
                                        locale = LocalConfiguration.current.locales[0]
                                    )
                                )
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (dueDate == null) colors.textSecondary else colors.priorityUrgent,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = currentTask.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = colors.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        if (currentTask.deferCount >= 3) {
                            Box(
                                modifier = Modifier
                                    .clip(ZeroCapsuleShape)
                                    .background(colors.priorityHigh.copy(alpha = 0.12f))
                                    .hairlineBorder(shape = ZeroCapsuleShape, color = colors.priorityHigh.copy(alpha = 0.45f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.triage_deferred_hint, currentTask.deferCount),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.priorityHigh
                                )
                            }
                        }
                        if (currentTask.description.isNotBlank()) {
                            Text(
                                text = currentTask.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (currentTask.tags.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                currentTask.tags.take(4).forEach { tag ->
                                    Text(
                                        text = "#${tag.name}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary,
                                        modifier = Modifier
                                            .clip(ZeroSmallShape)
                                            .background(colors.surfaceElevated)
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Folder Filing Dock (generous 44dp pills)
                if (quickFolders.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .padding(horizontal = ZeroDimens.PaneGutter, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.triage_recent_folders),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                modifier = Modifier.weight(1f)
                            )
                            ZeroActionPill(
                                label = stringResource(R.string.triage_more_folders),
                                onClick = { openFolderPicker = true },
                                style = ZeroActionPillStyle.Subtle,
                                trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                enabled = !isFiling
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickFolders.forEach { folder ->
                                val badge = folderBadgeById[folder.id]
                                val dotColor = parseFolderColorHex(badge?.colorHex)
                                Row(
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .clip(ZeroSmallShape)
                                        .background(colors.surface)
                                        .hairlineBorder(shape = ZeroSmallShape)
                                        .clickable(enabled = !isFiling) {
                                            haptics.confirm()
                                            onMoveToFolder(currentTask, folder.id)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (dotColor != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Folder,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = badge?.fullText ?: folder.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZeroActionPill(
                        label = stringResource(R.string.vault_batch_reschedule_single),
                        onClick = {
                            val selected = currentTask.dueDate?.let {
                                java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                            } ?: currentDate
                            android.app.DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    onChangeDeadline(currentTask, LocalDate.of(year, month + 1, day))
                                },
                                selected.year, selected.monthValue - 1, selected.dayOfMonth
                            ).show()
                        },
                        style = ZeroActionPillStyle.Tinted,
                        leadingIcon = Icons.Rounded.CalendarMonth,
                        enabled = !isFiling
                    )
                    Box {
                        ZeroActionPill(
                            label = stringResource(R.string.more_options),
                            onClick = { more = true },
                            style = ZeroActionPillStyle.Subtle,
                            leadingIcon = Icons.Rounded.MoreHoriz,
                            enabled = !isFiling
                        )
                        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = {
                                more = false
                                latestDiscard(currentTask)
                            })
                        }
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .padding(start = ZeroDimens.PaneGutter, top = 2.dp, end = ZeroDimens.PaneGutter, bottom = 16.dp)
                ) {
                    val showIcons = maxWidth >= 360.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TriageActionButton(
                            icon = Icons.Rounded.SkipNext,
                            showIcon = showIcons,
                            label = stringResource(R.string.triage_skip_short),
                            accent = colors.textSecondary,
                            enabled = !isFiling,
                            onClick = { latestSkip(currentTask) },
                            modifier = Modifier.weight(1f)
                        )
                        TriageActionButton(
                            icon = Icons.Rounded.ArrowUpward,
                            showIcon = showIcons,
                            label = stringResource(R.string.nav_today),
                            accent = colors.accent,
                            filled = true,
                            enabled = !isFiling,
                            onClick = {
                                haptics.confirm()
                                onScheduleToday(currentTask)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TriageActionButton(
                            icon = Icons.Rounded.Schedule,
                            showIcon = showIcons,
                            label = stringResource(R.string.nav_tomorrow),
                            accent = colors.priorityHigh,
                            enabled = !isFiling,
                            onClick = {
                                haptics.reorderTick()
                                onDeferTomorrow(currentTask)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            UndoCapsule(
                banner = undoBanner?.takeIf {
                    it.undoType == UndoType.RESTORE_DELETED_TASK && it.taskId == latestDiscardedTaskId
                },
                onUndo = onUndo,
                onTimeout = onUndoTimeout,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun TriageActionButton(
    icon: ImageVector,
    showIcon: Boolean,
    label: String,
    accent: Color,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = modifier
            .fillMaxHeight().heightIn(min = 54.dp)
            .clip(ZeroCapsuleShape)
            .background(if (filled) accent else colors.surface)
            .hairlineBorder(
                shape = ZeroCapsuleShape,
                color = if (filled) accent else accent.copy(alpha = 0.55f)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showIcon) {
            Icon(imageVector = icon, contentDescription = null, tint = if (filled) colors.onAccent else accent,
                modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (filled) colors.onAccent else colors.textPrimary,
            textAlign = TextAlign.Center
        )
    }
}
