package com.adhanreminder.app.domain

import com.adhanreminder.app.data.local.AlarmLogEntry
import com.adhanreminder.app.data.local.AlarmOutcome

/**
 * «سجلّ المنبهات» (البند 73): منطق خالص بلا أندرويد — يحوّل الفشل الصامت
 * إلى معلومة. كل منبه يرنّ (أو يفوت) يُسجَّل في جدول `alarm_log`، وتقرأ
 * شاشة «فحص الجهاز» السجل من هناك.
 *
 * - الاحتفاظ 30 يوماً فقط: سجلّ تشخيص، لا أرشيف — يُحذف الأقدم عند كل
 *   تسجيل جديد (انظر `AdhanRepository.logAlarmOutcome`).
 * - لافتة «فاتك»: أي منبه فات خلال آخر 24 ساعة يظهر في أعلى شاشة الفحص.
 */
object AlarmLog {
    /** مدة الاحتفاظ بالسجل: 30 يوماً. */
    const val RETENTION_MILLIS = 30L * 24L * 60L * 60L * 1000L

    /** نافذة لافتة «فاتك» في شاشة الفحص: آخر 24 ساعة. */
    const val MISSED_BANNER_WINDOW_MILLIS = 24L * 60L * 60L * 1000L

    /** كم سطراً يُعرض من السجل في شاشة الفحص. */
    const val MAX_SHOWN_ENTRIES = 10

    /** نص الحالة كما يراه المؤذن في سطر السجل. */
    fun outcomeLabelAr(outcome: AlarmOutcome): String = when (outcome) {
        AlarmOutcome.FIRED -> "رنّ"
        AlarmOutcome.MISSED -> "فاتك"
        AlarmOutcome.NOTIFICATION_BLOCKED -> "رنّ بلا إشعار"
    }

    /**
     * هل هذا السطر رنين اختبار؟ يُميَّز بمعرّف طلبه وحده
     * (`AlarmReceiver.TEST_NOTIFICATION_ID`) — لا حقل «اختبار» في الجدول،
     * فالتمييز بالمعرّف هو الوسم. يمرّره المتصل (شاشة الفحص) ليُعرض
     * السطر «اختبار المنبه» بدل اسم صلاة (القيمة المخزَّنة `FAJR`
     * للاختبار لا تُعرض أبداً).
     */
    fun isTestEntry(entry: AlarmLogEntry, testRequestCode: Int): Boolean =
        entry.requestCode == testRequestCode

    /**
     * أحدث منبه فات ضمن النافذة (لافتة «فاتك»): منبه مسجَّل «فاتك» ووقت
     * تشغيله في الماضي القريب. null إن لم يكن هناك فائت حديث.
     */
    fun latestMissed(
        entries: List<AlarmLogEntry>,
        nowMillis: Long,
        windowMillis: Long = MISSED_BANNER_WINDOW_MILLIS,
    ): AlarmLogEntry? = entries
        .filter { it.outcome == AlarmOutcome.MISSED && it.triggerAtMillis in (nowMillis - windowMillis)..nowMillis }
        .maxByOrNull { it.triggerAtMillis }

    /** حدّ الحذف: كل ما هو أقدم من هذا يُحذف عند التسجيل الجديد. */
    fun pruneCutoff(nowMillis: Long): Long = nowMillis - RETENTION_MILLIS
}
