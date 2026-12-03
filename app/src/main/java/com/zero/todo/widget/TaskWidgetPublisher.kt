package com.zero.todo.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.zero.todo.R
import com.zero.todo.data.repository.toDomain
import com.zero.todo.domain.model.FolderPathFormatter
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal object TaskWidgetPublisher {
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val installed = mutableMapOf<Int, Map<DpSize, TaskWidgetFrame>>()
    private var workspace: WidgetWorkspace? = null
    private var observer: Job? = null

    suspend fun forget(context: Context, widget: Int) = lock.withLock {
        installed.remove(widget)
        if (ids(context).isEmpty()) {
            observer?.cancel()
            observer = null
            workspace = null
        }
    }

    private fun ids(context: Context) = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, TodayTasksWidgetReceiver::class.java))

    // The installed frames, account snapshot and event-driven publishes share one ordering.
    private fun observe(context: Context) {
        if (observer?.isActive == true) return
        val app = context.applicationContext
        val db = ZeroWidgetUpdater.entryPoint(app).database()
        observer = scope.launch {
            db.widgetInvalidations().onEach { tables ->
                lock.withLock {
                    val fresh = db.readWidgetChange(workspace, tables) ?: return@withLock
                    if (fresh != workspace) {
                        workspace = fresh
                        renderInstalled(app, fresh, null)
                    }
                }
            }.catch { error -> Log.w("ZeroWidget", "Could not observe widget data", error) }.collect {}
        }
    }

    suspend fun refresh(context: Context, except: GlanceId? = null) = lock.withLock {
        if (ids(context).isEmpty()) return@withLock
        observe(context)
        val fresh = ZeroWidgetUpdater.entryPoint(context).database().widgetWorkspace()
        workspace = fresh
        renderInstalled(context, fresh, except)
    }

    private suspend fun renderInstalled(context: Context, source: WidgetWorkspace, except: GlanceId?) {
        val glance = GlanceAppWidgetManager(context)
        for (widget in ids(context)) {
            val id = runCatching { glance.getGlanceIdBy(widget) }.getOrNull() ?: continue
            if (id == except) continue
            try {
                render(context, id, widget, source, false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("ZeroWidget", "Could not render widget $widget", error)
            }
        }
    }

    suspend fun update(context: Context, id: GlanceId, local: Boolean = false, force: Boolean = false) = lock.withLock {
        val widget = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val info = AppWidgetManager.getInstance(context).getAppWidgetInfo(widget) ?: return@withLock
        if (info.provider.className != TodayTasksWidgetReceiver::class.java.name) return@withLock
        observe(context)
        val db = ZeroWidgetUpdater.entryPoint(context).database()
        val cached = workspace
        val fresh = if (local && cached != null && cached.id == (db.cloudState().registeredAccount() ?: GUEST_WORKSPACE))
            cached else db.widgetWorkspace()
        workspace = fresh
        render(context, id, widget, fresh, force)
        // A cold click, config save or periodic update can be first to observe a committed change.
        if (fresh != cached) renderInstalled(context, fresh, id)
    }

    private suspend fun render(context: Context, id: GlanceId, widget: Int, source: WidgetWorkspace, force: Boolean) {
        val manager = AppWidgetManager.getInstance(context)
        val services = ZeroWidgetUpdater.entryPoint(context)
        val state = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        val config = widgetDisplayConfig(WidgetConfigStore.load(context, widget), state)
        val appearance = services.userPreferencesRepository().preferences.value
        val loc = localizedWidgetContext(context)
        val palette = resolveWidgetPalette(config, appearance.isDarkTheme, appearance.accent)
        val folder = config.folderId?.let {
            FolderPathFormatter.buildIndex(source.folders.map { f -> f.toDomain() }).badgeFor(it, appearance.folderPathDisplayMode)?.fullText
                ?: source.folders.find { f -> f.id == it }?.name
        }
        val tag = config.tagId?.let { WidgetTaskQueryEngine.buildTagPathMap(source.tags)[it] }
        val header = resolveWidgetHeaderTitle(loc, config, folder, tag)
        val today = LocalDate.now()
        val tasks = WidgetTaskQueryEngine.filterTasks(source.tasks, source.folders, config, today, source.tags)
        val undo = completionReceipt(state[UNDO_STATE]?.takeIf { state[UNDO_WORKSPACE] == source.id })
            ?.takeIf { System.currentTimeMillis() < it.completedAt + UNDO_MILLIS }?.key
        val binding = WidgetBinding(widget, state[WIDGET_CONFIG_REVISION] ?: 0, source.id)
        val sizes = widgetSizes(manager.getAppWidgetOptions(widget))
        val frames = sizes.associateWith { size ->
            taskWidgetFrame(
                loc, binding, config, state, size, palette, header, tasks, today, undo,
                firstDayOfWeek = appearance.calendarWeekStart.firstDayOfWeek
            )
        }
        publishTaskFrames(loc, if (force) emptyMap() else installed[widget].orEmpty(), frames,
            full = { manager.updateAppWidget(widget, it) }, partial = { manager.partiallyUpdateAppWidget(widget, it) })
        installed[widget] = frames
    }
}

