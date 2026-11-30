package com.zero.todo.widget

import androidx.room.invalidationTrackerFlow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.ExistingWorkPolicy
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.glance.currentState
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.state.updateAppWidgetState
import com.zero.todo.data.repository.CompletionReceipt
import kotlinx.coroutines.delay
import org.json.JSONObject
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.GlanceId
import androidx.glance.LocalSize
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.zero.todo.MainActivity
import com.zero.todo.R
import com.zero.todo.core.notification.syncTaskReminder
import com.zero.todo.data.local.entity.TaskEntity
import com.zero.todo.data.repository.toDomain
import com.zero.todo.domain.model.FolderPathFormatter
import java.time.LocalDate

internal val WIDGET_CONFIG_REVISION = intPreferencesKey("config_revision")
private val PARAM_TASK_ID = ActionParameters.Key<String>("zero_widget_task_id")

private val PARAM_WORKSPACE = ActionParameters.Key<String>("workspace")
private val UNDO_WORKSPACE = stringPreferencesKey("completion_workspace")
private val UNDO_STATE = stringPreferencesKey("pending_completion")
private val PARAM_COMPLETION = ActionParameters.Key<String>("completion_receipt")
private const val UNDO_MILLIS = 10_000L

internal fun CompletionReceipt.encode(): String = JSONObject().apply {
    put("task", taskId)
    put("at", completedAt)
    put("root", spawnedRootId)
    put("copies", JSONObject(spawnedVersions))
    put("tags", JSONObject().also { tags -> spawnedTags.forEach { (id, ids) -> tags.put(id, JSONArray(ids.toList())) } })
}.toString()

internal fun completionReceipt(raw: String?): CompletionReceipt? = raw?.let {
    runCatching {
        val json = JSONObject(it)
        val copies = json.getJSONObject("copies")
        CompletionReceipt(json.getString("task"), json.getLong("at"), json.optString("root").takeIf(String::isNotEmpty),
            copies.keys().asSequence().associateWith(copies::getLong),
            copies.keys().asSequence().associateWith { id ->
                val ids = json.getJSONObject("tags").getJSONArray(id)
                (0 until ids.length()).mapTo(hashSetOf(), ids::getString)
            })
    }.getOrNull()
}

class TodayTasksWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val manager = GlanceAppWidgetManager(context)
        val appWidgetId = runCatching { manager.getAppWidgetId(id) }
            .getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)

        val entryPoint = ZeroWidgetUpdater.entryPoint(context)
        val db = entryPoint.database()
        val initial = db.widgetWorkspace()

        provideContent {
            val state = currentState<Preferences>()
            val config = remember(state[WIDGET_CONFIG_REVISION]) {
                WidgetConfigStore.load(context, appWidgetId, defaultScope = WidgetFilterScope.TODAY)
            }
            val locContext = localizedWidgetContext(context)
            val (appDark, appAccent) = readAppThemePrefs(context)
            val palette = resolveWidgetPalette(config, appDark, appAccent)
            val workspace by remember(db) {
                db.invalidationTrackerFlow("tasks", "task_tag_cross_ref", "folders", "tags", "cloud_state")
                    .map { db.widgetWorkspace() }
            }.collectAsState(initial)
            if (workspace.id == GUEST_WORKSPACE) {
                val signIn = Intent(context, MainActivity::class.java)
                Box(GlanceModifier.fillMaxSize().background(palette.background).cornerRadius(16.dp)
                    .clickable(actionStartActivity(signIn)).padding(8.dp), contentAlignment = Alignment.Center) {
                    Text(locContext.getString(R.string.cloud_welcome),
                        style = TextStyle(color = ColorProvider(palette.textPrimary), fontSize = 15.sp))
                }
                return@provideContent
            }
            val folders = workspace.folders
            val tags = workspace.tags
            val tagPaths = WidgetTaskQueryEngine.buildTagPathMap(tags)
            val pathMode = entryPoint.userPreferencesRepository().preferences.value.folderPathDisplayMode
            val folderIndex = FolderPathFormatter.buildIndex(folders.map { it.toDomain() })

            val headerTitle = resolveWidgetHeaderTitle(
                locContext = locContext,
                config = config,
                folderName = config.folderId?.let { fid ->
                    folderIndex.badgeFor(fid, pathMode)?.fullText
                        ?: folders.firstOrNull { it.id == fid }?.name
                },
                tagName = config.tagId?.let { tid -> tagPaths[tid] ?: tags.firstOrNull { it.id == tid }?.name }
            )
            val rawUndo = state[UNDO_STATE]?.takeIf { state[UNDO_WORKSPACE] == workspace.id }
            val receipt = remember(rawUndo) { completionReceipt(rawUndo) }
            var showUndo by remember(rawUndo) { mutableStateOf(receipt != null && System.currentTimeMillis() < receipt.completedAt + UNDO_MILLIS) }
            LaunchedEffect(rawUndo) {
                if (receipt != null) {
                    delay((receipt.completedAt + UNDO_MILLIS - System.currentTimeMillis()).coerceAtLeast(0L))
                    showUndo = false
                    updateAppWidgetState(context, id) { prefs -> if (prefs[UNDO_STATE] == rawUndo) prefs.remove(UNDO_STATE) }
                }
            }
            val filteredTasks = WidgetTaskQueryEngine.filterTasks(
                allTasks = workspace.tasks,
                allFolders = folders,
                config = config,
                today = LocalDate.now(),
                allTags = tags
            )
            ZeroTasksWidgetContent(
                context = locContext,
                appWidgetId = appWidgetId,
                config = config,
                palette = palette,
                headerTitle = headerTitle,
                undoToken = receipt?.key?.takeIf { showUndo },
                tasks = filteredTasks,
                workspaceId = workspace.id
            )
        }
    }
}

