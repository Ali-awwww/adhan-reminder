package com.adhanreminder.app.domain

/**
 * حكم شاشة «فحص الجهاز» (البند 72): حكم واحد في الأعلى — «كل شيء يعمل»
 * أو «يوجد مشكلة» — محسوب من الفحوصات نفسها التي تعرضها الشاشة.
 *
 * يُحسب من الفحوصات الخمسة القابلة للكشف فقط. صفّان لا يدخلان في الحكم
 * عمداً:
 * - «عدم الإزعاج»: خيار يفعّله المستخدم قصداً (ليلاً مثلاً)، وأثره على
 *   الرنين غير مثبَت حتى يُبنى البند 68 (تجاوز DND) — فهو صف تشخيصي فقط.
 * - التشغيل التلقائي: لا يستطيع النظام كشفه أصلاً (انظر البند 64)، فلا
 *   يجوز أن يقلب الحكم إلى «يوجد مشكلة» دائماً.
 */
object DeviceHealthVerdict {
    enum class Verdict { ALL_OK, HAS_PROBLEM }

    fun resolve(
        notificationsOk: Boolean,
        exactAlarmsOk: Boolean,
        ringChannelOk: Boolean,
        batteryOk: Boolean,
        fullScreenOk: Boolean,
    ): Verdict =
        if (notificationsOk && exactAlarmsOk && ringChannelOk && batteryOk && fullScreenOk) {
            Verdict.ALL_OK
        } else {
            Verdict.HAS_PROBLEM
        }
}
