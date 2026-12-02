package com.adhanreminder.app.data

import com.adhanreminder.app.domain.PrayerTimes24
import com.adhanreminder.app.domain.TimetableValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class BuiltInTimetableTest {
    @Test fun safirahTimetableHas30ConsecutiveDaysWithExactBoundaryAndMidMonthTimes() {
        val days = BuiltInTimetable.days
        assertEquals(30, days.size)
        assertEquals("جدول السفيرة — رجب 1448 (محسوب فلكياً)", BuiltInTimetable.LABEL)

        val first = days.first()
        assertEquals("2026-12-10", first.gregorianDate)
        assertEquals(1, first.hijriDay)
        assertEquals("06:00", first.fajr)
        assertEquals("07:32", first.sunrise)
        assertEquals("12:24", first.dhuhr)
        assertEquals("14:59", first.asr)
        assertEquals("17:18", first.maghrib)
        assertEquals("18:44", first.isha)

        val mid = days.first { it.gregorianDate == "2026-12-25" }
        assertEquals(16, mid.hijriDay)
        assertEquals("06:08", mid.fajr)
        assertEquals("07:40", mid.sunrise)
        assertEquals("12:31", mid.dhuhr)
        assertEquals("15:04", mid.asr)
        assertEquals("17:23", mid.maghrib)
        assertEquals("18:49", mid.isha)

        val last = days.last()
        assertEquals("2027-01-08", last.gregorianDate)
        assertEquals(30, last.hijriDay)
        assertEquals("06:11", last.fajr)
        assertEquals("07:43", last.sunrise)
        assertEquals("12:37", last.dhuhr)
        assertEquals("15:14", last.asr)
        assertEquals("17:33", last.maghrib)
        assertEquals("18:59", last.isha)

        days.forEachIndexed { index, day ->
            assertEquals(index + 1, day.hijriDay)
            assertTrue(
                "Invalid order on ${day.gregorianDate}",
                TimetableValidator.hasValidPrayerOrder(
                    PrayerTimes24(day.fajr, day.dhuhr, day.asr, day.maghrib, day.isha),
                ),
            )
        }

        days.zipWithNext().forEach { (prev, curr) ->
            val diff = ChronoUnit.DAYS.between(LocalDate.parse(prev.gregorianDate), LocalDate.parse(curr.gregorianDate))
            assertEquals(1L, diff)
        }
    }

    @Test fun toPrayerDaysMapsOnlyFivePrayersWithoutSunrise() {
        val entities = BuiltInTimetable.toPrayerDays(scheduleId = 7L)
        assertEquals(30, entities.size)
        val dec25 = entities.first { it.gregorianDate == "2026-12-25" }
        assertEquals(7L, dec25.scheduleId)
        assertEquals("06:08", dec25.fajr)
        assertEquals("12:31", dec25.dhuhr)
        assertEquals("15:04", dec25.asr)
        assertEquals("17:23", dec25.maghrib)
        assertEquals("18:49", dec25.isha)
    }

    @Test fun monthNameAndYearConstantsMatchLabel() {
        // Drift guard for N1: the flow test reads the month/year from these
        // constants, so they must stay in sync with the table label.
        assertTrue(BuiltInTimetable.LABEL.contains(BuiltInTimetable.MONTH_NAME))
        assertTrue(BuiltInTimetable.LABEL.contains(BuiltInTimetable.HIJRI_YEAR.toString()))
    }
}
