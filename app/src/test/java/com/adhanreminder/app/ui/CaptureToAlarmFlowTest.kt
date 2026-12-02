package com.adhanreminder.app.ui

import android.app.AlarmManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.adhanreminder.app.AdhanApplication
import com.adhanreminder.app.MainActivity
import com.adhanreminder.app.data.BuiltInTimetable
import com.adhanreminder.app.data.GeminiClient
import com.adhanreminder.app.data.StreamAttemptRunner
import com.adhanreminder.app.data.local.PrayerKey
import com.adhanreminder.app.data.local.ScheduleStatus
import com.adhanreminder.app.scheduling.SchedulingEngine
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureToAlarmFlowTest {

    companion object {
        // The month name has no programmatic source in BuiltInTimetable — it must
        // match the current built-in table's month; update it when the table changes.
        private const val TEST_MONTH_NAME = "رجب"
        private const val TEST_MONTH_YEAR = 1448
    }

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: AdhanApplication

    // The test day derives from the current built-in table, so the expectations
    // follow the table when it changes (v1.1.2 replaced Jumada II 1448 with
    // Rajab 1448 and the old hardcoded date could never appear).
    private val testDay = BuiltInTimetable.days.first()

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        // Pin scheduling evaluation to midnight of the first table day, so every
        // prayer that day is in the future for ANY table content (the old 04:00
        // pin assumed the old table's Fajr time).
        SchedulingEngine.nowProvider = {
            LocalDateTime.of(LocalDate.parse(testDay.gregorianDate), LocalTime.of(0, 0))
        }
        runBlocking {
            app.repository.deleteAllData()
            app.settings.clearUserData()
        }
        val mockJson = buildSafirahMockJson()
        app.geminiProvider = {
            GeminiClient(StreamAttemptRunner { _, _, _, _ -> mockJson })
        }
    }

    @After
    fun tearDown() {
        SchedulingEngine.nowProvider = { LocalDateTime.now(it) }
        app.geminiProvider = { GeminiClient() }
        runBlocking {
            app.repository.deleteAllData()
            app.settings.clearUserData()
        }
    }

    @Test
    fun fullCaptureToReviewEditAndAlarmSchedulingFlow() {
        ActivityScenario.launch(MainActivity::class.java).use {
            // 1. Home screen appears with the seeded Safirah timetable and capture CTA
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("home_capture_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText(BuiltInTimetable.LABEL).assertIsDisplayed()

            // 2. Tap "صوّر الجدول"
            composeRule.onNodeWithTag("home_capture_button")
                .performScrollTo()
                .performClick()

            // 3. Capture screen appears -> trigger extraction with mock extractor via sample timetable
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("capture_sample_timetable_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("capture_sample_timetable_button")
                .performScrollTo()
                .performClick()

            // 4. Review screen appears with extracted Safirah days (including the first table day)
            composeRule.waitUntil(timeoutMillis = 15_000) {
                composeRule.onAllNodesWithTag("review_approve_button").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("review_cell_${testDay.gregorianDate}_fajr").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("review_cell_${testDay.gregorianDate}_fajr").performScrollTo()
            composeRule.onNodeWithTag("review_cell_${testDay.gregorianDate}_fajr").assertIsDisplayed()
            composeRule.onNodeWithTag("review_cell_${testDay.gregorianDate}_dhuhr").performScrollTo()
            composeRule.onNodeWithTag("review_cell_${testDay.gregorianDate}_dhuhr").assertIsDisplayed()

            // 5. Edit one prayer time (first table day Isha, +1 hour)
            val editedIsha = LocalTime.parse(testDay.isha).plusHours(1)
            composeRule.onNodeWithTag("review_cell_${testDay.gregorianDate}_isha")
                .performScrollTo()
                .performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("time_edit_save_button").fetchSemanticsNodes().isNotEmpty()
            }

            // Select the edited hour on the 24-hour Material3 TimePicker dial (keeping the original minute)
            selectHourOnTimePicker(editedIsha.hour.toString())
            composeRule.onNodeWithTag("time_edit_save_button").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText(editedIsha.format(timeFormatter)).fetchSemanticsNodes().isNotEmpty()
            }

            // 6. Confirm approval & save
            composeRule.onNodeWithTag("review_approve_button")
                .performScrollTo()
                .performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("review_conflict_keep_latest_button").fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithTag("review_confirm_approve_button").fetchSemanticsNodes().isNotEmpty()
            }

            if (composeRule.onAllNodesWithTag("review_conflict_keep_latest_button").fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithTag("review_conflict_keep_latest_button").performClick()
            } else {
                composeRule.onNodeWithTag("review_confirm_approve_button").performClick()
            }

            // 7. Wait for navigation to Schedule screen after saving and scheduling
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("schedule_back_button").fetchSemanticsNodes().isNotEmpty()
            }

            // 8. Verify Room database state & scheduled alarms (10 minutes before each prayer)
            runBlocking {
                val approved = app.repository.getLatestApprovedSchedule()
                assertNotNull("Expected an approved schedule in database", approved)
                approved!!
                assertEquals(ScheduleStatus.APPROVED, approved.status)
                assertEquals("$TEST_MONTH_NAME $TEST_MONTH_YEAR", approved.hijriMonthLabel)

                val savedDays = app.repository.getPrayerDays(approved.id)
                assertEquals(BuiltInTimetable.days.size, savedDays.size)
                val day1 = savedDays.first { it.gregorianDate == testDay.gregorianDate }
                assertEquals(testDay.fajr, day1.fajr)
                assertEquals(testDay.dhuhr, day1.dhuhr)
                assertEquals(testDay.asr, day1.asr)
                assertEquals(testDay.maghrib, day1.maghrib)
                assertEquals(editedIsha.format(timeFormatter), day1.isha)

                val alarms = app.repository.getAlarms(approved.id)
                val day1Alarms = alarms.filter { it.gregorianDate == testDay.gregorianDate }
                assertEquals("Only the 5 prayers (not Sunrise) should be scheduled", 5, day1Alarms.size)

                val zone = ZoneId.systemDefault()
                fun alarmLocalTime(key: PrayerKey): LocalTime {
                    val row = day1Alarms.first { it.prayerKey == key }
                    return Instant.ofEpochMilli(row.triggerAtMillis).atZone(zone).toLocalTime()
                }

                val fajrAlarm = LocalTime.parse(testDay.fajr).minusMinutes(10)
                val dhuhrAlarm = LocalTime.parse(testDay.dhuhr).minusMinutes(10)
                val asrAlarm = LocalTime.parse(testDay.asr).minusMinutes(10)
                val maghribAlarm = LocalTime.parse(testDay.maghrib).minusMinutes(10)
                val ishaAlarm = editedIsha.minusMinutes(10)

                assertEquals(fajrAlarm, alarmLocalTime(PrayerKey.FAJR))
                assertEquals(dhuhrAlarm, alarmLocalTime(PrayerKey.DHUHR))
                assertEquals(asrAlarm, alarmLocalTime(PrayerKey.ASR))
                assertEquals(maghribAlarm, alarmLocalTime(PrayerKey.MAGHRIB))
                assertEquals(ishaAlarm, alarmLocalTime(PrayerKey.ISHA))

                val alarmManager = app.getSystemService(AlarmManager::class.java)
                @Suppress("DEPRECATION")
                val scheduledTriggers = Shadows.shadowOf(alarmManager).scheduledAlarms.map { it.triggerAtTime }
                val fajrTrigger = day1Alarms.first { it.prayerKey == PrayerKey.FAJR }.triggerAtMillis
                val dhuhrTrigger = day1Alarms.first { it.prayerKey == PrayerKey.DHUHR }.triggerAtMillis
                val ishaTrigger = day1Alarms.first { it.prayerKey == PrayerKey.ISHA }.triggerAtMillis
                assertTrue(
                    "AlarmManager should contain ${testDay.gregorianDate} Fajr alarm at $fajrAlarm",
                    fajrTrigger in scheduledTriggers,
                )
                assertTrue(
                    "AlarmManager should contain ${testDay.gregorianDate} Dhuhr alarm at $dhuhrAlarm",
                    dhuhrTrigger in scheduledTriggers,
                )
                assertTrue(
                    "AlarmManager should contain edited ${testDay.gregorianDate} Isha alarm at $ishaAlarm",
                    ishaTrigger in scheduledTriggers,
                )
            }
        }
    }

    private fun selectHourOnTimePicker(hourText: String) {
        val inDialogByDesc = composeRule.onAllNodes(
            hasAnyAncestor(isDialog()) and hasContentDescription(hourText, substring = true),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        if (inDialogByDesc.isNotEmpty()) {
            composeRule.onAllNodes(
                hasAnyAncestor(isDialog()) and hasContentDescription(hourText, substring = true),
                useUnmergedTree = true,
            )[0].performClick()
            return
        }
        val inDialogByText = composeRule.onAllNodes(
            hasAnyAncestor(isDialog()) and hasText(hourText),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        if (inDialogByText.isNotEmpty()) {
            composeRule.onAllNodes(
                hasAnyAncestor(isDialog()) and hasText(hourText),
                useUnmergedTree = true,
            )[0].performTouchInput { click() }
        }
    }

    private fun buildSafirahMockJson(): String {
        val daysArray = JSONArray()
        BuiltInTimetable.days.forEach { day ->
            daysArray.put(
                JSONObject()
                    .put("gregorianDate", day.gregorianDate)
                    .put("hijriDay", day.hijriDay)
                    .put("fajr", JSONObject().put("time", day.fajr).put("period", "AM"))
                    .put("dhuhr", JSONObject().put("time", day.dhuhr).put("period", "PM"))
                    .put("asr", JSONObject().put("time", day.asr).put("period", "PM"))
                    .put("maghrib", JSONObject().put("time", day.maghrib).put("period", "PM"))
                    .put("isha", JSONObject().put("time", day.isha).put("period", "PM")),
            )
        }
        return JSONObject()
            .put("error", JSONObject.NULL)
            .put("hijriMonthName", TEST_MONTH_NAME)
            .put("hijriYear", TEST_MONTH_YEAR)
            .put("fajrNoteMinutes", JSONObject.NULL)
            .put("days", daysArray)
            .put("flags", JSONArray())
            .toString()
    }
}
