package com.adhanreminder.app.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

object TimetableValidator {
    const val MAX_DAY_TO_DAY_CHANGE_MINUTES = 5

    /** حقول الصلوات الخمس — الوحيدة التي لها خلية قابلة للتعديل في شاشة المراجعة. */
    val PRAYER_FIELDS = setOf("fajr", "dhuhr", "asr", "maghrib", "isha")
    val ADVISORY_FIELDS = setOf("month", "date")

    /**
     * قائمة الحقول المعروفة لملاحظات المراجعة — أي حقل خارجها (مثلاً ما قد
     * يبتدعه النموذج: "sunrise" أو "note" أو حقل فارغ) لا يمنع الاعتماد أبداً:
     * لا إلزامي ولا إرشادي، ويُعرض كملاحظة إرشادية فقط. بدون هذه القائمة كان
     * أي حقل مجهول إلزامياً ضمناً (`field !in ADVISORY_FIELDS`) فيحجب زر
     * «اعتماد وجدولة الشهر» إلى الأبد دون خلية يمكن تعديلها لإزالته.
     */
    val KNOWN_FLAG_FIELDS = PRAYER_FIELDS + "day" + ADVISORY_FIELDS

    fun isKnownFlag(flag: ReviewFlag): Boolean = flag.field in KNOWN_FLAG_FIELDS

    fun isAdvisoryFlag(flag: ReviewFlag): Boolean = flag.field in ADVISORY_FIELDS

    fun isMandatoryFlag(flag: ReviewFlag): Boolean =
        flag.field in PRAYER_FIELDS || flag.field == "day"

    /**
     * نص علم الفجر/الشروق — الصيغة الوحيدة التي يُكتب بها هذا العلم
     * (انظر `validateFajrSunrise`)، وفيها وقت الشروق نفسه. شاشة المراجعة
     * تستخرج الشروق من النص لإعادة الفحص عند تعديل خلية الفجر (متابعة د)،
     * لأن الشروق لا يُخزَّن في `PrayerDay` أبداً (تحقق فقط).
     */
    fun fajrSunriseFlagReason(fajr: String?, sunrise: String): String =
        "وقت الفجر ($fajr) ليس قبل الشروق ($sunrise) — راجع أعمدة الجدول"

    /** يستخرج وقت الشروق (HH:MM) من نص علم الفجر/الشروق، أو null إن لم يكن فيه. */
    fun extractSunriseFromFajrFlagReason(reason: String): String? =
        Regex("""الشروق \((\d{1,2}:\d{2})\)""").find(reason)?.groupValues?.getOrNull(1)

    /**
     * إعادة فحص علم الفجر/الشروق عند تعديل خلية الفجر (متابعة د).
     *
     * المشكلة: التعديل كان يمسح كل أعلام الحقل المعدَّل دون إعادة فحص،
     * فإعادة إدخال نفس وقت الفجر الخاطئ كانت تمسح العلم الإلزامي.
     * الحل: الشروق محفوظ في نص العلم نفسه، فيُعاد الفحص عليه:
     * - الفجر الجديد قبل الشروق → null (يُمسح العلم — التصحيح صحيح).
     * - ما زال مساوياً للشروق أو بعده → العلم نفسه بنص محدَّث بالوقت
     *   الجديد (يبقى إلزامياً — لا يُمسح بإعادة إدخال الخطأ).
     * - لا علم شروق أصلاً (علم فجر آخر، أو نص بلا شروق) → null.
     */
    fun fajrSunriseFlagAfterEdit(flags: List<ReviewFlag>, newFajr: String): ReviewFlag? {
        val flag = flags.firstOrNull { it.field == "fajr" } ?: return null
        val sunrise = extractSunriseFromFajrFlagReason(flag.reason) ?: return null
        if (isFajrBeforeSunrise(newFajr, sunrise)) return null
        return flag.copy(reason = fajrSunriseFlagReason(newFajr, sunrise))
    }

    /**
     * الفجر قبل الشروق؟ true أيضاً عند غياب إحدى القيمتين أو تعذّر قراءتها —
     * لا يمكن إثبات الخطأ بلا بيانات، فلا يُعلَّم اليوم. false فقط عندما تُقرأ
     * القيمتان معاً والفجر مساوٍ للشروق أو بعده (خلط أعمدة محتمل).
     */
    fun isFajrBeforeSunrise(fajr: String?, sunrise: String?): Boolean {
        if (fajr == null || sunrise == null) return true
        val fajrMinutes = runCatching { fajr.toMinutes() }.getOrNull() ?: return true
        val sunriseMinutes = runCatching { sunrise.toMinutes() }.getOrNull() ?: return true
        return fajrMinutes < sunriseMinutes
    }

    fun hasValidPrayerOrder(times: PrayerTimes24): Boolean {
        val values = listOf(times.fajr, times.dhuhr, times.asr, times.maghrib, times.isha)
        if (values.any { it.isNullOrBlank() }) return true
        val minutes = values.mapNotNull { runCatching { it!!.toMinutes() }.getOrNull() }
        if (minutes.size != 5) return false
        return !minutes.zipWithNext().any { it.first >= it.second }
    }

