package com.zero.todo.feature.taskdetail

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun TaskPlanDialog(
    initialDate: LocalDate,
    initialStartMinute: Int?,
    estimatedMinutes: Int?,
    onSave: (LocalDate, Int?) -> Unit,
    onClear: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var dateIso by rememberSaveable { mutableStateOf(initialDate.toString()) }
    var startMinute by rememberSaveable { mutableStateOf(initialStartMinute) }
    val date = LocalDate.parse(dateIso)
    val timeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan_task_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.plan_independent_hint))
                TextButton(onClick = {
                    DatePickerDialog(context, { _, year, month, day ->
                        dateIso = LocalDate.of(year, month + 1, day).toString()
                    }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                }) {
                    Text(ZeroDateFormatter.formatMonthDayWeekday(date, locale))
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = {
                        val initial = startMinute ?: 9 * 60
                        TimePickerDialog(context, { _, hour, minute ->
                            startMinute = hour * 60 + minute
                        }, initial / 60, initial % 60, android.text.format.DateFormat.is24HourFormat(context)).show()
                    }) {
                        val start = startMinute?.let { LocalTime.of(it / 60, it % 60) }
                        Text(
                            if (start != null && estimatedMinutes != null) {
                                stringResource(
                                    R.string.plan_time_range,
                                    start.format(timeFormatter),
                                    start.plusMinutes(estimatedMinutes.toLong()).format(timeFormatter)
                                )
                            } else {
                                start?.format(timeFormatter) ?: stringResource(R.string.plan_choose_start)
                            }
                        )
                    }
                    if (startMinute != null) {
                        TextButton(onClick = { startMinute = null }) {
                            Text(stringResource(R.string.plan_clear_start))
                        }
                    }
                }
                if (onClear != null) {
                    TextButton(onClick = onClear) { Text(stringResource(R.string.plan_remove)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(date, startMinute) }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
