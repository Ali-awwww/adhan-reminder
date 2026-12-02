package com.adhanreminder.app.scheduling

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.adhanreminder.app.MainActivity
import com.adhanreminder.app.R
import com.adhanreminder.app.data.AdhanRepository
import com.adhanreminder.app.data.SettingsRepository
import com.adhanreminder.app.data.local.ScheduledAlarm
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * لحاق بالمنبهات الفائتة (البند 60): منبهات AlarmManager لا تنجو من إيقاف
 * التشغيل، فمنبه فات والهاتف مغلق كان يضيع بصمت. عند كل إعادة جدولة (إقلاع
 * أو فتح التطبيق) تُفحص المنبهات المخزنة قبل مسحها: كل منبه لم يرن وفات وقته
 * ضمن آخر 12 ساعة يُبلَّغ عنه بإشعار واحد («فاتك تذكير صلاة الفجر — كان
 * الأذان 06:00»)، ويُعلَّم كمطلق حتى لا يتكرر الإبلاغ عنه.
 *
 * - نافذة 12 ساعة فقط: خبر أقدم من ذلك قديم لا يُزعج به المؤذن.
 * - منبه واحد → إشعار واحد باسمه؛ عدة منبهات → إشعار موجز واحد يسردها.
 * - لا يرمي أبداً: أي فشل هنا يجب ألا يكسر إعادة الجدولة، فالمتصل يغلّفه
 *   بـ runCatching (انظر SchedulingEngine.rescheduleAll).
 */
object MissedAlarmCatchUp {
    /** نافذة اللحاق: منبه فات قبل أكثر من 12 ساعة خبر قديم لا يُزعج به المؤذن. */
    const val CATCH_UP_WINDOW_MILLIS = 12L * 60L * 60L * 1000L
    const val MISSED_NOTIFICATION_ID = 900002

    /** المنبهات الفائتة ضمن النافذة: لم ترن بعد ووقت تشغيلها في الماضي القريب. مرتبة زمنياً. */
    fun findMissed(
        alarms: List<ScheduledAlarm>,
        nowMillis: Long,
        windowMillis: Long = CATCH_UP_WINDOW_MILLIS,
    ): List<ScheduledAlarm> = alarms
        .filter { !it.fired && it.triggerAtMillis < nowMillis && it.triggerAtMillis >= nowMillis - windowMillis }
        .sortedBy { it.triggerAtMillis }

    /**
     * يعلّم المنبهات الفائتة كمطلقة وينشر إشعاراً بها. يعيد عدد المنبهات
     * الفائتة التي أُبلغ عنها (0 إن لم يكن هناك فائت أو لا جدول معتمَد).
     */
    suspend fun notifyMissed(
        context: Context,
        repository: AdhanRepository,
        settings: SettingsRepository,
        nowMillis: Long,
    ): Int {
        val schedule = repository.getLatestApprovedSchedule() ?: return 0
        val missed = findMissed(repository.getPendingAlarms(schedule.id), nowMillis)
        if (missed.isEmpty()) return 0
        missed.forEach { repository.setAlarmFired(it.id, true) }
        val offsetMinutes = settings.reminderOffsetMinutes.first()
        postMissedNotification(context, missed, offsetMinutes)
        return missed.size
    }

    private fun postMissedNotification(context: Context, missed: List<ScheduledAlarm>, offsetMinutes: Int) {
        NotificationChannels.ensureMissed(context)
        val show = PendingIntent.getActivity(
            context,
            MISSED_NOTIFICATION_ID,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, NotificationChannels.MISSED_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(show)
            .setAutoCancel(true)
        if (missed.size == 1) {
            val alarm = missed.first()
            builder.setContentTitle("فاتك تذكير صلاة ${AlarmReceiver.prayerName(alarm.prayerKey.name)}")
                .setContentText("كان الأذان ${adhanTimeOf(alarm, offsetMinutes)} يوم ${alarm.gregorianDate}")
        } else {
            builder.setContentTitle("فاتتك ${missed.size} تنبيهات صلاة")
                .setContentText("افتح التطبيق لمراجعة المنبهات القادمة")
                .setStyle(
                    NotificationCompat.InboxStyle().apply {
                        missed.forEach { alarm ->
                            addLine("${AlarmReceiver.prayerName(alarm.prayerKey.name)} — الأذان ${adhanTimeOf(alarm, offsetMinutes)} · ${alarm.gregorianDate}")
                        }
                        setSummaryText("افتح التطبيق لمراجعة المنبهات القادمة")
                    },
                )
        }
        context.getSystemService(android.app.NotificationManager::class.java)
            .notify(MISSED_NOTIFICATION_ID, builder.build())
    }

    /** وقت الأذان = وقت المنبه + إزاحة التذكير (كما تحسبها الرئيسية). */
    private fun adhanTimeOf(alarm: ScheduledAlarm, offsetMinutes: Int): String =
        Instant.ofEpochMilli(alarm.triggerAtMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
            .plusMinutes(offsetMinutes.toLong())
            .format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
}
