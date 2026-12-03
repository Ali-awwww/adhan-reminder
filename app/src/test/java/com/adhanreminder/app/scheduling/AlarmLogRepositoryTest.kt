package com.adhanreminder.app.scheduling

import androidx.test.core.app.ApplicationProvider
import com.adhanreminder.app.AdhanApplication
import com.adhanreminder.app.data.local.AlarmOutcome
import com.adhanreminder.app.data.local.PrayerKey
import com.adhanreminder.app.domain.AlarmLog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * اختبارات تخزين «سجلّ المنبهات» (البند 73) على قاعدة Room الحقيقية
 * (Robolectric + قاعدة التطبيق نفسها، بما فيها ترحيل v1→v2):
 * تسجيل، قراءة مرتبة، منع التكرار، حذف الأقدم من 30 يوماً، ومسح الكل.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlarmLogRepositoryTest {

    private lateinit var app: AdhanApplication
    // «الآن» مربوط بساعة الحائط الحقيقية لا بتاريخ ثابت: logAlarmOutcome
    // يحذف عند كل إدخال ما هو أقدم من (الآن الحقيقي − 30 يوماً)، فتاريخ
    // ثابت من 2025 كان يجعل كل إدخال يُحذف بإدخاله نفسه.
    private val now = System.currentTimeMillis()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        runBlocking { app.repository.deleteAllData() }
    }

    @After
    fun tearDown() {
        runBlocking { app.repository.deleteAllData() }
    }

    @Test fun loggedOutcomeIsReadableNewestFirst() = runBlocking {
        app.repository.logAlarmOutcome(PrayerKey.FAJR, "2026-12-10", now - 3_600_000, 101, AlarmOutcome.FIRED)
        app.repository.logAlarmOutcome(PrayerKey.DHUHR, "2026-12-10", now - 1_800_000, 102, AlarmOutcome.MISSED)

        val log = app.repository.getAlarmLog()
        assertEquals(2, log.size)
        assertEquals("newest trigger first", 102, log.first().requestCode)
        assertEquals(AlarmOutcome.MISSED, log.first().outcome)
        assertEquals(PrayerKey.FAJR, log.last().prayerKey)

        val observed = app.repository.observeAlarmLog().first()
        assertEquals(2, observed.size)
    }

    @Test fun sameAlarmIsNeverLoggedTwice() = runBlocking {
        repeat(2) {
            app.repository.logAlarmOutcome(PrayerKey.FAJR, "2026-12-10", now, 101, AlarmOutcome.FIRED)
        }
        assertEquals(1, app.repository.getAlarmLog().size)
    }

    @Test fun entriesOlderThan30DaysDoNotSurviveALog() = runBlocking {
        // Pruning runs on every log call, so an entry older than 30 days is
        // removed by its own insert — it can never sit in the log.
        val staleTrigger = now - AlarmLog.RETENTION_MILLIS - 60_000L
        app.repository.logAlarmOutcome(PrayerKey.FAJR, "2026-11-01", staleTrigger, 101, AlarmOutcome.FIRED)
        assertTrue("a 31-day-old entry is pruned at once", app.repository.getAlarmLog().isEmpty())

        // An entry inside the window survives its own insert and the next one.
        val freshTrigger = now - 29L * 24 * 60 * 60 * 1000
        app.repository.logAlarmOutcome(PrayerKey.FAJR, "2026-11-11", freshTrigger, 102, AlarmOutcome.FIRED)
        app.repository.logAlarmOutcome(PrayerKey.DHUHR, "2026-12-10", now, 103, AlarmOutcome.FIRED)
        val log = app.repository.getAlarmLog()
        assertEquals(2, log.size)
        assertEquals("newest trigger first", 103, log.first().requestCode)
    }

    @Test fun sameTriggerOrdersByNewestRowFirst() = runBlocking {
        // متابعة N5: ربط `triggerAtMillis` يُحسم بـ `id DESC` — الأحدث
        // إدخالاً أولاً، لا بترتيب SQLite غير المحدد.
        app.repository.logAlarmOutcome(PrayerKey.FAJR, "2026-12-10", now, 101, AlarmOutcome.FIRED)
        app.repository.logAlarmOutcome(PrayerKey.DHUHR, "2026-12-10", now, 102, AlarmOutcome.FIRED)

        val log = app.repository.getAlarmLog()
        assertEquals(2, log.size)
        assertEquals("same trigger: later insert (higher id) first", 102, log.first().requestCode)
        assertEquals(101, log.last().requestCode)
    }

    @Test fun deleteAllDataClearsTheLog() = runBlocking {
        app.repository.logAlarmOutcome(PrayerKey.FAJR, "2026-12-10", now, 101, AlarmOutcome.FIRED)
        assertEquals(1, app.repository.getAlarmLog().size)

        app.repository.deleteAllData()

        assertTrue(app.repository.getAlarmLog().isEmpty())
    }
}
