package com.adhanreminder.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "month_schedules")
data class MonthSchedule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hijriMonthLabel: String,
    val createdAtMillis: Long,
    val status: ScheduleStatus = ScheduleStatus.DRAFT,
    val sourceImagePath: String? = null,
)

@Entity(
    tableName = "prayer_days",
    foreignKeys = [
        ForeignKey(
            entity = MonthSchedule::class,
            parentColumns = ["id"],
            childColumns = ["scheduleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["scheduleId"]),
        Index(value = ["gregorianDate"]),
    ],
)
data class PrayerDay(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scheduleId: Long,
    val gregorianDate: String,
    val hijriDay: Int? = null,
    val fajr: String,
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String,
    val reviewFlagsJson: String = "[]",
)

@Entity(
    tableName = "scheduled_alarms",
    foreignKeys = [
        ForeignKey(
            entity = MonthSchedule::class,
            parentColumns = ["id"],
            childColumns = ["scheduleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["scheduleId"]),
        Index(value = ["gregorianDate"]),
        Index(value = ["scheduleId", "requestCode"], unique = true),
    ],
)
data class ScheduledAlarm(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scheduleId: Long,
    val prayerKey: PrayerKey,
    val gregorianDate: String,
    val triggerAtMillis: Long,
    val requestCode: Int,
    val fired: Boolean = false,
)

enum class ScheduleStatus { DRAFT, APPROVED, ARCHIVED }

enum class PrayerKey { FAJR, DHUHR, ASR, MAGHRIB, ISHA }

/**
 * نتيجة المنبه كما تُسجَّل في سجلّ المنبهات (البند 73).
 * - FIRED: رنّ بالمسار الطبيعي (إشعار + شاشة رنين).
 * - MISSED: فات وقته دون أن يرنّ (وجده اللحاق في `MissedAlarmCatchUp`).
 * - NOTIFICATION_BLOCKED: رنّ والإشعارات معطلة (البند 69) — رنين مباشر
 *   بلا إشعار، يُسجَّل حتى لا يمرّ بصمت.
 */
enum class AlarmOutcome { FIRED, MISSED, NOTIFICATION_BLOCKED }

/**
 * سطر في «سجلّ المنبهات» (البند 73). يُسجَّل عند الرنين وعند اللحاق
 * بالفائت، ويبقى 30 يوماً ثم يُحذف. المنبهات المخزنة نفسها تُمسح عند كل
 * إعادة جدولة، فلا يصلح الاعتماد عليها سجلاً — لهذا جدول مستقل.
 * القيد الفريد (requestCode, triggerAtMillis) يمنع تسجيل المنبه نفسه
 * مرتين (إعادة بث مثلاً) — الإدخال المكرر يُتجاهل بصمت.
 */
@Entity(
    tableName = "alarm_log",
    indices = [
        Index(value = ["triggerAtMillis"]),
        Index(value = ["requestCode", "triggerAtMillis"], unique = true),
    ],
)
data class AlarmLogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val prayerKey: PrayerKey,
    val gregorianDate: String,
    val triggerAtMillis: Long,
    val requestCode: Int,
    val outcome: AlarmOutcome,
    val recordedAtMillis: Long,
)
