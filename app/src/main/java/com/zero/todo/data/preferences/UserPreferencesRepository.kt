package com.zero.todo.data.preferences

import android.content.Context
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.data.ai.AiConfig
import com.zero.todo.data.ai.AiProvider
import com.zero.todo.data.ai.AiReasoningEffort
import com.zero.todo.data.backup.WebDavConfig
import com.zero.todo.domain.model.AntiMisclickMode
import com.zero.todo.domain.model.AppLanguage
import com.zero.todo.domain.model.AtlasMapProvider
import com.zero.todo.domain.model.AtlasMapSettings
import com.zero.todo.domain.model.AtlasMapStyle
import com.zero.todo.domain.model.CalendarWeekStart
import com.zero.todo.domain.model.ExecuteTheme
import com.zero.todo.domain.model.FolderPathDisplayMode
import com.zero.todo.domain.model.PriorityDisplayStyle
import com.zero.todo.domain.model.TaskSortMode
import com.zero.todo.domain.model.TaskSwipeAction
import com.zero.todo.domain.model.TaskSwipeActions
import com.zero.todo.domain.model.TaskSwipeDirection
import com.zero.todo.domain.model.WorkspaceMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

data class NotificationPreferences(
    val defaultAllDayReminderMinutes: Int = 9 * 60,
    val morningBriefingEnabled: Boolean = false,
    val morningBriefingMinutes: Int = 8 * 60 + 30,
    val eveningReviewEnabled: Boolean = false,
    val eveningReviewMinutes: Int = 21 * 60
) {
    companion object {
        fun formatMinutes(totalMinutes: Int): String {
            val clamped = totalMinutes.coerceIn(0, 23 * 60 + 59)
            val h = clamped / 60
            val m = clamped % 60
            return "%02d:%02d".format(h, m)
        }
    }
}

data class SavedVaultFilterView(
    val id: String,
    val name: String,
    val filterJson: String
)

data class UserPreferences(
    val isDarkTheme: Boolean = true,
    val accent: ZeroAccent = ZeroAccent.SlateBlue,
    val antiMisclickMode: AntiMisclickMode = AntiMisclickMode.BOTH,
    val taskSwipeActions: TaskSwipeActions = TaskSwipeActions(),
    val hapticsEnabled: Boolean = true,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val taskSortMode: TaskSortMode = TaskSortMode.MANUAL,
    val workspaceMode: WorkspaceMode = WorkspaceMode.NOW,
    val executeTheme: ExecuteTheme = ExecuteTheme.MONOLITH,
    val dailyCapacityMinutes: Int = 240,
    val folderPathDisplayMode: FolderPathDisplayMode = FolderPathDisplayMode.SMART_DISAMBIGUATE,
    val priorityDisplayStyle: PriorityDisplayStyle = PriorityDisplayStyle.DOTS,
    val notifications: NotificationPreferences = NotificationPreferences(),
    val webDavConfig: WebDavConfig = WebDavConfig(),
    val aiConfig: AiConfig = AiConfig(),
    val atlasMapSettings: AtlasMapSettings = AtlasMapSettings(),
    val atlasMapDark: Boolean? = null,
    val hideCompletedTasks: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val savedVaultFilter: String? = null,
    val savedVaultFilters: List<SavedVaultFilterView> = emptyList(),
    val recentTriageFolderIds: List<String> = emptyList(),
    val calendarWeekStart: CalendarWeekStart = CalendarWeekStart.MONDAY,
    val lastActivitySeenAt: Long = 0L
)

interface UserPreferencesRepository {
    val preferences: StateFlow<UserPreferences>

