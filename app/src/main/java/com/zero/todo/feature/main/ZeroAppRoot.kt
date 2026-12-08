package com.zero.todo.feature.main

import androidx.compose.runtime.saveable.rememberSaveable
import android.app.Activity
import com.zero.todo.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.zero.todo.feature.settings.AccountViewModel
import com.zero.todo.feature.settings.ForegroundAccountSync
import com.zero.todo.feature.calendar.LocalCalendarWeekStart
import com.zero.todo.feature.folder.NavigationDestination
import com.zero.todo.feature.tasklist.LocalReadOnlyTaskIds
import com.zero.todo.feature.tasklist.LocalSharedTaskIds
import com.zero.todo.feature.tasklist.VaultFilter
import com.zero.todo.core.common.SyncedPreferencesCodec
import com.zero.todo.core.designsystem.HapticIntensity
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.domain.model.AppLanguage
import com.zero.todo.domain.model.ExecuteTheme
import com.zero.todo.domain.model.WorkspaceMode
import java.util.Locale

object ZeroRoutes {
    const val MAIN = "main"
}

data class WidgetLaunchArgs(
    val id: Long = 0L,
    val destinationKey: String? = null,
    val taskId: String? = null,
    val launchQuickInput: Boolean = false,
    val launchWorkspaceMode: WorkspaceMode? = null,
    val launchTriage: Boolean = false
)

