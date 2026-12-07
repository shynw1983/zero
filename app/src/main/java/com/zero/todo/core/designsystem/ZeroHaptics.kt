package com.zero.todo.core.designsystem

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

enum class HapticIntensity {
    OFF,
    LIGHT,
    MEDIUM,
    STRONG;

    val isEnabled: Boolean
        get() = this != OFF

    companion object {
        fun fromStorage(raw: String?, fallbackEnabled: Boolean = true): HapticIntensity =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: if (fallbackEnabled) MEDIUM else OFF
    }
}

val LocalZeroHapticsEnabled = staticCompositionLocalOf { true }
val LocalZeroHapticIntensity = staticCompositionLocalOf { HapticIntensity.MEDIUM }

private enum class HapticCue {
    TASK_COMPLETE,
    REORDER_TICK,
    CONFIRM,
    HEAVY_CLICK,
    GENTLE_PROMPT,
    REJECT
}

/**
 * Tactile feedback utility tailored to ZERO's Near-Future Minimalism interactions:
 * - Crisp pulse on task completion / swipe threshold snap
 * - Subtle tick on drag-and-drop reorder crossings
 * - Double-pulse on undo / voice capture activation
 * - Heavy snap on focus timer completion
 */
@Immutable
class ZeroHaptics(
    private val vibrator: Vibrator?,
    private val composeHaptic: HapticFeedback?,
    private val intensity: HapticIntensity = HapticIntensity.MEDIUM
) {
    constructor(
        vibrator: Vibrator?,
        composeHaptic: HapticFeedback?,
        enabled: Boolean
    ) : this(
        vibrator = vibrator,
        composeHaptic = composeHaptic,
        intensity = if (enabled) HapticIntensity.MEDIUM else HapticIntensity.OFF
    )

    /** Crisp mechanical click for task completion or swipe-to-complete snap. */
    fun taskComplete() = trigger(HapticCue.TASK_COMPLETE)

    /** Subtle mechanical tick for drag-and-drop reordering and tree snap points. */
    fun reorderTick() = trigger(HapticCue.REORDER_TICK)

    /** Short crisp confirmation for quick-input capture or undo action. */
    fun confirm() = trigger(HapticCue.CONFIRM)

    /** Stronger tactile click for entering voice capture or finishing a focus session. */
    fun heavyClick() = trigger(HapticCue.HEAVY_CLICK)

    /** Gentle tactile pulse used when the 2-Minute Starter finishes and invites seamless Pomodoro transition. */
    fun gentlePrompt() = trigger(HapticCue.GENTLE_PROMPT)

    /** Gentle resistance feedback when rejecting an invalid drop target (e.g., folder cycle). */
    fun reject() = trigger(HapticCue.REJECT)

    /** Plays a sample cue at [target] intensity immediately (e.g. when selecting a level in Settings). */
    fun preview(target: HapticIntensity) {
        if (!target.isEnabled) return
        ZeroHaptics(vibrator, composeHaptic, target).taskComplete()
    }

    private fun trigger(cue: HapticCue) {
        if (!intensity.isEnabled) return
        val composeFallback = when (cue) {
            HapticCue.REORDER_TICK, HapticCue.GENTLE_PROMPT -> HapticFeedbackType.TextHandleMove
            HapticCue.TASK_COMPLETE, HapticCue.CONFIRM, HapticCue.HEAVY_CLICK, HapticCue.REJECT -> HapticFeedbackType.LongPress
        }
        val vib = vibrator
        if (vib != null && vib.hasVibrator()) {
            try {
                val effect = buildEffect(cue, intensity, vib.hasAmplitudeControl())
                dispatchVibration(vib, effect)
                return
            } catch (_: SecurityException) {
                // Fall back to Compose HapticFeedback if VIBRATE permission is unavailable.
            }
        }
        composeHaptic?.performHapticFeedback(composeFallback)
    }

    private fun dispatchVibration(vib: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
                vib.vibrate(effect, attrs)
                return
            } catch (_: NoSuchMethodError) {
                // Fall back to 1-arg vibrate on older shadows/stubs.
            }
        }
        @Suppress("DEPRECATION")
        vib.vibrate(effect)
    }

    private fun buildEffect(
        cue: HapticCue,
        level: HapticIntensity,
        hasAmplitudeControl: Boolean
    ): VibrationEffect = when (cue) {
        HapticCue.TASK_COMPLETE -> oneShot(
            durationMs = when (level) {
                HapticIntensity.LIGHT -> 15L
                HapticIntensity.MEDIUM -> 25L
                HapticIntensity.STRONG -> 38L
                HapticIntensity.OFF -> 0L
            },
            amplitude = when (level) {
                HapticIntensity.LIGHT -> 150
                HapticIntensity.MEDIUM -> 220
                HapticIntensity.STRONG -> 255
                HapticIntensity.OFF -> 1
            },
            hasAmplitudeControl = hasAmplitudeControl
        )

        HapticCue.REORDER_TICK -> oneShot(
            durationMs = when (level) {
                HapticIntensity.LIGHT -> 8L
                HapticIntensity.MEDIUM -> 14L
                HapticIntensity.STRONG -> 22L
                HapticIntensity.OFF -> 0L
            },
            amplitude = when (level) {
                HapticIntensity.LIGHT -> 90
                HapticIntensity.MEDIUM -> 165
                HapticIntensity.STRONG -> 230
                HapticIntensity.OFF -> 1
            },
            hasAmplitudeControl = hasAmplitudeControl
        )

        HapticCue.HEAVY_CLICK -> oneShot(
            durationMs = when (level) {
                HapticIntensity.LIGHT -> 22L
                HapticIntensity.MEDIUM -> 34L
                HapticIntensity.STRONG -> 50L
                HapticIntensity.OFF -> 0L
            },
            amplitude = when (level) {
                HapticIntensity.LIGHT -> 185
                HapticIntensity.MEDIUM -> 245
                HapticIntensity.STRONG -> 255
                HapticIntensity.OFF -> 1
            },
            hasAmplitudeControl = hasAmplitudeControl
        )

        HapticCue.CONFIRM -> waveform(
            timings = when (level) {
                HapticIntensity.LIGHT -> longArrayOf(0L, 10L, 36L, 12L)
                HapticIntensity.MEDIUM -> longArrayOf(0L, 15L, 38L, 20L)
                HapticIntensity.STRONG -> longArrayOf(0L, 22L, 40L, 28L)
                HapticIntensity.OFF -> longArrayOf(0L)
            },
            amplitudes = when (level) {
                HapticIntensity.LIGHT -> intArrayOf(0, 105, 0, 130)
                HapticIntensity.MEDIUM -> intArrayOf(0, 180, 0, 215)
                HapticIntensity.STRONG -> intArrayOf(0, 240, 0, 255)
                HapticIntensity.OFF -> intArrayOf(0)
            },
            hasAmplitudeControl = hasAmplitudeControl
        )

        HapticCue.GENTLE_PROMPT -> waveform(
            timings = when (level) {
                HapticIntensity.LIGHT -> longArrayOf(0L, 14L, 85L, 20L)
                HapticIntensity.MEDIUM -> longArrayOf(0L, 22L, 85L, 32L)
                HapticIntensity.STRONG -> longArrayOf(0L, 32L, 85L, 44L)
                HapticIntensity.OFF -> longArrayOf(0L)
            },
            amplitudes = when (level) {
                HapticIntensity.LIGHT -> intArrayOf(0, 75, 0, 110)
                HapticIntensity.MEDIUM -> intArrayOf(0, 145, 0, 195)
                HapticIntensity.STRONG -> intArrayOf(0, 215, 0, 255)
                HapticIntensity.OFF -> intArrayOf(0)
            },
            hasAmplitudeControl = hasAmplitudeControl
        )

        HapticCue.REJECT -> waveform(
            timings = when (level) {
                HapticIntensity.LIGHT -> longArrayOf(0L, 10L, 35L, 10L)
                HapticIntensity.MEDIUM -> longArrayOf(0L, 16L, 36L, 16L)
                HapticIntensity.STRONG -> longArrayOf(0L, 24L, 38L, 24L)
                HapticIntensity.OFF -> longArrayOf(0L)
            },
            amplitudes = when (level) {
                HapticIntensity.LIGHT -> intArrayOf(0, 105, 0, 105)
                HapticIntensity.MEDIUM -> intArrayOf(0, 185, 0, 185)
                HapticIntensity.STRONG -> intArrayOf(0, 245, 0, 245)
                HapticIntensity.OFF -> intArrayOf(0)
            },
            hasAmplitudeControl = hasAmplitudeControl
        )
    }

    private fun oneShot(durationMs: Long, amplitude: Int, hasAmplitudeControl: Boolean): VibrationEffect {
        val amp = if (hasAmplitudeControl) amplitude.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
        return VibrationEffect.createOneShot(durationMs.coerceAtLeast(1L), amp)
    }

    private fun waveform(timings: LongArray, amplitudes: IntArray, hasAmplitudeControl: Boolean): VibrationEffect =
        if (hasAmplitudeControl) {
            VibrationEffect.createWaveform(timings, amplitudes, -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }

    companion object {
        fun resolveVibrator(context: Context): Vibrator? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }
    }
}

@Composable
fun rememberZeroHaptics(): ZeroHaptics {
    val context = LocalContext.current.applicationContext
    val composeHaptic = LocalHapticFeedback.current
    val enabled = LocalZeroHapticsEnabled.current
    val intensity = LocalZeroHapticIntensity.current
    val effectiveIntensity = if (!enabled) HapticIntensity.OFF else intensity
    return remember(context, composeHaptic, effectiveIntensity) {
        ZeroHaptics(
            vibrator = ZeroHaptics.resolveVibrator(context),
            composeHaptic = composeHaptic,
            intensity = effectiveIntensity
        )
    }
}
