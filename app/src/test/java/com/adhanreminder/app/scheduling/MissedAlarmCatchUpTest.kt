package com.adhanreminder.app.scheduling

import com.adhanreminder.app.data.local.PrayerKey
import com.adhanreminder.app.data.local.ScheduledAlarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MissedAlarmCatchUpTest {
    private val now = 1_700_000_000_000L

    private fun alarm(id: Long, triggerOffsetMillis: Long, fired: Boolean = false) = ScheduledAlarm(
        id = id,
        scheduleId = 1L,
        prayerKey = PrayerKey.FAJR,
        gregorianDate = "2026-12-10",
        triggerAtMillis = now + triggerOffsetMillis,
        requestCode = 100 + id.toInt(),
        fired = fired,
    )

    @Test fun findsUnfiredAlarmsWithinWindowSortedByTrigger() {
        val alarms = listOf(
            alarm(1, -60L * 60 * 1000), // 1h ago
            alarm(2, -11L * 60 * 60 * 1000), // 11h ago
            alarm(3, 60L * 60 * 1000), // in the future
            alarm(4, -60L * 60 * 1000, fired = true), // already rang
            alarm(5, -13L * 60 * 60 * 1000), // 13h ago: stale, outside the window
        )
        val missed = MissedAlarmCatchUp.findMissed(alarms, now)
        assertEquals(listOf(2L, 1L), missed.map { it.id })
    }

    @Test fun windowBoundaryIsInclusive() {
        val atEdge = alarm(1, -MissedAlarmCatchUp.CATCH_UP_WINDOW_MILLIS)
        val justOutside = alarm(2, -MissedAlarmCatchUp.CATCH_UP_WINDOW_MILLIS - 1L)
        assertEquals(listOf(1L), MissedAlarmCatchUp.findMissed(listOf(atEdge, justOutside), now).map { it.id })
    }

    @Test fun triggerExactlyNowIsNotMissed() {
        assertTrue(MissedAlarmCatchUp.findMissed(listOf(alarm(1, 0)), now).isEmpty())
    }

    @Test fun emptyInputFindsNothing() {
        assertTrue(MissedAlarmCatchUp.findMissed(emptyList(), now).isEmpty())
    }

    @Test fun catchUpWindowIsTwelveHours() {
        assertEquals(12L * 60L * 60L * 1000L, MissedAlarmCatchUp.CATCH_UP_WINDOW_MILLIS)
    }
}
