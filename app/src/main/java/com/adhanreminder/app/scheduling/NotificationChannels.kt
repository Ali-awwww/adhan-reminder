package com.adhanreminder.app.scheduling

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * قنوات الإشعارات.
 *
 * البند 68 — تجاوز «عدم الإزعاج» (DND):
 * - القناة تُنشأ مرة واحدة بإعداداتها؛ بعدها لا يمكن تغيير سلوكها
 *   (الاسم والوصف فقط). و`setBypassDnd(true)` لا أثر له أصلاً بدون إذن
 *   الوصول لسياسة الإشعارات (`isNotificationPolicyAccessGranted`) —
 *   القيمة حينها بيد النظام والمستخدم فقط.
 * - لذلك: المنح أولاً (إعلان `ACCESS_NOTIFICATION_POLICY` في الـ manifest
 *   + زر في صف DND بشاشة الفحص يفتح
 *   `Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`)، ثم تُنشأ
 *   قناة الرنين بـ `setBypassDnd(true)`.
 * - قناة موجودة لا تُمسّ هنا أبداً: حذف قناة وإعادة إنشائها بنفس
 *   المعرّف لا يغيّر شيئاً — النظام «يُلغي حذفها» بكل إعداداتها القديمة
 *   (Javadoc الرسمي لـ `deleteNotificationChannel`). الترقية إلى قناة
 *   تتجاوز DND تتم بمعرّف جديد فقط (رفع `ringChannelVersion` →
 *   `adhan_ring_v{N+1}`) وبفعل صريح من المستخدم في صف DND — لا استبدال
 *   تلقائي، فقد يكون المستخدم أطفأ التجاوز يدوياً لتلك القناة.
 * - الصدق في الادعاء: `CATEGORY_ALARM` + صوت `USAGE_ALARM` (الطبقة
 *   الأساسية، موجودة قبل هذا البند) يخترقان «الصامت» ووضع «المنبهات
 *   فقط»؛ و`setBypassDnd(true)` + المنح يضيف وضع «الأولوية فقط».
 *   «الصمت الكامل» لا يخترقه شيء من مسار الإشعارات أبداً — لا يُدَّعى.
 * - إثبات العمل على Infinix/XOS ينتظر هاتف علي (قد تختلف واجهات
 *   Transsion في DND عن AOSP) — لا يُدَّعى نجاح على الجهاز هنا.
 */
object NotificationChannels {
    const val RESCAN_ID = "rescan_reminder"
    const val UPDATE_ID = "app_updates"
    const val MISSED_ID = "missed_alarms"
    private const val RING_PREFIX = "adhan_ring_v"

    fun ensureMissed(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(MISSED_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(MISSED_ID, "تنبيهات فائتة", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "تنبيهات عن منبهات صلاة فاتت والهاتف مغلق"
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                },
            )
        }
    }

    /** هل يستطيع التطبيق عرض شاشة الرنين بملء الشاشة؟ قبل Android 14 لا يوجد هذا القيد. */
    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    }

    fun ensureRescan(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(RESCAN_ID) == null) {
            manager.createNotificationChannel(NotificationChannel(RESCAN_ID, "تذكير انتهاء الجدول", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    fun ensureUpdate(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(UPDATE_ID) == null) {
            manager.createNotificationChannel(NotificationChannel(UPDATE_ID, "تحديثات التطبيق", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "إشعارات إصدارات مذكّر الأذان الجديدة من GitHub"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            })
        }
    }

    /**
     * هل منح المستخدم إذن الوصول لسياسة الإشعارات (الشرط المسبق لتجاوز
     * DND)؟ المنح نفسه يتم في شاشة نظام
     * (`Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`)، لا بحوار
     * داخل التطبيق.
     */
    fun isPolicyAccessGranted(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    /**
     * هل قناة الرنين الحالية تتجاوز DND؟ null إن لم تُنشأ القناة بعد.
     * قراءة راجعة (`canBypassDnd`) — التحقق الوحيد الصادق بأن التجاوز
     * مفعّل فعلاً، لا أننا طلبناه فقط.
     */
    fun ringChannelBypassesDnd(context: Context, version: Int): Boolean? =
        context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel("$RING_PREFIX$version")?.canBypassDnd()

    fun ensureRing(context: Context, version: Int = 1, sound: Uri? = null, vibrate: Boolean = true, bypassDnd: Boolean = false): String {
        val manager = context.getSystemService(NotificationManager::class.java)
        val id = "$RING_PREFIX$version"
        if (manager.getNotificationChannel(id) == null) {
            val channel = NotificationChannel(id, "منبهات الأذان", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "تنبيهات الأذان"
                setSound(sound ?: Settings.System.DEFAULT_ALARM_ALERT_URI, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                enableVibration(vibrate)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                // يُؤخذ به عند الإنشاء فقط، وفقط إن كان إذن السياسة ممنوحاً؛
                // بدونه يتجاهل النظام القيمة بصمت. قناة موجودة لا تتغير
                // بهذا الاستدعاء — انظر `recreateRing`.
                setBypassDnd(bypassDnd)
            }
            manager.createNotificationChannel(channel)
        }
        return id
    }

    /**
     * ينشئ قناة رنين بمعرّف جديد (`version` جديد — يرفعه المتصل عبر
     * `SettingsRepository.bumpRingChannelVersion()`) ثم يحذف معرّفات
     * الرنين القديمة (تنظيف فقط). لا يحذف أبداً المعرّف الجديد نفسه
     * ويعيد إنشاءه — ذلك لا يغيّر إعداداته (يستعيد النظام القديمة).
     * تُستدعى فقط بفعل صريح من المستخدم (صف DND في شاشة الفحص)، لا
     * تلقائياً عند الرنين.
     */
    fun recreateRing(context: Context, version: Int, sound: Uri?, vibrate: Boolean, bypassDnd: Boolean = false): String {
        val manager = context.getSystemService(NotificationManager::class.java)
        val id = ensureRing(context, version, sound, vibrate, bypassDnd)
        manager.notificationChannels.filter { it.id.startsWith(RING_PREFIX) && it.id != id }.forEach { manager.deleteNotificationChannel(it.id) }
        return id
    }

    fun canPost(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()
}
