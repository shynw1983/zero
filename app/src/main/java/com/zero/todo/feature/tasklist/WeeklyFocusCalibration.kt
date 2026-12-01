package com.zero.todo.feature.tasklist

import com.zero.todo.domain.model.FocusSession
import com.zero.todo.domain.model.TaskItem
import kotlin.math.abs
import kotlin.math.roundToInt

data class ProjectFocusEntry(
    val rootTask: TaskItem,
    val minutes: Int
)

data class TimeCalibrationEntry(
    val task: TaskItem,
    val estimatedMinutes: Int,
    val actualMinutes: Int,
    val deltaMinutes: Int
)

data class WeeklyFocusCalibration(
    val totalFocusMinutes: Int,
    val sessionCount: Int,
    val projectBreakdown: List<ProjectFocusEntry>,
    val entries: List<TimeCalibrationEntry>,
    val totalEstimatedMinutes: Int,
    val totalActualMinutes: Int,
    val biasPercent: Int?
)

data class RollingEstimationBias(
    val calibratedTaskCount: Int,
    val totalEstimatedMinutes: Int,
    val totalActualMinutes: Int,
    val biasPercent: Int,
    val multiplier: Double
)

internal fun computeRollingEstimationBias(
    allTasks: List<TaskItem>,
    allSessions: List<FocusSession>,
    nowMillis: Long,
    windowDays: Int = 30
): RollingEstimationBias? {
    val cutoff = nowMillis - windowDays * 86_400_000L
    val secondsByTask = mutableMapOf<String, Int>()
    for (session in allSessions) {
        if (session.isDeleted || session.durationSeconds <= 0) continue
        if (session.completedAt < cutoff || session.completedAt > nowMillis) continue
        val tid = session.taskId ?: continue
        secondsByTask[tid] = (secondsByTask[tid] ?: 0) + session.durationSeconds
    }
    var calibratedCount = 0
    var totalEstimated = 0
    var totalActual = 0
    for (task in allTasks) {
        if (task.isDeleted) continue
        val estimated = task.estimatedMinutes?.takeIf { it > 0 } ?: continue
        val actual = (secondsByTask[task.id] ?: 0) / 60
        if (actual <= 0) continue
        calibratedCount++
        totalEstimated += estimated
        totalActual += actual
    }
    if (calibratedCount < 2 || totalEstimated <= 0 || totalActual < 15) return null
    val rawRatio = totalActual.toDouble() / totalEstimated.toDouble()
    val biasPercent = ((rawRatio - 1.0) * 100.0).roundToInt()
    if (abs(biasPercent) < 15) return null
    return RollingEstimationBias(
        calibratedTaskCount = calibratedCount,
        totalEstimatedMinutes = totalEstimated,
        totalActualMinutes = totalActual,
        biasPercent = biasPercent,
        multiplier = rawRatio.coerceIn(0.75, 2.5)
    )
}

internal fun resolveRootProjectTask(task: TaskItem, byId: Map<String, TaskItem>): TaskItem {
    var root = task
    val visited = mutableSetOf(task.id)
    while (true) {
        val parent = root.parentTaskId?.let(byId::get) ?: break
        if (!visited.add(parent.id)) break
        root = parent
    }
    return root
}

internal fun buildWeeklyFocusCalibration(
    allTasks: List<TaskItem>,
    allSessions: List<FocusSession>,
    startMillis: Long,
    endMillis: Long
): WeeklyFocusCalibration {
    val activeSessions = allSessions.filter { !it.isDeleted && it.durationSeconds > 0 }
    val weekSessions = activeSessions.filter { it.completedAt in startMillis until endMillis }
    val byId = allTasks.associateBy(TaskItem::id)

    val projectSeconds = linkedMapOf<String, Int>()
    for (session in weekSessions) {
        val task = session.taskId?.let(byId::get) ?: continue
        val root = resolveRootProjectTask(task, byId)
        projectSeconds[root.id] = (projectSeconds[root.id] ?: 0) + session.durationSeconds
    }
    val projectBreakdown = projectSeconds.entries
        .mapNotNull { (rootId, seconds) ->
            val root = byId[rootId] ?: return@mapNotNull null
            val mins = seconds / 60
            if (mins <= 0) null else ProjectFocusEntry(root, mins)
        }
        .sortedByDescending { it.minutes }
        .take(5)

    val totalSecondsByTask = mutableMapOf<String, Int>()
    for (session in activeSessions) {
        val tid = session.taskId ?: continue
        totalSecondsByTask[tid] = (totalSecondsByTask[tid] ?: 0) + session.durationSeconds
    }

    val candidateIds = linkedSetOf<String>()
    for (session in weekSessions) {
        session.taskId?.let(candidateIds::add)
    }
    for (task in allTasks) {
        if (task.isCompleted && (task.completedAt ?: 0L) in startMillis until endMillis) {
            candidateIds.add(task.id)
        }
    }

    val entries = candidateIds.mapNotNull { tid ->
        val task = byId[tid] ?: return@mapNotNull null
        val estimated = task.estimatedMinutes?.takeIf { it > 0 } ?: return@mapNotNull null
        val actual = (totalSecondsByTask[tid] ?: 0) / 60
        if (actual <= 0) return@mapNotNull null
        TimeCalibrationEntry(
            task = task,
            estimatedMinutes = estimated,
            actualMinutes = actual,
            deltaMinutes = actual - estimated
        )
    }.sortedByDescending { abs(it.deltaMinutes) }.take(5)

    val totalEstimated = entries.sumOf { it.estimatedMinutes }
    val totalActual = entries.sumOf { it.actualMinutes }
    val biasPercent = if (totalEstimated > 0) {
        (((totalActual - totalEstimated) * 100.0) / totalEstimated).roundToInt()
    } else {
        null
    }

    return WeeklyFocusCalibration(
        totalFocusMinutes = weekSessions.sumOf { it.durationSeconds } / 60,
        sessionCount = weekSessions.size,
        projectBreakdown = projectBreakdown,
        entries = entries,
        totalEstimatedMinutes = totalEstimated,
        totalActualMinutes = totalActual,
        biasPercent = biasPercent
    )
}
