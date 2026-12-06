package com.zero.todo.feature.taskdetail

import com.zero.todo.core.common.InstallmentRule
import com.zero.todo.core.common.TaskReminderTiming
import com.zero.todo.core.common.InstallmentTitle
import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.DropdownMenu
import com.zero.todo.feature.settings.ManageTaskSharing
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.zero.todo.core.designsystem.ZeroActionPill
import com.zero.todo.core.designsystem.ZeroActionPillStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.feature.tasklist.SaveTaskTemplateDialog
import com.zero.todo.feature.tasklist.TaskSharingMark
import com.zero.todo.core.common.RecurrenceRule
import com.zero.todo.core.common.TaskFileHelper
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.common.buildSystemCalendarIntent
import com.zero.todo.core.common.readSharedTaskImage
import com.zero.todo.data.local.entity.TaskFileEntity
import com.zero.todo.domain.model.TaskComment
import com.zero.todo.domain.model.TaskCommentKind
import com.zero.todo.domain.model.TaskFileItem
import com.zero.todo.feature.tasklist.LocalReadOnlyTaskIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.zero.todo.core.notification.ZeroNotificationHelper
import com.zero.todo.core.designsystem.ZeroCapsuleShape
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroDimens
import com.zero.todo.core.designsystem.ZeroMotion
import com.zero.todo.core.designsystem.priorityTextLabel
import com.zero.todo.core.designsystem.ZeroPriorityBadge
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerBottom
import com.zero.todo.core.designsystem.hairlineDividerTop
import com.zero.todo.core.designsystem.parseFolderColorHex
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.domain.model.EffortTier
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.FolderBadgeDisplay
import com.zero.todo.domain.model.FolderNode
import com.zero.todo.domain.model.PriorityDisplayStyle
import com.zero.todo.domain.model.PlaceTriggerMode
import com.zero.todo.domain.model.TagItem
import com.zero.todo.domain.model.TagTreeBuilder
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.feature.calendar.ZeroMiniCalendar
import com.zero.todo.feature.folder.FolderPickerDialog
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.YearMonth
import java.time.format.FormatStyle
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

private data class FlattenedSubtask(
    val task: TaskItem,
    val depth: Int
)

