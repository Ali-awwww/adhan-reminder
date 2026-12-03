package com.adhanreminder.app.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.adhanreminder.app.AdhanApplication
import com.adhanreminder.app.R
import com.adhanreminder.app.data.local.AlarmLogEntry
import com.adhanreminder.app.data.local.AlarmOutcome
import com.adhanreminder.app.device.ManufacturerMapping
import com.adhanreminder.app.domain.AlarmLog
import com.adhanreminder.app.domain.DeviceHealthVerdict
import com.adhanreminder.app.domain.DndBypass
import com.adhanreminder.app.scheduling.AlarmReceiver
import com.adhanreminder.app.scheduling.NotificationChannels
import com.adhanreminder.app.scheduling.SchedulingEngine
import com.adhanreminder.app.ui.theme.AdhanDimensions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * شاشة «فحص الجهاز» — فحص صحة التنبيهات (البند 72، يكمل البند 65).
 *
 * - حكم واحد في الأعلى: «كل شيء يعمل» أو «يوجد مشكلة»، محسوب من الفحوصات
 *   الخمسة القابلة للكشف (انظر `DeviceHealthVerdict` — «عدم الإزعاج»
 *   والتشغيل التلقائي لا يدخلان في الحكم، عمداً وموثقاً هناك).
 * - زر «إعادة جدولة التنبيهات»: يشغّل `rescheduleAll()` ويعرض عدد
 *   المنبهات المجدولة بعده.
 * - صف «عدم الإزعاج» (البند 68): يعرض هل هو مفعّل وهل قناة الرنين
 *   تتجاوزه، وهل إذن السياسة ممنوح — مع زر يمنح الإذن (يفتح إعدادات
 *   سياسة الإشعارات) أو يفعّل التجاوز (ينشئ قناة رنين جديدة تتجاوزه).
 *   لا يدخل في الحكم أبداً (انظر `DeviceHealthVerdict`).
 * - صف التشغيل التلقائي: النظام لا يستطيع كشفه، فلا يعرض ⚠ دائماً بعد
 *   اليوم — «لا يمكن التحقق تلقائياً — تأكد يدوياً» مع زر يفتح الدليل.
 * - زر «اختبار المنبه» متاح في نسخة الإصدار (البند 74): رنين تجريبي
 *   بعد ~10 ثوانٍ، موسوم «اختبار» في شاشة الرنين.
 * - «سجلّ المنبهات» (البند 73): قسم في هذه الشاشة نفسها — لا شاشة جديدة
 *   ولا تنقّل جديد — لأن السجلّ جزء من الفحص: المؤذن يرى هنا إن رنّت
 *   منبهاته فعلاً. لافتة «فاتك» لأي منبه فات خلال آخر 24 ساعة تعيش هنا
 *   أيضاً (البند 60: لافتة صامتة، لا نافذة منبثقة عند كل فتح أبداً).
 */
