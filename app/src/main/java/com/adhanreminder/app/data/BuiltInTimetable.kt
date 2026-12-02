package com.adhanreminder.app.data

import android.content.Context
import com.adhanreminder.app.data.local.MonthSchedule
import com.adhanreminder.app.data.local.PrayerDay
import com.adhanreminder.app.data.local.ScheduleStatus
import com.adhanreminder.app.scheduling.SchedulingEngine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

data class BuiltInDay(
    val gregorianDate: String,
    val hijriDay: Int,
    val fajr: String,
    val sunrise: String,
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String,
)

/**
 * جدول السفيرة لشهر رجب 1448 هـ — مواقيت منطقة السفيرة وما حولها
 * (30 يوماً من 2026-12-10 إلى 2027-01-08، بصيغة 24 ساعة).
 * الشروق محفوظ للعرض المرجعي فقط ولا يُجدول له منبه.
 *
 * مصدر الأوقات — بصراحة: لم يُعثَر على جدول وزارة الأوقاف الرسمي لشهر رجب
 * منشوراً على الإنترنت (لا موقع الوزارة ولا أي جهة رسمية تنشره)، فحُسبت هذه
 * الأوقات فلكياً بطريقة رابطة العالم الإسلامي (الفجر 18°، العشاء 17°، العصر
 * شافعي) لإحداثيات السفيرة/أبو جرين (36.05N, 37.45E) بتوقيت Asia/Damascus
 * (UTC+3 بلا توقيت صيفي)، وهي الطريقة الأقرب لاتفاقية سوريا الرسمية.
 *
 * التحقق (2026-12-02): طُبّقت الطريقة نفسها على أيام جدول الوزارة المدمج
 * السابق (جمادى الآخرة 1448) فطابقته بفارق أقصاه دقيقة واحدة على الأيام
 * التسعة المتداخلة (1–9 كانون الأول)، وطابقت جدول حلب المنشور بطريقة رابطة
 * العالم الإسلامي (praywhen.com) بفارق أقصاه دقيقتان — وهو فرق خط الطول بين
 * حلب والسفيرة مع التقريب. عند وصول الجدول المطبوع الرسمي، يصوّره المؤذن
 * فيحلّ محل هذا الجدول المحسوب (تذكير إعادة التصوير يذكّره بذلك).
 */
object BuiltInTimetable {
    const val LABEL = "جدول السفيرة — رجب 1448 (محسوب فلكياً)"

    /** اسم الشهر الهجري وسنته في الجدول المدمج الحالي — تُحدَّث مع الجدول ومع [LABEL]. */
    const val MONTH_NAME = "رجب"
    const val HIJRI_YEAR = 1448

    /** بادئة كل تسميات الجداول المدمجة (رسمية كانت أو محسوبة). */
    const val BUILT_IN_LABEL_PREFIX = "جدول السفيرة — "

    private val seedMutex = Mutex()

    val days: List<BuiltInDay> = listOf(
        BuiltInDay("2026-12-10", 1, "06:00", "07:32", "12:24", "14:59", "17:18", "18:44"),
        BuiltInDay("2026-12-11", 2, "06:01", "07:32", "12:25", "14:59", "17:18", "18:44"),
        BuiltInDay("2026-12-12", 3, "06:01", "07:33", "12:25", "14:59", "17:18", "18:44"),
        BuiltInDay("2026-12-13", 4, "06:02", "07:34", "12:26", "15:00", "17:19", "18:44"),
        BuiltInDay("2026-12-14", 5, "06:03", "07:35", "12:26", "15:00", "17:19", "18:45"),
        BuiltInDay("2026-12-15", 6, "06:03", "07:35", "12:27", "15:00", "17:19", "18:45"),
        BuiltInDay("2026-12-16", 7, "06:04", "07:36", "12:27", "15:01", "17:19", "18:45"),
        BuiltInDay("2026-12-17", 8, "06:04", "07:36", "12:28", "15:01", "17:20", "18:46"),
        BuiltInDay("2026-12-18", 9, "06:05", "07:37", "12:28", "15:01", "17:20", "18:46"),
        BuiltInDay("2026-12-19", 10, "06:05", "07:38", "12:28", "15:02", "17:20", "18:46"),
        BuiltInDay("2026-12-20", 11, "06:06", "07:38", "12:29", "15:02", "17:21", "18:47"),
        BuiltInDay("2026-12-21", 12, "06:06", "07:39", "12:29", "15:02", "17:21", "18:47"),
        BuiltInDay("2026-12-22", 13, "06:07", "07:39", "12:30", "15:03", "17:22", "18:48"),
        BuiltInDay("2026-12-23", 14, "06:07", "07:40", "12:30", "15:03", "17:22", "18:48"),
        BuiltInDay("2026-12-24", 15, "06:08", "07:40", "12:31", "15:04", "17:23", "18:49"),
        BuiltInDay("2026-12-25", 16, "06:08", "07:40", "12:31", "15:04", "17:23", "18:49"),
        BuiltInDay("2026-12-26", 17, "06:09", "07:41", "12:32", "15:05", "17:24", "18:50"),
        BuiltInDay("2026-12-27", 18, "06:09", "07:41", "12:32", "15:06", "17:24", "18:50"),
        BuiltInDay("2026-12-28", 19, "06:09", "07:41", "12:33", "15:06", "17:25", "18:51"),
        BuiltInDay("2026-12-29", 20, "06:10", "07:42", "12:33", "15:07", "17:26", "18:52"),
        BuiltInDay("2026-12-30", 21, "06:10", "07:42", "12:34", "15:07", "17:26", "18:52"),
        BuiltInDay("2026-12-31", 22, "06:10", "07:42", "12:34", "15:08", "17:27", "18:53"),
        BuiltInDay("2027-01-01", 23, "06:10", "07:42", "12:34", "15:09", "17:28", "18:53"),
        BuiltInDay("2027-01-02", 24, "06:11", "07:42", "12:35", "15:09", "17:28", "18:54"),
        BuiltInDay("2027-01-03", 25, "06:11", "07:43", "12:35", "15:10", "17:29", "18:55"),
        BuiltInDay("2027-01-04", 26, "06:11", "07:43", "12:36", "15:11", "17:30", "18:56"),
        BuiltInDay("2027-01-05", 27, "06:11", "07:43", "12:36", "15:12", "17:31", "18:56"),
        BuiltInDay("2027-01-06", 28, "06:11", "07:43", "12:37", "15:12", "17:32", "18:57"),
        BuiltInDay("2027-01-07", 29, "06:11", "07:43", "12:37", "15:13", "17:32", "18:58"),
        BuiltInDay("2027-01-08", 30, "06:11", "07:43", "12:37", "15:14", "17:33", "18:59"),
    )

