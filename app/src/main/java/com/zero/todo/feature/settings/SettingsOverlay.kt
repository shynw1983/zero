package com.zero.todo.feature.settings

import com.zero.todo.core.designsystem.ZeroDimens
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.key
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.designsystem.HapticIntensity
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroPriorityBadge
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerBottom
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.core.notification.ZeroNotificationHelper
import com.zero.todo.data.ai.AiConfig
import com.zero.todo.data.ai.AiProvider
import com.zero.todo.data.ai.AiReasoningEffort
import com.zero.todo.data.ai.AiTestStatus
import com.zero.todo.data.backup.BackupRestorePreview
import com.zero.todo.data.backup.BackupSummary
import com.zero.todo.data.backup.WebDavConfig
import com.zero.todo.data.preferences.NotificationPreferences
import com.zero.todo.domain.model.AntiMisclickMode
import com.zero.todo.domain.model.AppLanguage
import com.zero.todo.domain.model.CalendarWeekStart
import com.zero.todo.domain.model.FolderPathDisplayMode
import com.zero.todo.domain.model.PriorityDisplayStyle
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskSwipeAction
import com.zero.todo.domain.model.TaskSwipeActions
import com.zero.todo.domain.model.TaskSwipeDirection
import com.zero.todo.domain.model.AtlasMapSettings
import com.zero.todo.feature.execute.AtlasMapSettingsSheet
import com.zero.todo.feature.execute.labelRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

sealed interface BackupUiStatus {
    data class Preview(val details: BackupRestorePreview) : BackupUiStatus
    data object Restoring : BackupUiStatus
    data object NoRestorePoint : BackupUiStatus
    data object ExportJsonSuccess : BackupUiStatus
    data object ExportMarkdownSuccess : BackupUiStatus
    data object ExportIcsSuccess : BackupUiStatus
    data class ImportSuccess(val summary: BackupSummary) : BackupUiStatus
    data object InvalidBackup : BackupUiStatus
    data class Error(val detail: String) : BackupUiStatus
}

sealed interface WebDavUiStatus {
    data object Working : WebDavUiStatus
    data object TestSuccess : WebDavUiStatus
    data object PushSuccess : WebDavUiStatus
    data class PullSuccess(val summary: BackupSummary) : WebDavUiStatus
    data object InvalidBackup : WebDavUiStatus
    data class Error(val detail: String) : WebDavUiStatus
}