    fun validate(parsed: ParsedTimetable): ValidatedTimetable {
        val modelFlags = parsed.flags
        val days = parsed.days.map { raw ->
            val date = runCatching { LocalDate.parse(raw.gregorianDate) }.getOrNull()
            val flags = modelFlags.filter { it.gregorianDate == raw.gregorianDate }.toMutableList()
            val times = PrayerTimes24(
                parseCell(raw.gregorianDate, "fajr", raw.fajr, flags),
                parseCell(raw.gregorianDate, "dhuhr", raw.dhuhr, flags),
                parseCell(raw.gregorianDate, "asr", raw.asr, flags),
                parseCell(raw.gregorianDate, "maghrib", raw.maghrib, flags),
                parseCell(raw.gregorianDate, "isha", raw.isha, flags),
            )
            validateOrder(raw.gregorianDate, times, flags)
            validateFajrSunrise(raw.gregorianDate, times.fajr, raw.sunrise, flags)
            ValidatedDay(date, raw.gregorianDate, raw.hijriDay, times, flags.distinct().toMutableList())
        }
        if (days.size !in 28..31) {
            days.forEach { it.flags.add(ReviewFlag(it.gregorianDate, "month", "عدد أيام الجدول (${days.size}) خارج نطاق الشهر الكامل (28–31)")) }
        }
        days.zipWithNext().forEach { (previous, current) ->
            val datesAreConsecutive = previous.date != null && current.date != null && ChronoUnit.DAYS.between(previous.date, current.date) == 1L
            if (!datesAreConsecutive) {
                current.flags.add(ReviewFlag(current.gregorianDate, "date", "تواريخ الأيام ليست متتالية"))
            }
            compareDay(previous, current)
        }
        val flagged = days.sumOf { it.flags.size }
        return ValidatedTimetable(days, ValidationSummary(days.size, flagged, flagged == 0), parsed.fajrNoteMinutes)
    }

    private fun parseCell(date: String, field: String, value: RawTime, flags: MutableList<ReviewFlag>): String? {
        val result = ExtractionParser.parseTime(value.time, value.period)
        if (result.isFailure) {
            flags.add(ReviewFlag(date, field, if (value.time == null) "الخانة فارغة" else "تعذّر قراءة الوقت"))
            return null
        }
        val parsed = result.getOrNull()
        if (parsed == null) flags.add(ReviewFlag(date, field, "الخانة فارغة"))
        return parsed
    }

    private fun validateOrder(date: String, times: PrayerTimes24, flags: MutableList<ReviewFlag>) {
        val values = listOf(times.fajr, times.dhuhr, times.asr, times.maghrib, times.isha)
        if (values.any { it == null }) return
        if (!hasValidPrayerOrder(times)) {
            flags.add(ReviewFlag(date, "day", "ترتيب أوقات الصلاة داخل اليوم غير منطقي"))
        }
    }

    /**
     * الفجر قبل الشروق — أرخص كاشف لخلط الأعمدة. الشروق اختياري: إن لم
     * يُستخرج (أو تعذّرت قراءته) يُتخطى الفحص بصمت. العلم إلزامي على حقل
     * "fajr" حتى يمكن إزالته بتعديل خلية الفجر في شاشة المراجعة.
     */
    private fun validateFajrSunrise(date: String, fajr: String?, sunrise: RawTime, flags: MutableList<ReviewFlag>) {
        val sunriseParsed = ExtractionParser.parseTime(sunrise.time, sunrise.period).getOrNull() ?: return
        if (!isFajrBeforeSunrise(fajr, sunriseParsed)) {
            flags.add(ReviewFlag(date, "fajr", fajrSunriseFlagReason(fajr, sunriseParsed)))
        }
    }

    private fun compareDay(previous: ValidatedDay, current: ValidatedDay) {
        val pairs = listOf(
            "fajr" to (previous.times.fajr to current.times.fajr),
            "dhuhr" to (previous.times.dhuhr to current.times.dhuhr),
            "asr" to (previous.times.asr to current.times.asr),
            "maghrib" to (previous.times.maghrib to current.times.maghrib),
            "isha" to (previous.times.isha to current.times.isha),
        )
        pairs.forEach { (field, pair) ->
            if (pair.first != null && pair.second != null) {
                val difference = kotlin.math.abs(pair.first!!.toMinutes() - pair.second!!.toMinutes())
                if (difference > MAX_DAY_TO_DAY_CHANGE_MINUTES) {
                    current.flags.add(ReviewFlag(current.gregorianDate, field, "تغير الوقت عن اليوم السابق أكبر من 5 دقائق"))
                }
            }
        }
    }

    private fun String.toMinutes(): Int {
        val parts = split(":")
        return parts[0].toInt() * 60 + parts[1].toInt()
    }
}