@Suppress("DEPRECATION")
private fun widgetSizes(options: Bundle): List<DpSize> {
    if (Build.VERSION.SDK_INT >= 31) {
        val offered = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty()
            .filter { it.width > 0 && it.height > 0 }.map { DpSize(it.width.dp, it.height.dp) }.distinct()
        if (offered.isNotEmpty()) return offered
    }
    val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
    val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
    val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
    val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
    return listOf(DpSize(maxW.dp, minH.dp), DpSize(minW.dp, maxH.dp)).distinct()
        .filter { it.width.value > 0 && it.height.value > 0 }.ifEmpty { listOf(DpSize(220.dp, 120.dp)) }
}

internal fun publishTaskFrames(context: Context, previous: Map<DpSize, TaskWidgetFrame>,
    next: Map<DpSize, TaskWidgetFrame>, full: (RemoteViews) -> Unit, partial: (RemoteViews) -> Unit) {
    if (next == previous) return
    val frame = next.values.first()
    val uniform = next.values.all { it == frame }
    val old = previous.values.firstOrNull()
    // Android merges partial actions only into a single base layout. Multi-size containers have
    // separate action lists per size. Collapse equivalent variants so they can use true patches.
    if (uniform) {
        if (old != null && previous.values.all { it == old }) partial(frame.views(context, old))
        else full(frame.views(context))
    } else if (Build.VERSION.SDK_INT >= 31) {
        full(RemoteViews(next.mapKeys { (size, _) -> SizeF(size.width.value, size.height.value) }.mapValues { it.value.views(context) }))
    } else {
        val variants = next.values.toList()
        full(RemoteViews(variants[0].views(context, listId = R.id.wt_list_land), variants[1].views(context)))
    }
}

class TodayTasksWidgetReceiver : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val manager = AppWidgetManager.getInstance(context)
            onUpdate(context, manager, manager.getAppWidgetIds(ComponentName(context, javaClass)))
        } else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) = receiveWork {
        val glance = GlanceAppWidgetManager(context)
        for (widget in appWidgetIds) {
            val id = runCatching { glance.getGlanceIdBy(widget) }.getOrNull() ?: continue
            TaskWidgetPublisher.update(context, id, force = true)
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        receiveWork { TaskWidgetPublisher.update(context, GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)) }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) = receiveWork {
        val glance = GlanceAppWidgetManager(context)
        for (widget in appWidgetIds) {
            WidgetEventLocks.forId(widget).withLock {
                TaskWidgetPublisher.forget(context, widget)
                WidgetConfigStore.delete(context, intArrayOf(widget))
                glance.getGlanceIdBy(Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget))?.let { id ->
                    editWidgetState(context, id) { it.clear() }
                }
            }
            WidgetEventLocks.remove(widget)
        }
    }

    private fun receiveWork(block: suspend () -> Unit) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { block() } catch (e: Exception) { Log.w("ZeroWidget", "Could not update task widget", e) }
            finally { result.finish() }
        }
    }
}
