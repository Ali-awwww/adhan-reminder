package com.adhanreminder.app.scheduling

import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adhanreminder.app.ui.theme.AdhanReminderTheme
import com.adhanreminder.app.ui.theme.PlexArabic
import kotlinx.coroutines.delay

class RingActivity : ComponentActivity() {
    /**
     * صوت الرنين المباشر (البند 69): الإشعارات معطلة فلا إشعار يشغّل الصوت،
     * فتشغّله الشاشة نفسها على دفق المنبّه (USAGE_ALARM — يخترق الصامت).
     * يُشغَّل فقط عند EXTRA_DIRECT_RING، وإلا فالصوت من الإشعار وحده
     * (تشغيله هنا أيضاً كان سيضاعف الصوت).
     */
    private var directRingtone: Ringtone? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val prayerKey = intent.getStringExtra(AlarmReceiver.EXTRA_PRAYER_KEY).orEmpty()
        val writtenTime = intent.getStringExtra(AlarmReceiver.EXTRA_ADHAN_TIME).orEmpty().ifBlank { "--:--" }
        val prayerName = AlarmReceiver.prayerName(prayerKey)
        val isTest = intent.getBooleanExtra(AlarmReceiver.EXTRA_IS_TEST, false)
        if (intent.getBooleanExtra(AlarmReceiver.EXTRA_DIRECT_RING, false)) {
            startDirectSound(intent.getStringExtra(AlarmReceiver.EXTRA_SOUND_URI))
        }
        setContent {
            AdhanReminderTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            if (isTest) "اختبار المنبه" else "تنبيه قبل الأذان",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontFamily = PlexArabic,
                            fontWeight = FontWeight.Medium,
                            fontSize = 22.sp,
                        )
                        Text(
                            if (isTest) "هذا رنين تجريبي" else prayerName,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontFamily = PlexArabic,
                            fontWeight = FontWeight.Bold,
                            fontSize = 52.sp,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        if (!isTest) {
                            Text(
                                "الأذان الساعة $writtenTime",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontFamily = PlexArabic,
                                fontWeight = FontWeight.Medium,
                                fontSize = 26.sp,
                                modifier = Modifier.padding(top = 14.dp),
                            )
                        }
                        Button(
                            onClick = { stopAndClose() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .padding(top = 48.dp)
                                .fillMaxWidth()
                                .heightIn(min = 72.dp)
                                .semantics { contentDescription = "تم، إيقاف المنبه" },
                        ) {
                            Text(
                                "تم — إيقاف المنبه",
                                fontFamily = PlexArabic,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp,
                            )
                        }
                        LaunchedEffect(Unit) {
                            delay(10 * 60 * 1000L)
                            stopAndClose()
                        }
                    }
                }
            }
        }
    }

    private fun startDirectSound(soundUriText: String?) {
        runCatching {
            val uri = soundUriText?.let { Uri.parse(it) } ?: Settings.System.DEFAULT_ALARM_ALERT_URI
            val ringtone = RingtoneManager.getRingtone(this, uri) ?: return
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            directRingtone = ringtone
            if (!ringtone.isPlaying) ringtone.play()
        }
    }

    private fun stopDirectSound() {
        runCatching {
            directRingtone?.takeIf { it.isPlaying }?.stop()
            directRingtone = null
        }
    }

    override fun onDestroy() {
        stopDirectSound()
        super.onDestroy()
    }

    private fun stopAndClose() {
        stopDirectSound()
        getSystemService(android.app.NotificationManager::class.java).cancelAll()
        finishAndRemoveTask()
    }
}
