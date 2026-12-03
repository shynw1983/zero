package com.zero.todo.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.updateAll
import com.zero.todo.core.geofence.GeofenceSyncController
import com.zero.todo.core.notification.ReminderScheduler
import com.zero.todo.data.local.dao.CalendarEventDao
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
    fun calendarEventDao(): CalendarEventDao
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

    suspend fun refreshTasks(context: Context, except: GlanceId? = null) {
        try {
            TaskWidgetPublisher.refresh(context, except)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("ZeroWidget", "Could not refresh launcher tasks", error)
        }
    }

    suspend fun refreshIdentity(context: Context) = refreshTasks(context)

    suspend fun refreshAll(context: Context) {
        refreshTasks(context)
        QuickCaptureWidget().updateAll(context)
    }
}
