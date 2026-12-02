package com.adhanreminder.app.domain

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * حساب مواقيت الصلاة فلكياً بطريقة رابطة العالم الإسلامي (MWL) — وهي الطريقة
 * الأقرب لاتفاقية سوريا الرسمية — لمنطقة السفيرة/أبو جرين.
 *
 * يُستخدم فقط كشبكة أمان أخيرة: عندما ينتهي الجدول المعتمَد كاملاً ولا تبقى
 * أي صلاة قادمة، يولّد [SchedulingEngine] أياماً محسوبة بهذه الطريقة بدل أن
 * تصمت المنبهات. الأوقات المولّدة موسومة بوضوح بأنها محسوبة (انظر
 * [FALLBACK_LABEL])، وتذكير إعادة التصوير يستمر في طلب تصوير الجدول المطبوع
 * الرسمي ليحلّ محلها.
 *
 * التحقق (2026-12-02): طُبّقت هذه الخوارزمية نفسها (نُسخة Python مرجعية) على
 * أيام جدول وزارة الأوقاف المدمج السابق فطابقته بفارق أقصاه دقيقتان، وطابقت
 * جدول حلب المنشور بطريقة رابطة العالم الإسلامي بفارق أقصاه دقيقتان أيضاً
 * (فرق خط الطول بين حلب والسفيرة مع التقريب). انظر
 * `mwl_calc_reference.py` المرفق مع هذا الإصدار.
 */
object PrayerTimesCalculator {

    /** إحداثيات السفيرة/أبو جرين التقريبية. */
    const val DEFAULT_LATITUDE = 36.05
    const val DEFAULT_LONGITUDE = 37.45

    /** توقيت سوريا Asia/Damascus — UTC+3 طوال السنة (لا توقيت صيفي منذ 2022). */
    const val TIMEZONE_HOURS = 3.0

    /** تسمية جدول التغطية المحسوبة كما تظهر للمؤذن في الرئيسية. */
    const val FALLBACK_LABEL = "جدول السفيرة — محسوب فلكياً (احتياطي)"

    /** عدد أيام التغطية المحسوبة التي تُولَّد دفعة واحدة عند انتهاء الجدول. */
    const val FALLBACK_DAYS = 30

    private const val FAJR_ANGLE_DEGREES = 18.0
    private const val ISHA_ANGLE_DEGREES = 17.0
    private const val SUNRISE_SUNSET_ANGLE_DEGREES = -0.833
    private const val ASR_SHADOW_FACTOR = 1.0 // شافعي

    data class CalculatedDay(
        val gregorianDate: String,
        val fajr: String,
        val sunrise: String,
        val dhuhr: String,
        val asr: String,
        val maghrib: String,
        val isha: String,
    )

    /**
     * يولّد [count] يوماً محسوبة تبدأ من [startDate] (ضمناً). يُعيد قائمة فارغة
     * إن كان [count] غير موجب. لا يعرف اليوم الهجري — يُحفظ null عند التخزين.
     */
    fun calculateDays(
        startDate: LocalDate,
        count: Int,
        latitude: Double = DEFAULT_LATITUDE,
        longitude: Double = DEFAULT_LONGITUDE,
    ): List<CalculatedDay> {
        if (count <= 0) return emptyList()
        return (0 until count).map { offset ->
            val date = startDate.plusDays(offset.toLong())
            val times = prayerTimes(date, latitude, longitude)
            CalculatedDay(
                gregorianDate = date.toString(),
                fajr = formatTime(times.fajrHours),
                sunrise = formatTime(times.sunriseHours),
                dhuhr = formatTime(times.dhuhrHours),
                asr = formatTime(times.asrHours),
                maghrib = formatTime(times.maghribHours),
                isha = formatTime(times.ishaHours),
            )
        }
    }

    private data class RawTimes(
        val fajrHours: Double,
        val sunriseHours: Double,
        val dhuhrHours: Double,
        val asrHours: Double,
        val maghribHours: Double,
        val ishaHours: Double,
    )

