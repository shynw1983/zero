package com.zero.todo.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.zero.todo.data.local.entity.TaskEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WidgetCalendarTest {
    @Test fun weekAndMonthRespectMondayBoundariesAndLeapDays() {
        assertEquals(LocalDate.of(2026, 12, 28), widgetWeek(LocalDate.of(2027, 1, 1)).first())
        val february = widgetMonth(LocalDate.of(2024, 2, 1)).flatten()
        assertEquals(LocalDate.of(2024, 1, 29), february.first())
        assertEquals(LocalDate.of(2024, 3, 3), february.last())
        assertEquals(29, february.count { it.monthValue == 2 })
        assertEquals(6, widgetMonth(LocalDate.of(2026, 11, 1)).size)
    }

    @Test fun weekAndMonthRespectSundayAndSaturdayBoundaries() {
        val sample = LocalDate.of(2026, 12, 4) // Friday
        val sundayWeek = widgetWeek(sample, DayOfWeek.SUNDAY)
        assertEquals(LocalDate.of(2026, 11, 29), sundayWeek.first())
        assertEquals(LocalDate.of(2026, 12, 5), sundayWeek.last())

        val saturdayWeek = widgetWeek(sample, DayOfWeek.SATURDAY)
        assertEquals(LocalDate.of(2026, 11, 28), saturdayWeek.first())
        assertEquals(LocalDate.of(2026, 12, 4), saturdayWeek.last())

        val decSundayMonth = widgetMonth(LocalDate.of(2026, 12, 1), DayOfWeek.SUNDAY)
        assertEquals(DayOfWeek.SUNDAY, decSundayMonth.first().first().dayOfWeek)
        assertEquals(LocalDate.of(2026, 11, 29), decSundayMonth.first().first())
    }

    @Test fun monthRequiresBothDimensionsAndExplicitCalendarMode() {
        assertFalse(showWidgetMonth(WidgetViewMode.CALENDAR, DpSize(320.dp, 500.dp)))
        assertFalse(showWidgetMonth(WidgetViewMode.CALENDAR, DpSize(500.dp, 220.dp)))
        assertTrue(showWidgetMonth(WidgetViewMode.CALENDAR, DpSize(324.dp, 320.dp)))
        assertFalse(showWidgetMonth(WidgetViewMode.WEEK, DpSize(400.dp, 500.dp)))
        assertEquals(WidgetViewMode.LIST, WidgetViewMode.fromStorage(null))
    }

    @Test fun plansAndLocalDeadlinesShareOneRowOnSameDayAndSeparateAcrossDays() {
        val day = LocalDate.of(2026, 11, 30)
        val zone = ZoneId.of("Asia/Tokyo")
        val due = day.atTime(0, 20).atZone(zone).toInstant().toEpochMilli()
        val both = TaskEntity(id = "both", title = "Both", dueDate = due, isAllDay = false,
            plannedDate = day.toString(), plannedStartMinute = 570)
        val split = both.copy(id = "split", plannedDate = day.plusDays(1).toString(), isAllDay = true)
        val completed = both.copy(id = "complete", isCompleted = true)
        val undated = both.copy(id = "none", dueDate = null, plannedDate = null)
        val tasks = listOf(completed, split, both, undated)
        val result = widgetAgenda(tasks, day, day.plusDays(1), zone)
        assertEquals(listOf("both", "split", "complete"), result.getValue(day).map { it.task.id })
        assertEquals(WidgetDayTask(both, true, true, 570, 20), result.getValue(day).first())
        assertEquals(WidgetDayTask(split, true, false, 570, null), result.getValue(day.plusDays(1)).single())
        assertEquals(setOf(day), widgetAgenda(tasks, day, day, zone).keys)
    }
}