    fun setDarkTheme(isDark: Boolean)
    fun setAccent(accent: ZeroAccent)
    fun setAntiMisclickMode(mode: AntiMisclickMode)
    fun setTaskSwipeAction(direction: TaskSwipeDirection, action: TaskSwipeAction)
    fun setHapticsEnabled(enabled: Boolean)
    fun setAppLanguage(language: AppLanguage)
    fun setTaskSortMode(sortMode: TaskSortMode)
    fun setWorkspaceMode(mode: WorkspaceMode)
    fun setExecuteTheme(theme: ExecuteTheme)
    fun setAtlasMapSettings(settings: AtlasMapSettings)
    fun setAtlasMapDark(isDark: Boolean?)
    fun setDailyCapacityMinutes(minutes: Int)
    fun setFolderPathDisplayMode(mode: FolderPathDisplayMode)
    fun setPriorityDisplayStyle(style: PriorityDisplayStyle)
    fun setNotificationPreferences(config: NotificationPreferences)
    fun setWebDavConfig(config: WebDavConfig)
    fun setAiConfig(config: AiConfig)
    fun readActiveFocus(): String?
    fun writeActiveFocus(checkpoint: String?)
    fun setHideCompletedTasks(hide: Boolean)
    fun setOnboardingCompleted(completed: Boolean)
    fun saveVaultFilter(filter: String)
    fun saveNamedVaultFilter(name: String, filterJson: String)
    fun deleteNamedVaultFilter(id: String)
    fun replaceSavedNamedVaultFilters(filters: List<SavedVaultFilterView>)
    fun recordTriageFolder(folderId: String)
    fun setCalendarWeekStart(weekStart: CalendarWeekStart)
    fun setLastActivitySeenAt(millis: Long)
}

