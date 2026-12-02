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
}
