package com.zero.todo.widget

import android.content.Context
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback

internal val TASK_PAGE = intPreferencesKey("task_page")
private val PAGE_PARAM = ActionParameters.Key<Int>("page")
class WidgetTaskPageAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val page = parameters[PAGE_PARAM] ?: return
        if (editWidgetState(context, glanceId) { it[TASK_PAGE] = page }) TaskWidgetPublisher.update(context, glanceId)
    }
}
