package com.zero.todo.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.LazyListScope
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.zero.todo.R

internal val TASK_PAGE = intPreferencesKey("task_page")
private val PAGE_PARAM = ActionParameters.Key<Int>("page")
// Recent launchers receive every RemoteViews row in a page in the same Binder transaction.
private const val PAGE_SIZE = 40

internal fun <T> LazyListScope.taskPages(
    tasks: List<T>, requestedPage: Int, context: Context, palette: WidgetVisualPalette,
    key: (T) -> Long, row: @Composable (T) -> Unit
) {
    if (tasks.isEmpty()) return
    val last = tasks.lastIndex / PAGE_SIZE
    val page = requestedPage.coerceIn(0, last)
    val start = page * PAGE_SIZE
    if (page > 0) item { PageButton(context.getString(R.string.widget_previous_tasks), page - 1, palette) }
    items(tasks.subList(start, minOf(start + PAGE_SIZE, tasks.size)), itemId = key) { row(it) }
    if (page < last) item { PageButton(context.getString(R.string.widget_next_tasks), page + 1, palette) }
}

@Composable
private fun PageButton(label: String, page: Int, palette: WidgetVisualPalette) {
    Box(GlanceModifier.fillMaxWidth().height(44.dp).clickable(actionRunCallback<WidgetTaskPageAction>(
        actionParametersOf(PAGE_PARAM to page))), contentAlignment = Alignment.Center) {
        Text(label, style = TextStyle(color = ColorProvider(palette.accent), fontSize = 13.sp))
    }
}

class WidgetTaskPageAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val page = parameters[PAGE_PARAM] ?: return
        updateAppWidgetState(context, glanceId) { it[TASK_PAGE] = page }
        TodayTasksWidget().update(context, glanceId)
    }
}