@Composable
fun SettingsOverlay(
    isDarkTheme: Boolean,
    activeAccent: ZeroAccent,
    antiMisclickMode: AntiMisclickMode,
    taskSwipeActions: TaskSwipeActions,
    hapticsEnabled: Boolean = true,
    hapticIntensity: HapticIntensity = if (hapticsEnabled) HapticIntensity.MEDIUM else HapticIntensity.OFF,
    appLanguage: AppLanguage,
    dailyCapacityMinutes: Int,
    folderPathDisplayMode: FolderPathDisplayMode = FolderPathDisplayMode.SMART_DISAMBIGUATE,
    priorityDisplayStyle: PriorityDisplayStyle = PriorityDisplayStyle.DOTS,
    notificationPreferences: NotificationPreferences = NotificationPreferences(),
    aiConfig: AiConfig = AiConfig(),
    aiTestStatus: AiTestStatus? = null,
    webDavConfig: WebDavConfig,
    webDavStatus: WebDavUiStatus?,
    backupStatus: BackupUiStatus?,
    onSetDarkTheme: (Boolean) -> Unit,
    onSetAccent: (ZeroAccent) -> Unit,
    onSetAntiMisclickMode: (AntiMisclickMode) -> Unit,
    onSetTaskSwipeAction: (TaskSwipeDirection, TaskSwipeAction) -> Unit,
    onSetHapticsEnabled: (Boolean) -> Unit = {},
    onSetHapticIntensity: (HapticIntensity) -> Unit = { onSetHapticsEnabled(it.isEnabled) },
    onSetAppLanguage: (AppLanguage) -> Unit,
    onSetDailyCapacityMinutes: (Int) -> Unit,
    onSetFolderPathDisplayMode: (FolderPathDisplayMode) -> Unit = {},
    onSetPriorityDisplayStyle: (PriorityDisplayStyle) -> Unit = {},
    onUpdateNotificationPreferences: (NotificationPreferences) -> Unit = {},
    onUpdateAiConfig: (AiConfig) -> Unit = {},
    onTestAiConnection: (AiConfig) -> Unit = {},
    onUpdateWebDavConfig: (WebDavConfig) -> Unit,
    onTestWebDav: (WebDavConfig) -> Unit,
    onPushWebDav: () -> Unit,
    onPullWebDav: () -> Unit,
    onGenerateJsonBackup: suspend () -> String,
    onGenerateMarkdownExport: suspend () -> String,
    onImportJsonBackup: (String) -> Unit,
    onReportBackupStatus: (BackupUiStatus) -> Unit,
    onConfirmBackupRestore: (BackupRestorePreview) -> Unit,
    onCancelBackupRestore: () -> Unit,
    onPreviewPreviousBackup: () -> Unit,
    onDismiss: () -> Unit,
    onGenerateIcsExport: suspend () -> String = { "" },
    executeTheme: com.zero.todo.domain.model.ExecuteTheme = com.zero.todo.domain.model.ExecuteTheme.MONOLITH,
    onSetExecuteTheme: (com.zero.todo.domain.model.ExecuteTheme) -> Unit = {},
    onOpenGuide: () -> Unit = {},
    mapSettings: AtlasMapSettings = AtlasMapSettings(),
    onSaveMapSettings: (AtlasMapSettings) -> Unit = {},
    calendarWeekStart: CalendarWeekStart = CalendarWeekStart.MONDAY,
    onSetCalendarWeekStart: (CalendarWeekStart) -> Unit = {},
    onAccountSwitch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showMapSettings by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf<Int?>(null) }
    fun goBack() { if (page == null) onDismiss() else page = null }
    BackHandler(onBack = ::goBack)

    val dateStamp = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val payload = onGenerateJsonBackup()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("OutputStream unavailable")
                }
            }.onSuccess {
                haptics.confirm()
                onReportBackupStatus(BackupUiStatus.ExportJsonSuccess)
            }.onFailure { err ->
                haptics.reject()
                onReportBackupStatus(BackupUiStatus.Error(err.message ?: "IO error"))
            }
        }
    }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val payload = onGenerateMarkdownExport()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("OutputStream unavailable")
                }
            }.onSuccess {
                haptics.confirm()
                onReportBackupStatus(BackupUiStatus.ExportMarkdownSuccess)
            }.onFailure { err ->
                haptics.reject()
                onReportBackupStatus(BackupUiStatus.Error(err.message ?: "IO error"))
            }
        }
    }

    val exportIcsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/calendar")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val payload = onGenerateIcsExport()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("OutputStream unavailable")
                }
            }.onSuccess {
                haptics.confirm()
                onReportBackupStatus(BackupUiStatus.ExportIcsSuccess)
            }.onFailure { err ->
                haptics.reject()
                onReportBackupStatus(BackupUiStatus.Error(err.message ?: "IO error"))
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("InputStream unavailable")
                }
            }.onSuccess { content ->
                onImportJsonBackup(content)
            }.onFailure { err ->
                haptics.reject()
                onReportBackupStatus(BackupUiStatus.Error(err.message ?: "IO error"))
            }
        }
    }

    if (backupStatus is BackupUiStatus.Preview) {
        val details = backupStatus.details
        val date = details.exportedAt?.let {
            java.text.DateFormat.getDateTimeInstance(
                java.text.DateFormat.MEDIUM,
                java.text.DateFormat.SHORT,
                java.util.Locale.getDefault()
            ).format(java.util.Date(it))
        } ?: stringResource(R.string.restore_date_unknown)
        val incoming = details.incoming
        val local = details.local
        AlertDialog(
            onDismissRequest = onCancelBackupRestore,
            title = { Text(stringResource(R.string.restore_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.restore_backup_date, date))
                    Text(stringResource(
                        R.string.restore_backup_contents, incoming.tasksCount, incoming.foldersCount,
                        incoming.tagsCount, incoming.focusSessionsCount
                    ))
                    Text(stringResource(
                        R.string.restore_local_contents, local.tasksCount, local.foldersCount,
                        local.tagsCount, local.focusSessionsCount
                    ))
                    Text(stringResource(
                        R.string.restore_task_diff, details.newTasks, details.localTasksMissingFromBackup,
                        details.differingTasks
                    ))
                    Text(stringResource(R.string.restore_replace_warning))
                }
            },
            confirmButton = {
                TextButton(onClick = { onConfirmBackupRestore(details) }) {
                    Text(stringResource(R.string.restore_replace_action))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelBackupRestore) { Text(stringResource(R.string.action_cancel)) }
            }
        )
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
            // Top Bar
            Row(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .hairlineDividerBottom()
                    .padding(horizontal = ZeroDimens.PaneGutter, vertical = ZeroDimens.ToolbarInset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                    )
                    Text(
                        text = stringResource(page ?: R.string.settings_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                }
                IconButton(onClick = ::goBack, modifier = Modifier.size(ZeroDimens.ToolbarControl)) {
                    Icon(
                        imageVector = if (page == null) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(if (page == null) R.string.cd_close_settings else R.string.map_settings_back),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(key(page) { rememberScrollState() })
                    .padding(horizontal = ZeroDimens.PaneGutter, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (page == null) {
                    val capacityHours = if (dailyCapacityMinutes % 60 == 0) {
                        "${dailyCapacityMinutes / 60}h"
                    } else {
                        "${dailyCapacityMinutes / 60}h${dailyCapacityMinutes % 60}m"
                    }
                    SettingsGroupedList(
                        items = listOf(
                            SettingsOverviewItem(
                                title = stringResource(R.string.cloud_title),
                                subtitle = stringResource(R.string.cloud_summary),
                                onClick = { page = R.string.cloud_title }
                            )
                        )
                    )
                    SettingsGroupedList(
                        items = listOf(
                            SettingsOverviewItem(
                                title = stringResource(R.string.settings_appearance),
                                subtitle = stringResource(appLanguage.labelRes) + " · " + stringResource(activeAccent.labelRes),
                                onClick = { page = R.string.settings_appearance }
                            ),
                            SettingsOverviewItem(
                                title = stringResource(R.string.settings_interaction),
                                subtitle = stringResource(R.string.settings_section_antimisclick) + " · " + capacityHours,
                                onClick = { page = R.string.settings_interaction }
                            ),
                            SettingsOverviewItem(
                                title = stringResource(R.string.settings_places),
                                subtitle = stringResource(mapSettings.provider.labelRes),
                                onClick = { page = R.string.settings_places }
                            )
                        )
                    )
                    SettingsGroupedList(
                        items = listOf(
                            SettingsOverviewItem(
                                title = stringResource(R.string.settings_section_ai),
                                subtitle = stringResource(if (aiConfig.provider == AiProvider.GEMINI) R.string.ai_provider_gemini else R.string.ai_provider_openai),
                                onClick = { page = R.string.settings_section_ai }
                            ),
                            SettingsOverviewItem(
                                title = stringResource(R.string.settings_data),
                                subtitle = if (webDavConfig.serverUrl.isBlank()) stringResource(R.string.settings_section_backup) else stringResource(R.string.settings_section_webdav),
                                onClick = { page = R.string.settings_data }
                            ),
                            SettingsOverviewItem(
                                title = stringResource(R.string.onboarding_guide_title),
                                subtitle = stringResource(R.string.onboarding_guide_summary),
                                leadingIcon = Icons.Rounded.AutoAwesome,
                                onClick = onOpenGuide
                            )
                        )
                    )
                    Text(
                        text = "ZERO v${com.zero.todo.BuildConfig.VERSION_NAME}",
                        style = tabular.dateCompact,
                        color = colors.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                }
                if (page == R.string.cloud_title) AccountSettings(
                    beforeSwitch = onAccountSwitch,
                    onExportLocalBackup = { exportJsonLauncher.launch("zero_backup_$dateStamp.json") }
                )
                if (page == R.string.settings_appearance) {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_language)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AppLanguage.entries.forEach { lang ->
                                val selected = appLanguage == lang
                                Box(
                                    modifier = Modifier
                                        .clip(ZeroSmallShape)
                                        .background(if (selected) colors.accentSubtle else colors.background)
                                        .hairlineBorder(
                                            shape = ZeroSmallShape,
                                            color = if (selected) colors.accent else colors.hairlineBorder
                                        )
                                        .heightIn(min = ZeroDimens.ToolbarControl)
                                        .clickable {
                                            haptics.reorderTick()
                                            onSetAppLanguage(lang)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(lang.labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) colors.accent else colors.textPrimary
                                    )
                                }
                            }
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.settings_section_theme)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SettingsChoiceTile(
                                title = stringResource(R.string.settings_theme_dark),
                                subtitle = "#09090B",
                                selected = isDarkTheme,
                                onClick = {
                                    haptics.reorderTick()
                                    onSetDarkTheme(true)
                                },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            SettingsChoiceTile(
                                title = stringResource(R.string.settings_theme_light),
                                subtitle = "#F7F7F9",
                                selected = !isDarkTheme,
                                onClick = {
                                    haptics.reorderTick()
                                    onSetDarkTheme(false)
                                },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.settings_section_accent)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ZeroAccent.entries.chunked(2).forEach { rowAccents ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowAccents.forEach { accentOption ->
                                        AccentChoiceTile(
                                            label = stringResource(accentOption.labelRes),
                                            hex = accentOption.darkHexLabel,
                                            accent = accentOption,
                                            isDarkTheme = isDarkTheme,
                                            selected = activeAccent == accentOption,
                                            onClick = {
                                                haptics.reorderTick()
                                                onSetAccent(accentOption)
                                            },
                                            modifier = Modifier.weight(1f).fillMaxHeight()
                                        )
                                    }
                                }
                            }
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.execute_theme_picker_title)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            com.zero.todo.domain.model.ExecuteTheme.entries.forEach { option ->
                                val selected = executeTheme == option
                                val titleRes = when (option) {
                                    com.zero.todo.domain.model.ExecuteTheme.MONOLITH -> R.string.execute_theme_monolith_title
                                    com.zero.todo.domain.model.ExecuteTheme.RUNWAY -> R.string.execute_theme_runway_title
                                    com.zero.todo.domain.model.ExecuteTheme.ATLAS -> R.string.atlas_brand
                                }
                                val descRes = when (option) {
                                    com.zero.todo.domain.model.ExecuteTheme.MONOLITH -> R.string.execute_theme_monolith_desc
                                    com.zero.todo.domain.model.ExecuteTheme.RUNWAY -> R.string.execute_theme_runway_desc
                                    com.zero.todo.domain.model.ExecuteTheme.ATLAS -> R.string.execute_theme_atlas_desc
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(ZeroSmallShape)
                                        .background(if (selected) colors.accentSubtle else colors.background)
                                        .hairlineBorder(
                                            shape = ZeroSmallShape,
                                            color = if (selected) colors.accent else colors.hairlineBorder
                                        )
                                        .clickable {
                                            haptics.reorderTick()
                                            onSetExecuteTheme(option)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(titleRes),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (selected) colors.accent else colors.textPrimary
                                        )
                                        Text(
                                            text = stringResource(descRes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textMuted
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.settings_folder_path_title)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FolderPathDisplayMode.entries.forEach { mode ->
                                    val selected = folderPathDisplayMode == mode
                                    val labelRes = when (mode) {
                                        FolderPathDisplayMode.SMART_DISAMBIGUATE -> R.string.settings_folder_path_smart
                                        FolderPathDisplayMode.ROOT_AND_LEAF -> R.string.settings_folder_path_root_leaf
                                        FolderPathDisplayMode.FULL_PATH -> R.string.settings_folder_path_full
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight().heightIn(min = ZeroDimens.ToolbarControl)
                                            .clip(ZeroSmallShape)
                                            .background(if (selected) colors.accentSubtle else colors.background)
                                            .hairlineBorder(
                                                shape = ZeroSmallShape,
                                                color = if (selected) colors.accent else colors.hairlineBorder
                                            )
                                            .clickable {
                                                haptics.reorderTick()
                                                onSetFolderPathDisplayMode(mode)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = stringResource(labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) colors.accent else colors.textPrimary,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                            val descRes = when (folderPathDisplayMode) {
                                FolderPathDisplayMode.SMART_DISAMBIGUATE -> R.string.settings_folder_path_desc_smart
                                FolderPathDisplayMode.ROOT_AND_LEAF -> R.string.settings_folder_path_desc_root_leaf
                                FolderPathDisplayMode.FULL_PATH -> R.string.settings_folder_path_desc_full
                            }
                            Text(
                                text = stringResource(descRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.settings_priority_style_title)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PriorityDisplayStyle.entries.forEach { option ->
                                    val selected = priorityDisplayStyle == option
                                    val labelRes = when (option) {
                                        PriorityDisplayStyle.DOTS -> R.string.settings_priority_style_dots
                                        PriorityDisplayStyle.WORDS -> R.string.settings_priority_style_words
                                        PriorityDisplayStyle.MARKS -> R.string.settings_priority_style_marks
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight().heightIn(min = 54.dp)
                                            .clip(ZeroSmallShape)
                                            .background(if (selected) colors.accentSubtle else colors.background)
                                            .hairlineBorder(
                                                shape = ZeroSmallShape,
                                                color = if (selected) colors.accent else colors.hairlineBorder
                                            )
                                            .clickable {
                                                haptics.reorderTick()
                                                onSetPriorityDisplayStyle(option)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                                    ) {
                                        ZeroPriorityBadge(
                                            priority = TaskPriority.URGENT,
                                            color = if (selected) colors.accent else colors.priorityUrgent,
                                            style = option
                                        )
                                        Text(
                                            text = stringResource(labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) colors.accent else colors.textPrimary,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                            val styleDescRes = when (priorityDisplayStyle) {
                                PriorityDisplayStyle.DOTS -> R.string.settings_priority_style_desc_dots
                                PriorityDisplayStyle.WORDS -> R.string.settings_priority_style_desc_words
                                PriorityDisplayStyle.MARKS -> R.string.settings_priority_style_desc_marks
                            }
                            Text(
                                text = stringResource(styleDescRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.settings_week_start_title)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CalendarWeekStart.entries.forEach { option ->
                                    val selected = calendarWeekStart == option
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .heightIn(min = ZeroDimens.ToolbarControl)
                                            .clip(ZeroSmallShape)
                                            .background(if (selected) colors.accentSubtle else colors.background)
                                            .hairlineBorder(
                                                shape = ZeroSmallShape,
                                                color = if (selected) colors.accent else colors.hairlineBorder
                                            )
                                            .clickable {
                                                haptics.reorderTick()
                                                onSetCalendarWeekStart(option)
                                            }
                                            .padding(horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = stringResource(option.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) colors.accent else colors.textPrimary,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.settings_week_start_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                    }
                }
                if (page == R.string.settings_interaction) {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_antimisclick)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AntiMisclickMode.entries.forEach { mode ->
                                val selected = antiMisclickMode == mode
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(ZeroSmallShape)
                                        .background(if (selected) colors.accentSubtle else colors.background)
                                        .hairlineBorder(
                                            shape = ZeroSmallShape,
                                            color = if (selected) colors.accent else colors.hairlineBorder
                                        )
                                        .clickable {
                                            haptics.reorderTick()
                                            onSetAntiMisclickMode(mode)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = stringResource(mode.titleRes),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (selected) colors.accent else colors.textPrimary
                                        )
                                        Text(
                                            text = stringResource(mode.descriptionRes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) colors.accent else colors.hairlineBorder)
                                    )
                                }
                            }
                            if (antiMisclickMode.allowSwipe) {
                                Text(
                                    text = stringResource(R.string.settings_swipe_indent_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                                TaskSwipeDirection.entries.forEach { direction ->
                                    SwipeActionSelector(
                                        label = stringResource(direction.labelRes),
                                        action = taskSwipeActions.actionFor(direction),
                                        onSelect = { onSetTaskSwipeAction(direction, it) }
                                    )
                                }
                            }
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.settings_section_haptics)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_haptics_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = stringResource(R.string.settings_haptics_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ZeroSmallShape)
                                    .background(colors.background)
                                    .hairlineBorder(shape = ZeroSmallShape)
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                listOf(
                                    HapticIntensity.OFF to R.string.settings_haptics_off,
                                    HapticIntensity.LIGHT to R.string.settings_haptics_light,
                                    HapticIntensity.MEDIUM to R.string.settings_haptics_medium,
                                    HapticIntensity.STRONG to R.string.settings_haptics_strong
                                ).forEach { (level, labelRes) ->
                                    ToggleChip(
                                        label = stringResource(labelRes),
                                        selected = hapticIntensity == level,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        onSetHapticIntensity(level)
                                        if (level.isEnabled) {
                                            haptics.preview(level)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.settings_section_capacity)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_capacity_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(120, 180, 240, 360, 480).forEach { mins ->
                                    val selected = dailyCapacityMinutes == mins
                                    Box(
                                        modifier = Modifier
                                            .clip(ZeroSmallShape)
                                            .background(if (selected) colors.accentSubtle else colors.background)
                                            .hairlineBorder(
                                                shape = ZeroSmallShape,
                                                color = if (selected) colors.accent else colors.hairlineBorder
                                            )
                                            .clickable {
                                                haptics.reorderTick()
                                                onSetDailyCapacityMinutes(mins)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = "${mins / 60}h",
                                            style = tabular.counter,
                                            color = if (selected) colors.accent else colors.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.settings_section_shortcuts)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ShortcutRow("Ctrl / Cmd + N", stringResource(R.string.shortcut_quick_input))
                            ShortcutRow("Ctrl / Cmd + F", stringResource(R.string.shortcut_search))
                            ShortcutRow("Ctrl / Cmd + Z", stringResource(R.string.shortcut_undo))
                            ShortcutRow("Esc", stringResource(R.string.shortcut_escape))
                            ShortcutRow("Ctrl / Cmd + ,", stringResource(R.string.shortcut_settings))
                            ShortcutRow("Ctrl / Cmd + 1..5", stringResource(R.string.shortcut_smart_views))
                        }
                    }
                }
                if (page == R.string.settings_places) {
                    SettingsSectionCard(title = stringResource(R.string.atlas_map_settings)) {
                        SettingsChoiceTile(
                            title = stringResource(mapSettings.provider.labelRes),
                            subtitle = stringResource(R.string.map_settings_scope),
                            selected = false,
                            onClick = { showMapSettings = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        )
                    }
                    NotificationsSettingsCard(
                        preferences = notificationPreferences,
                        onUpdate = onUpdateNotificationPreferences
                    )
                }
                if (page == R.string.settings_section_ai) {
                    AiEngineSettingsCard(
                        aiConfig = aiConfig,
                        testStatus = aiTestStatus,
                        onUpdateConfig = onUpdateAiConfig,
                        onTestConnection = onTestAiConnection
                    )
                }
                if (page == R.string.settings_data) {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_backup)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BackupActionButton(
                                icon = Icons.Rounded.Download,
                                title = stringResource(R.string.settings_export_json_title),
                                subtitle = stringResource(R.string.settings_export_json_desc),
                                onClick = { exportJsonLauncher.launch("zero_backup_$dateStamp.json") }
                            )
                            BackupActionButton(
                                icon = Icons.Rounded.Upload,
                                title = stringResource(R.string.settings_import_json_title),
                                subtitle = stringResource(R.string.settings_import_json_desc),
                                onClick = { importJsonLauncher.launch(arrayOf("application/json", "text/plain")) }
                            )
                            BackupActionButton(
                                icon = Icons.Rounded.Description,
                                title = stringResource(R.string.settings_export_md_title),
                                subtitle = stringResource(R.string.settings_export_md_desc),
                                onClick = { exportMarkdownLauncher.launch("zero_tasks_$dateStamp.md") }
                            )
                            BackupActionButton(
                                icon = Icons.Rounded.CalendarMonth,
                                title = stringResource(R.string.settings_export_ics_title),
                                subtitle = stringResource(R.string.settings_export_ics_desc),
                                onClick = { exportIcsLauncher.launch("zero_calendar_$dateStamp.ics") }
                            )

                            BackupActionButton(
                                icon = Icons.Rounded.Upload,
                                title = stringResource(R.string.restore_previous_title),
                                subtitle = stringResource(R.string.restore_previous_desc),
                                onClick = onPreviewPreviousBackup
                            )
                            if (backupStatus != null && backupStatus !is BackupUiStatus.Preview) {
                                val statusText = when (backupStatus) {
                                    is BackupUiStatus.Preview, BackupUiStatus.Restoring -> stringResource(R.string.restore_working)
                                    BackupUiStatus.NoRestorePoint -> stringResource(R.string.restore_previous_unavailable)
                                    BackupUiStatus.ExportJsonSuccess -> stringResource(R.string.backup_export_json_ok)
                                    BackupUiStatus.ExportMarkdownSuccess -> stringResource(R.string.backup_export_md_ok)
                                    BackupUiStatus.ExportIcsSuccess -> stringResource(R.string.backup_export_ics_ok)
                                    is BackupUiStatus.ImportSuccess -> stringResource(
                                        R.string.backup_import_ok,
                                        backupStatus.summary.foldersCount,
                                        backupStatus.summary.tasksCount,
                                        backupStatus.summary.tagsCount
                                    )
                                    BackupUiStatus.InvalidBackup -> stringResource(R.string.backup_invalid)
                                    is BackupUiStatus.Error -> stringResource(R.string.backup_error, backupStatus.detail)
                                }
                                Text(
                                    text = statusText,
                                    style = tabular.dateCompact,
                                    color = colors.accent,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                    SettingsSectionCard(title = stringResource(R.string.settings_section_webdav)) {
                        var urlDraft by remember(webDavConfig.ownerScope, webDavConfig.serverUrl) { mutableStateOf(webDavConfig.serverUrl) }
                        var userDraft by remember(webDavConfig.ownerScope, webDavConfig.username) { mutableStateOf(webDavConfig.username) }
                        var passDraft by remember(webDavConfig.ownerScope, webDavConfig.password) { mutableStateOf(webDavConfig.password) }
                        val draft = webDavConfig.copy(serverUrl = urlDraft, username = userDraft, password = passDraft)
                        val isBusy = webDavStatus == WebDavUiStatus.Working

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_webdav_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            WebDavInputField(
                                value = urlDraft,
                                placeholder = stringResource(R.string.settings_webdav_url_hint),
                                onValueChange = {
                                    urlDraft = it
                                }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                WebDavInputField(
                                    value = userDraft,
                                    placeholder = stringResource(R.string.settings_webdav_user_hint),
                                    onValueChange = {
                                        userDraft = it
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                WebDavInputField(
                                    value = passDraft,
                                    placeholder = stringResource(R.string.settings_webdav_pass_hint),
                                    isPassword = true,
                                    onValueChange = {
                                        passDraft = it
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            TextButton(onClick = { onUpdateWebDavConfig(draft) }, enabled = draft != webDavConfig && !isBusy) {
                                Text(stringResource(R.string.action_save))
                            }
                            Text(
                                text = stringResource(R.string.webdav_auto_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    0 to R.string.webdav_auto_off,
                                    24 to R.string.webdav_auto_daily,
                                    168 to R.string.webdav_auto_weekly
                                ).forEach { (hours, labelRes) ->
                                    val active = webDavConfig.autoBackupIntervalHours == hours
                                    WebDavActionChip(
                                        icon = Icons.Rounded.Schedule,
                                        label = stringResource(labelRes),
                                        enabled = !isBusy,
                                        onClick = {
                                            haptics.reorderTick()
                                            onUpdateWebDavConfig(draft.copy(autoBackupIntervalHours = hours))
                                        },
                                        modifier = Modifier.weight(1f).then(
                                            if (active) Modifier.hairlineBorder(shape = ZeroSmallShape, color = colors.accent) else Modifier
                                        )
                                    )
                                }
                            }
                            webDavConfig.lastAutoBackupAt?.let { ts ->
                                val stamp = remember(ts) {
                                    java.text.DateFormat.getDateTimeInstance(
                                        java.text.DateFormat.SHORT,
                                        java.text.DateFormat.SHORT
                                    ).format(java.util.Date(ts))
                                }
                                Text(
                                    text = stringResource(R.string.webdav_last_backup, stamp),
                                    style = tabular.dateCompact,
                                    color = colors.textSecondary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                WebDavActionChip(
                                    icon = Icons.Rounded.Link,
                                    label = stringResource(R.string.settings_webdav_test),
                                    enabled = !isBusy && urlDraft.isNotBlank(),
                                    onClick = {
                                        haptics.reorderTick()
                                        onTestWebDav(draft)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                WebDavActionChip(
                                    icon = Icons.Rounded.CloudUpload,
                                    label = stringResource(R.string.settings_webdav_push),
                                    enabled = !isBusy && draft == webDavConfig && urlDraft.isNotBlank(),
                                    onClick = {
                                        haptics.confirm()
                                        onPushWebDav()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                WebDavActionChip(
                                    icon = Icons.Rounded.CloudDownload,
                                    label = stringResource(R.string.settings_webdav_pull),
                                    enabled = !isBusy && draft == webDavConfig && urlDraft.isNotBlank(),
                                    onClick = {
                                        haptics.confirm()
                                        onPullWebDav()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (webDavStatus != null) {
                                val davText = when (webDavStatus) {
                                    WebDavUiStatus.Working -> stringResource(R.string.webdav_status_working)
                                    WebDavUiStatus.TestSuccess -> stringResource(R.string.webdav_status_test_ok)
                                    WebDavUiStatus.PushSuccess -> stringResource(R.string.webdav_status_push_ok)
                                    is WebDavUiStatus.PullSuccess -> stringResource(
                                        R.string.backup_import_ok,
                                        webDavStatus.summary.foldersCount,
                                        webDavStatus.summary.tasksCount,
                                        webDavStatus.summary.tagsCount
                                    )
                                    WebDavUiStatus.InvalidBackup -> stringResource(R.string.backup_invalid)
                                    is WebDavUiStatus.Error -> stringResource(R.string.backup_error, webDavStatus.detail)
                                }
                                Text(
                                    text = davText,
                                    style = tabular.dateCompact,
                                    color = when (webDavStatus) {
                                        WebDavUiStatus.InvalidBackup, is WebDavUiStatus.Error -> colors.priorityUrgent
                                        else -> colors.accent
                                    }
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
    if (showMapSettings) {
        AtlasMapSettingsSheet(
            settings = mapSettings,
            onSave = {
                onSaveMapSettings(it)
                showMapSettings = false
            },
            onDismiss = { showMapSettings = false }
        )
    }
}

@Composable
private fun SwipeActionSelector(
    label: String,
    action: TaskSwipeAction,
    onSelect: (TaskSwipeAction) -> Unit
) {
    val colors = ZeroTheme.colors
    val haptics = rememberZeroHaptics()
    var expanded by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(ZeroSmallShape)
                .background(colors.background)
                .hairlineBorder(shape = ZeroSmallShape)
                .clickable(role = Role.Button) { expanded = true }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(action.labelRes),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TaskSwipeAction.entries.forEach { option ->
                val isSelected = action == option
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes)) },
                    onClick = {
                        expanded = false
                        if (option != action) {
                            haptics.reorderTick()
                            onSelect(option)
                        }
                    },
                    modifier = Modifier.semantics { selected = isSelected },
                    trailingIcon = {
                        if (isSelected) Icon(Icons.Rounded.Check, contentDescription = null)
                    }
                )
            }
        }
    }
}

private data class SettingsOverviewItem(
    val title: String,
    val subtitle: String,
    val leadingIcon: ImageVector? = null,
    val onClick: () -> Unit
)

@Composable
private fun SettingsGroupedList(items: List<SettingsOverviewItem>) {
    val colors = ZeroTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ZeroCardShape)
            .background(colors.surface)
            .hairlineBorder(shape = ZeroCardShape, color = colors.hairlineBorder.copy(alpha = 0.75f))
    ) {
        items.forEachIndexed { idx, item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .then(
                        if (idx < items.lastIndex) {
                            Modifier.hairlineDividerBottom(
                                startIndent = 16.dp,
                                color = colors.hairlineBorder.copy(alpha = 0.55f)
                            )
                        } else Modifier
                    )
                    .clickable(onClick = item.onClick)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (item.leadingIcon != null) {
                    Icon(
                        imageVector = item.leadingIcon,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val colors = ZeroTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ZeroCardShape)
            .background(colors.surface)
            .hairlineBorder(shape = ZeroCardShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textMuted
        )
        content()
    }
}

@Composable
private fun SettingsChoiceTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    Column(
        modifier = modifier
            .clip(ZeroSmallShape)
            .background(if (selected) colors.accentSubtle else colors.background)
            .hairlineBorder(
                shape = ZeroSmallShape,
                color = if (selected) colors.accent else colors.hairlineBorder
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) colors.accent else colors.textPrimary
        )
        Text(
            text = subtitle,
            style = tabular.dateCompact,
            color = colors.textMuted
        )
    }
}

@Composable
private fun AccentChoiceTile(
    label: String,
    hex: String,
    accent: ZeroAccent,
    isDarkTheme: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val swatchColor = accent.colorFor(isDarkTheme)
    Row(
        modifier = modifier
            .clip(ZeroSmallShape)
            .background(if (selected) swatchColor.copy(alpha = 0.14f) else colors.background)
            .hairlineBorder(
                shape = ZeroSmallShape,
                color = if (selected) swatchColor else colors.hairlineBorder
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(swatchColor)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) swatchColor else colors.textPrimary
            )
            Text(
                text = hex,
                style = tabular.dateCompact,
                color = colors.textMuted
            )
        }
    }
}

@Composable
private fun ToggleChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    Box(
        modifier = modifier
            .clip(ZeroSmallShape)
            .background(if (selected) colors.surfaceElevated else colors.background)
            .clickable(onClick = onClick)
            .heightIn(min = ZeroDimens.ToolbarControl)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) colors.accent else colors.textMuted,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun BackupActionButton(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ZeroSmallShape)
            .background(colors.background)
            .hairlineBorder(shape = ZeroSmallShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(18.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun WebDavInputField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    isPassword: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(ZeroSmallShape)
            .background(colors.background)
            .hairlineBorder(shape = ZeroSmallShape)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun WebDavActionChip(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = modifier
            .clip(ZeroSmallShape)
            .background(colors.background)
            .hairlineBorder(
                shape = ZeroSmallShape,
                color = if (enabled) colors.hairlineBorder else colors.hairlineBorder.copy(alpha = 0.5f)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.accent else colors.textMuted,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) colors.textPrimary else colors.textMuted
        )
    }
}

@Composable
private fun ShortcutRow(keys: String, description: String) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = keys,
            style = tabular.dateCompact,
            color = colors.textPrimary,
            modifier = Modifier
                .clip(ZeroSmallShape)
                .background(colors.background)
                .hairlineBorder(shape = ZeroSmallShape)
                .padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun NotificationsSettingsCard(
    preferences: NotificationPreferences,
    onUpdate: (NotificationPreferences) -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var notificationsGranted by remember { mutableStateOf(ZeroNotificationHelper.canPostNotifications(context)) }
    var exactAlarmsGranted by remember { mutableStateOf(ZeroNotificationHelper.canScheduleExactAlarms(context)) }
    var batteryUnrestricted by remember { mutableStateOf(ZeroNotificationHelper.isIgnoringBatteryOptimizations(context)) }
    var testFeedbackRes by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = ZeroNotificationHelper.canPostNotifications(context)
                exactAlarmsGranted = ZeroNotificationHelper.canScheduleExactAlarms(context)
                batteryUnrestricted = ZeroNotificationHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = ZeroNotificationHelper.canPostNotifications(context)
        if (granted && testFeedbackRes == R.string.settings_notif_test_blocked) {
            testFeedbackRes = null
        }
    }

    fun requestOrOpenNotificationSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            permLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    SettingsSectionCard(title = stringResource(R.string.settings_section_notifications)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Permission & Health Indicators
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ZeroSmallShape)
                    .background(colors.background)
                    .hairlineBorder(shape = ZeroSmallShape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PermissionStatusRow(
                    title = stringResource(R.string.settings_notif_perm_title),
                    statusText = stringResource(
                        if (notificationsGranted) R.string.settings_notif_status_granted
                        else R.string.settings_notif_status_denied
                    ),
                    isHealthy = notificationsGranted,
                    onAction = ::requestOrOpenNotificationSettings
                )
                PermissionStatusRow(
                    title = stringResource(R.string.settings_notif_exact_title),
                    statusText = stringResource(
                        if (exactAlarmsGranted) R.string.settings_notif_status_granted
                        else R.string.settings_notif_status_denied
                    ),
                    isHealthy = exactAlarmsGranted,
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    }
                )
                PermissionStatusRow(
                    title = stringResource(R.string.settings_notif_battery_title),
                    statusText = stringResource(
                        if (batteryUnrestricted) R.string.settings_notif_status_battery_ok
                        else R.string.settings_notif_status_battery_limited
                    ),
                    isHealthy = batteryUnrestricted,
                    onAction = {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        runCatching { context.startActivity(intent) }
                    }
                )
            }

            // Default All-Day Reminder Time
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.settings_notif_all_day_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
                val presets = listOf(8 * 60, 9 * 60, 10 * 60, 18 * 60)
                val isCustomDefault = preferences.defaultAllDayReminderMinutes !in presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { mins ->
                        val selected = preferences.defaultAllDayReminderMinutes == mins
                        Box(
                            modifier = Modifier
                                .clip(ZeroSmallShape)
                                .background(if (selected) colors.accentSubtle else colors.background)
                                .hairlineBorder(
                                    shape = ZeroSmallShape,
                                    color = if (selected) colors.accent else colors.hairlineBorder
                                )
                                .clickable {
                                    haptics.reorderTick()
                                    onUpdate(preferences.copy(defaultAllDayReminderMinutes = mins))
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = NotificationPreferences.formatMinutes(mins),
                                style = tabular.dateCompact,
                                color = if (selected) colors.accent else colors.textPrimary
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(ZeroSmallShape)
                            .background(if (isCustomDefault) colors.accentSubtle else colors.background)
                            .hairlineBorder(
                                shape = ZeroSmallShape,
                                color = if (isCustomDefault) colors.accent else colors.hairlineBorder
                            )
                            .clickable {
                                TimePickerDialog(
                                    context,
                                    { _, h, m ->
                                        haptics.confirm()
                                        onUpdate(preferences.copy(defaultAllDayReminderMinutes = h * 60 + m))
                                    },
                                    preferences.defaultAllDayReminderMinutes / 60,
                                    preferences.defaultAllDayReminderMinutes % 60,
                                    true
                                ).show()
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (isCustomDefault) {
                                NotificationPreferences.formatMinutes(preferences.defaultAllDayReminderMinutes)
                            } else {
                                stringResource(R.string.reminder_custom_time)
                            },
                            style = if (isCustomDefault) tabular.dateCompact else MaterialTheme.typography.labelSmall,
                            color = if (isCustomDefault) colors.accent else colors.textSecondary
                        )
                    }
                }
            }

            // Morning Briefing Push Row
            DailyBriefingRow(
                title = stringResource(R.string.settings_notif_morning_title),
                description = stringResource(R.string.settings_notif_morning_desc),
                enabled = preferences.morningBriefingEnabled,
                minutesOfDay = preferences.morningBriefingMinutes,
                onToggle = { enable ->
                    if (enable && !notificationsGranted) {
                        requestOrOpenNotificationSettings()
                    }
                    onUpdate(preferences.copy(morningBriefingEnabled = enable))
                },
                onPickTime = {
                    TimePickerDialog(
                        context,
                        { _, h, m ->
                            haptics.confirm()
                            onUpdate(
                                preferences.copy(
                                    morningBriefingEnabled = true,
                                    morningBriefingMinutes = h * 60 + m
                                )
                            )
                        },
                        preferences.morningBriefingMinutes / 60,
                        preferences.morningBriefingMinutes % 60,
                        true
                    ).show()
                }
            )

            // Evening Review Push Row
            DailyBriefingRow(
                title = stringResource(R.string.settings_notif_evening_title),
                description = stringResource(R.string.settings_notif_evening_desc),
                enabled = preferences.eveningReviewEnabled,
                minutesOfDay = preferences.eveningReviewMinutes,
                onToggle = { enable ->
                    if (enable && !notificationsGranted) {
                        requestOrOpenNotificationSettings()
                    }
                    onUpdate(preferences.copy(eveningReviewEnabled = enable))
                },
                onPickTime = {
                    TimePickerDialog(
                        context,
                        { _, h, m ->
                            haptics.confirm()
                            onUpdate(
                                preferences.copy(
                                    eveningReviewEnabled = true,
                                    eveningReviewMinutes = h * 60 + m
                                )
                            )
                        },
                        preferences.eveningReviewMinutes / 60,
                        preferences.eveningReviewMinutes % 60,
                        true
                    ).show()
                }
            )

            // One-tap Test Notification
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ZeroSmallShape)
                        .background(colors.background)
                        .hairlineBorder(shape = ZeroSmallShape, color = colors.accent.copy(alpha = 0.55f))
                        .clickable {
                            val posted = ZeroNotificationHelper.showTestNotification(context)
                            if (posted) {
                                haptics.confirm()
                                testFeedbackRes = R.string.settings_notif_test_sent
                            } else {
                                haptics.reject()
                                testFeedbackRes = R.string.settings_notif_test_blocked
                                requestOrOpenNotificationSettings()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_notif_test_btn),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.accent
                    )
                }
                testFeedbackRes?.let { resId ->
                    Text(
                        text = stringResource(resId),
                        style = tabular.dateCompact,
                        color = if (resId == R.string.settings_notif_test_sent) colors.accent else colors.priorityUrgent
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    statusText: String,
    isHealthy: Boolean,
    onAction: () -> Unit
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = if (isHealthy) colors.accent else colors.priorityHigh
            )
            if (!isHealthy) {
                Box(
                    modifier = Modifier
                        .clip(ZeroSmallShape)
                        .background(colors.accentSubtle)
                        .hairlineBorder(shape = ZeroSmallShape, color = colors.accent)
                        .clickable(onClick = onAction)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_notif_action_enable),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyBriefingRow(
    title: String,
    description: String,
    enabled: Boolean,
    minutesOfDay: Int,
    onToggle: (Boolean) -> Unit,
    onPickTime: () -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(ZeroSmallShape)
                    .background(if (enabled) colors.accentSubtle else colors.background)
                    .hairlineBorder(
                        shape = ZeroSmallShape,
                        color = if (enabled) colors.accent else colors.hairlineBorder
                    )
                    .clickable(onClick = onPickTime)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = NotificationPreferences.formatMinutes(minutesOfDay),
                    style = tabular.dateCompact,
                    color = if (enabled) colors.accent else colors.textSecondary
                )
            }
            Row(
                modifier = Modifier
                    .clip(ZeroSmallShape)
                    .background(colors.background)
                    .hairlineBorder(shape = ZeroSmallShape)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                ToggleChip(
                    label = stringResource(R.string.settings_toggle_on),
                    selected = enabled
                ) {
                    onToggle(true)
                    haptics.confirm()
                }
                ToggleChip(
                    label = stringResource(R.string.settings_toggle_off),
                    selected = !enabled
                ) {
                    onToggle(false)
                }
            }
        }
    }
}

@Composable
private fun AiEngineSettingsCard(
    aiConfig: AiConfig,
    testStatus: AiTestStatus?,
    onUpdateConfig: (AiConfig) -> Unit,
    onTestConnection: (AiConfig) -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val haptics = rememberZeroHaptics()

    var geminiKeyDraft by remember(aiConfig.geminiApiKey) { mutableStateOf(aiConfig.geminiApiKey) }
    var geminiModelDraft by remember(aiConfig.geminiModel) { mutableStateOf(aiConfig.geminiModel) }
    var openAiKeyDraft by remember(aiConfig.openAiApiKey) { mutableStateOf(aiConfig.openAiApiKey) }
    var openAiModelDraft by remember(aiConfig.openAiModel) { mutableStateOf(aiConfig.openAiModel) }
    var openAiBaseUrlDraft by remember(aiConfig.openAiBaseUrl) { mutableStateOf(aiConfig.openAiBaseUrl) }
    var customInstructionsDraft by remember(aiConfig.customInstructions) { mutableStateOf(aiConfig.customInstructions) }
    var reasoningDraft by remember(aiConfig.reasoningEffort) { mutableStateOf(aiConfig.reasoningEffort) }
    var showKey by remember { mutableStateOf(false) }

    var providerDraft by remember(aiConfig.provider) { mutableStateOf(aiConfig.provider) }
    val draft = AiConfig(
        provider = providerDraft,
        geminiApiKey = geminiKeyDraft.trim(),
        geminiModel = geminiModelDraft.trim().ifBlank { AiConfig.DEFAULT_GEMINI_MODEL },
        openAiApiKey = openAiKeyDraft.trim(),
        openAiModel = openAiModelDraft.trim().ifBlank { AiConfig.DEFAULT_OPENAI_MODEL },
        openAiBaseUrl = openAiBaseUrlDraft.trim().ifBlank { AiConfig.DEFAULT_OPENAI_BASE_URL },
        customInstructions = customInstructionsDraft.trim(),
        reasoningEffort = reasoningDraft
    )
    SettingsSectionCard(title = stringResource(R.string.settings_section_ai)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.settings_ai_desc),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )

            // Provider Selector (Gemini | OpenAI)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiProvider.entries.forEach { provider ->
                    val selected = providerDraft == provider
                    val titleRes = when (provider) {
                        AiProvider.GEMINI -> R.string.ai_provider_gemini
                        AiProvider.OPENAI -> R.string.ai_provider_openai
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = ZeroDimens.ToolbarControl)
                            .clip(ZeroSmallShape)
                            .background(if (selected) colors.accentSubtle else colors.background)
                            .hairlineBorder(
                                shape = ZeroSmallShape,
                                color = if (selected) colors.accent else colors.hairlineBorder
                            )
                            .clickable {
                                haptics.reorderTick()
                                providerDraft = provider
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(titleRes),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) colors.accent else colors.textPrimary
                        )
                    }
                }
            }

            if (providerDraft == AiProvider.GEMINI) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WebDavInputField(
                        value = geminiKeyDraft,
                        placeholder = stringResource(R.string.settings_ai_gemini_key_placeholder),
                        isPassword = !showKey,
                        onValueChange = {
                            geminiKeyDraft = it
                        },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { showKey = !showKey }, modifier = Modifier.size(ZeroDimens.ToolbarControl)) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                WebDavInputField(
                    value = geminiModelDraft,
                    placeholder = AiConfig.DEFAULT_GEMINI_MODEL,
                    onValueChange = {
                        geminiModelDraft = it
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("gemini-2.5-flash", "gemini-2.5-pro").forEach { preset ->
                        val active = geminiModelDraft.trim() == preset
                        Box(
                            modifier = Modifier
                                .clip(ZeroSmallShape)
                                .background(if (active) colors.accentSubtle else colors.background)
                                .hairlineBorder(
                                    shape = ZeroSmallShape,
                                    color = if (active) colors.accent else colors.hairlineBorder
                                )
                                .clickable {
                                    geminiModelDraft = preset
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = preset,
                                style = tabular.dateCompact,
                                color = if (active) colors.accent else colors.textSecondary
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WebDavInputField(
                        value = openAiKeyDraft,
                        placeholder = stringResource(R.string.settings_ai_openai_key_placeholder),
                        isPassword = !showKey,
                        onValueChange = {
                            openAiKeyDraft = it
                        },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { showKey = !showKey }, modifier = Modifier.size(ZeroDimens.ToolbarControl)) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                WebDavInputField(
                    value = openAiModelDraft,
                    placeholder = AiConfig.DEFAULT_OPENAI_MODEL,
                    onValueChange = {
                        openAiModelDraft = it
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("gpt-6-luna", "gpt-4.1-mini", "gpt-4.1", "gpt-4o-mini", "gpt-4o").forEach { preset ->
                        val active = openAiModelDraft.trim() == preset
                        Box(
                            modifier = Modifier
                                .clip(ZeroSmallShape)
                                .background(if (active) colors.accentSubtle else colors.background)
                                .hairlineBorder(
                                    shape = ZeroSmallShape,
                                    color = if (active) colors.accent else colors.hairlineBorder
                                )
                                .clickable {
                                    openAiModelDraft = preset
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = preset,
                                style = tabular.dateCompact,
                                color = if (active) colors.accent else colors.textSecondary
                            )
                        }
                    }
                }
                WebDavInputField(
                    value = openAiBaseUrlDraft,
                    placeholder = AiConfig.DEFAULT_OPENAI_BASE_URL,
                    onValueChange = {
                        openAiBaseUrlDraft = it
                    }
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.settings_ai_reasoning_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiReasoningEffort.entries.forEach { effort ->
                        val selected = reasoningDraft == effort
                        val labelRes = when (effort) {
                            AiReasoningEffort.NONE -> R.string.settings_ai_reasoning_none
                            AiReasoningEffort.LOW -> R.string.settings_ai_reasoning_low
                            AiReasoningEffort.MEDIUM -> R.string.settings_ai_reasoning_medium
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = ZeroDimens.ToolbarControl)
                                .clip(ZeroSmallShape)
                                .background(if (selected) colors.accentSubtle else colors.background)
                                .hairlineBorder(
                                    shape = ZeroSmallShape,
                                    color = if (selected) colors.accent else colors.hairlineBorder
                                )
                                .clickable {
                                    haptics.reorderTick()
                                    reasoningDraft = effort
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) colors.accent else colors.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.settings_ai_custom_instructions_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp, max = 110.dp)
                        .clip(ZeroSmallShape)
                        .background(colors.background)
                        .hairlineBorder(shape = ZeroSmallShape)
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                ) {
                    if (customInstructionsDraft.isEmpty()) {
                        Text(
                            text = stringResource(R.string.settings_ai_custom_instructions_placeholder),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                    BasicTextField(
                        value = customInstructionsDraft,
                        onValueChange = {
                            customInstructionsDraft = it
                        },
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            TextButton(onClick = { onUpdateConfig(draft) }, enabled = draft != aiConfig) {
                Text(stringResource(R.string.action_save))
            }
            val isBusy = testStatus == AiTestStatus.Working
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ZeroSmallShape)
                    .background(colors.background)
                    .hairlineBorder(shape = ZeroSmallShape, color = colors.accent.copy(alpha = 0.55f))
                    .clickable(enabled = !isBusy && draft.isConfigured) {
                        haptics.reorderTick()
                        onTestConnection(draft)
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = if (draft.isConfigured) colors.accent else colors.textMuted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.settings_ai_test_btn),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (draft.isConfigured) colors.accent else colors.textMuted
                )
            }

            if (testStatus != null) {
                val (msg, isError) = when (testStatus) {
                    AiTestStatus.Working -> stringResource(R.string.ai_analyzing) to false
                    is AiTestStatus.Success -> stringResource(R.string.settings_ai_test_ok, testStatus.model) to false
                    is AiTestStatus.Error -> stringResource(R.string.settings_ai_test_err, testStatus.detail) to true
                }
                Text(
                    text = msg,
                    style = tabular.dateCompact,
                    color = if (isError) colors.priorityUrgent else colors.accent
                )
            }
        }
    }
}
