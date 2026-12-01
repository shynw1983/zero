package com.zero.todo.feature.focus

import com.zero.todo.core.notification.NoOpReminderScheduler
import com.zero.todo.core.notification.ReminderScheduler
import com.zero.todo.data.repository.FocusRepository
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.TaskItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

enum class FocusPhase {
    READY,
    RUNNING,
    PAUSED,
    TWO_MIN_FINISHED_PROMPT,
    POMODORO_COMPLETED
}

enum class FocusHapticKind {
    NONE,
    GENTLE_TWO_MIN_DONE,
    HEAVY_POMODORO_DONE
}

data class FocusUiState(
    val isActive: Boolean = false,
    val task: TaskItem? = null,
    val mode: FocusMode = FocusMode.TWO_MIN_STARTER,
    val phase: FocusPhase = FocusPhase.READY,
    val remainingSeconds: Int = DEFAULT_TWO_MIN_SECONDS,
    val elapsedSeconds: Int = 0,
    val totalDurationSeconds: Int = DEFAULT_TWO_MIN_SECONDS,
    val todayFocusSeconds: Int = 0,
    val hapticSignalId: Long = 0L,
    val hapticKind: FocusHapticKind = FocusHapticKind.NONE
) {
    val progress: Float
        get() = when (mode) {
            FocusMode.STOPWATCH -> ((elapsedSeconds % 60) / 60f)
            else -> if (totalDurationSeconds > 0) {
                (elapsedSeconds.toFloat() / totalDurationSeconds.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
        }

    val formattedTimer: String
        get() {
            val seconds = if (mode == FocusMode.STOPWATCH) elapsedSeconds else remainingSeconds
            val mins = seconds / 60
            val secs = seconds % 60
            return "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
        }

    companion object {
        const val DEFAULT_TWO_MIN_SECONDS = 120
        const val DEFAULT_POMODORO_SECONDS = 25 * 60
    }
}

data class ActiveFocusCheckpoint(
    val sessionId: String,
    val taskId: String?,
    val mode: FocusMode,
    val phase: FocusPhase,
    val elapsedSeconds: Int,
    val durationSeconds: Int,
    val startedAt: Long
) {
    fun encode(): String = JSONObject().apply {
        put("id", sessionId)
        put("taskId", taskId ?: JSONObject.NULL)
        put("mode", mode.name)
        put("phase", phase.name)
        put("elapsed", elapsedSeconds)
        put("duration", durationSeconds)
        put("anchor", startedAt)
    }.toString()

    companion object {
        fun decode(value: String): ActiveFocusCheckpoint? = runCatching {
            val json = JSONObject(value)
            ActiveFocusCheckpoint(
                sessionId = json.getString("id"),
                taskId = json.optString("taskId").takeUnless { json.isNull("taskId") || it.isBlank() },
                mode = FocusMode.valueOf(json.getString("mode")),
                phase = FocusPhase.valueOf(json.getString("phase")),
                elapsedSeconds = json.getInt("elapsed").coerceAtLeast(0),
                durationSeconds = json.getInt("duration").coerceAtLeast(0),
                startedAt = json.getLong("anchor")
            )
        }.getOrNull()
    }
}

/**
 * Self-contained wall-clock-anchored state machine for ZERO's Anti-Procrastination Focus System:
 * - Single-task distraction-free focus
 * - "Just 2 Mins" starter (`TWO_MIN_STARTER`) with gentle haptic prompt & one-tap seamless
 *   continuation into a 25-minute `POMODORO`
 * - Background/screen-off accuracy via real wall-clock anchoring + AlarmManager completion alert
 * - Automatic persistence to `FocusSessionEntity` via [FocusRepository]
 */
class FocusTimerController(
    private val scope: CoroutineScope,
    private val focusRepository: FocusRepository,
    private val reminderScheduler: ReminderScheduler = NoOpReminderScheduler,
    private val twoMinSeconds: Int = FocusUiState.DEFAULT_TWO_MIN_SECONDS,
    private val pomodoroSeconds: Int = FocusUiState.DEFAULT_POMODORO_SECONDS,
    private val tickIntervalMs: Long = 1_000L,
    private val wallClockMillis: () -> Long = { System.currentTimeMillis() },
    private val onCheckpoint: (ActiveFocusCheckpoint?) -> Unit = {}
) {
    private val _state = MutableStateFlow(FocusUiState())
    val state: StateFlow<FocusUiState> = _state.asStateFlow()

    private var tickerJob: Job? = null
    private var runAnchorWallMillis: Long = 0L
    private var runStartElapsedSeconds: Int = 0
    private var sessionId: String = UUID.randomUUID().toString()
    private var finishingSessionId: String? = null

    fun restore(checkpoint: ActiveFocusCheckpoint, task: TaskItem?) {
        if (_state.value.isActive) return
        sessionId = checkpoint.sessionId
        _state.update {
            it.copy(
                isActive = true,
                task = task,
                mode = checkpoint.mode,
                phase = checkpoint.phase,
                remainingSeconds = (checkpoint.durationSeconds - checkpoint.elapsedSeconds).coerceAtLeast(0),
                elapsedSeconds = checkpoint.elapsedSeconds,
                totalDurationSeconds = checkpoint.durationSeconds
            )
        }
        if (checkpoint.phase == FocusPhase.RUNNING) {
            runAnchorWallMillis = checkpoint.startedAt.takeIf { it > 0 } ?: wallClockMillis()
            runStartElapsedSeconds = checkpoint.elapsedSeconds
            syncWithWallClock()
            if (finishingSessionId != sessionId) {
                startTicker(runAnchorWallMillis, runStartElapsedSeconds)
            }
        }
    }

    private fun checkpoint() {
        val current = _state.value
        if (!current.isActive) {
            onCheckpoint(null)
            return
        }
        val running = current.phase == FocusPhase.RUNNING
        onCheckpoint(ActiveFocusCheckpoint(
            sessionId = sessionId,
            taskId = current.task?.id,
            mode = current.mode,
            phase = current.phase,
            elapsedSeconds = if (running) runStartElapsedSeconds else current.elapsedSeconds,
            durationSeconds = current.totalDurationSeconds,
            startedAt = if (running) runAnchorWallMillis else 0L
        ))
    }

    fun updateTodayFocusSeconds(seconds: Int) {
        _state.update { it.copy(todayFocusSeconds = seconds) }
    }

    fun syncFocusedTask(task: TaskItem?) {
        _state.update { current ->
            if (current.isActive && task != null && current.task?.id == task.id) {
                current.copy(task = task)
            } else {
                current
            }
        }
    }

    /**
     * Re-syncs running countdown/stopwatch against wall clock (e.g. after returning from lock screen).
     */
    fun syncWithWallClock() {
        val current = _state.value
        if (current.phase != FocusPhase.RUNNING || runAnchorWallMillis <= 0L) return
        val deltaSec = ((wallClockMillis() - runAnchorWallMillis) / tickIntervalMs.coerceAtLeast(1L))
            .toInt()
            .coerceAtLeast(0)
        val totalElapsed = runStartElapsedSeconds + deltaSec
        if (current.mode == FocusMode.STOPWATCH) {
            _state.update { it.copy(elapsedSeconds = totalElapsed) }
        } else {
            val remaining = (current.totalDurationSeconds - totalElapsed).coerceAtLeast(0)
            if (remaining == 0) {
                finishCountdown(current)
            } else {
                _state.update {
                    it.copy(
                        elapsedSeconds = totalElapsed,
                        remainingSeconds = remaining
                    )
                }
            }
        }
    }

    fun openFocus(
        task: TaskItem?,
        initialMode: FocusMode = FocusMode.TWO_MIN_STARTER,
        autoStart: Boolean = true
    ) {
        stopTicker()
        reminderScheduler.cancelFocusAlert()
        reminderScheduler.cancelOngoingFocus()
        sessionId = UUID.randomUUID().toString()
        val duration = durationForMode(initialMode)
        _state.update { current ->
            current.copy(
                isActive = true,
                task = task,
                mode = initialMode,
                phase = if (autoStart) FocusPhase.RUNNING else FocusPhase.READY,
                remainingSeconds = duration,
                elapsedSeconds = 0,
                totalDurationSeconds = duration,
                hapticKind = FocusHapticKind.NONE
            )
        }
        if (autoStart) startTicker() else checkpoint()
    }

    fun selectMode(mode: FocusMode) {
        if (_state.value.mode == mode) return
        syncWithWallClock()
        val current = _state.value
        val previousId = sessionId
        if (current.isActive && current.phase in setOf(FocusPhase.RUNNING, FocusPhase.PAUSED) &&
            current.elapsedSeconds > 0 && finishingSessionId != previousId
        ) {
            val finishedAt = wallClockMillis()
            scope.launch {
                focusRepository.recordSession(current.task?.id, current.elapsedSeconds, current.mode,
                    completedAt = finishedAt, sessionId = previousId)
            }
        }
        stopTicker()
        reminderScheduler.cancelFocusAlert()
        reminderScheduler.cancelOngoingFocus()
        sessionId = UUID.randomUUID().toString()
        val duration = durationForMode(mode)
        _state.update { current ->
            current.copy(
                mode = mode,
                phase = FocusPhase.READY,
                remainingSeconds = duration,
                elapsedSeconds = 0,
                totalDurationSeconds = duration,
                hapticKind = FocusHapticKind.NONE
            )
        }
        checkpoint()
    }

    fun startOrResume() {
        val current = _state.value
        if (current.phase == FocusPhase.RUNNING) return
        if (current.phase == FocusPhase.TWO_MIN_FINISHED_PROMPT || current.phase == FocusPhase.POMODORO_COMPLETED) {
            sessionId = UUID.randomUUID().toString()
            val duration = durationForMode(current.mode)
            _state.update {
                it.copy(
                    phase = FocusPhase.RUNNING,
                    remainingSeconds = duration,
                    elapsedSeconds = 0,
                    totalDurationSeconds = duration
                )
            }
        } else {
            _state.update { it.copy(phase = FocusPhase.RUNNING) }
        }
        startTicker()
    }

    fun pause() {
        syncWithWallClock()
        stopTicker()
        reminderScheduler.cancelFocusAlert()
        reminderScheduler.cancelOngoingFocus()
        _state.update { current ->
            if (current.phase == FocusPhase.RUNNING && finishingSessionId != sessionId) {
                current.copy(phase = FocusPhase.PAUSED)
            } else {
                current
            }
        }
        checkpoint()
    }

    fun reset() {
        sessionId = UUID.randomUUID().toString()
        stopTicker()
        reminderScheduler.cancelFocusAlert()
        reminderScheduler.cancelOngoingFocus()
        _state.update { current ->
            val duration = durationForMode(current.mode)
            current.copy(
                phase = FocusPhase.READY,
                remainingSeconds = duration,
                elapsedSeconds = 0,
                totalDurationSeconds = duration
            )
        }
        checkpoint()
    }

    /**
     * Seamlessly transitions from a completed 2-Minute Starter directly into a running
     * 25-minute Pomodoro session.
     */
    fun continueToPomodoro() {
        sessionId = UUID.randomUUID().toString()
        stopTicker()
        reminderScheduler.cancelFocusAlert()
        reminderScheduler.cancelOngoingFocus()
        _state.update { current ->
            current.copy(
                isActive = true,
                mode = FocusMode.POMODORO,
                phase = FocusPhase.RUNNING,
                remainingSeconds = pomodoroSeconds,
                elapsedSeconds = 0,
                totalDurationSeconds = pomodoroSeconds,
                hapticKind = FocusHapticKind.NONE
            )
        }
        startTicker()
    }

    fun stopAndRecordStopwatchIfElapsed() {
        syncWithWallClock()
        val current = _state.value
        stopTicker()
        reminderScheduler.cancelFocusAlert()
        reminderScheduler.cancelOngoingFocus()
        if (current.mode == FocusMode.STOPWATCH && current.elapsedSeconds > 0) {
            val taskId = current.task?.id
            val elapsed = current.elapsedSeconds
            val recordedId = sessionId
            scope.launch {
                focusRepository.recordSession(
                    taskId = taskId,
                    durationSeconds = elapsed,
                    mode = FocusMode.STOPWATCH,
                    sessionId = recordedId
                )
            }
            _state.update {
                it.copy(
                    phase = FocusPhase.READY,
                    elapsedSeconds = 0,
                    remainingSeconds = 0
                )
            }
            sessionId = UUID.randomUUID().toString()
        }
        checkpoint()
    }

    fun exitFocus() {
        syncWithWallClock()
        val current = _state.value
        stopTicker()
        reminderScheduler.cancelFocusAlert()
        reminderScheduler.cancelOngoingFocus()
        if (current.mode == FocusMode.STOPWATCH && current.elapsedSeconds >= 10) {
            val taskId = current.task?.id
            val elapsed = current.elapsedSeconds
            val recordedId = sessionId
            scope.launch {
                focusRepository.recordSession(
                    taskId = taskId,
                    durationSeconds = elapsed,
                    mode = FocusMode.STOPWATCH,
                    sessionId = recordedId
                )
            }
        }
        _state.update {
            it.copy(
                isActive = false,
                phase = FocusPhase.READY
            )
        }
        checkpoint()
    }

    private fun startTicker(
        anchorMillis: Long = wallClockMillis(),
        elapsedAtAnchor: Int = _state.value.elapsedSeconds
    ) {
        stopTicker()
        val snapshot = _state.value
        runAnchorWallMillis = anchorMillis
        runStartElapsedSeconds = elapsedAtAnchor
        checkpoint()

        // Schedule background/screen-off completion notification for countdown modes
        if (snapshot.mode != FocusMode.STOPWATCH && snapshot.remainingSeconds > 0) {
            val triggerAt = runAnchorWallMillis + (snapshot.totalDurationSeconds - elapsedAtAnchor).toLong() * tickIntervalMs
            reminderScheduler.scheduleFocusAlert(
                mode = snapshot.mode,
                taskTitle = snapshot.task?.title,
                triggerAtMillis = triggerAt
            )
            reminderScheduler.showOngoingFocus(
                mode = snapshot.mode,
                taskTitle = snapshot.task?.title,
                targetOrStartMillis = triggerAt,
                isCountDown = true
            )
        } else if (snapshot.mode == FocusMode.STOPWATCH) {
            val startedAt = runAnchorWallMillis - elapsedAtAnchor.toLong() * tickIntervalMs
            reminderScheduler.showOngoingFocus(
                mode = snapshot.mode,
                taskTitle = snapshot.task?.title,
                targetOrStartMillis = startedAt,
                isCountDown = false
            )
        }

        tickerJob = scope.launch {
            while (true) {
                delay(tickIntervalMs)
                val current = _state.value
                if (current.phase != FocusPhase.RUNNING) break

                val deltaSec = ((wallClockMillis() - runAnchorWallMillis) / tickIntervalMs.coerceAtLeast(1L))
                    .toInt()
                    .coerceAtLeast(current.elapsedSeconds - runStartElapsedSeconds + 1)
                val nextElapsed = runStartElapsedSeconds + deltaSec

                if (current.mode == FocusMode.STOPWATCH) {
                    _state.update { it.copy(elapsedSeconds = nextElapsed) }
                } else {
                    val nextRemaining = (current.totalDurationSeconds - nextElapsed).coerceAtLeast(0)
                    if (nextRemaining == 0) {
                        finishCountdown(current)
                        break
                    } else {
                        _state.update {
                            it.copy(
                                elapsedSeconds = nextElapsed,
                                remainingSeconds = nextRemaining
                            )
                        }
                    }
                }
            }
        }
    }

    private fun finishCountdown(snapshot: FocusUiState) {
        val id = sessionId
        if (finishingSessionId == id) return
        finishingSessionId = id
        val finishedAt = runAnchorWallMillis +
            (snapshot.totalDurationSeconds - runStartElapsedSeconds).toLong() * tickIntervalMs
        stopTicker()
        reminderScheduler.cancelFocusAlert()
        reminderScheduler.cancelOngoingFocus()
        scope.launch {
            try {
                recordCountdown(snapshot, id, finishedAt)
            } finally {
                if (finishingSessionId == id) finishingSessionId = null
            }
        }
    }

    private suspend fun recordCountdown(snapshot: FocusUiState, id: String, finishedAt: Long) {
        val recordedSeconds = snapshot.totalDurationSeconds.coerceAtLeast(1)
        focusRepository.recordSession(
            taskId = snapshot.task?.id,
            durationSeconds = recordedSeconds,
            mode = snapshot.mode,
            completedAt = finishedAt,
            sessionId = id
        )
        if (sessionId != id || !_state.value.isActive) return

        val nextPhase = when (snapshot.mode) {
            FocusMode.TWO_MIN_STARTER -> FocusPhase.TWO_MIN_FINISHED_PROMPT
            FocusMode.POMODORO -> FocusPhase.POMODORO_COMPLETED
            FocusMode.STOPWATCH -> FocusPhase.READY
        }
        val haptic = when (snapshot.mode) {
            FocusMode.TWO_MIN_STARTER -> FocusHapticKind.GENTLE_TWO_MIN_DONE
            FocusMode.POMODORO -> FocusHapticKind.HEAVY_POMODORO_DONE
            FocusMode.STOPWATCH -> FocusHapticKind.NONE
        }

        _state.update {
            it.copy(
                phase = nextPhase,
                elapsedSeconds = recordedSeconds,
                remainingSeconds = 0,
                hapticSignalId = it.hapticSignalId + 1L,
                hapticKind = haptic
            )
        }
        checkpoint()
    }

    private fun durationForMode(mode: FocusMode): Int = when (mode) {
        FocusMode.TWO_MIN_STARTER -> twoMinSeconds
        FocusMode.POMODORO -> pomodoroSeconds
        FocusMode.STOPWATCH -> 0
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }
}
