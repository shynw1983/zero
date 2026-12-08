package com.zero.todo.feature.main

import com.zero.todo.core.common.InstallmentReminder
import com.zero.todo.core.common.SyncedPreferencesCodec
import com.zero.todo.core.common.TaskReminderTiming
import com.zero.todo.core.common.TaskTemplateBuilder
import com.zero.todo.core.common.InstallmentRule
import com.zero.todo.domain.model.applyTaskSort
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.common.TaskSchedule
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.core.geofence.GeofenceEvaluator
import com.zero.todo.core.geofence.GeofencePermissionState
import com.zero.todo.core.geofence.GeofenceSyncController
import com.zero.todo.core.nlp.ParsedQuickInput
import com.zero.todo.core.nlp.QuickInputParser
import com.zero.todo.core.notification.ReminderScheduler
import com.zero.todo.core.notification.syncEventReminder
import com.zero.todo.core.notification.syncTaskReminder
import com.zero.todo.data.ai.AiAudioPayload
import com.zero.todo.data.ai.AiBreakdownDialogState
import com.zero.todo.data.ai.AiCaptureDialogState
import com.zero.todo.data.ai.AiCapturedTaskDraft
import com.zero.todo.data.ai.AiConfig
import com.zero.todo.data.ai.AiEngine
import com.zero.todo.data.ai.AiImagePayload
import com.zero.todo.data.ai.AiSubtaskDraft
import com.zero.todo.data.ai.AiTestStatus
import com.zero.todo.data.ai.AiWorkspaceContext
import com.zero.todo.data.ai.ZeroAiJsonParser
import com.zero.todo.data.backup.BackupRestorePreview
import com.zero.todo.data.backup.InvalidBackupException
import com.zero.todo.data.backup.WebDavConfig
import com.zero.todo.data.backup.WebDavSyncManager
import com.zero.todo.data.backup.ZeroBackupManager
import com.zero.todo.data.preferences.UserPreferences
import com.zero.todo.data.preferences.NotificationPreferences
import com.zero.todo.data.preferences.UserPreferencesRepository
import com.zero.todo.data.repository.CalendarEventRepository
import com.zero.todo.data.repository.FocusRepository
import com.zero.todo.data.repository.FolderRepository
import com.zero.todo.data.repository.TagRepository
import com.zero.todo.data.repository.TagWithCount
import com.zero.todo.data.repository.TaskRepository
import com.zero.todo.domain.model.AntiMisclickMode
import com.zero.todo.domain.model.AppLanguage
import com.zero.todo.domain.model.EffortTier
import com.zero.todo.domain.model.AtlasMapSettings
import com.zero.todo.domain.model.BatchUndoChange
import com.zero.todo.domain.model.CalendarEvent
import com.zero.todo.domain.model.CalendarWeekStart
import com.zero.todo.domain.model.ExecuteTheme
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.Folder
import com.zero.todo.domain.model.FolderBadgeDisplay
import com.zero.todo.domain.model.FolderNode
import com.zero.todo.domain.model.FolderPathDisplayMode
import com.zero.todo.domain.model.FolderPathFormatter
import com.zero.todo.domain.model.PriorityDisplayStyle
import com.zero.todo.domain.model.PlaceTriggerMode
import com.zero.todo.domain.model.TaskComment
import com.zero.todo.domain.model.TaskCommentKind
import com.zero.todo.domain.model.TaskFileItem
import com.zero.todo.domain.model.TaskTemplate
import com.zero.todo.domain.model.RunwayQueueBuilder
import com.zero.todo.domain.model.TagItem
import com.zero.todo.domain.model.TagPlace
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPlacementChange
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskSortMode
import com.zero.todo.domain.model.TaskSwipeAction
import com.zero.todo.domain.model.TaskSwipeActions
import com.zero.todo.domain.model.TaskSwipeDirection
import com.zero.todo.domain.model.WorkspaceMode
import com.zero.todo.domain.usecase.GetFolderTreeUseCase
import com.zero.todo.feature.calendar.CalendarViewMode
import com.zero.todo.feature.execute.ExecuteUiState
import com.zero.todo.feature.execute.ExecuteViewModel
import com.zero.todo.feature.execute.NowTaskRequest
import com.zero.todo.feature.focus.ActiveFocusCheckpoint
import com.zero.todo.feature.focus.FocusTimerController
import com.zero.todo.feature.focus.FocusUiState
import com.zero.todo.feature.folder.NavigationDestination
import com.zero.todo.feature.folder.SmartViewCounts
import com.zero.todo.feature.settings.BackupUiStatus
import com.zero.todo.feature.settings.WebDavUiStatus
import com.zero.todo.feature.tasklist.FolderPathSuggestion
import com.zero.todo.feature.tasklist.UndoBannerState
import com.zero.todo.feature.tasklist.UndoType
import com.zero.todo.widget.WidgetRefresher
import com.zero.todo.core.designsystem.AppIconSwitcher
import com.zero.todo.core.designsystem.HapticIntensity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import com.zero.todo.data.preferences.SavedVaultFilterView
import com.zero.todo.domain.model.FocusSession
import com.zero.todo.domain.model.TagTreeBuilder
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

data class ExpiredReminder(val taskId: String, val title: String, val previousTime: Long)

data class MainUiState(
    val currentDate: LocalDate = LocalDate.now(),
    val scheduleNowMillis: Long = System.currentTimeMillis(),
    val workspaceMode: WorkspaceMode = WorkspaceMode.NOW,
    val executeTheme: ExecuteTheme = ExecuteTheme.MONOLITH,
    val atlasMapSettings: AtlasMapSettings = AtlasMapSettings(),
    val atlasMapDark: Boolean? = null,
    val dailyCapacityMinutes: Int = 240,
    val scheduledTodayMinutes: Int = 0,
    val overdueMinutes: Int = 0,
    val todayActionTaskIds: Set<String> = emptySet(),
    val nowTaskRequest: NowTaskRequest? = null,
    val todayCompletedCount: Int = 0,
    val weeklyFocusMinutes: Int = 0,
    val allFocusSessions: List<FocusSession> = emptyList(),
    val hideCompletedTasks: Boolean = true,
    val savedVaultFilter: String? = null,
    val savedVaultFilters: List<SavedVaultFilterView> = emptyList(),
    val activeVaultFilter: String? = null,
    val runwayQueue: List<TaskItem> = emptyList(),
    val focusedRunwayTaskId: String? = null,
    val triageQueue: List<TaskItem> = emptyList(),
    val triageSessionQueue: List<TaskItem> = emptyList(),
    val isTriageFiling: Boolean = false,
    val triageFilingFailed: Boolean = false,
    val quickFolders: List<Folder> = emptyList(),
    val isTriageOpen: Boolean = false,
    val selectedDestination: NavigationDestination = NavigationDestination.Inbox,
    val destinationTitle: String = "收集箱",
    val breadcrumbs: List<Folder> = emptyList(),
    val includeSubfolders: Boolean = false,
    val folderTree: List<FolderNode> = emptyList(),
    val folderNameById: Map<String, String> = emptyMap(),
    val folderPathDisplayMode: FolderPathDisplayMode = FolderPathDisplayMode.SMART_DISAMBIGUATE,
    val priorityDisplayStyle: PriorityDisplayStyle = PriorityDisplayStyle.DOTS,
    val folderBadgeById: Map<String, FolderBadgeDisplay> = emptyMap(),
    val relativeFolderBadgeById: Map<String, FolderBadgeDisplay> = emptyMap(),
    val monolithFolderBadgeById: Map<String, FolderBadgeDisplay> = emptyMap(),
    val folderFullPathById: Map<String, String> = emptyMap(),
    val folderBreadcrumbsById: Map<String, List<String>> = emptyMap(),
    val folderColorHexById: Map<String, String> = emptyMap(),
    val folderRootNameById: Map<String, String> = emptyMap(),
    val parentTaskTitleById: Map<String, String> = emptyMap(),
    val tagsWithCounts: List<TagWithCount> = emptyList(),
    val tagNameById: Map<String, String> = emptyMap(),
    val tagPathById: Map<String, String> = emptyMap(),
    val smartViewCounts: SmartViewCounts = SmartViewCounts(),
    val tasks: List<TaskItem> = emptyList(),
    val allActiveTasks: List<TaskItem> = emptyList(),
    val deletedTasks: List<TaskItem> = emptyList(),
    val searchQuery: String = "",
    val isSearchOpen: Boolean = false,
    val searchIncludeCompleted: Boolean = true,
    val taskSortMode: TaskSortMode = TaskSortMode.MANUAL,
    val calendarSelectedDate: LocalDate = LocalDate.now(),
    val calendarViewMode: CalendarViewMode = CalendarViewMode.MONTH,
    val calendarWeekStart: CalendarWeekStart = CalendarWeekStart.MONDAY,
    val calendarEvents: List<CalendarEvent> = emptyList(),
    val selectedTaskId: String? = null,
    val selectedTask: TaskItem? = null,
    val selectedTaskSubtasks: List<TaskItem> = emptyList(),
    val selectedAttachment: ByteArray? = null,
    val selectedFiles: List<TaskFileItem> = emptyList(),
    val selectedComments: List<TaskComment> = emptyList(),
    val unreadActivityCount: Int = 0,
    val currentAccountId: String? = null,
    val currentAccountNickname: String? = null,
    val syncedInstallmentsJson: String? = null,
    val taskTemplates: List<TaskTemplate> = emptyList(),
    val quickInputText: String = "",
    val quickInputPlanDate: LocalDate? = null,
    val parsedQuickInput: ParsedQuickInput = ParsedQuickInput(rawInput = "", title = ""),
    val folderSuggestions: List<FolderPathSuggestion> = emptyList(),
    val continuousEntryEnabled: Boolean = true,
    val undoBanner: UndoBannerState? = null,
    val isDarkTheme: Boolean = true,
    val activeAccent: ZeroAccent = ZeroAccent.SlateBlue,
    val antiMisclickMode: AntiMisclickMode = AntiMisclickMode.BOTH,
    val taskSwipeActions: TaskSwipeActions = TaskSwipeActions(),
    val hapticIntensity: HapticIntensity = HapticIntensity.MEDIUM,
    val hapticsEnabled: Boolean = true,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val notificationPreferences: NotificationPreferences = NotificationPreferences(),
    val webDavConfig: WebDavConfig = WebDavConfig(),
    val aiConfig: AiConfig = AiConfig(),
    val webDavStatus: WebDavUiStatus? = null,
    val isMediumTreeExpanded: Boolean = true,
    val isSettingsOpen: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val backupStatus: BackupUiStatus? = null,
    val focusState: FocusUiState = FocusUiState(),
    val quickInputFocusRequestTick: Long = 0L
)