internal fun resolveWidgetHeaderTitle(
    locContext: Context,
    config: ZeroWidgetConfig,
    folderName: String?,
    tagName: String?
): String = when (config.filterScope) {
    WidgetFilterScope.TODAY -> locContext.getString(R.string.widget_header_today)
    WidgetFilterScope.INBOX -> locContext.getString(R.string.widget_header_inbox)
    WidgetFilterScope.NEXT_7_DAYS -> locContext.getString(R.string.widget_header_next7)
    WidgetFilterScope.HIGH_PRIORITY -> locContext.getString(R.string.widget_header_priority)
    WidgetFilterScope.ALL_ACTIVE -> locContext.getString(R.string.widget_header_all)
    WidgetFilterScope.FOLDER -> folderName?.takeIf { it.isNotBlank() }
        ?: locContext.getString(R.string.widget_header_folder_fallback)
    WidgetFilterScope.TAG -> tagName?.takeIf { it.isNotBlank() }?.let { "#$it" }
        ?: locContext.getString(R.string.widget_header_tag_fallback)
}

@Composable
internal fun ZeroTasksWidgetContent(
    context: Context,
    appWidgetId: Int,
    config: ZeroWidgetConfig,
    palette: WidgetVisualPalette,
    headerTitle: String,
    undoToken: String?,
    tasks: List<TaskEntity>,
    workspaceId: String = GUEST_WORKSPACE
) {
    val destinationKey = WidgetTaskQueryEngine.destinationStorageKey(config)
    val openListIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        data = Uri.parse("zero://widget-open/$appWidgetId")
        putExtra(ZeroWidgetIntents.EXTRA_DESTINATION_KEY, destinationKey)
    }
    val quickCaptureIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        data = Uri.parse("zero://widget-capture/$appWidgetId")
        putExtra(ZeroWidgetIntents.EXTRA_DESTINATION_KEY, destinationKey)
        putExtra(ZeroWidgetIntents.EXTRA_LAUNCH_QUICK_INPUT, true)
    }
    val configureIntent = Intent(context, WidgetConfigActivity::class.java).apply {
        action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        data = Uri.parse("zero://widget-config/$appWidgetId")
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        putExtra(WidgetConfigActivity.EXTRA_IS_QUICK_CAPTURE, false)
    }

    val state = currentState<Preferences>()
    val size = LocalSize.current
    val weekOverview = config.viewMode.isCalendar && state[CALENDAR_DAY_OPEN] != true && !showWidgetMonth(config.viewMode, size)
    val page = state[TASK_PAGE] ?: 0
    val activeIncompleteCount = tasks.count { !it.isCompleted }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(palette.background)
            .cornerRadius(16.dp)
            .padding(horizontal = if (weekOverview) 2.dp else 8.dp, vertical = 4.dp)
    ) {
        // Header Row
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (weekOverview) {
                WeekNavigation(context, palette, GlanceModifier.defaultWeight(), actionStartActivity(openListIntent), headerTitle)
            }
            if (!weekOverview || size.width >= 390.dp) {
                Row(
                    modifier = (if (weekOverview) GlanceModifier.width(84.dp) else GlanceModifier.defaultWeight())
                        .clickable(actionStartActivity(openListIntent)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(7.dp)
                            .background(palette.accent)
                            .cornerRadius(4.dp)
                    ) {}
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = headerTitle,
                        maxLines = 1,
                        style = TextStyle(
                            color = ColorProvider(palette.textPrimary),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    if (!config.viewMode.isCalendar) {
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            text = activeIncompleteCount.toString().padStart(2, '0'),
                            style = TextStyle(
                                color = ColorProvider(palette.accent),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.width(8.dp))
            }

            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                Box(
                    modifier = GlanceModifier
                        .size(44.dp)
                        .background(palette.surfaceElevated)
                        .cornerRadius(22.dp)
                        .clickable(actionStartActivity(configureIntent)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_tune),
                        contentDescription = context.getString(R.string.widget_cd_configure),
                        colorFilter = ColorFilter.tint(ColorProvider(palette.textSecondary)),
                        modifier = GlanceModifier.size(14.dp)
                    )
                }
                Spacer(modifier = GlanceModifier.width(if (weekOverview) 0.dp else 6.dp))
            }

            Box(
                modifier = GlanceModifier
                    .size(44.dp)
                    .background(palette.surfaceElevated)
                    .cornerRadius(22.dp)
                    .semantics { contentDescription = context.getString(R.string.widget_quick_capture_label) }
                    .clickable(actionStartActivity(quickCaptureIntent)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+",
                    style = TextStyle(
                        color = ColorProvider(palette.accent),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
            }
        }

        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.hairline)
        ) {}
        Spacer(modifier = GlanceModifier.height(2.dp))

        if (undoToken != null) {
            Text(text = context.getString(R.string.widget_undo_completion),
                style = TextStyle(color = ColorProvider(palette.accent), fontSize = 14.sp),
                modifier = GlanceModifier.fillMaxWidth().clickable(actionRunCallback<UndoWidgetCompletion>(
                    actionParametersOf(PARAM_COMPLETION to undoToken, PARAM_WORKSPACE to workspaceId))).padding(vertical = 10.dp))
        }
        if (config.viewMode.isCalendar) {
            WidgetCalendarBody(context, config.viewMode, palette, destinationKey, tasks, workspaceId, undoToken != null)
        } else if (tasks.isEmpty()) {
            val emptyText = if (config.filterScope == WidgetFilterScope.TODAY) {
                context.getString(R.string.widget_today_empty)
            } else {
                context.getString(R.string.widget_empty_filtered)
            }
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(actionStartActivity(quickCaptureIntent)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "00",
                        style = TextStyle(
                            color = ColorProvider(palette.textMuted),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        text = emptyText,
                        style = TextStyle(
                            color = ColorProvider(palette.textSecondary),
                            fontSize = 11.sp
                        )
                    )
                }
            }
        } else if (config.viewMode == WidgetViewMode.FOCUS_NOW) {
            WidgetFocusNowBody(context, destinationKey, openListIntent, palette, tasks, page, workspaceId)
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                taskPages(tasks, page, context, palette, key = { widgetRowId(it.id) }) { task ->
                    WidgetTaskRow(context, destinationKey, palette, task, workspaceId,
                        compact = config.viewMode == WidgetViewMode.COMPACT)
                }
            }
        }
    }
}