@Composable
fun ZeroAppRoot(
    widgetLaunchArgs: WidgetLaunchArgs? = null,
    sharedCapturePayload: com.zero.todo.core.common.SharedCapturePayload? = null,
    onWidgetHandled: () -> Unit = {},
    onCaptureHandled: () -> Unit = {},
    viewModel: MainViewModel = hiltViewModel()
) {
    var sharedTaskIds = emptySet<String>()
    var readOnlyTaskIds = emptySet<String>()
    var backupScope: String? = "guest"
    var installmentAccount = ""
    if (com.zero.todo.BuildConfig.SUPABASE_URL.isNotEmpty()) {
        val accountVm: AccountViewModel = hiltViewModel()
        val identity by accountVm.account.identity.collectAsStateWithLifecycle()
        val shared by accountVm.account.sharedTaskIds.collectAsStateWithLifecycle()
        val readOnly by accountVm.account.readOnlyTaskIds.collectAsStateWithLifecycle()
        ForegroundAccountSync(viewModel::refreshAccountWorkspace, accountVm)
        LaunchedEffect(identity.accountId, identity.nickname, shared) {
            viewModel.setAccountContext(identity.accountId, identity.nickname, shared)
        }
        sharedTaskIds = shared
        readOnlyTaskIds = readOnly
        backupScope = if (identity.offline) "guest" else identity.accountId
        installmentAccount = identity.email.orEmpty()
    }
    val modelState by viewModel.uiState.collectAsStateWithLifecycle()
    val uiState = if (modelState.webDavConfig.ownerScope == backupScope) modelState else
        modelState.copy(webDavConfig = com.zero.todo.data.backup.WebDavConfig(), webDavStatus = null)
    val executeUiState by viewModel.executeUiState.collectAsStateWithLifecycle()
    val taskParentPicker by viewModel.taskParentPicker.collectAsStateWithLifecycle()
    val aiTestStatus by viewModel.aiTestStatus.collectAsStateWithLifecycle()
    val aiCaptureState by viewModel.aiCaptureState.collectAsStateWithLifecycle()
    val expiredReminders by viewModel.expiredReminders.collectAsStateWithLifecycle()
    val sharedCaptureFailed by viewModel.sharedCaptureFailed.collectAsStateWithLifecycle()
    val sharedCaptureReceipt by viewModel.sharedCaptureReceipt.collectAsStateWithLifecycle()
    val captureSnackbar = remember { SnackbarHostState() }
    val aiBreakdownState by viewModel.aiBreakdownState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val isAtlasMapDark = uiState.atlasMapDark ?: uiState.isDarkTheme

    // Sync system status & navigation bar icon contrast cleanly with Dark / Light theme
    // NOW Execution Runway enters darkroom contrast, except ATLAS follows the active Light/Dark map style.
    SideEffect {
        val window = baseContext.findActivity()?.window
        if (window != null && !view.isInEditMode) {
            val isNowAtlas = uiState.workspaceMode == WorkspaceMode.NOW && uiState.executeTheme == ExecuteTheme.ATLAS
            val effectiveDarkSurface = when {
                uiState.isTriageOpen || uiState.isSettingsOpen -> uiState.isDarkTheme
                isNowAtlas -> isAtlasMapDark
                uiState.workspaceMode == WorkspaceMode.NOW -> true
                else -> uiState.isDarkTheme
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !effectiveDarkSurface
            controller.isAppearanceLightNavigationBars = !effectiveDarkSurface
        }
    }

    // Sync midnight date & wall-clock focus timer whenever app returns to foreground
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCurrentDate()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var promptedNotifPermission by remember { mutableStateOf(false) }
    val startupNotifLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(
        uiState.allActiveTasks,
        uiState.notificationPreferences.morningBriefingEnabled,
        uiState.notificationPreferences.eveningReviewEnabled
    ) {
        if (promptedNotifPermission || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        val now = System.currentTimeMillis()
        val hasScheduledWork = uiState.notificationPreferences.morningBriefingEnabled ||
            uiState.notificationPreferences.eveningReviewEnabled ||
            uiState.allActiveTasks.any { !it.isCompleted && (it.reminderAt ?: 0L) > now }
        if (hasScheduledWork && !com.zero.todo.core.notification.ZeroNotificationHelper.canPostNotifications(baseContext)) {
            promptedNotifPermission = true
            startupNotifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(widgetLaunchArgs?.id) {
        if (widgetLaunchArgs != null && widgetLaunchArgs.id > 0L) {
            viewModel.handleWidgetLaunch(
                destinationKey = widgetLaunchArgs.destinationKey,
                taskId = widgetLaunchArgs.taskId,
                launchQuickInput = widgetLaunchArgs.launchQuickInput,
                launchWorkspaceMode = widgetLaunchArgs.launchWorkspaceMode,
                launchTriage = widgetLaunchArgs.launchTriage
            )
            onWidgetHandled()
        }
    }

    val localizedConfig = remember(baseConfig, uiState.appLanguage) {
        Configuration(baseConfig).apply {
            val tag = uiState.appLanguage.languageTag
            if (tag != null) {
                val locale = Locale.forLanguageTag(tag)
                setLocale(locale)
                setLocales(LocaleList(locale))
            } else {
                val systemLocales = Resources.getSystem().configuration.locales
                if (!systemLocales.isEmpty) {
                    setLocale(systemLocales[0])
                    setLocales(systemLocales)
                }
            }
        }
    }

    SideEffect {
        val locales = localizedConfig.locales
        if (!locales.isEmpty) {
            Locale.setDefault(locales[0])
        }
    }

    val windowWidthSizeClass = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass

    val localizedContext = remember(baseContext, localizedConfig) {
        val localizedResources = baseContext.createConfigurationContext(localizedConfig).resources
        LocalizedContextWrapper(baseContext, localizedResources)
    }

    val activeLanguageTag = if (!localizedConfig.locales.isEmpty) {
        localizedConfig.locales[0].toLanguageTag()
    } else {
        "en"
    }

    val activeFilter = rememberSaveable(uiState.selectedDestination.toStorageKey()) { mutableStateOf<String?>(null) }
    var pendingSavedFilter by remember { mutableStateOf<String?>(null) }
    val latestDestination by rememberUpdatedState(uiState.selectedDestination)
    LaunchedEffect(uiState.syncedInstallmentsJson, installmentAccount) {
        val json = uiState.syncedInstallmentsJson ?: return@LaunchedEffect
        val rulePrefs = baseContext.getSharedPreferences("installment_rules", Context.MODE_PRIVATE)
        SyncedPreferencesCodec.applyInstallmentsForAccount(rulePrefs, installmentAccount, json)
    }
    LaunchedEffect(uiState.selectedDestination, pendingSavedFilter) {
        val pending = pendingSavedFilter ?: return@LaunchedEffect
        activeFilter.value = pending
        pendingSavedFilter = null
    }
    val callbacks = remember(viewModel, baseContext, localizedContext, activeLanguageTag, activeFilter, installmentAccount) {
        ZeroShellCallbacks(
            onChangeVaultFilter = { activeFilter.value = it },
            onSaveNamedVaultFilter = viewModel::saveNamedVaultFilter,
            onDeleteNamedVaultFilter = viewModel::deleteNamedVaultFilter,
            onApplySavedFilterView = { view ->
                val decoded = VaultFilter.decode(view.filterJson)
                val dest = latestDestination
                val needsSwitch = decoded?.currentListOnly == false ||
                    dest is NavigationDestination.Calendar ||
                    dest is NavigationDestination.Matrix ||
                    dest is NavigationDestination.Trash
                if (needsSwitch && dest != NavigationDestination.All) {
                    pendingSavedFilter = view.filterJson
                    viewModel.selectDestination(NavigationDestination.All)
                } else {
                    activeFilter.value = view.filterJson
                }
            },
            onSetWorkspaceMode = viewModel::setWorkspaceMode,
            onSetExecuteTheme = viewModel::setExecuteTheme,
            onSetAtlasMapSettings = viewModel::setAtlasMapSettings,
            onSelectFocusedRunwayTask = viewModel::selectFocusedRunwayTask,
            onFocusPreviousRunwayTask = viewModel::focusPreviousRunwayTask,
            onFocusNextRunwayTask = viewModel::focusNextRunwayTask,
            onSetDailyCapacityMinutes = viewModel::setDailyCapacityMinutes,
            onOpenTriage = viewModel::openTriage,
            onCloseTriage = viewModel::closeTriage,
            onSkipRunwayTask = viewModel::skipTaskInRunway,
            onOpenTaskDetailFromNow = viewModel::openTaskDetailFromNow,
            onUpdateTaskFirstStep = viewModel::updateTaskFirstStep,
            onCompleteFirstStepAndStartFlow = viewModel::completeFirstStepAndStartFlow,
            onUpdateTaskEffort = viewModel::updateTaskEffort,
            onTriageScheduleToday = viewModel::triageScheduleToday,
            onTriageDeferTomorrow = viewModel::triageDeferTomorrow,
            onTriageChangeDeadline = viewModel::triageChangeDeadline,
            onTriageMoveToFolder = viewModel::triageMoveToFolder,
            onTriageSkip = viewModel::triageSkip,
            onPlanTask = viewModel::planTask,
            onSetProjectStartMonth = viewModel::setProjectStartMonth,
            onStartTaskNow = viewModel::startTaskNow,
            onSetHideCompletedTasks = viewModel::setHideCompletedTasks,
            onSaveVaultFilter = viewModel::saveVaultFilter,
            onBatchMove = viewModel::moveVaultTasks,
            onBatchTag = viewModel::tagVaultTasks,
            onBatchReschedule = viewModel::rescheduleVaultTasks,
            onCreateTag = viewModel::createTag,
            onToggleTagExpanded = viewModel::toggleTagExpanded,
            onRenameTag = viewModel::renameTag,
            onDeleteTag = viewModel::deleteTag,
            onUpdateTagPlaceConfig = viewModel::updateTagPlaceConfig,
            onAddTagPlace = viewModel::addTagPlace,
            onUpdateTagPlace = viewModel::updateTagPlace,
            onDeleteTagPlace = viewModel::deleteTagPlace,
            onResyncGeofences = viewModel::resyncGeofences,
            onTestPlaceReminder = viewModel::testPlaceReminder,
            geofencePermissionStateProvider = viewModel::geofencePermissionState,
            onSelectDestination = viewModel::selectDestination,
            onSelectCalendarDate = viewModel::selectCalendarDate,
            onSelectCalendarViewMode = viewModel::selectCalendarViewMode,
            onSetCalendarWeekStart = viewModel::setCalendarWeekStart,
            onSaveCalendarEvent = viewModel::saveCalendarEvent,
            onMoveCalendarEvent = viewModel::moveCalendarEvent,
            onDeleteCalendarEvent = viewModel::deleteCalendarEvent,
            onSelectTask = viewModel::selectTask,
            onToggleIncludeSubfolders = viewModel::toggleIncludeSubfolders,
            onToggleMediumTreeExpanded = viewModel::toggleMediumTreeExpanded,
            onToggleSearch = viewModel::setSearchOpen,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onSetTaskSortMode = viewModel::setTaskSortMode,
            onPlanOverdueForToday = viewModel::planOverdueForToday,
            onPrefillQuickInputPriority = viewModel::prefillQuickInputPriority,
            onToggleFolderExpanded = viewModel::setFolderExpanded,
            onCreateFolder = viewModel::createFolder,
            onRenameFolder = viewModel::renameFolder,
            onUpdateFolderColor = viewModel::updateFolderColor,
            onPlaceFolder = viewModel::placeFolder,
            onPlaceTag = viewModel::placeTag,
            onDeleteFolder = viewModel::deleteFolder,
            onToggleTaskComplete = viewModel::toggleTaskCompletion,
            onMoveTaskToFolder = viewModel::moveTaskToFolder,
            onReorderTask = viewModel::reorderTask,
            onIndentTask = viewModel::indentTask,
            onOutdentTask = viewModel::outdentTask,
            onOpenTaskContext = viewModel::openTaskContext,
            onSkipTaskOccurrence = viewModel::skipTaskOccurrence,
            onUpdateTaskTitleAndDescription = viewModel::updateTaskTitleAndDescription,
            onUpdateTaskPriority = viewModel::updateTaskPriority,
            onUpdateTaskDueDate = viewModel::updateTaskDueDate,
            onUpdateTaskReminder = viewModel::updateTaskReminder,
            onUpdateTaskReminders = viewModel::updateTaskReminders,
            onUpdateTaskPendingReminderRule = viewModel::updateTaskPendingReminderRule,
            onUpdateTaskRecurrenceRule = viewModel::updateTaskRecurrenceRule,
            onAddSubtask = viewModel::addSubtask,
            onPromoteSubtask = viewModel::promoteSubtask,
            onOpenTaskParentPicker = viewModel::openTaskParentPicker,
            onChooseTaskParent = viewModel::chooseTaskParent,
            onCloseTaskParentPicker = viewModel::closeTaskParentPicker,
            onAddTag = viewModel::addTagToTask,
            onRemoveTag = viewModel::removeTagFromTask,
            onUpdateTaskPlaceTriggerOverride = viewModel::updateTaskPlaceTriggerOverride,
            onDeleteTask = viewModel::deleteTask,
            installmentAccount = installmentAccount,
            onReuseChecklist = viewModel::reuseChecklist,
            onNextInstallment = { task, rule ->
                viewModel.nextInstallment(task, rule)
                val rulePrefs = baseContext.getSharedPreferences("installment_rules", Context.MODE_PRIVATE)
                viewModel.saveSyncedInstallmentsJson(
                    SyncedPreferencesCodec.encodeInstallmentsForAccount(rulePrefs, installmentAccount)
                )
            },
            onDuplicateTask = { task ->
                viewModel.duplicateTask(task, localizedContext.getString(R.string.task_copy_suffix))
            },
            onSaveTaskAttachment = viewModel::saveTaskAttachment,
            onDeleteTaskAttachment = viewModel::deleteTaskAttachment,
            onAddTaskFile = viewModel::addTaskFile,
            onDeleteTaskFile = viewModel::deleteTaskFile,
            onToggleSearchIncludeCompleted = viewModel::setSearchIncludeCompleted,
            onSaveTaskAsTemplate = viewModel::saveTaskAsTemplate,
            onInstantiateTemplate = viewModel::instantiateTemplate,
            onDeleteTaskTemplate = viewModel::deleteTaskTemplate,
            onUpdateAssignee = viewModel::updateTaskAssignee,
            onAddTaskComment = viewModel::addTaskComment,
            onDeleteTaskComment = viewModel::deleteTaskComment,
            onMarkActivityRead = viewModel::markActivityRead,
            onRestoreDeletedTask = viewModel::restoreDeletedTask,
            trashTreeIds = viewModel::trashTreeIds,
            onPermanentlyDeleteTask = viewModel::permanentlyDeleteTask,
            onEmptyTrash = viewModel::emptyTrash,
            onQuickInputEdit = viewModel::editQuickInputText,
            onQuickInputSubmit = viewModel::submitQuickInput,
            onQuickInputPlanChange = viewModel::setQuickInputPlan,
            onToggleContinuousEntry = viewModel::toggleContinuousEntry,
            onVoiceInputRecognized = viewModel::submitVoiceInput,
            onUndo = viewModel::performUndo,
            onUndoTimeout = viewModel::dismissUndoBanner,
            onUndoLastAction = viewModel::undoLastAction,
            onToggleTheme = viewModel::toggleTheme,
            onSetDarkTheme = viewModel::setDarkTheme,
            onToggleAccent = viewModel::toggleAccent,
            onSetAccent = viewModel::setAccent,
            onSetAntiMisclickMode = viewModel::setAntiMisclickMode,
            onSetTaskSwipeAction = viewModel::setTaskSwipeAction,
            onSetHapticIntensity = viewModel::setHapticIntensity,
            onSetHapticsEnabled = viewModel::setHapticsEnabled,
            onSetAppLanguage = { lang ->
                viewModel.setAppLanguage(lang)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching {
                        val localeManager = baseContext.getSystemService(LocaleManager::class.java)
                        val currentLang = localeManager?.applicationLocales
                            ?.takeIf { !it.isEmpty }
                            ?.get(0)
                            ?.language
                        val targetLang = lang.languageTag
                        if (currentLang != targetLang) {
                            localeManager?.applicationLocales = if (targetLang == null) {
                                LocaleList.getEmptyLocaleList()
                            } else {
                                LocaleList.forLanguageTags(targetLang)
                            }
                        }
                    }
                }
            },
            onUpdateWebDavConfig = viewModel::updateWebDavConfig,
            onSetFolderPathDisplayMode = viewModel::setFolderPathDisplayMode,
            onSetPriorityDisplayStyle = viewModel::setPriorityDisplayStyle,
            onUpdateNotificationPreferences = viewModel::updateNotificationPreferences,
            onUpdateAiConfig = viewModel::updateAiConfig,
            onTestAiConnection = viewModel::testAiConnection,
            onOpenAiCapture = viewModel::openAiCapture,
            onOpenAiImage = viewModel::openAiCaptureFromShare,
            onCloseAiCapture = viewModel::closeAiCapture,
            onAnalyzeAiCapture = { sessionId, text, image, audio ->
                viewModel.analyzeAiCapture(sessionId, text, image, audio, activeLanguageTag)
            },
            onApplyAiCapturedTasks = viewModel::applyAiCapturedTasks,
            onOpenAiBreakdown = { task ->
                viewModel.openAiBreakdown(task, activeLanguageTag)
            },
            onCloseAiBreakdown = viewModel::closeAiBreakdown,
            onRetryAiBreakdown = { sessionId ->
                viewModel.retryAiBreakdown(sessionId, activeLanguageTag)
            },
            onApplyAiBreakdown = viewModel::applyAiBreakdown,
            onTestWebDav = viewModel::testWebDavConnection,
            onPushWebDav = viewModel::pushWebDavBackup,
            onPullWebDav = viewModel::pullWebDavBackup,
            onOpenSettings = viewModel::openSettings,
            onCloseSettings = viewModel::closeSettings,
            onGenerateJsonBackup = viewModel::generateJsonBackup,
            onGenerateMarkdownExport = viewModel::generateMarkdownExport,
            onGenerateIcsExport = viewModel::generateIcsExport,
            onImportJsonBackup = viewModel::importJsonBackup,
            onReportBackupStatus = viewModel::reportBackupStatus,
            onConfirmBackupRestore = viewModel::confirmBackupRestore,
            onCancelBackupRestore = viewModel::cancelBackupRestore,
            onPreviewPreviousBackup = viewModel::previewPreviousBackup,
            onStartFocus = viewModel::openFocusForTask,
            onSelectFocusMode = viewModel::selectFocusMode,
            onStartOrResumeFocus = viewModel::startOrResumeFocus,
            onPauseFocus = viewModel::pauseFocus,
            onResetFocus = viewModel::resetFocus,
            onContinueFocusToPomodoro = viewModel::continueFocusToPomodoro,
            onStopStopwatchFocus = viewModel::stopStopwatchFocus,
            onCompleteFocusedTask = viewModel::completeFocusedTask,
            onExitFocus = viewModel::exitFocus,
            onSetOnboardingCompleted = viewModel::setOnboardingCompleted,
            onLoadStarterExample = {
                viewModel.loadStarterExample(
                    projectTitle = localizedContext.getString(R.string.onboarding_sample_project),
                    step1Title = localizedContext.getString(R.string.onboarding_sample_step1),
                    step2Title = localizedContext.getString(R.string.onboarding_sample_step2),
                    firstStepText = localizedContext.getString(R.string.onboarding_sample_first_step)
                )
            },
            onAccountSwitch = viewModel::prepareAccountSwitch
        )
    }

    CompositionLocalProvider(
        LocalSharedTaskIds provides sharedTaskIds,
        LocalReadOnlyTaskIds provides readOnlyTaskIds,
        LocalCalendarWeekStart provides uiState.calendarWeekStart,
        LocalConfiguration provides localizedConfig,
        LocalContext provides localizedContext
    ) {
        ZeroTheme(
            darkTheme = uiState.isDarkTheme,
            accent = uiState.activeAccent,
            hapticsEnabled = uiState.hapticsEnabled,
            hapticIntensity = uiState.hapticIntensity,
            priorityDisplayStyle = uiState.priorityDisplayStyle
        ) {
            val imageCaptureTitle = stringResource(R.string.share_inbox_image_title)
            LaunchedEffect(sharedCapturePayload?.id) {
                val payload = sharedCapturePayload ?: return@LaunchedEffect
                if (payload.saveOffline) {
                    val readImage: (suspend () -> ByteArray?)? = payload.imageUri?.let { rawUri ->
                        suspend {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                com.zero.todo.core.common.readSharedTaskImage(
                                    localizedContext.contentResolver, android.net.Uri.parse(rawUri)
                                )
                            }
                        }
                    }
                    viewModel.saveShareToInbox(payload.id, payload.text, imageCaptureTitle, readImage)
                } else {
                    viewModel.openAiCaptureFromShare(payload.text, payload.imageUri)
                }
                onCaptureHandled()
            }
            val captureSaved = stringResource(R.string.share_inbox_saved)
            val openCapture = stringResource(R.string.share_inbox_open)
            LaunchedEffect(sharedCaptureReceipt, captureSaved, openCapture) {
                val taskId = sharedCaptureReceipt ?: return@LaunchedEffect
                val result = captureSnackbar.showSnackbar(
                    message = captureSaved,
                    actionLabel = openCapture,
                    withDismissAction = true,
                    duration = SnackbarDuration.Long
                )
                viewModel.consumeShareReceipt(taskId, open = result == SnackbarResult.ActionPerformed)
            }
            if (sharedCaptureFailed) {
                AlertDialog(
                    onDismissRequest = viewModel::dismissOfflineCaptureError,
                    title = { Text(stringResource(R.string.share_inbox_failed)) },
                    confirmButton = {
                        TextButton(onClick = viewModel::dismissOfflineCaptureError) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                )
            }
            if (expiredReminders.isNotEmpty()) {
                val tomorrow = java.time.LocalDate.now().plusDays(1)
                val allDayMinutes = uiState.notificationPreferences.defaultAllDayReminderMinutes
                val tomorrowMillis = tomorrow.atTime(allDayMinutes / 60, allDayMinutes % 60)
                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                AlertDialog(
                    onDismissRequest = viewModel::dismissExpiredReminderReview,
                    title = { Text(stringResource(R.string.reminder_review_title)) },
                    text = {
                        Column {
                            Text(
                                if (expiredReminders.size == 1) {
                                    stringResource(R.string.reminder_review_one, expiredReminders.first().title)
                                } else {
                                    stringResource(R.string.reminder_review_many, expiredReminders.size)
                                }
                            )
                            TextButton(onClick = { viewModel.rescheduleExpiredReminders(tomorrowMillis) }) {
                                Text(stringResource(R.string.reminder_review_tomorrow))
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            viewModel.rescheduleExpiredReminders(System.currentTimeMillis() + 15 * 60_000L)
                        }) {
                            Text(stringResource(R.string.reminder_review_in_fifteen))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = viewModel::dismissExpiredReminderReview) {
                            Text(stringResource(R.string.reminder_review_dismiss))
                        }
                    }
                )
            }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = ZeroTheme.colors.background
            ) {
                Box(Modifier.fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ZeroRoutes.MAIN
                    ) {
                        composable(ZeroRoutes.MAIN) {
                            ZeroAdaptiveShell(
                                uiState = uiState.copy(activeVaultFilter = activeFilter.value),
                                callbacks = callbacks,
                                executeUiState = executeUiState,
                                taskParentPicker = taskParentPicker,
                                aiTestStatus = aiTestStatus,
                                aiCaptureState = aiCaptureState,
                                aiBreakdownState = aiBreakdownState,
                                isAtlasMapDark = isAtlasMapDark,
                                onToggleAtlasMapDark = { viewModel.setAtlasMapDark(!isAtlasMapDark) },
                                invitationInbox = {
                                    if (com.zero.todo.BuildConfig.SUPABASE_URL.isNotEmpty()) com.zero.todo.feature.settings.InvitationInbox()
                                },
                                windowWidthSizeClass = windowWidthSizeClass
                            )
                        }
                    }
                    SnackbarHost(
                        hostState = captureSnackbar,
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(start = 12.dp, end = 12.dp, bottom = 58.dp)
                    )
                }
            }
        }
    }
}

internal class LocalizedContextWrapper(
    base: Context,
    private val localizedResources: android.content.res.Resources
) : ContextWrapper(base) {
    override fun getResources(): android.content.res.Resources = localizedResources
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
