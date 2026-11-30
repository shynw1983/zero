package com.zero.todo.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class WidgetMove { DAY, WEEK, MONTH, SELECT, OVERVIEW, TODAY, PAGE, SWITCH }

internal data class WidgetNavigation(
    val move: WidgetMove, val value: Long, val revision: Int, val lastPage: Int = 0,
    val sourceDay: Long = Long.MIN_VALUE
) {
    fun apply(state: MutablePreferences, today: LocalDate) {
        if ((state[WIDGET_CONFIG_REVISION] ?: 0) != revision) return
        val current = state[CALENDAR_DATE]?.let(LocalDate::ofEpochDay) ?: today
        val dayOpen = state[CALENDAR_DAY_OPEN] == true
        when (move) {
            WidgetMove.SWITCH -> {
                // Absolute target makes a repeated tap on the old frame idempotent.
                if ((state[WIDGET_ALTERNATE_VIEW] ?: false) == (value == 1L)) return
                state[WIDGET_ALTERNATE_VIEW] = value == 1L
                state.remove(CALENDAR_DAY_OPEN)
                state[WIDGET_CONFIG_REVISION] = revision + 1
            }
            WidgetMove.PAGE -> {
                val day = if (dayOpen) current.toEpochDay() else Long.MIN_VALUE
                if (sourceDay != day) return
                val page = (state[TASK_PAGE] ?: 0).coerceIn(0, lastPage)
                state.remove(WIDGET_DETAIL_TASK)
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
        state.remove(WIDGET_DETAIL_TASK)
        state.remove(TASK_PAGE)
    }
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

internal val WIDGET_ALTERNATE_VIEW = androidx.datastore.preferences.core.booleanPreferencesKey("alternate_view")
internal val WIDGET_DETAIL_WORKSPACE = androidx.datastore.preferences.core.stringPreferencesKey("detail_workspace")
internal val WIDGET_DETAIL_TASK = androidx.datastore.preferences.core.stringPreferencesKey("detail_task")
internal val WIDGET_TOOLS = androidx.datastore.preferences.core.booleanPreferencesKey("show_tools")

internal enum class WidgetClick { NAVIGATE, DETAIL, COMPLETE, UNDO, TOOLS, LAUNCH, CAPTURE, SETTINGS }

internal data class WidgetAction(
    val kind: WidgetClick, val arg: String = "", val nav: WidgetNavigation? = null
) {
    fun fillIntent() = Intent().apply {
        putExtra("kind", kind.name)
        putExtra("arg", arg)
        nav?.let {
            putExtra("move", it.move.name)
            putExtra("value", it.value)
            putExtra("last", it.lastPage)
            putExtra("day", it.sourceDay)
        }
    }
}

internal data class WidgetBinding(val id: Int, val revision: Int, val workspace: String) {
    private fun address(context: Context, action: WidgetAction?): Intent {
        val uri = Uri.Builder().scheme("zero").authority("widget-control")
            .appendPath(id.toString()).appendPath(revision.toString()).appendPath(workspace)
        // Immutable toolbar intents must have distinct identities, including their complete arguments.
        action?.let {
            uri.appendPath(it.kind.name).appendPath(it.arg)
            it.nav?.let { cmd -> uri.appendPath(cmd.move.name).appendPath(cmd.value.toString()) }
        }
        return Intent(context, WidgetNavigationReceiver::class.java).setData(uri.build())
    }

    fun template(context: Context): android.app.PendingIntent {
        val mutable = if (android.os.Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0
        // A collection supplies only command extras. The widget, account and receiver are fixed.
        return android.app.PendingIntent.getBroadcast(context, 0, address(context, null),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or mutable)
    }

    fun button(context: Context, action: WidgetAction, destination: String): android.app.PendingIntent {
        val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        when (action.kind) {
            WidgetClick.LAUNCH, WidgetClick.CAPTURE, WidgetClick.SETTINGS -> {
                val settings = action.kind == WidgetClick.SETTINGS
                val intent = Intent(context, if (settings) WidgetConfigActivity::class.java else com.zero.todo.MainActivity::class.java)
                    .setData(address(context, action).data).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(ZeroWidgetIntents.EXTRA_DESTINATION_KEY, destination)
                if (settings) intent.setAction(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(WidgetConfigActivity.EXTRA_IS_QUICK_CAPTURE, false)
                if (action.kind == WidgetClick.CAPTURE) intent.putExtra(ZeroWidgetIntents.EXTRA_LAUNCH_QUICK_INPUT, true)
                if (action.kind == WidgetClick.LAUNCH && action.arg.isNotEmpty()) intent.putExtra(ZeroWidgetIntents.EXTRA_TASK_ID, action.arg)
                return android.app.PendingIntent.getActivity(context, 0, intent, flags)
            }
            else -> return android.app.PendingIntent.getBroadcast(context, 0,
                address(context, action).putExtras(action.fillIntent()), flags)
        }
    }
}

class WidgetNavigationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.data ?: return
        val parts = uri.pathSegments
        val widget = parts.firstOrNull()?.toIntOrNull() ?: return
        val old = uri.authority == "widget-nav" && parts.size == 6
        if (!old && (uri.authority != "widget-control" || parts.size < 3)) return
        val revision = (if (old) parts[3] else parts[1]).toIntOrNull() ?: return
        val click = if (old) WidgetClick.NAVIGATE else WidgetClick.entries.find { it.name == intent.getStringExtra("kind") } ?: return
        val move = if (click == WidgetClick.NAVIGATE) {
            val type = WidgetMove.entries.find { it.name == (if (old) parts[1] else intent.getStringExtra("move")) } ?: return
            WidgetNavigation(type, if (old) parts[2].toLongOrNull() ?: return else intent.getLongExtra("value", 0), revision,
                if (old) parts[4].toIntOrNull()?.coerceAtLeast(0) ?: return else intent.getIntExtra("last", 0),
                if (old) parts[5].toLongOrNull() ?: return else intent.getLongExtra("day", Long.MIN_VALUE))
        } else null
        val arg = intent.getStringExtra("arg").orEmpty()
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val manager = android.appwidget.AppWidgetManager.getInstance(context)
                if (manager.getAppWidgetInfo(widget)?.provider?.className != TodayTasksWidgetReceiver::class.java.name) return@launch
                val id = GlanceAppWidgetManager(context).getGlanceIdBy(widget)
                val account = if (old) null else parts[2]
                WidgetEventLocks.forId(widget).withLock {
                    when (click) {
                        WidgetClick.COMPLETE -> if (account != null) completeWidgetTask(context, id, widget, account, arg)
                        WidgetClick.UNDO -> if (account != null) undoWidgetTask(context, id, account, arg)
                        WidgetClick.NAVIGATE, WidgetClick.DETAIL, WidgetClick.TOOLS -> {
                            if (!old && ZeroWidgetUpdater.entryPoint(context).database().cloudState().registeredAccount() != account) return@withLock
                            val changed = editWidgetState(context, id) { state ->
                                if ((state[WIDGET_CONFIG_REVISION] ?: 0) != revision) return@editWidgetState
                                when (click) {
                                    WidgetClick.NAVIGATE -> { move?.apply(state, LocalDate.now()); state.remove(WIDGET_TOOLS) }
                                    WidgetClick.DETAIL -> {
                                        if (arg.isEmpty()) state.remove(WIDGET_DETAIL_TASK) else state[WIDGET_DETAIL_TASK] = arg
                                        if (account != null) state[WIDGET_DETAIL_WORKSPACE] = account
                                    }
                                    WidgetClick.TOOLS -> state[WIDGET_TOOLS] = arg == "1"
                                    else -> Unit
                                }
                            }
                            if (changed) TaskWidgetPublisher.update(context, id, local = true)
                        }
                        else -> Unit
                    }
                }
            } catch (error: Exception) {
                Log.w("ZeroWidget", "Could not apply widget action", error)
            } finally {
                pending.finish()
            }
        }
    }
}