private fun openWidgetTask(context: Context, destinationKey: String, taskId: String) =
    Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        data = Uri.Builder().scheme("zero").authority("widget-task").appendPath(destinationKey).appendPath(taskId).build()
        putExtra(ZeroWidgetIntents.EXTRA_DESTINATION_KEY, destinationKey)
        putExtra(ZeroWidgetIntents.EXTRA_TASK_ID, taskId)
    }

@Composable
private fun WidgetFocusNowBody(
    context: Context,
    destinationKey: String,
    openListIntent: Intent,
    palette: WidgetVisualPalette,
    tasks: List<TaskEntity>,
    page: Int,
    workspaceId: String
) {
    val hero = tasks.first()
    val heroIntent = openWidgetTask(context, destinationKey, hero.id)
    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        item(itemId = widgetRowId(hero.id)) {
            // Hero Spotlight Card
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(palette.cardSurface)
                    .cornerRadius(12.dp)
                    .padding(12.dp)
            ) {
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(actionStartActivity(heroIntent)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(8.dp)
                            .background(priorityColorFor(hero, palette))
                            .cornerRadius(4.dp)
                    ) {}
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = hero.title,
                        maxLines = 2,
                        style = TextStyle(
                            color = ColorProvider(if (hero.isCompleted) palette.textMuted else palette.textPrimary),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                }

                val subMeta = hero.firstStep?.takeIf { it.isNotBlank() } ?: formatTaskMeta(context, hero)
                if (subMeta != null) {
                    Spacer(modifier = GlanceModifier.height(6.dp))
                    Text(
                        text = subMeta,
                        maxLines = 1,
                        style = TextStyle(
                            color = ColorProvider(palette.textSecondary),
                            fontSize = 11.sp
                        )
                    )
                }

                if (!hero.isCompleted) {
                    Spacer(modifier = GlanceModifier.height(10.dp))
                    Box(
                        modifier = GlanceModifier
                            .background(palette.accent)
                            .cornerRadius(8.dp)
                            .clickable(
                                actionRunCallback<CompleteTaskWidgetAction>(
                                    actionParametersOf(PARAM_TASK_ID to hero.id, PARAM_WORKSPACE to workspaceId)
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = context.getString(R.string.widget_focus_done),
                            style = TextStyle(
                                color = ColorProvider(palette.onAccent),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }
            }
        }
        if (tasks.size > 1) {
            item {
                Text(context.getString(R.string.widget_up_next),
                    modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity(openListIntent)).padding(6.dp),
                    style = TextStyle(color = ColorProvider(palette.textMuted), fontSize = 11.sp))
            }
            taskPages(tasks.drop(1), page, context, palette, key = { widgetRowId(it.id) }) { task ->
                WidgetTaskRow(context, destinationKey, palette, task, workspaceId, compact = true)
            }
        }
    }
}

@Composable
internal fun WidgetTaskRow(
    context: Context,
    destinationKey: String,
    palette: WidgetVisualPalette,
    task: TaskEntity,
    workspaceId: String,
    compact: Boolean = false,
    scheduleLabel: String? = null
) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = if (compact) 0.dp else 2.dp)
        .background(if (compact) palette.background else palette.cardSurface).cornerRadius(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val checkAction = if (task.isCompleted) GlanceModifier else GlanceModifier.clickable(
            actionRunCallback<CompleteTaskWidgetAction>(actionParametersOf(PARAM_TASK_ID to task.id, PARAM_WORKSPACE to workspaceId))
        )
        Box(modifier = GlanceModifier.size(44.dp).then(checkAction).semantics {
            contentDescription = if (task.isCompleted) context.getString(R.string.action_completed)
                else context.getString(R.string.widget_mark_done, task.title)
        }, contentAlignment = Alignment.Center) {
            Box(modifier = GlanceModifier.size(if (compact) 14.dp else 18.dp)
                .background(if (task.isCompleted) palette.accent else palette.surfaceElevated).cornerRadius(9.dp),
                contentAlignment = Alignment.Center) {
                if (!task.isCompleted) {
                    Box(GlanceModifier.size(6.dp).background(priorityColorFor(task, palette)).cornerRadius(3.dp)) {}
                }
            }
        }
        Row(modifier = GlanceModifier.defaultWeight().height(44.dp)
            .clickable(actionStartActivity(openWidgetTask(context, destinationKey, task.id))).padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(task.title, maxLines = 1, style = TextStyle(
                    color = ColorProvider(if (task.isCompleted) palette.textMuted else palette.textPrimary),
                    fontSize = if (compact) 12.sp else 14.sp))
                if (scheduleLabel != null) {
                    Text(scheduleLabel, maxLines = 1,
                        style = TextStyle(color = ColorProvider(palette.textSecondary), fontSize = 11.sp))
                }
            }
            if (scheduleLabel == null) {
                formatTaskMeta(context, task)?.let {
                    Text(it, maxLines = 1, style = TextStyle(color = ColorProvider(palette.textSecondary), fontSize = 11.sp))
                }
            }
        }
    }
}

