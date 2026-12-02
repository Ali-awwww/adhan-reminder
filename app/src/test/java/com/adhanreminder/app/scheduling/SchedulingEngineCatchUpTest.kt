package com.adhanreminder.app.scheduling

import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.adhanreminder.app.AdhanApplication
import com.adhanreminder.app.data.BuiltInTimetable
import com.adhanreminder.app.data.local.AlarmOutcome
import com.adhanreminder.app.data.local.MonthSchedule
import com.adhanreminder.app.data.local.PrayerKey
import com.adhanreminder.app.data.local.ScheduleStatus
import com.adhanreminder.app.data.local.ScheduledAlarm
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Catch-up integration: a Fajr alarm whose trigger passed while the phone was
 * "off" (2h10m ago) must produce exactly one «فاتك تذكير» notification, while
 * a stale (13h), a future, and an already-fired alarm produce none.
 * "Now" is today at Fajr + 2h (08:00 with the December table), anchored to
 * the real wall clock: the missed alarm's trigger is always today, so the
 * MISSED entry it logs survives the 30-day prune in logAlarmOutcome on any
 * run date (a fixed 2026-12-10 anchor would be pruned after ≈2027-01-09).
 * Times of day still come from the built-in table, so every expectation
 * (adhan time = firstDay.fajr, date label = firstDay.gregorianDate) is
 * unchanged; only the calendar day follows today.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SchedulingEngineCatchUpTest {

    private lateinit var app: AdhanApplication
    private val zone = ZoneId.systemDefault()
    private val firstDay = BuiltInTimetable.days.first()
    // يوم الاختبار = اليوم الحقيقي (من ساعة الحائط)، ووقته = الفجر + ساعتين.
    private val anchorDate = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone).toLocalDate()
    private val nowDateTime = LocalDateTime.of(anchorDate, LocalTime.parse(firstDay.fajr).plusHours(2))
    private val nowMillis = nowDateTime.atZone(zone).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        runBlocking {
            app.repository.deleteAllData()
            app.settings.clearUserData()
        }
        SchedulingEngine.nowProvider = { nowDateTime }
    }

    @After
    fun tearDown() {
        SchedulingEngine.nowProvider = { LocalDateTime.now(it) }
        runBlocking {
            app.repository.deleteAllData()
            app.settings.clearUserData()
        }
    }

    private fun triggerMillis(dateTime: LocalDateTime): Long =
        dateTime.atZone(zone).toInstant().toEpochMilli()

    private suspend fun seedScheduleWithAlarms(): Long {
        val scheduleId = app.repository.insertSchedule(
            MonthSchedule(
                hijriMonthLabel = BuiltInTimetable.LABEL,
                createdAtMillis = System.currentTimeMillis(),
                status = ScheduleStatus.APPROVED,
            ),
        )
        app.repository.insertPrayerDays(BuiltInTimetable.toPrayerDays(scheduleId))
        // أوقات التشغيل من ساعات الجدول لكن على يوم الاختبار (اليوم الحقيقي)،
        // لا على تاريخ الجدول الثابت — وإلا مات سجلّ «فاتك» بالحذف.
        val fajrTrigger = triggerMillis(LocalDateTime.of(anchorDate, LocalTime.parse(firstDay.fajr).minusMinutes(10)))
        val futureTrigger = triggerMillis(LocalDateTime.of(anchorDate, LocalTime.parse(firstDay.dhuhr).minusMinutes(10)))
        app.repository.insertAlarms(
            listOf(
                // Missed: Fajr trigger 2h10m ago, never rang.
                ScheduledAlarm(scheduleId = scheduleId, prayerKey = PrayerKey.FAJR, gregorianDate = firstDay.gregorianDate, triggerAtMillis = fajrTrigger, requestCode = 101),
                // Stale: 13h ago, outside the 12h window.
                ScheduledAlarm(scheduleId = scheduleId, prayerKey = PrayerKey.DHUHR, gregorianDate = firstDay.gregorianDate, triggerAtMillis = nowMillis - 13L * 60 * 60 * 1000, requestCode = 102),
                // Future: Dhuhr trigger later today.
                ScheduledAlarm(scheduleId = scheduleId, prayerKey = PrayerKey.ASR, gregorianDate = firstDay.gregorianDate, triggerAtMillis = futureTrigger, requestCode = 103),
                // Already fired: same Fajr trigger, marked fired.
                ScheduledAlarm(scheduleId = scheduleId, prayerKey = PrayerKey.MAGHRIB, gregorianDate = firstDay.gregorianDate, triggerAtMillis = fajrTrigger, requestCode = 104, fired = true),
            ),
        )
        return scheduleId
    }

    private fun postedMissed(): Notification? =
        Shadows.shadowOf(app.getSystemService(NotificationManager::class.java))
            .getNotification(MissedAlarmCatchUp.MISSED_NOTIFICATION_ID)

    private fun postedCount(): Int =
        Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.size

    @Test fun missedAlarmWithinWindowPostsOneNotification() = runBlocking {
        val scheduleId = seedScheduleWithAlarms()

        val count = MissedAlarmCatchUp.notifyMissed(app, app.repository, app.settings, nowMillis)

        assertEquals(1, count)
        assertEquals(1, postedCount())
        val notification = postedMissed()
        assertNotNull(notification)
        assertTrue(notification!!.extras.getString(Notification.EXTRA_TITLE)?.contains("الفجر") == true)
        assertTrue(notification.extras.getString(Notification.EXTRA_TEXT)?.contains(firstDay.fajr) == true)
        assertTrue(notification.extras.getString(Notification.EXTRA_TEXT)?.contains(firstDay.gregorianDate) == true)
        // The missed row is marked fired so it is never reported twice.
        val alarms = app.repository.getAlarms(scheduleId)
        assertTrue(alarms.first { it.requestCode == 101 }.fired)
        // The stale row is untouched.
        assertTrue(!alarms.first { it.requestCode == 102 }.fired)
    }

    // البند 73 + متابعة (هـ): الفائت يُسجَّل «فاتك» في سجلّ المنبهات —
    // والفائت فقط: القديم خارج النافذة والقادم والمطلَق أصلاً لا تُسجَّل.
    @Test fun missedAlarmIsRecordedInAlarmLog() = runBlocking {
        seedScheduleWithAlarms()

        MissedAlarmCatchUp.notifyMissed(app, app.repository, app.settings, nowMillis)

        val log = app.repository.getAlarmLog()
        assertEquals("exactly the one missed alarm is logged", 1, log.size)
        val entry = log.first()
        assertEquals(PrayerKey.FAJR, entry.prayerKey)
        assertEquals(firstDay.gregorianDate, entry.gregorianDate)
        assertEquals(101, entry.requestCode)
        assertEquals(AlarmOutcome.MISSED, entry.outcome)
        // وإن أُعيد اللحاق فلا يتكرر التسجيل: الصف صار مطلقاً.
        MissedAlarmCatchUp.notifyMissed(app, app.repository, app.settings, nowMillis)
        assertEquals(1, app.repository.getAlarmLog().size)
    }

    @Test fun rescheduleAllCatchesUpMissedAlarmsBeforeWiping() = runBlocking {
        seedScheduleWithAlarms()

        val count = SchedulingEngine(app, app.repository, app.settings).rescheduleAll()

        assertTrue("Expected future alarms to be scheduled", count > 0)
        assertEquals(1, postedCount())
        assertTrue(postedMissed()?.extras?.getString(Notification.EXTRA_TITLE)?.contains("الفجر") == true)
    }

    @Test fun noNotificationWhenNothingMissed() = runBlocking {
        val scheduleId = app.repository.insertSchedule(
            MonthSchedule(
                hijriMonthLabel = BuiltInTimetable.LABEL,
                createdAtMillis = System.currentTimeMillis(),
                status = ScheduleStatus.APPROVED,
            ),
        )
        app.repository.insertPrayerDays(BuiltInTimetable.toPrayerDays(scheduleId))
        app.repository.insertAlarms(
            listOf(
                ScheduledAlarm(
                    scheduleId = scheduleId,
                    prayerKey = PrayerKey.ASR,
                    gregorianDate = firstDay.gregorianDate,
                    triggerAtMillis = triggerMillis(LocalDateTime.of(anchorDate, LocalTime.parse(firstDay.dhuhr).minusMinutes(10))),
                    requestCode = 103,
                ),
            ),
        )

        val count = MissedAlarmCatchUp.notifyMissed(app, app.repository, app.settings, nowMillis)

        assertEquals(0, count)
        assertEquals(0, postedCount())
        assertNull(postedMissed())
        assertTrue("nothing missed means nothing logged", app.repository.getAlarmLog().isEmpty())
    }
}
