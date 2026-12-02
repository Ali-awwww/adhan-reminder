package com.adhanreminder.app.domain

import com.adhanreminder.app.data.BuiltInTimetable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TimetableValidatorTest {
    @Test fun validMonthLengthsAreReady() {
        listOf(28, 29, 30, 31).forEach { count ->
            val result = TimetableValidator.validate(ParsedTimetable("محرم", 1447, 20, days(count), emptyList()))
            assertTrue("count=$count", result.summary.isReady)
            assertEquals(0, result.summary.flaggedCells)
        }
    }

    @Test fun invalidMonthLengthsProduceAdvisoryMonthFlagsOnly() {
        listOf(7, 27, 32).forEach { count ->
            val result = TimetableValidator.validate(ParsedTimetable("محرم", 1447, 20, days(count), emptyList()))
            assertFalse("count=$count", result.summary.isReady)
            assertTrue(result.days.all { day -> day.flags.any { it.field == "month" && TimetableValidator.isAdvisoryFlag(it) } })
            assertTrue(result.days.none { day -> day.flags.any { TimetableValidator.isMandatoryFlag(it) } })
        }
    }

    @Test fun badOrderAndMissingValuesAreMandatoryFlags() {
        val days = days(28).mapIndexed { index, day -> if (index == 0) day.copy(dhuhr = RawTime("12:35", "PM"), asr = RawTime("11:00", "AM")) else day }
        val result = TimetableValidator.validate(ParsedTimetable("محرم", 1447, 20, days, emptyList()))
        assertFalse(result.summary.isReady)
        val dayFlag = result.days.first().flags.first { it.field == "day" && it.reason.contains("ترتيب") }
        assertTrue(TimetableValidator.isMandatoryFlag(dayFlag))
        assertFalse(TimetableValidator.hasValidPrayerOrder(PrayerTimes24("03:26", "12:35", "11:00", "19:55", "21:36")))
        assertTrue(TimetableValidator.hasValidPrayerOrder(PrayerTimes24("03:26", "12:35", "16:25", "19:55", "21:36")))
    }

    @Test fun monthBoundaryDatesMustBeConsecutive() {
        val input = listOf(dayFor("2025-01-31"), dayFor("2025-02-01")) + (2..28).map { dayFor("2025-02-%02d".format(it)) }
        val result = TimetableValidator.validate(ParsedTimetable("رجب", 1447, 20, input, emptyList()))
        assertTrue(result.days.none { it.flags.any { flag -> flag.field == "date" } })
    }

    @Test fun dateGapIsAdvisoryFlagOnCurrentDay() {
        val input = listOf(dayFor("2025-01-01"), dayFor("2025-01-03")) + (4..29).map { dayFor("2025-01-%02d".format(it)) }
        val result = TimetableValidator.validate(ParsedTimetable("رجب", 1447, 20, input, emptyList()))
        val dateFlag = result.days[1].flags.first { it.field == "date" }
        assertTrue(TimetableValidator.isAdvisoryFlag(dateFlag))
    }

    @Test fun builtInTablePassesFajrBeforeSunriseCheck() {
        val result = TimetableValidator.validate(
            ParsedTimetable(BuiltInTimetable.MONTH_NAME, BuiltInTimetable.HIJRI_YEAR, null, tableDaysWithSunrise(), emptyList()),
        )
        assertTrue(result.summary.isReady)
        assertTrue(result.days.none { day -> day.flags.any { it.field == "fajr" } })
    }

    @Test fun isFajrBeforeSunriseBoundary() {
        val tableDay = BuiltInTimetable.days.first()
        assertTrue(TimetableValidator.isFajrBeforeSunrise(tableDay.fajr, tableDay.sunrise))
        assertFalse(TimetableValidator.isFajrBeforeSunrise(tableDay.sunrise, tableDay.sunrise))
        assertFalse(TimetableValidator.isFajrBeforeSunrise("08:00", tableDay.sunrise))
        assertTrue(TimetableValidator.isFajrBeforeSunrise(null, tableDay.sunrise))
        assertTrue(TimetableValidator.isFajrBeforeSunrise(tableDay.fajr, null))
        assertTrue(TimetableValidator.isFajrBeforeSunrise("xx", tableDay.sunrise))
    }

    @Test fun fajrAtOrAfterSunriseIsMandatoryFajrFlag() {
        val tableDay = BuiltInTimetable.days.first()
        listOf(tableDay.sunrise, "08:00").forEach { badFajr ->
            val days = tableDaysWithSunrise().mapIndexed { index, day ->
                if (index == 0) day.copy(fajr = RawTime(badFajr, null)) else day
            }
            val result = TimetableValidator.validate(
                ParsedTimetable(BuiltInTimetable.MONTH_NAME, BuiltInTimetable.HIJRI_YEAR, null, days, emptyList()),
            )
            val flag = result.days.first().flags.firstOrNull { it.field == "fajr" && it.reason.contains("الشروق") }
            assertTrue("fajr=$badFajr should be flagged", flag != null)
            assertTrue(TimetableValidator.isMandatoryFlag(flag!!))
        }
    }

    @Test fun missingSunriseSkipsFajrSunriseCheckSilently() {
        val tableDay = BuiltInTimetable.days.first()
        val days = tableDaysWithSunrise().mapIndexed { index, day ->
            if (index == 0) day.copy(fajr = RawTime("08:00", null), sunrise = RawTime(null, null)) else day
        }
        val result = TimetableValidator.validate(
            ParsedTimetable(BuiltInTimetable.MONTH_NAME, BuiltInTimetable.HIJRI_YEAR, null, days, emptyList()),
        )
        assertTrue(result.days.first().flags.none { it.field == "fajr" })
    }

    // متابعة (د): تعديل خلية الفجر يعيد فحص الفجر قبل الشروق — الشروق
    // يُستخرج من نص العلم نفسه (لا يُخزَّن في PrayerDay).
    @Test fun editingFajrToValidTimeClearsSunriseFlag() {
        val tableDay = BuiltInTimetable.days.first()
        val flag = ReviewFlag(
            tableDay.gregorianDate, "fajr",
            TimetableValidator.fajrSunriseFlagReason("08:00", tableDay.sunrise),
        )
        assertEquals(
            "correcting Fajr to before sunrise must clear the flag",
            null,
            TimetableValidator.fajrSunriseFlagAfterEdit(listOf(flag), tableDay.fajr),
        )
    }

    @Test fun reenteringSameWrongFajrKeepsSunriseFlag() {
        val tableDay = BuiltInTimetable.days.first()
        val flag = ReviewFlag(
            tableDay.gregorianDate, "fajr",
            TimetableValidator.fajrSunriseFlagReason("08:00", tableDay.sunrise),
        )
        val kept = TimetableValidator.fajrSunriseFlagAfterEdit(listOf(flag), "08:00")
        assertNotNull("re-entering the same wrong Fajr must NOT clear the flag", kept)
        assertEquals(tableDay.sunrise, TimetableValidator.extractSunriseFromFajrFlagReason(kept!!.reason))
        assertTrue(kept.reason.contains("08:00"))
        assertTrue(kept.reason.contains(tableDay.sunrise))
        assertTrue(TimetableValidator.isMandatoryFlag(kept))
    }

    @Test fun editingFajrToAnotherWrongTimeUpdatesFlagReason() {
        val tableDay = BuiltInTimetable.days.first()
        val flag = ReviewFlag(
            tableDay.gregorianDate, "fajr",
            TimetableValidator.fajrSunriseFlagReason("08:00", tableDay.sunrise),
        )
        val kept = TimetableValidator.fajrSunriseFlagAfterEdit(listOf(flag), "07:45")
        assertNotNull(kept)
        assertTrue(kept!!.reason.contains("07:45"))
    }

    @Test fun fajrFlagWithoutSunriseInReasonIsNotRechecked() {
        val firstDate = BuiltInTimetable.days.first().gregorianDate
        val otherFlag = ReviewFlag(firstDate, "fajr", "ملاحظة أخرى عن الفجر")
        assertEquals(null, TimetableValidator.fajrSunriseFlagAfterEdit(listOf(otherFlag), "08:00"))
        assertEquals(null, TimetableValidator.fajrSunriseFlagAfterEdit(emptyList(), "08:00"))
        assertEquals(null, TimetableValidator.extractSunriseFromFajrFlagReason("لا شروق هنا"))
    }

    @Test fun unknownFlagFieldsAreNeverMandatoryNorAdvisory() {
        val firstDate = BuiltInTimetable.days.first().gregorianDate
        listOf("sunrise", "note", "weekday", "").forEach { field ->
            val flag = ReviewFlag(firstDate, field, "ملاحظة تجريبية")
            assertFalse("field=$field", TimetableValidator.isMandatoryFlag(flag))
            assertFalse("field=$field", TimetableValidator.isAdvisoryFlag(flag))
            assertFalse("field=$field", TimetableValidator.isKnownFlag(flag))
        }
        listOf("fajr", "dhuhr", "asr", "maghrib", "isha", "day").forEach { field ->
            val flag = ReviewFlag(firstDate, field, "سبب")
            assertTrue("field=$field", TimetableValidator.isMandatoryFlag(flag))
            assertTrue("field=$field", TimetableValidator.isKnownFlag(flag))
        }
        listOf("month", "date").forEach { field ->
            val flag = ReviewFlag(firstDate, field, "سبب")
            assertTrue("field=$field", TimetableValidator.isAdvisoryFlag(flag))
            assertFalse("field=$field", TimetableValidator.isMandatoryFlag(flag))
            assertTrue("field=$field", TimetableValidator.isKnownFlag(flag))
        }
    }

    @Test fun unknownModelFlagIsKeptAsInformationOnly() {
        val firstDate = BuiltInTimetable.days.first().gregorianDate
        val flags = listOf(ReviewFlag(firstDate, "sunrise", "عمود الشروق غير واضح"))
        val result = TimetableValidator.validate(
            ParsedTimetable(BuiltInTimetable.MONTH_NAME, BuiltInTimetable.HIJRI_YEAR, null, tableDaysWithSunrise(), flags),
        )
        val dayFlag = result.days.first().flags.first { it.field == "sunrise" }
        assertFalse(TimetableValidator.isMandatoryFlag(dayFlag))
        assertFalse(TimetableValidator.isAdvisoryFlag(dayFlag))
        assertFalse(TimetableValidator.isKnownFlag(dayFlag))
        // Nothing in the whole timetable blocks Approve: no mandatory, no advisory.
        assertTrue(result.days.all { day -> day.flags.none { TimetableValidator.isMandatoryFlag(it) } })
        assertTrue(result.days.all { day -> day.flags.none { TimetableValidator.isAdvisoryFlag(it) } })
    }

    private fun tableDaysWithSunrise(): List<RawPrayerDay> = BuiltInTimetable.days.map { tableDay ->
        RawPrayerDay(
            tableDay.gregorianDate,
            tableDay.hijriDay,
            RawTime(tableDay.fajr, null),
            RawTime(tableDay.sunrise, null),
            RawTime(tableDay.dhuhr, null),
            RawTime(tableDay.asr, null),
            RawTime(tableDay.maghrib, null),
            RawTime(tableDay.isha, null),
        )
    }

    private fun days(count: Int): List<RawPrayerDay> = (1..count).map { dayFor(LocalDate.of(2025, 6, 1).plusDays((it - 1).toLong()).toString()) }

    private fun dayFor(date: String) = RawPrayerDay(date, null, RawTime("03:26", "AM"), RawTime(null, null), RawTime("12:35", "PM"), RawTime("04:25", "PM"), RawTime("07:55", "PM"), RawTime("09:36", "PM"))
}
