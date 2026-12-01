package com.zero.todo.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.rememberZeroHaptics

@Composable
fun OnboardingGuideDialog(
    onLoadStarterExample: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ZeroTheme.colors
    val haptics = rememberZeroHaptics()
    var step by rememberSaveable { mutableIntStateOf(0) }

    val steps = listOf(
        R.string.onboarding_step1_title to R.string.onboarding_step1_body,
        R.string.onboarding_step2_title to R.string.onboarding_step2_body,
        R.string.onboarding_step3_title to R.string.onboarding_step3_body
    )
    val (titleRes, bodyRes) = steps[step.coerceIn(0, steps.lastIndex)]

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.onboarding_guide_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent
                )
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ZeroCardShape)
                        .background(colors.surface)
                        .hairlineBorder(shape = ZeroCardShape)
                        .padding(14.dp)
                ) {
                    Text(
                        text = stringResource(bodyRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    steps.indices.forEach { index ->
                        val active = index == step
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(if (active) 8.dp else 6.dp)
                                .clip(CircleShape)
                                .background(if (active) colors.accent else colors.hairlineBorder)
                        )
                    }
                }

                if (step == steps.lastIndex) {
                    Spacer(modifier = Modifier.height(2.dp))
                    TextButton(
                        onClick = {
                            haptics.confirm()
                            onLoadStarterExample()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_load_example),
                            color = colors.accent
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (step < steps.lastIndex) {
                TextButton(
                    onClick = {
                        haptics.reorderTick()
                        step++
                    }
                ) {
                    Text(stringResource(R.string.onboarding_step_next))
                }
            } else {
                TextButton(
                    onClick = {
                        haptics.confirm()
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.onboarding_start_btn))
                }
            }
        },
        dismissButton = {
            if (step > 0) {
                TextButton(
                    onClick = {
                        haptics.reorderTick()
                        step--
                    }
                ) {
                    Text(stringResource(R.string.onboarding_step_prev))
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    )
}
