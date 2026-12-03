package com.adhanreminder.app.update

import com.adhanreminder.app.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات منطق مقارنة الإصدارات في ShowcaseUpdateChecker
 * (مقارنة رقمية جزءاً بجزء).
 */
class ShowcaseUpdateCheckerTest {

    @Test
    fun `1_0_10 is newer than 1_0_9`() {
        assertTrue(ShowcaseUpdateChecker.isNewerVersion("1.0.10", "1.0.9"))
        assertFalse(ShowcaseUpdateChecker.isNewerVersion("1.0.9", "1.0.10"))
    }

    @Test
    fun `leading v is ignored`() {
        assertTrue(ShowcaseUpdateChecker.isNewerVersion("v1.1.1", "1.1.0"))
        assertTrue(ShowcaseUpdateChecker.isNewerVersion("1.1.1", "v1.1.0"))
        assertFalse(ShowcaseUpdateChecker.isNewerVersion("v1.1.0", "1.1.0"))
    }

    @Test
    fun `equal versions are not newer`() {
        assertFalse(ShowcaseUpdateChecker.isNewerVersion("1.1.1", "1.1.1"))
        assertFalse(ShowcaseUpdateChecker.isNewerVersion("1.1.0", "1.1.0"))
    }

    @Test
    fun `missing parts count as zero`() {
        assertTrue(ShowcaseUpdateChecker.isNewerVersion("1.0.1", "1.0"))
        assertFalse(ShowcaseUpdateChecker.isNewerVersion("1.0", "1.0.1"))
    }

    @Test
    fun `firstNewsLine returns the first non-empty line`() {
        assertEquals(
            "إضافة فحص التحديث داخل التطبيق.",
            ShowcaseUpdateChecker.firstNewsLine("\nإضافة فحص التحديث داخل التطبيق.\n- تفعيل آخر.\n")
        )
        assertEquals("", ShowcaseUpdateChecker.firstNewsLine("  \n "))
    }

    @Test
    fun `current version always equals the shipped version name`() {
        // يثبّت إصلاح v1.1.2: لا رقم مكتوب يدوياً هنا أبداً — إن عاد ثابت يدوي
        // قديم فشل هذا الاختبار قبل أن تصل بطاقة تحديث كاذبة إلى المؤذن.
        assertEquals(BuildConfig.VERSION_NAME, ShowcaseUpdateChecker.CURRENT_VERSION)
    }

    @Test
    fun `manual check distinguishes network failure from bad response from up to date`() {
        // متابعة (ب): غياب الرد فشل شبكة؛ ردّ مشوّه أو بلا apps ردّ غير صالح.
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedNetwork,
            ShowcaseUpdateChecker.resolveManualCheckResult(null),
        )
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedBadResponse,
            ShowcaseUpdateChecker.resolveManualCheckResult("not json"),
        )
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedBadResponse,
            ShowcaseUpdateChecker.resolveManualCheckResult("{}"),
        )
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedBadResponse,
            ShowcaseUpdateChecker.resolveManualCheckResult("""{"apps":null}"""),
        )
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedBadResponse,
            ShowcaseUpdateChecker.resolveManualCheckResult("""["apps"]"""),
        )
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedBadResponse,
            ShowcaseUpdateChecker.resolveManualCheckResult("""{"apps":[]}"""),
        )
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.UpToDate,
            ShowcaseUpdateChecker.resolveManualCheckResult(latestJson(BuildConfig.VERSION_NAME)),
        )
    }

    @Test
    fun `manual check reports missing adhan entry as bad response`() {
        // متابعة N2: مصفوفة apps سليمة لكن بلا إدخال adhan-reminder —
        // ردّ غير صالح لا «محدَّث».
        val json = """{"apps":[{"repo":"other-app","tag":"v9.9.9","apkUrl":"https://example.com/app.apk","body":""}]}"""
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedBadResponse,
            ShowcaseUpdateChecker.resolveManualCheckResult(json),
        )
    }

    @Test
    fun `manual check reports blank tag or apkUrl as bad response`() {
        // متابعة N2: الإدخال موجود لكن tag أو apkUrl فارغ — ردّ غير صالح.
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedBadResponse,
            ShowcaseUpdateChecker.resolveManualCheckResult(
                """{"apps":[{"repo":"adhan-reminder","tag":"","apkUrl":"https://example.com/app.apk","body":""}]}""",
            ),
        )
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedBadResponse,
            ShowcaseUpdateChecker.resolveManualCheckResult(
                """{"apps":[{"repo":"adhan-reminder","tag":"v9.9.9","apkUrl":"","body":""}]}""",
            ),
        )
        assertEquals(
            ShowcaseUpdateChecker.ManualUpdateCheckResult.CheckFailedBadResponse,
            ShowcaseUpdateChecker.resolveManualCheckResult(
                """{"apps":[{"repo":"adhan-reminder","apkUrl":"https://example.com/app.apk","body":""}]}""",
            ),
        )
    }

    @Test
    fun `manual check reports newer version as available`() {
        val result = ShowcaseUpdateChecker.resolveManualCheckResult(latestJson("v" + newerVersion()))
        assertTrue(result is ShowcaseUpdateChecker.ManualUpdateCheckResult.Available)
        assertEquals(
            newerVersion(),
            (result as ShowcaseUpdateChecker.ManualUpdateCheckResult.Available).update.version,
        )
    }

    private fun newerVersion(): String {
        val parts = BuildConfig.VERSION_NAME.split(".").map { it.toIntOrNull() ?: 0 }.toMutableList()
        parts[parts.lastIndex] = parts.last() + 1
        return parts.joinToString(".")
    }

    private fun latestJson(tag: String): String =
        """{"apps":[{"repo":"adhan-reminder","tag":"$tag","apkUrl":"https://example.com/app.apk","body":"notes"}]}"""
}