@Singleton
class SharedPrefsUserPreferencesRepository @Inject constructor(
    @ApplicationContext context: Context
) : UserPreferencesRepository {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _preferences = MutableStateFlow(loadInitial())
    override val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

    override fun setDarkTheme(isDark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, isDark).apply()
        _preferences.update { it.copy(isDarkTheme = isDark) }
    }

    override fun setAccent(accent: ZeroAccent) {
        prefs.edit().putString(KEY_ACCENT, accent.name).apply()
        _preferences.update { it.copy(accent = accent) }
    }

    override fun setAntiMisclickMode(mode: AntiMisclickMode) {
        prefs.edit().putString(KEY_ANTI_MISCLICK_MODE, mode.name).apply()
        _preferences.update { it.copy(antiMisclickMode = mode) }
    }

    override fun setTaskSwipeAction(direction: TaskSwipeDirection, action: TaskSwipeAction) {
        val key = when (direction) {
            TaskSwipeDirection.LEFT -> KEY_TASK_SWIPE_LEFT
            TaskSwipeDirection.RIGHT -> KEY_TASK_SWIPE_RIGHT
        }
        prefs.edit().putString(key, action.name).apply()
        _preferences.update { it.copy(taskSwipeActions = it.taskSwipeActions.withAction(direction, action)) }
    }

    override fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, enabled).apply()
        _preferences.update { it.copy(hapticsEnabled = enabled) }
    }

    override fun setAppLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_APP_LANGUAGE, language.name).commit()
        _preferences.update { it.copy(appLanguage = language) }
    }

    override fun setTaskSortMode(sortMode: TaskSortMode) {
        prefs.edit().putString(KEY_TASK_SORT_MODE, sortMode.name).apply()
        _preferences.update { it.copy(taskSortMode = sortMode) }
    }

    override fun setWorkspaceMode(mode: WorkspaceMode) {
        prefs.edit().putString(KEY_WORKSPACE_MODE, mode.name).apply()
        _preferences.update { it.copy(workspaceMode = mode) }
    }

    override fun setExecuteTheme(theme: ExecuteTheme) {
        prefs.edit().putString(KEY_EXECUTE_THEME, theme.name).apply()
        _preferences.update { it.copy(executeTheme = theme) }
    }

    override fun setAtlasMapSettings(settings: AtlasMapSettings) {
        prefs.edit()
            .putString(KEY_ATLAS_MAP_PROVIDER, settings.provider.name)
            .putString(KEY_ATLAS_MAPBOX_STYLE, settings.mapboxStyle.name)
            .putString(KEY_ATLAS_MAPBOX_TOKEN, settings.mapboxToken)
            .putString(KEY_ATLAS_AMAP_KEY, settings.amapKey)
            .putBoolean(KEY_ATLAS_AMAP_PRIVACY_ACCEPTED, settings.amapPrivacyAccepted)
            .putBoolean(KEY_AUTO_AMAP_IN_MAINLAND, settings.autoAmapInMainland)
            .apply()
        _preferences.update { it.copy(atlasMapSettings = settings) }
    }

    override fun setAtlasMapDark(isDark: Boolean?) {
        prefs.edit().apply {
            if (isDark == null) remove(KEY_ATLAS_MAP_DARK) else putBoolean(KEY_ATLAS_MAP_DARK, isDark)
        }.apply()
        _preferences.update { it.copy(atlasMapDark = isDark) }
    }

    override fun setDailyCapacityMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(60, 720)
        prefs.edit().putInt(KEY_DAILY_CAPACITY_MINUTES, clamped).apply()
        _preferences.update { it.copy(dailyCapacityMinutes = clamped) }
    }

    override fun setFolderPathDisplayMode(mode: FolderPathDisplayMode) {
        prefs.edit().putString(KEY_FOLDER_PATH_DISPLAY_MODE, mode.name).apply()
        _preferences.update { it.copy(folderPathDisplayMode = mode) }
    }

    override fun setPriorityDisplayStyle(style: PriorityDisplayStyle) {
        prefs.edit().putString(KEY_PRIORITY_DISPLAY_STYLE, style.name).apply()
        _preferences.update { it.copy(priorityDisplayStyle = style) }
    }

    override fun setNotificationPreferences(config: NotificationPreferences) {
        val normalized = config.copy(
            defaultAllDayReminderMinutes = config.defaultAllDayReminderMinutes.coerceIn(0, 23 * 60 + 59),
            morningBriefingMinutes = config.morningBriefingMinutes.coerceIn(0, 23 * 60 + 59),
            eveningReviewMinutes = config.eveningReviewMinutes.coerceIn(0, 23 * 60 + 59)
        )
        prefs.edit()
            .putInt(KEY_NOTIF_ALL_DAY_MINUTES, normalized.defaultAllDayReminderMinutes)
            .putBoolean(KEY_NOTIF_MORNING_ENABLED, normalized.morningBriefingEnabled)
            .putInt(KEY_NOTIF_MORNING_MINUTES, normalized.morningBriefingMinutes)
            .putBoolean(KEY_NOTIF_EVENING_ENABLED, normalized.eveningReviewEnabled)
            .putInt(KEY_NOTIF_EVENING_MINUTES, normalized.eveningReviewMinutes)
            .apply()
        _preferences.update { it.copy(notifications = normalized) }
    }

    override fun setWebDavConfig(config: WebDavConfig) {
        prefs.edit()
            .putString(KEY_WEBDAV_URL, config.serverUrl)
            .putString(KEY_WEBDAV_USER, config.username)
            .putString(KEY_WEBDAV_PASS, config.password)
            .putString(KEY_WEBDAV_FILE, config.remoteFileName)
            .putInt(KEY_WEBDAV_AUTO_HOURS, config.autoBackupIntervalHours)
            .apply {
                if (config.lastAutoBackupAt != null) putLong(KEY_WEBDAV_LAST_BACKUP_AT, config.lastAutoBackupAt)
                else remove(KEY_WEBDAV_LAST_BACKUP_AT)
            }
            .apply()
        _preferences.update { it.copy(webDavConfig = config) }
    }

    override fun setAiConfig(config: AiConfig) {
        prefs.edit()
            .putString(KEY_AI_PROVIDER, config.provider.name)
            .putString(KEY_AI_GEMINI_KEY, config.geminiApiKey)
            .putString(KEY_AI_GEMINI_MODEL, config.geminiModel)
            .putString(KEY_AI_OPENAI_KEY, config.openAiApiKey)
            .putString(KEY_AI_OPENAI_MODEL, config.openAiModel)
            .putString(KEY_AI_OPENAI_BASE_URL, config.openAiBaseUrl)
            .putString(KEY_AI_CUSTOM_INSTRUCTIONS, config.customInstructions)
            .putString(KEY_AI_REASONING_EFFORT, config.reasoningEffort.name)
            .apply()
        _preferences.update { it.copy(aiConfig = config) }
    }

    override fun readActiveFocus(): String? = prefs.getString(KEY_ACTIVE_FOCUS, null)

    override fun writeActiveFocus(checkpoint: String?) {
        prefs.edit().putString(KEY_ACTIVE_FOCUS, checkpoint).apply()
    }

    override fun setHideCompletedTasks(hide: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_COMPLETED_TASKS, hide).apply()
        _preferences.update { it.copy(hideCompletedTasks = hide) }
    }

    override fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
        _preferences.update { it.copy(onboardingCompleted = completed) }
    }

    override fun saveVaultFilter(filter: String) {
        saveNamedVaultFilter("", filter)
    }

    override fun saveNamedVaultFilter(name: String, filterJson: String) {
        val updated = upsertSavedFilterView(_preferences.value.savedVaultFilters, name, filterJson)
        val legacyTop = updated.firstOrNull()?.filterJson
        prefs.edit()
            .putString(KEY_SAVED_VAULT_FILTER, legacyTop)
            .putString(KEY_SAVED_VAULT_FILTERS, encodeSavedFilterViews(updated))
            .apply()
        _preferences.update { it.copy(savedVaultFilter = legacyTop, savedVaultFilters = updated) }
    }

    override fun deleteNamedVaultFilter(id: String) {
        val updated = _preferences.value.savedVaultFilters.filterNot { it.id == id }
        val legacyTop = updated.firstOrNull()?.filterJson
        prefs.edit()
            .apply {
                if (legacyTop == null) remove(KEY_SAVED_VAULT_FILTER) else putString(KEY_SAVED_VAULT_FILTER, legacyTop)
                putString(KEY_SAVED_VAULT_FILTERS, encodeSavedFilterViews(updated))
            }
            .apply()
        _preferences.update { it.copy(savedVaultFilter = legacyTop, savedVaultFilters = updated) }
    }

    override fun replaceSavedNamedVaultFilters(filters: List<SavedVaultFilterView>) {
        val trimmed = filters.take(12)
        val legacyTop = trimmed.firstOrNull()?.filterJson
        prefs.edit()
            .apply {
                if (legacyTop == null) remove(KEY_SAVED_VAULT_FILTER) else putString(KEY_SAVED_VAULT_FILTER, legacyTop)
                putString(KEY_SAVED_VAULT_FILTERS, encodeSavedFilterViews(trimmed))
            }
            .apply()
        _preferences.update { it.copy(savedVaultFilter = legacyTop, savedVaultFilters = trimmed) }
    }

    override fun recordTriageFolder(folderId: String) {
        val updated = rememberTriageFolder(_preferences.value.recentTriageFolderIds, folderId)
        prefs.edit().putString(KEY_RECENT_TRIAGE_FOLDERS, org.json.JSONArray(updated).toString()).apply()
        _preferences.update { it.copy(recentTriageFolderIds = updated) }
    }

    override fun setCalendarWeekStart(weekStart: CalendarWeekStart) {
        prefs.edit().putString(KEY_CALENDAR_WEEK_START, weekStart.name).apply()
        _preferences.update { it.copy(calendarWeekStart = weekStart) }
    }

    override fun setLastActivitySeenAt(millis: Long) {
        prefs.edit().putLong(KEY_LAST_ACTIVITY_SEEN_AT, millis).apply()
        _preferences.update { it.copy(lastActivitySeenAt = millis) }
    }

    private fun loadInitial(): UserPreferences {
        val isDark = prefs.getBoolean(KEY_DARK_THEME, true)
        val accentName = prefs.getString(KEY_ACCENT, ZeroAccent.SlateBlue.name)
        val accent = ZeroAccent.fromStorage(accentName)
        val antiMisclickMode = AntiMisclickMode.fromStorage(
            prefs.getString(KEY_ANTI_MISCLICK_MODE, AntiMisclickMode.BOTH.name)
        )
        val hapticsEnabled = prefs.getBoolean(KEY_HAPTICS_ENABLED, true)
        val appLanguage = AppLanguage.fromStorage(
            prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.name)
        )
        val sortMode = TaskSortMode.fromStorage(
            prefs.getString(KEY_TASK_SORT_MODE, TaskSortMode.MANUAL.name)
        )
        val workspaceMode = WorkspaceMode.fromStorage(
            prefs.getString(KEY_WORKSPACE_MODE, WorkspaceMode.NOW.name)
        )
        val executeTheme = ExecuteTheme.fromStorage(
            prefs.getString(KEY_EXECUTE_THEME, ExecuteTheme.MONOLITH.name)
        )
        val dailyCapacityMinutes = prefs.getInt(KEY_DAILY_CAPACITY_MINUTES, 240).coerceIn(60, 720)
        val folderPathDisplayMode = FolderPathDisplayMode.fromStorage(
            prefs.getString(KEY_FOLDER_PATH_DISPLAY_MODE, FolderPathDisplayMode.SMART_DISAMBIGUATE.name)
        )
        val priorityDisplayStyle = PriorityDisplayStyle.fromStorage(
            prefs.getString(KEY_PRIORITY_DISPLAY_STYLE, PriorityDisplayStyle.DOTS.name)
        )
        val notifications = NotificationPreferences(
            defaultAllDayReminderMinutes = prefs.getInt(KEY_NOTIF_ALL_DAY_MINUTES, 9 * 60).coerceIn(0, 23 * 60 + 59),
            morningBriefingEnabled = prefs.getBoolean(KEY_NOTIF_MORNING_ENABLED, false),
            morningBriefingMinutes = prefs.getInt(KEY_NOTIF_MORNING_MINUTES, 8 * 60 + 30).coerceIn(0, 23 * 60 + 59),
            eveningReviewEnabled = prefs.getBoolean(KEY_NOTIF_EVENING_ENABLED, false),
            eveningReviewMinutes = prefs.getInt(KEY_NOTIF_EVENING_MINUTES, 21 * 60).coerceIn(0, 23 * 60 + 59)
        )
        val webDavConfig = WebDavConfig(
            serverUrl = prefs.getString(KEY_WEBDAV_URL, "").orEmpty(),
            username = prefs.getString(KEY_WEBDAV_USER, "").orEmpty(),
            password = prefs.getString(KEY_WEBDAV_PASS, "").orEmpty(),
            remoteFileName = prefs.getString(KEY_WEBDAV_FILE, WebDavConfig.DEFAULT_REMOTE_FILE)
                .orEmpty()
                .ifBlank { WebDavConfig.DEFAULT_REMOTE_FILE },
            autoBackupIntervalHours = prefs.getInt(KEY_WEBDAV_AUTO_HOURS, 0),
            lastAutoBackupAt = prefs.getLong(KEY_WEBDAV_LAST_BACKUP_AT, -1L).takeIf { it > 0L }
        )
        val aiConfig = AiConfig(
            provider = AiProvider.fromStorage(prefs.getString(KEY_AI_PROVIDER, AiProvider.GEMINI.name)),
            geminiApiKey = prefs.getString(KEY_AI_GEMINI_KEY, "").orEmpty(),
            geminiModel = prefs.getString(KEY_AI_GEMINI_MODEL, AiConfig.DEFAULT_GEMINI_MODEL)
                .orEmpty()
                .ifBlank { AiConfig.DEFAULT_GEMINI_MODEL },
            openAiApiKey = prefs.getString(KEY_AI_OPENAI_KEY, "").orEmpty(),
            openAiModel = prefs.getString(KEY_AI_OPENAI_MODEL, AiConfig.DEFAULT_OPENAI_MODEL)
                .orEmpty()
                .ifBlank { AiConfig.DEFAULT_OPENAI_MODEL },
            openAiBaseUrl = prefs.getString(KEY_AI_OPENAI_BASE_URL, AiConfig.DEFAULT_OPENAI_BASE_URL)
                .orEmpty()
                .ifBlank { AiConfig.DEFAULT_OPENAI_BASE_URL },
            customInstructions = prefs.getString(KEY_AI_CUSTOM_INSTRUCTIONS, "").orEmpty(),
            reasoningEffort = AiReasoningEffort.fromStorage(
                prefs.getString(KEY_AI_REASONING_EFFORT, AiReasoningEffort.NONE.name)
            )
        )
        return UserPreferences(
            isDarkTheme = isDark,
            accent = accent,
            antiMisclickMode = antiMisclickMode,
            taskSwipeActions = TaskSwipeActions(
                left = TaskSwipeAction.fromStorage(prefs.getString(KEY_TASK_SWIPE_LEFT, null)),
                right = TaskSwipeAction.fromStorage(prefs.getString(KEY_TASK_SWIPE_RIGHT, null))
            ),
            hapticsEnabled = hapticsEnabled,
            appLanguage = appLanguage,
            taskSortMode = sortMode,
            workspaceMode = workspaceMode,
            executeTheme = executeTheme,
            dailyCapacityMinutes = dailyCapacityMinutes,
            folderPathDisplayMode = folderPathDisplayMode,
            priorityDisplayStyle = priorityDisplayStyle,
            notifications = notifications,
            webDavConfig = webDavConfig,
            aiConfig = aiConfig,
            hideCompletedTasks = prefs.getBoolean(KEY_HIDE_COMPLETED_TASKS, true),
            onboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false),
            savedVaultFilter = prefs.getString(KEY_SAVED_VAULT_FILTER, null),
            savedVaultFilters = decodeSavedFilterViews(
                rawArray = prefs.getString(KEY_SAVED_VAULT_FILTERS, null),
                legacySingle = prefs.getString(KEY_SAVED_VAULT_FILTER, null)
            ),
            recentTriageFolderIds = runCatching {
                val array = org.json.JSONArray(prefs.getString(KEY_RECENT_TRIAGE_FOLDERS, "[]"))
                (0 until array.length()).map { array.getString(it) }.distinct().take(6)
            }.getOrDefault(emptyList()),
            atlasMapSettings = AtlasMapSettings(
                provider = AtlasMapProvider.entries.firstOrNull {
                    it.name == prefs.getString(KEY_ATLAS_MAP_PROVIDER, null)
                } ?: AtlasMapProvider.GOOGLE_MAPS,
                mapboxStyle = AtlasMapStyle.entries.firstOrNull {
                    it.name == prefs.getString(KEY_ATLAS_MAPBOX_STYLE, null)
                } ?: AtlasMapStyle.STANDARD,
                mapboxToken = prefs.getString(KEY_ATLAS_MAPBOX_TOKEN, null).orEmpty(),
                amapKey = prefs.getString(KEY_ATLAS_AMAP_KEY, null).orEmpty(),
                amapPrivacyAccepted = prefs.getBoolean(KEY_ATLAS_AMAP_PRIVACY_ACCEPTED, false),
                autoAmapInMainland = prefs.getBoolean(KEY_AUTO_AMAP_IN_MAINLAND, true)
            ),
            atlasMapDark = if (prefs.contains(KEY_ATLAS_MAP_DARK)) {
                prefs.getBoolean(KEY_ATLAS_MAP_DARK, isDark)
            } else {
                null
            },
            calendarWeekStart = CalendarWeekStart.fromStorage(
                prefs.getString(KEY_CALENDAR_WEEK_START, CalendarWeekStart.MONDAY.name)
            ),
            lastActivitySeenAt = prefs.getLong(KEY_LAST_ACTIVITY_SEEN_AT, 0L)
        )
    }

    companion object {
        const val PREFS_NAME = "zero_user_preferences"
        private const val KEY_DARK_THEME = "is_dark_theme"
        private const val KEY_ATLAS_MAP_DARK = "atlas_map_dark"
        private const val KEY_ACCENT = "accent"
        private const val KEY_ANTI_MISCLICK_MODE = "anti_misclick_mode"
        private const val KEY_TASK_SWIPE_LEFT = "task_swipe_left"
        private const val KEY_TASK_SWIPE_RIGHT = "task_swipe_right"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
        const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_TASK_SORT_MODE = "task_sort_mode"
        private const val KEY_WORKSPACE_MODE = "workspace_mode"
        private const val KEY_EXECUTE_THEME = "execute_theme"
        private const val KEY_ATLAS_MAP_PROVIDER = "atlas_map_provider"
        private const val KEY_ATLAS_MAPBOX_STYLE = "atlas_mapbox_style"
        private const val KEY_ATLAS_MAPBOX_TOKEN = "atlas_mapbox_token"
        private const val KEY_ATLAS_AMAP_KEY = "atlas_amap_key"
        private const val KEY_ATLAS_AMAP_PRIVACY_ACCEPTED = "atlas_amap_privacy_accepted"
        private const val KEY_AUTO_AMAP_IN_MAINLAND = "map_auto_amap_in_mainland"
        private const val KEY_DAILY_CAPACITY_MINUTES = "daily_capacity_minutes"
        private const val KEY_FOLDER_PATH_DISPLAY_MODE = "folder_path_display_mode"
        private const val KEY_PRIORITY_DISPLAY_STYLE = "priority_display_style"
        private const val KEY_NOTIF_ALL_DAY_MINUTES = "notif_all_day_minutes"
        private const val KEY_NOTIF_MORNING_ENABLED = "notif_morning_enabled"
        private const val KEY_NOTIF_MORNING_MINUTES = "notif_morning_minutes"
        private const val KEY_NOTIF_EVENING_ENABLED = "notif_evening_enabled"
        private const val KEY_NOTIF_EVENING_MINUTES = "notif_evening_minutes"
        private const val KEY_WEBDAV_URL = "webdav_url"
        private const val KEY_WEBDAV_USER = "webdav_user"
        private const val KEY_WEBDAV_PASS = "webdav_pass"
        private const val KEY_WEBDAV_FILE = "webdav_file"
        private const val KEY_WEBDAV_AUTO_HOURS = "webdav_auto_hours"
        private const val KEY_WEBDAV_LAST_BACKUP_AT = "webdav_last_backup_at"
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_AI_GEMINI_KEY = "ai_gemini_key"
        private const val KEY_AI_GEMINI_MODEL = "ai_gemini_model"
        private const val KEY_AI_OPENAI_KEY = "ai_openai_key"
        private const val KEY_AI_OPENAI_MODEL = "ai_openai_model"
        private const val KEY_AI_OPENAI_BASE_URL = "ai_openai_base_url"
        private const val KEY_AI_CUSTOM_INSTRUCTIONS = "ai_custom_instructions"
        private const val KEY_HIDE_COMPLETED_TASKS = "hide_completed_tasks"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_SAVED_VAULT_FILTER = "saved_vault_filter"
        private const val KEY_SAVED_VAULT_FILTERS = "saved_vault_filters"
        private const val KEY_RECENT_TRIAGE_FOLDERS = "recent_triage_folders"
        private const val KEY_ACTIVE_FOCUS = "active_focus"
        private const val KEY_AI_REASONING_EFFORT = "ai_reasoning_effort"
        private const val KEY_CALENDAR_WEEK_START = "calendar_week_start"
        private const val KEY_LAST_ACTIVITY_SEEN_AT = "last_activity_seen_at"
    }
}

