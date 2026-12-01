package com.zero.todo.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.zero.todo.R
import com.zero.todo.core.notification.syncTaskReminder
import com.zero.todo.data.repository.CompletionReceipt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

internal val WIDGET_CONFIG_REVISION = intPreferencesKey("config_revision")
internal val PARAM_TASK_ID = ActionParameters.Key<String>("zero_widget_task_id")

internal val PARAM_WORKSPACE = ActionParameters.Key<String>("workspace")
internal val UNDO_WORKSPACE = stringPreferencesKey("completion_workspace")
internal val UNDO_STATE = stringPreferencesKey("pending_completion")
internal val PARAM_COMPLETION = ActionParameters.Key<String>("completion_receipt")
internal const val UNDO_MILLIS = 10_000L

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

internal val CompletionReceipt.key get() = "$taskId:$completedAt"

private suspend fun expireWidgetUndo(context: Context, id: GlanceId, key: String) {
    if (editWidgetState(context, id) { prefs ->
        if (completionReceipt(prefs[UNDO_STATE])?.key == key) prefs.remove(UNDO_STATE)
    }) TaskWidgetPublisher.update(context, id, local = true)
}

class WidgetUndoExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widget = intent.data?.lastPathSegment?.toIntOrNull() ?: return
        val key = intent.getStringExtra("key") ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val id = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(widget) }.getOrNull() ?: return@launch
                expireWidgetUndo(context, id, key)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("ZeroWidget", "Could not expire widget undo", error)
            } finally { pending.finish() }
        }
    }
}

// Previously installed versions may already have a pending WorkManager cleanup.
class ExpireWidgetUndo(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val widgetId = inputData.getInt("widget", AppWidgetManager.INVALID_APPWIDGET_ID)
        val key = inputData.getString("key") ?: return Result.success()
        val id = runCatching { GlanceAppWidgetManager(applicationContext).getGlanceIdBy(widgetId) }.getOrNull() ?: return Result.success()
        expireWidgetUndo(applicationContext, id, key)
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
        val workspaceId = parameters[PARAM_WORKSPACE] ?: return
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        WidgetEventLocks.forId(widgetId).withLock {
            completeWidgetTask(context, glanceId, widgetId, workspaceId, taskId)
        }
    }
}

internal suspend fun completeWidgetTask(context: Context, glanceId: GlanceId, widgetId: Int, workspaceId: String, taskId: String) {
    val entryPoint = ZeroWidgetUpdater.entryPoint(context)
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
    val app = context.applicationContext
    val until = (receipt.completedAt + UNDO_MILLIS - System.currentTimeMillis()).coerceAtLeast(0)
    val intent = Intent(app, WidgetUndoExpiryReceiver::class.java).setData(Uri.Builder().scheme("zero")
        .authority("widget-undo-expiry").appendPath(widgetId.toString()).build()).putExtra("key", receipt.key)
    val alarm = PendingIntent.getBroadcast(app, widgetId, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    // The in-process timer updates a visible desktop at the deadline. This non-wakeup alarm
    // cleans up after process death without toggling WorkManager's package components.
    app.getSystemService(AlarmManager::class.java)?.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + until, alarm)
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try {
            delay(until)
            expireWidgetUndo(app, glanceId, receipt.key)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("ZeroWidget", "Could not expire widget undo", error)
        }
    }
    TaskWidgetPublisher.update(context, glanceId)
}

class UndoWidgetCompletion : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val token = parameters[PARAM_COMPLETION] ?: return
        val workspaceId = parameters[PARAM_WORKSPACE] ?: return
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        WidgetEventLocks.forId(widgetId).withLock {
            undoWidgetTask(context, glanceId, workspaceId, token)
        }
    }
}

internal suspend fun undoWidgetTask(context: Context, glanceId: GlanceId, workspaceId: String, token: String) {
    var claimed: CompletionReceipt? = null
    updateAppWidgetState(context, glanceId) { prefs ->
        val saved = completionReceipt(prefs[UNDO_STATE])
        if (prefs[UNDO_WORKSPACE] == workspaceId && saved?.key == token) { prefs.remove(UNDO_STATE); claimed = saved }
    }
    val receipt = claimed ?: return
    if (System.currentTimeMillis() >= receipt.completedAt + UNDO_MILLIS) {
        TaskWidgetPublisher.update(context, glanceId)
        return
    }
    val services = ZeroWidgetUpdater.entryPoint(context)
    val repository = services.taskRepository()
    services.database().inWidgetWorkspace(workspaceId) {
        if (repository.undoCompletion(receipt)) {
            val scheduler = services.reminderScheduler()
            receipt.spawnedVersions.keys.forEach(scheduler::cancelTaskReminder)
            repository.getTaskById(receipt.taskId)?.let(scheduler::syncTaskReminder)
        }
    }
    TaskWidgetPublisher.update(context, glanceId)
}
