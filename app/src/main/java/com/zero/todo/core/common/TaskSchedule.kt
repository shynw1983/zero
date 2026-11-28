package com.zero.todo.core.common

import com.zero.todo.domain.model.TaskItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The same local-day and clock-time rules apply in lists, badges, widgets and briefings. */
class TaskSchedule(
    val nowMillis: Long = System.currentTimeMillis(),
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    val today: LocalDate = dateOf(nowMillis)
    private val todayStart = ZeroDateFormatter.startOfDayMillis(today, zoneId)
    val tomorrowStart = ZeroDateFormatter.startOfDayMillis(today.plusDays(1), zoneId)

    fun isOverdue(task: TaskItem): Boolean =
        !task.isCompleted && task.dueDate?.let { isOverdue(it, task.isAllDay) } == true

    fun isOverdue(due: Long, isAllDay: Boolean): Boolean =
        due < if (isAllDay) todayStart else nowMillis

    fun belongsToToday(task: TaskItem): Boolean =
        belongsToToday(task.dueDate, task.plannedDate, task.isCompleted, task.isAllDay)

    fun belongsToToday(due: Long?, plan: String?, completed: Boolean, isAllDay: Boolean): Boolean =
        plan == today.toString() ||
            due?.let { dateOf(it) == today || (!completed && isOverdue(it, isAllDay)) } == true

    fun isDatedBetween(task: TaskItem, start: LocalDate, endExclusive: LocalDate): Boolean =
        isDatedBetween(task.dueDate, task.plannedDate, start, endExclusive)

    fun isDatedBetween(due: Long?, plan: String?, start: LocalDate, endExclusive: LocalDate): Boolean {
        val deadline = due?.let(::dateOf)
        return (deadline != null && deadline >= start && deadline < endExclusive) ||
            (plan != null && plan >= start.toString() && plan < endExclusive.toString())
    }

    private fun dateOf(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
}