    private val sunriseByDate: Map<String, String> by lazy {
        days.associate { it.gregorianDate to it.sunrise }
    }

    fun sunriseForDate(gregorianDate: String): String? = sunriseByDate[gregorianDate]

    fun toPrayerDays(scheduleId: Long): List<PrayerDay> = days.map { day ->
        PrayerDay(
            scheduleId = scheduleId,
            gregorianDate = day.gregorianDate,
            hijriDay = day.hijriDay,
            fajr = day.fajr,
            dhuhr = day.dhuhr,
            asr = day.asr,
            maghrib = day.maghrib,
            isha = day.isha,
            reviewFlagsJson = "[]",
        )
    }

    suspend fun seedIfEmpty(repository: AdhanRepository): Boolean = seedMutex.withLock {
        if (repository.getScheduleCount() > 0) return@withLock false
        val scheduleId = repository.insertSchedule(
            MonthSchedule(
                hijriMonthLabel = LABEL,
                createdAtMillis = System.currentTimeMillis(),
                status = ScheduleStatus.APPROVED,
            ),
        )
        repository.insertPrayerDays(toPrayerDays(scheduleId))
        true
    }

    /**
     * يستبدل جدولاً مدمجاً منتهياً بالجدول المدمج الحالي عند التثبيتات القائمة.
     * `seedIfEmpty` يعمل فقط على قاعدة بيانات فارغة، فبدون هذه الدالة يبقى هاتف
     * المؤذن على جدول الشهر الماضي بعد التحديث وتصمت منبهاته عند انتهائه —
     * ولا يصل الجدول الجديد إلا إن ضغط «استعادة الجدول المدمج» بنفسه.
     *
     * ضوابط السلامة (يجب أن تتحقق كلها):
     * - تسمية آخر جدول معتمَد تبدأ بـ [BUILT_IN_LABEL_PREFIX] (الجدول المصوَّر
     *   لا يحمل هذه البادئة أبداً، فلا يُستبدل جدول صوّره المؤذن بنفسه)؛
     * - ليست هي التسمية الحالية ([LABEL])؛
     * - آخر يوم فيها في الماضي؛
     * - الجدول المدمج الحالي ما زال فيه أيام قادمة (لا نستبدل تغطية بجدول
     *   منتهٍ هو الآخر — تلك حالة البديل المحسوب في SchedulingEngine).
     */
    suspend fun seedIfExpired(
        context: Context,
        repository: AdhanRepository,
        settings: SettingsRepository,
    ): Int = seedMutex.withLock {
        val approved = repository.getLatestApprovedSchedule() ?: return@withLock 0
        if (!approved.hijriMonthLabel.startsWith(BUILT_IN_LABEL_PREFIX)) return@withLock 0
        if (approved.hijriMonthLabel == LABEL) return@withLock 0
        val today = LocalDate.now()
        val last = repository.getPrayerDays(approved.id)
            .mapNotNull { runCatching { LocalDate.parse(it.gregorianDate) }.getOrNull() }
            .maxOrNull() ?: return@withLock 0
        if (!last.isBefore(today)) return@withLock 0
        val builtInHasFuture = days.any { day ->
            runCatching { LocalDate.parse(day.gregorianDate) }.getOrNull()
                ?.let { !it.isBefore(today) } == true
        }
        if (!builtInHasFuture) return@withLock 0
        restoreLocked(context, repository, settings)
    }

    suspend fun restoreAsApproved(
        context: Context,
        repository: AdhanRepository,
        settings: SettingsRepository,
    ): Int = seedMutex.withLock {
        restoreLocked(context, repository, settings)
    }

    private suspend fun restoreLocked(
        context: Context,
        repository: AdhanRepository,
        settings: SettingsRepository,
    ): Int {
        val scheduleId = repository.insertSchedule(
            MonthSchedule(
                hijriMonthLabel = LABEL,
                createdAtMillis = System.currentTimeMillis(),
                status = ScheduleStatus.DRAFT,
            ),
        )
        repository.insertPrayerDays(toPrayerDays(scheduleId))
        return SchedulingEngine(context, repository, settings).approveSchedule(scheduleId)
    }
}
