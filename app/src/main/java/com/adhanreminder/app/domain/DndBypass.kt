package com.adhanreminder.app.domain

/**
 * منطق «تجاوز عدم الإزعاج» الخالص (البند 68) — بلا أندرويد، قابل
 * للاختبار. يقرر صف DND في شاشة الفحص ما يعرضه وما يفعله زرّه، من ثلاث
 * حقائق يقرأها النظام: هل DND مفعّل؟ هل إذن السياسة ممنوح؟ وهل قناة
 * الرنين الحالية تتجاوز DND (null: لم تُنشأ بعد)؟
 *
 * لا يدخل هذا الحكم في `DeviceHealthVerdict` عمداً: DND خيار يفعّله
 * المستخدم قصداً (ليلاً مثلاً)، فالصف تشخيصي وقابل للإجراء، لا جزءاً
 * من حكم «كل شيء يعمل / يوجد مشكلة».
 *
 * حدود صادقة (من توثيق Android): `setBypassDnd(true)` + المنح يغطيان
 * وضع «الأولوية فقط»؛ و`CATEGORY_ALARM` + صوت `USAGE_ALARM` يغطيان
 * «الصامت» ووضع «المنبهات فقط» حتى بلا منح. «الصمت الكامل» لا يخترقه
 * شيء من مسار الإشعارات — لا يُدَّعى أبداً.
 */
object DndBypass {
    enum class State {
        /** DND متوقف — لا شيء يُفعل. */
        NOT_NEEDED,
        /** القناة تتجاوز DND فعلاً. */
        BYPASS_ACTIVE,
        /** DND مفعّل والقناة لا تتجاوزه ولا إذن سياسة — يُمنح الإذن أولاً. */
        NEEDS_PERMISSION,
        /** DND مفعّل والقناة لا تتجاوزه لكن الإذن ممنوح — تُنشأ قناة جديدة تتجاوزه. */
        NEEDS_RECREATION,
    }

    fun resolve(
        dndOn: Boolean,
        policyAccessGranted: Boolean,
        ringChannelBypassesDnd: Boolean?,
    ): State = when {
        !dndOn -> State.NOT_NEEDED
        ringChannelBypassesDnd == true -> State.BYPASS_ACTIVE
        policyAccessGranted -> State.NEEDS_RECREATION
        else -> State.NEEDS_PERMISSION
    }

    /**
     * هل تحتاج قناة الرنين إلى استبدال بمعرّف جديد يتجاوز DND؟
     * نعم فقط حين يكون الإذن ممنوحاً والقناة الحالية لا تتجاوز (أو لم
     * تُنشأ بعد). بلا إذن لا يُنشأ شيء — `setBypassDnd(true)` بلا منح
     * يتجاهله النظام بصمت.
     */
    fun needsChannelRecreation(
        policyAccessGranted: Boolean,
        ringChannelBypassesDnd: Boolean?,
    ): Boolean = policyAccessGranted && ringChannelBypassesDnd != true
}
