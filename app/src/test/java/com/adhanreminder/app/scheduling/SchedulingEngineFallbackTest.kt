package com.adhanreminder.app.scheduling

import androidx.test.core.app.ApplicationProvider
import com.adhanreminder.app.AdhanApplication
import com.adhanreminder.app.data.local.MonthSchedule
import com.adhanreminder.app.data.local.PrayerDay
import com.adhanreminder.app.data.local.ScheduleStatus
import com.adhanreminder.app.domain.PrayerTimesCalculator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * التغطية المحسوبة الاحتياطية تبدأ من اليوم لا الغد: عند انتهاء الجدول
 * المعتمَد قبل اليوم، صلوات اليوم المتبقية تُجدول ولا تُفقد، والماضية
 * يرشّحها AlarmCalculator فلا يُجدول أي منبه في الماضي.
 * "الآن" مثبّت عبر nowProvider على اليوم الحقيقي (حارس الاحتياطي يستخدم
 * LocalDate.now() الحقيقي)، ووقته يتحكم بما تبقّى من صلوات اليوم.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SchedulingEngineFallbackTest {

    private lateinit var app: AdhanApplication
    private val zone = ZoneId.systemDefault()
    private val today: LocalDate = LocalDate.now(zone)

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        runBlocking {
            app.repository.deleteAllData()
            app.settings.clearUserData()
        }
    }

    @After
    fun tearDown() {
        SchedulingEngine.nowProvider = { LocalDateTime.now(it) }
        runBlocking {
            app.repository.deleteAllData()
            app.settings.clearUserData()
        }
    }

    /** جدول معتمَد انتهى أمس — الحالة الوحيدة التي تُطلق الاحتياطي. */
    private suspend fun seedExpiredSchedule() {
        val scheduleId = app.repository.insertSchedule(
            MonthSchedule(
                hijriMonthLabel = "جدول منتهٍ",
                createdAtMillis = System.currentTimeMillis(),
                status = ScheduleStatus.APPROVED,
            ),
        )
        app.repository.insertPrayerDays(
            listOf(
                PrayerDay(
                    scheduleId = scheduleId,
                    gregorianDate = today.minusDays(1).toString(),
                    fajr = "05:58",
                    dhuhr = "12:23",
                    asr = "14:58",
                    maghrib = "17:16",
                    isha = "18:42",
                ),
            ),
        )
    }

    @Test fun fallbackStartsTodayAndRescuesRemainingPrayers() = runBlocking {
        seedExpiredSchedule()
        // أول اليوم: صلوات اليوم الخمس كلها قادمة، فيجب أن تُجدول كلها.
        val now = LocalDateTime.of(today, LocalTime.of(0, 1))
        SchedulingEngine.nowProvider = { now }

        val count = SchedulingEngine(app, app.repository, app.settings).rescheduleAll()

        val approved = app.repository.getLatestApprovedSchedule()
        assertEquals(PrayerTimesCalculator.FALLBACK_LABEL, approved?.hijriMonthLabel)
        val days = app.repository.getPrayerDays(approved!!.id)
        assertEquals(PrayerTimesCalculator.FALLBACK_DAYS, days.size)
        assertEquals("coverage must start today, not tomorrow", today.toString(), days.minOf { it.gregorianDate })
        assertEquals(today.plusDays(29).toString(), days.maxOf { it.gregorianDate })

        val alarms = app.repository.getAlarms(approved.id)
        assertEquals(count, alarms.size)
        assertEquals("all five of today's prayers are rescued", 5, alarms.count { it.gregorianDate == today.toString() })
        val nowMillis = now.atZone(zone).toInstant().toEpochMilli()
        assertTrue("no alarm may be scheduled in the past", alarms.all { it.triggerAtMillis > nowMillis })
    }

    @Test fun fallbackLateAtNightSchedulesNoPastAlarms() = runBlocking {
        seedExpiredSchedule()
        // آخر اليوم: صلوات اليوم كلها مضت، فلا منبه لليوم ولا منبه ماضٍ،
        // والتغطية تستمر من الغد دون فجوة.
        val now = LocalDateTime.of(today, LocalTime.of(23, 59))
        SchedulingEngine.nowProvider = { now }

        val count = SchedulingEngine(app, app.repository, app.settings).rescheduleAll()

        val approved = app.repository.getLatestApprovedSchedule()
        assertEquals(PrayerTimesCalculator.FALLBACK_LABEL, approved?.hijriMonthLabel)
        val alarms = app.repository.getAlarms(approved!!.id)
        assertEquals(count, alarms.size)
        assertEquals(0, alarms.count { it.gregorianDate == today.toString() })
        assertEquals(5, alarms.count { it.gregorianDate == today.plusDays(1).toString() })
        val nowMillis = now.atZone(zone).toInstant().toEpochMilli()
        assertTrue("no alarm may be scheduled in the past", alarms.all { it.triggerAtMillis > nowMillis })
    }
}