    private fun prayerTimes(date: LocalDate, latitude: Double, longitude: Double): RawTimes {
        val (declination, equationOfTime) = sunPosition(julianDay(date))
        // الظهر = عبور الشمس (منتصف النهار الشمسي) بالتوقيت المحلي.
        val noon = 12.0 + TIMEZONE_HOURS - longitude / 15.0 - equationOfTime
        val sunHourAngle = hourAngle(latitude, declination, SUNRISE_SUNSET_ANGLE_DEGREES)
        return RawTimes(
            fajrHours = noon - hourAngle(latitude, declination, -FAJR_ANGLE_DEGREES),
            sunriseHours = noon - sunHourAngle,
            dhuhrHours = noon,
            asrHours = noon + hourAngle(latitude, declination, asrAngle(latitude, declination)),
            maghribHours = noon + sunHourAngle,
            ishaHours = noon + hourAngle(latitude, declination, -ISHA_ANGLE_DEGREES),
        )
    }

    /** اليوم اليولياني (خوارزمية PrayTimes القياسية). */
    private fun julianDay(date: LocalDate): Double {
        var year = date.year
        var month = date.monthValue
        if (month <= 2) {
            year -= 1
            month += 12
        }
        val a = floor(year / 100.0)
        val b = 2.0 - a + floor(a / 4.0)
        return floor(365.25 * (year + 4716)) + floor(30.6001 * (month + 1)) + date.dayOfMonth + b - 1524.5
    }

    /** يعيد (الميل الشمسي بالدرجات، معادلة الزمن بالساعات). */
    private fun sunPosition(julianDay: Double): Pair<Double, Double> {
        val d = julianDay - 2451545.0
        val meanAnomaly = Math.toRadians(fixAngle(357.529 + 0.98560028 * d))
        val meanLongitude = fixAngle(280.459 + 0.98564736 * d)
        val eclipticLongitude = Math.toRadians(
            fixAngle(meanLongitude + 1.915 * sin(meanAnomaly) + 0.020 * sin(2.0 * meanAnomaly)),
        )
        val obliquity = Math.toRadians(23.439 - 0.00000036 * d)
        val declination = Math.toDegrees(asin(sin(obliquity) * sin(eclipticLongitude)))
        val rightAscension = atan2(cos(obliquity) * sin(eclipticLongitude), cos(eclipticLongitude))
        var equationOfTime = meanLongitude / 15.0 - Math.toDegrees(rightAscension) / 15.0
        equationOfTime = fixHour(equationOfTime + 12.0) - 12.0
        return declination to equationOfTime
    }

    /** زاوية الساعة (بالساعات) لزاوية شمسية معطاة تحت الأفق. */
    private fun hourAngle(latitude: Double, declination: Double, angleDegrees: Double): Double {
        val latitudeRad = Math.toRadians(latitude)
        val declinationRad = Math.toRadians(declination)
        val angleRad = Math.toRadians(angleDegrees)
        val cosHourAngle = (sin(angleRad) - sin(latitudeRad) * sin(declinationRad)) /
            (cos(latitudeRad) * cos(declinationRad))
        return Math.toDegrees(acos(cosHourAngle.coerceIn(-1.0, 1.0))) / 15.0
    }

    /** زاوية الشمس عند العصر (معامل الظل الشافعي 1). */
    private fun asrAngle(latitude: Double, declination: Double): Double {
        val term = ASR_SHADOW_FACTOR + tan(Math.toRadians(abs(latitude - declination)))
        return Math.toDegrees(atan(1.0 / term))
    }

    /** تقريب لأقرب دقيقة (نصف دقيقة وما فوق تُرفع)، بصيغة HH:mm. */
    private fun formatTime(hours: Double): String {
        val totalMinutes = floor(hours * 60.0 + 0.5).toInt()
        return "%02d:%02d".format(totalMinutes / 60, totalMinutes % 60)
    }

    private fun fixAngle(angle: Double): Double = ((angle % 360.0) + 360.0) % 360.0

    private fun fixHour(hour: Double): Double = ((hour % 24.0) + 24.0) % 24.0
}
