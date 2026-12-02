package com.adhanreminder.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * اختبارات حكم شاشة «فحص الجهاز» (البند 72): «كل شيء يعمل» فقط حين تنجح
 * الفحوصات الخمسة القابلة للكشف كلها؛ أي فحص واحد فاشل يقلب الحكم.
 */
class DeviceHealthVerdictTest {

    @Test fun allChecksPassMeansAllOk() {
        assertEquals(
            DeviceHealthVerdict.Verdict.ALL_OK,
            DeviceHealthVerdict.resolve(
                notificationsOk = true,
                exactAlarmsOk = true,
                ringChannelOk = true,
                batteryOk = true,
                fullScreenOk = true,
            ),
        )
    }

    @Test fun anySingleFailingCheckMeansHasProblem() {
        val allOk = listOf(true, true, true, true, true)
        for (index in allOk.indices) {
            val checks = allOk.toMutableList().also { it[index] = false }
            assertEquals(
                "failing check #$index must flip the verdict",
                DeviceHealthVerdict.Verdict.HAS_PROBLEM,
                DeviceHealthVerdict.resolve(checks[0], checks[1], checks[2], checks[3], checks[4]),
            )
        }
    }

    @Test fun allChecksFailingMeansHasProblem() {
        assertEquals(
            DeviceHealthVerdict.Verdict.HAS_PROBLEM,
            DeviceHealthVerdict.resolve(
                notificationsOk = false,
                exactAlarmsOk = false,
                ringChannelOk = false,
                batteryOk = false,
                fullScreenOk = false,
            ),
        )
    }
}