private fun priorityColorFor(task: TaskEntity, palette: WidgetVisualPalette) = when (task.priority) {
    1 -> palette.priorityUrgent
    2 -> palette.priorityHigh
    3 -> palette.priorityMedium
    else -> palette.textMuted
}

private fun formatTaskMeta(context: Context, task: TaskEntity): String? {
    if (task.dueDate != null && !task.isAllDay) {
        return android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(task.dueDate))
    }
    return task.estimatedMinutes?.takeIf { it > 0 }?.let {
        context.getString(R.string.widget_minutes, it)
    }
}

private val CompletionReceipt.key get() = "$taskId:$completedAt"

class ExpireWidgetUndo(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val widgetId = inputData.getInt("widget", AppWidgetManager.INVALID_APPWIDGET_ID)
        val key = inputData.getString("key") ?: return Result.success()
        val id = runCatching { GlanceAppWidgetManager(applicationContext).getGlanceIdBy(widgetId) }.getOrNull() ?: return Result.success()
        updateAppWidgetState(applicationContext, id) { prefs ->
            if (completionReceipt(prefs[UNDO_STATE])?.key == key) prefs.remove(UNDO_STATE)
        }
        TodayTasksWidget().update(applicationContext, id)
        return Result.success()
    }
}

class CompleteTaskWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val taskId = parameters[PARAM_TASK_ID] ?: return
        val entryPoint = ZeroWidgetUpdater.entryPoint(context)
        val workspaceId = parameters[PARAM_WORKSPACE] ?: return
        val receipt = entryPoint.database().inWidgetWorkspace(workspaceId) {
            val (completed, copies) = entryPoint.taskRepository().completeWithReceipt(taskId) ?: return@inWidgetWorkspace null
            val scheduler = entryPoint.reminderScheduler()
            scheduler.cancelTaskReminder(taskId)
            copies.forEach(scheduler::syncTaskReminder)
            completed
        } ?: return
        updateAppWidgetState(context, glanceId) {
            it[UNDO_WORKSPACE] = workspaceId
            it[UNDO_STATE] = receipt.encode()
        }
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val expiry = OneTimeWorkRequestBuilder<ExpireWidgetUndo>().setInitialDelay(UNDO_MILLIS, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("widget" to widgetId, "key" to receipt.key)).build()
        WorkManager.getInstance(context).enqueueUniqueWork("zero-widget-undo-$widgetId", ExistingWorkPolicy.REPLACE, expiry)
        ZeroWidgetUpdater.refreshAll(context)
    }
}

class UndoWidgetCompletion : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val token = parameters[PARAM_COMPLETION] ?: return
        val workspaceId = parameters[PARAM_WORKSPACE] ?: return
        var claimed: CompletionReceipt? = null
        updateAppWidgetState(context, glanceId) { prefs ->
            val saved = completionReceipt(prefs[UNDO_STATE])
            if (prefs[UNDO_WORKSPACE] == workspaceId && saved?.key == token) { prefs.remove(UNDO_STATE); claimed = saved }
        }
        val receipt = claimed ?: return
        if (System.currentTimeMillis() >= receipt.completedAt + UNDO_MILLIS) return
        val services = ZeroWidgetUpdater.entryPoint(context)
        val repository = services.taskRepository()
        services.database().inWidgetWorkspace(workspaceId) {
            if (repository.undoCompletion(receipt)) {
                val scheduler = services.reminderScheduler()
                receipt.spawnedVersions.keys.forEach(scheduler::cancelTaskReminder)
                repository.getTaskById(receipt.taskId)?.let(scheduler::syncTaskReminder)
            }
        }
        ZeroWidgetUpdater.refreshAll(context)
    }
}

class TodayTasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayTasksWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        WidgetConfigStore.delete(context, appWidgetIds)
    }
}
