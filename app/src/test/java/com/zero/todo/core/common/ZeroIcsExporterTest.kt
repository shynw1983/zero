package com.zero.todo.core.common

import android.content.Intent
import android.provider.CalendarContract
import com.zero.todo.domain.model.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class ZeroIcsExporterTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")

    @Test
    fun `escapeIcsText escapes backslash, newlines, semicolons, and commas`() {
        val raw = "Pay; review, A\\B\r\nLine2\nLine3"
        val escaped = escapeIcsText(raw)
        assertEquals("Pay\\; review\\, A\\\\B\\nLine2\\nLine3", escaped)
    }

    @Test
    fun `exportTasksToIcs emits planned blocks, deadlines, and skips completed or deleted`() {
        val dueMillis = LocalDateTime.of(2026, 12, 10, 14, 30)
            .atZone(tokyo)
            .toInstant()
            .toEpochMilli()
        val tasks = listOf(
            TaskItem(
                id = "t-timed",
                title = "Design, review; sync",
                description = "Check\nnotes",
                plannedDate = "2026-12-03",
                plannedStartMinute = 9 * 60 + 15,
                estimatedMinutes = 45
            ),
            TaskItem(
                id = "t-day",
                title = "All day plan",
                plannedDate = "2026-12-04",
                plannedStartMinute = null
            ),
            TaskItem(
                id = "t-due",
                title = "Submit invoice",
                dueDate = dueMillis,
                isAllDay = false
            ),
            TaskItem(
                id = "t-done",
                title = "Completed task",
                plannedDate = "2026-12-03",
                isCompleted = true
            ),
            TaskItem(
                id = "t-trash",
                title = "Deleted task",
                plannedDate = "2026-12-03",
                isDeleted = true
            ),
            TaskItem(
                id = "t-undated",
                title = "Inbox idea"
            )
        )

        val ics = exportTasksToIcs(tasks, zoneId = tokyo, nowMillis = dueMillis)

        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"))
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"))
        assertTrue(ics.contains("UID:plan-t-timed@zero.todo\r\n"))
        assertTrue(ics.contains("DTSTART;TZID=Asia/Tokyo:20261203T091500\r\n"))
        assertTrue(ics.contains("DTEND;TZID=Asia/Tokyo:20261203T100000\r\n"))
        assertTrue(ics.contains("SUMMARY:Design\\, review\\; sync\r\n"))
        assertTrue(ics.contains("DESCRIPTION:Check\\nnotes\r\n"))

        assertTrue(ics.contains("UID:plan-t-day@zero.todo\r\n"))
        assertTrue(ics.contains("DTSTART;VALUE=DATE:20261204\r\n"))
        assertTrue(ics.contains("DTEND;VALUE=DATE:20261205\r\n"))

        assertTrue(ics.contains("UID:due-t-due@zero.todo\r\n"))
        assertTrue(ics.contains("DTSTART;TZID=Asia/Tokyo:20261210T143000\r\n"))

        assertFalse(ics.contains("Completed task"))
        assertFalse(ics.contains("Deleted task"))
        assertFalse(ics.contains("Inbox idea"))
    }

    @Test
    fun `buildSystemCalendarIntent sets begin end times and handles undated tasks`() {
        assertNull(buildSystemCalendarIntent(TaskItem(id = "undated", title = "No date"), tokyo))

        val plannedTask = TaskItem(
            id = "p1",
            title = "Team Sync",
            description = "Agenda",
            plannedDate = "2026-12-05",
            plannedStartMinute = 10 * 60,
            estimatedMinutes = 30
        )
        val intent = buildSystemCalendarIntent(plannedTask, tokyo)
        assertNotNull(intent)
        assertEquals(Intent.ACTION_INSERT, intent!!.action)
        assertEquals(CalendarContract.Events.CONTENT_URI, intent.data)
        assertEquals("Team Sync", intent.getStringExtra(CalendarContract.Events.TITLE))
        assertEquals("Agenda", intent.getStringExtra(CalendarContract.Events.DESCRIPTION))
        assertFalse(intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true))
        val begin = intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1L)
        val end = intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, -1L)
        assertEquals(30L * 60_000L, end - begin)
    }
}
