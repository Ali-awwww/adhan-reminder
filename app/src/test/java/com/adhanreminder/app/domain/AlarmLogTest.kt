package com.adhanreminder.app.domain

import com.adhanreminder.app.data.local.AlarmLogEntry
import com.adhanreminder.app.data.local.AlarmOutcome
import com.adhanreminder.app.data.local.PrayerKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات منطق «سجلّ المنبهات» الخالص (البند 73): لافتة «فاتك»،
 * نصوص الحالات، وحدّ الحذف (30 يوماً).
 */
class AlarmLogTest {
    private val now = 1_767_000_000_000L

    private fun entry(
        prayer: PrayerKey = PrayerKey.FAJR,
        triggerAtMillis: Long,
        outcome: AlarmOutcome = AlarmOutcome.MISSED,
        requestCode: Int = 101,
    ) = AlarmLogEntry(
        prayerKey = prayer,
        gregorianDate = "2026-12-10",
        triggerAtMillis = triggerAtMillis,
        requestCode = requestCode,
        outcome = outcome,
        recordedAtMillis = triggerAtMillis,
    )

    @Test fun latestMissedReturnsNewestMissedFajrWithin24h() {
        val entries = listOf(
            entry(triggerAtMillis = now - 2L * 60 * 60 * 1000, requestCode = 101),
            entry(prayer = PrayerKey.DHUHR, triggerAtMillis = now - 1L * 60 * 60 * 1000, requestCode = 102),
            entry(triggerAtMillis = now - 30L * 60 * 60 * 1000, requestCode = 103),
        )
        val latest = AlarmLog.latestMissed(entries, now)
        assertEquals("the newest missed inside 24h wins (Dhuhr, 1h ago)", 102, latest?.requestCode)
    }

    @Test fun latestMissedIgnoresFiredAndNotificationBlocked() {
        val entries = listOf(
            entry(triggerAtMillis = now - 1L * 60 * 60 * 1000, outcome = AlarmOutcome.FIRED),
            entry(triggerAtMillis = now - 2L * 60 * 60 * 1000, outcome = AlarmOutcome.NOTIFICATION_BLOCKED),
        )
        assertNull(AlarmLog.latestMissed(entries, now))
    }

    @Test fun latestMissedIgnoresStaleAndFutureEntries() {
        val entries = listOf(
            entry(triggerAtMillis = now - 25L * 60 * 60 * 1000),
            entry(triggerAtMillis = now + 60 * 60 * 1000),
        )
        assertNull(AlarmLog.latestMissed(entries, now))
    }

    @Test fun latestMissedIsNullWhenLogIsEmpty() {
        assertNull(AlarmLog.latestMissed(emptyList(), now))
    }

    @Test fun outcomeLabelsAreArabicAndDistinct() {
        assertEquals("رنّ", AlarmLog.outcomeLabelAr(AlarmOutcome.FIRED))
        assertEquals("فاتك", AlarmLog.outcomeLabelAr(AlarmOutcome.MISSED))
        assertEquals("رنّ بلا إشعار", AlarmLog.outcomeLabelAr(AlarmOutcome.NOTIFICATION_BLOCKED))
    }

    @Test fun pruneCutoffIsExactly30Days() {
        assertEquals(now - 30L * 24 * 60 * 60 * 1000, AlarmLog.pruneCutoff(now))
        assertTrue(AlarmLog.RETENTION_MILLIS == 30L * 24 * 60 * 60 * 1000)
    }

    @Test fun isTestEntryMatchesOnlyTheTestRequestCode() {
        // متابعة N7: سطر الاختبار يُميَّز بمعرّف طلبه وحده.
        val testCode = 899999
        assertTrue(AlarmLog.isTestEntry(entry(triggerAtMillis = now, requestCode = testCode), testCode))
        assertFalse(AlarmLog.isTestEntry(entry(triggerAtMillis = now, requestCode = 101), testCode))
        assertFalse(AlarmLog.isTestEntry(entry(triggerAtMillis = now, requestCode = testCode), 101))
    }
}
