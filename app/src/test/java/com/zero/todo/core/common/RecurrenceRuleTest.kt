package com.zero.todo.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class RecurrenceRuleTest {

    private val zone = ZoneId.of("UTC")

    @Test
    fun `parses and formats preset and custom RFC 5545 RRULE strings across ZH, JA, KO, and EN`() {
        assertEquals("每天", RecurrenceRule.formatLabel("FREQ=DAILY", Locale.SIMPLIFIED_CHINESE))
        assertEquals("工作日", RecurrenceRule.formatLabel("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", Locale.SIMPLIFIED_CHINESE))
        assertEquals("每周", RecurrenceRule.formatLabel("FREQ=WEEKLY", Locale.SIMPLIFIED_CHINESE))
        assertEquals("每月", RecurrenceRule.formatLabel("FREQ=MONTHLY", Locale.SIMPLIFIED_CHINESE))
        assertEquals("每 2 天", RecurrenceRule.formatLabel("RRULE:FREQ=DAILY;INTERVAL=2", Locale.SIMPLIFIED_CHINESE))
        assertEquals("每周 (周一、周三、周五)", RecurrenceRule.formatLabel("FREQ=WEEKLY;BYDAY=MO,WE,FR", Locale.SIMPLIFIED_CHINESE))
        assertEquals("不重复", RecurrenceRule.formatLabel(null, Locale.SIMPLIFIED_CHINESE))

        // Japanese / Korean / English
        assertEquals("毎日", RecurrenceRule.formatLabel("FREQ=DAILY", Locale.JAPANESE))
        assertEquals("平日", RecurrenceRule.formatLabel("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", Locale.JAPANESE))
        assertEquals("매일", RecurrenceRule.formatLabel("FREQ=DAILY", Locale.KOREAN))
        assertEquals("평일", RecurrenceRule.formatLabel("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", Locale.KOREAN))
        assertEquals("Daily", RecurrenceRule.formatLabel("FREQ=DAILY", Locale.ENGLISH))
        assertEquals("Weekdays", RecurrenceRule.formatLabel("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", Locale.ENGLISH))

        assertNull(RecurrenceRule.parse("INVALID_RULE"))
    }

    @Test
    fun `computes next occurrences accurately including weekday wrap from Friday to Monday`() {
        // Friday 2026-11-27 09:00 UTC
        val friday = LocalDateTime.of(2026, 11, 27, 9, 0).atZone(zone).toInstant().toEpochMilli()

        val dailyNext = RecurrenceRule.PRESET_DAILY.nextOccurrenceMillis(friday, zone)
        assertEquals(
            LocalDate.of(2026, 11, 28),
            Instant.ofEpochMilli(dailyNext).atZone(zone).toLocalDate()
        )

        val weekdayNext = RecurrenceRule.PRESET_WEEKDAYS.nextOccurrenceMillis(friday, zone)
        val weekdayNextDt = Instant.ofEpochMilli(weekdayNext).atZone(zone).toLocalDateTime()
        assertEquals(DayOfWeek.MONDAY, weekdayNextDt.dayOfWeek)
        assertEquals(LocalDateTime.of(2026, 11, 30, 9, 0), weekdayNextDt)

        val customInterval = RecurrenceRule.parse("FREQ=MONTHLY;INTERVAL=2")!!
        val twoMonthsLater = customInterval.nextOccurrenceMillis(friday, zone)
        assertEquals(
            LocalDate.of(2027, 1, 27),
            Instant.ofEpochMilli(twoMonthsLater).atZone(zone).toLocalDate()
        )
    }

    @Test
    fun `month end BYMONTHDAY=-1 always lands on each month last day including leap year`() {
        val rule = RecurrenceRule.parse("FREQ=MONTHLY;BYMONTHDAY=-1")!!
        assertEquals("FREQ=MONTHLY;BYMONTHDAY=-1", rule.toRruleString())
        assertEquals("每月最后一天", rule.toDisplayLabel(Locale.SIMPLIFIED_CHINESE))
        assertEquals("毎月末", rule.toDisplayLabel(Locale.JAPANESE))
        assertEquals("매월 말일", rule.toDisplayLabel(Locale.KOREAN))
        assertEquals("Last day of month", rule.toDisplayLabel(Locale.ENGLISH))

        val nov30 = LocalDateTime.of(2026, 11, 30, 8, 30).atZone(zone).toInstant().toEpochMilli()
        val dec31 = rule.nextOccurrenceMillis(nov30, zone, nov30)
        val jan31 = rule.nextOccurrenceMillis(dec31, zone, nov30)
        val feb28 = rule.nextOccurrenceMillis(jan31, zone, nov30)
        val mar31 = rule.nextOccurrenceMillis(feb28, zone, nov30)
        val apr30 = rule.nextOccurrenceMillis(mar31, zone, nov30)

        assertEquals(LocalDateTime.of(2026, 12, 31, 8, 30), Instant.ofEpochMilli(dec31).atZone(zone).toLocalDateTime())
        assertEquals(LocalDate.of(2027, 1, 31), Instant.ofEpochMilli(jan31).atZone(zone).toLocalDate())
        assertEquals(LocalDate.of(2027, 2, 28), Instant.ofEpochMilli(feb28).atZone(zone).toLocalDate())
        assertEquals(LocalDate.of(2027, 3, 31), Instant.ofEpochMilli(mar31).atZone(zone).toLocalDate())
        assertEquals(LocalDate.of(2027, 4, 30), Instant.ofEpochMilli(apr30).atZone(zone).toLocalDate())

        val jan31Leap = LocalDateTime.of(2028, 1, 31, 9, 0).atZone(zone).toInstant().toEpochMilli()
        val feb29Leap = rule.nextOccurrenceMillis(jan31Leap, zone, jan31Leap)
        assertEquals(LocalDate.of(2028, 2, 29), Instant.ofEpochMilli(feb29Leap).atZone(zone).toLocalDate())
    }

    @Test
    fun `after completion schedule mode parses, formats, and computes from completion day`() {
        val rule = RecurrenceRule.parse("FREQ=MONTHLY;X-ZERO-FROM=COMPLETION")!!
        assertEquals(RecurrenceRule.ScheduleMode.AFTER_COMPLETION, rule.scheduleMode)
        assertEquals("FREQ=MONTHLY;X-ZERO-FROM=COMPLETION", rule.toRruleString())
        assertEquals("每月 · 完成后", rule.toDisplayLabel(Locale.SIMPLIFIED_CHINESE))
        assertEquals("毎月 · 完了後", rule.toDisplayLabel(Locale.JAPANESE))
        assertEquals("매월 · 완료 후", rule.toDisplayLabel(Locale.KOREAN))
        assertEquals("Monthly · After completion", rule.toDisplayLabel(Locale.ENGLISH))

        // Late completion: due 2026-11-30 14:15, completed on 2026-12-03 -> 2027-01-03 14:15
        val nov30Timed = LocalDateTime.of(2026, 11, 30, 14, 15).atZone(zone).toInstant().toEpochMilli()
        val dec03 = LocalDate.of(2026, 12, 3)
        val lateNext = rule.nextDueOnComplete(nov30Timed, dec03, nov30Timed, zone)
        assertEquals(
            LocalDateTime.of(2027, 1, 3, 14, 15),
            Instant.ofEpochMilli(lateNext).atZone(zone).toLocalDateTime()
        )

        // Early completion: every 3 days, due 2026-12-10, completed on 2026-12-03 -> 2026-12-06
        val every3Days = RecurrenceRule.parse("FREQ=DAILY;INTERVAL=3;X-ZERO-FROM=COMPLETION")!!
        val dec10 = LocalDateTime.of(2026, 12, 10, 0, 0).atZone(zone).toInstant().toEpochMilli()
        val earlyNext = every3Days.nextDueOnComplete(dec10, dec03, dec10, zone)
        assertEquals(LocalDate.of(2026, 12, 6), Instant.ofEpochMilli(earlyNext).atZone(zone).toLocalDate())

        // Skip while overdue bases from today, skip while future bases from scheduled due
        val skipOverdue = every3Days.nextDueOnSkip(nov30Timed, dec03, nov30Timed, zone)
        assertEquals(LocalDate.of(2026, 12, 6), Instant.ofEpochMilli(skipOverdue).atZone(zone).toLocalDate())
        val skipFuture = every3Days.nextDueOnSkip(dec10, dec03, dec10, zone)
        assertEquals(LocalDate.of(2026, 12, 13), Instant.ofEpochMilli(skipFuture).atZone(zone).toLocalDate())
    }
}
