package com.adhanreminder.app.scheduling

import com.adhanreminder.app.data.BuiltInTimetable
import com.adhanreminder.app.data.local.PrayerDay
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class SchedulingEngineTest {
    private val zone = ZoneId.of("UTC")

    private fun days(): List<PrayerDay> = BuiltInTimetable.toPrayerDays(scheduleId = 1L)

    @Test fun noDaysSkippedAtMidnightOfFirstTableDay() {
        val first = LocalDate.parse(BuiltInTimetable.days.first().gregorianDate)
        val now = LocalDateTime.of(first, LocalTime.of(0, 0))
        assertEquals(0, SchedulingEngine.countSkippedDays(days(), 10, zone, now))
    }

    @Test fun pastDaysAreSkippedButTodayIsNot() {
        val first = LocalDate.parse(BuiltInTimetable.days.first().gregorianDate)
        // Noon of the 6th table day: the first 5 days are fully past, today still has prayers ahead.
        val now = LocalDateTime.of(first.plusDays(5), LocalTime.of(12, 0))
        assertEquals(5, SchedulingEngine.countSkippedDays(days(), 10, zone, now))
    }

    @Test fun allDaysSkippedAfterTableEnds() {
        val last = LocalDate.parse(BuiltInTimetable.days.last().gregorianDate)
        val now = LocalDateTime.of(last.plusDays(1), LocalTime.of(0, 0))
        assertEquals(BuiltInTimetable.days.size, SchedulingEngine.countSkippedDays(days(), 10, zone, now))
    }

    @Test fun dayWithAllBlankTimesIsSkipped() {
        val blank = PrayerDay(
            scheduleId = 1L,
            gregorianDate = BuiltInTimetable.days.first().gregorianDate,
            hijriDay = 1,
            fajr = "",
            dhuhr = "",
            asr = "",
            maghrib = "",
            isha = "",
        )
        val first = LocalDate.parse(BuiltInTimetable.days.first().gregorianDate)
        assertEquals(1, SchedulingEngine.countSkippedDays(listOf(blank), 10, zone, LocalDateTime.of(first, LocalTime.of(0, 0))))
    }

    // متابعة (ج): مفتاح التخزين لكل دقيقة — نفس الدقيقة مفتاح واحد،
    // والدقيقة التالية مفتاح مختلف (فقط عندها يعاد الحساب).
    @Test fun skippedDaysCacheMinuteBucketsByMinute() {
        val minute = 1_767_000_000_000L
        assertEquals(SchedulingEngine.skippedDaysCacheMinute(minute), SchedulingEngine.skippedDaysCacheMinute(minute + 59_999L))
        assertEquals(SchedulingEngine.skippedDaysCacheMinute(minute), SchedulingEngine.skippedDaysCacheMinute(minute + 1_000L))
        assertEquals(
            "the next minute must be a different key",
            SchedulingEngine.skippedDaysCacheMinute(minute) + 1,
            SchedulingEngine.skippedDaysCacheMinute(minute + 60_000L),
        )
    }
}