@Composable
fun DeviceCheckScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as AdhanApplication
    val scope = rememberCoroutineScope()
    var refreshToken by remember { mutableIntStateOf(0) }
    val ringVersion by app.settings.ringChannelVersion.collectAsState(initial = 1)
    @Suppress("UNUSED_EXPRESSION") refreshToken
    val notifications = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED)
    val exactAlarms = SchedulingEngine.canScheduleExactAlarms(context)
    val battery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    val notificationManager = context.getSystemService(NotificationManager::class.java)
    val policyGranted = notificationManager.isNotificationPolicyAccessGranted
    val fullScreen = Build.VERSION.SDK_INT < 34 || notificationManager.canUseFullScreenIntent()
    val ringChannel = notificationManager.getNotificationChannel("adhan_ring_v$ringVersion")
    val ringChannelOk = ringChannel != null && ringChannel.importance >= NotificationManager.IMPORTANCE_DEFAULT
    val lastTest by app.settings.lastTestFiredMillis.collectAsState(initial = null)
    val testPending = lastTest != null && lastTest!! > System.currentTimeMillis() - 10 * 60 * 1000L
    val dndOn = Build.VERSION.SDK_INT >= 23 &&
        notificationManager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    val logEntries by app.repository.observeAlarmLog().collectAsState(initial = emptyList())
    val missedBanner = AlarmLog.latestMissed(logEntries, System.currentTimeMillis())
    var rescheduling by remember { mutableStateOf(false) }
    var rescheduleCount by remember { mutableStateOf<Int?>(null) }
    val verdict = DeviceHealthVerdict.resolve(
        notificationsOk = notifications,
        exactAlarmsOk = exactAlarms,
        ringChannelOk = ringChannelOk,
        batteryOk = battery,
        fullScreenOk = fullScreen,
    )
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AdhanDimensions.screenPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("فحص الجهاز", style = MaterialTheme.typography.titleLarge)
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.heightIn(min = 52.dp),
                shape = RoundedCornerShape(AdhanDimensions.fieldRadius),
            ) {
                Icon(painter = painterResource(R.drawable.ic_arrow_back_rtl), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("رجوع", style = MaterialTheme.typography.labelLarge)
            }
        }

        Text(
            "تحقق من هذه الحالات لضمان رنين المنبه في وقته.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // الحكم الواحد: كل شيء يعمل / يوجد مشكلة.
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(AdhanDimensions.cardRadius),
            border = BorderStroke(AdhanDimensions.border, MaterialTheme.colorScheme.outline),
            colors = CardDefaults.cardColors(
                containerColor = if (verdict == DeviceHealthVerdict.Verdict.ALL_OK) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
            ),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (verdict == DeviceHealthVerdict.Verdict.ALL_OK) "✓  كل شيء يعمل" else "⚠  يوجد مشكلة",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (verdict == DeviceHealthVerdict.Verdict.ALL_OK) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                )
                Text(
                    if (verdict == DeviceHealthVerdict.Verdict.ALL_OK) {
                        "المنبهات مهيأة للرنين في وقتها."
                    } else {
                        "أصلح الصفوف المعلَّمة بالأسفل، ثم أعد الجدولة."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (verdict == DeviceHealthVerdict.Verdict.ALL_OK) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                )
            }
        }

        // إعادة جدولة التنبيهات — يعرض عدد المنبهات المجدولة بعده.
        Button(
            onClick = {
                if (!rescheduling) {
                    rescheduling = true
                    scope.launch {
                        val count = runCatching {
                            SchedulingEngine(context, app.repository, app.settings).rescheduleAll()
                        }.getOrElse { -1 }
                        rescheduleCount = count
                        rescheduling = false
                    }
                }
            },
            enabled = !rescheduling,
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            shape = RoundedCornerShape(AdhanDimensions.fieldRadius),
        ) {
            Text(
                if (rescheduling) "جارٍ إعادة الجدولة…" else "إعادة جدولة التنبيهات",
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (rescheduleCount != null) {
            Text(
                when (val count = rescheduleCount) {
                    -1 -> "تعذّرت إعادة الجدولة — حاول مجدداً"
                    0 -> "لا توجد منبهات قادمة للجدولة — تحقق من الجدول"
                    else -> "تمت إعادة جدولة $count منبهاً"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        OutlinedButton(
            onClick = { refreshToken++ },
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            shape = RoundedCornerShape(AdhanDimensions.fieldRadius),
        ) { Text("إعادة الفحص", style = MaterialTheme.typography.labelLarge) }

        CheckRow("الإشعارات", CheckStatus.from(notifications), if (!notifications) "السماح" else null) {
            if (Build.VERSION.SDK_INT >= 33) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        }
        CheckRow("دقة المنبهات (المنبه الدقيق)", CheckStatus.from(exactAlarms), if (!exactAlarms) "السماح بالمنبه الدقيق" else null) {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
        }
        CheckRow("قناة منبهات الأذان", CheckStatus.from(ringChannelOk), "إعدادات القناة") {
            context.startActivity(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, ringChannel?.id ?: NotificationChannels.ensureRing(context, ringVersion, bypassDnd = policyGranted)),
            )
        }
        CheckRow("توفير البطارية", CheckStatus.from(battery), if (!battery) "استثناء التطبيق" else null) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
            }.getOrElse {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
        CheckRow("المنبهات بملء الشاشة", CheckStatus.from(fullScreen), if (!fullScreen) "فتح الإعداد" else null) {
            if (Build.VERSION.SDK_INT >= 34) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")))
            }
        }
        // عدم الإزعاج (البند 68) — صف تشخيصي قابل للإجراء، لا يدخل في
        // الحكم (انظر DeviceHealthVerdict). المنح أولاً ثم إنشاء قناة
        // جديدة تتجاوز؛ «الصمت الكامل» لا يخترقه شيء — لا يُدَّعى.
        val dndState = DndBypass.resolve(dndOn, policyGranted, ringChannel?.canBypassDnd())
        val dndStatus = when (dndState) {
            DndBypass.State.NOT_NEEDED, DndBypass.State.BYPASS_ACTIVE -> CheckStatus.OK
            else -> CheckStatus.PROBLEM
        }
        CheckRow(
            "عدم الإزعاج",
            dndStatus,
            when (dndState) {
                DndBypass.State.NEEDS_PERMISSION -> "منح إذن التجاوز"
                DndBypass.State.NEEDS_RECREATION -> "تفعيل تجاوز عدم الإزعاج"
                else -> null
            },
            subtitle = when (dndState) {
                DndBypass.State.NOT_NEEDED -> "متوقف — الرنين يعمل"
                DndBypass.State.BYPASS_ACTIVE -> "مفعّل، لكن قناة الرنين تتجاوزه (الصامت ووضعا المنبهات فقط والأولوية — لا الصمت الكامل)"
                DndBypass.State.NEEDS_PERMISSION -> "مفعّل — قد يُكتم الرنين. امنح الإذن ليتجاوز الرنين عدم الإزعاج"
                DndBypass.State.NEEDS_RECREATION -> "مفعّل — الإذن ممنوح؛ فعّل التجاوز الآن (تُنشأ قناة رنين جديدة تتجاوزه)"
            },
        ) {
            when (dndState) {
                DndBypass.State.NEEDS_PERMISSION -> {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                }
                DndBypass.State.NEEDS_RECREATION -> {
                    // فعل صريح من المستخدم: معرّف قناة جديد يتجاوز DND.
                    // (حذف القناة وإعادة إنشائها بنفس المعرّف لا يغيّر
                    // شيئاً — النظام يستعيد إعداداتها القديمة.)
                    scope.launch {
                        runCatching {
                            val version = app.settings.bumpRingChannelVersion()
                            val sound = app.settings.alarmSoundUri.first()?.let { Uri.parse(it) }
                            val vibrate = app.settings.alarmVibrate.first()
                            NotificationChannels.recreateRing(context, version, sound, vibrate, bypassDnd = true)
                        }
                        refreshToken++
                    }
                }
                else -> {}
            }
        }
        val guide = ManufacturerMapping.guideFor(Build.MANUFACTURER)
        // التشغيل التلقائي: لا يمكن للنظام كشفه أبداً — حالة «يدوي» لا ⚠ دائم.
        CheckRow(
            "التشغيل التلقائي (${guide.titleAr})",
            CheckStatus.MANUAL,
            "فتح الدليل",
            subtitle = "لا يمكن التحقق تلقائياً — تأكد يدوياً",
        ) {
            context.startActivity(Intent(context, ManufacturerGuideActivity::class.java))
        }
        Text(
            guide.stepsAr.joinToString(" "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // اختبار المنبه — متاح في نسخة الإصدار أيضاً (البند 74): رنين تجريبي
        // بعد ~10 ثوانٍ، موسوم «اختبار» في شاشة الرنين.
        // N6: «لم يُختبَر بعد» حالة محايدة لا ⚠ — التثبيت الجديد لم يفشل
        // في شيء. و⚠ تبقى لمن اختُبر منذ أكثر من 10 دقائق فقط.
        val testStatus = when {
            lastTest == null -> CheckStatus.UNKNOWN
            testPending -> CheckStatus.OK
            else -> CheckStatus.PROBLEM
        }
        CheckRow(
            "اختبار المنبه",
            testStatus,
            if (!testPending) "اختبار بعد 10 ثوانٍ" else null,
            subtitle = if (lastTest == null) "لم يُختبَر بعد" else null,
        ) {
            scheduleTest(context)
        }
        if (lastTest != null && !testPending) {
            Text("آخر اختبار قبل أكثر من 10 دقائق — أعد الاختبار للتأكد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        // لافتة «فاتك» الصامتة (البند 60): بيتها هنا، لا نافذة منبثقة أبداً.
        if (missedBanner != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AdhanDimensions.cardRadius),
                border = BorderStroke(AdhanDimensions.border, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "فاتك تذكير صلاة ${AlarmReceiver.prayerName(missedBanner.prayerKey.name)}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        "كان الأذان ${formatTriggerTime(missedBanner)} يوم ${missedBanner.gregorianDate}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        // سجلّ المنبهات (البند 73).
        Text("سجلّ المنبهات", style = MaterialTheme.typography.titleMedium)
        if (logEntries.isEmpty()) {
            Text(
                "لا توجد منبهات مسجلة بعد — يظهر هنا كل منبه بعد رنينه.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            logEntries.take(AlarmLog.MAX_SHOWN_ENTRIES).forEach { entry ->
                AlarmLogRow(entry)
            }
            if (logEntries.size > AlarmLog.MAX_SHOWN_ENTRIES) {
                Text(
                    "يُحفظ السجل 30 يوماً — تُعرض أحدث ${AlarmLog.MAX_SHOWN_ENTRIES} منبهات.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            "اترك التطبيق مفتوحاً أو مقفلاً في التطبيقات الأخيرة حتى لا يوقفه النظام.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().heightIn(min = AdhanDimensions.buttonHeight),
            shape = RoundedCornerShape(AdhanDimensions.fieldRadius),
        ) { Text("رجوع", style = MaterialTheme.typography.labelLarge) }
    }
}

private enum class CheckStatus {
    OK, PROBLEM, MANUAL, UNKNOWN;

    companion object {
        fun from(ok: Boolean): CheckStatus = if (ok) OK else PROBLEM
    }
}

@Composable
private fun CheckRow(title: String, status: CheckStatus, action: String?, subtitle: String? = null, onAction: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AdhanDimensions.cardRadius),
        border = BorderStroke(AdhanDimensions.border, MaterialTheme.colorScheme.outline),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${when (status) { CheckStatus.OK -> "✓"; CheckStatus.PROBLEM -> "⚠"; CheckStatus.MANUAL -> "؟"; CheckStatus.UNKNOWN -> "○" }}  $title",
                style = MaterialTheme.typography.bodyLarge,
                color = when (status) {
                    CheckStatus.OK -> MaterialTheme.colorScheme.primary
                    CheckStatus.PROBLEM -> MaterialTheme.colorScheme.onSurface
                    CheckStatus.MANUAL -> MaterialTheme.colorScheme.onSurfaceVariant
                    CheckStatus.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (action != null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(AdhanDimensions.fieldRadius),
                ) { Text(action, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

@Composable
private fun AlarmLogRow(entry: AlarmLogEntry) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AdhanDimensions.cardRadius),
        border = BorderStroke(AdhanDimensions.border, MaterialTheme.colorScheme.outline),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                // N7: سطر الاختبار يُعرض «اختبار المنبه» لا اسم صلاة —
                // يُميَّز بمعرّف طلبه (انظر AlarmLog.isTestEntry).
                "${if (AlarmLog.isTestEntry(entry, AlarmReceiver.TEST_NOTIFICATION_ID)) "اختبار المنبه" else AlarmReceiver.prayerName(entry.prayerKey.name)} — ${formatTriggerTime(entry)} · ${entry.gregorianDate}",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                AlarmLog.outcomeLabelAr(entry.outcome),
                style = MaterialTheme.typography.bodyMedium,
                color = if (entry.outcome == AlarmOutcome.MISSED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

private fun formatTriggerTime(entry: AlarmLogEntry): String =
    Instant.ofEpochMilli(entry.triggerAtMillis)
        .atZone(ZoneId.systemDefault())
        .toLocalTime()
        .format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))

private fun scheduleTest(context: android.content.Context) {
    val operation = PendingIntent.getBroadcast(context, AlarmReceiver.TEST_NOTIFICATION_ID, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_TEST), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val show = PendingIntent.getActivity(context, AlarmReceiver.TEST_NOTIFICATION_ID, Intent(context, com.adhanreminder.app.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val alarmManager = context.getSystemService(AlarmManager::class.java)
    SchedulingEngine.scheduleExactOrFallback(alarmManager, System.currentTimeMillis() + 10_000, show, operation)
}
