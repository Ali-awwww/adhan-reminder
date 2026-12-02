package com.adhanreminder.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * اختبارات حاسبة المواقيت الفلكية (طريقة رابطة العالم الإسلامي).
 * القيم المثبتة هنا مطابقة للنسخة المرجعية Python (mwl_calc_reference.py)
 * ولجدول وزارة الأوقاف السابق بفارق أقصاه دقيقتان.
 */
class PrayerTimesCalculatorTest {

    @Test fun firstRajabDayMatchesReferenceCalculation() {
        val days = PrayerTimesCalculator.calculateDays(LocalDate.of(2026, 12, 10), 1)
        val day = days.single()
        assertEquals("2026-12-10", day.gregorianDate)
        assertEquals("05:58", day.fajr)
        assertEquals("07:30", day.sunrise)
        assertEquals("12:23", day.dhuhr)
        assertEquals("14:58", day.asr)
        assertEquals("17:16", day.maghrib)
        assertEquals("18:42", day.isha)
    }

    @Test fun lastRajabDayMatchesReferenceCalculation() {
        val days = PrayerTimesCalculator.calculateDays(LocalDate.of(2027, 1, 8), 1)
        val day = days.single()
        assertEquals("2027-01-08", day.gregorianDate)
        assertEquals("06:10", day.fajr)
        assertEquals("07:41", day.sunrise)
        assertEquals("12:37", day.dhuhr)
        assertEquals("15:13", day.asr)
        assertEquals("17:32", day.maghrib)
        assertEquals("18:58", day.isha)
    }

    @Test fun thirtyDaysAreOrderedAndDriftSlowly() {
        val days = PrayerTimesCalculator.calculateDays(LocalDate.of(2026, 12, 10), 30)
        assertEquals(30, days.size)
        assertEquals("2026-12-10", days.first().gregorianDate)
        assertEquals("2027-01-08", days.last().gregorianDate)
        days.forEach { day ->
            val times = listOf(day.fajr, day.sunrise, day.dhuhr, day.asr, day.maghrib, day.isha)
            assertEquals(times, times.sorted())
            assertTrue(day.fajr < day.sunrise)
        }
        days.zipWithNext().forEach { (prev, curr) ->
            listOf(
                prev.fajr to curr.fajr,
                prev.sunrise to curr.sunrise,
                prev.dhuhr to curr.dhuhr,
                prev.asr to curr.asr,
                prev.maghrib to curr.maghrib,
                prev.isha to curr.isha,
            ).forEach { (before, after) ->
                val drift = minutes(after) - minutes(before)
                assertTrue("Drift $drift on ${curr.gregorianDate}", drift in 0..2)
            }
        }
    }

    @Test fun nonPositiveCountReturnsEmptyList() {
        assertEquals(emptyList<PrayerTimesCalculator.CalculatedDay>(), PrayerTimesCalculator.calculateDays(LocalDate.of(2026, 12, 10), 0))
        assertEquals(emptyList<PrayerTimesCalculator.CalculatedDay>(), PrayerTimesCalculator.calculateDays(LocalDate.of(2026, 12, 10), -5))
    }

    private fun minutes(hhmm: String): Int {
        val parts = hhmm.split(":")
        return parts[0].toInt() * 60 + parts[1].toInt()
    }
}
