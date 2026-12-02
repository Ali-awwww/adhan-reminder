package com.adhanreminder.app.scheduling

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.adhanreminder.app.AdhanApplication
import com.adhanreminder.app.BuildConfig
import com.adhanreminder.app.R
import com.adhanreminder.app.data.local.AlarmOutcome
import com.adhanreminder.app.data.local.PrayerKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * مستقبل المنبهات.
 *
 * البند 69: الرنين لا يعتمد على الإشعار وحده بعد اليوم. إن كانت الإشعارات
 * معطلة كان الكود القديم يسجّل سطر debug فقط ويرنّ بصمت بلا أي أثر ظاهر
 * (AlarmReceiver.kt:72-76 في v1.1.3). الآن:
 * - المسار الطبيعي (الإشعارات مفعّلة) بلا تغيير: إشعار بصوت المنبّه مع
 *   fullScreenIntent يفتح شاشة الرنين.
 * - الإشعارات معطلة: تُفتح شاشة الرنين مباشرة (محاولة — قد يمنعها النظام
 *   على أندرويد 10+ إن كان التطبيق في الخلفية، فهي best-effort) وتشغّل
 *   الشاشة نفسها الصوت على دفق المنبّه (USAGE_ALARM)، ويُسجَّل الحدث في
 *   «سجلّ المنبهات» كنتيجة «رنّ بلا إشعار» — فالفشل الصامت مستحيل: الأثر
 *   المضمون هو السجلّ ولافتة «فاتك»/«بلا إشعار» في شاشة الفحص.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as AdhanApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent.action == ACTION_TEST) {
                    app.settings.setLastTestFiredMillis(System.currentTimeMillis())
                    deliverTestRing(context, app)
                    pending.finish()
                    return@launch
                }
                val prayerKey = intent.getStringExtra(EXTRA_PRAYER_KEY).orEmpty()
                val date = intent.getStringExtra(EXTRA_DATE).orEmpty()
                val requestCode = intent.getIntExtra(EXTRA_REQUEST_CODE, -1)
                val parsedPrayer = runCatching { PrayerKey.valueOf(prayerKey) }.getOrNull()
                val parsedDate = runCatching { LocalDate.parse(date) }.getOrNull()
                if (parsedPrayer == null || parsedDate == null || requestCode < 0) return@launch
                val stored = if (requestCode >= 0) app.repository.getAlarmByRequestCode(requestCode) else null
                if (stored == null || stored.prayerKey != parsedPrayer || stored.gregorianDate != date) return@launch
                app.repository.setAlarmFired(stored.id, true)
                val day = stored?.let { app.repository.getPrayerDay(it.scheduleId, it.gregorianDate) }
                val writtenTime = when (stored?.prayerKey) {
                    PrayerKey.FAJR -> day?.fajr
                    PrayerKey.DHUHR -> day?.dhuhr
                    PrayerKey.ASR -> day?.asr
                    PrayerKey.MAGHRIB -> day?.maghrib
                    PrayerKey.ISHA -> day?.isha
                    null -> null
                }
                val version = app.settings.ringChannelVersion.first()
                val sound = app.settings.alarmSoundUri.first()?.let { android.net.Uri.parse(it) }
                val vibrate = app.settings.alarmVibrate.first()
                val channelId = NotificationChannels.ensureRing(context, version, sound, vibrate)
                val manager = context.getSystemService(android.app.NotificationManager::class.java)
                val canFullScreen = Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()
                if (!canFullScreen) app.settings.setRingFullScreenBlocked(true)
                val notificationsOn = NotificationChannels.canPost(context)
                // سجّل النتيجة دائماً — قبل أي مسار — فهي أثر الرنين المضمون.
                app.repository.logAlarmOutcome(
                    stored.prayerKey,
                    stored.gregorianDate,
                    stored.triggerAtMillis,
                    stored.requestCode,
                    if (notificationsOn) AlarmOutcome.FIRED else AlarmOutcome.NOTIFICATION_BLOCKED,
                )
                val ringIntent = Intent(context, RingActivity::class.java).apply {
                    putExtra(EXTRA_PRAYER_KEY, prayerKey)
                    putExtra(EXTRA_DATE, date)
                    putExtra(EXTRA_ALARM_ID, stored?.id ?: -1L)
                    putExtra(EXTRA_ADHAN_TIME, writtenTime)
                }
                if (notificationsOn) {
                    val fullScreen = PendingIntent.getActivity(context, requestCode, ringIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    val notification = NotificationCompat.Builder(context, channelId)
                        .setSmallIcon(R.drawable.ic_launcher)
                        .setContentTitle(prayerName(prayerKey))
                        .setContentText("حان وقت التذكير")
                        .setCategory(NotificationCompat.CATEGORY_ALARM)
                        .setPriority(NotificationCompat.PRIORITY_MAX)
                        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                        .setAutoCancel(false)
                        .setOngoing(true)
                        .setFullScreenIntent(fullScreen, canFullScreen)
                        .build()
                    manager.notify(requestCode, notification)
                } else {
                    // الإشعارات معطلة: لا فائدة من manager.notify (no-op صامت) —
                    // افتح شاشة الرنين مباشرة واتركها تشغّل الصوت على دفق المنبّه.
                    ringIntent.putExtra(EXTRA_DIRECT_RING, true)
                    ringIntent.putExtra(EXTRA_SOUND_URI, sound?.toString())
                    ringIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(ringIntent) }
                }
            } catch (error: Exception) {
                if (BuildConfig.DEBUG) android.util.Log.d(TAG, "receiver error ${error::class.simpleName}")
            } finally {
                pending.finish()
            }
        }
    }

    /**
     * رنين الاختبار (البند 74): منبه تجريبي بعد ~10 ثوانٍ من شاشة الفحص.
     * يمرّ بالمسار نفسه: إشعار اختبار بصوت المنبّه وشاشة رنين موسومة
     * «اختبار»، أو فتح مباشر مع صوت إن كانت الإشعارات معطلة.
     */
    private suspend fun deliverTestRing(context: Context, app: AdhanApplication) {
        val version = app.settings.ringChannelVersion.first()
        val sound = app.settings.alarmSoundUri.first()?.let { android.net.Uri.parse(it) }
        val vibrate = app.settings.alarmVibrate.first()
        val channelId = NotificationChannels.ensureRing(context, version, sound, vibrate)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        val canFullScreen = Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()
        if (!canFullScreen) app.settings.setRingFullScreenBlocked(true)
        val ringIntent = Intent(context, RingActivity::class.java).apply {
            putExtra(EXTRA_PRAYER_KEY, "")
            putExtra(EXTRA_DATE, "")
            putExtra(EXTRA_ALARM_ID, -1L)
            putExtra(EXTRA_ADHAN_TIME, "")
            putExtra(EXTRA_IS_TEST, true)
        }
        if (NotificationChannels.canPost(context)) {
            val fullScreen = PendingIntent.getActivity(context, TEST_NOTIFICATION_ID, ringIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("اختبار المنبه")
                .setContentText("هذا رنين تجريبي — إن سمعته ورأيت الشاشة فالمنبه يعمل")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setOngoing(false)
                .setFullScreenIntent(fullScreen, canFullScreen)
                .build()
            manager.notify(TEST_NOTIFICATION_ID, notification)
        } else {
            ringIntent.putExtra(EXTRA_DIRECT_RING, true)
            ringIntent.putExtra(EXTRA_SOUND_URI, sound?.toString())
            ringIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(ringIntent) }
        }
    }

    companion object {
        const val ACTION_TEST = "com.adhanreminder.app.TEST_ALARM"
        const val EXTRA_PRAYER_KEY = "prayerKey"
        const val EXTRA_DATE = "gregorianDate"
        const val EXTRA_ALARM_ID = "alarmId"
        const val EXTRA_REQUEST_CODE = "requestCode"
        const val EXTRA_ADHAN_TIME = "adhanTime"
        /** رنين تجريبي من شاشة الفحص (البند 74) — تعرضه شاشة الرنين موسوماً. */
        const val EXTRA_IS_TEST = "isTest"
        /** الإشعارات معطلة: شاشة الرنين تشغّل الصوت بنفسها على دفق المنبّه. */
        const val EXTRA_DIRECT_RING = "directRing"
        /** نغمة المنبه كما في الإعدادات (نص Uri، قد تكون null للنغمة الافتراضية). */
        const val EXTRA_SOUND_URI = "soundUri"
        /** معرّف إشعار الاختبار ومعرّف الـ PendingIntent الخاص به. */
        const val TEST_NOTIFICATION_ID = 899999
        private const val TAG = "AlarmReceiver"

        fun prayerName(value: String): String = when (runCatching { PrayerKey.valueOf(value) }.getOrNull()) {
            PrayerKey.FAJR -> "الفجر"
            PrayerKey.DHUHR -> "الظهر"
            PrayerKey.ASR -> "العصر"
            PrayerKey.MAGHRIB -> "المغرب"
            PrayerKey.ISHA -> "العشاء"
            else -> "الأذان"
        }
    }
}