data class TaskParentPickerState(
    val taskId: String,
    val saving: Boolean = false,
    val failed: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MainViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val folderRepository: FolderRepository,
    private val taskRepository: TaskRepository,
    private val tagRepository: TagRepository,
    private val focusRepository: FocusRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val backupManager: ZeroBackupManager,
    private val webDavSyncManager: WebDavSyncManager,
    private val aiEngine: AiEngine,
    private val reminderScheduler: ReminderScheduler,
    private val geofenceController: GeofenceSyncController,
    private val widgetRefresher: WidgetRefresher,
    getFolderTreeUseCase: GetFolderTreeUseCase,
    private val appIconSwitcher: AppIconSwitcher,
    private val calendarEventRepository: CalendarEventRepository
) : ViewModel(), ExecuteViewModel {

    private val focusController = FocusTimerController(
        scope = viewModelScope,
        focusRepository = focusRepository,
        reminderScheduler = reminderScheduler,
        onCheckpoint = { userPreferencesRepository.writeActiveFocus(it?.encode()) }
    )

    private val scheduleFlow = MutableStateFlow(TaskSchedule())
    private val scheduleRefresh = MutableStateFlow(0)
    private val currentDateFlow = MutableStateFlow(scheduleFlow.value.today)

    private val destinationKeyFlow: StateFlow<String> =
        savedStateHandle.getStateFlow(KEY_DESTINATION, NavigationDestination.Inbox.toStorageKey())

    private val selectedDestinationFlow: Flow<NavigationDestination> =
        destinationKeyFlow.map { NavigationDestination.fromStorageKey(it) }

    private val selectedTaskIdFlow: StateFlow<String?> =
        savedStateHandle.getStateFlow(KEY_SELECTED_TASK_ID, null)

    private val includeSubfoldersFlow: StateFlow<Boolean> =
        savedStateHandle.getStateFlow(KEY_INCLUDE_SUBFOLDERS, false)

    private val quickInputTextFlow: StateFlow<String> =
        savedStateHandle.getStateFlow(KEY_QUICK_INPUT, "")

    private val quickInputPlanOverrideFlow =
        savedStateHandle.getStateFlow<String?>(KEY_QUICK_INPUT_PLAN, null)

    private val searchQueryFlow: StateFlow<String> =
        savedStateHandle.getStateFlow(KEY_SEARCH_QUERY, "")

    private val searchOpenFlow: StateFlow<Boolean> =
        savedStateHandle.getStateFlow(KEY_SEARCH_OPEN, false)

    private val continuousEntryFlow: StateFlow<Boolean> =
        savedStateHandle.getStateFlow(KEY_CONTINUOUS_ENTRY, true)

    private val mediumTreeExpandedFlow: StateFlow<Boolean> =
        savedStateHandle.getStateFlow(KEY_MEDIUM_TREE_EXPANDED, true)

    private val calendarDateIsoFlow: StateFlow<String> =
        savedStateHandle.getStateFlow(KEY_CALENDAR_DATE, LocalDate.now().toString())

    private val calendarViewModeNameFlow: StateFlow<String> =
        savedStateHandle.getStateFlow(KEY_CALENDAR_VIEW_MODE, CalendarViewMode.MONTH.name)

    private val settingsOpenFlow: StateFlow<Boolean> =
        savedStateHandle.getStateFlow(KEY_SETTINGS_OPEN, false)

    private val undoBannerFlow = MutableStateFlow<UndoBannerState?>(null)
    private val undoHistory = ArrayDeque<UndoBannerState>()
    private val backupStatusFlow = MutableStateFlow<BackupUiStatus?>(null)
    private val _expiredReminders = MutableStateFlow<List<ExpiredReminder>>(emptyList())
    val expiredReminders = _expiredReminders.asStateFlow()
    private var pendingBackupRestore: Pair<String, String?>? = null
    private val webDavStatusFlow = MutableStateFlow<WebDavUiStatus?>(null)
    private val quickInputFocusRequestTickFlow = MutableStateFlow(0L)
    private val triageSessionFlow = MutableStateFlow<TriageSession?>(null)
    private val skippedRunwayIdsFlow = MutableStateFlow<List<String>>(emptyList())
    private val nowTaskRequestFlow = MutableStateFlow<NowTaskRequest?>(null)
    private val pinnedRunwayTaskIdFlow = MutableStateFlow<String?>(null)
    private val focusedRunwayTaskIdFlow = MutableStateFlow<String?>(null)
    private val lastSyncedPrefUpdatedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val syncedInstallmentsJsonFlow = MutableStateFlow<String?>(null)
    private val searchIncludeCompletedFlow = MutableStateFlow(true)
    private val currentAccountFlow = MutableStateFlow<Pair<String?, String?>>(null to null)
    private val sharedTaskIdsFlow = MutableStateFlow<Set<String>>(emptySet())

    private val folderTreeFlow = getFolderTreeUseCase()
    private val activeFoldersFlow = folderRepository.observeActiveFolders()
    private val tagsWithCountsFlow = tagRepository.observeActiveTagsWithCounts()
    private val allActiveTasksFlow = taskRepository.observeAllActiveTasks()
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), replay = 1)
    private val allTopLevelTasksFlow = allActiveTasksFlow.map { tasks -> tasks.filter { it.parentTaskId == null } }
    private val deletedTasksFlow = taskRepository.observeDeletedTasks()
    private val _taskParentPicker = MutableStateFlow<TaskParentPickerState?>(null)
    val taskParentPicker = _taskParentPicker.asStateFlow()

    private val _aiTestStatus = MutableStateFlow<AiTestStatus?>(null)
    val aiTestStatus = _aiTestStatus.asStateFlow()

    private val _aiCaptureState = MutableStateFlow(AiCaptureDialogState())
    val aiCaptureState = _aiCaptureState.asStateFlow()

    private val _aiBreakdownState = MutableStateFlow(AiBreakdownDialogState())
    val aiBreakdownState = _aiBreakdownState.asStateFlow()

    private var nextAiSessionId = 0L
    private var captureAnalysisRequestId = 0L

    init {
        userPreferencesRepository.readActiveFocus()?.let(ActiveFocusCheckpoint::decode)?.let { checkpoint ->
            viewModelScope.launch {
                val task = checkpoint.taskId?.let { taskRepository.getTaskById(it) }
                    ?.takeUnless { it.isDeleted }
                focusController.restore(checkpoint, task)
            }
        }
        // Re-sync upcoming task alarms, daily briefings & active geofences on startup
        viewModelScope.launch {
            rescheduleAllUpcomingReminders()
            reminderScheduler.syncDailyBriefings(userPreferencesRepository.preferences.value.notifications)
            geofenceController.syncAllGeofences()
        }

        // Keep today's focus total synced even when crossing midnight
        viewModelScope.launch {
            currentDateFlow.flatMapLatest { today ->
                focusRepository.observeTotalFocusSecondsBetween(
                    startMillis = ZeroDateFormatter.startOfDayMillis(today),
                    endMillis = ZeroDateFormatter.endOfDayExclusiveMillis(today)
                )
            }.collect { totalSec ->
                focusController.updateTodayFocusSeconds(totalSec)
            }
        }

        viewModelScope.launch {
            combine(allActiveTasksFlow, scheduleRefresh) { tasks, _ -> tasks }.collectLatest { tasks ->
                while (true) {
                    val schedule = TaskSchedule()
                    scheduleFlow.value = schedule
                    currentDateFlow.value = schedule.today
                    val nextTimedDeadline = tasks.asSequence()
                        .filter { !it.isCompleted && !it.isAllDay }
                        .mapNotNull { it.dueDate }
                        .filter { it >= schedule.nowMillis }
                        .minOrNull()
                    val nextUpdate = minOf(schedule.tomorrowStart, nextTimedDeadline ?: Long.MAX_VALUE)
                    delay((nextUpdate - schedule.nowMillis + 1).coerceIn(1, 60_000))
                }
            }
        }

        viewModelScope.launch {
            taskRepository.observeSyncedPreferences().collect { entries ->
                applySyncedPreferences(entries)
            }
        }
    }

    fun refreshCurrentDate() {
        val schedule = TaskSchedule()
        scheduleFlow.value = schedule
        currentDateFlow.value = schedule.today
        scheduleRefresh.update { it + 1 }
        focusController.syncWithWallClock()
    }

    private val currentTasksFlow: Flow<List<TaskItem>> =
        combine(selectedDestinationFlow, includeSubfoldersFlow) { destination, includeSubs ->
            destination to includeSubs
        }.flatMapLatest { (destination, includeSubs) ->
            when (destination) {
                NavigationDestination.Inbox -> taskRepository.observeInboxTasks()
                NavigationDestination.Today -> combine(allActiveTasksFlow, scheduleFlow) { tasks, schedule ->
                    tasks.filter(schedule::belongsToToday)
                }
                NavigationDestination.Tomorrow -> combine(allActiveTasksFlow, scheduleFlow) { tasks, schedule ->
                    val tomorrow = schedule.today.plusDays(1)
                    tasks.filter { schedule.isDatedBetween(it, tomorrow, tomorrow.plusDays(1)) }
                }
                NavigationDestination.Next7Days -> combine(allActiveTasksFlow, scheduleFlow) { tasks, schedule ->
                    tasks.filter { schedule.isDatedBetween(it, schedule.today, schedule.today.plusDays(7)) }
                }
                NavigationDestination.Calendar, NavigationDestination.Matrix -> allActiveTasksFlow
                NavigationDestination.AssignedToMe -> combine(allActiveTasksFlow, currentAccountFlow) { tasks, account ->
                    val (accId, accNick) = account
                    tasks.filter { isAssignedToAccount(it, accId, accNick) }
                }
                NavigationDestination.All -> allTopLevelTasksFlow
                NavigationDestination.Trash -> deletedTasksFlow
                is NavigationDestination.FolderView -> taskRepository.observeTasksByFolder(
                    folderId = destination.folderId,
                    includeSubfolders = includeSubs
                )
                is NavigationDestination.TagView -> tagRepository.observeTasksByTag(destination.tagId)
            }
        }

    private val selectedTaskFlow: Flow<TaskItem?> = selectedTaskIdFlow.flatMapLatest { taskId ->
        if (taskId == null) flowOf(null) else taskRepository.observeTaskWithTags(taskId)
    }

    private data class SelectedMediaBundle(
        val attachment: ByteArray?,
        val files: List<TaskFileItem>,
        val installmentsJson: String?,
        val templates: List<TaskTemplate>,
        val comments: List<TaskComment>,
        val unreadActivityCount: Int,
        val account: Pair<String?, String?>
    )

    private val selectedAttachmentFlow: Flow<ByteArray?> = selectedTaskIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(null) else taskRepository.observeAttachment(id)
    }

    private val selectedFilesFlow: Flow<List<TaskFileItem>> = selectedTaskIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else taskRepository.observeTaskFiles(id)
    }

    private val selectedCommentsFlow: Flow<List<TaskComment>> = selectedTaskIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else taskRepository.observeTaskComments(id)
    }

    private val unreadActivityCountFlow: Flow<Int> = combine(
        taskRepository.observeAllActiveComments(),
        userPreferencesRepository.preferences.map { it.lastActivitySeenAt },
        currentAccountFlow
    ) { comments, seenAt, (_, nick) ->
        comments.count { c ->
            c.createdAt > seenAt && (nick == null || !c.authorName.equals(nick, ignoreCase = true))
        }
    }

    private val selectedMediaBundleFlow: Flow<SelectedMediaBundle> = combine(
        combine(selectedAttachmentFlow, selectedFilesFlow, ::Pair),
        combine(syncedInstallmentsJsonFlow, taskRepository.observeTaskTemplates(), ::Pair),
        combine(selectedCommentsFlow, unreadActivityCountFlow, ::Pair),
        currentAccountFlow
    ) { mediaPair, tplPair, commentPair, account ->
        SelectedMediaBundle(
            attachment = mediaPair.first,
            files = mediaPair.second,
            installmentsJson = tplPair.first,
            templates = tplPair.second,
            comments = commentPair.first,
            unreadActivityCount = commentPair.second,
            account = account
        )
    }

    private val selectedSubtasksFlow: Flow<List<TaskItem>> = selectedTaskIdFlow.flatMapLatest { taskId ->
        if (taskId == null) flowOf(emptyList()) else taskRepository.observeDescendantSubtasks(taskId)
    }

    private val smartViewCountsFlow: Flow<SmartViewCounts> = combine(
        allActiveTasksFlow,
        deletedTasksFlow,
        scheduleFlow,
        currentAccountFlow
    ) { tasks, deleted, schedule, account ->
        val active = tasks.filterNot { it.isCompleted }
        val topLevel = active.filter { it.parentTaskId == null }
        val today = schedule.today
        val (accId, accNick) = account
        SmartViewCounts(
            inbox = topLevel.count { it.folderId == null },
            today = active.count(schedule::belongsToToday),
            overdue = active.count(schedule::isOverdue),
            tomorrow = active.count { schedule.isDatedBetween(it, today.plusDays(1), today.plusDays(2)) },
            next7Days = active.count { schedule.isDatedBetween(it, today, today.plusDays(7)) },
            assignedToMe = active.count { isAssignedToAccount(it, accId, accNick) },
            all = topLevel.size,
            trash = deleted.size
        )
    }

    private data class NavigationBundle(
        val schedule: TaskSchedule,
        val destination: NavigationDestination,
        val includeSubfolders: Boolean,
        val folderTree: List<FolderNode>,
        val activeFolders: List<Folder>,
        val tagsWithCounts: List<TagWithCount>,
        val smartViewCounts: SmartViewCounts,
        val calendarSelectedDate: LocalDate,
        val calendarViewMode: CalendarViewMode
    ) {
        val currentDate: LocalDate get() = schedule.today
    }

    private data class TriageSession(
        val identity: Any = Any(),
        val isOpen: Boolean = true,
        val setAsideTaskIds: Set<String> = emptySet(),
        val filingTaskId: String? = null,
        val failedFilingTaskId: String? = null
    )

    private val allFocusSessionsFlow: Flow<List<FocusSession>> = focusRepository.observeAllSessions()

    private val weeklyFocusSummaryFlow: Flow<Pair<Int, List<FocusSession>>> = combine(
        currentDateFlow,
        allFocusSessionsFlow
    ) { date, sessions ->
        val monday = date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val start = ZeroDateFormatter.startOfDayMillis(monday)
        val end = ZeroDateFormatter.startOfDayMillis(monday.plusWeeks(1))
        val minutes = sessions
            .filter { !it.isDeleted && it.completedAt in start until end }
            .sumOf { it.durationSeconds } / 60
        minutes to sessions
    }

    private data class SearchAndTrashBundle(
        val searchQuery: String,
        val isSearchOpen: Boolean,
        val searchIncludeCompleted: Boolean,
        val deletedTasks: List<TaskItem>,
        val webDavStatus: WebDavUiStatus?,
        val triageSession: TriageSession?,
        val skippedRunwayIds: List<String>,
        val pinnedRunwayTaskId: String?,
        val focusedRunwayTaskId: String?,
        val weeklyFocusMinutes: Int,
        val allFocusSessions: List<FocusSession>,
        val nowTaskRequest: NowTaskRequest?
    )

    private data class InputAndUiBundle(
        val quickInputText: String,
        val continuousEntryEnabled: Boolean,
        val undoBanner: UndoBannerState?,
        val preferences: UserPreferences,
        val isMediumTreeExpanded: Boolean,
        val isSettingsOpen: Boolean,
        val backupStatus: BackupUiStatus?,
        val focusState: FocusUiState,
        val quickInputFocusRequestTick: Long,
        val quickInputPlanOverride: String?
    )

    private val navigationBundleFlow: Flow<NavigationBundle> = combine(
        scheduleFlow,
        selectedDestinationFlow,
        includeSubfoldersFlow,
        folderTreeFlow,
        activeFoldersFlow,
        tagsWithCountsFlow,
        smartViewCountsFlow,
        calendarDateIsoFlow,
        calendarViewModeNameFlow
    ) { values ->
        val schedule = values[0] as TaskSchedule
        val today = schedule.today
        val destination = values[1] as NavigationDestination
        val includeSubfolders = values[2] as Boolean
        @Suppress("UNCHECKED_CAST")
        val tree = values[3] as List<FolderNode>
        @Suppress("UNCHECKED_CAST")
        val folders = values[4] as List<Folder>
        @Suppress("UNCHECKED_CAST")
        val tagsWithCounts = values[5] as List<TagWithCount>
        val counts = values[6] as SmartViewCounts
        val dateIso = values[7] as String
        val modeName = values[8] as String
        val parsedDate = runCatching { LocalDate.parse(dateIso) }.getOrDefault(today)
        val viewMode = CalendarViewMode.entries.firstOrNull { it.name == modeName } ?: CalendarViewMode.MONTH

        NavigationBundle(
            schedule = schedule,
            destination = destination,
            includeSubfolders = includeSubfolders,
            folderTree = tree,
            activeFolders = folders,
            tagsWithCounts = tagsWithCounts,
            smartViewCounts = counts,
            calendarSelectedDate = parsedDate,
            calendarViewMode = viewMode
        )
    }

    private val searchAndTrashBundleFlow: Flow<SearchAndTrashBundle> = combine(
        searchQueryFlow,
        combine(searchOpenFlow, searchIncludeCompletedFlow, ::Pair),
        deletedTasksFlow,
        webDavStatusFlow,
        triageSessionFlow,
        skippedRunwayIdsFlow,
        pinnedRunwayTaskIdFlow,
        focusedRunwayTaskIdFlow,
        weeklyFocusSummaryFlow,
        nowTaskRequestFlow
    ) { values ->
        val query = values[0] as String
        @Suppress("UNCHECKED_CAST")
        val searchFlags = values[1] as Pair<Boolean, Boolean>
        val isOpen = searchFlags.first
        val includeCompleted = searchFlags.second
        @Suppress("UNCHECKED_CAST")
        val deleted = values[2] as List<TaskItem>
        val webDavStatus = values[3] as WebDavUiStatus?
        val triageSession = values[4] as TriageSession?
        @Suppress("UNCHECKED_CAST")
        val skippedIds = values[5] as List<String>
        val pinnedId = values[6] as String?
        val focusedId = values[7] as String?
        @Suppress("UNCHECKED_CAST")
        val focusSummary = values[8] as Pair<Int, List<FocusSession>>
        SearchAndTrashBundle(
            query, isOpen, includeCompleted, deleted, webDavStatus, triageSession, skippedIds, pinnedId, focusedId,
            focusSummary.first, focusSummary.second, values[9] as NowTaskRequest?
        )
    }

    private val inputAndUiBundleFlow: Flow<InputAndUiBundle> = combine(
        quickInputTextFlow,
        continuousEntryFlow,
        undoBannerFlow,
        combine(userPreferencesRepository.preferences, backupManager.webDav.configs) { prefs, config ->
            prefs.copy(webDavConfig = config)
        },
        mediumTreeExpandedFlow,
        settingsOpenFlow,
        backupStatusFlow,
        focusController.state,
        quickInputFocusRequestTickFlow,
        quickInputPlanOverrideFlow
    ) { values ->
        val input = values[0] as String
        val continuous = values[1] as Boolean
        val banner = values[2] as UndoBannerState?
        val prefs = values[3] as UserPreferences
        val mediumExpanded = values[4] as Boolean
        val settingsOpen = values[5] as Boolean
        val backupStatus = values[6] as BackupUiStatus?
        val focusState = values[7] as FocusUiState
        val focusTick = values[8] as Long
        InputAndUiBundle(
            quickInputText = input,
            continuousEntryEnabled = continuous,
            undoBanner = banner,
            preferences = prefs,
            isMediumTreeExpanded = mediumExpanded,
            isSettingsOpen = settingsOpen,
            backupStatus = backupStatus,
            focusState = focusState,
            quickInputFocusRequestTick = focusTick,
            quickInputPlanOverride = values[9] as String?
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        navigationBundleFlow,
        currentTasksFlow,
        allActiveTasksFlow,
        selectedTaskIdFlow,
        selectedTaskFlow,
        selectedSubtasksFlow,
        inputAndUiBundleFlow,
        searchAndTrashBundleFlow,
        selectedMediaBundleFlow,
        calendarEventRepository.observeActiveEvents()
    ) { values ->
        val nav = values[0] as NavigationBundle
        @Suppress("UNCHECKED_CAST")
        val rawTasks = values[1] as List<TaskItem>
        @Suppress("UNCHECKED_CAST")
        val allTasks = values[2] as List<TaskItem>
        val selectedTaskId = values[3] as String?
        val selectedTask = (values[4] as TaskItem?)?.takeIf { it.id == selectedTaskId }
        @Suppress("UNCHECKED_CAST")
        val subtasks = values[5] as List<TaskItem>
        val ui = values[6] as InputAndUiBundle
        val searchTrash = values[7] as SearchAndTrashBundle

        val folderById = nav.activeFolders.associateBy { it.id }
        val folderNameById = nav.activeFolders.associate { it.id to it.name }
        val folderIndex = FolderPathFormatter.buildIndex(nav.activeFolders)
        val pathMode = ui.preferences.folderPathDisplayMode
        val relativeAnchorFolderId = (nav.destination as? NavigationDestination.FolderView)?.folderId
        val folderBadgeById = buildMap {
            nav.activeFolders.forEach { folder ->
                folderIndex.badgeFor(folder.id, pathMode, relativeToFolderId = null)?.let { put(folder.id, it) }
            }
        }
        val relativeFolderBadgeById = if (relativeAnchorFolderId != null) {
            buildMap {
                nav.activeFolders.forEach { folder ->
                    folderIndex.badgeFor(folder.id, pathMode, relativeToFolderId = relativeAnchorFolderId)?.let { put(folder.id, it) }
                }
            }
        } else {
            folderBadgeById
        }
        val monolithFolderBadgeById = buildMap {
            nav.activeFolders.forEach { folder ->
                folderIndex.monolithBadgeFor(folder.id, pathMode)?.let { put(folder.id, it) }
            }
        }
        val folderBreadcrumbsById = buildMap {
            nav.activeFolders.forEach { folder ->
                put(folder.id, folderIndex.breadcrumbSegments(folder.id))
            }
        }
        val tagNameById = nav.tagsWithCounts.associate { it.tag.id to it.tag.name }
        val tagPathById = TagTreeBuilder.buildPathMap(nav.tagsWithCounts.map { it.tag })

        val breadcrumbs = when (val dest = nav.destination) {
            is NavigationDestination.FolderView -> buildBreadcrumbs(dest.folderId, folderById)
            else -> emptyList()
        }

        val destinationTitle = when (val dest = nav.destination) {
            NavigationDestination.Inbox -> "收集箱"
            NavigationDestination.Today -> "今天"
            NavigationDestination.Tomorrow -> "明天"
            NavigationDestination.Next7Days -> "最近 7 天"
            NavigationDestination.Calendar -> "日历"
            NavigationDestination.AssignedToMe -> "分配给我的"
            NavigationDestination.All -> "全部"
            NavigationDestination.Matrix -> "四象限"
            NavigationDestination.Trash -> "回收站"
            is NavigationDestination.FolderView -> folderById[dest.folderId]?.name ?: "收集箱"
            is NavigationDestination.TagView -> tagPathById[dest.tagId]?.let { "#$it" } ?: "收集箱"
        }

        // Search includes nested tasks so they can be opened independently, plus full folder path.
        val trimmedQuery = searchTrash.searchQuery.trim()
        val effectiveTasks = if (searchTrash.isSearchOpen && trimmedQuery.isNotEmpty()) {
            val q = trimmedQuery.lowercase()
            allTasks.filter { task ->
                (searchTrash.searchIncludeCompleted || !task.isCompleted) && (
                    task.title.lowercase().contains(q) ||
                        task.description.lowercase().contains(q) ||
                        (task.firstStep?.lowercase()?.contains(q) == true) ||
                        (task.assigneeName?.lowercase()?.contains(q) == true) ||
                        task.tags.any {
                            it.name.lowercase().contains(q) ||
                                (tagPathById[it.id]?.lowercase()?.contains(q) == true)
                        } ||
                        (task.folderId != null && (
                            folderNameById[task.folderId]?.lowercase()?.contains(q) == true ||
                                folderIndex.fullPathById[task.folderId]?.lowercase()?.contains(q) == true
                            ))
                    )
            }
        } else {
            rawTasks
        }

        val effectiveSortMode = nav.destination.taskSortMode(ui.preferences.taskSortMode)
        val sortedTasks = applyTaskSort(effectiveTasks, effectiveSortMode)
        val parsed = QuickInputParser.parse(ui.quickInputText)
        val suggestions = buildFolderSuggestions(nav.folderTree, parsed.activeFolderQuery)

        // ZERO 2.0 + v2.8.0: Leaf-Only Parallel NOW Runway Queue, Day Budget Scheduled Minutes, Today Rhythm & Triage Queue
        val todayStart = ZeroDateFormatter.startOfDayMillis(nav.currentDate)
        val tomorrowStart = ZeroDateFormatter.startOfDayMillis(nav.currentDate.plusDays(1))
        val todayCompletedCount = allTasks.count { task ->
            task.isCompleted && (task.completedAt?.let { it in todayStart until tomorrowStart } == true)
        }
        val activeIncomplete = allTasks.filterNot { it.isCompleted }
        val runwayResult = RunwayQueueBuilder.build(
            allActiveTasks = allTasks,
            tomorrowStartMillis = tomorrowStart,
            pinnedTaskId = searchTrash.pinnedRunwayTaskId,
            skippedIds = searchTrash.skippedRunwayIds,
            todayPlan = nav.currentDate.toString(),
            todayStartMillis = todayStart,
            nowMillis = nav.schedule.nowMillis,
            temporaryTaskId = searchTrash.nowTaskRequest?.taskId.takeIf {
                ui.preferences.workspaceMode == WorkspaceMode.NOW
            }
        )
        val scheduledTodayMinutes = runwayResult.scheduledTodayMinutes
        val runwayQueue = runwayResult.runwayQueue
        val triageQueue = activeIncomplete.filter { task ->
            val hasCurrentPlan = task.plannedDate?.let { it >= nav.currentDate.toString() } == true
            val isUnfiledInbox = task.parentTaskId == null && task.folderId == null && task.dueDate == null
            !hasCurrentPlan && (nav.schedule.isOverdue(task) || isUnfiledInbox)
        }.sortedWith(compareBy<TaskItem>({ it.dueDate ?: Long.MAX_VALUE }, { it.createdAt }))
        val triageSession = searchTrash.triageSession
        val triageSessionQueue = triageSession?.let { session ->
            triageQueue.filterNot { it.id in session.setAsideTaskIds }
        }.orEmpty()

        val resolvedFocusedId = searchTrash.focusedRunwayTaskId
            ?.takeIf { id -> runwayQueue.any { it.id == id } }
            ?: runwayQueue.firstOrNull()?.id

        val media = values[8] as SelectedMediaBundle
        @Suppress("UNCHECKED_CAST")
        val activeCalendarEvents = values[9] as List<CalendarEvent>

        MainUiState(
            currentDate = nav.currentDate,
            scheduleNowMillis = nav.schedule.nowMillis,
            workspaceMode = ui.preferences.workspaceMode,
            executeTheme = ui.preferences.executeTheme,
            atlasMapSettings = ui.preferences.atlasMapSettings,
            atlasMapDark = ui.preferences.atlasMapDark,
            dailyCapacityMinutes = ui.preferences.dailyCapacityMinutes,
            scheduledTodayMinutes = scheduledTodayMinutes,
            overdueMinutes = runwayResult.overdueMinutes,
            todayActionTaskIds = runwayResult.todayActionTaskIds,
            nowTaskRequest = searchTrash.nowTaskRequest,
            todayCompletedCount = todayCompletedCount,
            weeklyFocusMinutes = searchTrash.weeklyFocusMinutes,
            allFocusSessions = searchTrash.allFocusSessions,
            hideCompletedTasks = ui.preferences.hideCompletedTasks,
            savedVaultFilter = ui.preferences.savedVaultFilter,
            savedVaultFilters = ui.preferences.savedVaultFilters,
            runwayQueue = runwayQueue,
            focusedRunwayTaskId = resolvedFocusedId,
            triageQueue = triageQueue,
            triageSessionQueue = triageSessionQueue,
            isTriageFiling = triageSession?.filingTaskId != null,
            triageFilingFailed = triageSessionQueue.firstOrNull()?.let {
                it.id == triageSession?.failedFilingTaskId
            } ?: false,
            quickFolders = (ui.preferences.recentTriageFolderIds.mapNotNull(folderById::get) +
                nav.activeFolders).distinctBy(Folder::id).take(3),
            isTriageOpen = triageSession?.isOpen == true,
            selectedDestination = nav.destination,
            destinationTitle = destinationTitle,
            breadcrumbs = breadcrumbs,
            includeSubfolders = nav.includeSubfolders,
            folderTree = nav.folderTree,
            folderNameById = folderNameById,
            folderPathDisplayMode = pathMode,
            priorityDisplayStyle = ui.preferences.priorityDisplayStyle,
            folderBadgeById = folderBadgeById,
            relativeFolderBadgeById = relativeFolderBadgeById,
            monolithFolderBadgeById = monolithFolderBadgeById,
            folderFullPathById = folderIndex.fullPathById,
            folderBreadcrumbsById = folderBreadcrumbsById,
            folderColorHexById = folderIndex.colorHexById,
            folderRootNameById = folderIndex.rootNameById,
            parentTaskTitleById = runwayResult.parentTitleByTaskId,
            tagsWithCounts = nav.tagsWithCounts,
            tagNameById = tagNameById,
            tagPathById = tagPathById,
            smartViewCounts = nav.smartViewCounts,
            tasks = sortedTasks,
            allActiveTasks = allTasks,
            deletedTasks = searchTrash.deletedTasks,
            searchQuery = searchTrash.searchQuery,
            isSearchOpen = searchTrash.isSearchOpen,
            searchIncludeCompleted = searchTrash.searchIncludeCompleted,
            taskSortMode = effectiveSortMode,
            calendarSelectedDate = nav.calendarSelectedDate,
            calendarViewMode = nav.calendarViewMode,
            calendarWeekStart = ui.preferences.calendarWeekStart,
            calendarEvents = activeCalendarEvents,
            selectedTaskId = selectedTaskId,
            selectedTask = selectedTask,
            selectedTaskSubtasks = subtasks,
            selectedAttachment = media.attachment,
            selectedFiles = media.files,
            selectedComments = media.comments,
            unreadActivityCount = media.unreadActivityCount,
            currentAccountId = media.account.first,
            currentAccountNickname = media.account.second,
            syncedInstallmentsJson = media.installmentsJson,
            taskTemplates = media.templates,
            quickInputText = ui.quickInputText,
            quickInputPlanDate = quickInputPlan(
                ui.quickInputPlanOverride,
                visibleCaptureDestination(nav.destination, ui.preferences.workspaceMode),
                nav.currentDate,
                nav.calendarSelectedDate
            ),
            parsedQuickInput = parsed,
            folderSuggestions = suggestions,
            continuousEntryEnabled = ui.continuousEntryEnabled,
            undoBanner = ui.undoBanner,
            isDarkTheme = ui.preferences.isDarkTheme,
            activeAccent = ui.preferences.accent,
            antiMisclickMode = ui.preferences.antiMisclickMode,
            taskSwipeActions = ui.preferences.taskSwipeActions,
            hapticIntensity = ui.preferences.hapticIntensity,
            hapticsEnabled = ui.preferences.hapticsEnabled,
            appLanguage = ui.preferences.appLanguage,
            notificationPreferences = ui.preferences.notifications,
            webDavConfig = ui.preferences.webDavConfig,
            aiConfig = ui.preferences.aiConfig,
            webDavStatus = searchTrash.webDavStatus,
            isMediumTreeExpanded = ui.isMediumTreeExpanded,
            isSettingsOpen = ui.isSettingsOpen,
            onboardingCompleted = ui.preferences.onboardingCompleted,
            backupStatus = ui.backupStatus,
            focusState = ui.focusState,
            quickInputFocusRequestTick = ui.quickInputFocusRequestTick
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = initialUiStateFromPreferences(userPreferencesRepository.preferences.value)
    )

    private fun initialUiStateFromPreferences(prefs: UserPreferences): MainUiState = MainUiState(
        workspaceMode = prefs.workspaceMode,
        hideCompletedTasks = prefs.hideCompletedTasks,
        onboardingCompleted = prefs.onboardingCompleted,
        executeTheme = prefs.executeTheme,
        atlasMapSettings = prefs.atlasMapSettings,
        atlasMapDark = prefs.atlasMapDark,
        dailyCapacityMinutes = prefs.dailyCapacityMinutes,
        savedVaultFilter = prefs.savedVaultFilter,
        savedVaultFilters = prefs.savedVaultFilters,
        isDarkTheme = prefs.isDarkTheme,
        activeAccent = prefs.accent,
        antiMisclickMode = prefs.antiMisclickMode,
        taskSwipeActions = prefs.taskSwipeActions,
        hapticIntensity = prefs.hapticIntensity,
        hapticsEnabled = prefs.hapticsEnabled,
        appLanguage = prefs.appLanguage,
        taskSortMode = NavigationDestination.fromStorageKey(destinationKeyFlow.value).taskSortMode(prefs.taskSortMode),
        folderPathDisplayMode = prefs.folderPathDisplayMode,
        priorityDisplayStyle = prefs.priorityDisplayStyle,
        notificationPreferences = prefs.notifications,
        webDavConfig = prefs.webDavConfig,
        aiConfig = prefs.aiConfig,
        calendarWeekStart = prefs.calendarWeekStart
    )

    override val executeUiState: StateFlow<ExecuteUiState> = uiState
        .map { it.toExecuteUiState() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = uiState.value.toExecuteUiState()
        )

    private fun MainUiState.toExecuteUiState(): ExecuteUiState {
        val activeIndex = focusedRunwayTaskId
            ?.let { id -> runwayQueue.indexOfFirst { it.id == id } }
            ?.takeIf { it >= 0 }
            ?: 0
        val focusedTask = runwayQueue.getOrNull(activeIndex)
        val inlineFlow = workspaceMode == WorkspaceMode.NOW &&
            focusState.isActive &&
            focusedTask != null &&
            focusState.task?.id == focusedTask.id
        val rollingBias = com.zero.todo.feature.tasklist.computeRollingEstimationBias(
            allTasks = allActiveTasks,
            allSessions = allFocusSessions,
            nowMillis = scheduleNowMillis
        )
        return ExecuteUiState(
            executeTheme = executeTheme,
            atlasMapSettings = atlasMapSettings,
            currentDate = currentDate,
            runwayQueue = runwayQueue,
            focusedTaskId = focusedTask?.id,
            focusedTaskIndex = activeIndex,
            focusedTask = focusedTask,
            scheduledTodayMinutes = scheduledTodayMinutes,
            overdueMinutes = overdueMinutes,
            todayActionTaskIds = todayActionTaskIds,
            nowTaskRequest = nowTaskRequest,
            dailyCapacityMinutes = dailyCapacityMinutes,
            todayCompletedCount = todayCompletedCount,
            triageCount = triageQueue.size,
            folderNameById = folderNameById,
            folderBadgeById = folderBadgeById,
            monolithFolderBadgeById = monolithFolderBadgeById,
            parentTaskTitleById = parentTaskTitleById,
            focusState = focusState,
            isInlineFlowActive = inlineFlow,
            quickInputText = quickInputText,
            quickInputPlanDate = quickInputPlanDate,
            parsedQuickInput = parsedQuickInput,
            folderSuggestions = folderSuggestions,
            continuousEntryEnabled = continuousEntryEnabled,
            undoBanner = undoBanner,
            aiConfigured = aiConfig.isConfigured,
            isDarkTheme = isDarkTheme,
            allActiveTasks = allActiveTasks,
            tagsWithCounts = tagsWithCounts,
            tagPathById = tagPathById,
            estimationBiasPercent = rollingBias?.biasPercent,
            estimationMultiplier = rollingBias?.multiplier,
            onboardingCompleted = onboardingCompleted
        )
    }

    fun handleWidgetLaunch(
        destinationKey: String?,
        taskId: String?,
        launchQuickInput: Boolean,
        launchWorkspaceMode: WorkspaceMode? = null,
        launchTriage: Boolean = false
    ) {
        if (launchWorkspaceMode != null) {
            setWorkspaceMode(launchWorkspaceMode)
        }
        if (!destinationKey.isNullOrBlank()) {
            selectDestination(NavigationDestination.fromStorageKey(destinationKey))
        }
        if (!taskId.isNullOrBlank()) {
            selectTask(taskId)
        }
        if (launchQuickInput) {
            if (launchWorkspaceMode == null) setWorkspaceMode(WorkspaceMode.VAULT)
            quickInputFocusRequestTickFlow.value = System.currentTimeMillis()
        }
        if (launchTriage) {
            setWorkspaceMode(WorkspaceMode.VAULT)
            openTriage()
        }
    }

    fun selectDestination(destination: NavigationDestination) {
        savedStateHandle[KEY_DESTINATION] = destination.toStorageKey()
    }

    fun setSearchOpen(open: Boolean) {
        savedStateHandle[KEY_SEARCH_OPEN] = open
        if (!open) {
            savedStateHandle[KEY_SEARCH_QUERY] = ""
        }
    }

    fun updateSearchQuery(query: String) {
        savedStateHandle[KEY_SEARCH_QUERY] = query
    }

    fun setTaskSortMode(mode: TaskSortMode) {
        userPreferencesRepository.setTaskSortMode(mode)
    }

    fun selectCalendarDate(date: LocalDate) {
        savedStateHandle[KEY_CALENDAR_DATE] = date.toString()
    }

    fun selectCalendarViewMode(mode: CalendarViewMode) {
        savedStateHandle[KEY_CALENDAR_VIEW_MODE] = mode.name
    }

    fun selectTask(taskId: String?) {
        savedStateHandle[KEY_SELECTED_TASK_ID] = taskId
    }

    fun openTaskContext(task: TaskItem, openMainTask: Boolean) {
        viewModelScope.launch {
            var target = taskRepository.getTaskById(task.id) ?: return@launch
            if (openMainTask) {
                val visited = hashSetOf(target.id)
                while (true) {
                    val parentId = target.parentTaskId ?: break
                    if (!visited.add(parentId)) break
                    target = taskRepository.getTaskById(parentId) ?: break
                }
            }
            val folder = target.folderId?.let { folderRepository.getFolderById(it) }
            if (!openMainTask && folder == null) return@launch

            setSearchOpen(false)
            selectDestination(folder?.let { NavigationDestination.FolderView(it.id) } ?: NavigationDestination.Inbox)
            selectTask(if (openMainTask) target.id else null)
        }
    }

    fun toggleIncludeSubfolders() {
        savedStateHandle[KEY_INCLUDE_SUBFOLDERS] = !includeSubfoldersFlow.value
    }

    fun toggleMediumTreeExpanded() {
        savedStateHandle[KEY_MEDIUM_TREE_EXPANDED] = !mediumTreeExpandedFlow.value
    }

    override fun openSettings() {
        backupStatusFlow.value = null
        webDavStatusFlow.value = null
        savedStateHandle[KEY_SETTINGS_OPEN] = true
    }

    fun closeSettings() {
        savedStateHandle[KEY_SETTINGS_OPEN] = false
    }

    fun setDarkTheme(isDark: Boolean) {
        userPreferencesRepository.setDarkTheme(isDark)
        pushSyncedPrefs()
        viewModelScope.launch { widgetRefresher.refreshAll() }
    }

    fun toggleTheme() {
        userPreferencesRepository.setDarkTheme(!userPreferencesRepository.preferences.value.isDarkTheme)
        pushSyncedPrefs()
        viewModelScope.launch { widgetRefresher.refreshAll() }
    }

    fun setAtlasMapDark(isDark: Boolean) {
        userPreferencesRepository.setAtlasMapDark(isDark)
    }

    fun setAccent(accent: ZeroAccent) {
        userPreferencesRepository.setAccent(accent)
        appIconSwitcher.syncAccentIcon(accent)
        pushSyncedPrefs()
        viewModelScope.launch { widgetRefresher.refreshAll() }
    }

    fun toggleAccent() {
        val next = userPreferencesRepository.preferences.value.accent.next()
        userPreferencesRepository.setAccent(next)
        appIconSwitcher.syncAccentIcon(next)
        pushSyncedPrefs()
        viewModelScope.launch { widgetRefresher.refreshAll() }
    }

    fun setAntiMisclickMode(mode: AntiMisclickMode) = userPreferencesRepository.setAntiMisclickMode(mode)

    fun setTaskSwipeAction(direction: TaskSwipeDirection, action: TaskSwipeAction) =
        userPreferencesRepository.setTaskSwipeAction(direction, action)

    fun setHapticIntensity(intensity: HapticIntensity) = userPreferencesRepository.setHapticIntensity(intensity)

    fun setHapticsEnabled(enabled: Boolean) = userPreferencesRepository.setHapticsEnabled(enabled)

    fun setAppLanguage(language: AppLanguage) {
        userPreferencesRepository.setAppLanguage(language)
        viewModelScope.launch { widgetRefresher.refreshAll() }
    }

    override fun setWorkspaceMode(mode: WorkspaceMode) {
        if (mode == WorkspaceMode.VAULT) clearNowRequest()
        userPreferencesRepository.setWorkspaceMode(mode)
    }

    private fun clearNowRequest() {
        val requestedId = nowTaskRequestFlow.value?.taskId ?: return
        nowTaskRequestFlow.value = null
        if (pinnedRunwayTaskIdFlow.value == requestedId) pinnedRunwayTaskIdFlow.value = null
        if (focusedRunwayTaskIdFlow.value == requestedId) focusedRunwayTaskIdFlow.value = null
    }

    override fun setExecuteTheme(theme: ExecuteTheme) {
        userPreferencesRepository.setExecuteTheme(theme)
        pushSyncedPrefs()
    }

    fun setAtlasMapSettings(settings: AtlasMapSettings) = userPreferencesRepository.setAtlasMapSettings(settings)

    fun setDailyCapacityMinutes(minutes: Int) {
        userPreferencesRepository.setDailyCapacityMinutes(minutes)
        pushSyncedPrefs()
    }

    fun setOnboardingCompleted(completed: Boolean) {
        userPreferencesRepository.setOnboardingCompleted(completed)
    }

    fun loadStarterExample(
        projectTitle: String,
        step1Title: String,
        step2Title: String,
        firstStepText: String
    ) {
        viewModelScope.launch {
            val today = currentDateFlow.value
            val root = taskRepository.createTask(
                title = projectTitle,
                plannedDate = today,
                estimatedMinutes = 25
            )
            val step1 = taskRepository.createTask(
                title = step1Title,
                parentTaskId = root.id,
                plannedDate = today,
                firstStep = firstStepText,
                estimatedMinutes = 5
            )
            taskRepository.createTask(
                title = step2Title,
                parentTaskId = root.id,
                plannedDate = today,
                estimatedMinutes = 15
            )
            userPreferencesRepository.setOnboardingCompleted(true)
            focusedRunwayTaskIdFlow.value = step1.id
            widgetRefresher.refreshAll()
        }
    }

    fun setFolderPathDisplayMode(mode: FolderPathDisplayMode) {
        userPreferencesRepository.setFolderPathDisplayMode(mode)
        viewModelScope.launch { widgetRefresher.refreshAll() }
    }

    fun setPriorityDisplayStyle(style: PriorityDisplayStyle) {
        userPreferencesRepository.setPriorityDisplayStyle(style)
    }

    fun setCalendarWeekStart(weekStart: CalendarWeekStart) {
        userPreferencesRepository.setCalendarWeekStart(weekStart)
        pushSyncedPrefs()
        viewModelScope.launch { widgetRefresher.refreshTasks() }
    }

    fun saveCalendarEvent(event: CalendarEvent) {
        viewModelScope.launch {
            val saved = calendarEventRepository.saveEvent(event)
            reminderScheduler.syncEventReminder(saved)
        }
    }

    suspend fun moveCalendarEvent(event: CalendarEvent, writeDestination: suspend () -> Unit): Result<Unit> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            runCatching {
                calendarEventRepository.moveToDevice(event, writeDestination)
            }.onSuccess {
                runCatching { reminderScheduler.cancelEventReminder(event.id) }.onFailure {
                    android.util.Log.w("ZERO", "Could not clear the moved event reminder", it)
                }
            }
        }

    fun deleteCalendarEvent(event: CalendarEvent) {
        viewModelScope.launch {
            val previous = calendarEventRepository.deleteEvent(event.id) ?: return@launch
            reminderScheduler.cancelEventReminder(event.id)
            recordUndo(
                UndoBannerState(
                    taskId = previous.id,
                    taskTitle = previous.title,
                    undoType = UndoType.RESTORE_DELETED_EVENT,
                    deletedEvent = previous
                )
            )
        }
    }

    fun updateNotificationPreferences(config: NotificationPreferences) {
        userPreferencesRepository.setNotificationPreferences(config)
        reminderScheduler.syncDailyBriefings(config)
        pushSyncedPrefs()
    }

    override fun openTriage() {
        triageSessionFlow.update { if (it?.isOpen == true) it else TriageSession() }
    }

    fun closeTriage() {
        triageSessionFlow.update { it?.copy(isOpen = false) }
    }

    override fun selectFocusedRunwayTask(taskId: String) {
        focusedRunwayTaskIdFlow.value = taskId
    }

    override fun focusNextRunwayTask() {
        val queue = uiState.value.runwayQueue
        if (queue.size <= 1) return
        val currentId = uiState.value.focusedRunwayTaskId ?: queue.first().id
        val idx = queue.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        focusedRunwayTaskIdFlow.value = queue[(idx + 1) % queue.size].id
    }

    override fun focusPreviousRunwayTask() {
        val queue = uiState.value.runwayQueue
        if (queue.size <= 1) return
        val currentId = uiState.value.focusedRunwayTaskId ?: queue.first().id
        val idx = queue.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        focusedRunwayTaskIdFlow.value = queue[(idx - 1 + queue.size) % queue.size].id
    }

    override fun skipTaskInRunway(task: TaskItem) {
        if (nowTaskRequestFlow.value?.taskId == task.id) nowTaskRequestFlow.value = null
        if (pinnedRunwayTaskIdFlow.value == task.id) {
            pinnedRunwayTaskIdFlow.value = null
        }
        if (focusedRunwayTaskIdFlow.value == task.id) {
            val queue = uiState.value.runwayQueue
            val nextCandidate = queue.firstOrNull { it.id != task.id }?.id
            focusedRunwayTaskIdFlow.value = nextCandidate
        }
        skippedRunwayIdsFlow.value = skippedRunwayIdsFlow.value.filterNot { it == task.id } + task.id
    }

    /**
     * ADHD Blind Draw ("盲抽") — breaks choice paralysis by drawing a different runway task
     * to the top spotlight card when multiple tasks are queued.
     */
    fun shuffleRunway() {
        val queue = uiState.value.runwayQueue
        if (queue.size <= 1) return
        val currentTopId = queue.first().id
        val others = queue.drop(1)
        val picked = others.random()
        skippedRunwayIdsFlow.value = skippedRunwayIdsFlow.value.filterNot { it == picked.id }
        if (picked.id != currentTopId) {
            pinnedRunwayTaskIdFlow.value = picked.id
        }
    }

    override fun openTaskDetailFromNow(task: TaskItem) {
        selectTask(task.id)
        setWorkspaceMode(WorkspaceMode.VAULT)
    }

    override fun updateTaskFirstStep(task: TaskItem, firstStep: String?) {
        val clean = firstStep?.trim()?.ifBlank { null }
        viewModelScope.launch {
            taskRepository.updateTask(task.id) { current ->
                current.copy(
                    firstStep = clean,
                    firstStepCompleted = clean == current.firstStep && current.firstStepCompleted
                )
            }
        }
    }

    /**
     * Marks the lightweight First Tiny Step done and smoothly launches Forward Momentum (Stopwatch)
     * flow mode so the user rides dopamine straight into execution without countdown stress.
     */
    override fun completeFirstStepAndStartFlow(task: TaskItem) {
        viewModelScope.launch {
            val updated = taskRepository.updateTask(task.id) { it.copy(firstStepCompleted = true) } ?: return@launch
            focusController.openFocus(
                task = updated,
                initialMode = FocusMode.STOPWATCH,
                autoStart = true
            )
        }
    }

    override fun updateTaskEffort(task: TaskItem, estimatedMinutes: Int?) {
        viewModelScope.launch {
            taskRepository.updateTask(task.id) { it.copy(estimatedMinutes = estimatedMinutes) }
        }
    }

    fun planTask(task: TaskItem, date: LocalDate?, startMinute: Int? = null) {
        viewModelScope.launch {
            saveTaskPlan(task.id, date, startMinute)
            widgetRefresher.refreshTasks()
        }
    }

    fun setProjectStartMonth(task: TaskItem, month: YearMonth?) {
        viewModelScope.launch {
            taskRepository.setProjectStartMonth(task.id, month)
        }
    }

    private suspend fun saveTaskPlan(taskId: String, date: LocalDate?, startMinute: Int? = null): TaskItem? =
        taskRepository.updateTask(taskId) { current ->
            val newPlan = date?.toString()
            val previous = current.plannedDate
            current.copy(
                plannedDate = newPlan,
                deferCount = if (newPlan != null && previous != null && newPlan > previous) {
                    (current.deferCount.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                } else {
                    current.deferCount
                },
                plannedStartMinute = startMinute?.takeIf { date != null && it in 0..1439 }
            )
        }

    fun startTaskNow(task: TaskItem) {
        viewModelScope.launch {
            val root = taskRepository.getTaskById(task.id)?.takeUnless { it.isCompleted || it.isDeleted }
                ?: return@launch
            val descendants = taskRepository.getDescendantSubtasksSnapshot(root.id)
                .filterNot { it.isCompleted || it.isDeleted }
            val parentIds = descendants.mapNotNullTo(HashSet()) { it.parentTaskId }
            val chosen = if (root.id in parentIds) {
                descendants.firstOrNull { it.id !in parentIds } ?: return@launch
            } else {
                root
            }
            pinnedRunwayTaskIdFlow.value = chosen.id
            focusedRunwayTaskIdFlow.value = chosen.id
            nowTaskRequestFlow.value = NowTaskRequest(chosen.id)
            skippedRunwayIdsFlow.value = skippedRunwayIdsFlow.value.filterNot { it == chosen.id }
            setWorkspaceMode(WorkspaceMode.NOW)
        }
    }

    fun triageScheduleToday(task: TaskItem) = planFromTriage(task, currentDateFlow.value)

    fun triageDeferTomorrow(task: TaskItem) = planFromTriage(task, currentDateFlow.value.plusDays(1))

    private fun planFromTriage(task: TaskItem, date: LocalDate) = saveTriageAction(task) {
        val startTime = task.plannedStartMinute.takeIf { task.plannedDate == date.toString() }
        saveTaskPlan(task.id, date, startTime) != null
    }

    fun triageChangeDeadline(task: TaskItem, date: LocalDate) = saveTriageAction(task) {
        rescheduleWithReminderReview(listOf(task.id), date)
        true
    }

    fun triageSkip(task: TaskItem) {
        triageSessionFlow.update { session ->
            if (session?.isOpen != true || session.filingTaskId != null) return@update session
            session.copy(setAsideTaskIds = session.setAsideTaskIds + task.id, failedFilingTaskId = null)
        }
    }

    fun triageMoveToFolder(task: TaskItem, folderId: String?) = saveTriageAction(task) {
        val change = taskRepository.moveTaskToFolderWithUndo(task.id, folderId)
        if (folderId != null) userPreferencesRepository.recordTriageFolder(folderId)
        if (change != null) {
            recordUndo(
                UndoBannerState(
                    taskId = task.id,
                    taskTitle = task.title,
                    undoType = UndoType.RESTORE_TASK_PLACEMENT,
                    placementChange = change,
                    fromTriage = true
                )
            )
            widgetRefresher.refreshTasks()
        }
        true
    }

    private fun saveTriageAction(task: TaskItem, action: suspend () -> Boolean) {
        val session = triageSessionFlow.value?.takeIf { it.isOpen } ?: return
        if (session.filingTaskId != null || task.id in session.setAsideTaskIds) return
        val filing = session.copy(filingTaskId = task.id, failedFilingTaskId = null)
        if (!triageSessionFlow.compareAndSet(session, filing)) return

        viewModelScope.launch {
            val saved = try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                false
            }
            val finished = if (saved) {
                session.copy(setAsideTaskIds = session.setAsideTaskIds + task.id, failedFilingTaskId = null)
            } else {
                session.copy(failedFilingTaskId = task.id)
            }
            // A save can finish after the user has closed or reopened the deck.
            triageSessionFlow.compareAndSet(filing, finished)
            if (saved) widgetRefresher.refreshTasks()
        }
    }

    fun createTag(name: String, parentId: String? = null) {
        viewModelScope.launch {
            if (TagTreeBuilder.parseTagPathSegments(name).isEmpty()) return@launch
            tagRepository.createTag(name = name, parentId = parentId)
            widgetRefresher.refreshTasks()
        }
    }

    fun toggleTagExpanded(tagId: String, isExpanded: Boolean) {
        viewModelScope.launch {
            tagRepository.setTagExpanded(tagId, isExpanded)
        }
    }

    fun placeTag(tagId: String, parentId: String?, precedingId: String?, followingId: String?) {
        viewModelScope.launch {
            val change = tagRepository.moveTagBetweenWithUndo(tagId, parentId, precedingId, followingId)
                ?: return@launch
            recordUndo(
                UndoBannerState(
                    taskId = change.tagId,
                    taskTitle = change.tagName,
                    undoType = UndoType.RESTORE_TAG_PLACEMENT,
                    tagPlacementChange = change
                )
            )
            widgetRefresher.refreshTasks()
            if (change.parentChanged) {
                geofenceController.syncAllGeofences()
            }
        }
    }

    fun renameTag(tagId: String, newName: String) {
        viewModelScope.launch {
            tagRepository.renameTag(tagId, newName)
            widgetRefresher.refreshTasks()
        }
    }

    fun deleteTag(tagId: String) {
        viewModelScope.launch {
            val subtreeIds = TagTreeBuilder.collectDescendantIds(
                rootTagId = tagId,
                tags = uiState.value.tagsWithCounts.map { it.tag }
            )
            tagRepository.softDeleteTag(tagId)
            val currentDest = NavigationDestination.fromStorageKey(destinationKeyFlow.value)
            if (currentDest is NavigationDestination.TagView &&
                (currentDest.tagId == tagId || currentDest.tagId in subtreeIds)
            ) {
                selectDestination(NavigationDestination.Inbox)
            }
            geofenceController.syncAllGeofences()
            widgetRefresher.refreshTasks()
        }
    }

    fun updateTagPlaceConfig(tagId: String, isPlaceTag: Boolean, triggerMode: PlaceTriggerMode) {
        viewModelScope.launch {
            tagRepository.updateTagPlaceConfig(tagId, isPlaceTag, triggerMode)
            geofenceController.syncAllGeofences()
            widgetRefresher.refreshTasks()
        }
    }

    fun addTagPlace(
        tagId: String,
        label: String,
        address: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int
    ) {
        viewModelScope.launch {
            val tag = uiState.value.tagsWithCounts.firstOrNull { it.tag.id == tagId }?.tag
            if (tag != null && !tag.isPlaceTag) {
                tagRepository.updateTagPlaceConfig(tagId, true, tag.placeTriggerMode)
            }
            tagRepository.addTagPlace(
                tagId = tagId,
                label = label,
                address = address,
                latitude = latitude,
                longitude = longitude,
                radiusMeters = radiusMeters
            )
            geofenceController.syncAllGeofences()
            widgetRefresher.refreshTasks()
        }
    }

    fun updateTagPlace(place: TagPlace) {
        viewModelScope.launch {
            tagRepository.updateTagPlace(place)
            geofenceController.syncAllGeofences()
            widgetRefresher.refreshTasks()
        }
    }

    fun deleteTagPlace(placeId: String) {
        viewModelScope.launch {
            tagRepository.deleteTagPlace(placeId)
            geofenceController.syncAllGeofences()
            widgetRefresher.refreshTasks()
        }
    }

    fun resyncGeofences() {
        viewModelScope.launch {
            geofenceController.syncAllGeofences()
        }
    }

    fun testPlaceReminder(tag: TagItem, place: TagPlace) {
        val matchingIds = TagTreeBuilder.collectDescendantIds(
            rootTagId = tag.id,
            tags = uiState.value.tagsWithCounts.map { it.tag }
        ) + tag.id
        val openTasks = uiState.value.allActiveTasks
            .filter { task -> !task.isCompleted && task.tags.any { it.id in matchingIds } }
        if (openTasks.isEmpty()) return

        var isEnter = tag.placeTriggerMode != PlaceTriggerMode.EXIT
        var titles = openTasks
            .filter { GeofenceEvaluator.shouldTriggerTask(tag.placeTriggerMode, it.placeTriggerOverride, isEnter) }
            .map { it.title }
        if (titles.isEmpty()) {
            isEnter = !isEnter
            titles = openTasks
                .filter { GeofenceEvaluator.shouldTriggerTask(tag.placeTriggerMode, it.placeTriggerOverride, isEnter) }
                .map { it.title }
        }
        if (titles.isEmpty()) return

        geofenceController.triggerTestNotification(
            tag = tag,
            place = place,
            isEnter = isEnter,
            taskTitles = titles
        )
    }

    fun updateTaskPlaceTriggerOverride(task: TaskItem, triggerMode: PlaceTriggerMode?) {
        viewModelScope.launch {
            taskRepository.updateTask(task.id) { it.copy(placeTriggerOverride = triggerMode) }
            geofenceController.syncAllGeofences()
        }
    }

    fun geofencePermissionState(): GeofencePermissionState =
        geofenceController.permissionState()

    fun updateWebDavConfig(config: WebDavConfig) {
        viewModelScope.launch { backupManager.webDav.save(config) }
        webDavStatusFlow.value = null
    }

    fun testWebDavConnection(config: WebDavConfig) {
        webDavStatusFlow.value = WebDavUiStatus.Working
        viewModelScope.launch {
            webDavSyncManager.testConnection(config)
                .onSuccess { webDavStatusFlow.value = WebDavUiStatus.TestSuccess }
                .onFailure { err -> webDavStatusFlow.value = WebDavUiStatus.Error(err.message ?: "Error") }
        }
    }

    fun pushWebDavBackup() {
        val config = uiState.value.webDavConfig
        val scope = config.ownerScope ?: return
        webDavStatusFlow.value = WebDavUiStatus.Working
        viewModelScope.launch {
            runCatching {
                val (destination, payload) = backupManager.webDavExport(scope, automatic = false) ?: return@launch
                webDavSyncManager.pushBackup(destination, payload).getOrThrow()
                backupManager.webDav.recordSuccess(destination)
            }.onSuccess {
                webDavStatusFlow.value = WebDavUiStatus.PushSuccess
            }.onFailure { err ->
                webDavStatusFlow.value = WebDavUiStatus.Error(err.message ?: "Push failed")
            }
        }
    }

    fun pullWebDavBackup() {
        val config = uiState.value.webDavConfig
        val scope = config.ownerScope ?: return
        webDavStatusFlow.value = WebDavUiStatus.Working
        viewModelScope.launch {
            try {
                val payload = webDavSyncManager.pullBackup(config).getOrThrow()
                if (!backupManager.webDav.isActive(scope)) return@launch
                prepareBackupRestore(payload, webDavScope = scope)
                webDavStatusFlow.value = null
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                webDavStatusFlow.value = if (error is InvalidBackupException) {
                    WebDavUiStatus.InvalidBackup
                } else {
                    WebDavUiStatus.Error(error.message.orEmpty())
                }
            }
        }
    }

    fun prepareAccountSwitch() {
        closeSettings()
        exitFocus()
        setSearchOpen(false)
        selectTask(null)
        selectDestination(NavigationDestination.Inbox)
        clearUndoHistory()
        triageSessionFlow.value = null
        nowTaskRequestFlow.value = null
        pinnedRunwayTaskIdFlow.value = null
        focusedRunwayTaskIdFlow.value = null
        skippedRunwayIdsFlow.value = emptyList()
        cancelBackupRestore()
        dismissExpiredReminderReview()
        closeTaskParentPicker()
        closeAiCapture()
        closeAiBreakdown()
    }

    fun refreshAccountWorkspace() {
        viewModelScope.launch {
            rescheduleAllUpcomingReminders()
            geofenceController.syncAllGeofences()
            widgetRefresher.refreshTasks()
        }
    }

    suspend fun generateJsonBackup(): String = backupManager.exportJson()

    suspend fun generateMarkdownExport(): String = backupManager.exportMarkdown()

    suspend fun generateIcsExport(): String = backupManager.exportIcs()

    fun reportBackupStatus(status: BackupUiStatus) {
        backupStatusFlow.value = status
    }

    fun importJsonBackup(jsonPayload: String) = previewBackup { jsonPayload }

    fun previewPreviousBackup() = previewBackup { backupManager.readRestorePoint() }

    private fun previewBackup(load: suspend () -> String?) {
        viewModelScope.launch {
            try {
                val payload = load()
                if (payload == null) {
                    backupStatusFlow.value = BackupUiStatus.NoRestorePoint
                } else {
                    prepareBackupRestore(payload)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                reportRestoreError(error)
            }
        }
    }

    private suspend fun prepareBackupRestore(payload: String, webDavScope: String? = null) {
        if (backupStatusFlow.value == BackupUiStatus.Restoring) return
        val preview = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            backupManager.previewRestore(payload)
        }
        if (backupStatusFlow.value == BackupUiStatus.Restoring) return
        pendingBackupRestore = payload to webDavScope
        backupStatusFlow.value = BackupUiStatus.Preview(preview)
    }

    fun cancelBackupRestore() {
        pendingBackupRestore = null
        if (backupStatusFlow.value is BackupUiStatus.Preview) backupStatusFlow.value = null
    }

    fun confirmBackupRestore(confirmedPreview: BackupRestorePreview) {
        val visiblePreview = backupStatusFlow.value as? BackupUiStatus.Preview
        if (visiblePreview?.details !== confirmedPreview) return
        val (payload, webDavScope) = pendingBackupRestore ?: return
        pendingBackupRestore = null
        backupStatusFlow.value = BackupUiStatus.Restoring
        viewModelScope.launch {
            try {
                val summary = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    backupManager.importJson(payload, saveRestorePoint = true, keepSharedTasks = true, expectedWebDavScope = webDavScope)
                }
                selectTask(null)
                selectDestination(NavigationDestination.Inbox)
                clearUndoHistory()
                rescheduleAllUpcomingReminders()
                geofenceController.syncAllGeofences()
                widgetRefresher.refreshTasks()
                backupStatusFlow.value = BackupUiStatus.ImportSuccess(summary)
                if (webDavScope != null) webDavStatusFlow.value = WebDavUiStatus.PullSuccess(summary)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                reportRestoreError(error)
            }
        }
    }

    private fun reportRestoreError(error: Exception) {
        backupStatusFlow.value = if (error is InvalidBackupException) {
            BackupUiStatus.InvalidBackup
        } else {
            BackupUiStatus.Error(error.message.orEmpty())
        }
    }

    fun updateQuickInputText(text: String) {
        savedStateHandle[KEY_QUICK_INPUT] = text
    }

    override fun editQuickInputText(edit: (String) -> String) {
        updateQuickInputText(edit(quickInputTextFlow.value))
    }

    fun prefillQuickInputPriority(priority: TaskPriority) {
        val prefix = if (priority == TaskPriority.NONE) "" else "!${priority.value} "
        savedStateHandle[KEY_QUICK_INPUT] = prefix
        selectDestination(NavigationDestination.Inbox)
        quickInputFocusRequestTickFlow.value = System.currentTimeMillis()
    }

    override fun toggleContinuousEntry() {
        savedStateHandle[KEY_CONTINUOUS_ENTRY] = !continuousEntryFlow.value
    }

    fun setQuickInputPlan(date: LocalDate?) {
        savedStateHandle[KEY_QUICK_INPUT_PLAN] = date?.toString().orEmpty()
    }

    override fun submitQuickInput() {
        val raw = quickInputTextFlow.value.trim()
        if (raw.isEmpty()) return
        val destination = currentCaptureDestination()
        val plan = capturePlanFor(destination)
        savedStateHandle[KEY_QUICK_INPUT] = ""
        savedStateHandle[KEY_QUICK_INPUT_PLAN] = null
        viewModelScope.launch {
            createStructuredTaskFromText(raw, destination, plan)
            widgetRefresher.refreshTasks()
        }
    }

    private fun visibleCaptureDestination(destination: NavigationDestination, mode: WorkspaceMode) =
        if (mode == WorkspaceMode.NOW) NavigationDestination.Inbox else destination

    private fun currentCaptureDestination() = visibleCaptureDestination(
        NavigationDestination.fromStorageKey(destinationKeyFlow.value),
        userPreferencesRepository.preferences.value.workspaceMode
    )

    private fun capturePlanFor(destination: NavigationDestination): LocalDate? {
        val today = currentDateFlow.value
        val calendarDate = runCatching { LocalDate.parse(calendarDateIsoFlow.value) }.getOrDefault(today)
        return quickInputPlan(quickInputPlanOverrideFlow.value, destination, today, calendarDate)
    }

    private fun quickInputPlan(
        override: String?,
        destination: NavigationDestination,
        today: LocalDate,
        calendarDate: LocalDate
    ): LocalDate? {
        if (override != null) return runCatching { LocalDate.parse(override) }.getOrNull()
        return when (destination) {
            NavigationDestination.Today -> today
            NavigationDestination.Tomorrow -> today.plusDays(1)
            NavigationDestination.Calendar -> calendarDate
            else -> null
        }
    }

    override fun submitVoiceInput(spokenText: String) {
        val trimmed = spokenText.trim()
        if (trimmed.isEmpty()) return
        val existing = savedStateHandle.get<String>(KEY_QUICK_INPUT).orEmpty()
        val combined = if (existing.isBlank()) {
            trimmed
        } else {
            "${existing.trimEnd()} $trimmed"
        }
        savedStateHandle[KEY_QUICK_INPUT] = combined
    }

    fun createFolder(name: String, parentId: String?, colorHex: String? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val created = folderRepository.createFolder(
                name = trimmed,
                parentId = parentId,
                colorHex = if (parentId == null) colorHex else null
            )
            if (parentId != null) {
                folderRepository.setFolderExpanded(parentId, true)
            }
            selectDestination(NavigationDestination.FolderView(created.id))
        }
    }

    fun updateFolderColor(folderId: String, colorHex: String?) {
        viewModelScope.launch {
            val existingIcon = folderRepository.getFolderById(folderId)?.icon
            folderRepository.updateFolderAppearance(folderId, existingIcon, colorHex)
        }
    }

    fun setFolderExpanded(folderId: String, isExpanded: Boolean) {
        viewModelScope.launch {
            folderRepository.setFolderExpanded(folderId, isExpanded)
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            folderRepository.renameFolder(folderId, trimmed)
        }
    }

    fun placeFolder(folderId: String, parentId: String?, precedingId: String?, followingId: String?) {
        viewModelScope.launch {
            try {
                val change = folderRepository.reorderFolderBetweenWithUndo(
                    folderId, parentId, precedingId, followingId
                ) ?: return@launch
                recordUndo(
                    UndoBannerState(
                        taskId = change.folderId,
                        taskTitle = change.folderName,
                        undoType = UndoType.RESTORE_FOLDER_PLACEMENT,
                        folderPlacementChange = change
                    )
                )
                widgetRefresher.refreshTasks()
            } catch (_: IllegalArgumentException) {
                // The source or target disappeared after the drag began.
            }
        }
    }

    fun setHideCompletedTasks(hide: Boolean) {
        userPreferencesRepository.setHideCompletedTasks(hide)
        pushSyncedPrefs()
    }

    fun saveVaultFilter(filter: String) {
        userPreferencesRepository.saveVaultFilter(filter)
        pushSyncedFilters()
    }

    fun saveNamedVaultFilter(name: String, filterJson: String) {
        userPreferencesRepository.saveNamedVaultFilter(name, filterJson)
        pushSyncedFilters()
    }

    fun deleteNamedVaultFilter(id: String) {
        userPreferencesRepository.deleteNamedVaultFilter(id)
        pushSyncedFilters()
    }

    fun saveSyncedInstallmentsJson(json: String) {
        if (json.isBlank() || json == "{}") return
        val now = System.currentTimeMillis()
        lastSyncedPrefUpdatedAt[SyncedPreferencesCodec.KEY_INSTALLMENTS] = now
        syncedInstallmentsJsonFlow.value = json
        viewModelScope.launch {
            taskRepository.upsertSyncedPreference(SyncedPreferencesCodec.KEY_INSTALLMENTS, json, now)
        }
    }

    private fun pushSyncedPrefs() {
        val now = System.currentTimeMillis()
        lastSyncedPrefUpdatedAt[SyncedPreferencesCodec.KEY_PREFS] = now
        val json = SyncedPreferencesCodec.encodePrefs(userPreferencesRepository.preferences.value)
        viewModelScope.launch {
            taskRepository.upsertSyncedPreference(SyncedPreferencesCodec.KEY_PREFS, json, now)
        }
    }

    private fun pushSyncedFilters() {
        val now = System.currentTimeMillis()
        lastSyncedPrefUpdatedAt[SyncedPreferencesCodec.KEY_FILTERS] = now
        val json = SyncedPreferencesCodec.encodeFilters(userPreferencesRepository.preferences.value.savedVaultFilters)
        viewModelScope.launch {
            taskRepository.upsertSyncedPreference(SyncedPreferencesCodec.KEY_FILTERS, json, now)
        }
    }

    private fun applySyncedPreferences(entries: List<com.zero.todo.data.local.entity.SyncedPreferenceEntity>) {
        for (entry in entries) {
            val prev = lastSyncedPrefUpdatedAt[entry.id] ?: 0L
            if (entry.updatedAt <= prev) continue
            lastSyncedPrefUpdatedAt[entry.id] = entry.updatedAt
            when (entry.id) {
                SyncedPreferencesCodec.KEY_PREFS -> {
                    val decoded = SyncedPreferencesCodec.decodePrefs(entry.payload) ?: continue
                    val current = userPreferencesRepository.preferences.value
                    decoded.weekStart?.let { if (it != current.calendarWeekStart) userPreferencesRepository.setCalendarWeekStart(it) }
                    decoded.allDayReminderMinutes?.let {
                        if (it != current.notifications.defaultAllDayReminderMinutes) {
                            userPreferencesRepository.setNotificationPreferences(
                                current.notifications.copy(defaultAllDayReminderMinutes = it)
                            )
                        }
                    }
                    decoded.dailyCapacityMinutes?.let { if (it != current.dailyCapacityMinutes) userPreferencesRepository.setDailyCapacityMinutes(it) }
                    decoded.hideCompletedTasks?.let { if (it != current.hideCompletedTasks) userPreferencesRepository.setHideCompletedTasks(it) }
                    decoded.isDarkTheme?.let { if (it != current.isDarkTheme) userPreferencesRepository.setDarkTheme(it) }
                    decoded.accent?.let {
                        if (it != current.accent) {
                            userPreferencesRepository.setAccent(it)
                            appIconSwitcher.syncAccentIcon(it)
                        }
                    }
                    decoded.executeTheme?.let { if (it != current.executeTheme) userPreferencesRepository.setExecuteTheme(it) }
                }
                SyncedPreferencesCodec.KEY_FILTERS -> {
                    val views = SyncedPreferencesCodec.decodeFilters(entry.payload) ?: continue
                    userPreferencesRepository.replaceSavedNamedVaultFilters(views)
                }
                SyncedPreferencesCodec.KEY_INSTALLMENTS -> {
                    if (entry.payload.isNotBlank()) syncedInstallmentsJsonFlow.value = entry.payload
                }
            }
        }
    }

    suspend fun moveVaultTasks(taskIds: List<String>, folderId: String?) {
        val changes = taskRepository.moveTasksToFolderWithUndo(taskIds, folderId)
        if (changes.isNotEmpty()) {
            recordUndo(
                UndoBannerState(
                    taskId = changes.first().taskId,
                    taskTitle = "",
                    undoType = UndoType.RESTORE_BATCH_MOVED,
                    batchChange = BatchUndoChange.MovedTasks(changes),
                    affectedCount = changes.size
                )
            )
        }
        widgetRefresher.refreshTasks()
    }

    suspend fun tagVaultTasks(taskIds: List<String>, tagId: String) {
        val activeIds = taskIds.filter { taskRepository.getTaskById(it)?.isDeleted == false }
        val added = tagRepository.attachTagToTasksReturningAdded(activeIds, tagId)
        if (added.isNotEmpty()) {
            recordUndo(
                UndoBannerState(
                    taskId = tagId,
                    taskTitle = "",
                    undoType = UndoType.RESTORE_BATCH_TAGGED,
                    batchChange = BatchUndoChange.TaggedTasks(tagId, added),
                    affectedCount = added.size
                )
            )
        }
        geofenceController.syncAllGeofences()
        widgetRefresher.refreshTasks()
    }

    suspend fun rescheduleVaultTasks(taskIds: List<String>, date: LocalDate) =
        rescheduleWithReminderReview(taskIds, date, recordBatchUndo = true)

    private suspend fun rescheduleWithReminderReview(
        taskIds: List<String>,
        date: LocalDate,
        recordBatchUndo: Boolean = false
    ) {
        val change = taskRepository.rescheduleTasksToDateWithUndo(taskIds, date)
        val updated = taskIds.mapNotNull { taskRepository.getTaskById(it) }
        reviewRescheduledReminders(updated)
        if (recordBatchUndo && change != null) {
            recordUndo(
                UndoBannerState(
                    taskId = change.before.first().taskId,
                    taskTitle = "",
                    undoType = UndoType.RESTORE_BATCH_RESCHEDULED,
                    batchChange = change,
                    affectedCount = change.before.size
                )
            )
        }
        widgetRefresher.refreshTasks()
    }

    private fun reviewRescheduledReminders(tasks: List<TaskItem>) {
        val now = System.currentTimeMillis()
        val expired = tasks.mapNotNull { task ->
            syncTaskReminder(task)
            val reminder = task.reminderAt ?: return@mapNotNull null
            if (!task.reminderDisabled && !task.isCompleted && !task.isDeleted && reminder <= now) {
                ExpiredReminder(task.id, task.title, reminder)
            } else {
                null
            }
        }
        _expiredReminders.update { pending ->
            val touched = tasks.mapTo(HashSet()) { it.id }
            pending.filterNot { it.taskId in touched } + expired
        }
    }

    fun dismissExpiredReminderReview() {
        _expiredReminders.value = emptyList()
    }

    fun rescheduleExpiredReminders(time: Long) {
        if (time <= System.currentTimeMillis()) return
        val requests = _expiredReminders.value
        _expiredReminders.value = emptyList()
        viewModelScope.launch {
            requests.forEach { request ->
                taskRepository.updateTask(request.taskId) {
                    if (it.reminderAt == request.previousTime && !it.reminderDisabled &&
                        !it.isCompleted && !it.isDeleted
                    ) {
                        it.copy(reminderAt = time, installmentReminderRule = null)
                    } else {
                        it
                    }
                }?.let(::syncTaskReminder)
            }
            widgetRefresher.refreshTasks()
        }
    }

    fun moveTaskToFolder(taskId: String, targetFolderId: String?) {
        viewModelScope.launch {
            val change = taskRepository.moveTaskToFolderWithUndo(taskId, targetFolderId)
            if (change != null) {
                val title = taskRepository.getTaskById(taskId)?.title.orEmpty()
                recordUndo(
                    UndoBannerState(
                        taskId = taskId,
                        taskTitle = title,
                        undoType = UndoType.RESTORE_TASK_PLACEMENT,
                        placementChange = change
                    )
                )
            }
            widgetRefresher.refreshTasks()
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            folderRepository.softDeleteFolder(folderId, deleteContainedTasks = false)
            val currentDest = NavigationDestination.fromStorageKey(destinationKeyFlow.value)
            if (currentDest is NavigationDestination.FolderView && currentDest.folderId == folderId) {
                selectDestination(NavigationDestination.Inbox)
            }
            widgetRefresher.refreshTasks()
        }
    }

    fun planOverdueForToday() {
        val schedule = TaskSchedule()
        val overdueIds = uiState.value.tasks.filter(schedule::isOverdue).map(TaskItem::id)
        if (overdueIds.isEmpty()) return
        viewModelScope.launch {
            taskRepository.planOverdueTasksForToday(overdueIds, schedule)
            widgetRefresher.refreshTasks()
        }
    }

    override fun toggleTaskCompletion(task: TaskItem) {
        viewModelScope.launch {
            val newCompleted = !task.isCompleted
            val spawned = if (newCompleted) {
                val copies = taskRepository.completeTask(task.id, currentDateFlow.value) ?: return@launch
                reminderScheduler.cancelTaskReminder(task.id)
                copies.forEach(::syncTaskReminder)
                copies
            } else {
                taskRepository.setTaskCompleted(task.id, false)
                taskRepository.getTaskById(task.id)?.let(::syncTaskReminder)
                emptyList()
            }
            if (task.id in sharedTaskIdsFlow.value || !task.assigneeName.isNullOrBlank()) {
                val author = currentAccountFlow.value.second ?: "ZERO"
                val activityText = if (newCompleted) "✓ ${task.title}" else "↺ ${task.title}"
                taskRepository.addTaskComment(task.id, author, activityText, TaskCommentKind.ACTIVITY)
            }

            focusController.syncFocusedTask(task.copy(isCompleted = newCompleted))
            if (newCompleted && pinnedRunwayTaskIdFlow.value == task.id) {
                pinnedRunwayTaskIdFlow.value = null
            }
            if (newCompleted && focusedRunwayTaskIdFlow.value == task.id) {
                focusedRunwayTaskIdFlow.value = null
            }
            recordUndo(
                UndoBannerState(
                    taskId = task.id,
                    taskTitle = task.title,
                    undoType = if (newCompleted) UndoType.REVERT_COMPLETE else UndoType.REVERT_UNCOMPLETE,
                    spawnedTaskId = spawned.firstOrNull()?.id
                )
            )
            widgetRefresher.refreshTasks()
        }
    }

    fun indentTask(task: TaskItem, parentTaskId: String) {
        viewModelScope.launch {
            val change = taskRepository.placeTaskInList(task.id, parentTaskId) ?: return@launch
            showTaskPlacementUndo(task, change)
        }
    }

    fun outdentTask(task: TaskItem) {
        viewModelScope.launch {
            val change = taskRepository.outdentTask(task.id) ?: return@launch
            showTaskPlacementUndo(task, change)
        }
    }

    fun reorderTask(task: TaskItem, parentTaskId: String?, beforeTaskId: String?) {
        if (searchOpenFlow.value && searchQueryFlow.value.isNotBlank()) return
        val dest = NavigationDestination.fromStorageKey(destinationKeyFlow.value)
        if (!dest.showsTaskHierarchy ||
            dest.taskSortMode(userPreferencesRepository.preferences.value.taskSortMode) != TaskSortMode.MANUAL
        ) return
        val acrossFolders = dest == NavigationDestination.All ||
            (dest is NavigationDestination.FolderView && includeSubfoldersFlow.value)
        viewModelScope.launch {
            val change = taskRepository.placeTaskInList(task.id, parentTaskId, beforeTaskId, acrossFolders)
                ?: return@launch
            showTaskPlacementUndo(task, change)
        }
    }

    private suspend fun showTaskPlacementUndo(task: TaskItem, change: TaskPlacementChange) {
        recordUndo(
            UndoBannerState(
                taskId = task.id,
                taskTitle = task.title,
                undoType = UndoType.RESTORE_TASK_PLACEMENT,
                placementChange = change
            )
        )
        widgetRefresher.refreshTasks()
    }

    fun updateTaskTitleAndDescription(task: TaskItem, title: String, description: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            taskRepository.updateTask(task.id) { it.copy(title = title, description = description) }
                ?.let(::syncTaskReminder)
            widgetRefresher.refreshTasks()
        }
    }

    fun updateTaskPriority(task: TaskItem, priority: TaskPriority) {
        viewModelScope.launch {
            taskRepository.updateTask(task.id) { it.copy(priority = priority) }
            widgetRefresher.refreshTasks()
        }
    }

    fun updateTaskDueDate(task: TaskItem, dueDateMillis: Long?, isAllDay: Boolean) {
        viewModelScope.launch {
            taskRepository.updateTask(task.id) { current ->
                val inherited = dueDateMillis?.let { InstallmentReminder.resolve(current.installmentReminderRule, it, isAllDay) }
                val updatedReminder = when {
                    dueDateMillis == null || current.reminderDisabled -> null
                    inherited != null -> inherited
                    current.reminderAt != null && current.dueDate != null -> {
                        TaskReminderTiming.moved(current.dueDate, current.reminderAt, dueDateMillis,
                            current.isAllDay, isAllDay, userPreferencesRepository.preferences.value.notifications.defaultAllDayReminderMinutes)
                    }
                    !isAllDay && current.reminderAt == null -> dueDateMillis
                    else -> current.reminderAt
                }
                val updatedExtras = when {
                    dueDateMillis == null || current.reminderDisabled -> emptyList()
                    current.dueDate != null -> current.extraReminders.map { rem ->
                        TaskReminderTiming.moved(
                            current.dueDate, rem, dueDateMillis, current.isAllDay, isAllDay,
                            userPreferencesRepository.preferences.value.notifications.defaultAllDayReminderMinutes
                        )
                    }.filter { it != updatedReminder }
                    else -> current.extraReminders.filter { it != updatedReminder }
                }
                current.copy(
                    dueDate = dueDateMillis,
                    isAllDay = isAllDay,
                    reminderAt = updatedReminder,
                    extraReminders = updatedExtras,
                    recurrenceAnchor = if (current.recurrenceRule != null) {
                        if (current.dueDate != dueDateMillis) dueDateMillis
                        else current.recurrenceAnchor ?: dueDateMillis
                    } else {
                        null
                    }
                )
            }?.let { reviewRescheduledReminders(listOf(it)) }
            widgetRefresher.refreshTasks()
        }
    }

    fun updateTaskReminder(task: TaskItem, reminderAtMillis: Long?) {
        updateTaskReminders(task, if (reminderAtMillis == null) emptyList() else listOf(reminderAtMillis))
    }

    fun updateTaskReminders(task: TaskItem, triggerMillisList: List<Long>) {
        val sorted = triggerMillisList.distinct().sorted().take(TaskItem.MAX_REMINDERS)
        val primary = sorted.firstOrNull()
        val extras = sorted.drop(1)
        viewModelScope.launch {
            taskRepository.updateTask(task.id) {
                it.copy(
                    reminderAt = primary,
                    extraReminders = extras,
                    reminderDisabled = primary == null,
                    installmentReminderRule = null
                )
            }?.let { reviewRescheduledReminders(listOf(it)) }
        }
    }

    fun updateTaskPendingReminderRule(task: TaskItem, rule: String?) {
        viewModelScope.launch {
            taskRepository.updateTask(task.id) {
                it.copy(installmentReminderRule = rule, reminderDisabled = rule == null)
            }
        }
    }

    fun updateTaskRecurrenceRule(task: TaskItem, rrule: String?) {
        viewModelScope.launch {
            taskRepository.updateTask(task.id) {
                it.copy(recurrenceRule = rrule, recurrenceAnchor = it.dueDate.takeIf { rrule != null })
            }
        }
    }

    fun addSubtask(parentTaskId: String, title: String) {
        val raw = title.trim()
        if (raw.isEmpty()) return
        val parsed = QuickInputParser.parse(raw)
        val resolvedTitle = parsed.title.ifBlank { raw }
        if (resolvedTitle.isBlank()) return
        viewModelScope.launch {
            val parent = taskRepository.getTaskById(parentTaskId) ?: return@launch
            val inheritedPriority = if (parsed.priority != TaskPriority.NONE) parsed.priority else parent.priority
            val resolvedDueDate = parsed.dueDateMillis
            val resolvedIsAllDay = if (resolvedDueDate != null) parsed.isAllDay else true
            val resolvedReminderAt = if (resolvedDueDate != null && !resolvedIsAllDay) resolvedDueDate else null
            val created = taskRepository.createTask(
                title = resolvedTitle,
                folderId = parent.folderId,
                parentTaskId = parent.id,
                priority = inheritedPriority,
                dueDate = resolvedDueDate,
                isAllDay = resolvedIsAllDay,
                reminderAt = resolvedReminderAt
            )
            parsed.tags.forEach { tagName ->
                val tag = tagRepository.getOrCreateTag(tagName)
                tagRepository.attachTagToTask(created.id, tag.id)
            }
            syncTaskReminder(created)
            widgetRefresher.refreshTasks()
        }
    }

    fun openTaskParentPicker(task: TaskItem) {
        _taskParentPicker.value = TaskParentPickerState(task.id)
    }

    fun closeTaskParentPicker() {
        if (_taskParentPicker.value?.saving != true) _taskParentPicker.value = null
    }

    fun chooseTaskParent(parentTaskId: String) {
        val picker = _taskParentPicker.value?.takeUnless { it.saving } ?: return
        val saving = picker.copy(saving = true, failed = false)
        _taskParentPicker.value = saving
        viewModelScope.launch {
            val moved = try {
                taskRepository.moveTaskUnderParent(picker.taskId, parentTaskId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                false
            }
            if (_taskParentPicker.value == saving) {
                _taskParentPicker.value = if (moved) null else picker.copy(failed = true)
            }
            if (moved) widgetRefresher.refreshTasks()
        }
    }

    fun promoteSubtask(subtaskId: String) {
        viewModelScope.launch {
            val promoted = taskRepository.promoteSubtaskToTopLevel(subtaskId)
            if (promoted != null) {
                selectTask(promoted.id)
                widgetRefresher.refreshTasks()
            }
        }
    }

    fun addTagToTask(taskId: String, tagName: String) {
        val clean = tagName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val tag = tagRepository.getOrCreateTag(clean)
            tagRepository.attachTagToTask(taskId, tag.id)
            geofenceController.syncAllGeofences()
        }
    }

    fun removeTagFromTask(taskId: String, tagId: String) {
        viewModelScope.launch {
            tagRepository.detachTagFromTask(taskId, tagId)
            geofenceController.syncAllGeofences()
        }
    }

    fun skipTaskOccurrence(task: TaskItem) {
        viewModelScope.launch {
            val change = taskRepository.skipTaskOccurrence(task, currentDateFlow.value) ?: return@launch
            change.after.forEach(::syncTaskReminder)
            focusController.syncFocusedTask(change.after.first())
            if (focusedRunwayTaskIdFlow.value == task.id) focusedRunwayTaskIdFlow.value = null
            if (pinnedRunwayTaskIdFlow.value == task.id) pinnedRunwayTaskIdFlow.value = null
            recordUndo(
                UndoBannerState(
                    taskId = task.id,
                    taskTitle = task.title,
                    undoType = UndoType.RESTORE_TASK_OCCURRENCE,
                    occurrenceChange = change
                )
            )
            widgetRefresher.refreshTasks()
        }
    }

    fun reuseChecklist(source: TaskItem, name: String, checklist: String) {
        if (name.isBlank() || checklist.isBlank()) return
        viewModelScope.launch {
            val created = taskRepository.reuseChecklist(source.id, name.trim(), checklist) ?: return@launch
            selectTask(created.id)
            widgetRefresher.refreshTasks()
        }
    }

    fun nextInstallment(task: TaskItem, rule: InstallmentRule) {
        viewModelScope.launch {
            taskRepository.nextInstallment(task, rule, userPreferencesRepository.preferences.value.notifications.defaultAllDayReminderMinutes)?.let {
                geofenceController.syncAllGeofences()
                selectTask(it.id)
                widgetRefresher.refreshTasks()
            }
        }
    }

    fun duplicateTask(task: TaskItem, copySuffix: String = " (Copy)") {
        viewModelScope.launch {
            val copy = taskRepository.duplicateTaskSubtree(task.id, copySuffix) ?: return@launch
            selectTask(copy.id)
            recordUndo(
                UndoBannerState(
                    taskId = copy.id,
                    taskTitle = task.title,
                    undoType = UndoType.RESTORE_DUPLICATED_TASK
                )
            )
            widgetRefresher.refreshTasks()
        }
    }

    fun setSearchIncludeCompleted(include: Boolean) {
        searchIncludeCompletedFlow.value = include
    }

    fun saveTaskAsTemplate(taskId: String, templateName: String) {
        viewModelScope.launch {
            val root = taskRepository.getTaskById(taskId) ?: return@launch
            val descendants = taskRepository.getDescendantSubtasksSnapshot(taskId)
            val template = TaskTemplateBuilder.fromSubtree(root, descendants, templateName)
            taskRepository.saveTaskTemplate(template)
        }
    }

    fun instantiateTemplate(template: TaskTemplate, startDate: LocalDate, folderId: String?) {
        viewModelScope.launch {
            val items = TaskTemplateBuilder.instantiate(template, startDate, folderId)
            if (items.isEmpty()) return@launch
            var rootId: String? = null
            for (spec in items) {
                val created = taskRepository.createTask(
                    id = spec.id,
                    title = spec.title,
                    folderId = spec.folderId,
                    parentTaskId = spec.parentTaskId,
                    description = spec.description,
                    priority = spec.priority,
                    dueDate = spec.dueDateMillis,
                    isAllDay = spec.isAllDay,
                    recurrenceRule = spec.recurrenceRule,
                    firstStep = spec.firstStep,
                    estimatedMinutes = spec.estimatedMinutes,
                    plannedDate = spec.plannedDate
                )
                if (rootId == null) rootId = created.id
                for (tagName in spec.tagNames) {
                    val tag = tagRepository.getOrCreateTag(tagName)
                    tagRepository.attachTagToTask(created.id, tag.id)
                }
            }
            rootId?.let(::selectTask)
            widgetRefresher.refreshTasks()
        }
    }

    fun deleteTaskTemplate(templateId: String) {
        viewModelScope.launch {
            taskRepository.deleteTaskTemplate(templateId)
        }
    }

    fun saveTaskAttachment(taskId: String, jpeg: ByteArray) {
        viewModelScope.launch {
            runCatching { taskRepository.saveAttachment(taskId, jpeg) }
        }
    }

    fun deleteTaskAttachment(taskId: String) {
        viewModelScope.launch {
            taskRepository.deleteAttachment(taskId)
        }
    }

    fun addTaskFile(
        taskId: String,
        fileName: String,
        mimeType: String,
        data: ByteArray,
        onResult: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val saved = runCatching {
                taskRepository.addTaskFile(taskId, fileName, mimeType, data)
            }.getOrNull()
            onResult(saved != null)
        }
    }

    fun setAccountContext(accountId: String?, nickname: String?, sharedTaskIds: Set<String>) {
        currentAccountFlow.value = accountId to nickname
        sharedTaskIdsFlow.value = sharedTaskIds
    }

    fun updateTaskAssignee(task: TaskItem, assigneeId: String?, assigneeName: String?) {
        val cleanName = assigneeName?.trim()?.takeIf { it.isNotEmpty() }
        val cleanId = if (cleanName != null) assigneeId?.trim()?.takeIf { it.isNotEmpty() } else null
        viewModelScope.launch {
            taskRepository.updateTask(task.id) {
                it.copy(assigneeId = cleanId, assigneeName = cleanName)
            }
            if (cleanName != null && (task.id in sharedTaskIdsFlow.value || task.assigneeName != cleanName)) {
                val author = currentAccountFlow.value.second ?: "ZERO"
                taskRepository.addTaskComment(task.id, author, "@$cleanName", TaskCommentKind.ACTIVITY)
            }
            widgetRefresher.refreshTasks()
        }
    }

    fun addTaskComment(taskId: String, body: String) {
        val clean = body.trim()
        if (clean.isEmpty()) return
        val author = currentAccountFlow.value.second ?: "ZERO"
        viewModelScope.launch {
            taskRepository.addTaskComment(taskId, author, clean, TaskCommentKind.COMMENT)
        }
    }

    fun deleteTaskComment(commentId: String) {
        viewModelScope.launch {
            taskRepository.deleteTaskComment(commentId)
        }
    }

    fun markActivityRead() {
        userPreferencesRepository.setLastActivitySeenAt(System.currentTimeMillis())
    }

    private fun isAssignedToAccount(task: TaskItem, accountId: String?, nickname: String?): Boolean {
        if (!accountId.isNullOrBlank() && task.assigneeId == accountId) return true
        if (!nickname.isNullOrBlank() && task.assigneeName.equals(nickname, ignoreCase = true)) return true
        return false
    }

    fun deleteTaskFile(fileId: String) {
        viewModelScope.launch {
            taskRepository.deleteTaskFile(fileId)
        }
    }

    fun deleteTask(task: TaskItem) {
        viewModelScope.launch {
            val deletedIds = taskRepository.softDeleteTask(task.id)
            if (deletedIds.isEmpty()) return@launch
            deletedIds.forEach(reminderScheduler::cancelTaskReminder)
            if (deletedIds.any { it == selectedTaskIdFlow.value }) {
                selectTask(null)
            }
            if (deletedIds.any { it == pinnedRunwayTaskIdFlow.value }) {
                pinnedRunwayTaskIdFlow.value = null
            }
            if (deletedIds.any { it == focusedRunwayTaskIdFlow.value }) {
                focusedRunwayTaskIdFlow.value = null
            }
            recordUndo(
                UndoBannerState(
                    taskId = task.id,
                    taskTitle = task.title,
                    undoType = UndoType.RESTORE_DELETED_TASK
                )
            )
            widgetRefresher.refreshTasks()
        }
    }

    fun restoreDeletedTask(taskId: String) {
        viewModelScope.launch {
            restoreTaskAndReminders(taskId)
            widgetRefresher.refreshTasks()
        }
    }

    suspend fun trashTreeIds(taskId: String) = taskRepository.trashTreeIds(taskId)

    suspend fun permanentlyDeleteTask(taskId: String, expectedIds: Set<String>): Boolean {
        if (!taskRepository.deleteConfirmedTree(taskId, expectedIds)) return false
        expectedIds.forEach(reminderScheduler::cancelTaskReminder)
        return true
    }

    fun emptyTrash() {
        viewModelScope.launch {
            taskRepository.emptyTrash()
        }
    }

    private fun recordUndo(banner: UndoBannerState) {
        synchronized(undoHistory) {
            undoHistory.addLast(banner)
            while (undoHistory.size > MAX_UNDO_HISTORY) {
                undoHistory.removeFirst()
            }
        }
        undoBannerFlow.value = banner
    }

    private fun clearUndoHistory() {
        synchronized(undoHistory) {
            undoHistory.clear()
        }
        undoBannerFlow.value = null
    }

    fun undoLastAction(): Boolean {
        val latest = synchronized(undoHistory) { undoHistory.lastOrNull() } ?: return false
        performUndo(latest)
        return true
    }

    override fun performUndo(banner: UndoBannerState) {
        val removed = synchronized(undoHistory) {
            undoHistory.removeIf { it.id == banner.id }
        }
        if (!removed) return
        if (undoBannerFlow.value?.id == banner.id) {
            undoBannerFlow.value = null
        }
        viewModelScope.launch {
            when (banner.undoType) {
                UndoType.REVERT_COMPLETE -> {
                    taskRepository.setTaskCompleted(banner.taskId, false)
                    // Cleanly roll back any auto-spawned recurring task copy
                    banner.spawnedTaskId?.let { spawnedId ->
                        reminderScheduler.cancelTaskReminder(spawnedId)
                        taskRepository.getDescendantSubtasksSnapshot(spawnedId).forEach {
                            reminderScheduler.cancelTaskReminder(it.id)
                        }
                        taskRepository.permanentlyDeleteTask(spawnedId)
                    }
                    taskRepository.getTaskById(banner.taskId)?.let { syncTaskReminder(it) }
                }
                UndoType.REVERT_UNCOMPLETE -> {
                    taskRepository.setTaskCompleted(banner.taskId, true)
                    reminderScheduler.cancelTaskReminder(banner.taskId)
                }
                UndoType.RESTORE_DELETED_TASK -> {
                    restoreTaskAndReminders(banner.taskId)
                }
                UndoType.RESTORE_TASK_PLACEMENT -> {
                    val restored = banner.placementChange?.let { taskRepository.undoTaskPlacement(it) } ?: false
                    if (restored && banner.fromTriage) {
                        triageSessionFlow.update { session ->
                            session?.copy(setAsideTaskIds = session.setAsideTaskIds - banner.taskId)
                        }
                    }
                }
                UndoType.RESTORE_TASK_OCCURRENCE -> {
                    val change = banner.occurrenceChange ?: return@launch
                    if (taskRepository.undoSkipTaskOccurrence(change)) {
                        change.before.forEach(::syncTaskReminder)
                        focusController.syncFocusedTask(change.before.first())
                    }
                }
                UndoType.RESTORE_DUPLICATED_TASK -> {
                    taskRepository.permanentlyDeleteTask(banner.taskId)
                    if (selectedTaskIdFlow.value == banner.taskId) {
                        selectTask(null)
                    }
                }
                UndoType.RESTORE_DELETED_EVENT -> {
                    banner.deletedEvent?.let { restored ->
                        calendarEventRepository.restoreEvent(restored)
                        reminderScheduler.syncEventReminder(restored)
                    }
                }
                UndoType.RESTORE_FOLDER_PLACEMENT -> {
                    banner.folderPlacementChange?.let { folderRepository.undoFolderPlacement(it) }
                }
                UndoType.RESTORE_TAG_PLACEMENT -> {
                    val restored = banner.tagPlacementChange?.let { tagRepository.undoTagPlacement(it) } ?: false
                    if (restored) geofenceController.syncAllGeofences()
                }
                UndoType.RESTORE_BATCH_MOVED -> {
                    val moved = banner.batchChange as? BatchUndoChange.MovedTasks
                    if (moved != null) {
                        taskRepository.undoBatchTaskPlacements(moved.changes)
                    }
                }
                UndoType.RESTORE_BATCH_RESCHEDULED -> {
                    val rescheduled = banner.batchChange as? BatchUndoChange.RescheduledTasks
                    if (rescheduled != null) {
                        val restoredIds = taskRepository.undoBatchReschedule(rescheduled)
                        if (restoredIds.isNotEmpty()) {
                            reviewRescheduledReminders(restoredIds.mapNotNull { taskRepository.getTaskById(it) })
                        }
                    }
                }
                UndoType.RESTORE_BATCH_TAGGED -> {
                    val tagged = banner.batchChange as? BatchUndoChange.TaggedTasks
                    if (tagged != null) {
                        tagRepository.detachTagFromTasks(tagged.addedTaskIds, tagged.tagId)
                        geofenceController.syncAllGeofences()
                    }
                }
            }
            widgetRefresher.refreshTasks()
        }
    }

    override fun dismissUndoBanner(bannerId: Long) {
        if (undoBannerFlow.value?.id == bannerId) {
            undoBannerFlow.value = null
        }
    }

    // Focus System intents
    override fun openFocusForTask(task: TaskItem?, initialMode: FocusMode) {
        val target = task
            ?: uiState.value.selectedTask
            ?: uiState.value.tasks.firstOrNull { !it.isCompleted }
        focusController.openFocus(task = target, initialMode = initialMode, autoStart = true)
    }

    override fun selectFocusMode(mode: FocusMode) = focusController.selectMode(mode)
    override fun startOrResumeFocus() = focusController.startOrResume()
    override fun pauseFocus() = focusController.pause()
    override fun resetFocus() = focusController.reset()
    override fun continueFocusToPomodoro() = focusController.continueToPomodoro()
    override fun stopStopwatchFocus() = focusController.stopAndRecordStopwatchIfElapsed()
    override fun exitFocus() = focusController.exitFocus()

    override fun completeFocusedTask(task: TaskItem) {
        toggleTaskCompletion(task)
        focusController.exitFocus()
    }

    private fun syncTaskReminder(task: TaskItem) = reminderScheduler.syncTaskReminder(task)

    private suspend fun restoreTaskAndReminders(taskId: String) {
        taskRepository.restoreTask(taskId)
        taskRepository.getTaskById(taskId)?.let(::syncTaskReminder)
        taskRepository.getDescendantSubtasksSnapshot(taskId).forEach(::syncTaskReminder)
    }

    private suspend fun rescheduleAllUpcomingReminders() {
        val upcoming = taskRepository.getUpcomingReminderTasks(System.currentTimeMillis())
        for (task in upcoming) {
            syncTaskReminder(task)
        }
    }

    private suspend fun createStructuredTaskFromText(
        raw: String, currentDest: NavigationDestination, plan: LocalDate?
    ) {
        val parsed = QuickInputParser.parse(raw)

        val resolvedFolderId = if (parsed.folderPath != null) {
            resolveOrCreateFolderPath(parsed.folderPath)
        } else if (currentDest is NavigationDestination.FolderView) {
            currentDest.folderId
        } else {
            null
        }

        val resolvedDueDate = parsed.dueDateMillis
        val resolvedAllDay = if (parsed.dueDateMillis != null) parsed.isAllDay else true
        // Auto-schedule reminder when user explicitly enters a specific clock time
        val resolvedReminder = if (resolvedDueDate != null && !resolvedAllDay) resolvedDueDate else null
        val resolvedTitle = parsed.title.ifBlank { raw }

        if (parsed.isEvent) {
            val start = resolvedDueDate ?: ZeroDateFormatter.startOfDayMillis(plan ?: currentDateFlow.value)
            val end = if (resolvedAllDay) start + 86_400_000L else start + 3_600_000L
            val saved = calendarEventRepository.saveEvent(
                CalendarEvent(
                    id = java.util.UUID.randomUUID().toString(),
                    title = resolvedTitle,
                    startMillis = start,
                    endMillis = end,
                    isAllDay = resolvedAllDay,
                    recurrenceRule = parsed.recurrenceRule,
                    reminderMinutesBefore = if (resolvedAllDay) null else 15
                )
            )
            reminderScheduler.syncEventReminder(saved)
            return
        }

        val created = taskRepository.createTask(
            title = resolvedTitle,
            folderId = resolvedFolderId,
            priority = parsed.priority,
            dueDate = resolvedDueDate,
            isAllDay = resolvedAllDay,
            reminderAt = resolvedReminder,
            recurrenceRule = parsed.recurrenceRule,
            plannedDate = plan
        )
        syncTaskReminder(created)

        for (tagName in parsed.tags) {
            val tag = tagRepository.getOrCreateTag(tagName)
            tagRepository.attachTagToTask(created.id, tag.id)
        }
        // If user is currently inside a TagView, auto-attach that tag as well
        if (currentDest is NavigationDestination.TagView) {
            tagRepository.attachTagToTask(created.id, currentDest.tagId)
        }
    }

    private suspend fun resolveOrCreateFolderPath(segments: List<String>): String? {
        var parentId: String? = null
        var allFolders = uiState.value.folderTree.flattenToFolderList()
        for (segment in segments) {
            val existing = allFolders.firstOrNull {
                it.parentId == parentId && it.name.equals(segment, ignoreCase = true)
            }
            parentId = if (existing != null) {
                existing.id
            } else {
                val created = folderRepository.createFolder(name = segment, parentId = parentId)
                allFolders = allFolders + created
                created.id
            }
        }
        return parentId
    }

    private fun buildBreadcrumbs(folderId: String, folderById: Map<String, Folder>): List<Folder> {
        val chain = mutableListOf<Folder>()
        val visited = HashSet<String>()
        var current = folderById[folderId]
        while (current != null && visited.add(current.id)) {
            chain.add(current)
            current = current.parentId?.let { folderById[it] }
        }
        return chain.reversed()
    }

    private fun buildFolderSuggestions(
        roots: List<FolderNode>,
        activeQuery: String?
    ): List<FolderPathSuggestion> {
        if (activeQuery == null) return emptyList()
        val allPaths = mutableListOf<FolderPathSuggestion>()
        fun walk(nodes: List<FolderNode>, prefix: String) {
            for (node in nodes) {
                val full = if (prefix.isEmpty()) node.folder.name else "$prefix/${node.folder.name}"
                allPaths.add(FolderPathSuggestion(folderId = node.folder.id, fullPath = full))
                if (node.children.isNotEmpty()) {
                    walk(node.children, full)
                }
            }
        }
        walk(roots, "")
        val normalized = activeQuery.trim().lowercase()
        return if (normalized.isEmpty()) {
            allPaths.take(6)
        } else {
            allPaths.filter { it.fullPath.lowercase().contains(normalized) }.take(6)
        }
    }

    private fun List<FolderNode>.flattenToFolderList(): List<Folder> {
        val out = mutableListOf<Folder>()
        fun walk(nodes: List<FolderNode>) {
            for (node in nodes) {
                out.add(node.folder)
                walk(node.children)
            }
        }
        walk(this)
        return out
    }

    // =========================================================================
    // Built-in BYOK AI Engine Workflows (Capture / Image OCR & Breakdown)
    // =========================================================================

    fun updateAiConfig(config: AiConfig) {
        userPreferencesRepository.setAiConfig(config)
        if (_aiTestStatus.value != null) {
            _aiTestStatus.value = null
        }
    }

    fun testAiConnection(cfg: AiConfig = userPreferencesRepository.preferences.value.aiConfig) {
        _aiTestStatus.value = AiTestStatus.Working
        viewModelScope.launch {
            val result = aiEngine.testConnection(cfg)
            _aiTestStatus.value = result.fold(
                onSuccess = { model -> AiTestStatus.Success(model) },
                onFailure = { err -> AiTestStatus.Error(err.message ?: "Request failed") }
            )
        }
    }

    override fun openAiCapture(initialText: String, autoLaunchCamera: Boolean, autoAnalyze: Boolean) {
        val autoVoice = initialText.isBlank() && !autoLaunchCamera && autoAnalyze
        _aiCaptureState.value = AiCaptureDialogState(
            sessionId = ++nextAiSessionId,
            isOpen = true,
            initialText = initialText,
            autoLaunchCamera = autoLaunchCamera,
            autoStartVoice = autoVoice,
            autoAnalyzeOnOpen = autoAnalyze && !autoVoice
        )
    }

    private val _sharedCaptureReceipt = MutableStateFlow<String?>(null)
    val sharedCaptureReceipt = _sharedCaptureReceipt.asStateFlow()

    private val _sharedCaptureFailed = MutableStateFlow(false)
    val sharedCaptureFailed = _sharedCaptureFailed.asStateFlow()
    private val activeOfflineCaptures = HashSet<Long>()

    fun dismissOfflineCaptureError() {
        _sharedCaptureFailed.value = false
    }

    fun consumeShareReceipt(taskId: String, open: Boolean) {
        if (!_sharedCaptureReceipt.compareAndSet(taskId, null) || !open) return
        setWorkspaceMode(WorkspaceMode.VAULT)
        setSearchOpen(false)
        selectDestination(NavigationDestination.Inbox)
        selectTask(taskId)
    }

    fun saveShareToInbox(
        captureId: Long,
        originalText: String,
        imageTitle: String,
        loadImage: (suspend () -> ByteArray?)?
    ) {
        if (savedStateHandle.get<Long>("last_offline_share") == captureId ||
            !activeOfflineCaptures.add(captureId)
        ) return
        viewModelScope.launch {
            try {
                val jpeg = loadImage?.invoke()
                if (loadImage != null && jpeg == null) error("Cannot read shared image")
                val title = originalText.lineSequence().firstOrNull { it.isNotBlank() }
                    ?.trim()?.take(150) ?: imageTitle
                val saved = taskRepository.createSharedTask(title, originalText, jpeg)
                savedStateHandle["last_offline_share"] = captureId
                _sharedCaptureReceipt.value = saved.id
                widgetRefresher.refreshTasks()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _sharedCaptureFailed.value = true
            } finally {
                activeOfflineCaptures.remove(captureId)
            }
        }
    }

    fun openAiCaptureFromShare(sharedText: String, sharedImageUri: String?) {
        _aiCaptureState.value = AiCaptureDialogState(
            sessionId = ++nextAiSessionId,
            isOpen = true,
            initialText = sharedText,
            initialImageUri = sharedImageUri,
            autoLaunchCamera = false,
            autoAnalyzeOnOpen = true
        )
    }

    fun closeAiCapture() {
        _aiCaptureState.value = AiCaptureDialogState()
    }

    fun analyzeAiCapture(
        sessionId: Long,
        text: String,
        image: AiImagePayload?,
        audio: AiAudioPayload? = null,
        languageTag: String
    ) {
        val session = _aiCaptureState.value
        if (!session.isOpen || session.sessionId != sessionId) return
        val requestId = ++captureAnalysisRequestId
        val cfg = userPreferencesRepository.preferences.value.aiConfig
        _aiCaptureState.value = session.copy(
            isAnalyzing = true,
            autoLaunchCamera = false,
            autoStartVoice = false,
            errorMessage = null
        )
        viewModelScope.launch {
            val ctx = buildAiWorkspaceContext(languageTag)
            val result = aiEngine.captureTasks(
                config = cfg,
                rawText = text,
                image = image,
                audio = audio,
                context = ctx
            )
            val current = _aiCaptureState.value
            if (current.sessionId != sessionId || captureAnalysisRequestId != requestId) return@launch
            _aiCaptureState.value = result.fold(
                onSuccess = { drafts ->
                    current.copy(
                        isAnalyzing = false,
                        results = drafts,
                        errorMessage = null
                    )
                },
                onFailure = { err ->
                    current.copy(
                        isAnalyzing = false,
                        errorMessage = err.message ?: "AI analysis failed"
                    )
                }
            )
        }
    }

    fun applyAiCapturedTasks(sessionId: Long, drafts: List<AiCapturedTaskDraft>) {
        val session = _aiCaptureState.value
        if (!session.isOpen || session.sessionId != sessionId || drafts.isEmpty()) return
        val sourceInitialText = session.initialText
        val fallbackDest = currentCaptureDestination()
        val plan = capturePlanFor(fallbackDest)
        viewModelScope.launch {
            val zoneId = ZoneId.systemDefault()
            val fallbackFolderId = (fallbackDest as? NavigationDestination.FolderView)?.folderId

            for (draft in drafts) {
                val cleanTitle = draft.title.trim()
                if (cleanTitle.isEmpty()) continue
                val folderSegments = draft.folderPath
                    ?.split('/')
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    .orEmpty()
                val resolvedFolderId = if (folderSegments.isNotEmpty()) {
                    resolveOrCreateFolderPath(folderSegments)
                } else {
                    null
                }

                val parsedDue = ZeroAiJsonParser.parseIsoDueDate(draft.dueDateIso, zoneId)
                val resolvedDueMillis = parsedDue?.first
                val resolvedAllDay = parsedDue?.second ?: true
                val resolvedReminder = if (resolvedDueMillis != null && !resolvedAllDay) resolvedDueMillis else null
                val checklistBlock = draft.checklistItems
                    .map {
                        it.trim()
                            .removePrefix("- [ ]")
                            .removePrefix("- ")
                            .removePrefix("• ")
                            .removePrefix("☐ ")
                            .trim()
                    }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n") { "- [ ] $it" }
                val mergedDescription = when {
                    checklistBlock.isEmpty() -> draft.description
                    draft.description.isBlank() -> checklistBlock
                    else -> "${draft.description.trimEnd()}\n$checklistBlock"
                }
                val effectiveFirstStep = if (draft.subtasks.isNotEmpty()) null else draft.firstStep

                val createdParent = taskRepository.createTask(
                    title = cleanTitle,
                    folderId = resolvedFolderId,
                    description = mergedDescription,
                    priority = draft.priority,
                    dueDate = resolvedDueMillis,
                    isAllDay = resolvedAllDay,
                    reminderAt = resolvedReminder,
                    firstStep = effectiveFirstStep,
                    estimatedMinutes = draft.estimatedMinutes,
                    plannedDate = plan
                )
                syncTaskReminder(createdParent)

                for (tagName in draft.tags) {
                    val cleanTag = tagName.trim().removePrefix("#").trim()
                    if (cleanTag.isNotEmpty()) {
                        val tag = tagRepository.getOrCreateTag(cleanTag)
                        tagRepository.attachTagToTask(createdParent.id, tag.id)
                    }
                }
                if (fallbackDest is NavigationDestination.TagView) {
                    tagRepository.attachTagToTask(createdParent.id, fallbackDest.tagId)
                }

                for (sub in draft.subtasks) {
                    val subTitle = sub.title.trim()
                    if (subTitle.isEmpty()) continue
                    val subDue = ZeroAiJsonParser.parseIsoDueDate(sub.dueDateIso, zoneId)
                    val subPriority = if (sub.priority != TaskPriority.NONE) sub.priority else draft.priority
                    val createdSub = taskRepository.createTask(
                        title = subTitle,
                        folderId = resolvedFolderId,
                        parentTaskId = createdParent.id,
                        priority = subPriority,
                        dueDate = subDue?.first,
                        isAllDay = subDue?.second ?: true,
                        reminderAt = if (subDue != null && !subDue.second) subDue.first else null,
                        estimatedMinutes = sub.estimatedMinutes
                    )
                    syncTaskReminder(createdSub)
                    for (tagName in sub.tags) {
                        val cleanTag = tagName.trim().removePrefix("#").trim()
                        if (cleanTag.isNotEmpty()) {
                            val tag = tagRepository.getOrCreateTag(cleanTag)
                            tagRepository.attachTagToTask(createdSub.id, tag.id)
                        }
                    }
                }
            }

            if (_aiCaptureState.value.sessionId == sessionId) {
                if (sourceInitialText.isNotBlank() && quickInputTextFlow.value == sourceInitialText) {
                    savedStateHandle[KEY_QUICK_INPUT] = ""
                    savedStateHandle[KEY_QUICK_INPUT_PLAN] = null
                }
                closeAiCapture()
            }
            widgetRefresher.refreshTasks()
        }
    }

    override fun openAiBreakdown(task: TaskItem, languageTag: String) {
        val sessionId = ++nextAiSessionId
        val config = userPreferencesRepository.preferences.value.aiConfig
        _aiBreakdownState.value = AiBreakdownDialogState(
            sessionId = sessionId,
            task = task,
            isAnalyzing = config.isConfigured
        )
        if (config.isConfigured) launchAiBreakdownAnalysis(sessionId, task, languageTag, config)
    }

    fun retryAiBreakdown(sessionId: Long, languageTag: String) {
        val session = _aiBreakdownState.value
        if (session.sessionId != sessionId) return
        val target = session.task ?: return
        openAiBreakdown(target, languageTag)
    }

    fun closeAiBreakdown() {
        _aiBreakdownState.value = AiBreakdownDialogState()
    }

    private fun launchAiBreakdownAnalysis(
        sessionId: Long,
        task: TaskItem,
        languageTag: String,
        config: AiConfig
    ) {
        viewModelScope.launch {
            val state = uiState.value
            val folderPath = task.folderId?.let { state.folderFullPathById[it] ?: state.folderNameById[it] }
            val existingTags = task.tags.map { state.tagPathById[it.id] ?: it.name }
            val ctx = buildAiWorkspaceContext(languageTag)
            val result = aiEngine.breakdownTask(
                config = config,
                taskTitle = task.title,
                taskDescription = task.description,
                existingFolderPath = folderPath,
                existingTags = existingTags,
                context = ctx
            )
            val current = _aiBreakdownState.value
            if (current.sessionId != sessionId) return@launch
            _aiBreakdownState.value = result.fold(
                onSuccess = { draft ->
                    current.copy(
                        isAnalyzing = false,
                        draft = draft,
                        errorMessage = null
                    )
                },
                onFailure = { err ->
                    current.copy(
                        isAnalyzing = false,
                        errorMessage = err.message ?: "AI breakdown failed"
                    )
                }
            )
        }
    }

    fun applyAiBreakdown(
        sessionId: Long,
        task: TaskItem,
        firstStep: String?,
        estimatedMinutes: Int?,
        subtasks: List<AiSubtaskDraft>,
        checklistItems: List<String>
    ) {
        val session = _aiBreakdownState.value
        if (session.sessionId != sessionId || session.task?.id != task.id || session.draft == null) return
        viewModelScope.launch {
            val latestParent = taskRepository.getTaskById(task.id) ?: task
            val cleanFirstStep = firstStep?.trim()?.take(36)?.ifBlank { null }
            val checklistBlock = checklistItems
                .map { it.trim().removePrefix("- [ ]").trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n") { "- [ ] $it" }
            val mergedDesc = when {
                checklistBlock.isEmpty() -> latestParent.description
                latestParent.description.isBlank() -> checklistBlock
                else -> "${latestParent.description.trimEnd()}\n$checklistBlock"
            }

            if (cleanFirstStep != null || estimatedMinutes != null || checklistBlock.isNotEmpty()) {
                taskRepository.updateTask(latestParent.id) { cur ->
                    cur.copy(
                        firstStep = cleanFirstStep ?: cur.firstStep,
                        firstStepCompleted = if (cleanFirstStep != null && cleanFirstStep != cur.firstStep) false else cur.firstStepCompleted,
                        estimatedMinutes = estimatedMinutes ?: cur.estimatedMinutes,
                        description = mergedDesc
                    )
                }
            }

            val zoneId = ZoneId.systemDefault()
            for (sub in subtasks) {
                val subTitle = sub.title.trim()
                if (subTitle.isEmpty()) continue
                val subDue = ZeroAiJsonParser.parseIsoDueDate(sub.dueDateIso, zoneId)
                val subPriority = if (sub.priority != TaskPriority.NONE) sub.priority else latestParent.priority
                val createdSub = taskRepository.createTask(
                    title = subTitle,
                    folderId = latestParent.folderId,
                    parentTaskId = latestParent.id,
                    priority = subPriority,
                    dueDate = subDue?.first,
                    isAllDay = subDue?.second ?: true,
                    reminderAt = if (subDue != null && !subDue.second) subDue.first else null,
                    estimatedMinutes = sub.estimatedMinutes
                )
                syncTaskReminder(createdSub)
                for (tagName in sub.tags) {
                    val cleanTag = tagName.trim().removePrefix("#").trim()
                    if (cleanTag.isNotEmpty()) {
                        val tag = tagRepository.getOrCreateTag(cleanTag)
                        tagRepository.attachTagToTask(createdSub.id, tag.id)
                    }
                }
            }

            if (_aiBreakdownState.value.sessionId == sessionId) closeAiBreakdown()
            widgetRefresher.refreshTasks()
        }
    }

    private fun buildAiWorkspaceContext(languageTag: String): AiWorkspaceContext {
        val today = currentDateFlow.value
        val state = uiState.value
        return AiWorkspaceContext(
            currentDateIso = today.toString(),
            currentWeekday = today.dayOfWeek.name,
            languageTag = languageTag,
            folderPaths = state.folderFullPathById.values.sorted(),
            tagPaths = state.tagPathById.values.sorted(),
            customInstructions = userPreferencesRepository.preferences.value.aiConfig.customInstructions.trim()
        )
    }

    companion object {
        internal const val MAX_UNDO_HISTORY = 10
        private const val KEY_DESTINATION = "zero_selected_destination"
        private const val KEY_SELECTED_TASK_ID = "zero_selected_task_id"
        private const val KEY_INCLUDE_SUBFOLDERS = "zero_include_subfolders"
        private const val KEY_QUICK_INPUT = "zero_quick_input"
        private const val KEY_QUICK_INPUT_PLAN = "zero_quick_input_plan"
        private const val KEY_SEARCH_QUERY = "zero_search_query"
        private const val KEY_SEARCH_OPEN = "zero_search_open"
        private const val KEY_CONTINUOUS_ENTRY = "zero_continuous_entry"
        private const val KEY_MEDIUM_TREE_EXPANDED = "zero_medium_tree_expanded"
        private const val KEY_CALENDAR_DATE = "zero_calendar_date"
        private const val KEY_CALENDAR_VIEW_MODE = "zero_calendar_view_mode"
        private const val KEY_SETTINGS_OPEN = "zero_settings_open"
    }
}
