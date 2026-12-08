package com.zero.todo.feature.main

import com.zero.todo.core.common.InstallmentRule
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowWidthSizeClass
import com.zero.todo.R
import com.zero.todo.data.backup.BackupRestorePreview
import com.zero.todo.core.designsystem.HapticIntensity
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.core.designsystem.ZeroCapsuleShape
import com.zero.todo.core.designsystem.ZeroMotion
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerEnd
import com.zero.todo.core.designsystem.hairlineDividerStart
import com.zero.todo.core.designsystem.hairlineDividerTop
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.core.geofence.GeofencePermissionState
import com.zero.todo.core.nlp.QuickInputParser
import com.zero.todo.data.ai.AiAudioPayload
import com.zero.todo.data.ai.AiBreakdownDialogState
import com.zero.todo.data.ai.AiCaptureDialogState
import com.zero.todo.data.ai.AiCapturedTaskDraft
import com.zero.todo.data.ai.AiConfig
import com.zero.todo.data.ai.AiImagePayload
import com.zero.todo.data.ai.AiSubtaskDraft
import com.zero.todo.data.ai.AiTestStatus
import com.zero.todo.data.backup.WebDavConfig
import com.zero.todo.data.preferences.NotificationPreferences
import com.zero.todo.data.preferences.SavedVaultFilterView
import com.zero.todo.domain.model.AntiMisclickMode
import com.zero.todo.domain.model.AppLanguage
import com.zero.todo.domain.model.AtlasMapSettings
import com.zero.todo.domain.model.CalendarEvent
import com.zero.todo.domain.model.CalendarWeekStart
import com.zero.todo.domain.model.ExecuteTheme
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.Folder
import com.zero.todo.domain.model.FolderNode
import com.zero.todo.domain.model.FolderPathDisplayMode
import com.zero.todo.domain.model.PlaceTriggerMode
import com.zero.todo.domain.model.PriorityDisplayStyle
import com.zero.todo.domain.model.TagItem
import com.zero.todo.domain.model.TagPlace
import com.zero.todo.domain.model.TaskFileItem
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskSortMode
import com.zero.todo.domain.model.TaskTemplate
import com.zero.todo.domain.model.TaskSwipeAction
import com.zero.todo.domain.model.TaskSwipeDirection
import com.zero.todo.domain.model.WorkspaceMode
import com.zero.todo.feature.calendar.CalendarPane
import com.zero.todo.feature.calendar.CalendarViewMode
import com.zero.todo.feature.ai.AiBreakdownDialog
import com.zero.todo.feature.ai.AiCaptureDialog
import com.zero.todo.feature.focus.SingleTaskFocusOverlay
import com.zero.todo.feature.folder.CreateFolderDialog
import com.zero.todo.feature.folder.CreateTagDialog
import com.zero.todo.feature.folder.DeleteFolderConfirmDialog
import com.zero.todo.feature.folder.DeleteTagConfirmDialog
import com.zero.todo.feature.folder.FolderActionMenuDialog
import com.zero.todo.feature.folder.FolderTreePanel
import com.zero.todo.feature.folder.NavigationDestination
import com.zero.todo.feature.folder.RenameFolderDialog
import com.zero.todo.feature.folder.RenameTagDialog
import com.zero.todo.feature.folder.SmartViewCounts
import com.zero.todo.feature.folder.TagActionMenuDialog
import com.zero.todo.feature.folder.TaskContextMenuDialog
import com.zero.todo.core.common.RecurrenceRule
import com.zero.todo.feature.folder.TagPlaceConfigDialog
import com.zero.todo.feature.matrix.MatrixPane
import com.zero.todo.feature.execute.ExecuteHostScreen
import com.zero.todo.feature.execute.ExecuteUiState
import com.zero.todo.feature.execute.MonolithBlack
import com.zero.todo.feature.execute.AtlasAccent
import com.zero.todo.feature.settings.BackupUiStatus
import com.zero.todo.feature.settings.SettingsOverlay
import com.zero.todo.feature.taskdetail.TaskDetailPane
import com.zero.todo.feature.taskdetail.TaskParentPickerDialog
import com.zero.todo.feature.tasklist.TaskListPane
import com.zero.todo.feature.tasklist.TaskTemplatesDialog
import com.zero.todo.feature.tasklist.UndoBannerState
import com.zero.todo.feature.tasklist.UndoCapsule
import com.zero.todo.feature.tasklist.UndoType
import com.zero.todo.feature.trash.TrashPane
import com.zero.todo.feature.triage.TriageDeckOverlay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class ZeroShellCallbacks(
    val onSetWorkspaceMode: (WorkspaceMode) -> Unit = {},
    val onSetExecuteTheme: (ExecuteTheme) -> Unit = {},
    val onSetAtlasMapSettings: (AtlasMapSettings) -> Unit = {},
    val onSelectFocusedRunwayTask: (String) -> Unit = {},
    val onFocusPreviousRunwayTask: () -> Unit = {},
    val onFocusNextRunwayTask: () -> Unit = {},
    val onSetDailyCapacityMinutes: (Int) -> Unit = {},
    val onOpenTriage: () -> Unit = {},
    val onCloseTriage: () -> Unit = {},
    val onSkipRunwayTask: (TaskItem) -> Unit = {},
    val onOpenTaskDetailFromNow: (TaskItem) -> Unit = {},
    val onUpdateTaskFirstStep: (TaskItem, String?) -> Unit = { _, _ -> },
    val onCompleteFirstStepAndStartFlow: (TaskItem) -> Unit = {},
    val onUpdateTaskEffort: (TaskItem, Int?) -> Unit = { _, _ -> },
    val onTriageScheduleToday: (TaskItem) -> Unit = {},
    val onTriageDeferTomorrow: (TaskItem) -> Unit = {},
    val onTriageChangeDeadline: (TaskItem, LocalDate) -> Unit = { _, _ -> },
    val onTriageMoveToFolder: (TaskItem, String?) -> Unit = { _, _ -> },
    val onTriageSkip: (TaskItem) -> Unit = {},
    val onPlanTask: (TaskItem, LocalDate?, Int?) -> Unit = { _, _, _ -> },
    val onSetProjectStartMonth: (TaskItem, YearMonth?) -> Unit = { _, _ -> },
    val onStartTaskNow: (TaskItem) -> Unit = {},
    val onChangeVaultFilter: (String?) -> Unit = {},
    val onSetHideCompletedTasks: (Boolean) -> Unit = {},
    val onSaveVaultFilter: (String) -> Unit = {},
    val onSaveNamedVaultFilter: (String, String) -> Unit = { _, _ -> },
    val onDeleteNamedVaultFilter: (String) -> Unit = {},
    val onApplySavedFilterView: (SavedVaultFilterView) -> Unit = {},
    val onBatchMove: suspend (List<String>, String?) -> Unit = { _, _ -> },
    val onBatchTag: suspend (List<String>, String) -> Unit = { _, _ -> },
    val onBatchReschedule: suspend (List<String>, LocalDate) -> Unit = { _, _ -> },
    val onCreateTag: (name: String, parentId: String?) -> Unit = { _, _ -> },
    val onToggleTagExpanded: (tagId: String, isExpanded: Boolean) -> Unit = { _, _ -> },
    val onRenameTag: (tagId: String, newName: String) -> Unit = { _, _ -> },
    val onDeleteTag: (tagId: String) -> Unit = {},
    val onUpdateTagPlaceConfig: (tagId: String, isPlaceTag: Boolean, triggerMode: PlaceTriggerMode) -> Unit = { _, _, _ -> },
    val onAddTagPlace: (tagId: String, label: String, address: String, lat: Double, lng: Double, radiusMeters: Int) -> Unit = { _, _, _, _, _, _ -> },
    val onUpdateTagPlace: (TagPlace) -> Unit = {},
    val onDeleteTagPlace: (String) -> Unit = {},
    val onResyncGeofences: () -> Unit = {},
    val onTestPlaceReminder: (TagItem, TagPlace) -> Unit = { _, _ -> },
    val geofencePermissionStateProvider: () -> GeofencePermissionState = { GeofencePermissionState.DENIED },
    val onSelectDestination: (NavigationDestination) -> Unit = {},
    val onSelectCalendarDate: (LocalDate) -> Unit = {},
    val onSelectCalendarViewMode: (CalendarViewMode) -> Unit = {},
    val onSelectTask: (String?) -> Unit = {},
    val onToggleIncludeSubfolders: () -> Unit = {},
    val onToggleMediumTreeExpanded: () -> Unit = {},
    val onToggleSearch: (Boolean) -> Unit = {},
    val onSearchQueryChange: (String) -> Unit = {},
    val onSetTaskSortMode: (TaskSortMode) -> Unit = {},
    val onPlanOverdueForToday: () -> Unit = {},
    val onPrefillQuickInputPriority: (TaskPriority) -> Unit = {},
    val onToggleFolderExpanded: (folderId: String, isExpanded: Boolean) -> Unit = { _, _ -> },
    val onCreateFolder: (name: String, parentId: String?, colorHex: String?) -> Unit = { _, _, _ -> },
    val onRenameFolder: (folderId: String, newName: String) -> Unit = { _, _ -> },
    val onUpdateFolderColor: (folderId: String, colorHex: String?) -> Unit = { _, _ -> },
    val onPlaceFolder: (String, String?, String?, String?) -> Unit = { _, _, _, _ -> },
    val onPlaceTag: (String, String?, String?, String?) -> Unit = { _, _, _, _ -> },
    val onDeleteFolder: (folderId: String) -> Unit = {},
    val onToggleTaskComplete: (TaskItem) -> Unit = {},
    val onMoveTaskToFolder: (taskId: String, targetFolderId: String?) -> Unit = { _, _ -> },
    val onReorderTask: (task: TaskItem, parentTaskId: String?, beforeTaskId: String?) -> Unit = { _, _, _ -> },
    val onIndentTask: (TaskItem, String) -> Unit = { _, _ -> },
    val onOutdentTask: (TaskItem) -> Unit = {},
    val onOpenTaskContext: (TaskItem, Boolean) -> Unit = { _, _ -> },
    val onSkipTaskOccurrence: (TaskItem) -> Unit = {},
    val onUpdateTaskTitleAndDescription: (task: TaskItem, title: String, description: String) -> Unit = { _, _, _ -> },
    val onUpdateTaskPriority: (task: TaskItem, priority: TaskPriority) -> Unit = { _, _ -> },
    val onUpdateTaskDueDate: (task: TaskItem, dueDateMillis: Long?, isAllDay: Boolean) -> Unit = { _, _, _ -> },
    val onUpdateTaskReminder: (task: TaskItem, reminderAtMillis: Long?) -> Unit = { _, _ -> },
    val onUpdateTaskReminders: (task: TaskItem, triggerMillisList: List<Long>) -> Unit = { _, _ -> },
    val onUpdateTaskPendingReminderRule: (task: TaskItem, rule: String?) -> Unit = { _, _ -> },
    val onUpdateTaskRecurrenceRule: (task: TaskItem, rrule: String?) -> Unit = { _, _ -> },
    val onAddSubtask: (parentTaskId: String, title: String) -> Unit = { _, _ -> },
    val onPromoteSubtask: (subtaskId: String) -> Unit = {},
    val onOpenTaskParentPicker: (TaskItem) -> Unit = {},
    val onChooseTaskParent: (String) -> Unit = {},
    val onCloseTaskParentPicker: () -> Unit = {},
    val onAddTag: (taskId: String, tagName: String) -> Unit = { _, _ -> },
    val onRemoveTag: (taskId: String, tagId: String) -> Unit = { _, _ -> },
    val onUpdateTaskPlaceTriggerOverride: (task: TaskItem, triggerMode: PlaceTriggerMode?) -> Unit = { _, _ -> },
    val onDeleteTask: (TaskItem) -> Unit = {},
    val installmentAccount: String = "",
    val onReuseChecklist: (TaskItem, String, String) -> Unit = { _, _, _ -> },
    val onNextInstallment: (TaskItem, InstallmentRule) -> Unit = { _, _ -> },
    val onDuplicateTask: (TaskItem) -> Unit = {},
    val onSaveTaskAttachment: (String, ByteArray) -> Unit = { _, _ -> },
    val onDeleteTaskAttachment: (String) -> Unit = {},
    val onAddTaskFile: (taskId: String, fileName: String, mimeType: String, data: ByteArray, onResult: (Boolean) -> Unit) -> Unit = { _, _, _, _, _ -> },
    val onDeleteTaskFile: (String) -> Unit = {},
    val onToggleSearchIncludeCompleted: (Boolean) -> Unit = {},
    val onSaveTaskAsTemplate: (taskId: String, name: String) -> Unit = { _, _ -> },
    val onInstantiateTemplate: (template: TaskTemplate, startDate: LocalDate, folderId: String?) -> Unit = { _, _, _ -> },
    val onDeleteTaskTemplate: (String) -> Unit = {},
    val onOpenTemplates: () -> Unit = {},
    val onUpdateAssignee: (TaskItem, String?, String?) -> Unit = { _, _, _ -> },
    val onAddTaskComment: (taskId: String, body: String) -> Unit = { _, _ -> },
    val onDeleteTaskComment: (String) -> Unit = {},
    val onMarkActivityRead: () -> Unit = {},
    val onRestoreDeletedTask: (String) -> Unit = {},
    val trashTreeIds: suspend (String) -> Set<String> = { emptySet() },
    val onPermanentlyDeleteTask: suspend (String, Set<String>) -> Boolean = { _, _ -> false },
    val onEmptyTrash: () -> Unit = {},
    val onQuickInputEdit: ((String) -> String) -> Unit = {},
    val onQuickInputSubmit: () -> Unit = {},
    val onQuickInputPlanChange: (LocalDate?) -> Unit = {},
    val onToggleContinuousEntry: () -> Unit = {},
    val onVoiceInputRecognized: (String) -> Unit = {},
    val onUndo: (UndoBannerState) -> Unit = {},
    val onUndoTimeout: (Long) -> Unit = {},
    val onUndoLastAction: () -> Boolean = { false },
    val onToggleTheme: () -> Unit = {},
    val onSetDarkTheme: (Boolean) -> Unit = {},
    val onToggleAccent: () -> Unit = {},
    val onSetAccent: (ZeroAccent) -> Unit = {},
    val onSetAntiMisclickMode: (AntiMisclickMode) -> Unit = {},
    val onSetTaskSwipeAction: (TaskSwipeDirection, TaskSwipeAction) -> Unit = { _, _ -> },
    val onSetHapticIntensity: (HapticIntensity) -> Unit = {},
    val onSetHapticsEnabled: (Boolean) -> Unit = {},
    val onSetAppLanguage: (AppLanguage) -> Unit = {},
    val onSetFolderPathDisplayMode: (FolderPathDisplayMode) -> Unit = {},
    val onSetPriorityDisplayStyle: (PriorityDisplayStyle) -> Unit = {},
    val onUpdateNotificationPreferences: (NotificationPreferences) -> Unit = {},
    val onUpdateAiConfig: (AiConfig) -> Unit = {},
    val onTestAiConnection: (AiConfig) -> Unit = {},
    val onOpenAiCapture: (initialText: String, autoLaunchCamera: Boolean, autoAnalyze: Boolean) -> Unit = { _, _, _ -> },
    val onOpenAiImage: (String, String) -> Unit = { _, _ -> },
    val onCloseAiCapture: () -> Unit = {},
    val onAnalyzeAiCapture: (sessionId: Long, text: String, image: AiImagePayload?, audio: AiAudioPayload?) -> Unit = { _, _, _, _ -> },
    val onApplyAiCapturedTasks: (sessionId: Long, drafts: List<AiCapturedTaskDraft>) -> Unit = { _, _ -> },
    val onOpenAiBreakdown: (TaskItem) -> Unit = {},
    val onCloseAiBreakdown: () -> Unit = {},
    val onRetryAiBreakdown: (sessionId: Long) -> Unit = {},
    val onApplyAiBreakdown: (
        sessionId: Long,
        task: TaskItem,
        firstStep: String?,
        estimatedMinutes: Int?,
        subtasks: List<AiSubtaskDraft>,
        checklistItems: List<String>
    ) -> Unit = { _, _, _, _, _, _ -> },
    val onUpdateWebDavConfig: (WebDavConfig) -> Unit = {},
    val onTestWebDav: (WebDavConfig) -> Unit = {},
    val onPushWebDav: () -> Unit = {},
    val onPullWebDav: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onCloseSettings: () -> Unit = {},
    val onGenerateJsonBackup: suspend () -> String = { "{}" },
    val onGenerateMarkdownExport: suspend () -> String = { "" },
    val onGenerateIcsExport: suspend () -> String = { "" },
    val onImportJsonBackup: (String) -> Unit = {},
    val onReportBackupStatus: (BackupUiStatus) -> Unit = {},
    val onConfirmBackupRestore: (BackupRestorePreview) -> Unit = {},
    val onCancelBackupRestore: () -> Unit = {},
    val onPreviewPreviousBackup: () -> Unit = {},
    val onStartFocus: (task: TaskItem?, mode: FocusMode) -> Unit = { _, _ -> },
    val onSelectFocusMode: (FocusMode) -> Unit = {},
    val onStartOrResumeFocus: () -> Unit = {},
    val onPauseFocus: () -> Unit = {},
    val onResetFocus: () -> Unit = {},
    val onContinueFocusToPomodoro: () -> Unit = {},
    val onStopStopwatchFocus: () -> Unit = {},
    val onCompleteFocusedTask: (TaskItem) -> Unit = {},
    val onExitFocus: () -> Unit = {},
    val onSetOnboardingCompleted: (Boolean) -> Unit = {},
    val onLoadStarterExample: () -> Unit = {},
    val onAccountSwitch: () -> Unit = {},
    val onSetCalendarWeekStart: (CalendarWeekStart) -> Unit = {},
    val onSaveCalendarEvent: (CalendarEvent) -> Unit = {},
    val onMoveCalendarEvent: suspend (CalendarEvent, suspend () -> Unit) -> Result<Unit> = { _, _ -> Result.failure(IllegalStateException("Calendar move unavailable")) },
    val onDeleteCalendarEvent: (CalendarEvent) -> Unit = {}
)

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun ZeroAdaptiveShell(
    uiState: MainUiState,
    callbacks: ZeroShellCallbacks,
    executeUiState: ExecuteUiState = ExecuteUiState(),
    taskParentPicker: TaskParentPickerState? = null,
    aiTestStatus: AiTestStatus? = null,
    aiCaptureState: AiCaptureDialogState = AiCaptureDialogState(),
    aiBreakdownState: AiBreakdownDialogState = AiBreakdownDialogState(),
    isAtlasMapDark: Boolean = uiState.isDarkTheme,
    onToggleAtlasMapDark: () -> Unit = {},
    windowWidthSizeClass: WindowWidthSizeClass = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass,
    modifier: Modifier = Modifier,
    invitationInbox: @Composable () -> Unit = {}
) {
    val colors = ZeroTheme.colors
    val focusManager = LocalFocusManager.current
    val haptics = rememberZeroHaptics()
    val quickInputFocusRequester = remember { FocusRequester() }

    var createFolderParent by remember { mutableStateOf<Folder?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var folderMenuTarget by remember { mutableStateOf<Folder?>(null) }
    var renameTargetFolder by remember { mutableStateOf<Folder?>(null) }
    var deleteTargetFolder by remember { mutableStateOf<Folder?>(null) }

    var tagMenuTarget by remember { mutableStateOf<TagItem?>(null) }
    var createTagParent by remember { mutableStateOf<TagItem?>(null) }
    var showCreateTagDialog by remember { mutableStateOf(false) }
    var renameTargetTag by remember { mutableStateOf<TagItem?>(null) }
    var deleteTargetTag by remember { mutableStateOf<TagItem?>(null) }
    var placeConfigTargetTagId by remember { mutableStateOf<String?>(null) }
    var showGuideDialog by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    val shellCallbacks = callbacks.copy(onOpenTemplates = { showTemplatesDialog = true })

    LaunchedEffect(uiState.quickInputFocusRequestTick) {
        if (uiState.quickInputFocusRequestTick > 0L) {
            runCatching { quickInputFocusRequester.requestFocus() }
        }
    }

    val openCreateFolderDialog: (Folder?) -> Unit = { parent ->
        createFolderParent = parent
        showCreateFolderDialog = true
    }

    val openCreateTagDialog: (TagItem?) -> Unit = { parent ->
        createTagParent = parent
        showCreateTagDialog = true
    }

    // Tablet & Desktop external keyboard shortcuts (Ctrl/Cmd + N, Ctrl/Cmd + F, Esc, Ctrl/Cmd + ',', Ctrl/Cmd + 1..5)
    val rootKeyboardModifier = modifier
        .fillMaxSize()
        .onPreviewKeyEvent { keyEvent ->
            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val modPressed = keyEvent.isCtrlPressed || keyEvent.isMetaPressed

            when {
                modPressed && keyEvent.key == Key.N -> {
                    if (uiState.isSettingsOpen) callbacks.onCloseSettings()
                    if (uiState.isTriageOpen) callbacks.onCloseTriage()
                    if (uiState.focusState.isActive) callbacks.onExitFocus()
                    runCatching { quickInputFocusRequester.requestFocus() }
                    true
                }
                modPressed && keyEvent.key == Key.F -> {
                    if (uiState.isSettingsOpen) callbacks.onCloseSettings()
                    callbacks.onSetWorkspaceMode(WorkspaceMode.VAULT)
                    callbacks.onToggleSearch(!uiState.isSearchOpen)
                    true
                }
                modPressed && keyEvent.key == Key.Comma -> {
                    if (uiState.isSettingsOpen) callbacks.onCloseSettings() else callbacks.onOpenSettings()
                    true
                }
                modPressed && keyEvent.key == Key.One -> {
                    callbacks.onSetWorkspaceMode(WorkspaceMode.VAULT)
                    callbacks.onSelectDestination(NavigationDestination.Inbox)
                    true
                }
                modPressed && keyEvent.key == Key.Two -> {
                    callbacks.onSetWorkspaceMode(WorkspaceMode.VAULT)
                    callbacks.onSelectDestination(NavigationDestination.Today)
                    true
                }
                modPressed && keyEvent.key == Key.Three -> {
                    callbacks.onSetWorkspaceMode(WorkspaceMode.VAULT)
                    callbacks.onSelectDestination(NavigationDestination.Tomorrow)
                    true
                }
                modPressed && keyEvent.key == Key.Four -> {
                    callbacks.onSetWorkspaceMode(WorkspaceMode.VAULT)
                    callbacks.onSelectDestination(NavigationDestination.Next7Days)
                    true
                }
                modPressed && keyEvent.key == Key.Five -> {
                    callbacks.onSetWorkspaceMode(WorkspaceMode.VAULT)
                    callbacks.onSelectDestination(NavigationDestination.Calendar)
                    true
                }
                keyEvent.key == Key.Escape -> {
                    when {
                        uiState.isSettingsOpen -> {
                            callbacks.onCloseSettings()
                            true
                        }
                        uiState.isTriageOpen -> {
                            callbacks.onCloseTriage()
                            true
                        }
                        folderMenuTarget != null -> {
                            folderMenuTarget = null
                            true
                        }
                        tagMenuTarget != null -> {
                            tagMenuTarget = null
                            true
                        }
                        showCreateFolderDialog -> {
                            showCreateFolderDialog = false
                            true
                        }
                        renameTargetFolder != null -> {
                            renameTargetFolder = null
                            true
                        }
                        deleteTargetFolder != null -> {
                            deleteTargetFolder = null
                            true
                        }
                        showCreateTagDialog -> {
                            showCreateTagDialog = false
                            true
                        }
                        renameTargetTag != null -> {
                            renameTargetTag = null
                            true
                        }
                        deleteTargetTag != null -> {
                            deleteTargetTag = null
                            true
                        }
                        uiState.isSearchOpen -> {
                            callbacks.onToggleSearch(false)
                            true
                        }
                        uiState.focusState.isActive -> {
                            callbacks.onExitFocus()
                            true
                        }
                        uiState.selectedTaskId != null -> {
                            callbacks.onSelectTask(null)
                            true
                        }
                        else -> {
                            focusManager.clearFocus()
                            false
                        }
                    }
                }
                else -> false
            }
        }
        .onKeyEvent { keyEvent ->
            if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
            val modPressed = keyEvent.isCtrlPressed || keyEvent.isMetaPressed
            if (modPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.Z &&
                !uiState.isSettingsOpen && !uiState.focusState.isActive
            ) {
                val undone = callbacks.onUndoLastAction()
                if (undone) haptics.confirm()
                undone
            } else {
                false
            }
        }

    val isNowStage = uiState.workspaceMode == WorkspaceMode.NOW
    val isNowAtlas = isNowStage && uiState.executeTheme == ExecuteTheme.ATLAS
    val activeRunwayTaskId = uiState.focusedRunwayTaskId ?: uiState.runwayQueue.firstOrNull()?.id
    val showInlineNowFlow = isNowStage &&
        uiState.focusState.isActive &&
        uiState.focusState.task?.id == activeRunwayTaskId &&
        activeRunwayTaskId != null
    val shellBackgroundColor by animateColorAsState(
        targetValue = when {
            isNowAtlas && !isAtlasMapDark -> Color(0xFFEAEDF3)
            isNowStage -> MonolithBlack
            else -> colors.background
        },
        animationSpec = ZeroMotion.ColorSpring,
        label = "shell_stage_bg"
    )
    val modeBarAlpha by animateFloatAsState(
        targetValue = when {
            showInlineNowFlow -> 0.28f
            isNowStage && uiState.executeTheme == ExecuteTheme.MONOLITH -> 0.62f
            else -> 1f
        },
        animationSpec = ZeroMotion.FloatSpring,
        label = "mode_bar_flow_dim"
    )

    Box(
        modifier = rootKeyboardModifier
            .background(shellBackgroundColor)
            .then(if (isNowAtlas) Modifier else Modifier.statusBarsPadding())
    ) {
        if (isNowAtlas) {
            Box(modifier = Modifier.fillMaxSize()) {
                ZeroTheme(
                    darkTheme = isAtlasMapDark,
                    accent = uiState.activeAccent,
                    accentOverride = AtlasAccent,
                    hapticsEnabled = uiState.hapticsEnabled,
                    hapticIntensity = uiState.hapticIntensity
                ) {
                    ExecuteHostScreen(
                        state = executeUiState,
                        quickInputFocusRequester = quickInputFocusRequester,
                        onSelectExecuteTheme = callbacks.onSetExecuteTheme,
                        onSetAtlasMapSettings = callbacks.onSetAtlasMapSettings,
                        onSelectFocusedTask = callbacks.onSelectFocusedRunwayTask,
                        onFocusPreviousTask = callbacks.onFocusPreviousRunwayTask,
                        onFocusNextTask = callbacks.onFocusNextRunwayTask,
                        onCompleteTask = callbacks.onToggleTaskComplete,
                        onSkipTask = callbacks.onSkipRunwayTask,
                        onOpenTaskDetail = callbacks.onOpenTaskDetailFromNow,
                        onStartFocus = callbacks.onStartFocus,
                        onSelectFocusMode = callbacks.onSelectFocusMode,
                        onStartOrResumeFocus = callbacks.onStartOrResumeFocus,
                        onPauseFocus = callbacks.onPauseFocus,
                        onResetFocus = callbacks.onResetFocus,
                        onContinueFocusToPomodoro = callbacks.onContinueFocusToPomodoro,
                        onStopStopwatchFocus = callbacks.onStopStopwatchFocus,
                        onCompleteFocusedTask = callbacks.onCompleteFocusedTask,
                        onExitFocus = callbacks.onExitFocus,
                        onUpdateFirstStep = callbacks.onUpdateTaskFirstStep,
                        onCompleteFirstStepAndStartFlow = callbacks.onCompleteFirstStepAndStartFlow,
                        onUpdateEffort = callbacks.onUpdateTaskEffort,
                        onOpenTriage = callbacks.onOpenTriage,
                        onSwitchToVault = { callbacks.onSetWorkspaceMode(WorkspaceMode.VAULT) },
                        onOpenSettings = callbacks.onOpenSettings,
                        onQuickInputEdit = callbacks.onQuickInputEdit,
                        onQuickInputSubmit = callbacks.onQuickInputSubmit,
                        onQuickInputPlanChange = callbacks.onQuickInputPlanChange,
                        onToggleContinuousEntry = callbacks.onToggleContinuousEntry,
                        onVoiceInputRecognized = callbacks.onVoiceInputRecognized,
                        onOpenAiCapture = callbacks.onOpenAiCapture,
                        onOpenAiImage = callbacks.onOpenAiImage,
                        onOpenAiBreakdown = callbacks.onOpenAiBreakdown,
                        onUndo = callbacks.onUndo,
                        onUndoTimeout = callbacks.onUndoTimeout,
                        isAtlasMapDark = isAtlasMapDark,
                        onToggleAtlasMapDark = onToggleAtlasMapDark,
                        onOpenGuide = { showGuideDialog = true }
                    )
                }

                ZeroTheme(
                    darkTheme = isAtlasMapDark,
                    accent = uiState.activeAccent,
                    accentOverride = AtlasAccent,
                    hapticsEnabled = uiState.hapticsEnabled,
                    hapticIntensity = uiState.hapticIntensity
                ) {
                    Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                        invitationInbox()
                        DualStateModeBar(
                            activeMode = uiState.workspaceMode,
                            runwayCount = uiState.runwayQueue.size,
                            vaultBadgeCount = uiState.triageQueue.size,
                            isDarkStage = isAtlasMapDark,
                            frostedGlass = true,
                            onSelectMode = callbacks.onSetWorkspaceMode,
                            modifier = Modifier.graphicsLayer { alpha = modeBarAlpha }
                        )
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
            // Primary Dual-State Content: NOW (Darkroom Execution Runway) vs VAULT (Swiss-OCD Studio)
            AnimatedContent(
                targetState = uiState.workspaceMode,
                transitionSpec = {
                    (fadeIn(ZeroMotion.FloatSpring) + scaleIn(
                        initialScale = 0.96f,
                        animationSpec = ZeroMotion.FloatSpring
                    )) togetherWith (fadeOut(ZeroMotion.FloatSpring) + scaleOut(
                        targetScale = 1.03f,
                        animationSpec = ZeroMotion.FloatSpring
                    ))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "workspace_dual_state"
            ) { mode ->
                when (mode) {
                    WorkspaceMode.NOW -> {
                        ZeroTheme(
                            darkTheme = true,
                            accent = uiState.activeAccent,
                            hapticsEnabled = uiState.hapticsEnabled,
                            hapticIntensity = uiState.hapticIntensity
                        ) {
                            ExecuteHostScreen(
                                state = executeUiState,
                                quickInputFocusRequester = quickInputFocusRequester,
                                onSelectExecuteTheme = callbacks.onSetExecuteTheme,
                                onSetAtlasMapSettings = callbacks.onSetAtlasMapSettings,
                                onSelectFocusedTask = callbacks.onSelectFocusedRunwayTask,
                                onFocusPreviousTask = callbacks.onFocusPreviousRunwayTask,
                                onFocusNextTask = callbacks.onFocusNextRunwayTask,
                                onCompleteTask = callbacks.onToggleTaskComplete,
                                onSkipTask = callbacks.onSkipRunwayTask,
                                onOpenTaskDetail = callbacks.onOpenTaskDetailFromNow,
                                onStartFocus = callbacks.onStartFocus,
                                onSelectFocusMode = callbacks.onSelectFocusMode,
                                onStartOrResumeFocus = callbacks.onStartOrResumeFocus,
                                onPauseFocus = callbacks.onPauseFocus,
                                onResetFocus = callbacks.onResetFocus,
                                onContinueFocusToPomodoro = callbacks.onContinueFocusToPomodoro,
                                onStopStopwatchFocus = callbacks.onStopStopwatchFocus,
                                onCompleteFocusedTask = callbacks.onCompleteFocusedTask,
                                onExitFocus = callbacks.onExitFocus,
                                onUpdateFirstStep = callbacks.onUpdateTaskFirstStep,
                                onCompleteFirstStepAndStartFlow = callbacks.onCompleteFirstStepAndStartFlow,
                                onUpdateEffort = callbacks.onUpdateTaskEffort,
                                onOpenTriage = callbacks.onOpenTriage,
                                onSwitchToVault = { callbacks.onSetWorkspaceMode(WorkspaceMode.VAULT) },
                                onOpenSettings = callbacks.onOpenSettings,
                                onQuickInputEdit = callbacks.onQuickInputEdit,
                                onQuickInputSubmit = callbacks.onQuickInputSubmit,
                                onQuickInputPlanChange = callbacks.onQuickInputPlanChange,
                                onToggleContinuousEntry = callbacks.onToggleContinuousEntry,
                                onVoiceInputRecognized = callbacks.onVoiceInputRecognized,
                                onOpenAiCapture = callbacks.onOpenAiCapture,
                                onOpenAiImage = callbacks.onOpenAiImage,
                                onOpenAiBreakdown = callbacks.onOpenAiBreakdown,
                                onUndo = callbacks.onUndo,
                                onUndoTimeout = callbacks.onUndoTimeout,
                                isAtlasMapDark = isAtlasMapDark,
                                onToggleAtlasMapDark = onToggleAtlasMapDark,
                                onOpenGuide = { showGuideDialog = true }
                            )
                        }
                    }

                    WorkspaceMode.VAULT -> {
                        when (windowWidthSizeClass) {
                            WindowWidthSizeClass.COMPACT -> {
                                CompactSinglePaneLayout(
                                    uiState = uiState,
                                    callbacks = shellCallbacks,
                                    quickInputFocusRequester = quickInputFocusRequester,
                                    onRequestCreateFolder = openCreateFolderDialog,
                                    onRequestFolderMenu = { folderMenuTarget = it },
                                    onRequestCreateTag = openCreateTagDialog,
                                    onRequestTagMenu = { tagMenuTarget = it }
                                )
                            }

                            WindowWidthSizeClass.MEDIUM -> {
                                MediumTwoPaneLayout(
                                    uiState = uiState,
                                    callbacks = shellCallbacks,
                                    quickInputFocusRequester = quickInputFocusRequester,
                                    onRequestCreateFolder = openCreateFolderDialog,
                                    onRequestFolderMenu = { folderMenuTarget = it },
                                    onRequestCreateTag = openCreateTagDialog,
                                    onRequestTagMenu = { tagMenuTarget = it }
                                )
                            }

                            else -> {
                                ExpandedThreePaneLayout(
                                    uiState = uiState,
                                    callbacks = shellCallbacks,
                                    quickInputFocusRequester = quickInputFocusRequester,
                                    onRequestCreateFolder = openCreateFolderDialog,
                                    onRequestFolderMenu = { folderMenuTarget = it },
                                    onRequestCreateTag = openCreateTagDialog,
                                    onRequestTagMenu = { tagMenuTarget = it }
                                )
                            }
                        }
                    }
                }
            }

            if (!isNowStage) {
                UndoCapsule(
                    banner = uiState.undoBanner?.takeIf { it.undoType == UndoType.RESTORE_TASK_OCCURRENCE },
                    onUndo = callbacks.onUndo,
                    onTimeout = callbacks.onUndoTimeout,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .widthIn(max = 520.dp)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            // ZERO 2.0 Tactile Dual-State Hardware Switcher Bar (NOW <-> VAULT, 48dp touch height)
            ZeroTheme(
                darkTheme = isNowStage || uiState.isDarkTheme,
                accent = uiState.activeAccent,
                hapticsEnabled = uiState.hapticsEnabled,
                hapticIntensity = uiState.hapticIntensity
            ) {
                invitationInbox()
                DualStateModeBar(
                    activeMode = uiState.workspaceMode,
                    runwayCount = uiState.runwayQueue.size,
                    vaultBadgeCount = uiState.triageQueue.size,
                    isDarkStage = isNowStage,
                    onSelectMode = callbacks.onSetWorkspaceMode,
                    modifier = Modifier.graphicsLayer { alpha = modeBarAlpha }
                )
            }
        }
        }

        // Full-Screen 30-Second Lightning Triage Deck Overlay
        AnimatedVisibility(
            visible = uiState.isTriageOpen,
            enter = fadeIn(animationSpec = ZeroMotion.FloatSpring) +
                slideInVertically(animationSpec = ZeroMotion.IntOffsetSpring) { it / 10 },
            exit = fadeOut(animationSpec = ZeroMotion.FloatSpring) +
                slideOutVertically(animationSpec = ZeroMotion.IntOffsetSpring) { it / 10 }
        ) {
            TriageDeckOverlay(
                queue = uiState.triageSessionQueue,
                hasRemainingTasks = uiState.triageQueue.isNotEmpty(),
                currentDate = uiState.currentDate,
                isFiling = uiState.isTriageFiling,
                filingFailed = uiState.triageFilingFailed,
                quickFolders = uiState.quickFolders,
                folderTree = uiState.folderTree,
                folderColorHexById = uiState.folderColorHexById,
                folderFullPathById = uiState.folderFullPathById,
                undoBanner = uiState.undoBanner,
                onUndo = callbacks.onUndo,
                onUndoTimeout = callbacks.onUndoTimeout,
                folderBadgeById = uiState.folderBadgeById,
                onScheduleToday = callbacks.onTriageScheduleToday,
                onDeferTomorrow = callbacks.onTriageDeferTomorrow,
                onChangeDeadline = callbacks.onTriageChangeDeadline,
                onMoveToFolder = callbacks.onTriageMoveToFolder,
                onSkip = callbacks.onTriageSkip,
                onDiscardTask = callbacks.onDeleteTask,
                onDismiss = callbacks.onCloseTriage
            )
        }

        // Full-Screen Single-Task Focus Mode Overlay (used from VAULT or non-hero tasks; hero NOW task morphs inline)
        AnimatedVisibility(
            visible = uiState.focusState.isActive && !showInlineNowFlow,
            enter = fadeIn(animationSpec = ZeroMotion.FloatSpring) +
                slideInVertically(animationSpec = ZeroMotion.IntOffsetSpring) { it / 10 },
            exit = fadeOut(animationSpec = ZeroMotion.FloatSpring) +
                slideOutVertically(animationSpec = ZeroMotion.IntOffsetSpring) { it / 10 }
        ) {
            SingleTaskFocusOverlay(
                state = uiState.focusState,
                onSelectMode = callbacks.onSelectFocusMode,
                onStartOrResume = callbacks.onStartOrResumeFocus,
                onPause = callbacks.onPauseFocus,
                onReset = callbacks.onResetFocus,
                onContinueToPomodoro = callbacks.onContinueFocusToPomodoro,
                onStopStopwatch = callbacks.onStopStopwatchFocus,
                onCompleteTask = callbacks.onCompleteFocusedTask,
                onExit = callbacks.onExitFocus
            )
        }

        // Settings Overlay
        AnimatedVisibility(
            visible = uiState.isSettingsOpen,
            enter = fadeIn(animationSpec = ZeroMotion.FloatSpring) +
                slideInVertically(animationSpec = ZeroMotion.IntOffsetSpring) { it / 12 },
            exit = fadeOut(animationSpec = ZeroMotion.FloatSpring) +
                slideOutVertically(animationSpec = ZeroMotion.IntOffsetSpring) { it / 12 }
        ) {
            SettingsOverlay(
                onAccountSwitch = callbacks.onAccountSwitch,
                isDarkTheme = uiState.isDarkTheme,
                activeAccent = uiState.activeAccent,
                antiMisclickMode = uiState.antiMisclickMode,
                taskSwipeActions = uiState.taskSwipeActions,
                hapticIntensity = uiState.hapticIntensity,
                hapticsEnabled = uiState.hapticsEnabled,
                appLanguage = uiState.appLanguage,
                dailyCapacityMinutes = uiState.dailyCapacityMinutes,
                folderPathDisplayMode = uiState.folderPathDisplayMode,
                priorityDisplayStyle = uiState.priorityDisplayStyle,
                notificationPreferences = uiState.notificationPreferences,
                aiConfig = uiState.aiConfig,
                aiTestStatus = aiTestStatus,
                webDavConfig = uiState.webDavConfig,
                webDavStatus = uiState.webDavStatus,
                backupStatus = uiState.backupStatus,
                onSetDarkTheme = callbacks.onSetDarkTheme,
                onSetAccent = callbacks.onSetAccent,
                onSetAntiMisclickMode = callbacks.onSetAntiMisclickMode,
                onSetTaskSwipeAction = callbacks.onSetTaskSwipeAction,
                onSetHapticIntensity = callbacks.onSetHapticIntensity,
                onSetHapticsEnabled = callbacks.onSetHapticsEnabled,
                onSetAppLanguage = callbacks.onSetAppLanguage,
                onSetDailyCapacityMinutes = callbacks.onSetDailyCapacityMinutes,
                onSetFolderPathDisplayMode = callbacks.onSetFolderPathDisplayMode,
                onSetPriorityDisplayStyle = callbacks.onSetPriorityDisplayStyle,
                onUpdateNotificationPreferences = callbacks.onUpdateNotificationPreferences,
                onUpdateAiConfig = callbacks.onUpdateAiConfig,
                onTestAiConnection = callbacks.onTestAiConnection,
                onUpdateWebDavConfig = callbacks.onUpdateWebDavConfig,
                onTestWebDav = callbacks.onTestWebDav,
                onPushWebDav = callbacks.onPushWebDav,
                onPullWebDav = callbacks.onPullWebDav,
                onGenerateJsonBackup = callbacks.onGenerateJsonBackup,
                onGenerateMarkdownExport = callbacks.onGenerateMarkdownExport,
                onGenerateIcsExport = callbacks.onGenerateIcsExport,
                executeTheme = uiState.executeTheme,
                onSetExecuteTheme = callbacks.onSetExecuteTheme,
                calendarWeekStart = uiState.calendarWeekStart,
                onSetCalendarWeekStart = callbacks.onSetCalendarWeekStart,
                onOpenGuide = {
                    callbacks.onCloseSettings()
                    showGuideDialog = true
                },
                onImportJsonBackup = callbacks.onImportJsonBackup,
                onReportBackupStatus = callbacks.onReportBackupStatus,
                onConfirmBackupRestore = callbacks.onConfirmBackupRestore,
                onCancelBackupRestore = callbacks.onCancelBackupRestore,
                onPreviewPreviousBackup = callbacks.onPreviewPreviousBackup,
                mapSettings = uiState.atlasMapSettings,
                onSaveMapSettings = callbacks.onSetAtlasMapSettings,
                onDismiss = callbacks.onCloseSettings
            )
        }
    }

    if (showGuideDialog) {
        com.zero.todo.feature.settings.OnboardingGuideDialog(
            onLoadStarterExample = {
                callbacks.onLoadStarterExample()
                showGuideDialog = false
            },
            onDismiss = {
                callbacks.onSetOnboardingCompleted(true)
                showGuideDialog = false
            }
        )
    }

    // Folder Management Action Sheet + Dialogs
    taskParentPicker?.let { picker ->
        uiState.allActiveTasks.firstOrNull { it.id == picker.taskId }?.let { task ->
            TaskParentPickerDialog(
                task = task,
                tasks = uiState.allActiveTasks,
                folderNames = uiState.folderNameById,
                saving = picker.saving,
                failed = picker.failed,
                onSelect = callbacks.onChooseTaskParent,
                onDismiss = callbacks.onCloseTaskParentPicker
            )
        }
    }

    val availableFolderPaths = remember(uiState.folderFullPathById) {
        uiState.folderFullPathById.values.sorted()
    }
    key(aiCaptureState.sessionId) {
        val sessionId = aiCaptureState.sessionId
        AiCaptureDialog(
            state = aiCaptureState,
            aiConfig = uiState.aiConfig,
            availableFolderPaths = availableFolderPaths,
            onDismiss = callbacks.onCloseAiCapture,
            onOpenSettings = callbacks.onOpenSettings,
            onAnalyze = { text, image, audio -> callbacks.onAnalyzeAiCapture(sessionId, text, image, audio) },
            onApplyTasks = { drafts -> callbacks.onApplyAiCapturedTasks(sessionId, drafts) }
        )
    }

    key(aiBreakdownState.sessionId) {
        val sessionId = aiBreakdownState.sessionId
        AiBreakdownDialog(
            state = aiBreakdownState,
            aiConfig = uiState.aiConfig,
            onDismiss = callbacks.onCloseAiBreakdown,
            onOpenSettings = callbacks.onOpenSettings,
            onRetry = { callbacks.onRetryAiBreakdown(sessionId) },
            onApply = { task, firstStep, minutes, subtasks, checklist ->
                callbacks.onApplyAiBreakdown(sessionId, task, firstStep, minutes, subtasks, checklist)
            }
        )
    }

    val menuFolder = folderMenuTarget
    if (menuFolder != null) {
        FolderActionMenuDialog(
            folder = menuFolder,
            inheritedColorHex = uiState.folderColorHexById[menuFolder.id],
            rootProjectName = uiState.folderRootNameById[menuFolder.id],
            onSelectColor = { hex -> callbacks.onUpdateFolderColor(menuFolder.id, hex) },
            onCreateSubfolder = { openCreateFolderDialog(menuFolder) },
            onRename = { renameTargetFolder = menuFolder },
            onDelete = { deleteTargetFolder = menuFolder },
            onDismiss = { folderMenuTarget = null }
        )
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            parentFolder = createFolderParent,
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name, parentId, colorHex ->
                showCreateFolderDialog = false
                callbacks.onCreateFolder(name, parentId, colorHex)
            }
        )
    }

    val folderToRename = renameTargetFolder
    if (folderToRename != null) {
        RenameFolderDialog(
            folder = folderToRename,
            onDismiss = { renameTargetFolder = null },
            onConfirm = { folderId, newName ->
                renameTargetFolder = null
                callbacks.onRenameFolder(folderId, newName)
            }
        )
    }

    val folderToDelete = deleteTargetFolder
    if (folderToDelete != null) {
        DeleteFolderConfirmDialog(
            folder = folderToDelete,
            onDismiss = { deleteTargetFolder = null },
            onConfirmDelete = { id ->
                deleteTargetFolder = null
                callbacks.onDeleteFolder(id)
            }
        )
    }

    if (showCreateTagDialog) {
        CreateTagDialog(
            parentTag = createTagParent,
            parentPath = createTagParent?.let { uiState.tagPathById[it.id] ?: it.name },
            onDismiss = { showCreateTagDialog = false },
            onConfirm = { name, parentId ->
                showCreateTagDialog = false
                callbacks.onCreateTag(name, parentId)
            }
        )
    }

    val menuTag = tagMenuTarget
    if (menuTag != null) {
        TagActionMenuDialog(
            tag = menuTag,
            displayTitle = "#${uiState.tagPathById[menuTag.id] ?: menuTag.name}",
            onConfigurePlace = { placeConfigTargetTagId = menuTag.id },
            onCreateSubtag = { openCreateTagDialog(menuTag) },
            onRename = { renameTargetTag = menuTag },
            onDelete = { deleteTargetTag = menuTag },
            onDismiss = { tagMenuTarget = null }
        )
    }

    val placeTagWithCount = placeConfigTargetTagId?.let { id ->
        uiState.tagsWithCounts.firstOrNull { it.tag.id == id }
    }
    if (placeTagWithCount != null) {
        TagPlaceConfigDialog(
            tag = placeTagWithCount.tag,
            displayPath = uiState.tagPathById[placeTagWithCount.tag.id] ?: placeTagWithCount.tag.name,
            activeTaskCount = placeTagWithCount.activeTaskCount,
            permissionStateProvider = callbacks.geofencePermissionStateProvider,
            mapSettings = uiState.atlasMapSettings,
            darkTheme = uiState.isDarkTheme,
            onSaveMapSettings = callbacks.onSetAtlasMapSettings,
            onUpdatePlaceConfig = callbacks.onUpdateTagPlaceConfig,
            onAddPlace = callbacks.onAddTagPlace,
            onUpdatePlace = callbacks.onUpdateTagPlace,
            onDeletePlace = callbacks.onDeleteTagPlace,
            onResyncGeofences = callbacks.onResyncGeofences,
            onTestPlaceReminder = callbacks.onTestPlaceReminder,
            onDismiss = { placeConfigTargetTagId = null }
        )
    }

    val tagToRename = renameTargetTag
    if (tagToRename != null) {
        RenameTagDialog(
            tag = tagToRename,
            onDismiss = { renameTargetTag = null },
            onConfirm = { tagId, newName ->
                renameTargetTag = null
                callbacks.onRenameTag(tagId, newName)
            }
        )
    }

    val tagToDelete = deleteTargetTag
    if (tagToDelete != null) {
        DeleteTagConfirmDialog(
            tag = tagToDelete,
            onDismiss = { deleteTargetTag = null },
            onConfirmDelete = { tagId ->
                deleteTargetTag = null
                callbacks.onDeleteTag(tagId)
            }
        )
    }

    if (showTemplatesDialog) {
        val defaultFolder = (uiState.selectedDestination as? NavigationDestination.FolderView)?.folderId
        TaskTemplatesDialog(
            templates = uiState.taskTemplates,
            folderTree = uiState.folderTree,
            folderPaths = uiState.folderFullPathById,
            defaultFolderId = defaultFolder,
            today = uiState.currentDate,
            onInstantiate = callbacks.onInstantiateTemplate,
            onDeleteTemplate = callbacks.onDeleteTaskTemplate,
            onDismiss = { showTemplatesDialog = false }
        )
    }
}

/**
 * Tactile Dieter Rams / hardware-inspired bottom Dual-State Switcher Bar (NOW <-> VAULT).
 */
@Composable
private fun DualStateModeBar(
    activeMode: WorkspaceMode,
    runwayCount: Int,
    vaultBadgeCount: Int,
    isDarkStage: Boolean,
    onSelectMode: (WorkspaceMode) -> Unit,
    frostedGlass: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val haptics = rememberZeroHaptics()

    val capsuleBg = when {
        !frostedGlass -> colors.surface
        isDarkStage -> Color(0xE813161E)
        else -> Color(0xF2FFFFFF)
    }
    val capsuleBorder = when {
        !frostedGlass -> colors.hairlineBorder
        isDarkStage -> Color.White.copy(alpha = 0.10f)
        else -> Color.Black.copy(alpha = 0.07f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (frostedGlass) {
                    Modifier
                } else {
                    Modifier
                        .background(if (isDarkStage) MonolithBlack else colors.background)
                        .hairlineDividerTop()
                }
            )
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = if (frostedGlass) 10.dp else 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = if (frostedGlass) 264.dp else 360.dp)
                .fillMaxWidth()
                .height(if (frostedGlass) 44.dp else 48.dp)
                .then(
                    if (frostedGlass) {
                        Modifier.shadow(elevation = 10.dp, shape = ZeroCapsuleShape, clip = false)
                    } else {
                        Modifier
                    }
                )
                .clip(ZeroCapsuleShape)
                .background(capsuleBg)
                .hairlineBorder(shape = ZeroCapsuleShape, color = capsuleBorder)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DualModeSegment(
                icon = Icons.Rounded.Bolt,
                label = stringResource(R.string.mode_now),
                badgeCount = runwayCount,
                selected = activeMode == WorkspaceMode.NOW,
                onClick = {
                    if (activeMode != WorkspaceMode.NOW) {
                        haptics.confirm()
                        onSelectMode(WorkspaceMode.NOW)
                    }
                },
                modifier = Modifier.weight(1f)
            )
            DualModeSegment(
                icon = Icons.Rounded.FolderCopy,
                label = stringResource(R.string.mode_vault),
                badgeCount = vaultBadgeCount,
                selected = activeMode == WorkspaceMode.VAULT,
                onClick = {
                    if (activeMode != WorkspaceMode.VAULT) {
                        haptics.confirm()
                        onSelectMode(WorkspaceMode.VAULT)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DualModeSegment(
    icon: ImageVector,
    label: String,
    badgeCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography

    Row(
        modifier = modifier
            .fillMaxHeight()
            .clip(ZeroCapsuleShape)
            .background(if (selected) colors.surfaceElevated else colors.surface)
            .then(
                if (selected) Modifier.hairlineBorder(shape = ZeroCapsuleShape, color = colors.accent)
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.accent else colors.textMuted,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.textPrimary else colors.textSecondary
        )
        if (badgeCount > 0) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = badgeCount.toString().padStart(2, '0'),
                style = tabular.dateCompact,
                color = if (selected) colors.accent else colors.textMuted
            )
        }
    }
}

@Composable
private fun CenterWorkspacePane(
    uiState: MainUiState,
    callbacks: ZeroShellCallbacks,
    quickInputFocusRequester: FocusRequester,
    showDrawerButton: Boolean,
    showTreeToggleButton: Boolean,
    onOpenDrawer: () -> Unit,
    onRequestCreateFolder: (Folder?) -> Unit,
    modifier: Modifier = Modifier
) {
    var taskMenuTarget by remember(uiState.selectedDestination) { mutableStateOf<TaskItem?>(null) }
    val paneUndo = uiState.undoBanner?.takeUnless { it.undoType == UndoType.RESTORE_TASK_OCCURRENCE }
    val openTaskMenu: (TaskItem) -> Unit = { task ->
        if (!task.isCompleted || task.folderId != null || task.parentTaskId != null) {
            taskMenuTarget = task
        }
    }
    when (val dest = uiState.selectedDestination) {
        NavigationDestination.Calendar -> {
            CalendarPane(
                currentDate = uiState.currentDate,
                scheduleNowMillis = uiState.scheduleNowMillis,
                onPlanTask = callbacks.onPlanTask,
                selectedDate = uiState.calendarSelectedDate,
                viewMode = uiState.calendarViewMode,
                weekStart = uiState.calendarWeekStart,
                calendarEvents = uiState.calendarEvents,
                mapSettings = uiState.atlasMapSettings,
                onSaveMapSettings = callbacks.onSetAtlasMapSettings,
                onSaveCalendarEvent = callbacks.onSaveCalendarEvent,
                onMoveCalendarEvent = callbacks.onMoveCalendarEvent,
                onDeleteCalendarEvent = callbacks.onDeleteCalendarEvent,
                allActiveTasks = uiState.allActiveTasks,
                folderNameById = uiState.folderNameById,
                folderBadgeById = uiState.folderBadgeById,
                selectedTaskId = uiState.selectedTaskId,
                antiMisclickMode = uiState.antiMisclickMode,
                taskSwipeActions = uiState.taskSwipeActions,
                quickInputText = uiState.quickInputText,
                quickInputPlanDate = uiState.quickInputPlanDate,
                parsedQuickInput = uiState.parsedQuickInput,
                folderSuggestions = uiState.folderSuggestions,
                continuousEntryEnabled = uiState.continuousEntryEnabled,
                undoBanner = paneUndo,
                quickInputFocusRequester = quickInputFocusRequester,
                showDrawerButton = showDrawerButton,
                showTreeToggleButton = showTreeToggleButton,
                onOpenDrawer = onOpenDrawer,
                onToggleTreePanel = callbacks.onToggleMediumTreeExpanded,
                onSelectDate = callbacks.onSelectCalendarDate,
                onSelectViewMode = callbacks.onSelectCalendarViewMode,
                onToggleTaskComplete = callbacks.onToggleTaskComplete,
                onDeleteTask = callbacks.onDeleteTask,
                onSelectTask = { task -> callbacks.onSelectTask(task.id) },
                onOpenTaskActions = openTaskMenu,
                onSelectTag = { tagId -> callbacks.onSelectDestination(NavigationDestination.TagView(tagId)) },
                onQuickInputEdit = callbacks.onQuickInputEdit,
                onQuickInputSubmit = callbacks.onQuickInputSubmit,
                onQuickInputPlanChange = callbacks.onQuickInputPlanChange,
                onToggleContinuousEntry = callbacks.onToggleContinuousEntry,
                onVoiceInputRecognized = callbacks.onVoiceInputRecognized,
                aiConfigured = uiState.aiConfig.isConfigured,
                onOpenAiCapture = callbacks.onOpenAiCapture,
                onOpenAiImage = callbacks.onOpenAiImage,
                onUndo = callbacks.onUndo,
                onUndoTimeout = callbacks.onUndoTimeout,
                modifier = modifier
            )
        }

        NavigationDestination.Matrix -> {
            MatrixPane(
                allActiveTasks = uiState.allActiveTasks,
                selectedTaskId = uiState.selectedTaskId,
                showDrawerButton = showDrawerButton,
                showTreeToggleButton = showTreeToggleButton,
                onOpenDrawer = onOpenDrawer,
                onToggleTreePanel = callbacks.onToggleMediumTreeExpanded,
                onSelectTask = { task -> callbacks.onSelectTask(task.id) },
                onOpenTaskActions = openTaskMenu,
                onQuickAddWithPriority = callbacks.onPrefillQuickInputPriority,
                modifier = modifier
            )
        }

        NavigationDestination.Trash -> {
            TrashPane(
                deletedTasks = uiState.deletedTasks,
                trashTreeIds = callbacks.trashTreeIds,
                showDrawerButton = showDrawerButton,
                showTreeToggleButton = showTreeToggleButton,
                onOpenDrawer = onOpenDrawer,
                onToggleTreePanel = callbacks.onToggleMediumTreeExpanded,
                onRestoreTask = callbacks.onRestoreDeletedTask,
                onPermanentlyDeleteTask = callbacks.onPermanentlyDeleteTask,
                onEmptyTrash = callbacks.onEmptyTrash,
                modifier = modifier
            )
        }

        else -> {
            val localizedDestinationTitle = when (dest) {
                NavigationDestination.Inbox -> stringResource(R.string.nav_inbox)
                NavigationDestination.Today -> stringResource(R.string.nav_today)
                NavigationDestination.Tomorrow -> stringResource(R.string.nav_tomorrow)
                NavigationDestination.Next7Days -> stringResource(R.string.nav_next_7_days)
                NavigationDestination.Calendar -> stringResource(R.string.nav_calendar)
                NavigationDestination.AssignedToMe -> stringResource(R.string.nav_assigned_to_me)
                NavigationDestination.All -> stringResource(R.string.nav_all_tasks)
                NavigationDestination.Matrix -> stringResource(R.string.nav_matrix)
                NavigationDestination.Trash -> stringResource(R.string.nav_trash)
                is NavigationDestination.FolderView ->
                    uiState.folderNameById[dest.folderId] ?: stringResource(R.string.nav_inbox)
                is NavigationDestination.TagView ->
                    uiState.tagNameById[dest.tagId]?.let { "#$it" } ?: stringResource(R.string.nav_inbox)
            }
            TaskListPane(
                currentDate = uiState.currentDate,
                scheduleNowMillis = uiState.scheduleNowMillis,
                title = localizedDestinationTitle,
                breadcrumbs = uiState.breadcrumbs,
                selectedDestination = uiState.selectedDestination,
                includeSubfolders = uiState.includeSubfolders,
                isSearchOpen = uiState.isSearchOpen,
                searchQuery = uiState.searchQuery,
                taskSortMode = uiState.taskSortMode,
                scheduledTodayMinutes = uiState.scheduledTodayMinutes,
                overdueMinutes = uiState.overdueMinutes,
                weeklyFocusMinutes = uiState.weeklyFocusMinutes,
                focusSessions = uiState.allFocusSessions,
                allTags = uiState.tagsWithCounts.map { it.tag },
                tagPathById = uiState.tagPathById,
                folderTree = uiState.folderTree,
                folderPaths = uiState.folderFullPathById,
                hideCompletedTasks = uiState.hideCompletedTasks,
                onSetHideCompletedTasks = callbacks.onSetHideCompletedTasks,
                savedFilter = uiState.savedVaultFilter,
                activeFilter = uiState.activeVaultFilter,
                onChangeFilter = callbacks.onChangeVaultFilter,
                onSaveFilter = callbacks.onSaveVaultFilter,
                savedFilters = uiState.savedVaultFilters,
                onSaveNamedFilter = callbacks.onSaveNamedVaultFilter,
                onDeleteSavedFilter = callbacks.onDeleteNamedVaultFilter,
                onApplySavedFilterView = callbacks.onApplySavedFilterView,
                onBatchMove = callbacks.onBatchMove,
                onBatchTag = callbacks.onBatchTag,
                onBatchReschedule = callbacks.onBatchReschedule,
                dailyCapacityMinutes = uiState.dailyCapacityMinutes,
                triageCount = uiState.triageQueue.size,
                tasks = uiState.tasks,
                allActiveTasks = uiState.allActiveTasks,
                folderNameById = uiState.folderNameById,
                folderBadgeById = if (!uiState.isSearchOpen && dest is NavigationDestination.FolderView) {
                    uiState.relativeFolderBadgeById
                } else {
                    uiState.folderBadgeById
                },
                selectedTaskId = uiState.selectedTaskId,
                antiMisclickMode = uiState.antiMisclickMode,
                taskSwipeActions = uiState.taskSwipeActions,
                quickInputText = uiState.quickInputText,
                quickInputPlanDate = uiState.quickInputPlanDate,
                parsedQuickInput = uiState.parsedQuickInput,
                folderSuggestions = uiState.folderSuggestions,
                continuousEntryEnabled = uiState.continuousEntryEnabled,
                undoBanner = paneUndo,
                quickInputFocusRequester = quickInputFocusRequester,
                showDrawerButton = showDrawerButton,
                showTreeToggleButton = showTreeToggleButton,
                onOpenDrawer = onOpenDrawer,
                onToggleTreePanel = callbacks.onToggleMediumTreeExpanded,
                onSelectBreadcrumb = { id -> callbacks.onSelectDestination(NavigationDestination.FolderView(id)) },
                onToggleIncludeSubfolders = callbacks.onToggleIncludeSubfolders,
                onToggleSearch = callbacks.onToggleSearch,
                onSearchQueryChange = callbacks.onSearchQueryChange,
                searchIncludeCompleted = uiState.searchIncludeCompleted,
                onToggleSearchIncludeCompleted = callbacks.onToggleSearchIncludeCompleted,
                currentAccountId = uiState.currentAccountId,
                currentAccountNickname = uiState.currentAccountNickname,
                onSetSortMode = callbacks.onSetTaskSortMode,
                onSetProjectStartMonth = callbacks.onSetProjectStartMonth,
                onPlanOverdueForToday = callbacks.onPlanOverdueForToday,
                onOpenTriage = callbacks.onOpenTriage,
                onSelectTag = { tagId -> callbacks.onSelectDestination(NavigationDestination.TagView(tagId)) },
                onRequestCreateSubfolder = { onRequestCreateFolder(uiState.breadcrumbs.lastOrNull()) },
                onOpenFocusMode = { callbacks.onStartFocus(null, FocusMode.TWO_MIN_STARTER) },
                onToggleTaskComplete = callbacks.onToggleTaskComplete,
                onDeleteTask = callbacks.onDeleteTask,
                onIndentTask = callbacks.onIndentTask,
                onOutdentTask = callbacks.onOutdentTask,
                onOpenTaskActions = openTaskMenu,
                onSelectTask = { task -> callbacks.onSelectTask(task.id) },
                onReorderTask = callbacks.onReorderTask,
                onQuickInputEdit = callbacks.onQuickInputEdit,
                onQuickInputSubmit = callbacks.onQuickInputSubmit,
                onQuickInputPlanChange = callbacks.onQuickInputPlanChange,
                onToggleContinuousEntry = callbacks.onToggleContinuousEntry,
                onVoiceInputRecognized = callbacks.onVoiceInputRecognized,
                aiConfigured = uiState.aiConfig.isConfigured,
                onOpenAiCapture = callbacks.onOpenAiCapture,
                onOpenAiImage = callbacks.onOpenAiImage,
                onUndo = callbacks.onUndo,
                onUndoTimeout = callbacks.onUndoTimeout,
                modifier = modifier
            )
        }
    }

    taskMenuTarget?.let { task ->
        TaskContextMenuDialog(
            title = task.title,
            onOpenProject = task.folderId?.let {
                {
                    taskMenuTarget = null
                    callbacks.onOpenTaskContext(task, false)
                }
            },
            onOpenMainTask = task.parentTaskId?.let {
                {
                    taskMenuTarget = null
                    callbacks.onOpenTaskContext(task, true)
                }
            },
            onSkipOccurrence = if (!task.isCompleted && RecurrenceRule.parse(task.recurrenceRule) != null) {
                {
                    taskMenuTarget = null
                    callbacks.onSkipTaskOccurrence(task)
                }
            } else {
                null
            },
            onPlanToday = if (!task.isCompleted) {
                {
                    taskMenuTarget = null
                    callbacks.onPlanTask(
                        task, uiState.currentDate,
                        task.plannedStartMinute.takeIf { task.plannedDate == uiState.currentDate.toString() }
                    )
                }
            } else null,
            onStartNow = if (!task.isCompleted) {
                {
                    taskMenuTarget = null
                    callbacks.onStartTaskNow(task)
                }
            } else null,
            onDismiss = { taskMenuTarget = null }
        )
    }
}

@Composable
private fun BoundTaskDetailPane(
    uiState: MainUiState,
    callbacks: ZeroShellCallbacks,
    showBackButton: Boolean,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    TaskDetailPane(
        task = uiState.selectedTask,
        currentDate = uiState.currentDate,
        folderName = uiState.selectedTask?.folderId?.let { uiState.folderNameById[it] },
        folderBadge = uiState.selectedTask?.folderId?.let { uiState.folderBadgeById[it] },
        folderBreadcrumbs = uiState.selectedTask?.folderId?.let { uiState.folderBreadcrumbsById[it] }.orEmpty(),
        folderColorHexById = uiState.folderColorHexById,
        folderFullPathById = uiState.folderFullPathById,
        folderTree = uiState.folderTree,
        subtasks = uiState.selectedTaskSubtasks,
        hideCompletedTasks = uiState.hideCompletedTasks,
        attachmentJpeg = uiState.selectedAttachment,
        onSaveAttachment = callbacks.onSaveTaskAttachment,
        onDeleteAttachment = callbacks.onDeleteTaskAttachment,
        files = uiState.selectedFiles,
        onAddFile = callbacks.onAddTaskFile,
        onDeleteFile = callbacks.onDeleteTaskFile,
        onSaveAsTemplate = { task, name -> callbacks.onSaveTaskAsTemplate(task.id, name) },
        comments = uiState.selectedComments,
        currentAccountId = uiState.currentAccountId,
        currentAccountNickname = uiState.currentAccountNickname,
        onUpdateAssignee = callbacks.onUpdateAssignee,
        onAddComment = callbacks.onAddTaskComment,
        onDeleteComment = callbacks.onDeleteTaskComment,
        onMarkActivityRead = callbacks.onMarkActivityRead,
        parentTask = uiState.selectedTask?.parentTaskId?.let { id -> uiState.allActiveTasks.firstOrNull { it.id == id } },
        showBackButton = showBackButton,
        onNavigateBack = onNavigateBack,
        onToggleComplete = callbacks.onToggleTaskComplete,
        onStartFocus = { task, mode -> callbacks.onStartFocus(task, mode) },
        onPlanTask = callbacks.onPlanTask,
        onSetProjectStartMonth = callbacks.onSetProjectStartMonth,
        onStartTaskNow = callbacks.onStartTaskNow,
        onMoveTaskToFolder = callbacks.onMoveTaskToFolder,
        onUpdateTitleAndDescription = callbacks.onUpdateTaskTitleAndDescription,
        onUpdatePriority = callbacks.onUpdateTaskPriority,
        onUpdateEffort = callbacks.onUpdateTaskEffort,
        onUpdateFirstStep = callbacks.onUpdateTaskFirstStep,
        onUpdateDueDate = callbacks.onUpdateTaskDueDate,
        onUpdateReminder = callbacks.onUpdateTaskReminder,
        onUpdateReminders = callbacks.onUpdateTaskReminders,
        onUpdatePendingReminderRule = callbacks.onUpdateTaskPendingReminderRule,
        onUpdateRecurrenceRule = callbacks.onUpdateTaskRecurrenceRule,
        onAddSubtask = callbacks.onAddSubtask,
        onPromoteSubtask = callbacks.onPromoteSubtask,
        onOpenTaskParentPicker = callbacks.onOpenTaskParentPicker,
        onOpenRelatedTask = callbacks.onSelectTask,
        onAddTag = callbacks.onAddTag,
        onRemoveTag = callbacks.onRemoveTag,
        onUpdatePlaceTriggerOverride = callbacks.onUpdateTaskPlaceTriggerOverride,
        onSelectTag = { tagId ->
            callbacks.onSelectDestination(NavigationDestination.TagView(tagId))
            onNavigateBack()
        },
        onDeleteTask = callbacks.onDeleteTask,
        installmentAccount = callbacks.installmentAccount,
        installmentTasks = uiState.allActiveTasks,
        onReuseChecklist = callbacks.onReuseChecklist,
        onNextInstallment = callbacks.onNextInstallment,
        onDuplicateTask = callbacks.onDuplicateTask,
        onSkipOccurrence = callbacks.onSkipTaskOccurrence,
        onOpenAiBreakdown = callbacks.onOpenAiBreakdown,
        tagPathById = uiState.tagPathById,
        allTags = uiState.tagsWithCounts.map { it.tag },
        defaultAllDayReminderMinutes = uiState.notificationPreferences.defaultAllDayReminderMinutes,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun CompactSinglePaneLayout(
    uiState: MainUiState,
    callbacks: ZeroShellCallbacks,
    quickInputFocusRequester: FocusRequester,
    onRequestCreateFolder: (Folder?) -> Unit,
    onRequestFolderMenu: (Folder) -> Unit,
    onRequestCreateTag: (TagItem?) -> Unit,
    onRequestTagMenu: (TagItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()

    LaunchedEffect(uiState.selectedTaskId) {
        val taskId = uiState.selectedTaskId
        if (taskId != null) {
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, taskId)
        } else if (navigator.canNavigateBack()) {
            navigator.navigateBack()
        }
    }

    val drawerOpening = drawerState.isClosed && drawerState.targetValue == DrawerValue.Open
    BackHandler(
        enabled = !drawerState.isOpen && (drawerOpening || navigator.canNavigateBack()) &&
            !uiState.focusState.isActive && !uiState.isSettingsOpen && !uiState.isTriageOpen
    ) {
        if (drawerOpening) {
            scope.launch { drawerState.close() }
        } else {
            callbacks.onSelectTask(null)
            navigator.navigateBack()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        modifier = modifier,
        drawerContent = {
            ModalDrawerSheet(
                drawerState = drawerState,
                drawerContainerColor = colors.background,
                modifier = Modifier
                    .width(292.dp)
                    .hairlineDividerEnd()
            ) {
                FolderTreePanel(
                    folderTree = uiState.folderTree,
                    folderColorHexById = uiState.folderColorHexById,
                    tagsWithCounts = uiState.tagsWithCounts,
                    selectedDestination = uiState.selectedDestination,
                    smartViewCounts = uiState.smartViewCounts,
                    triageCount = uiState.triageQueue.size,
                    includeSubfolders = uiState.includeSubfolders,
                    isDarkTheme = uiState.isDarkTheme,
                    activeAccent = uiState.activeAccent,
                    onSelectDestination = { destination ->
                        callbacks.onSelectDestination(destination)
                        scope.launch { drawerState.close() }
                    },
                    onOpenTriage = {
                        scope.launch { drawerState.close() }
                        callbacks.onOpenTriage()
                    },
                    onToggleFolderExpanded = callbacks.onToggleFolderExpanded,
                    onRequestCreateFolder = onRequestCreateFolder,
                    onRequestFolderMenu = onRequestFolderMenu,
                    onToggleTagExpanded = callbacks.onToggleTagExpanded,
                    onRequestCreateTag = onRequestCreateTag,
                    onRequestTagMenu = onRequestTagMenu,
                    onPlaceFolder = callbacks.onPlaceFolder,
                    onPlaceTag = callbacks.onPlaceTag,
                    onToggleIncludeSubfolders = callbacks.onToggleIncludeSubfolders,
                    onToggleTheme = callbacks.onToggleTheme,
                    onToggleAccent = callbacks.onToggleAccent,
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        callbacks.onOpenSettings()
                    },
                    savedFilterViews = uiState.savedVaultFilters,
                    activeFilterJson = uiState.activeVaultFilter,
                    onSelectSavedFilterView = { view ->
                        callbacks.onApplySavedFilterView(view)
                        scope.launch { drawerState.close() }
                    },
                    onOpenTemplates = {
                        scope.launch { drawerState.close() }
                        callbacks.onOpenTemplates()
                    },
                    unreadActivityCount = uiState.unreadActivityCount,
                    onMarkActivityRead = callbacks.onMarkActivityRead
                )
            }
        }
    ) {
        ListDetailPaneScaffold(
            directive = navigator.scaffoldDirective,
            value = navigator.scaffoldValue,
            listPane = {
                AnimatedPane {
                    CenterWorkspacePane(
                        uiState = uiState,
                        callbacks = callbacks,
                        quickInputFocusRequester = quickInputFocusRequester,
                        showDrawerButton = true,
                        showTreeToggleButton = false,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onRequestCreateFolder = onRequestCreateFolder
                    )
                }
            },
            detailPane = {
                AnimatedPane {
                    BoundTaskDetailPane(
                        uiState = uiState,
                        callbacks = callbacks,
                        showBackButton = true,
                        onNavigateBack = {
                            callbacks.onSelectTask(null)
                            if (navigator.canNavigateBack()) {
                                navigator.navigateBack()
                            }
                        }
                    )
                }
            }
        )
    }
}

/**
 * Smart Dynamic Two-Pane Layout for Unfolded Foldables (Medium 600dp–840dp):
 * - No task selected: `[Full-Height Folder Tree | Full-Height Task List]` — zero blank right pane.
 * - Task selected: smoothly transitions to `[Full-Height Task List | Full-Height Task Detail]`,
 *   while full-height Folder Tree remains 1-tap / edge-swipe away via ModalNavigationDrawer.
 */
@Composable
private fun MediumTwoPaneLayout(
    uiState: MainUiState,
    callbacks: ZeroShellCallbacks,
    quickInputFocusRequester: FocusRequester,
    onRequestCreateFolder: (Folder?) -> Unit,
    onRequestFolderMenu: (Folder) -> Unit,
    onRequestCreateTag: (TagItem?) -> Unit,
    onRequestTagMenu: (TagItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val hasSelectedTask = uiState.selectedTask != null

    val drawerOpening = drawerState.isClosed && drawerState.targetValue == DrawerValue.Open
    BackHandler(
        enabled = !drawerState.isOpen && (drawerOpening || hasSelectedTask) &&
            !uiState.focusState.isActive && !uiState.isSettingsOpen && !uiState.isTriageOpen
    ) {
        if (drawerOpening) {
            scope.launch { drawerState.close() }
        } else {
            callbacks.onSelectTask(null)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = hasSelectedTask || !uiState.isMediumTreeExpanded,
        modifier = modifier,
        drawerContent = {
            ModalDrawerSheet(
                drawerState = drawerState,
                drawerContainerColor = colors.background,
                modifier = Modifier
                    .width(284.dp)
                    .hairlineDividerEnd()
            ) {
                FolderTreePanel(
                    folderTree = uiState.folderTree,
                    folderColorHexById = uiState.folderColorHexById,
                    tagsWithCounts = uiState.tagsWithCounts,
                    selectedDestination = uiState.selectedDestination,
                    smartViewCounts = uiState.smartViewCounts,
                    triageCount = uiState.triageQueue.size,
                    includeSubfolders = uiState.includeSubfolders,
                    isDarkTheme = uiState.isDarkTheme,
                    activeAccent = uiState.activeAccent,
                    onSelectDestination = { destination ->
                        callbacks.onSelectDestination(destination)
                        scope.launch { drawerState.close() }
                    },
                    onOpenTriage = {
                        scope.launch { drawerState.close() }
                        callbacks.onOpenTriage()
                    },
                    onToggleFolderExpanded = callbacks.onToggleFolderExpanded,
                    onRequestCreateFolder = onRequestCreateFolder,
                    onRequestFolderMenu = onRequestFolderMenu,
                    onToggleTagExpanded = callbacks.onToggleTagExpanded,
                    onRequestCreateTag = onRequestCreateTag,
                    onRequestTagMenu = onRequestTagMenu,
                    onPlaceFolder = callbacks.onPlaceFolder,
                    onPlaceTag = callbacks.onPlaceTag,
                    onToggleIncludeSubfolders = callbacks.onToggleIncludeSubfolders,
                    onToggleTheme = callbacks.onToggleTheme,
                    onToggleAccent = callbacks.onToggleAccent,
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        callbacks.onOpenSettings()
                    },
                    savedFilterViews = uiState.savedVaultFilters,
                    activeFilterJson = uiState.activeVaultFilter,
                    onSelectSavedFilterView = { view ->
                        callbacks.onApplySavedFilterView(view)
                        scope.launch { drawerState.close() }
                    },
                    onOpenTemplates = {
                        scope.launch { drawerState.close() }
                        callbacks.onOpenTemplates()
                    },
                    unreadActivityCount = uiState.unreadActivityCount,
                    onMarkActivityRead = callbacks.onMarkActivityRead
                )
            }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val sidebarWidth = (maxWidth * 0.36f).coerceIn(240.dp, 276.dp)
            val detailWidth = (maxWidth * 0.50f).coerceIn(292.dp, 400.dp)

            Row(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = !hasSelectedTask && uiState.isMediumTreeExpanded,
                    enter = expandHorizontally(animationSpec = ZeroMotion.IntSizeSpring) +
                        fadeIn(animationSpec = ZeroMotion.FloatSpring),
                    exit = shrinkHorizontally(animationSpec = ZeroMotion.IntSizeSpring) +
                        fadeOut(animationSpec = ZeroMotion.FloatSpring)
                ) {
                    FolderTreePanel(
                        folderTree = uiState.folderTree,
                        folderColorHexById = uiState.folderColorHexById,
                        tagsWithCounts = uiState.tagsWithCounts,
                        selectedDestination = uiState.selectedDestination,
                        smartViewCounts = uiState.smartViewCounts,
                        triageCount = uiState.triageQueue.size,
                        includeSubfolders = uiState.includeSubfolders,
                        isDarkTheme = uiState.isDarkTheme,
                        activeAccent = uiState.activeAccent,
                        onSelectDestination = callbacks.onSelectDestination,
                        onOpenTriage = callbacks.onOpenTriage,
                        onToggleFolderExpanded = callbacks.onToggleFolderExpanded,
                        onRequestCreateFolder = onRequestCreateFolder,
                        onRequestFolderMenu = onRequestFolderMenu,
                        onToggleTagExpanded = callbacks.onToggleTagExpanded,
                        onRequestCreateTag = onRequestCreateTag,
                        onRequestTagMenu = onRequestTagMenu,
                        onPlaceFolder = callbacks.onPlaceFolder,
                        onPlaceTag = callbacks.onPlaceTag,
                        onToggleIncludeSubfolders = callbacks.onToggleIncludeSubfolders,
                        onToggleTheme = callbacks.onToggleTheme,
                        onToggleAccent = callbacks.onToggleAccent,
                        onOpenSettings = callbacks.onOpenSettings,
                        savedFilterViews = uiState.savedVaultFilters,
                        activeFilterJson = uiState.activeVaultFilter,
                        onSelectSavedFilterView = callbacks.onApplySavedFilterView,
                        onOpenTemplates = callbacks.onOpenTemplates,
                        unreadActivityCount = uiState.unreadActivityCount,
                        onMarkActivityRead = callbacks.onMarkActivityRead,
                        modifier = Modifier
                            .width(sidebarWidth)
                            .fillMaxHeight()
                            .hairlineDividerEnd()
                    )
                }

                CenterWorkspacePane(
                    uiState = uiState,
                    callbacks = callbacks,
                    quickInputFocusRequester = quickInputFocusRequester,
                    showDrawerButton = hasSelectedTask,
                    showTreeToggleButton = !hasSelectedTask,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onRequestCreateFolder = onRequestCreateFolder,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )

                AnimatedVisibility(
                    visible = hasSelectedTask,
                    enter = expandHorizontally(animationSpec = ZeroMotion.IntSizeSpring) +
                        fadeIn(animationSpec = ZeroMotion.FloatSpring),
                    exit = shrinkHorizontally(animationSpec = ZeroMotion.IntSizeSpring) +
                        fadeOut(animationSpec = ZeroMotion.FloatSpring)
                ) {
                    BoundTaskDetailPane(
                        uiState = uiState,
                        callbacks = callbacks,
                        showBackButton = true,
                        onNavigateBack = { callbacks.onSelectTask(null) },
                        modifier = Modifier
                            .width(detailWidth)
                            .fillMaxHeight()
                            .hairlineDividerStart()
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedThreePaneLayout(
    uiState: MainUiState,
    callbacks: ZeroShellCallbacks,
    quickInputFocusRequester: FocusRequester,
    onRequestCreateFolder: (Folder?) -> Unit,
    onRequestFolderMenu: (Folder) -> Unit,
    onRequestCreateTag: (TagItem?) -> Unit,
    onRequestTagMenu: (TagItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxSize()) {
        FolderTreePanel(
            folderTree = uiState.folderTree,
            folderColorHexById = uiState.folderColorHexById,
            tagsWithCounts = uiState.tagsWithCounts,
            selectedDestination = uiState.selectedDestination,
            smartViewCounts = uiState.smartViewCounts,
            triageCount = uiState.triageQueue.size,
            includeSubfolders = uiState.includeSubfolders,
            isDarkTheme = uiState.isDarkTheme,
            activeAccent = uiState.activeAccent,
            onSelectDestination = callbacks.onSelectDestination,
            onOpenTriage = callbacks.onOpenTriage,
            onToggleFolderExpanded = callbacks.onToggleFolderExpanded,
            onRequestCreateFolder = onRequestCreateFolder,
            onRequestFolderMenu = onRequestFolderMenu,
            onToggleTagExpanded = callbacks.onToggleTagExpanded,
            onRequestCreateTag = onRequestCreateTag,
            onRequestTagMenu = onRequestTagMenu,
            onPlaceFolder = callbacks.onPlaceFolder,
            onPlaceTag = callbacks.onPlaceTag,
            onToggleIncludeSubfolders = callbacks.onToggleIncludeSubfolders,
            onToggleTheme = callbacks.onToggleTheme,
            onToggleAccent = callbacks.onToggleAccent,
            onOpenSettings = callbacks.onOpenSettings,
            savedFilterViews = uiState.savedVaultFilters,
            activeFilterJson = uiState.activeVaultFilter,
            onSelectSavedFilterView = callbacks.onApplySavedFilterView,
            onOpenTemplates = callbacks.onOpenTemplates,
            unreadActivityCount = uiState.unreadActivityCount,
            onMarkActivityRead = callbacks.onMarkActivityRead,
            modifier = Modifier
                .width(268.dp)
                .fillMaxHeight()
                .hairlineDividerEnd()
        )

        CenterWorkspacePane(
            uiState = uiState,
            callbacks = callbacks,
            quickInputFocusRequester = quickInputFocusRequester,
            showDrawerButton = false,
            showTreeToggleButton = false,
            onOpenDrawer = {},
            onRequestCreateFolder = onRequestCreateFolder,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .hairlineDividerEnd()
        )

        BoundTaskDetailPane(
            uiState = uiState,
            callbacks = callbacks,
            showBackButton = false,
            onNavigateBack = {},
            modifier = Modifier
                .weight(0.85f)
                .fillMaxHeight()
        )
    }
}

private fun samplePreviewState(): MainUiState {
    val fWork = Folder(id = "f1", name = "工作", sortOrder = 1024.0, isExpanded = true)
    val fFinance = Folder(id = "f2", parentId = "f1", name = "财务", sortOrder = 1024.0, isExpanded = true)
    val fReimburse = Folder(id = "f3", parentId = "f2", name = "报销", sortOrder = 1024.0, isExpanded = true)
    val t1 = TaskItem(
        id = "t1",
        folderId = "f1",
        title = "评审 Q4 架构设计与数据库表结构",
        description = "# 核心验收\n- [x] 检查递归 CTE 索引\n- [ ] 验证防误触 30% 阈值",
        priority = TaskPriority.URGENT,
        firstStep = "打开文档写下 3 个核心议题",
        estimatedMinutes = 25,
        recurrenceRule = "FREQ=WEEKLY;BYDAY=MO,WE,FR"
    )
    val t2 = TaskItem(
        id = "t2",
        folderId = "f3",
        title = "提交 11 月差旅机票报销单",
        priority = TaskPriority.HIGH,
        estimatedMinutes = 5
    )
    val sampleInput = "明天下午3点 /工作/财务/报销 提交发票 !1 #财务"
    return MainUiState(
        workspaceMode = WorkspaceMode.NOW,
        runwayQueue = listOf(t1, t2),
        scheduledTodayMinutes = 30,
        dailyCapacityMinutes = 240,
        selectedDestination = NavigationDestination.FolderView("f1"),
        destinationTitle = "工作",
        breadcrumbs = listOf(fWork),
        includeSubfolders = true,
        folderTree = listOf(
            FolderNode(
                folder = fWork,
                depth = 0,
                directTaskCount = 1,
                totalTaskCount = 2,
                children = listOf(
                    FolderNode(
                        folder = fFinance,
                        depth = 1,
                        directTaskCount = 0,
                        totalTaskCount = 1,
                        children = listOf(
                            FolderNode(folder = fReimburse, depth = 2, directTaskCount = 1, totalTaskCount = 1)
                        )
                    )
                )
            )
        ),
        folderNameById = mapOf("f1" to "工作", "f2" to "财务", "f3" to "报销"),
        smartViewCounts = SmartViewCounts(inbox = 3, today = 2, tomorrow = 1, next7Days = 5, all = 6),
        tasks = listOf(t1, t2),
        allActiveTasks = listOf(t1, t2),
        selectedTaskId = t1.id,
        selectedTask = t1,
        quickInputText = sampleInput,
        parsedQuickInput = QuickInputParser.parse(sampleInput)
    )
}

@Preview(name = "Compact Phone NOW Dark", widthDp = 390, heightDp = 844)
@Composable
private fun PreviewZeroCompact() {
    ZeroTheme(darkTheme = true) {
        ZeroAdaptiveShell(
            uiState = remember { samplePreviewState() },
            callbacks = ZeroShellCallbacks(),
            windowWidthSizeClass = WindowWidthSizeClass.COMPACT
        )
    }
}

@Preview(name = "Medium Foldable VAULT Dark", widthDp = 700, heightDp = 840)
@Composable
private fun PreviewZeroMedium() {
    ZeroTheme(darkTheme = true) {
        ZeroAdaptiveShell(
            uiState = remember { samplePreviewState().copy(workspaceMode = WorkspaceMode.VAULT, selectedTask = null, selectedTaskId = null) },
            callbacks = ZeroShellCallbacks(),
            windowWidthSizeClass = WindowWidthSizeClass.MEDIUM
        )
    }
}