private fun upsertSavedFilterView(
    existing: List<SavedVaultFilterView>,
    rawName: String,
    filterJson: String
): List<SavedVaultFilterView> {
    val cleanName = rawName.trim().take(48)
    val entry = if (cleanName.isEmpty()) {
        SavedVaultFilterView(id = "legacy", name = "", filterJson = filterJson)
    } else {
        val reusedId = existing.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }?.id
            ?: java.util.UUID.randomUUID().toString()
        SavedVaultFilterView(id = reusedId, name = cleanName, filterJson = filterJson)
    }
    return (listOf(entry) + existing.filterNot {
        it.id == entry.id || (cleanName.isNotEmpty() && it.name.equals(cleanName, ignoreCase = true))
    }).take(12)
}

private fun encodeSavedFilterViews(views: List<SavedVaultFilterView>): String =
    org.json.JSONArray().apply {
        views.forEach { view ->
            put(
                org.json.JSONObject()
                    .put("id", view.id)
                    .put("name", view.name)
                    .put("filter", view.filterJson)
            )
        }
    }.toString()

private fun decodeSavedFilterViews(rawArray: String?, legacySingle: String?): List<SavedVaultFilterView> {
    if (rawArray != null) {
        val parsed = runCatching {
            val array = org.json.JSONArray(rawArray)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                val id = obj.optString("id").ifBlank { "view_$index" }
                val filter = obj.optString("filter").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SavedVaultFilterView(id = id, name = obj.optString("name"), filterJson = filter)
            }
        }.getOrNull()
        if (parsed != null) return parsed
    }
    return if (!legacySingle.isNullOrBlank()) {
        listOf(SavedVaultFilterView(id = "legacy", name = "", filterJson = legacySingle))
    } else {
        emptyList()
    }
}

