package com.zero.todo.feature.taskdetail

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroDimens
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerBottom
import com.zero.todo.core.designsystem.hairlineDividerTop
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun TaskPlanRow(
    plannedDate: LocalDate?,
    startMinute: Int?,
    onClick: () -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateLabel = plannedDate?.let { formatPlanDate(it, locale) }
    val time = startMinute.toPlanTime()
    val summary = when {
        dateLabel == null -> stringResource(R.string.plan_unset)
        time == null -> dateLabel
        else -> stringResource(R.string.plan_date_and_time, dateLabel, time.format(planTimeFormatter(locale)))
    }
    TaskSummaryField(stringResource(R.string.plan_task_title), summary, plannedDate != null, onClick)
}

// All three controls share the tallest value's height, including when a localized date wraps.
@Composable
internal fun TaskTimingGrid(content: @Composable () -> Unit) {
    val colors = ZeroTheme.colors
    val minimumGridWidth = 252.dp
    Layout(
        content = content,
        modifier = Modifier.fillMaxWidth()
            .hairlineDividerTop(color = colors.hairlineBorder.copy(alpha = 0.7f))
            .hairlineDividerBottom(color = colors.hairlineBorder.copy(alpha = 0.7f))
            .drawWithContent {
                drawContent()
                val stacked = size.width < minimumGridWidth.toPx() * fontScale
                for (i in 1..2) {
                    val x = size.width * i / 3
                    val y = size.height * i / 3
                    val start = if (stacked) Offset(0f, y) else Offset(x, 0f)
                    val end = if (stacked) Offset(size.width, y) else Offset(x, size.height)
                    drawLine(colors.hairlineBorder, start, end, ZeroDimens.HairlineWidth.toPx())
                }
            }
    ) { cells, constraints ->
        val width = constraints.maxWidth
        val stacked = width < minimumGridWidth.toPx() * fontScale
        val columns = if (stacked) 1 else 3
        fun cellWidth(i: Int) = width * (i % columns + 1) / columns - width * (i % columns) / columns
        val height = cells.mapIndexed { i, cell -> cell.maxIntrinsicHeight(cellWidth(i)) }.max()
        val placeables = cells.mapIndexed { i, cell -> cell.measure(Constraints.fixed(cellWidth(i), height)) }
        layout(width, if (stacked) height * cells.size else height) {
            placeables.forEachIndexed { i, cell -> cell.placeRelative(width * (i % columns) / columns, height * (i / columns)) }
        }
    }
}

@Composable
internal fun TaskSummaryField(label: String, value: String, active: Boolean, onClick: () -> Unit) {
    val colors = ZeroTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
        Text(value, color = if (active) colors.accent else colors.textMuted, style = ZeroTheme.tabularTypography.dateCompact)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskPlanDialog(
    initialDate: LocalDate,
    initialStartMinute: Int?,
    estimatedMinutes: Int?,
    onSave: (LocalDate, Int?) -> Unit,
    onClear: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val colors = ZeroTheme.colors
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var dateIso by rememberSaveable { mutableStateOf(initialDate.toString()) }
    var startMinute by rememberSaveable { mutableStateOf(initialStartMinute?.takeIf { it in 0 until 1440 }) }
    val date = LocalDate.parse(dateIso)
    val start = startMinute.toPlanTime()
    val timeFormatter = planTimeFormatter(locale)
    val timeSummary = when {
        start == null -> stringResource(R.string.plan_unset)
        estimatedMinutes == null -> start.format(timeFormatter)
        else -> stringResource(
            R.string.plan_time_range,
            start.format(timeFormatter),
            start.plusMinutes(estimatedMinutes.toLong()).format(timeFormatter)
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ZeroCardShape)
                .background(colors.surfaceElevated)
                .hairlineBorder(shape = ZeroCardShape)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.plan_task_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = stringResource(R.string.plan_independent_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ZeroSmallShape)
                    .background(colors.surface)
                    .hairlineBorder(shape = ZeroSmallShape)
            ) {
                TaskDetailValueRow(
                    icon = Icons.Rounded.CalendarMonth,
                    label = stringResource(R.string.plan_date_label),
                    value = formatPlanDate(date, locale),
                    active = true,
                    onClick = {
                        DatePickerDialog(context, { _, year, month, day ->
                            dateIso = LocalDate.of(year, month + 1, day).toString()
                        }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                    }
                )
                TaskDetailValueRow(
                    icon = Icons.Rounded.Schedule,
                    label = stringResource(R.string.plan_start_time_label),
                    value = timeSummary,
                    active = start != null,
                    onClick = {
                        val initial = start ?: LocalTime.of(9, 0)
                        TimePickerDialog(context, { _, hour, minute ->
                            startMinute = hour * 60 + minute
                        }, initial.hour, initial.minute, DateFormat.is24HourFormat(context)).show()
                    },
                    modifier = Modifier.hairlineDividerTop()
                )
            }
            if (start != null || onClear != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (start != null) {
                        TextButton(
                            onClick = { startMinute = null },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = ZeroSmallShape
                        ) {
                            Text(stringResource(R.string.plan_clear_start), color = colors.textSecondary)
                        }
                    }
                    if (onClear != null) {
                        TextButton(
                            onClick = onClear,
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = ZeroSmallShape
                        ) {
                            Text(stringResource(R.string.plan_remove), color = colors.priorityUrgent)
                        }
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().hairlineDividerTop().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = ZeroSmallShape
                ) {
                    Text(stringResource(R.string.action_cancel), color = colors.textSecondary)
                }
                Button(
                    onClick = { onSave(date, startMinute) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = ZeroSmallShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentSubtle,
                        contentColor = colors.accent
                    )
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskDetailValueRow(
    icon: ImageVector,
    label: String,
    value: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) colors.accent else colors.textMuted,
            modifier = Modifier.size(15.dp)
        )
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
                modifier = Modifier.padding(end = 8.dp).align(Alignment.CenterVertically)
            )
            Text(
                text = value,
                style = ZeroTheme.tabularTypography.dateCompact,
                color = if (active) colors.accent else colors.textMuted,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}

private fun Int?.toPlanTime(): LocalTime? =
    this?.takeIf { it in 0 until 1440 }?.let { LocalTime.of(it / 60, it % 60) }

private fun planTimeFormatter(locale: Locale): DateTimeFormatter =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)

private fun formatPlanDate(date: LocalDate, locale: Locale): String =
    if (date.year == LocalDate.now().year) {
        ZeroDateFormatter.formatMonthDayWeekday(date, locale)
    } else {
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }
