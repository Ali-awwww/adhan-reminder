package com.adhanreminder.app.ui

import com.adhanreminder.app.domain.ScanQuotaPolicy
import com.adhanreminder.app.domain.ScanQuotaRecord
import com.adhanreminder.app.ui.screens.CaptureUiState
import com.adhanreminder.app.ui.screens.captureSendLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * State-level test of the Capture screen send/retry gate (item 61 rescue
 * exemption). The gate lives in [CaptureUiState.canSend], which CaptureScreen
 * passes to both the «إرسال للقراءة» button (`canSend = uiState.canSend`)
 * and the error-card retry button (`canRetry = ... && uiState.canSend`) — so
 * asserting it here covers the value both buttons receive, and
 * [CaptureUiState.showBlockReason] covers the block-reason line.
 *
 * This is NOT a Compose UI test: it does not render CaptureScreen or click
 * the button. The one-line wiring in CaptureScreen is verified by reading,
 * not execution. A full Compose test was not feasible here: CaptureScreen
 * takes a real CaptureViewModel, whose exemption comes from the Room
 * repository and whose quota record comes from DataStore, with no seam to
 * inject an exhausted-quota + exempt state.
 */
class CaptureUiStateTest {

    @Test fun exemptScanCanSendWithExhaustedQuota() {
        val state = CaptureUiState(quotaRecord = exhaustedRecord(), quotaExempt = true, nowMillis = NOW)
        assertFalse("quota itself must still report blocked", state.quotaStatus.canScan)
        assertNotNull(state.quotaStatus.blockReasonAr)
        assertTrue("rescue-exempt scan must be sendable despite exhausted quota", state.canSend)
    }

    @Test fun exemptScanHidesBlockReasonWithExhaustedQuota() {
        val state = CaptureUiState(quotaRecord = exhaustedRecord(), quotaExempt = true, nowMillis = NOW)
        assertFalse("block reason must not show alongside the exempt line", state.showBlockReason)
    }

    @Test fun nonExemptScanCannotSendWithExhaustedQuota() {
        val state = CaptureUiState(quotaRecord = exhaustedRecord(), quotaExempt = false, nowMillis = NOW)
        assertFalse(state.canSend)
        assertTrue("block reason still shows for a non-exempt blocked scan", state.showBlockReason)
    }

    @Test fun nonExemptScanCanSendWithFreshQuota() {
        val state = CaptureUiState(quotaRecord = ScanQuotaRecord(), quotaExempt = false, nowMillis = NOW)
        assertTrue(state.quotaStatus.canScan)
        assertTrue(state.canSend)
        assertFalse(state.showBlockReason)
    }

    @Test fun exemptScanCanSendWithFreshQuota() {
        val state = CaptureUiState(quotaRecord = ScanQuotaRecord(), quotaExempt = true, nowMillis = NOW)
        assertTrue(state.canSend)
        assertFalse(state.showBlockReason)
    }

    // متابعة (أ): عنوان زر الإرسال — «انتظر Nث» لا تظهر إلا حين يكون
    // الزر مغلقاً فعلاً؛ مسح معفى داخل التهدئة زرّه مُمكَّن وعنوانه «إرسال».
    @Test fun sendLabelWaitsOnlyWhenButtonIsDisabled() {
        assertEquals("إرسال للقراءة", captureSendLabel(busy = false, canSend = true, cooldownSeconds = 0, elapsedSeconds = 0))
        assertEquals(
            "exempt scan inside cooldown is sendable, so no 'wait' title",
            "إرسال للقراءة",
            captureSendLabel(busy = false, canSend = true, cooldownSeconds = 7, elapsedSeconds = 0),
        )
        assertEquals(
            "انتظر 7ث",
            captureSendLabel(busy = false, canSend = false, cooldownSeconds = 7, elapsedSeconds = 0),
        )
        assertEquals(
            "جارٍ التحليل… (12ث)",
            captureSendLabel(busy = true, canSend = true, cooldownSeconds = 0, elapsedSeconds = 12),
        )
    }

    private fun exhaustedRecord(): ScanQuotaRecord {
        val today = LocalDate.now()
        return ScanQuotaRecord(
            dayKey = ScanQuotaPolicy.dayKey(today),
            dailyCount = ScanQuotaPolicy.MAX_DAILY_SCANS,
            monthKey = ScanQuotaPolicy.monthKey(today),
            monthlyCount = ScanQuotaPolicy.MAX_MONTHLY_SCANS,
            lastAttemptMillis = 0L,
        )
    }

    private companion object {
        val NOW: Long = System.currentTimeMillis()
    }
}
