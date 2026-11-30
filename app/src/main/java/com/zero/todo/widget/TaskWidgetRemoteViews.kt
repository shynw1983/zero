package com.zero.todo.widget

import android.content.Context
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.widget.RemoteViewsCompat
import com.zero.todo.R
import kotlin.math.roundToInt

private val toolbar = intArrayOf(R.id.wt_prev, R.id.wt_title, R.id.wt_next, R.id.wt_switch, R.id.wt_settings,
    R.id.wt_capture, R.id.wt_more, R.id.wt_empty_hit, R.id.wt_alt_switch, R.id.wt_alt_settings, R.id.wt_alt_capture, R.id.wt_undo, R.id.wt_open)
private val columns = intArrayOf(R.id.wt_day_0, R.id.wt_day_1, R.id.wt_day_2, R.id.wt_day_3, R.id.wt_day_4, R.id.wt_day_5, R.id.wt_day_6)
private val headings = intArrayOf(R.id.wt_heading_0, R.id.wt_heading_1, R.id.wt_heading_2, R.id.wt_heading_3, R.id.wt_heading_4, R.id.wt_heading_5, R.id.wt_heading_6)
private val labels = intArrayOf(R.id.wt_labels_0, R.id.wt_labels_1, R.id.wt_labels_2, R.id.wt_labels_3, R.id.wt_labels_4, R.id.wt_labels_5, R.id.wt_labels_6)
private fun visible(show: Boolean) = if (show) View.VISIBLE else View.GONE

internal fun TaskWidgetFrame.views(context: Context, previous: TaskWidgetFrame? = null, listId: Int = R.id.wt_list): RemoteViews {
    val rv = RemoteViews(context.packageName, R.layout.widget_tasks)
    val themeChanged = previous?.palette != palette
    val bindingChanged = previous?.binding != binding
    if (themeChanged) {
        rv.setInt(R.id.wt_surface, "setBackgroundColor", palette.background.toArgb())
        rv.setInt(R.id.wt_rule, "setBackgroundColor", palette.hairline.toArgb())
    }
    if (previous?.tools != tools) rv.setViewVisibility(R.id.wt_tools, visible(tools))
    if (previous?.locked != locked) rv.setViewVisibility(listId, visible(!locked))
    if (previous == null) rv.setViewVisibility(if (listId == R.id.wt_list) R.id.wt_list_land else R.id.wt_list, View.GONE)
    toolbar.forEach { id ->
        val next = controls[id]
        val old = previous?.controls?.get(id)
        if (previous == null || (next == null) != (old == null)) rv.setViewVisibility(id, visible(next != null))
        if (next == null) {
            if (old != null) rv.setOnClickPendingIntent(id, null)
            return@forEach
        }
        val icon = id == R.id.wt_settings || id == R.id.wt_alt_settings
        if (themeChanged || old == null) {
            if (icon) rv.setInt(id, "setColorFilter", palette.textSecondary.toArgb())
            else rv.setTextColor(id, (if (id == R.id.wt_title) palette.textPrimary else palette.accent).toArgb())
        }
        if (!icon && old?.text != next.text) rv.setTextViewText(id, next.text)
        if (old?.description != next.description) rv.setContentDescription(id, next.description)
        if (bindingChanged || previous?.destination != destination || old?.action != next.action)
            rv.setOnClickPendingIntent(id, binding.button(context, next.action, destination))
    }
    if (bindingChanged) rv.setPendingIntentTemplate(listId, binding.template(context))
    if (bindingChanged || themeChanged || previous?.rows != rows || previous.locale != locale || previous.fontScale != fontScale) {
        val items = rows.map { it.id to rowViews(context, it) }
        if (Build.VERSION.SDK_INT >= 31) {
            val builder = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(3)
            items.forEach { (id, view) -> builder.addItem(id, view) }
            rv.setRemoteAdapter(listId, builder.build())
        } else {
            val builder = RemoteViewsCompat.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(3)
            items.forEach { (id, view) -> builder.addItem(id, view) }
            RemoteViewsCompat.setRemoteAdapter(context, rv, binding.id, listId, builder.build())
        }
    }
    return rv
}

private fun TaskWidgetFrame.rowViews(context: Context, row: WidgetRow): RemoteViews {
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    fun RemoteViews.action(id: Int, click: WidgetAction?) {
        setOnClickFillInIntent(id, click?.fillIntent())
    }
    return when (row) {
        is WidgetRow.Label -> RemoteViews(context.packageName, R.layout.widget_cell_text).apply {
            setTextViewText(R.id.wt_cell, row.text)
            setTextColor(R.id.wt_cell, (if (row.action == null) palette.textSecondary else palette.accent).toArgb())
            action(R.id.wt_cell, row.action)
        }
        is WidgetRow.Task -> RemoteViews(context.packageName, R.layout.widget_task_line).apply {
            setInt(R.id.wt_summary, "setBackgroundColor", (if (row.compact) palette.background else palette.cardSurface).toArgb())
            setTextViewText(R.id.wt_task, row.title)
            setTextViewTextSize(R.id.wt_task, TypedValue.COMPLEX_UNIT_SP, if (row.hero) 15f else if (row.compact) 12f else 14f)
            setInt(R.id.wt_task, "setMaxLines", if (row.expanded || row.hero) 2 else 1)
            setTextColor(R.id.wt_task, (if (row.completed) palette.textMuted else palette.textPrimary).toArgb())
            setViewVisibility(R.id.wt_meta, visible(row.meta != null))
            setTextViewText(R.id.wt_meta, row.meta)
            setInt(R.id.wt_meta, "setMaxLines", if (row.expanded) 8 else 1)
            setTextColor(R.id.wt_meta, palette.textSecondary.toArgb())
            setTextViewText(R.id.wt_done, if (row.completed) "✓" else "○")
            val color = when (row.priority) { 1 -> palette.priorityUrgent; 2 -> palette.priorityHigh; 3 -> palette.priorityMedium; else -> palette.accent }
            setTextColor(R.id.wt_done, color.toArgb())
            setContentDescription(R.id.wt_done, if (row.completed) context.getString(R.string.action_completed) else context.getString(R.string.widget_mark_done, row.title))
            action(R.id.wt_done, if (row.completed) null else WidgetAction(WidgetClick.COMPLETE, row.taskId))
            action(R.id.wt_summary, WidgetAction(WidgetClick.DETAIL, if (row.expanded) "" else row.taskId))
        }
        is WidgetRow.Dates -> RemoteViews(context.packageName, R.layout.widget_date_strip).apply {
            row.cells.forEachIndexed { i, cell ->
                val id = columns[i]
                setInt(id, "setMinimumHeight", dp(row.height))
                setInt(id, "setBackgroundColor", (if (cell.today && cell.enabled) palette.cardSurface else palette.background).toArgb())
                setContentDescription(id, cell.description.takeIf { cell.enabled })
                setTextViewText(headings[i], cell.heading)
                val headingLines = if (cell.heading.contains('\n')) 2 else 1
                setInt(headings[i], "setMaxLines", headingLines)
                setInt(headings[i], "setMinLines", headingLines)
                setTextColor(headings[i], (if (cell.today) palette.accent else palette.textPrimary).toArgb())
                action(id, if (cell.enabled) WidgetAction(WidgetClick.NAVIGATE, nav = WidgetNavigation(WidgetMove.SELECT, cell.date.toEpochDay(), binding.revision)) else null)
                removeAllViews(labels[i])
                fun label(text: String, more: Boolean) {
                    val child = RemoteViews(context.packageName, R.layout.widget_day_label)
                    child.setTextViewText(R.id.wt_label, text)
                    child.setTextColor(R.id.wt_label, (if (more) palette.textSecondary else palette.textPrimary).toArgb())
                    child.setInt(R.id.wt_label, "setMaxLines", if (more) 1 else row.lines)
                    if (!more) child.setInt(R.id.wt_label, "setBackgroundColor", palette.surfaceElevated.toArgb())
                    child.setViewPadding(R.id.wt_label, dp(1), 0, dp(1), dp(1))
                    addView(labels[i], child)
                }
                cell.titles.forEach { label(it, false) }
                cell.overflow?.let { label(it, true) }
            }
        }
    }
}