private fun buildFlattenedSubtasks(rootTaskId: String, descendants: List<TaskItem>): List<FlattenedSubtask> {
    if (descendants.isEmpty()) return emptyList()
    val byParent = descendants.groupBy { it.parentTaskId }
    val visited = HashSet<String>(descendants.size)
    val result = mutableListOf<FlattenedSubtask>()

    fun walk(parentId: String, depth: Int) {
        val children = byParent[parentId]
            ?.sortedWith(compareBy<TaskItem>({ it.isCompleted }, { it.sortOrder }, { it.createdAt }))
            ?: return
        for (child in children) {
            if (!visited.add(child.id)) continue
            result.add(FlattenedSubtask(child, depth))
            walk(child.id, depth + 1)
        }
    }

    walk(rootTaskId, 0)
    return result
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskDetailPane(
    task: TaskItem?,
    currentDate: LocalDate,
    folderName: String?,
    folderBadge: FolderBadgeDisplay? = null,
    folderBreadcrumbs: List<String> = emptyList(),
    folderColorHexById: Map<String, String> = emptyMap(),
    folderFullPathById: Map<String, String> = emptyMap(),
    folderTree: List<FolderNode>,
    subtasks: List<TaskItem>,
    parentTask: TaskItem?,
    showBackButton: Boolean,
    onNavigateBack: () -> Unit,
    onToggleComplete: (TaskItem) -> Unit,
    onStartFocus: (task: TaskItem, initialMode: FocusMode) -> Unit,
    onMoveTaskToFolder: (taskId: String, targetFolderId: String?) -> Unit,
    onUpdateTitleAndDescription: (task: TaskItem, title: String, description: String) -> Unit,
    onUpdatePriority: (task: TaskItem, priority: TaskPriority) -> Unit,
    onUpdateEffort: (task: TaskItem, estimatedMinutes: Int?) -> Unit,
    onUpdateFirstStep: (task: TaskItem, firstStep: String?) -> Unit,
    onUpdateDueDate: (task: TaskItem, dueDateMillis: Long?, isAllDay: Boolean) -> Unit,
    onUpdateReminder: (task: TaskItem, reminderAtMillis: Long?) -> Unit,
    onUpdateReminders: (task: TaskItem, triggerMillisList: List<Long>) -> Unit = { t, list -> onUpdateReminder(t, list.firstOrNull()) },
    onUpdatePendingReminderRule: (task: TaskItem, rule: String?) -> Unit = { _, _ -> },
    onUpdateRecurrenceRule: (task: TaskItem, rrule: String?) -> Unit,
    onAddSubtask: (parentTaskId: String, title: String) -> Unit,
    onPromoteSubtask: (subtaskId: String) -> Unit,
    onOpenTaskParentPicker: (TaskItem) -> Unit,
    onOpenRelatedTask: (String) -> Unit,
    onAddTag: (taskId: String, tagName: String) -> Unit,
    onRemoveTag: (taskId: String, tagId: String) -> Unit,
    onUpdatePlaceTriggerOverride: (task: TaskItem, triggerMode: PlaceTriggerMode?) -> Unit = { _, _ -> },
    onSelectTag: (tagId: String) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    installmentAccount: String = "",
    installmentTasks: List<TaskItem> = emptyList(),
    onReuseChecklist: (TaskItem, String, String) -> Unit = { _, _, _ -> },
    onNextInstallment: (TaskItem, InstallmentRule) -> Unit = { _, _ -> },
    onDuplicateTask: (TaskItem) -> Unit = {},
    onSkipOccurrence: (TaskItem) -> Unit = {},
    onOpenAiBreakdown: (TaskItem) -> Unit = {},
    onPlanTask: (TaskItem, LocalDate?, Int?) -> Unit = { _, _, _ -> },
    onSetProjectStartMonth: (TaskItem, YearMonth?) -> Unit = { _, _ -> },
    attachmentJpeg: ByteArray? = null,
    onSaveAttachment: (String, ByteArray) -> Unit = { _, _ -> },
    onDeleteAttachment: (String) -> Unit = {},
    files: List<TaskFileItem> = emptyList(),
    onAddFile: (taskId: String, fileName: String, mimeType: String, data: ByteArray, onResult: (Boolean) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onDeleteFile: (String) -> Unit = {},
    onSaveAsTemplate: (task: TaskItem, name: String) -> Unit = { _, _ -> },
    comments: List<TaskComment> = emptyList(),
    currentAccountId: String? = null,
    currentAccountNickname: String? = null,
    onUpdateAssignee: (TaskItem, String?, String?) -> Unit = { _, _, _ -> },
    onAddComment: (taskId: String, body: String) -> Unit = { _, _ -> },
    onDeleteComment: (String) -> Unit = {},
    onMarkActivityRead: () -> Unit = {},
    onStartTaskNow: (TaskItem) -> Unit = {},
    tagPathById: Map<String, String> = emptyMap(),
    allTags: List<TagItem> = emptyList(),
    hideCompletedTasks: Boolean = true,
    defaultAllDayReminderMinutes: Int = 9 * 60,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()
    val context = LocalContext.current
    val activeLocale = LocalConfiguration.current.locales[0]
    val coroutineScope = rememberCoroutineScope()
    val isReadOnly = task?.id in LocalReadOnlyTaskIds.current
    LaunchedEffect(task?.id, comments.size) {
        if (task != null && comments.isNotEmpty()) onMarkActivityRead()
    }

    var pendingRemindersList by remember { mutableStateOf<List<Long>?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val pending = pendingRemindersList
        if (task != null && pending != null) {
            if (pending.size <= 1) onUpdateReminder(task, pending.firstOrNull())
            else onUpdateReminders(task, pending)
        }
        pendingRemindersList = null
    }
    val attachmentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        val currentTask = task ?: return@rememberLauncherForActivityResult
        if (uri == null || currentTask.isDeleted) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val jpeg = withContext(Dispatchers.IO) {
                runCatching { readSharedTaskImage(context.contentResolver, uri) }.getOrNull()
            }
            if (jpeg != null) {
                onSaveAttachment(currentTask.id, jpeg)
            } else {
                Toast.makeText(context, R.string.detail_attachment_error, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val filesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val currentTask = task ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty() || currentTask.isDeleted) return@rememberLauncherForActivityResult
        val remainingSlots = (TaskFileEntity.MAX_FILES_PER_TASK - files.size).coerceAtLeast(0)
        if (remainingSlots == 0) {
            Toast.makeText(context, R.string.detail_file_limit, Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        if (uris.size > remainingSlots) {
            Toast.makeText(context, R.string.detail_file_limit, Toast.LENGTH_SHORT).show()
        }
        coroutineScope.launch {
            uris.take(remainingSlots).forEach { uri ->
                val picked = withContext(Dispatchers.IO) {
                    runCatching { TaskFileHelper.readPickedFile(context, uri) }.getOrNull()
                }
                when {
                    picked == null -> Toast.makeText(context, R.string.detail_attachment_error, Toast.LENGTH_SHORT).show()
                    picked.tooLarge -> Toast.makeText(context, R.string.detail_file_too_large, Toast.LENGTH_SHORT).show()
                    else -> onAddFile(currentTask.id, picked.fileName, picked.mimeType, picked.data) { added ->
                        if (!added) {
                            Toast.makeText(context, R.string.detail_file_limit, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    fun applyRemindersWithPermission(targetTask: TaskItem, triggers: List<Long>) {
        val clean = triggers.distinct().sorted().take(TaskItem.MAX_REMINDERS)
        if (clean.isEmpty()) {
            onUpdateReminders(targetTask, emptyList())
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ZeroNotificationHelper.canPostNotifications(context)
        ) {
            pendingRemindersList = clean
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            if (clean.size <= 1) onUpdateReminder(targetTask, clean.firstOrNull())
            else onUpdateReminders(targetTask, clean)
        }
    }

    fun applyReminderWithPermission(targetTask: TaskItem, reminderMillis: Long?) {
        applyRemindersWithPermission(targetTask, if (reminderMillis == null) emptyList() else listOf(reminderMillis))
    }

    if (task == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.background),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.detail_no_selection_title),
                    style = tabular.dateCompact,
                    color = colors.textMuted
                )
                Text(
                    text = stringResource(R.string.detail_no_selection_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted
                )
            }
        }
        return
    }

    var titleDraft by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var descriptionDraft by rememberSaveable(task.id) { mutableStateOf(task.description) }
    var pendingDescription by remember(task.id) { mutableStateOf<String?>(null) }
    var markdownPreviewMode by rememberSaveable(task.id) { mutableStateOf(task.description.isNotBlank()) }
    var newSubtaskDraft by rememberSaveable(task.id) { mutableStateOf("") }
    var showTaskActions by rememberSaveable(task.id) { mutableStateOf(false) }
    var showInstallment by rememberSaveable(task.id, task.title) { mutableStateOf(false) }
    val installment = remember(task.title) { InstallmentTitle(task.title) }
    if (showInstallment && !task.isDeleted) {
        InstallmentDialog(task, installment, installmentAccount, installmentTasks,
            onConfirm = { rule -> showInstallment = false; onNextInstallment(task, rule) },
            onDismiss = { showInstallment = false })
    }
    var sharingTitle by rememberSaveable(task.id) { mutableIntStateOf(0) }
    if (sharingTitle != 0 && !task.isDeleted) {
        ManageTaskSharing(task.id, task.title, sharingTitle, onDismiss = { sharingTitle = 0 })
    }
    var newTagDraft by rememberSaveable(task.id) { mutableStateOf("") }
    var showCustomRruleEditor by rememberSaveable(task.id) { mutableStateOf(false) }
    var customRruleDraft by rememberSaveable(task.id) { mutableStateOf(task.recurrenceRule ?: "FREQ=DAILY;INTERVAL=2") }
    var showMiniCalendar by rememberSaveable(task.id) { mutableStateOf(false) }
    var showPlanDialog by rememberSaveable(task.id) { mutableStateOf(false) }
    var showProjectMonthDialog by rememberSaveable(task.id, task.parentTaskId) { mutableStateOf(false) }
    val plannedDate = remember(task.plannedDate) {
        task.plannedDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }
    var showFolderPicker by rememberSaveable(task.id) { mutableStateOf(false) }

    LaunchedEffect(task.id, task.title, task.description) {
        if (titleDraft != task.title) titleDraft = task.title
        if (pendingDescription == null || pendingDescription == task.description) {
            pendingDescription = null
            descriptionDraft = task.description
        }
    }

    var showCompleted by rememberSaveable(task.id, hideCompletedTasks) { mutableStateOf(false) }
    val flattenedSubtasks = remember(task.id, subtasks) {
        buildFlattenedSubtasks(task.id, subtasks)
    }

    val completedCount = flattenedSubtasks.count { it.task.isCompleted }
    val zoneId = ZoneId.systemDefault()
    val currentDueDateTime = remember(task.dueDate) {
        task.dueDate?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDateTime() }
    }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }

    fun updateDueDateTime(date: LocalDate, time: LocalTime?, allDay: Boolean) {
        val millis = if (allDay || time == null) {
            ZeroDateFormatter.startOfDayMillis(date, zoneId)
        } else {
            LocalDateTime.of(date, time).atZone(zoneId).toInstant().toEpochMilli()
        }
        onUpdateDueDate(task, millis, allDay)
    }

    fun updateDescription(updated: String) {
        if (isReadOnly) return
        descriptionDraft = updated
        pendingDescription = updated
        onUpdateTitleAndDescription(task, titleDraft.ifBlank { task.title }, updated)
    }

    fun editChecklist(transform: (String) -> String) {
        val updated = transform(descriptionDraft)
        if (updated != descriptionDraft) updateDescription(updated)
    }

    val uriHandler = LocalUriHandler.current
    fun openNoteLink(url: String) {
        runCatching { uriHandler.openUri(url) }.onFailure {
            Toast.makeText(context, R.string.detail_link_open_failed, Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Detail Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .hairlineDividerBottom()
                .padding(horizontal = 12.dp, vertical = ZeroDimens.ToolbarInset)
                .height(ZeroDimens.ToolbarControl),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (showBackButton) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.size(ZeroDimens.ToolbarControl)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back_to_list),
                            tint = colors.textPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .height(40.dp)
                        .clip(ZeroCapsuleShape)
                        .background(colors.surface)
                        .hairlineBorder(shape = ZeroCapsuleShape, color = colors.hairlineBorder.copy(alpha = 0.7f))
                        .clickable {
                            haptics.reorderTick()
                            showFolderPicker = true
                        }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val chipProjectColor = parseFolderColorHex(folderBadge?.colorHex)
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = chipProjectColor ?: colors.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    val chipText = if (folderBadge != null) {
                        buildAnnotatedString {
                            if (!folderBadge.prefix.isNullOrBlank()) {
                                withStyle(SpanStyle(color = colors.textMuted)) {
                                    append(folderBadge.prefix)
                                }
                            }
                            withStyle(SpanStyle(color = colors.textSecondary)) {
                                append(folderBadge.leaf)
                            }
                        }
                    } else {
                        buildAnnotatedString {
                            append(folderName ?: stringResource(R.string.nav_inbox))
                        }
                    }
                    Text(
                        text = chipText,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.dialog_move_to_folder_title),
                        tint = colors.textMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // "Just 2 Mins" anti-procrastination direct starter
                Row(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(ZeroCapsuleShape)
                        .background(colors.accentSubtle)
                        .hairlineBorder(shape = ZeroCapsuleShape, color = colors.accent.copy(alpha = 0.45f))
                        .clickable {
                            haptics.heavyClick()
                            onStartFocus(task, FocusMode.TWO_MIN_STARTER)
                        }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.detail_start_2min),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                        maxLines = 1
                    )
                }

                Box {
                    IconButton(onClick = { showTaskActions = true }, modifier = Modifier.size(ZeroDimens.ToolbarControl)) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = stringResource(R.string.cd_task_actions),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(expanded = showTaskActions, onDismissRequest = { showTaskActions = false }) {
                        if (!task.isDeleted && !isReadOnly) {
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(if (task.isCompleted) R.string.cd_reopen_task else R.string.cd_complete_task))
                                },
                                onClick = {
                                    showTaskActions = false
                                    haptics.taskComplete()
                                    onToggleComplete(task)
                                }
                            )
                            if (installment.hasNumbers) {
                                DropdownMenuItem(
                                    text = { InstallmentMenuLabel(task, installment, installmentAccount) },
                                    onClick = { showTaskActions = false; showInstallment = true }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.cloud_share_task)) },
                                onClick = { showTaskActions = false; sharingTitle = R.string.cloud_share_task }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.cloud_manage)) },
                                onClick = { showTaskActions = false; sharingTitle = R.string.cloud_manage }
                            )
                        }
                        if (!task.isCompleted) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.plan_start_now)) },
                                onClick = {
                                    showTaskActions = false
                                    onStartTaskNow(task)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.plan_do_today)) },
                                onClick = {
                                    showTaskActions = false
                                    onPlanTask(
                                        task, currentDate,
                                        task.plannedStartMinute.takeIf { task.plannedDate == currentDate.toString() }
                                    )
                                }
                            )
                        }
                        if (task.parentTaskId == null && task.rootProjectStartMonth == null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.project_month_action)) },
                                onClick = {
                                    showTaskActions = false
                                    showProjectMonthDialog = true
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.task_choose_parent)) },
                            onClick = {
                                showTaskActions = false
                                onOpenTaskParentPicker(task)
                            }
                        )
                        if (task.parentTaskId != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.detail_promote_subtask)) },
                                onClick = {
                                    showTaskActions = false
                                    onPromoteSubtask(task.id)
                                }
                            )
                        }
                        if (!task.isCompleted && RecurrenceRule.parse(task.recurrenceRule) != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.task_skip_occurrence)) },
                                onClick = {
                                    showTaskActions = false
                                    onSkipOccurrence(task)
                                }
                            )
                        }
                        if (!task.isDeleted && (task.plannedDate != null || task.dueDate != null)) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.calendar_add_system)) },
                                onClick = {
                                    showTaskActions = false
                                    val calIntent = buildSystemCalendarIntent(task)
                                    if (calIntent != null) {
                                        runCatching { context.startActivity(calIntent) }.onFailure {
                                            Toast.makeText(context, R.string.calendar_system_unavailable, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )
                        }
                        if (!task.isDeleted) {
                            var showSaveTemplate by remember { mutableStateOf(false) }
                            if (showSaveTemplate) {
                                SaveTaskTemplateDialog(
                                    defaultName = task.title,
                                    onConfirm = { tplName ->
                                        showSaveTemplate = false
                                        onSaveAsTemplate(task, tplName)
                                        Toast.makeText(context, R.string.template_saved, Toast.LENGTH_SHORT).show()
                                    },
                                    onDismiss = { showSaveTemplate = false }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.template_save_action)) },
                                onClick = {
                                    showTaskActions = false
                                    showSaveTemplate = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(
                                        if (flattenedSubtasks.isNotEmpty()) R.string.task_duplicate_project
                                        else R.string.task_duplicate
                                    ))
                                },
                                onClick = {
                                    showTaskActions = false
                                    haptics.confirm()
                                    onDuplicateTask(task)
                                }
                            )
                        }
                        if (!isReadOnly) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete), color = colors.priorityUrgent) },
                                onClick = {
                                    showTaskActions = false
                                    haptics.confirm()
                                    onDeleteTask(task)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Detail Body
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (parentTask != null) {
                ZeroActionPill(
                    label = stringResource(R.string.task_parent_link, parentTask.title),
                    onClick = { onOpenRelatedTask(parentTask.id) },
                    style = ZeroActionPillStyle.Subtle,
                    leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
                    minTouchHeight = 48.dp
                )
            }
            if (folderBreadcrumbs.size >= 3) {
                val crumbColor = parseFolderColorHex(folderBadge?.colorHex)
                Row(
                    modifier = Modifier
                        .clip(ZeroSmallShape)
                        .clickable {
                            haptics.reorderTick()
                            showFolderPicker = true
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (crumbColor != null) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(crumbColor)
                        )
                    }
                    Text(
                        text = folderBreadcrumbs.joinToString(" › "),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TaskSharingMark(task.id)
                BasicTextField(
                    value = titleDraft,
                    enabled = !isReadOnly,
                    onValueChange = { updated ->
                        titleDraft = updated
                        if (updated.isNotBlank()) {
                            onUpdateTitleAndDescription(task, updated, descriptionDraft)
                        }
                    },
                    textStyle = MaterialTheme.typography.headlineSmall.copy(
                        color = if (task.isCompleted) colors.textMuted else colors.textPrimary,
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    modifier = Modifier.weight(1f)
                )
                TaskPriorityMenu(task.priority) { level ->
                    if (!isReadOnly) {
                        haptics.reorderTick()
                        onUpdatePriority(task, level)
                    }
                }
            }
            if (isReadOnly) {
                Box(
                    modifier = Modifier
                        .clip(ZeroSmallShape)
                        .background(colors.surfaceElevated)
                        .hairlineBorder(shape = ZeroSmallShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.task_read_only_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                }
            }

            var editingDeadline by rememberSaveable(task.id) { mutableStateOf(false) }
            val checks = remember(descriptionDraft) { markdownChecklistItems(descriptionDraft) }
            TaskTimingGrid {
                TaskPlanRow(
                    plannedDate = plannedDate,
                    startMinute = task.plannedStartMinute,
                    onClick = {
                        if (!isReadOnly) {
                            haptics.reorderTick()
                            showPlanDialog = true
                        }
                    }
                )
                TaskSummaryField(
                    label = stringResource(R.string.deadline),
                    value = task.dueDate?.let { ZeroDateFormatter.formatDueDateWithContext(it, task.isAllDay, locale = activeLocale) }
                        ?: stringResource(R.string.detail_no_due_date),
                    active = task.dueDate != null,
                    onClick = { if (!isReadOnly) editingDeadline = !editingDeadline }
                )
                TaskEffortMenu(task.estimatedMinutes) { minutes ->
                    if (!isReadOnly) {
                        haptics.reorderTick()
                        onUpdateEffort(task, minutes)
                    }
                }
            }

            if (editingDeadline) {
                // Due Date Section: Date-Only Lightweight Mode vs Specific Time
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ZeroCardShape)
                        .background(colors.surface)
                        .hairlineBorder(shape = ZeroCardShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(ZeroSmallShape)
                                .clickable {
                                    haptics.reorderTick()
                                    showMiniCalendar = !showMiniCalendar
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = if (task.dueDate != null) colors.accent else colors.textMuted,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (task.dueDate != null) {
                                    ZeroDateFormatter.formatDueDateWithContext(
                                        dueDateMillis = task.dueDate,
                                        isAllDay = task.isAllDay,
                                        locale = activeLocale
                                    )
                                } else {
                                    stringResource(R.string.detail_no_due_date)
                                },
                                style = tabular.dateCompact,
                                color = if (task.dueDate != null) colors.textPrimary else colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Date-Only vs Specific Time toggle
                        Row(
                            modifier = Modifier
                                .clip(ZeroSmallShape)
                                .background(colors.background)
                                .hairlineBorder(shape = ZeroSmallShape)
                                .padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            ModeSegmentChip(
                                label = stringResource(R.string.detail_date_only),
                                selected = task.isAllDay,
                                onClick = {
                                    val date = currentDueDateTime?.toLocalDate() ?: LocalDate.now()
                                    updateDueDateTime(date, null, allDay = true)
                                }
                            )
                            ModeSegmentChip(
                                label = stringResource(R.string.detail_specific_time),
                                selected = !task.isAllDay && task.dueDate != null,
                                onClick = {
                                    val date = currentDueDateTime?.toLocalDate() ?: LocalDate.now()
                                    val time = currentDueDateTime?.toLocalTime()
                                        ?.takeUnless { task.isAllDay }
                                        ?: LocalTime.of(9, 0)
                                    updateDueDateTime(date, time, allDay = false)
                                }
                            )
                        }
                    }

                    // Quick Date Chips — each displays BOTH intuitive label AND exact MM/dd + weekday
                    val todayDate = currentDate
                    val tomorrowDate = remember(todayDate) { todayDate.plusDays(1) }
                    val dayAfterDate = remember(todayDate) { todayDate.plusDays(2) }
                    val nextMonDate = remember(todayDate) { todayDate.with(TemporalAdjusters.next(DayOfWeek.MONDAY)) }
                    val existingTime = currentDueDateTime?.toLocalTime()?.takeUnless { task.isAllDay }
                    val allDay = task.isAllDay || task.dueDate == null
                    val selectedLocalDate = currentDueDateTime?.toLocalDate()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        QuickDateOptionTile(
                            title = stringResource(R.string.quick_today),
                            dateHint = ZeroDateFormatter.formatMonthDayWeekday(todayDate, activeLocale),
                            selected = selectedLocalDate == todayDate
                        ) {
                            haptics.reorderTick()
                            updateDueDateTime(todayDate, existingTime, allDay)
                        }
                        QuickDateOptionTile(
                            title = stringResource(R.string.quick_tomorrow),
                            dateHint = ZeroDateFormatter.formatMonthDayWeekday(tomorrowDate, activeLocale),
                            selected = selectedLocalDate == tomorrowDate
                        ) {
                            haptics.reorderTick()
                            updateDueDateTime(tomorrowDate, existingTime, allDay)
                        }
                        QuickDateOptionTile(
                            title = stringResource(R.string.quick_day_after),
                            dateHint = ZeroDateFormatter.formatMonthDayWeekday(dayAfterDate, activeLocale),
                            selected = selectedLocalDate == dayAfterDate
                        ) {
                            haptics.reorderTick()
                            updateDueDateTime(dayAfterDate, existingTime, allDay)
                        }
                        QuickDateOptionTile(
                            title = stringResource(R.string.quick_next_monday),
                            dateHint = ZeroDateFormatter.formatMonthDayWeekday(nextMonDate, activeLocale),
                            selected = selectedLocalDate == nextMonDate
                        ) {
                            haptics.reorderTick()
                            updateDueDateTime(nextMonDate, existingTime, allDay)
                        }

                        // Mini Calendar Toggle Tile
                        Column(
                            modifier = Modifier
                                .clip(ZeroSmallShape)
                                .background(if (showMiniCalendar) colors.accentSubtle else colors.background)
                                .hairlineBorder(
                                    shape = ZeroSmallShape,
                                    color = if (showMiniCalendar) colors.accent else colors.hairlineBorder
                                )
                                .clickable {
                                    haptics.reorderTick()
                                    showMiniCalendar = !showMiniCalendar
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = stringResource(R.string.picker_select_date_title),
                                tint = if (showMiniCalendar) colors.accent else colors.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.detail_pick_calendar),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (showMiniCalendar) colors.accent else colors.textMuted
                            )
                        }

                        if (task.dueDate != null) {
                            QuickChip(stringResource(R.string.action_clear)) {
                                haptics.reorderTick()
                                onUpdateDueDate(task, null, true)
                            }
                        }
                    }

                    // Inline Expandable Mini Calendar for picking any exact date & seeing weekdays
                    AnimatedVisibility(
                        visible = showMiniCalendar,
                        enter = expandVertically(animationSpec = ZeroMotion.IntSizeSpring) +
                            fadeIn(animationSpec = ZeroMotion.FloatSpring),
                        exit = shrinkVertically(animationSpec = ZeroMotion.IntSizeSpring) +
                            fadeOut(animationSpec = ZeroMotion.FloatSpring)
                    ) {
                        ZeroMiniCalendar(
                            selectedDate = selectedLocalDate,
                            onSelectDate = { pickedDate ->
                                updateDueDateTime(pickedDate, existingTime, allDay)
                            }
                        )
                    }

                    // Specific Time Controls when not All-Day
                    AnimatedVisibility(visible = !task.isAllDay && currentDueDateTime != null) {
                        val activeDt = currentDueDateTime ?: LocalDateTime.now().withHour(9).withMinute(0)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = activeDt.toLocalTime().format(timeFmt),
                                    style = tabular.timerMedium,
                                    color = colors.accent
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    QuickChip("-30m") {
                                        val shifted = activeDt.minusMinutes(30)
                                        updateDueDateTime(shifted.toLocalDate(), shifted.toLocalTime(), false)
                                    }
                                    QuickChip("+30m") {
                                        val shifted = activeDt.plusMinutes(30)
                                        updateDueDateTime(shifted.toLocalDate(), shifted.toLocalTime(), false)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "09:00" to LocalTime.of(9, 0),
                                    "12:00" to LocalTime.of(12, 0),
                                    "15:00" to LocalTime.of(15, 0),
                                    "18:00" to LocalTime.of(18, 0),
                                    "21:00" to LocalTime.of(21, 0)
                                ).forEach { (label, slot) ->
                                    QuickChip(label = label, useTabular = true) {
                                        updateDueDateTime(activeDt.toLocalDate(), slot, false)
                                    }
                                }
                            }
                        }
                    }

                }
                TaskDeadlineReminder(
                    task = task,
                    defaultAllDayReminderMinutes = defaultAllDayReminderMinutes,
                    zoneId = zoneId,
                    onSetPendingReminderRule = { onUpdatePendingReminderRule(task, it) },
                    onSetReminders = { applyRemindersWithPermission(task, it) }
                ) { applyReminderWithPermission(task, it) }
            }

            TaskDetailSection(stringResource(R.string.detail_markdown_notes), trailing = {
                if (descriptionDraft.isNotBlank() || markdownPreviewMode) {
                    Row {
                        ModeSegmentChip(stringResource(R.string.detail_mode_edit), !markdownPreviewMode, 44.dp) {
                            markdownPreviewMode = false
                        }
                        ModeSegmentChip(stringResource(R.string.detail_mode_preview), markdownPreviewMode, 44.dp) {
                            markdownPreviewMode = true
                        }
                    }
                }
            }) {
                if (!markdownPreviewMode) {
                    MarkdownNoteLinkRows(
                        links = remember(descriptionDraft) { markdownNoteLinks(descriptionDraft) },
                        onOpenLink = ::openNoteLink
                    )
                }
                if (markdownPreviewMode) {
                    Box(modifier = Modifier.detailInputSurface(), contentAlignment = Alignment.CenterStart) {
                        ZeroMarkdownPreview(markdown = descriptionDraft, onOpenLink = ::openNoteLink)
                    }
                } else {
                    DetailTextInput(descriptionDraft, stringResource(R.string.detail_note_hint), onValueChange = ::updateDescription)
                }
            }

            val sharedImage = remember(attachmentJpeg) {
                attachmentJpeg?.let { bytes ->
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            }
            if (sharedImage != null) {
                Image(
                    bitmap = sharedImage,
                    contentDescription = stringResource(R.string.share_inbox_image_title),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(ZeroCardShape),
                    contentScale = ContentScale.Fit
                )
            }
            if (!task.isDeleted) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(ZeroSmallShape)
                            .background(colors.surface)
                            .hairlineBorder(shape = ZeroSmallShape)
                            .clickable(role = Role.Button) {
                                haptics.reorderTick()
                                attachmentPickerLauncher.launch("image/*")
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(
                                if (sharedImage != null) R.string.detail_replace_attachment
                                else R.string.detail_add_attachment
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                    }
                    if (sharedImage != null) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(ZeroSmallShape)
                                .background(colors.surface)
                                .hairlineBorder(shape = ZeroSmallShape)
                                .clickable(role = Role.Button) {
                                    haptics.confirm()
                                    onDeleteAttachment(task.id)
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.detail_remove_attachment),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.priorityUrgent
                            )
                        }
                    }
                }
            }

            if (files.isNotEmpty() || !task.isDeleted) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${stringResource(R.string.detail_files_title)} (${files.size}/${TaskFileEntity.MAX_FILES_PER_TASK})",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        if (!task.isDeleted && files.size < TaskFileEntity.MAX_FILES_PER_TASK) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .clip(ZeroSmallShape)
                                    .background(colors.surface)
                                    .hairlineBorder(shape = ZeroSmallShape)
                                    .clickable(role = Role.Button) {
                                        haptics.reorderTick()
                                        filesPickerLauncher.launch(arrayOf("image/*", "application/pdf", "text/*"))
                                    }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.detail_add_file),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accent
                                )
                            }
                        }
                    }
                    files.forEach { file ->
                        val previewBitmap = remember(file.id, file.sizeBytes) {
                            if (file.isImage) {
                                android.graphics.BitmapFactory.decodeByteArray(file.data, 0, file.data.size)?.asImageBitmap()
                            } else null
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(ZeroSmallShape)
                                .background(colors.surface)
                                .hairlineBorder(shape = ZeroSmallShape)
                                .clickable(role = Role.Button) {
                                    if (!TaskFileHelper.openFile(context, file)) {
                                        Toast.makeText(context, R.string.detail_file_open_failed, Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (previewBitmap != null) {
                                Image(
                                    bitmap = previewBitmap,
                                    contentDescription = file.fileName,
                                    modifier = Modifier.size(36.dp).clip(ZeroSmallShape),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${TaskFileHelper.formatSize(file.sizeBytes)} · ${file.mimeType}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!task.isDeleted) {
                                IconButton(
                                    onClick = {
                                        haptics.confirm()
                                        onDeleteFile(file.id)
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.detail_file_remove),
                                        tint = colors.priorityUrgent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Lightweight "First Tiny Step" Icebreaker Field
            var firstStepDraft by rememberSaveable(task.id, task.firstStep) {
                mutableStateOf(task.firstStep.orEmpty())
            }
            TaskDetailSection(stringResource(R.string.now_first_step_label), trailing = {
                Row(
                    modifier = Modifier.heightIn(min = 44.dp).clip(ZeroSmallShape).clickable(role = Role.Button) {
                        haptics.reorderTick()
                        onOpenAiBreakdown(task)
                    }.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = colors.accent, modifier = Modifier.size(14.dp))
                    Text(stringResource(R.string.detail_ai_breakdown_btn), style = MaterialTheme.typography.labelMedium, color = colors.accent)
                }
            }) {
                DetailTextInput(firstStepDraft, stringResource(R.string.now_first_step_placeholder), singleLine = true) { updated ->
                    firstStepDraft = updated.take(36)
                    onUpdateFirstStep(task, firstStepDraft.trim().ifBlank { null })
                }
            }

            TaskChecklistSection(
                taskId = task.id,
                items = checks,
                taskTitle = task.title,
                onAdd = { label -> editChecklist { appendChecklistRows(it, label) } },
                onMove = { line, step -> editChecklist { moveChecklistRow(it, line, step) } },
                onReuse = { name -> onReuseChecklist(task, name, checks.joinToString("\n") { "- [ ] ${it.text}" }) },
                onToggle = { line -> editChecklist { toggleMarkdownChecklistItem(it, line) } },
                onRename = { line, label -> editChecklist { renameMarkdownChecklistItem(it, line, label) } },
                onRemove = { line -> editChecklist { removeMarkdownChecklistItem(it, line) } },
                onOpenLink = ::openNoteLink
            )

            // Related tasks open the same detail editor at every depth.
            TaskDetailSection(stringResource(R.string.detail_subtasks), trailing = {
                Text(
                    stringResource(R.string.detail_checklist_count, completedCount, flattenedSubtasks.size),
                    style = tabular.dateCompact, color = colors.textSecondary
                )
            }) {
                if (hideCompletedTasks && completedCount > 0) {
                    ZeroActionPill(
                        label = stringResource(R.string.vault_project_completed_count, completedCount),
                        onClick = { showCompleted = !showCompleted },
                        style = ZeroActionPillStyle.Subtle,
                        leadingIcon = if (showCompleted) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight
                    )
                }
                flattenedSubtasks.forEach { entry ->
                    if (hideCompletedTasks && !showCompleted && entry.task.isCompleted) return@forEach
                    val sub = entry.task
                    val indent = (entry.depth.coerceAtMost(ZeroDimens.MaxVisibleTreeDepth) * 12).dp
                    val completionLabel = stringResource(if (sub.isCompleted) R.string.cd_reopen_task else R.string.cd_complete_task)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = indent)
                            .clip(ZeroSmallShape)
                            .background(colors.surface)
                            .hairlineBorder(shape = ZeroSmallShape),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                haptics.taskComplete()
                                onToggleComplete(sub)
                            },
                            modifier = Modifier.size(48.dp).semantics { contentDescription = completionLabel }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(17.dp)
                                    .clip(ZeroSmallShape)
                                    .background(if (sub.isCompleted) colors.accent else colors.background)
                                    .hairlineBorder(shape = ZeroSmallShape, color = if (sub.isCompleted) colors.accent else colors.textMuted),
                                contentAlignment = Alignment.Center
                            ) {
                                if (sub.isCompleted) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { onOpenRelatedTask(sub.id) }
                                .padding(end = 10.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TaskSharingMark(sub.id)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sub.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        textDecoration = if (sub.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (sub.isCompleted) colors.textMuted else colors.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                sub.dueDate?.let { dueDate ->
                                    Text(
                                        text = ZeroDateFormatter.formatDueDate(dueDate, sub.isAllDay, zoneId = zoneId, locale = activeLocale),
                                        style = tabular.dateCompact,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                fun addSubtask() {
                    val title = newSubtaskDraft.trim()
                    if (title.isEmpty()) return
                    haptics.confirm()
                    onAddSubtask(task.id, title)
                    newSubtaskDraft = ""
                }
                TaskDetailAddRow(
                    value = newSubtaskDraft,
                    onEdit = { newSubtaskDraft = it },
                    placeholder = stringResource(R.string.cd_add_nested_subtask),
                    actionLabel = stringResource(R.string.cd_add_nested_subtask),
                    onSubmit = ::addSubtask
                )
            }

            if (!editingDeadline) {
                TaskDeadlineReminder(
                    task = task,
                    defaultAllDayReminderMinutes = defaultAllDayReminderMinutes,
                    zoneId = zoneId,
                    onSetPendingReminderRule = { onUpdatePendingReminderRule(task, it) },
                    onSetReminders = { applyRemindersWithPermission(task, it) }
                ) { applyReminderWithPermission(task, it) }
            }

            // Recurrence Rule (RRULE) Section
            val activeRule = remember(task.recurrenceRule) { RecurrenceRule.parse(task.recurrenceRule) }
            TaskDetailSection(stringResource(R.string.detail_recurrence), trailing = {
                Text(
                    RecurrenceRule.formatLabel(task.recurrenceRule, activeLocale),
                    style = tabular.dateCompact,
                    color = if (activeRule != null) colors.accent else colors.textMuted
                )
            }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val presets = listOf(
                        stringResource(R.string.recur_none) to null,
                        stringResource(R.string.recur_daily) to RecurrenceRule.PRESET_DAILY,
                        stringResource(R.string.recur_weekdays) to RecurrenceRule.PRESET_WEEKDAYS,
                        stringResource(R.string.recur_weekly) to RecurrenceRule.PRESET_WEEKLY,
                        stringResource(R.string.recur_monthly) to RecurrenceRule.PRESET_MONTHLY,
                        stringResource(R.string.recur_month_end) to RecurrenceRule.PRESET_MONTH_END
                    )
                    presets.forEach { (label, presetRule) ->
                        val active = if (presetRule == null) {
                            activeRule == null
                        } else {
                            activeRule != null &&
                                activeRule.frequency == presetRule.frequency &&
                                activeRule.interval == presetRule.interval &&
                                activeRule.byDays == presetRule.byDays &&
                                activeRule.byMonthDay == presetRule.byMonthDay
                        }
                        QuickChip(
                            label = label,
                            selected = active
                        ) {
                            haptics.reorderTick()
                            showCustomRruleEditor = false
                            val nextRrule = presetRule?.let { preset ->
                                val preservedMode = if (preset.byDays.isNotEmpty() || preset.byMonthDay != null) {
                                    RecurrenceRule.ScheduleMode.FIXED
                                } else {
                                    activeRule?.scheduleMode ?: RecurrenceRule.ScheduleMode.FIXED
                                }
                                preset.copy(scheduleMode = preservedMode).toRruleString()
                            }
                            onUpdateRecurrenceRule(task, nextRrule)
                        }
                    }
                    QuickChip(
                        label = stringResource(R.string.recur_custom),
                        selected = showCustomRruleEditor
                    ) {
                        showCustomRruleEditor = !showCustomRruleEditor
                    }
                }

                AnimatedVisibility(visible = activeRule != null) {
                    if (activeRule != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.recur_mode_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ZeroSmallShape)
                                    .background(colors.surfaceElevated)
                                    .hairlineBorder(shape = ZeroSmallShape, color = colors.hairlineBorder)
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                val modes = listOf(
                                    RecurrenceRule.ScheduleMode.FIXED to stringResource(R.string.recur_mode_fixed),
                                    RecurrenceRule.ScheduleMode.AFTER_COMPLETION to stringResource(R.string.recur_mode_completion)
                                )
                                modes.forEach { (mode, modeLabel) ->
                                    val selected = activeRule.scheduleMode == mode
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = ZeroDimens.ToolbarControl)
                                            .clip(ZeroSmallShape)
                                            .background(if (selected) colors.accentSubtle else androidx.compose.ui.graphics.Color.Transparent)
                                            .then(
                                                if (selected) Modifier.hairlineBorder(shape = ZeroSmallShape, color = colors.accent)
                                                else Modifier
                                            )
                                            .clickable {
                                                haptics.reorderTick()
                                                val updatedRule = if (mode == RecurrenceRule.ScheduleMode.AFTER_COMPLETION) {
                                                    activeRule.copy(
                                                        byDays = emptySet(),
                                                        byMonthDay = null,
                                                        scheduleMode = mode
                                                    )
                                                } else {
                                                    activeRule.copy(scheduleMode = mode)
                                                }
                                                onUpdateRecurrenceRule(task, updatedRule.toRruleString())
                                            }
                                            .padding(horizontal = 8.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = modeLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) colors.accent else colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Text(
                                text = stringResource(
                                    if (activeRule.scheduleMode == RecurrenceRule.ScheduleMode.AFTER_COMPLETION) {
                                        R.string.recur_mode_completion_hint
                                    } else {
                                        R.string.recur_mode_fixed_hint
                                    }
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showCustomRruleEditor) {
                    val parsedCustom = remember(customRruleDraft) { RecurrenceRule.parse(customRruleDraft) }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(ZeroSmallShape)
                                    .background(colors.background)
                                    .hairlineBorder(
                                        shape = ZeroSmallShape,
                                        color = if (parsedCustom != null) colors.accent else colors.hairlineBorder
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                BasicTextField(
                                    value = customRruleDraft,
                                    onValueChange = { customRruleDraft = it },
                                    singleLine = true,
                                    textStyle = tabular.timestamp.copy(color = colors.textPrimary),
                                    cursorBrush = SolidColor(colors.accent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(ZeroSmallShape)
                                    .background(if (parsedCustom != null) colors.accent else colors.surfaceElevated)
                                    .clickable(enabled = parsedCustom != null) {
                                        val normalized = parsedCustom?.toRruleString() ?: return@clickable
                                        haptics.confirm()
                                        onUpdateRecurrenceRule(task, normalized)
                                        showCustomRruleEditor = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.action_apply),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (parsedCustom != null) colors.onAccent else colors.textMuted
                                )
                            }
                        }
                        Text(
                            text = parsedCustom?.let {
                                stringResource(R.string.recur_parsed_preview, it.toDisplayLabel(activeLocale))
                            } ?: stringResource(R.string.recur_rrule_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (parsedCustom != null) colors.accent else colors.textMuted
                        )
                    }
                }
            }

            task.rootProjectStartMonth?.let { month ->
                TaskProjectMonthRow(month) {
                    haptics.reorderTick()
                    showProjectMonthDialog = true
                }
            }

            // Tags Section
            TaskDetailSection(stringResource(R.string.detail_tags)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    task.tags.forEach { tag ->
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(ZeroSmallShape)
                                .background(colors.surface)
                                .hairlineBorder(shape = ZeroSmallShape)
                                .padding(start = 10.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "#${tagPathById[tag.id] ?: tag.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                modifier = Modifier.clickable {
                                    haptics.reorderTick()
                                    onSelectTag(tag.id)
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(ZeroSmallShape)
                                    .clickable { onRemoveTag(task.id, tag.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_remove_tag),
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(140.dp)
                            .height(34.dp)
                            .clip(ZeroSmallShape)
                            .background(colors.surface)
                            .hairlineBorder(shape = ZeroSmallShape)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (newTagDraft.isEmpty()) {
                            Text(
                                text = stringResource(R.string.detail_add_tag_placeholder),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textMuted,
                                maxLines = 1
                            )
                        }
                        BasicTextField(
                            value = newTagDraft,
                            onValueChange = { newTagDraft = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val clean = newTagDraft.trim().removePrefix("#")
                                    if (clean.isNotEmpty()) {
                                        onAddTag(task.id, clean)
                                        newTagDraft = ""
                                    }
                                }
                            )
                        )
                    }
                }

                val attachedIds = remember(task.tags) { task.tags.map { it.id }.toSet() }
                val parentTagIds = remember(parentTask) { parentTask?.tags?.map { it.id }?.toSet().orEmpty() }
                val tagSuggestions = remember(allTags, attachedIds, parentTagIds, newTagDraft, tagPathById) {
                    val q = newTagDraft.trim().removePrefix("#").lowercase()
                    allTags.asSequence()
                        .filter { it.id !in attachedIds }
                        .map { it to (tagPathById[it.id] ?: it.name) }
                        .filter { (_, path) -> q.isEmpty() || path.lowercase().contains(q) }
                        .sortedWith(
                            compareBy<Pair<TagItem, String>>(
                                { if (it.first.id in parentTagIds) 0 else 1 },
                                { it.second.lowercase() }
                            )
                        )
                        .take(12)
                        .toList()
                }
                if (tagSuggestions.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tagSuggestions.forEach { (candidate, path) ->
                            val isFromParent = candidate.id in parentTagIds
                            Box(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(ZeroSmallShape)
                                    .background(if (isFromParent) colors.accentSubtle else colors.background)
                                    .hairlineBorder(
                                        shape = ZeroSmallShape,
                                        color = if (isFromParent) colors.accent.copy(alpha = 0.55f) else colors.hairlineBorder
                                    )
                                    .clickable {
                                        haptics.reorderTick()
                                        onAddTag(task.id, path)
                                        newTagDraft = ""
                                    }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "+ #$path",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isFromParent) colors.accent else colors.textSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Per-Task Place Trigger Timing Override (shown whenever task belongs to any Place Tag)
                val allTagsById = remember(allTags) { allTags.associateBy { it.id } }
                val attachedPlaceTags = remember(task.tags, allTagsById) {
                    val found = LinkedHashMap<String, TagItem>()
                    task.tags.forEach { attached ->
                        var cursor: TagItem? = allTagsById[attached.id] ?: attached
                        val visited = HashSet<String>()
                        while (cursor != null && visited.add(cursor.id)) {
                            if (cursor.isPlaceTag) {
                                found.putIfAbsent(cursor.id, cursor)
                            }
                            cursor = cursor.parentId?.let { allTagsById[it] }
                        }
                    }
                    found.values.toList()
                }
                if (attachedPlaceTags.isNotEmpty()) {
                    val primaryPlaceTag = attachedPlaceTags.first()
                    val defaultModeTextRes = when (primaryPlaceTag.placeTriggerMode) {
                        PlaceTriggerMode.ENTER -> R.string.place_trigger_enter
                        PlaceTriggerMode.EXIT -> R.string.place_trigger_exit
                        PlaceTriggerMode.BOTH -> R.string.place_trigger_both
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.detail_place_trigger_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textMuted
                                )
                            }
                            Text(
                                text = "#${tagPathById[primaryPlaceTag.id] ?: primaryPlaceTag.name} · ${stringResource(defaultModeTextRes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val timingOptions: List<Pair<PlaceTriggerMode?, Int>> = listOf(
                                null to R.string.place_trigger_follow_tag,
                                PlaceTriggerMode.ENTER to R.string.place_trigger_enter,
                                PlaceTriggerMode.EXIT to R.string.place_trigger_exit,
                                PlaceTriggerMode.BOTH to R.string.place_trigger_both
                            )
                            timingOptions.forEach { (mode, labelRes) ->
                                val selected = task.placeTriggerOverride == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(ZeroSmallShape)
                                        .background(if (selected) colors.accentSubtle else colors.surface)
                                        .hairlineBorder(
                                            shape = ZeroSmallShape,
                                            color = if (selected) colors.accent else colors.hairlineBorder
                                        )
                                        .clickable {
                                            haptics.reorderTick()
                                            onUpdatePlaceTriggerOverride(task, mode)
                                        }
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) colors.accent else colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            TaskDetailSection(stringResource(R.string.detail_assignee)) {
                var customAssignee by rememberSaveable(task.id, task.assigneeName) {
                    mutableStateOf(task.assigneeName.orEmpty())
                }
                val collaboratorNames = remember(installmentTasks, currentAccountNickname) {
                    buildList {
                        currentAccountNickname?.takeIf { it.isNotBlank() }?.let(::add)
                        addAll(installmentTasks.mapNotNull { it.assigneeName?.takeIf(String::isNotBlank) })
                    }.distinctBy { it.lowercase() }.take(6)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    androidx.compose.material3.FilterChip(
                        selected = task.assigneeName.isNullOrBlank(),
                        enabled = !isReadOnly,
                        onClick = { onUpdateAssignee(task, null, null) },
                        label = { Text(stringResource(R.string.assignee_unassigned)) }
                    )
                    collaboratorNames.forEach { name ->
                        val isMe = currentAccountNickname != null && name.equals(currentAccountNickname, ignoreCase = true)
                        val selected = task.assigneeName.equals(name, ignoreCase = true)
                        androidx.compose.material3.FilterChip(
                            selected = selected,
                            enabled = !isReadOnly,
                            onClick = {
                                val targetId = if (isMe) currentAccountId else null
                                onUpdateAssignee(task, targetId, name)
                            },
                            label = {
                                Text(if (isMe) stringResource(R.string.assignee_me, name) else name)
                            }
                        )
                    }
                }
                if (!isReadOnly) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.OutlinedTextField(
                            value = customAssignee,
                            onValueChange = { customAssignee = it },
                            placeholder = { Text(stringResource(R.string.assignee_custom_hint)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        androidx.compose.material3.TextButton(
                            enabled = customAssignee.trim().isNotEmpty(),
                            onClick = {
                                val name = customAssignee.trim()
                                val isMe = currentAccountNickname != null && name.equals(currentAccountNickname, ignoreCase = true)
                                onUpdateAssignee(task, if (isMe) currentAccountId else null, name)
                            },
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text(stringResource(R.string.action_apply))
                        }
                    }
                }
            }

            TaskDetailSection(stringResource(R.string.detail_comments_title)) {
                var commentDraft by rememberSaveable(task.id) { mutableStateOf("") }
                if (comments.isEmpty()) {
                    Text(
                        text = stringResource(R.string.comment_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        comments.forEach { item ->
                            val isActivity = item.kind == TaskCommentKind.ACTIVITY
                            val timestamp = remember(item.createdAt) {
                                java.text.DateFormat.getDateTimeInstance(
                                    java.text.DateFormat.SHORT,
                                    java.text.DateFormat.SHORT
                                ).format(java.util.Date(item.createdAt))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ZeroSmallShape)
                                    .background(if (isActivity) colors.surfaceElevated else colors.surface)
                                    .hairlineBorder(shape = ZeroSmallShape)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${item.authorName} · $timestamp",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary
                                    )
                                    Text(
                                        text = item.body,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isActivity) colors.accent else colors.textPrimary
                                    )
                                }
                                val isAuthor = currentAccountNickname == null || item.authorName.equals(currentAccountNickname, ignoreCase = true)
                                if (!isActivity && isAuthor) {
                                    IconButton(
                                        onClick = { onDeleteComment(item.id) },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.action_delete),
                                            tint = colors.textMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.OutlinedTextField(
                        value = commentDraft,
                        onValueChange = { commentDraft = it },
                        placeholder = { Text(stringResource(R.string.comment_input_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.TextButton(
                        enabled = commentDraft.trim().isNotEmpty(),
                        onClick = {
                            onAddComment(task.id, commentDraft)
                            commentDraft = ""
                        },
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text(stringResource(R.string.comment_send))
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showProjectMonthDialog && task.parentTaskId == null) {
        TaskProjectMonthDialog(
            task = task,
            currentDate = currentDate,
            onSave = { month ->
                showProjectMonthDialog = false
                onSetProjectStartMonth(task, month)
            },
            onDismiss = { showProjectMonthDialog = false }
        )
    }

    if (showPlanDialog) {
        TaskPlanDialog(
            initialDate = plannedDate ?: currentDate,
            initialStartMinute = task.plannedStartMinute,
            estimatedMinutes = task.estimatedMinutes,
            onSave = { date, minute ->
                showPlanDialog = false
                onPlanTask(task, date, minute)
            },
            onClear = if (task.plannedDate != null) {
                {
                    showPlanDialog = false
                    onPlanTask(task, null, null)
                }
            } else {
                null
            },
            onDismiss = { showPlanDialog = false }
        )
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            folderTree = folderTree,
            currentFolderId = task.folderId,
            folderColorHexById = folderColorHexById,
            folderFullPathById = folderFullPathById,
            onSelectFolder = { targetFolderId ->
                haptics.confirm()
                onMoveTaskToFolder(task.id, targetFolderId)
            },
            onDismiss = { showFolderPicker = false }
        )
    }
}

@Composable
private fun QuickDateOptionTile(
    title: String,
    dateHint: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    Column(
        modifier = Modifier
            .clip(ZeroSmallShape)
            .background(if (selected) colors.accentSubtle else colors.background)
            .hairlineBorder(
                shape = ZeroSmallShape,
                color = if (selected) colors.accent else colors.hairlineBorder
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) colors.accent else colors.textPrimary
        )
        Text(
            text = dateHint,
            style = tabular.dateCompact,
            color = if (selected) colors.accent else colors.textMuted
        )
    }
}

@Composable
private fun ModeSegmentChip(
    label: String,
    selected: Boolean,
    minHeight: Dp = 44.dp,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    Box(
        modifier = Modifier
            .clip(ZeroSmallShape)
            .then(if (selected) Modifier.hairlineDividerBottom(color = colors.accent) else Modifier)
            .clickable(onClick = onClick)
            .heightIn(min = minHeight)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) colors.accent else colors.textMuted
        )
    }
}

@Composable
private fun QuickChip(
    label: String,
    selected: Boolean = false,
    useTabular: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(ZeroSmallShape)
            .background(if (selected) colors.accentSubtle else colors.background)
            .hairlineBorder(
                shape = ZeroSmallShape,
                color = if (selected) colors.accent else colors.hairlineBorder
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = if (useTabular) tabular.dateCompact else MaterialTheme.typography.labelSmall,
            color = if (selected) colors.accent else colors.textSecondary
        )
    }
}

private val deadlineReminderPresets = listOf(
    R.string.reminder_on_time to 0, R.string.reminder_5m_before to 5,
    R.string.reminder_15m_before to 15, R.string.reminder_1h_before to 60,
    R.string.reminder_1d_before to 1440, R.string.reminder_7d_before to 7 * 1440,
    R.string.reminder_14d_before to 14 * 1440
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskDeadlineReminder(
    task: TaskItem,
    defaultAllDayReminderMinutes: Int,
    zoneId: ZoneId,
    onSetPendingReminderRule: ((String?) -> Unit)? = null,
    onSetReminders: ((List<Long>) -> Unit)? = null,
    onSetReminder: (Long?) -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()
    val context = LocalContext.current
    if (task.dueDate == null && task.installmentReminderRule != null && !task.reminderDisabled) {
        val touchTarget = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
        TaskDetailSection(stringResource(R.string.detail_reminder)) {
            Text(stringResource(R.string.installment_reminder_pending), style = MaterialTheme.typography.bodyMedium)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickChip(
                    label = stringResource(R.string.reminder_off),
                    selected = false,
                    modifier = touchTarget
                ) {
                    haptics.reorderTick()
                    onSetReminder(null)
                }
                if (onSetPendingReminderRule != null) {
                    val clock = defaultAllDayReminderMinutes.coerceIn(0, 1439)
                    deadlineReminderPresets.forEach { (label, minutes) ->
                        val active = task.installmentReminderRule.startsWith("preset:$minutes:")
                        QuickChip(stringResource(label), selected = active, modifier = touchTarget) {
                            haptics.reorderTick()
                            onSetPendingReminderRule("preset:$minutes:$clock")
                        }
                    }
                }
            }
        }
    }
    if (task.dueDate != null) {
        val defaultReminderTime = LocalTime.of(
            (defaultAllDayReminderMinutes / 60).coerceIn(0, 23),
            (defaultAllDayReminderMinutes % 60).coerceIn(0, 59)
        )
        val baseDate = Instant.ofEpochMilli(task.dueDate).atZone(zoneId).toLocalDate()
        val locale = LocalConfiguration.current.locales[0]
        val presetTimes = deadlineReminderPresets.map { (label, minutes) ->
            label to TaskReminderTiming.trigger(task.dueDate, task.isAllDay, minutes, defaultAllDayReminderMinutes, zoneId)
        }
        val activeReminders = task.allReminderMillis
        val activeSet = activeReminders.toSet()
        val presetSet = presetTimes.map { it.second }.toSet()
        val shortFmt = remember(locale, zoneId) {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).withZone(zoneId)
        }
        val reminderSummaryText = when (activeReminders.size) {
            0 -> null
            1 -> shortFmt.format(Instant.ofEpochMilli(activeReminders.first()))
            else -> "${shortFmt.format(Instant.ofEpochMilli(activeReminders.first()))} (+${activeReminders.size - 1})"
        }
        val customReminders = activeReminders.filter { it !in presetSet }
        val isCustomSelected = customReminders.isNotEmpty()
        val touchTarget = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)

        fun toggleTrigger(trigger: Long) {
            if (onSetReminders != null) {
                val next = if (trigger in activeSet) {
                    activeReminders.filterNot { it == trigger }
                } else {
                    (activeReminders + trigger).distinct().sorted().take(TaskItem.MAX_REMINDERS)
                }
                onSetReminders(next)
            } else {
                onSetReminder(trigger)
            }
        }

        TaskDetailSection(stringResource(R.string.detail_reminder), trailing = {
            if (reminderSummaryText != null) {
                Text(reminderSummaryText, style = tabular.dateCompact, color = colors.accent)
            }
        }) {
            if (activeReminders.size > 1) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    activeReminders.forEach { trigger ->
                        QuickChip(
                            label = "${shortFmt.format(Instant.ofEpochMilli(trigger))} ×",
                            selected = true,
                            useTabular = true,
                            modifier = touchTarget
                        ) {
                            haptics.reorderTick()
                            toggleTrigger(trigger)
                        }
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickChip(
                    label = stringResource(R.string.reminder_off),
                    selected = activeReminders.isEmpty(),
                    modifier = touchTarget
                ) {
                    haptics.reorderTick()
                    if (onSetReminders != null) onSetReminders(emptyList()) else onSetReminder(null)
                }
                presetTimes.forEach { (label, trigger) ->
                    QuickChip(stringResource(label), selected = trigger in activeSet, modifier = touchTarget) {
                        haptics.reorderTick()
                        toggleTrigger(trigger)
                    }
                }
                val customLabel = if (isCustomSelected) {
                    Instant.ofEpochMilli(customReminders.first())
                        .atZone(zoneId)
                        .toLocalTime()
                        .format(DateTimeFormatter.ofPattern("HH:mm"))
                } else {
                    stringResource(R.string.reminder_custom_time)
                }
                QuickChip(
                    label = customLabel,
                    selected = isCustomSelected,
                    useTabular = isCustomSelected,
                    modifier = touchTarget
                ) {
                    val initTime = activeReminders.firstOrNull()?.let {
                        Instant.ofEpochMilli(it).atZone(zoneId).toLocalTime()
                    } ?: defaultReminderTime
                    android.app.TimePickerDialog(
                        context,
                        { _, hour, minute ->
                            val pickedMillis = LocalDateTime.of(baseDate, LocalTime.of(hour, minute))
                                .atZone(zoneId)
                                .toInstant()
                                .toEpochMilli()
                            haptics.confirm()
                            if (onSetReminders != null) {
                                val next = (activeReminders + pickedMillis).distinct().sorted().take(TaskItem.MAX_REMINDERS)
                                onSetReminders(next)
                            } else {
                                onSetReminder(pickedMillis)
                            }
                        },
                        initTime.hour,
                        initTime.minute,
                        true
                    ).show()
                }
            }
            if (activeReminders.size >= TaskItem.MAX_REMINDERS) {
                Text(
                    text = stringResource(R.string.reminder_multi_limit),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
            }
        }
    }
}

@Composable
private fun TaskPriorityMenu(priority: TaskPriority, onSelect: (TaskPriority) -> Unit) {
    val colors = ZeroTheme.colors
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.detail_priority)
    val value = priorityTextLabel(priority, PriorityDisplayStyle.WORDS)
    val tint = when (priority) {
        TaskPriority.URGENT -> colors.priorityUrgent
        TaskPriority.HIGH -> colors.priorityHigh
        TaskPriority.MEDIUM -> colors.priorityMedium
        TaskPriority.NONE -> colors.textSecondary
    }
    Box {
        Row(
            modifier = Modifier
                .widthIn(min = 48.dp, max = 120.dp)
                .heightIn(min = 48.dp)
                .clip(ZeroSmallShape)
                .clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = "$label, $value" }
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Flag, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            if (priority == TaskPriority.NONE) {
                Text(label, color = tint, style = MaterialTheme.typography.labelMedium)
            } else {
                ZeroPriorityBadge(priority, color = tint, isSelector = true)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            TaskPriority.entries.forEach { level ->
                DropdownMenuItem(
                    text = { Text(priorityTextLabel(level, PriorityDisplayStyle.WORDS)) },
                    trailingIcon = { if (level == priority) Icon(Icons.Rounded.Check, null) },
                    onClick = { open = false; onSelect(level) }
                )
            }
        }
    }
}

@Composable
private fun TaskEffortMenu(minutes: Int?, onSelect: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val value = minutes?.let { stringResource(R.string.web_min, it) } ?: stringResource(R.string.plan_unset)
    Box(propagateMinConstraints = true) {
        TaskSummaryField(stringResource(R.string.detail_estimate), value, minutes != null) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            EffortTier.entries.forEach { tier ->
                DropdownMenuItem(
                    text = { Text("${stringResource(tier.durationRes)} · ${stringResource(tier.labelRes)}") },
                    trailingIcon = { if (minutes == tier.minutes) Icon(Icons.Rounded.Check, null) },
                    onClick = { open = false; onSelect(tier.minutes) }
                )
            }
            if (minutes != null) {
                DropdownMenuItem(text = { Text(stringResource(R.string.action_clear)) }, onClick = {
                    open = false
                    onSelect(null)
                })
            }
        }
    }
}

@Composable
internal fun TaskDetailSection(
    title: String,
    trailing: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().hairlineDividerTop(color = ZeroTheme.colors.hairlineBorder.copy(alpha = 0.6f))) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = ZeroTheme.colors.textSecondary)
            trailing()
        }
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun Modifier.detailInputSurface(): Modifier = fillMaxWidth()
    .heightIn(min = 48.dp)
    .clip(ZeroSmallShape)
    .background(ZeroTheme.colors.surface)
    .hairlineBorder(shape = ZeroSmallShape, color = ZeroTheme.colors.hairlineBorder.copy(alpha = 0.65f))
    .padding(horizontal = 12.dp, vertical = 8.dp)

@Composable
private fun DetailTextInput(value: String, hint: String, singleLine: Boolean = false, onValueChange: (String) -> Unit) {
    val colors = ZeroTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { input ->
            Box(modifier = Modifier.detailInputSurface(), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
                input()
            }
        }
    )
}