private fun rememberTriageFolder(previous: List<String>, folderId: String): List<String> =
    (listOf(folderId) + previous.filterNot { it == folderId }).take(6)

class InMemoryUserPreferencesRepository(
    initial: UserPreferences = UserPreferences()
) : UserPreferencesRepository {
    private val _preferences = MutableStateFlow(initial)
    override val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

    private var activeFocus: String? = null

    override fun readActiveFocus(): String? = activeFocus

    override fun writeActiveFocus(checkpoint: String?) {
        activeFocus = checkpoint
    }

    override fun setHideCompletedTasks(hide: Boolean) {
        _preferences.update { it.copy(hideCompletedTasks = hide) }
    }

    override fun setOnboardingCompleted(completed: Boolean) {
        _preferences.update { it.copy(onboardingCompleted = completed) }
    }

    override fun saveVaultFilter(filter: String) {
        saveNamedVaultFilter("", filter)
    }

    override fun saveNamedVaultFilter(name: String, filterJson: String) {
        _preferences.update { prefs ->
            val updated = upsertSavedFilterView(prefs.savedVaultFilters, name, filterJson)
            prefs.copy(savedVaultFilter = updated.firstOrNull()?.filterJson, savedVaultFilters = updated)
        }
    }

    override fun deleteNamedVaultFilter(id: String) {
        _preferences.update { prefs ->
            val updated = prefs.savedVaultFilters.filterNot { it.id == id }
            prefs.copy(savedVaultFilter = updated.firstOrNull()?.filterJson, savedVaultFilters = updated)
        }
    }

    override fun replaceSavedNamedVaultFilters(filters: List<SavedVaultFilterView>) {
        val trimmed = filters.take(12)
        _preferences.update {
            it.copy(savedVaultFilter = trimmed.firstOrNull()?.filterJson, savedVaultFilters = trimmed)
        }
    }

    override fun recordTriageFolder(folderId: String) {
        _preferences.update { it.copy(recentTriageFolderIds = rememberTriageFolder(it.recentTriageFolderIds, folderId)) }
    }

    override fun setCalendarWeekStart(weekStart: CalendarWeekStart) {
        _preferences.update { it.copy(calendarWeekStart = weekStart) }
    }

    override fun setLastActivitySeenAt(millis: Long) {
        _preferences.update { it.copy(lastActivitySeenAt = millis) }
    }

    override fun setDarkTheme(isDark: Boolean) {
        _preferences.update { it.copy(isDarkTheme = isDark) }
    }

    override fun setAccent(accent: ZeroAccent) {
        _preferences.update { it.copy(accent = accent) }
    }

    override fun setAntiMisclickMode(mode: AntiMisclickMode) {
        _preferences.update { it.copy(antiMisclickMode = mode) }
    }

    override fun setTaskSwipeAction(direction: TaskSwipeDirection, action: TaskSwipeAction) {
        _preferences.update { it.copy(taskSwipeActions = it.taskSwipeActions.withAction(direction, action)) }
    }

    override fun setHapticsEnabled(enabled: Boolean) {
        _preferences.update { it.copy(hapticsEnabled = enabled) }
    }

    override fun setAppLanguage(language: AppLanguage) {
        _preferences.update { it.copy(appLanguage = language) }
    }

    override fun setTaskSortMode(sortMode: TaskSortMode) {
        _preferences.update { it.copy(taskSortMode = sortMode) }
    }

    override fun setWorkspaceMode(mode: WorkspaceMode) {
        _preferences.update { it.copy(workspaceMode = mode) }
    }

    override fun setExecuteTheme(theme: ExecuteTheme) {
        _preferences.update { it.copy(executeTheme = theme) }
    }

    override fun setAtlasMapSettings(settings: AtlasMapSettings) {
        _preferences.update { it.copy(atlasMapSettings = settings) }
    }

    override fun setAtlasMapDark(isDark: Boolean?) {
        _preferences.update { it.copy(atlasMapDark = isDark) }
    }

    override fun setDailyCapacityMinutes(minutes: Int) {
        _preferences.update { it.copy(dailyCapacityMinutes = minutes.coerceIn(60, 720)) }
    }

    override fun setFolderPathDisplayMode(mode: FolderPathDisplayMode) {
        _preferences.update { it.copy(folderPathDisplayMode = mode) }
    }

    override fun setPriorityDisplayStyle(style: PriorityDisplayStyle) {
        _preferences.update { it.copy(priorityDisplayStyle = style) }
    }

    override fun setNotificationPreferences(config: NotificationPreferences) {
        _preferences.update { it.copy(notifications = config) }
    }

    override fun setWebDavConfig(config: WebDavConfig) {
        _preferences.update { it.copy(webDavConfig = config) }
    }

    override fun setAiConfig(config: AiConfig) {
        _preferences.update { it.copy(aiConfig = config) }
    }
}
