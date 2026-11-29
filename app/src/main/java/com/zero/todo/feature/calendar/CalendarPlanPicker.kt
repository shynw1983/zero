package com.zero.todo.feature.calendar

import android.app.TimePickerDialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.domain.model.TaskItem
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun CalendarPlanPicker(
    allTasks: List<TaskItem>,
    date: LocalDate,
    hour: Int,
    onSelect: (TaskItem, LocalDate, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val timeFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    }
    val dateLabel = ZeroDateFormatter.formatMonthDayWeekday(date, locale)
    val context = LocalContext.current
    var minute by rememberSaveable(date, hour) { mutableStateOf(hour * 60) }
    val scheduleLabel = stringResource(R.string.plan_date_and_time, dateLabel, LocalTime.of(minute / 60, minute % 60).format(timeFormat))
    var query by rememberSaveable { mutableStateOf("") }
    var confirmTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    val candidates = remember(allTasks, query) {
        val term = query.trim()
        allTasks.filter { !it.isCompleted && !it.isDeleted && it.title.contains(term, ignoreCase = true) }
            .sortedWith(compareBy<TaskItem>({ it.plannedDate != null }, { it.priority.value }, { it.dueDate ?: Long.MAX_VALUE }))
    }

    fun place(task: TaskItem) {
        onSelect(task, date, minute)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.calendar_plan_slot, scheduleLabel)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    TimePickerDialog(context, { _, h, m -> minute = h * 60 + m }, minute / 60, minute % 60,
                        android.text.format.DateFormat.is24HourFormat(context)).show()
                }) { Text(stringResource(R.string.detail_specific_time) + " · " + LocalTime.of(minute / 60, minute % 60).format(timeFormat)) }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.search_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (candidates.isEmpty()) {
                    Text(stringResource(R.string.vault_filter_no_results))
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(candidates, key = TaskItem::id) { task ->
                            TextButton(
                                onClick = {
                                    if (task.plannedDate != null &&
                                        (task.plannedDate != date.toString() || task.plannedStartMinute != minute)
                                    ) {
                                        confirmTaskId = task.id
                                    } else {
                                        place(task)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(task.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    task.plannedDate?.let { dateIso ->
                                        val previousDate = ZeroDateFormatter.formatMonthDayWeekday(LocalDate.parse(dateIso), locale)
                                        val previousTime = task.plannedStartMinute?.let {
                                            LocalTime.of(it / 60, it % 60).format(timeFormat)
                                        }
                                        val previousPlan = previousTime?.let {
                                            stringResource(R.string.plan_date_and_time, previousDate, it)
                                        } ?: previousDate
                                        Text(
                                            stringResource(R.string.quick_plan_date, previousPlan),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )

    allTasks.firstOrNull { it.id == confirmTaskId && !it.isCompleted && !it.isDeleted }?.let { task ->
        AlertDialog(
            onDismissRequest = { confirmTaskId = null },
            title = { Text(stringResource(R.string.calendar_move_plan)) },
            text = { Text(stringResource(R.string.calendar_move_plan_body, task.title, scheduleLabel)) },
            confirmButton = {
                TextButton(onClick = { place(task) }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmTaskId = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
