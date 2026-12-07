package com.zero.todo.core.designsystem

import android.content.Context
import android.os.Vibrator
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.data.preferences.SharedPrefsUserPreferencesRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZeroHapticsTest {

    @Test
    fun `HapticIntensity fromStorage maps enum values and legacy boolean fallbacks`() {
        assertEquals(HapticIntensity.OFF, HapticIntensity.fromStorage("off"))
        assertEquals(HapticIntensity.LIGHT, HapticIntensity.fromStorage("LIGHT"))
        assertEquals(HapticIntensity.MEDIUM, HapticIntensity.fromStorage("Medium"))
        assertEquals(HapticIntensity.STRONG, HapticIntensity.fromStorage("STRONG"))
        assertEquals(HapticIntensity.MEDIUM, HapticIntensity.fromStorage(null, fallbackEnabled = true))
        assertEquals(HapticIntensity.OFF, HapticIntensity.fromStorage(null, fallbackEnabled = false))
        assertEquals(HapticIntensity.OFF, HapticIntensity.fromStorage("unknown", fallbackEnabled = false))
    }

    @Test
    fun `SharedPrefsUserPreferencesRepository migrates legacy boolean and persists intensity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences(
            SharedPrefsUserPreferencesRepository.PREFS_NAME,
            Context.MODE_PRIVATE
        )
        prefs.edit().clear().putBoolean("haptics_enabled", false).commit()

        val migratedRepo = SharedPrefsUserPreferencesRepository(context)
        assertEquals(HapticIntensity.OFF, migratedRepo.preferences.value.hapticIntensity)
        assertFalse(migratedRepo.preferences.value.hapticsEnabled)

        migratedRepo.setHapticIntensity(HapticIntensity.STRONG)
        assertEquals(HapticIntensity.STRONG, migratedRepo.preferences.value.hapticIntensity)
        assertTrue(migratedRepo.preferences.value.hapticsEnabled)

        val reloadedRepo = SharedPrefsUserPreferencesRepository(context)
        assertEquals(HapticIntensity.STRONG, reloadedRepo.preferences.value.hapticIntensity)
    }

    @Test
    fun `ZeroHaptics scales duration by intensity and respects OFF and preview`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vibrator = requireNotNull(ZeroHaptics.resolveVibrator(context))
        val shadow = shadowOf(vibrator)
        shadow.setHasVibrator(true)

        for (amplitudeControl in listOf(true, false)) {
            shadow.setHasAmplitudeControl(amplitudeControl)

            val off = ZeroHaptics(vibrator, null, HapticIntensity.OFF)
            vibrator.cancel()
            off.taskComplete()
            assertFalse("OFF must not vibrate", shadow.isVibrating)

            off.preview(HapticIntensity.STRONG)
            assertTrue("preview(STRONG) must vibrate even from OFF", shadow.isVibrating)
            val previewMs = shadow.milliseconds

            val light = ZeroHaptics(vibrator, null, HapticIntensity.LIGHT)
            vibrator.cancel()
            light.taskComplete()
            assertTrue(shadow.isVibrating)
            val lightMs = shadow.milliseconds

            val medium = ZeroHaptics(vibrator, null, HapticIntensity.MEDIUM)
            vibrator.cancel()
            medium.taskComplete()
            assertTrue(shadow.isVibrating)
            val mediumMs = shadow.milliseconds

            val strong = ZeroHaptics(vibrator, null, HapticIntensity.STRONG)
            vibrator.cancel()
            strong.taskComplete()
            assertTrue(shadow.isVibrating)
            val strongMs = shadow.milliseconds

            assertTrue("Expected 0 < light ($lightMs) < medium ($mediumMs) < strong ($strongMs)",
                0L < lightMs && lightMs < mediumMs && mediumMs < strongMs)
            assertEquals(strongMs, previewMs)

            vibrator.cancel()
            medium.confirm()
            assertTrue(shadow.isVibrating)
            assertTrue((shadow.pattern?.size ?: 0) >= 4)
        }
    }

    @Test
    fun `ZeroHaptics falls back to Compose HapticFeedback when vibrator is unavailable`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vibrator = requireNotNull(ZeroHaptics.resolveVibrator(context))
        shadowOf(vibrator).setHasVibrator(false)

        val recorded = mutableListOf<HapticFeedbackType>()
        val composeFallback = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                recorded.add(hapticFeedbackType)
            }
        }

        ZeroHaptics(vibrator, composeFallback, HapticIntensity.OFF).taskComplete()
        assertTrue(recorded.isEmpty())

        ZeroHaptics(vibrator, composeFallback, HapticIntensity.STRONG).reorderTick()
        assertEquals(listOf(HapticFeedbackType.TextHandleMove), recorded)

        ZeroHaptics(vibrator, composeFallback, HapticIntensity.MEDIUM).taskComplete()
        assertEquals(listOf(HapticFeedbackType.TextHandleMove, HapticFeedbackType.LongPress), recorded)
    }
}
