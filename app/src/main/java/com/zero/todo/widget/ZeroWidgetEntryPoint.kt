package com.zero.todo.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import com.zero.todo.core.geofence.GeofenceSyncController
import com.zero.todo.core.notification.ReminderScheduler
import com.zero.todo.data.local.dao.FolderDao
import com.zero.todo.data.local.dao.TagDao
import com.zero.todo.data.local.dao.TaskDao
import com.zero.todo.data.preferences.UserPreferencesRepository
import com.zero.todo.data.repository.TaskRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ZeroWidgetEntryPoint {
    fun database(): com.zero.todo.data.local.ZeroDatabase
    fun taskDao(): TaskDao
    fun folderDao(): FolderDao
    fun tagDao(): TagDao
    fun taskRepository(): TaskRepository
    fun reminderScheduler(): ReminderScheduler
    fun geofenceController(): GeofenceSyncController
    fun userPreferencesRepository(): UserPreferencesRepository
}

object ZeroWidgetIntents {
    const val EXTRA_LAUNCH_QUICK_INPUT = "com.zero.todo.extra.LAUNCH_QUICK_INPUT"
    const val EXTRA_DESTINATION_KEY = "com.zero.todo.extra.DESTINATION_KEY"
    const val EXTRA_TASK_ID = "com.zero.todo.extra.TASK_ID"
}

object ZeroWidgetUpdater {
    fun entryPoint(context: Context): ZeroWidgetEntryPoint =
        EntryPointAccessors.fromApplication(context.applicationContext, ZeroWidgetEntryPoint::class.java)

    // Active task sessions already subscribe to Room. Sleeping instances need a wake-up.
    private val observers = ConcurrentHashMap<GlanceId, Job>()

    internal suspend fun <T> observing(id: GlanceId, block: suspend () -> T): T {
        val owner = currentCoroutineContext().job
        observers[id] = owner
        try { return block() } finally { observers.remove(id, owner) }
    }

    suspend fun refreshTasks(context: Context, except: GlanceId? = null) {
        val widget = TodayTasksWidget()
        try {
            for (id in GlanceAppWidgetManager(context).getGlanceIds(TodayTasksWidget::class.java)) {
                if (id != except && observers[id]?.isActive != true) widget.update(context, id)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("ZeroWidget", "Launcher task update failed", error)
        }
    }

    // Identity changes must wake every task widget, even at the end of a live session.
    suspend fun refreshIdentity(context: Context) {
        try {
            TodayTasksWidget().updateAll(context)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("ZeroWidget", "Launcher account update failed", error)
        }
    }

    suspend fun refreshAll(context: Context) {
        runCatching { TodayTasksWidget().updateAll(context) }
        runCatching { QuickCaptureWidget().updateAll(context) }
    }
}
