package com.zero.todo.feature.now

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroMotion
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme

/**
 * Braun / Dieter Rams-inspired precision Day Capacity Micro-Ruler.
 * Renders directly on the open canvas without card borders or verbose banner copy,
 * pairing a 3.dp calibrated dual-tone energy track with crisp tabular telemetry.
 */
@Composable
fun DayCapacityRuler(
    scheduledMinutes: Int,
    capacityMinutes: Int,
    taskCount: Int,
    overdueMinutes: Int = 0,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val safeCapacity = capacityMinutes.coerceAtLeast(60)
    val rawRatio = scheduledMinutes.toFloat() / safeCapacity.toFloat()
    val overdueRatioRaw = overdueMinutes.coerceAtLeast(0).toFloat() / safeCapacity.toFloat()
    val clampedRatio by animateFloatAsState(
        targetValue = rawRatio.coerceIn(0f, 1f),
        animationSpec = ZeroMotion.FloatSpring,
        label = "capacity_ratio"
    )
    val clampedOverdueRatio by animateFloatAsState(
        targetValue = overdueRatioRaw.coerceIn(0f, 1f),
        animationSpec = ZeroMotion.FloatSpring,
        label = "capacity_overdue_ratio"
    )
    val isOverloaded = rawRatio > 1.0f
    val isNearFull = rawRatio >= 0.85f && !isOverloaded

    val barColor by animateColorAsState(
        targetValue = when {
            isOverloaded -> colors.priorityUrgent
            isNearFull -> colors.priorityHigh
            else -> colors.accent
        },
        animationSpec = ZeroMotion.ColorSpring,
        label = "capacity_color"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // 3.dp precision calibrated dual-tone micro-ruler
        val trackColor = colors.hairlineBorder.copy(alpha = if (colors.isDark) 0.7f else 0.85f)
        val tickColor = colors.background.copy(alpha = 0.65f)
        val overdueColor = colors.priorityUrgent
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = radius
            )
            val scheduledWidth = (size.width * clampedRatio).coerceIn(0f, size.width)
            if (scheduledWidth > 0f) {
                drawRoundRect(
                    color = barColor,
                    size = Size(scheduledWidth, size.height),
                    cornerRadius = radius
                )
            }
            if (overdueMinutes > 0 && clampedOverdueRatio > 0f && scheduledWidth < size.width) {
                val overdueWidth = (size.width * clampedOverdueRatio)
                    .coerceAtMost(size.width - scheduledWidth)
                if (overdueWidth > 0f) {
                    drawRoundRect(
                        color = overdueColor,
                        topLeft = Offset(scheduledWidth, 0f),
                        size = Size(overdueWidth, size.height),
                        cornerRadius = radius
                    )
                }
            }
            val subdivisions = 4
            val stroke = 0.75.dp.toPx()
            for (i in 1 until subdivisions) {
                val x = size.width * (i.toFloat() / subdivisions.toFloat())
                drawLine(
                    color = tickColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = stroke
                )
            }
        }

        // Single inline telemetry row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${formatMinutesCompact(scheduledMinutes)} / ${formatMinutesCompact(safeCapacity)}",
                    style = tabular.dateCompact,
                    color = if (isOverloaded) colors.priorityUrgent else colors.textSecondary
                )
                if (overdueMinutes > 0) {
                    Box(
                        modifier = Modifier
                            .clip(ZeroSmallShape)
                            .background(colors.priorityUrgent.copy(alpha = if (colors.isDark) 0.14f else 0.10f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.today_overdue_short, formatMinutesCompact(overdueMinutes)),
                            style = tabular.dateCompact,
                            color = colors.priorityUrgent
                        )
                    }
                }
            }

            Text(
                text = "${(rawRatio * 100f).toInt()}%",
                style = tabular.dateCompact,
                color = if (isOverloaded) colors.priorityUrgent else colors.textMuted
            )
        }
    }
}

private fun formatMinutesCompact(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}
