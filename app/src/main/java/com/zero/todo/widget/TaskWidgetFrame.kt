package com.zero.todo.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.data.local.entity.TaskEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

internal data class WidgetControl(val text: String, val description: String, val action: WidgetAction)
internal sealed interface WidgetRow {
    val id: Long
    data class Label(override val id: Long, val text: String, val action: WidgetAction? = null) : WidgetRow
    data class Task(override val id: Long, val taskId: String, val title: String, val meta: String?,
        val completed: Boolean, val priority: Int, val compact: Boolean, val hero: Boolean, val expanded: Boolean) : WidgetRow
    data class Dates(override val id: Long, val cells: List<DateCell>, val height: Int, val lines: Int, val week: Boolean) : WidgetRow
}
internal data class DateCell(val date: LocalDate, val heading: String, val description: String,
    val titles: List<String>, val overflow: String?, val today: Boolean, val enabled: Boolean)

internal data class TaskWidgetFrame(val binding: WidgetBinding, val destination: String,
    val palette: WidgetVisualPalette, val controls: Map<Int, WidgetControl>, val rows: List<WidgetRow>,
    val tools: Boolean, val locked: Boolean, val locale: String, val fontScale: Float)

internal fun widgetDisplayConfig(base: ZeroWidgetConfig, state: Preferences): ZeroWidgetConfig {
    if (state[WIDGET_ALTERNATE_VIEW] != true) return base
    if (base.viewMode.isCalendar) return base.copy(viewMode = WidgetViewMode.LIST)
    return base.copy(viewMode = WidgetViewMode.CALENDAR,
        filterScope = base.filterScope.takeIf { it in calendarScopes } ?: WidgetFilterScope.ALL_ACTIVE)
}

