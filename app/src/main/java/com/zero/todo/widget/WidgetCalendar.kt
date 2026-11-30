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
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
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
import java.util.Locale
import java.util.UUID
import kotlin.math.ceil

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
        if (changed) TodayTasksWidget().update(context, glanceId)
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
internal fun WeekNavigation(context: Context, palette: WidgetVisualPalette, modifier: GlanceModifier,
    openList: Action, scopeTitle: String) {
    val anchor = currentState<Preferences>()[CALENDAR_DATE]?.let(LocalDate::ofEpochDay) ?: LocalDate.now()
    val week = widgetWeek(anchor)
    val locale = context.resources.configuration.locales[0]
    val format = DateTimeFormatter.ofPattern("M/d", locale)
    val period = context.getString(R.string.weekly_review_dates, week.first().format(format), week.last().format(format))
    val currentWeek = LocalDate.now() in week
    val periodAction = if (currentWeek) openList else widgetMove(WidgetMove.TODAY)
    val destination = if (currentWeek) scopeTitle else context.getString(R.string.nav_today)
    val style = TextStyle(color = ColorProvider(palette.textPrimary), fontSize = 12.sp)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        CalendarArrow("‹", context.getString(R.string.cd_prev_period), widgetMove(WidgetMove.WEEK, -1), style)
        Box(GlanceModifier.defaultWeight().height(44.dp).clickable(periodAction)
            .semantics { contentDescription = "$period · $destination" },
            contentAlignment = Alignment.Center) {
            val label = if (LocalSize.current.width < 280.dp) week.first().format(format) else period
            Text(label, style = style, maxLines = 1)
        }
        CalendarArrow("›", context.getString(R.string.cd_next_period), widgetMove(WidgetMove.WEEK, 1), style)
    }
}

internal fun weekDayHeading(date: LocalDate, locale: Locale, wide: Boolean): String =
    date.dayOfWeek.getDisplayName(if (wide) java.time.format.TextStyle.SHORT else java.time.format.TextStyle.NARROW, locale)

