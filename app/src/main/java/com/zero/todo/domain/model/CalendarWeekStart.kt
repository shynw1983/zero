package com.zero.todo.domain.model

import androidx.annotation.StringRes
import com.zero.todo.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class CalendarWeekStart(
    val firstDayOfWeek: DayOfWeek,
    @StringRes val labelRes: Int
) {
    SUNDAY(DayOfWeek.SUNDAY, R.string.cal_week_start_sunday),
    MONDAY(DayOfWeek.MONDAY, R.string.cal_week_start_monday),
    SATURDAY(DayOfWeek.SATURDAY, R.string.cal_week_start_saturday);

    val lastDayOfWeek: DayOfWeek
        get() = firstDayOfWeek.minus(1)

    fun weekStartFor(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))

    fun weekEndFor(date: LocalDate): LocalDate =
        weekStartFor(date).plusDays(6)

    fun weekdayHeaderRes(): List<Int> = List(7) { offset ->
        when (firstDayOfWeek.plus(offset.toLong())) {
            DayOfWeek.MONDAY -> R.string.cal_weekday_mon
            DayOfWeek.TUESDAY -> R.string.cal_weekday_tue
            DayOfWeek.WEDNESDAY -> R.string.cal_weekday_wed
            DayOfWeek.THURSDAY -> R.string.cal_weekday_thu
            DayOfWeek.FRIDAY -> R.string.cal_weekday_fri
            DayOfWeek.SATURDAY -> R.string.cal_weekday_sat
            DayOfWeek.SUNDAY -> R.string.cal_weekday_sun
        }
    }

    companion object {
        fun fromStorage(raw: String?): CalendarWeekStart =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MONDAY
    }
}