internal fun taskWidgetFrame(context: Context, binding: WidgetBinding, config: ZeroWidgetConfig, state: Preferences,
    size: DpSize, palette: WidgetVisualPalette, header: String, tasks: List<TaskEntity>,
    today: LocalDate, undo: String?, firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): TaskWidgetFrame {
    val locale = context.resources.configuration.locales[0]
    val scale = context.resources.configuration.fontScale
    val destination = WidgetTaskQueryEngine.destinationStorageKey(config)
    val locked = binding.workspace == GUEST_WORKSPACE
    val controls = mutableMapOf<Int, WidgetControl>()
    val rows = mutableListOf<WidgetRow>()
    fun control(id: Int, label: String, description: String, action: WidgetAction) {
        controls[id] = WidgetControl(label, description, action)
    }
    fun nav(move: WidgetMove, value: Long = 0) = WidgetAction(WidgetClick.NAVIGATE, nav = WidgetNavigation(move, value, binding.revision))
    val calendar = config.viewMode.isCalendar
    val narrow = calendar && size.width < 300.dp
    val tools = !locked && narrow && state[WIDGET_TOOLS] == true
    val anchor = state[CALENDAR_DATE]?.let(LocalDate::ofEpochDay) ?: today
    val day = calendar && state[CALENDAR_DAY_OPEN] == true
    val month = showWidgetMonth(config.viewMode, size)
    val week = widgetWeek(anchor, firstDayOfWeek)
    val selectedId = state[WIDGET_DETAIL_TASK]?.takeIf { state[WIDGET_DETAIL_WORKSPACE] == binding.workspace }
    if (locked) {
        val label = context.getString(R.string.cloud_welcome)
        control(R.id.wt_title, label, label, WidgetAction(WidgetClick.LAUNCH))
        control(R.id.wt_empty_hit, "", label, WidgetAction(WidgetClick.LAUNCH))
    } else {
        if (calendar) {
            val step = if (day) WidgetMove.DAY else if (month) WidgetMove.MONTH else WidgetMove.WEEK
            val fmt = DateTimeFormatter.ofPattern("M/d", locale)
            val title = when {
                day -> ZeroDateFormatter.formatMonthDayWeekday(anchor, locale)
                month -> ZeroDateFormatter.formatProjectMonth(YearMonth.from(anchor), locale)
                size.width < 235.dp -> week.first().format(fmt)
                else -> context.getString(R.string.weekly_review_dates, week.first().format(fmt), week.last().format(fmt))
            }
            control(R.id.wt_prev, "‹", context.getString(R.string.cd_prev_period), nav(step, -1))
            control(R.id.wt_next, "›", context.getString(R.string.cd_next_period), nav(step, 1))
            control(R.id.wt_title, title, "$title · ${context.getString(R.string.nav_today)}", nav(WidgetMove.TODAY))
        } else {
            val label = "$header  ${tasks.count { !it.isCompleted }.toString().padStart(2, '0')}"
            control(R.id.wt_title, label, header, WidgetAction(WidgetClick.LAUNCH))
        }
        val toggle = context.getString(if (calendar) R.string.widget_view_list else R.string.nav_calendar)
        val switchAction = nav(WidgetMove.SWITCH, if (state[WIDGET_ALTERNATE_VIEW] == true) 0 else 1)
        if (narrow) control(R.id.wt_more, "⋯", context.getString(R.string.more_options),
            WidgetAction(WidgetClick.TOOLS, if (tools) "0" else "1"))
        if (!narrow || tools) {
            control(if (tools) R.id.wt_alt_switch else R.id.wt_switch,
                if (tools) toggle else if (calendar) "≡" else "▦", toggle, switchAction)
            control(if (tools) R.id.wt_alt_settings else R.id.wt_settings, "", context.getString(R.string.widget_cd_configure),
                WidgetAction(WidgetClick.SETTINGS))
            control(if (tools) R.id.wt_alt_capture else R.id.wt_capture, "+", context.getString(R.string.widget_quick_capture_label),
                WidgetAction(WidgetClick.CAPTURE))
        }
        if (undo != null) {
            val label = context.getString(R.string.widget_undo_completion)
            control(R.id.wt_undo, label, label, WidgetAction(WidgetClick.UNDO, undo))
        }
        val page = state[TASK_PAGE] ?: 0
        fun taskRow(t: TaskEntity, schedule: String? = null, hero: Boolean = false) {
            val expanded = selectedId == t.id
            val detail = if (expanded) listOfNotNull(t.firstStep?.takeIf(String::isNotBlank),
                t.description.takeIf(String::isNotBlank)).joinToString("\n").take(1200) else ""
            val meta = schedule ?: if (hero && !t.firstStep.isNullOrBlank()) t.firstStep else
                t.dueDate?.takeUnless { t.isAllDay }?.let { android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(it)) }
                    ?: t.estimatedMinutes?.takeIf { it > 0 }?.let { context.getString(R.string.widget_minutes, it) }
            rows.add(WidgetRow.Task(widgetRowId(t.id), t.id, t.title.take(500),
                listOfNotNull(meta, detail.takeIf(String::isNotEmpty)).distinct().joinToString("\n").ifBlank { null },
                t.isCompleted, t.priority, config.viewMode == WidgetViewMode.COMPACT, hero, expanded))
            if (expanded) {
                val label = context.getString(R.string.cd_open_task_detail)
                control(if (size.height < 160.dp) R.id.wt_title else R.id.wt_open, label, "$label · ${t.title}", WidgetAction(WidgetClick.LAUNCH, t.id))
            }
        }
        fun <T> pageRows(items: List<T>, render: (T) -> Unit) {
            if (items.isEmpty()) return
            val last = items.lastIndex / 40
            val current = page.coerceIn(0, last)
            fun button(id: Long, label: Int, step: Long) {
                val cmd = WidgetNavigation(WidgetMove.PAGE, step, binding.revision, last, if (day) anchor.toEpochDay() else Long.MIN_VALUE)
                rows.add(WidgetRow.Label(id, context.getString(label), WidgetAction(WidgetClick.NAVIGATE, nav = cmd)))
            }
            if (current > 0) button(-11, R.string.widget_previous_tasks, -1)
            items.subList(current * 40, minOf(items.size, (current + 1) * 40)).forEach(render)
            if (current < last) button(-12, R.string.widget_next_tasks, 1)
        }
        if (calendar) {
            val dates = if (!day && month) widgetMonth(anchor, firstDayOfWeek) else listOf(week)
            val agenda = widgetAgenda(tasks, if (day) anchor else dates.first().first(), if (day) anchor else dates.last().last())
            if (day) {
                rows.add(WidgetRow.Label(-22, context.getString(if (month) R.string.widget_month else R.string.widget_week), nav(WidgetMove.OVERVIEW)))
                val events = agenda[anchor].orEmpty()
                if (events.isEmpty()) rows.add(WidgetRow.Label(-23, context.getString(R.string.widget_day_empty)))
                pageRows(events) { taskRow(it.task, it.label(context)) }
            } else {
                val height = (size.height.value.toInt() - 50 - (if (undo != null) 44 else 0) - (if (tools) 44 else 0)).coerceAtLeast(1)
                val lines = if (size.height.value >= 200 * scale) 2 else 1
                val slots = ((height - ceil(32 * scale)) / ceil((3 + 13 * lines) * scale)).toInt().coerceIn(1, 7)
                dates.forEach { strip ->
                    val cells = strip.map { date ->
                        val entries = agenda[date].orEmpty()
                        val visible = if (entries.size > slots) (slots - 1).coerceAtLeast(1) else slots
                        val titles = if (month) emptyList() else entries.take(visible).map { it.task.title.take(180) }
                        val heading = weekDayHeading(date, locale, size.width >= 280.dp)
                        val label = when {
                            month && date.month != anchor.month -> if (strip == dates.first()) heading else ""
                            month -> if (strip == dates.first()) "$heading\n${date.dayOfMonth}" else date.dayOfMonth.toString()
                            slots == 1 -> context.getString(R.string.widget_week_compact_date, weekDayHeading(date, locale, false), date.dayOfMonth)
                            else -> "$heading\n${date.dayOfMonth}"
                        }
                        val extra = when {
                            month -> entries.size.takeIf { it > 0 && date.month == anchor.month }?.toString()
                            entries.size > titles.size -> context.getString(R.string.widget_week_overflow, entries.size - titles.size)
                            else -> null
                        }
                        val desc = context.getString(R.string.widget_date_count, ZeroDateFormatter.formatMonthDayWeekday(date, locale), entries.size)
                        DateCell(date, label, (listOf(desc) + titles).joinToString("\n"), titles, extra, date == today, !month || date.month == anchor.month)
                    }
                    rows.add(WidgetRow.Dates(if (month) widgetRowId("calendar-week:${strip.first()}") else -20, cells,
                        if (month) 44 else height, lines, !month))
                }
            }
        } else if (tasks.isEmpty()) {
            val label = context.getString(if (config.filterScope == WidgetFilterScope.TODAY) R.string.widget_today_empty else R.string.widget_empty_filtered)
            rows.add(WidgetRow.Label(-25, label))
            control(R.id.wt_empty_hit, "", "$label · ${context.getString(R.string.widget_quick_capture_label)}", WidgetAction(WidgetClick.CAPTURE))
        } else if (config.viewMode == WidgetViewMode.FOCUS_NOW) {
            taskRow(tasks.first(), hero = true)
            if (tasks.size > 1) rows.add(WidgetRow.Label(-26, context.getString(R.string.widget_up_next)))
            pageRows(tasks.drop(1)) { taskRow(it) }
        } else pageRows(tasks) { taskRow(it) }
    }
    return TaskWidgetFrame(binding, destination, palette, controls, rows, tools, locked, locale.toLanguageTag(), scale)
}
