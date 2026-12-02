package com.adhanreminder.app.ui.screens

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.adhanreminder.app.AdhanApplication
import com.adhanreminder.app.data.AppCheckStatus
import com.adhanreminder.app.data.AttemptDiagnostic
import com.adhanreminder.app.data.ServerProbeResult
import com.adhanreminder.app.data.local.MonthSchedule
import com.adhanreminder.app.data.local.PrayerDay
import com.adhanreminder.app.data.prepareForUpload
import com.adhanreminder.app.domain.AnalysisStage
import com.adhanreminder.app.domain.CaptureDiagnostics
import com.adhanreminder.app.domain.CapturePipeline
import com.adhanreminder.app.domain.CaptureSessionController
import com.adhanreminder.app.domain.PersistedDraftResult
import com.adhanreminder.app.domain.ScanQuotaPolicy
import com.adhanreminder.app.domain.ScanQuotaRecord
import com.adhanreminder.app.domain.ScanQuotaStatus
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.coroutineContext

sealed interface ServerProbeState {
    data object Idle : ServerProbeState
    data class Running(val completedAttempts: List<AttemptDiagnostic> = emptyList()) : ServerProbeState
    data class Done(val result: ServerProbeResult) : ServerProbeState
}

data class CaptureUiState(
    val selectedImageUri: Uri? = null,
    val stage: AnalysisStage = AnalysisStage.Idle,
    val quotaRecord: ScanQuotaRecord = ScanQuotaRecord(),
    /** true when no approved timetable is in force — this scan is exempt from the quota. */
    val quotaExempt: Boolean = false,
    val nowMillis: Long = System.currentTimeMillis(),
    val diagnostics: CaptureDiagnostics = CaptureDiagnostics(),
    val probeState: ServerProbeState = ServerProbeState.Idle,
) {
    val isBusy: Boolean get() = stage.isBusy
    val isProbing: Boolean get() = probeState is ServerProbeState.Running
    val quotaStatus: ScanQuotaStatus get() = ScanQuotaPolicy.evaluate(quotaRecord, nowMillis)
    /**
     * Effective send gate for the Capture screen: a rescue-exempt scan may send
     * (and retry) even with exhausted quota. Same `quotaExempt` the quota card
     * text and the pipeline bypass use.
     */
    val canSend: Boolean get() = quotaExempt || quotaStatus.canScan
    /** Block-reason line: hidden for an exempt scan — it would contradict the exempt line. */
    val showBlockReason: Boolean get() = !isBusy && !quotaExempt && quotaStatus.blockReasonAr != null
}

class CaptureViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AdhanApplication

    private var stagedCameraFile: File? = null
    private var stagedCameraUri: Uri? = null
    private var activeCameraFile: File? = null
    private var probeJob: Job? = null

    private val session = CaptureSessionController<Uri>(
        scope = viewModelScope,
        pipelineFactory = { uri -> buildPipeline(uri) },
        appCheckProvider = { AppCheckStatus.current },
    )

    private val quotaRecordState = MutableStateFlow(ScanQuotaRecord())
    private val quotaExemptState = MutableStateFlow(false)
    private val probeStateFlow = MutableStateFlow<ServerProbeState>(ServerProbeState.Idle)

    private val _uiState = MutableStateFlow(CaptureUiState())
    val uiState: StateFlow<CaptureUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(session.state, quotaRecordState, probeStateFlow, quotaExemptState) { sessionState, quota, probe, exempt ->
                CaptureUiState(
                    selectedImageUri = sessionState.selectedImage,
                    stage = sessionState.stage,
                    quotaRecord = quota,
                    quotaExempt = exempt,
                    nowMillis = sessionState.nowMillis,
                    diagnostics = sessionState.diagnostics,
                    probeState = probe,
                )
            }.collect { combined ->
                _uiState.value = combined
            }
        }
        viewModelScope.launch {
            app.settings.ensureQuotaResetEpoch(QUOTA_RESET_EPOCH)
            app.settings.scanQuotaRecord.collect { record ->
                quotaRecordState.value = record
                session.refreshClock()
            }
        }
        viewModelScope.launch {
            // Rescue-scan exemption, recomputed whenever the schedules change —
            // not once at open (متابعة و): an approved timetable can expire
            // while this screen is open, and the exemption must follow it.
            // Time-based expiry while no schedule changes is covered by
            // refreshQuotaExempt() (called from refreshClock() and from the
            // screen's 60s ticker).
            app.repository.observeSchedules().collect {
                quotaExemptState.value = computeQuotaExempt()
            }
        }
    }

    /**
     * Rescue-scan exemption from the current data: true when no approved
     * timetable is in force (none yet, or the latest approved one has ended).
     */
    private suspend fun computeQuotaExempt(): Boolean {
        val approved = app.repository.getLatestApprovedSchedule() ?: return true
        val dayDates = app.repository.getPrayerDays(approved.id).map { it.gregorianDate }
        return ScanQuotaPolicy.isRescueExemptForDays(dayDates)
    }

    /** Recompute the quota exemption now (schedule change, resume, ticker). */
    fun refreshQuotaExempt() {
        viewModelScope.launch { quotaExemptState.value = computeQuotaExempt() }
    }

    fun refreshClock() {
        session.refreshClock()
        refreshQuotaExempt()
    }

    fun prepareCameraTarget(file: File, uri: Uri) {
        stagedCameraFile?.delete()
        stagedCameraFile = file
        stagedCameraUri = uri
    }

    fun onCameraResult(success: Boolean) {
        val uri = stagedCameraUri
        if (success && uri != null) {
            if (activeCameraFile != stagedCameraFile) {
                activeCameraFile?.delete()
            }
            activeCameraFile = stagedCameraFile
            stagedCameraFile = null
            stagedCameraUri = null
            session.selectImage(uri, autoStart = true) {
                activeCameraFile?.delete()
                activeCameraFile = null
            }
        } else {
            stagedCameraFile?.delete()
            stagedCameraFile = null
            stagedCameraUri = null
        }
    }

    fun onGalleryImageSelected(uri: Uri) {
        if (session.state.value.isBusy) return
        activeCameraFile?.delete()
        activeCameraFile = null
        session.selectImage(uri, autoStart = true)
    }

    fun onSampleTimetableSelected(uri: Uri) {
        onGalleryImageSelected(uri)
    }

    fun resetSelection() {
        if (session.resetSelection()) {
            activeCameraFile?.delete()
            activeCameraFile = null
        }
    }

    fun cancelAnalysis() {
        session.cancelAnalysis()
    }

    fun startAnalysis() {
        session.startAnalysis {
            activeCameraFile?.delete()
            activeCameraFile = null
        }
    }

    private fun buildPipeline(uri: Uri): CapturePipeline = CapturePipeline(
        prepareImage = { prepareForUpload(app.contentResolver, uri) },
        getQuotaRecord = { app.settings.scanQuotaRecord.first() },
        recordScanAttempt = { now, today -> app.settings.recordScanAttempt(now, today) },
        extractTimetable = { jpeg, onAttempt -> app.gemini.extractTimetable(jpeg, onAttempt) },
        isQuotaExempt = { quotaExemptState.value },
        saveValidatedSchedule = { parsed, validated ->
            val label = listOfNotNull(parsed.hijriMonthName, parsed.hijriYear?.toString())
                .joinToString(" ")
                .ifBlank { "جدول جديد" }
            val scheduleId = app.repository.insertSchedule(
                MonthSchedule(
                    hijriMonthLabel = label,
                    createdAtMillis = System.currentTimeMillis(),
                    sourceImagePath = null,
                )
            )
            app.repository.insertPrayerDays(validated.days.map { day ->
                PrayerDay(
                    scheduleId = scheduleId,
                    gregorianDate = day.gregorianDate,
                    hijriDay = day.hijriDay,
                    fajr = day.times.fajr.orEmpty(),
                    dhuhr = day.times.dhuhr.orEmpty(),
                    asr = day.times.asr.orEmpty(),
                    maghrib = day.times.maghrib.orEmpty(),
                    isha = day.times.isha.orEmpty(),
                    reviewFlagsJson = JSONArray(day.flags.map {
                        JSONObject()
                            .put("gregorianDate", it.gregorianDate)
                            .put("field", it.field)
                            .put("reason", it.reason)
                    }).toString(),
                )
            })
            PersistedDraftResult(scheduleId, validated.days.size)
        },
    )

    fun runServerProbe() {
        val current = _uiState.value
        if (current.isBusy || current.isProbing) return
        probeJob?.cancel()
        probeStateFlow.value = ServerProbeState.Running(emptyList())
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val thisJob = coroutineContext[Job]
            val progressList = mutableListOf<AttemptDiagnostic>()
            try {
                val result = app.gemini.probeServer { attempt ->
                    if (probeJob === thisJob) {
                        progressList += attempt
                        probeStateFlow.value = ServerProbeState.Running(progressList.toList())
                    }
                }
                if (probeJob === thisJob) {
                    probeStateFlow.value = ServerProbeState.Done(result)
                }
            } finally {
                if (probeJob === thisJob) {
                    probeJob = null
                }
            }
        }
        probeJob = job
        job.start()
    }

    fun dismissProbeResult() {
        if (_uiState.value.isProbing) {
            probeJob?.cancel()
            probeJob = null
        }
        probeStateFlow.value = ServerProbeState.Idle
    }

    fun consumeSuccess() {
        session.consumeSuccess()
    }

    override fun onCleared() {
        super.onCleared()
        session.clear()
        probeJob?.cancel()
        probeJob = null
        stagedCameraFile?.delete()
        stagedCameraFile = null
        activeCameraFile?.delete()
        activeCameraFile = null
    }

    companion object {
        private const val QUOTA_RESET_EPOCH = 2
    }
}

/**
 * عنوان زر الإرسال في شاشة التصوير — منطق خالص حتى يُختبر.
 *
 * متابعة (أ): كان الفرع «انتظر Nث» مشروطاً بفترة التهدئة وحدها، فظهر زر
 * مُمكَّن بعنوان «انتظر» لمسح معفى داخل التهدئة (النقر يعمل أصلاً لأن
 * `canSend` صحيح). الآن «انتظر» لا تظهر إلا حين يكون الزر مغلقاً فعلاً
 * (`!canSend`) — العنوان لا يناقض الحالة أبداً.
 */
fun captureSendLabel(busy: Boolean, canSend: Boolean, cooldownSeconds: Int, elapsedSeconds: Int): String = when {
    busy -> "جارٍ التحليل… (${elapsedSeconds}ث)"
    cooldownSeconds > 0 && !canSend -> "انتظر ${cooldownSeconds}ث"
    else -> "إرسال للقراءة"
}
