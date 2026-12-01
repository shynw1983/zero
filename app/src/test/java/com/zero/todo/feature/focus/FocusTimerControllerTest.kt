package com.zero.todo.feature.focus

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.core.notification.ReminderScheduler
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.preferences.NotificationPreferences
import com.zero.todo.data.repository.FocusRepositoryImpl
import com.zero.todo.data.repository.TaskRepositoryImpl
import com.zero.todo.domain.model.FocusMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocusTimerControllerTest {

    private lateinit var database: ZeroDatabase
    private lateinit var taskRepository: TaskRepositoryImpl
    private lateinit var focusRepository: FocusRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ZeroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        taskRepository = TaskRepositoryImpl(database, database.taskDao(), database.folderDao())
        focusRepository = FocusRepositoryImpl(database.focusSessionDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `switching a paused countdown retains the time already spent`() = runBlocking {
        val task = taskRepository.createTask("Plan")
        var now = 100_000L
        val controller = FocusTimerController(scope = this, focusRepository = focusRepository, wallClockMillis = { now })
        controller.openFocus(task, FocusMode.POMODORO, autoStart = true)
        now += 45_000L
        controller.pause()
        controller.selectMode(FocusMode.STOPWATCH)
        assertEquals(FocusPhase.READY, controller.state.value.phase)
        val sessions = withTimeout(5_000L) { focusRepository.observeSessionsForTask(task.id).first { it.isNotEmpty() } }
        assertEquals(45, sessions.single().durationSeconds)
        assertEquals(FocusMode.POMODORO, sessions.single().mode)
        controller.exitFocus()
    }

    @Test
    fun `reselecting a running or paused mode preserves the session`() = runBlocking {
        val controller = FocusTimerController(scope = this, focusRepository = focusRepository, tickIntervalMs = 20L)
        controller.openFocus(task = null, initialMode = FocusMode.POMODORO, autoStart = true)
        withTimeout(5_000L) { controller.state.first { it.elapsedSeconds > 0 } }
        controller.selectMode(FocusMode.POMODORO)
        assertEquals(FocusPhase.RUNNING, controller.state.value.phase)
        assertTrue(controller.state.value.elapsedSeconds > 0)
        controller.pause()
        val paused = controller.state.value
        controller.selectMode(FocusMode.POMODORO)
        assertEquals(paused, controller.state.value)
        controller.exitFocus()
    }

    @Test
    fun `2-Minute Starter finishes with gentle prompt, persists session, and seamlessly transitions to Pomodoro`() = runBlocking {
        val task = taskRepository.createTask("Overcome procrastination")
        val controller = FocusTimerController(
            scope = this,
            focusRepository = focusRepository,
            twoMinSeconds = 2,
            pomodoroSeconds = 3,
            tickIntervalMs = 20L
        )

        // Start 2-Minute Starter
        controller.openFocus(task = task, initialMode = FocusMode.TWO_MIN_STARTER, autoStart = true)
        val afterTwoMin = withTimeout(5_000L) {
            controller.state.first { it.phase == FocusPhase.TWO_MIN_FINISHED_PROMPT }
        }
        assertEquals(FocusHapticKind.GENTLE_TWO_MIN_DONE, afterTwoMin.hapticKind)
        assertEquals(0, afterTwoMin.remainingSeconds)

        // Verify TWO_MIN_STARTER recorded in Room FocusSessionEntity
        val sessionsAfterStarter = withTimeout(5_000L) {
            focusRepository.observeSessionsForTask(task.id).first { it.size == 1 }
        }
        assertEquals(FocusMode.TWO_MIN_STARTER, sessionsAfterStarter.single().mode)
        assertEquals(2, sessionsAfterStarter.single().durationSeconds)

        // One-tap seamless continuation into 25-minute Pomodoro
        controller.continueToPomodoro()
        assertEquals(FocusMode.POMODORO, controller.state.value.mode)
        assertEquals(FocusPhase.RUNNING, controller.state.value.phase)

        val afterPomodoro = withTimeout(5_000L) {
            controller.state.first { it.phase == FocusPhase.POMODORO_COMPLETED }
        }
        assertEquals(FocusHapticKind.HEAVY_POMODORO_DONE, afterPomodoro.hapticKind)

        // Verify both sessions recorded in FocusSessionEntity
        val allSessions = withTimeout(5_000L) {
            focusRepository.observeSessionsForTask(task.id).first { it.size == 2 }
        }
        assertTrue(allSessions.any { it.mode == FocusMode.TWO_MIN_STARTER })
        assertTrue(allSessions.any { it.mode == FocusMode.POMODORO && it.durationSeconds == 3 })
    }

    @Test
    fun `expired checkpoint restores and records the countdown once even if replayed`() = runBlocking {
        val task = taskRepository.createTask("Persistent focus")
        val checkpoint = ActiveFocusCheckpoint(
            sessionId = "stable-session",
            taskId = task.id,
            mode = FocusMode.POMODORO,
            phase = FocusPhase.RUNNING,
            elapsedSeconds = 300,
            durationSeconds = 1500,
            startedAt = 1_000_000L
        )
        assertEquals(checkpoint, ActiveFocusCheckpoint.decode(checkpoint.encode()))

        repeat(2) {
            val controller = FocusTimerController(
                scope = this,
                focusRepository = focusRepository,
                wallClockMillis = { 2_500_000L }
            )
            controller.restore(checkpoint, task)
            withTimeout(5_000L) {
                controller.state.first { it.phase == FocusPhase.POMODORO_COMPLETED }
            }
        }
        val saved = focusRepository.observeSessionsForTask(task.id).first().single()
        assertEquals("stable-session", saved.id)
        assertEquals(1500, saved.durationSeconds)
        assertEquals(2_200_000L, saved.completedAt)
    }

    @Test
    fun `wall clock anchoring keeps countdown accurate across background or lock screen`() = runBlocking {
        var fakeClockMs = 1_000_000L
        val controller = FocusTimerController(
            scope = this,
            focusRepository = focusRepository,
            twoMinSeconds = 120,
            pomodoroSeconds = 1500,
            tickIntervalMs = 1_000L,
            wallClockMillis = { fakeClockMs }
        )

        controller.openFocus(task = null, initialMode = FocusMode.TWO_MIN_STARTER, autoStart = true)
        // Simulate 45 seconds passing while screen was off / app backgrounded
        fakeClockMs += 45_000L
        controller.syncWithWallClock()
        assertEquals(75, controller.state.value.remainingSeconds)
        assertEquals(45, controller.state.value.elapsedSeconds)

        // Simulate remaining 75+ seconds passing while screen off -> finishes & persists
        fakeClockMs += 80_000L
        controller.syncWithWallClock()
        val done = withTimeout(5_000L) {
            controller.state.first { it.phase == FocusPhase.TWO_MIN_FINISHED_PROMPT }
        }
        assertEquals(0, done.remainingSeconds)
        controller.exitFocus()
    }

    @Test
    fun `ongoing focus notification tracks start pause and completion`() = runBlocking {
        val task = taskRepository.createTask("Deep work")
        val events = mutableListOf<String>()
        val fakeScheduler = object : ReminderScheduler {
            override fun scheduleTaskReminder(taskId: String, title: String, triggerAtMillis: Long) = Unit
            override fun cancelTaskReminder(taskId: String) = Unit
            override fun scheduleFocusAlert(mode: FocusMode, taskTitle: String?, triggerAtMillis: Long) {
                events.add("alert:${mode.name}")
            }
            override fun cancelFocusAlert() {
                events.add("cancelAlert")
            }
            override fun showOngoingFocus(mode: FocusMode, taskTitle: String?, targetOrStartMillis: Long, isCountDown: Boolean) {
                events.add("ongoing:${mode.name}:$isCountDown")
            }
            override fun cancelOngoingFocus() {
                events.add("cancelOngoing")
            }
            override fun syncDailyBriefings(prefs: NotificationPreferences) = Unit
        }
        var now = 1_000_000L
        val controller = FocusTimerController(
            scope = this,
            focusRepository = focusRepository,
            reminderScheduler = fakeScheduler,
            twoMinSeconds = 2,
            pomodoroSeconds = 5,
            tickIntervalMs = 1_000L,
            wallClockMillis = { now }
        )
        controller.openFocus(task, FocusMode.TWO_MIN_STARTER, autoStart = true)
        assertTrue(events.contains("ongoing:TWO_MIN_STARTER:true"))
        controller.pause()
        assertTrue(events.contains("cancelOngoing"))
        events.clear()
        controller.startOrResume()
        assertTrue(events.contains("ongoing:TWO_MIN_STARTER:true"))
        now += 3_000L
        controller.syncWithWallClock()
        withTimeout(5_000L) { controller.state.first { it.phase == FocusPhase.TWO_MIN_FINISHED_PROMPT } }
        assertTrue(events.contains("cancelOngoing"))
        controller.selectMode(FocusMode.STOPWATCH)
        events.clear()
        controller.startOrResume()
        assertTrue(events.contains("ongoing:STOPWATCH:false"))
        controller.exitFocus()
        assertTrue(events.contains("cancelOngoing"))
    }
}
