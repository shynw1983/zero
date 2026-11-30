package com.zero.todo.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.LocalContext
import androidx.glance.LocalGlanceId
import androidx.glance.action.Action
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class WidgetMove { DAY, WEEK, MONTH, SELECT, OVERVIEW, TODAY, PAGE }

internal data class WidgetNavigation(
    val move: WidgetMove, val value: Long, val revision: Int, val lastPage: Int = 0,
    val sourceDay: Long = Long.MIN_VALUE
) {
    fun apply(state: MutablePreferences, today: LocalDate) {
        if ((state[WIDGET_CONFIG_REVISION] ?: 0) != revision) return
        val current = state[CALENDAR_DATE]?.let(LocalDate::ofEpochDay) ?: today
        val dayOpen = state[CALENDAR_DAY_OPEN] == true
        when (move) {
            WidgetMove.PAGE -> {
                val day = if (dayOpen) current.toEpochDay() else Long.MIN_VALUE
                if (sourceDay != day) return
                val page = (state[TASK_PAGE] ?: 0).coerceIn(0, lastPage)
                state[TASK_PAGE] = (page + value.toInt()).coerceIn(0, lastPage)
                return
            }
            WidgetMove.DAY, WidgetMove.WEEK, WidgetMove.MONTH -> {
                if (dayOpen != (move == WidgetMove.DAY)) return
                state[CALENDAR_DATE] = when (move) {
                    WidgetMove.DAY -> current.plusDays(value)
                    WidgetMove.WEEK -> current.plusWeeks(value)
                    else -> current.plusMonths(value)
                }.toEpochDay()
            }
            WidgetMove.SELECT -> {
                state[CALENDAR_DATE] = value
                state[CALENDAR_DAY_OPEN] = true
            }
            WidgetMove.OVERVIEW -> state.remove(CALENDAR_DAY_OPEN)
            WidgetMove.TODAY -> {
                state.remove(CALENDAR_DATE)
                state.remove(CALENDAR_DAY_OPEN)
            }
        }
        state.remove(TASK_PAGE)
    }
}

@Composable
internal fun widgetMove(move: WidgetMove, value: Long = 0, lastPage: Int = 0): Action {
    val context = LocalContext.current
    val glanceId = LocalGlanceId.current
    val id = remember(context, glanceId) { GlanceAppWidgetManager(context).getAppWidgetId(glanceId) }
    val state = currentState<Preferences>()
    val revision = state[WIDGET_CONFIG_REVISION] ?: 0
    val day = if (state[CALENDAR_DAY_OPEN] == true) state[CALENDAR_DATE] ?: LocalDate.now().toEpochDay() else Long.MIN_VALUE
    val uri = Uri.Builder().scheme("zero").authority("widget-nav")
        .appendPath(id.toString()).appendPath(move.name).appendPath(value.toString())
        .appendPath(revision.toString()).appendPath(lastPage.toString()).appendPath(day.toString()).build()
    return actionSendBroadcast(Intent(context, WidgetNavigationReceiver::class.java).setData(uri))
}

// The DataStore transaction derives each change from the most recently committed state.
internal suspend fun editWidgetState(context: Context, id: GlanceId, edit: (MutablePreferences) -> Unit): Boolean {
    var changed = false
    updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { old ->
        old.toMutablePreferences().apply(edit).also { changed = it != old }
    }
    return changed
}

internal object WidgetEventLocks {
    private val instances = ConcurrentHashMap<Int, Mutex>()
    fun forId(id: Int): Mutex = instances.computeIfAbsent(id) { Mutex() }
    fun remove(id: Int) { instances.remove(id) }
}

class WidgetNavigationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val parts = intent.data?.takeIf { it.authority == "widget-nav" }?.pathSegments ?: return
        if (parts.size != 6) return
        val widget = parts[0].toIntOrNull() ?: return
        val command = WidgetNavigation(WidgetMove.entries.find { it.name == parts[1] } ?: return,
            parts[2].toLongOrNull() ?: return, parts[3].toIntOrNull() ?: return,
            parts[4].toIntOrNull()?.coerceAtLeast(0) ?: return, parts[5].toLongOrNull() ?: return)
        val pending = goAsync()
        // Enter the FIFO mutex on the receiver thread, before a dispatcher can reorder taps.
        CoroutineScope(Dispatchers.IO).launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                WidgetEventLocks.forId(widget).withLock {
                    val id = GlanceAppWidgetManager(context).getGlanceIdBy(widget)
                    if (editWidgetState(context, id) { command.apply(it, LocalDate.now()) }) {
                        TodayTasksWidget().update(context, id)
                    }
                }
            } catch (error: Exception) {
                Log.w("ZeroWidget", "Could not apply widget navigation", error)
            } finally {
                pending.finish()
            }
        }
    }

}
