package com.zero.todo.widget

import androidx.datastore.preferences.core.mutablePreferencesOf
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WidgetNavigationTest {
    private val today = LocalDate.of(2026, 11, 30)

    @Test fun repeatedTapsAdvanceFromCommittedDateAndPage() {
        val state = mutablePreferencesOf()
        val nextWeek = WidgetNavigation(WidgetMove.WEEK, 1, 0)
        repeat(3) { nextWeek.apply(state, today) }
        assertEquals(today.plusWeeks(3).toEpochDay(), state[CALENDAR_DATE])
        WidgetNavigation(WidgetMove.WEEK, -1, 0).apply(state, today)
        assertEquals(today.plusWeeks(2).toEpochDay(), state[CALENDAR_DATE])
        val selected = today.plusWeeks(2).plusDays(2)
        WidgetNavigation(WidgetMove.SELECT, selected.toEpochDay(), 0).apply(state, today)
        val nextPage = WidgetNavigation(WidgetMove.PAGE, 1, 0, 3, selected.toEpochDay())
        repeat(5) { nextPage.apply(state, today) }
        assertEquals(3, state[TASK_PAGE])
        nextWeek.apply(state, today) // A week button from the preceding overview.
        assertEquals(selected.toEpochDay(), state[CALENDAR_DATE])
        val nextDay = WidgetNavigation(WidgetMove.DAY, 1, 0)
        repeat(2) { nextDay.apply(state, today) }
        nextPage.apply(state, today) // A page button from the old date.
        assertNull(state[TASK_PAGE])
        assertEquals(selected.plusDays(2).toEpochDay(), state[CALENDAR_DATE])
    }

    @Test fun viewSwitchKeepsConfiguredScopeAndRestoresListAfterInlineCalendar() {
        val base = ZeroWidgetConfig(viewMode = WidgetViewMode.FOCUS_NOW, filterScope = WidgetFilterScope.TODAY)
        val state = mutablePreferencesOf(CALENDAR_DATE to today.toEpochDay(), TASK_PAGE to 2)
        val showCalendar = WidgetNavigation(WidgetMove.SWITCH, 1, 0)
        showCalendar.apply(state, today)
        showCalendar.apply(state, today)
        assertEquals(1, state[WIDGET_CONFIG_REVISION])
        assertEquals(WidgetViewMode.CALENDAR, widgetDisplayConfig(base, state).viewMode)
        assertEquals(WidgetFilterScope.ALL_ACTIVE, widgetDisplayConfig(base, state).filterScope)
        assertNull(state[TASK_PAGE])
        WidgetNavigation(WidgetMove.WEEK, 1, 0).apply(state, today)
        assertEquals(today.toEpochDay(), state[CALENDAR_DATE])
        WidgetNavigation(WidgetMove.SWITCH, 0, 1).apply(state, today)
        assertEquals(base, widgetDisplayConfig(base, state))
    }

    @Test fun configurationRevisionRejectsStaleCommandsAndTodayIsIdempotent() {
        val state = mutablePreferencesOf(WIDGET_CONFIG_REVISION to 4, CALENDAR_DATE to today.plusDays(1).toEpochDay())
        WidgetNavigation(WidgetMove.SELECT, today.toEpochDay(), 3).apply(state, today)
        assertEquals(today.plusDays(1).toEpochDay(), state[CALENDAR_DATE])
        val home = WidgetNavigation(WidgetMove.TODAY, 0, 4)
        home.apply(state, today)
        val after = state.toPreferences()
        home.apply(state, today)
        assertEquals(after, state)
        assertNull(state[CALENDAR_DATE])
    }
}