@Composable
private fun WeekColumns(
    context: Context, week: List<LocalDate>, agenda: Map<LocalDate, List<WidgetDayTask>>,
    today: LocalDate, palette: WidgetVisualPalette, undoVisible: Boolean
) {
    val size = LocalSize.current
    val locale = context.resources.configuration.locales[0]
    val scale = context.resources.configuration.fontScale
    val titleLines = if (size.height.value >= 200 * scale) 2 else 1
    val titleHeight = ceil((3 + 13 * titleLines) * scale).toInt().coerceAtLeast(1)
    // The shared toolbar, divider and outer padding occupy 55dp. Allow for the transient undo bar.
    val bodyHeight = (size.height.value - 55 - (if (undoVisible) 20 + ceil(20 * scale) else 0f)).coerceAtLeast(1f)
    val available = bodyHeight - ceil(34 * scale)
    val slots = (available / titleHeight).toInt().coerceIn(1, 7)
    val titleStyle = TextStyle(color = ColorProvider(palette.textPrimary), fontSize = 10.sp)
    val secondary = titleStyle.copy(color = ColorProvider(palette.textSecondary))
    Row(GlanceModifier.fillMaxWidth().height(bodyHeight.dp)) {
        week.forEach { date ->
            val entries = agenda[date].orEmpty()
            val shown = if (entries.size > slots) (slots - 1).coerceAtLeast(1) else entries.size
            val hidden = entries.size - shown
            val dateLabel = ZeroDateFormatter.formatMonthDayWeekday(date, locale)
            val description = context.getString(R.string.widget_date_count, dateLabel, entries.size)
            val titles = entries.take(shown).map { it.task.title }
            Column(GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 1.dp)
                .background(if (date == today) palette.cardSurface else palette.background)
                .cornerRadius(5.dp).clickable(widgetMove(WidgetMove.SELECT, date.toEpochDay()))
                .semantics { contentDescription = (listOf(description) + titles).joinToString("\n") }
                .padding(horizontal = 1.dp)) {
                Column(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val dateStyle = titleStyle.copy(color = ColorProvider(if (date == today) palette.accent else palette.textPrimary),
                        fontSize = if (slots == 1) 10.sp else 13.sp, fontWeight = FontWeight.Bold)
                    if (slots == 1) {
                        Text(context.getString(R.string.widget_week_compact_date, weekDayHeading(date, locale, false), date.dayOfMonth),
                            style = dateStyle, maxLines = 1)
                    } else {
                        Text(weekDayHeading(date, locale, size.width >= 280.dp), style = secondary, maxLines = 1)
                        Text(date.dayOfMonth.toString(), style = dateStyle, maxLines = 1)
                    }
                }
                titles.forEach { title ->
                    Box(GlanceModifier.fillMaxWidth().height(titleHeight.dp).padding(bottom = 1.dp)) {
                        Text(title, modifier = GlanceModifier.fillMaxWidth().background(palette.surfaceElevated)
                            .cornerRadius(3.dp).padding(horizontal = 1.dp), style = titleStyle, maxLines = titleLines)
                    }
                }
                if (hidden > 0) {
                    Text(context.getString(R.string.widget_week_overflow, hidden), style = secondary, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun WidgetCalendarBody(context: Context, mode: WidgetViewMode, palette: WidgetVisualPalette,
    destination: String, tasks: List<TaskEntity>, workspaceId: String, undoVisible: Boolean) {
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
    if (!day && !month) {
        LazyColumn(GlanceModifier.fillMaxSize()) {
            item(itemId = -20L) { WeekColumns(context, week, agenda, today, palette, undoVisible) }
        }
        return
    }
    val primary = TextStyle(color = ColorProvider(palette.textPrimary), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    val muted = TextStyle(color = ColorProvider(palette.textSecondary), fontSize = 11.sp)
    val accent = primary.copy(color = ColorProvider(palette.accent))
    val period = when {
        day -> ZeroDateFormatter.formatMonthDayWeekday(anchor, locale)
        else -> ZeroDateFormatter.formatProjectMonth(monthDates, locale)
    }
    val step = if (day) WidgetMove.DAY else WidgetMove.MONTH

    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        item(itemId = -21L) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CalendarArrow("‹", context.getString(R.string.cd_prev_period), widgetMove(step, -1), primary)
                Box(modifier = GlanceModifier.defaultWeight().height(44.dp)
                    .clickable(widgetMove(WidgetMove.TODAY)).semantics { contentDescription = "$period · ${context.getString(R.string.nav_today)}" },
                    contentAlignment = Alignment.Center) {
                    Text(period, style = primary, maxLines = 1)
                }
                CalendarArrow("›", context.getString(R.string.cd_next_period), widgetMove(step, 1), primary)
            }
        }
        if (day || today !in start..end) {
            item(itemId = -22L) {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (day) {
                        Box(GlanceModifier.defaultWeight().height(44.dp).clickable(widgetMove(WidgetMove.OVERVIEW)), contentAlignment = Alignment.Center) {
                            Text(context.getString(if (month) R.string.widget_month else R.string.widget_week), style = accent)
                        }
                    }
                    Box(GlanceModifier.defaultWeight().height(44.dp).clickable(widgetMove(WidgetMove.TODAY)), contentAlignment = Alignment.Center) {
                        Text(context.getString(R.string.nav_today), style = accent)
                    }
                }
            }
        }
        if (day) {
            val entries = agenda[anchor].orEmpty()
            if (entries.isEmpty()) item(itemId = -23L) { Text(context.getString(R.string.widget_day_empty), style = muted,
                modifier = GlanceModifier.padding(8.dp)) }
            taskPages(entries, state[TASK_PAGE] ?: 0, context, palette, key = { widgetRowId(it.task.id) }) {
                WidgetTaskRow(context, destination, palette, it.task, workspaceId, scheduleLabel = it.label(context))
            }
        } else {
            item(itemId = -24L) {
                Row(GlanceModifier.fillMaxWidth()) {
                    DayOfWeek.entries.forEach { weekday ->
                        Box(GlanceModifier.defaultWeight().height(22.dp), contentAlignment = Alignment.Center) {
                            Text(weekday.getDisplayName(java.time.format.TextStyle.NARROW, locale), style = muted)
                        }
                    }
                }
            }
            widgetMonth(anchor).forEach { dates ->
                item(itemId = widgetRowId("calendar-week:${dates.first()}")) {
                    Row(GlanceModifier.fillMaxWidth()) {
                        dates.forEach { date ->
                            if (date.month != anchor.month) Spacer(GlanceModifier.defaultWeight().height(44.dp))
                            else {
                                val count = agenda[date].orEmpty().size
                                val dateLabel = ZeroDateFormatter.formatMonthDayWeekday(date, locale)
                                val description = context.getString(R.string.widget_date_count, dateLabel, count)
                                Column(GlanceModifier.defaultWeight().height(44.dp)
                                    .background(if (date == today) palette.cardSurface else palette.background).cornerRadius(6.dp)
                                    .clickable(widgetMove(WidgetMove.SELECT, date.toEpochDay())).semantics { contentDescription = description },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                                    Text(date.dayOfMonth.toString(), style = if (date == today) accent else primary)
                                    if (count > 0) Text(count.toString(), style = muted)
                                }
                            }
                        }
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
