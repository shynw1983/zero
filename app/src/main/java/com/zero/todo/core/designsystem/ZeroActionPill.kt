package com.zero.todo.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ZeroActionPillStyle {
    Tinted,
    Subtle
}

/**
 * Tactile capsule action control that distinguishes clickable text actions from read-only accent metadata
 * while keeping a generous >= 44.dp touch hitbox.
 */
@Composable
fun ZeroActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ZeroActionPillStyle = ZeroActionPillStyle.Tinted,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    accentOverride: Color? = null,
    enabled: Boolean = true,
    minTouchHeight: Dp = ZeroDimens.ToolbarControl,
    pillHeight: Dp = 30.dp,
    maxLines: Int = 1
) {
    val colors = ZeroTheme.colors
    val tintAccent = accentOverride ?: colors.accent
    val bgColor = when (style) {
        ZeroActionPillStyle.Tinted -> tintAccent.copy(alpha = if (colors.isDark) 0.16f else 0.11f)
        ZeroActionPillStyle.Subtle -> colors.surfaceElevated
    }
    val borderColor = when (style) {
        ZeroActionPillStyle.Tinted -> tintAccent.copy(alpha = 0.36f)
        ZeroActionPillStyle.Subtle -> colors.hairlineBorder.copy(alpha = 0.85f)
    }
    val contentColor = when (style) {
        ZeroActionPillStyle.Tinted -> tintAccent
        ZeroActionPillStyle.Subtle -> colors.textPrimary
    }

    Box(
        modifier = modifier
            .heightIn(min = minTouchHeight)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = pillHeight)
                .clip(CircleShape)
                .background(bgColor)
                .hairlineBorder(shape = CircleShape, color = borderColor)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = if (maxLines == 1) Modifier else Modifier.weight(1f, fill = false)
            )
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
