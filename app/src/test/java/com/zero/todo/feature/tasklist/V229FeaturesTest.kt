package com.zero.todo.feature.tasklist

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.data.cloud.SupabaseRealtimeProtocol
import com.zero.todo.data.preferences.SharedPrefsUserPreferencesRepository
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.FocusSession
import com.zero.todo.domain.model.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class V229FeaturesTest {

    @Test
    fun `computeRollingEstimationBias requires sample size and bias threshold`() {
        val now = 1_760_000_000_000L
        val t1 = TaskItem(id = "t1", title = "Spec", estimatedMinutes = 20)
        val t2 = TaskItem(id = "t2", title = "API", estimatedMinutes = 20)
        val singleSession = listOf(
            FocusSession(id = "s1", taskId = "t1", durationSeconds = 30 * 60, mode = FocusMode.POMODORO, completedAt = now - 1000)
        )
        assertNull(computeRollingEstimationBias(listOf(t1, t2), singleSession, now))

        val twoUnderestimated = listOf(
            FocusSession(id = "s1", taskId = "t1", durationSeconds = 30 * 60, mode = FocusMode.POMODORO, completedAt = now - 2000),
            FocusSession(id = "s2", taskId = "t2", durationSeconds = 30 * 60, mode = FocusMode.POMODORO, completedAt = now - 1000)
        )
        val positive = computeRollingEstimationBias(listOf(t1, t2), twoUnderestimated, now)
        assertNotNull(positive)
        assertEquals(2, positive!!.calibratedTaskCount)
        assertEquals(40, positive.totalEstimatedMinutes)
        assertEquals(60, positive.totalActualMinutes)
        assertEquals(50, positive.biasPercent)
        assertEquals(1.5, positive.multiplier, 0.001)

        // Old sessions outside the 30-day window are ignored
        val expiredSessions = twoUnderestimated.map { it.copy(completedAt = now - 35L * 86_400_000L) }
        assertNull(computeRollingEstimationBias(listOf(t1, t2), expiredSessions, now))

        // Extreme underestimation clamps multiplier at 2.5x
        val extreme = listOf(
            FocusSession(id = "s1", taskId = "t1", durationSeconds = 90 * 60, mode = FocusMode.POMODORO, completedAt = now - 2000),
            FocusSession(id = "s2", taskId = "t2", durationSeconds = 90 * 60, mode = FocusMode.POMODORO, completedAt = now - 1000)
        )
        val clamped = computeRollingEstimationBias(listOf(t1, t2), extreme, now)
        assertNotNull(clamped)
        assertEquals(2.5, clamped!!.multiplier, 0.001)

        // Nearly accurate estimates (<15% bias) stay quiet
        val accurate = listOf(
            FocusSession(id = "s1", taskId = "t1", durationSeconds = 21 * 60, mode = FocusMode.POMODORO, completedAt = now - 2000),
            FocusSession(id = "s2", taskId = "t2", durationSeconds = 20 * 60, mode = FocusMode.POMODORO, completedAt = now - 1000)
        )
        assertNull(computeRollingEstimationBias(listOf(t1, t2), accurate, now))
    }

    @Test
    fun `SharedPrefsUserPreferencesRepository persists onboardingCompleted flag`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(SharedPrefsUserPreferencesRepository.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        val initial = SharedPrefsUserPreferencesRepository(context)
        assertFalse(initial.preferences.value.onboardingCompleted)

        initial.setOnboardingCompleted(true)
        assertTrue(initial.preferences.value.onboardingCompleted)
        assertTrue(SharedPrefsUserPreferencesRepository(context).preferences.value.onboardingCompleted)
    }

    @Test
    fun `SupabaseRealtimeProtocol formats join messages, parses events, and frames WebSocket packets`() {
        val uri = SupabaseRealtimeProtocol.buildWebSocketUri("https://example.supabase.co", "sb_publishable_abc")
        assertNotNull(uri)
        assertEquals("wss", uri!!.scheme)
        assertEquals("/realtime/v1/websocket", uri.rawPath)
        assertEquals("apikey=sb_publishable_abc&vsn=1.0.0", uri.rawQuery)

        val join = SupabaseRealtimeProtocol.buildJoinMessage("1", "jwt-token")
        assertTrue(join.contains("realtime:public:zero_sync_signals"))
        assertTrue(join.contains("zero_sync_signals"))
        assertTrue(join.contains("jwt-token"))

        assertTrue(SupabaseRealtimeProtocol.isJoinOk("""{"event":"phx_reply","ref":"1","payload":{"status":"ok"}}""", "1"))
        assertFalse(SupabaseRealtimeProtocol.isJoinOk("""{"event":"phx_reply","ref":"2","payload":{"status":"ok"}}""", "1"))

        assertTrue(SupabaseRealtimeProtocol.isSyncSignalEvent("""{"event":"postgres_changes","payload":{"data":{"table":"zero_sync_signals"}}}"""))
        assertFalse(SupabaseRealtimeProtocol.isSyncSignalEvent("""{"event":"phx_reply","payload":{"status":"ok"}}"""))

        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", SupabaseRealtimeProtocol.computeAcceptKey("dGhlIHNhbXBsZSBub25jZQ=="))

        val payload = "hi".toByteArray(Charsets.UTF_8)
        val mask = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        val frame = SupabaseRealtimeProtocol.encodeMaskedFrame(0x1, payload, mask)
        assertEquals(0x81.toByte(), frame[0])
        assertEquals(0x82.toByte(), frame[1])
        assertEquals(('h'.code xor 0x01).toByte(), frame[6])
        assertEquals(('i'.code xor 0x02).toByte(), frame[7])
    }
}
