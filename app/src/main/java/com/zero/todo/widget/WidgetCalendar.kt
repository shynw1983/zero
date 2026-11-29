package com.zero.todo.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.data.local.entity.TaskEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.UUID

internal val calendarScopes = setOf(WidgetFilterScope.ALL_ACTIVE, WidgetFilterScope.INBOX,
    WidgetFilterScope.HIGH_PRIORITY, WidgetFilterScope.FOLDER, WidgetFilterScope.TAG)

internal val CALENDAR_DATE = longPreferencesKey("calendar_date")
internal val CALENDAR_DAY_OPEN = booleanPreferencesKey("calendar_day_open")
private val DATE_PARAM = ActionParameters.Key<Long>("date")
private val DAY_PARAM = ActionParameters.Key<Boolean>("day")

private fun navigate(date: LocalDate?, day: Boolean = false) =
    actionRunCallback<WidgetCalendarNavigation>(actionParametersOf(
        DATE_PARAM to (date?.toEpochDay() ?: Long.MIN_VALUE), DAY_PARAM to day))

class WidgetCalendarNavigation : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val date = parameters[DATE_PARAM] ?: return
        updateAppWidgetState(context, glanceId) { state ->
            if (date == Long.MIN_VALUE) state.remove(CALENDAR_DATE) else state[CALENDAR_DATE] = date
            state.remove(TASK_PAGE)
            state[CALENDAR_DAY_OPEN] = parameters[DAY_PARAM] == true
        }
        TodayTasksWidget().update(context, glanceId)
    }
}

internal fun widgetWeek(date: LocalDate): List<LocalDate> {
    val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return (0L..6L).map(monday::plusDays)
}

internal fun widgetMonth(date: LocalDate): List<List<LocalDate>> {
    val month = YearMonth.from(date)
    val start = widgetWeek(month.atDay(1)).first()
    val end = widgetWeek(month.atEndOfMonth()).last()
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

private fun WidgetDayTask.label(context: Context): String {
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

@Composable
internal fun WidgetCalendarBody(context: Context, mode: WidgetViewMode, palette: WidgetVisualPalette,
    destination: String, tasks: List<TaskEntity>, workspaceId: String) {
    val state = currentState<Preferences>()
    val today = LocalDate.now()
    val anchor = state[CALENDAR_DATE]?.let(LocalDate::ofEpochDay) ?: today
    val month = showWidgetMonth(mode, LocalSize.current)
    val day = state[CALENDAR_DAY_OPEN] == true
    val locale = context.resources.configuration.locales[0]
    val week = widgetWeek(anchor)
    val monthDates = YearMonth.from(anchor)
    val start = if (day) anchor else if (month) monthDates.atDay(1) else week.first()
    val end = if (day) anchor else if (month) monthDates.atEndOfMonth() else week.last()
    val zone = ZoneId.systemDefault()
    val agenda = remember(tasks, start, end, zone) { widgetAgenda(tasks, start, end, zone) }
    val primary = TextStyle(color = ColorProvider(palette.textPrimary), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    val muted = TextStyle(color = ColorProvider(palette.textSecondary), fontSize = 11.sp)
    val accent = primary.copy(color = ColorProvider(palette.accent))
    val period = when {
        day -> ZeroDateFormatter.formatMonthDayWeekday(anchor, locale)
        month -> ZeroDateFormatter.formatProjectMonth(monthDates, locale)
        else -> {
            val format = DateTimeFormatter.ofPattern("MM/dd", locale)
            context.getString(R.string.weekly_review_dates, start.format(format), end.format(format))
        }
    }
    fun shift(n: Long) = when {
        day -> anchor.plusDays(n)
        month -> anchor.plusMonths(n)
        else -> anchor.plusWeeks(n)
    }

    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        item {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CalendarArrow("‹", context.getString(R.string.cd_prev_period), navigate(shift(-1), day), primary)
                Box(modifier = GlanceModifier.defaultWeight().height(44.dp)
                    .clickable(navigate(null)).semantics { contentDescription = "$period · ${context.getString(R.string.nav_today)}" },
                    contentAlignment = Alignment.Center) {
                    Text(period, style = primary, maxLines = 1)
                }
                CalendarArrow("›", context.getString(R.string.cd_next_period), navigate(shift(1), day), primary)
            }
        }
        if (day || today !in start..end) {
            item {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (day) {
                        Box(GlanceModifier.defaultWeight().height(44.dp).clickable(navigate(anchor)), contentAlignment = Alignment.Center) {
                            Text(context.getString(if (month) R.string.widget_month else R.string.widget_week), style = accent)
                        }
                    }
                    Box(GlanceModifier.defaultWeight().height(44.dp).clickable(navigate(null)), contentAlignment = Alignment.Center) {
                        Text(context.getString(R.string.nav_today), style = accent)
                    }
                }
            }
        }
        if (day) {
            val entries = agenda[anchor].orEmpty()
            if (entries.isEmpty()) item { Text(context.getString(R.string.widget_day_empty), style = muted,
                modifier = GlanceModifier.padding(8.dp)) }
            taskPages(entries, state[TASK_PAGE] ?: 0, context, palette, key = { widgetRowId(it.task.id) }) {
                WidgetTaskRow(context, destination, palette, it.task, workspaceId, scheduleLabel = it.label(context))
            }
        } else if (month) {
            item {
                Row(GlanceModifier.fillMaxWidth()) {
                    DayOfWeek.entries.forEach { weekday ->
                        Box(GlanceModifier.defaultWeight().height(22.dp), contentAlignment = Alignment.Center) {
                            Text(weekday.getDisplayName(java.time.format.TextStyle.NARROW, locale), style = muted)
                        }
                    }
                }
            }
            widgetMonth(anchor).forEach { dates ->
                item(itemId = dates.first().toEpochDay()) {
                    Row(GlanceModifier.fillMaxWidth()) {
                        dates.forEach { date ->
                            if (date.month != anchor.month) Spacer(GlanceModifier.defaultWeight().height(44.dp))
                            else {
                                val count = agenda[date].orEmpty().size
                                val dateLabel = ZeroDateFormatter.formatMonthDayWeekday(date, locale)
                                val description = context.getString(R.string.widget_date_count, dateLabel, count)
                                Column(GlanceModifier.defaultWeight().height(44.dp)
                                    .background(if (date == today) palette.cardSurface else palette.background).cornerRadius(6.dp)
                                    .clickable(navigate(date, day = true)).semantics { contentDescription = description },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                                    Text(date.dayOfMonth.toString(), style = if (date == today) accent else primary)
                                    if (count > 0) Text(count.toString(), style = muted)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            week.forEach { date ->
                item(itemId = date.toEpochDay()) {
                    val entries = agenda[date].orEmpty()
                    Row(GlanceModifier.fillMaxWidth().height(48.dp).clickable(navigate(date, day = true)).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(GlanceModifier.defaultWeight()) {
                            Text(ZeroDateFormatter.formatMonthDayWeekday(date, locale), style = if (date == today) accent else primary)
                            Text(entries.firstOrNull()?.task?.title ?: context.getString(R.string.widget_day_empty),
                                style = muted, maxLines = 1)
                        }
                        Text(entries.size.toString(), style = if (entries.isEmpty()) muted else accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarArrow(symbol: String, description: String, action: Action, style: TextStyle) {
    Box(GlanceModifier.size(44.dp).clickable(action).semantics { contentDescription = description },
        contentAlignment = Alignment.Center) {
        Text(symbol, style = style)
    }
}
