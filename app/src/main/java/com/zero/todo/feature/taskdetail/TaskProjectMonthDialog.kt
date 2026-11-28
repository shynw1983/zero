package com.zero.todo.feature.taskdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerTop
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.domain.model.TaskItem
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle

@Composable
internal fun TaskProjectMonthRow(month: YearMonth, onClick: () -> Unit) {
    val colors = ZeroTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    TaskDetailValueRow(
        icon = Icons.Rounded.CalendarMonth,
        label = stringResource(R.string.project_month_title),
        value = ZeroDateFormatter.formatProjectMonth(month, locale),
        active = false,
        onClick = onClick,
        modifier = Modifier
            .clip(ZeroCardShape)
            .background(colors.surface)
            .hairlineBorder(shape = ZeroCardShape)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskProjectMonthDialog(
    task: TaskItem,
    currentDate: LocalDate,
    onSave: (YearMonth?) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ZeroTheme.colors
    val haptics = rememberZeroHaptics()
    val locale = LocalConfiguration.current.locales[0]
    val saved = task.rootProjectStartMonth
    val createdMonth = task.createdAt.takeIf { it > 0L }
        ?.let { YearMonth.from(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }
        ?.takeIf { it.year in 1..9999 }
        ?: YearMonth.from(currentDate)
    val initial = saved ?: createdMonth
    var year by rememberSaveable(task.id) { mutableIntStateOf(initial.year) }
    var month by rememberSaveable(task.id) { mutableIntStateOf(initial.monthValue) }
    val selection = YearMonth.of(year, month)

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
            Text(
                text = stringResource(R.string.project_month_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ZeroSmallShape)
                    .background(colors.surface)
                    .hairlineBorder(shape = ZeroSmallShape)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            haptics.reorderTick()
                            year--
                        },
                        enabled = year > 1,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.project_previous_year)
                        )
                    }
                    Text(
                        text = year.toString(),
                        style = ZeroTheme.tabularTypography.counter,
                        color = colors.textPrimary
                    )
                    IconButton(
                        onClick = {
                            haptics.reorderTick()
                            year++
                        },
                        enabled = year < 9999,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.project_next_year)
                        )
                    }
                }
                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Month.values().asList().chunked(3).forEach { quarter ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            quarter.forEach { option ->
                                val selected = month == option.value
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .clip(ZeroSmallShape)
                                        .background(if (selected) colors.accentSubtle else colors.background)
                                        .hairlineBorder(
                                            shape = ZeroSmallShape,
                                            color = if (selected) colors.accent else colors.hairlineBorder
                                        )
                                        .selectable(selected, role = Role.RadioButton) {
                                            haptics.reorderTick()
                                            month = option.value
                                        }
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = option.getDisplayName(TextStyle.SHORT, locale),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) colors.accent else colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (saved != null || selection != createdMonth) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (selection != createdMonth) {
                        TextButton(
                            onClick = {
                                haptics.reorderTick()
                                year = createdMonth.year
                                month = createdMonth.monthValue
                            },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = ZeroSmallShape
                        ) {
                            Text(stringResource(R.string.project_month_use_created), color = colors.textSecondary)
                        }
                    }
                    if (saved != null) {
                        TextButton(
                            onClick = { onSave(null) },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = ZeroSmallShape
                        ) {
                            Text(stringResource(R.string.action_clear), color = colors.textSecondary)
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
                    onClick = { onSave(selection) },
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
