package com.zero.todo.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.zero.todo.R
import com.zero.todo.data.local.entity.TaskEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.UUID

internal val calendarScopes = setOf(WidgetFilterScope.ALL_ACTIVE, WidgetFilterScope.INBOX,
    WidgetFilterScope.HIGH_PRIORITY, WidgetFilterScope.FOLDER, WidgetFilterScope.TAG)

internal val CALENDAR_DATE = longPreferencesKey("calendar_date")
internal val CALENDAR_DAY_OPEN = booleanPreferencesKey("calendar_day_open")
private val DATE_PARAM = ActionParameters.Key<Long>("date")
private val DAY_PARAM = ActionParameters.Key<Boolean>("day")

// Retain the callback used by launcher frames created before v2.25.6.
class WidgetCalendarNavigation : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val date = parameters[DATE_PARAM] ?: return
        val changed = editWidgetState(context, glanceId) { state ->
            if (date == Long.MIN_VALUE) state.remove(CALENDAR_DATE) else state[CALENDAR_DATE] = date
            state.remove(TASK_PAGE)
            state[CALENDAR_DAY_OPEN] = parameters[DAY_PARAM] == true
        }
        if (changed) TaskWidgetPublisher.update(context, glanceId)
    }
}

internal fun widgetWeek(date: LocalDate, firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): List<LocalDate> {
    val start = date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
    return (0L..6L).map(start::plusDays)
}

internal fun widgetMonth(date: LocalDate, firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): List<List<LocalDate>> {
    val month = YearMonth.from(date)
    val start = widgetWeek(month.atDay(1), firstDayOfWeek).first()
    val end = widgetWeek(month.atEndOfMonth(), firstDayOfWeek).last()
    return (0L..(end.toEpochDay() - start.toEpochDay())).map(start::plusDays).chunked(7)
}

internal fun showWidgetMonth(mode: WidgetViewMode, size: DpSize): Boolean =
    mode == WidgetViewMode.CALENDAR && size.width >= 324.dp && size.height >= 320.dp

internal fun widgetRowId(key: String): Long =
    UUID.nameUUIDFromBytes(key.toByteArray(Charsets.UTF_8)).mostSignificantBits and Long.MAX_VALUE

internal data class WidgetDayTask(val task: TaskEntity, val isPlan: Boolean, val isDue: Boolean,
    val planMinute: Int?, val dueMinute: Int?)

internal fun widgetAgenda(tasks: List<TaskEntity>, start: LocalDate, end: LocalDate,
    zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, List<WidgetDayTask>> {
    val days = mutableMapOf<LocalDate, MutableList<WidgetDayTask>>()
    for (task in tasks) {
        val planned = task.plannedDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val deadline = task.dueDate?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val due = deadline?.toLocalDate()
        for (date in setOfNotNull(planned, due)) {
            if (date < start || date > end) continue
            days.getOrPut(date) { mutableListOf() }.add(WidgetDayTask(task, planned == date, due == date,
                task.plannedStartMinute?.takeIf { date == planned && it in 0..1439 },
                deadline?.takeIf { date == due && !task.isAllDay }?.toLocalTime()?.toSecondOfDay()?.div(60)))
        }
    }
    val order = compareBy<WidgetDayTask>({ it.task.isCompleted },
        { minOf(it.planMinute ?: 1440, it.dueMinute ?: 1440) }, { it.task.priority }, { it.task.sortOrder }, { it.task.id })
    return days.mapValues { (_, entries) -> entries.sortedWith(order) }
}

internal fun WidgetDayTask.label(context: Context): String {
    val formatter = DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT)
        .withLocale(context.resources.configuration.locales[0])
    fun event(res: Int, minute: Int?): String {
        val title = context.getString(res)
        return if (minute == null) title else context.getString(R.string.widget_event_time, title,
            LocalTime.of(minute / 60, minute % 60).format(formatter))
    }
    return listOfNotNull(if (isPlan) event(R.string.calendar_plan_marker, planMinute) else null,
        if (isDue) event(R.string.calendar_deadline_marker, dueMinute) else null).joinToString(" · ")
}

internal fun weekDayHeading(date: LocalDate, locale: Locale, wide: Boolean): String =
    date.dayOfWeek.getDisplayName(if (wide) java.time.format.TextStyle.SHORT else java.time.format.TextStyle.NARROW, locale)
