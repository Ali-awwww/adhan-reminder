package com.adhanreminder.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات منطق «تجاوز عدم الإزعاج» الخالص (البند 68): مصفوفة الحالات
 * الثلاث (DND، إذن السياسة، تجاوز القناة) + شرط إنشاء قناة جديدة.
 */
class DndBypassTest {

    @Test fun dndOffNeedsNothingWhateverTheRest() {
        assertEquals(DndBypass.State.NOT_NEEDED, DndBypass.resolve(false, false, null))
        assertEquals(DndBypass.State.NOT_NEEDED, DndBypass.resolve(false, false, false))
        assertEquals(DndBypass.State.NOT_NEEDED, DndBypass.resolve(false, true, false))
        assertEquals(DndBypass.State.NOT_NEEDED, DndBypass.resolve(false, true, true))
    }

    @Test fun bypassingChannelIsActiveEvenWithoutPolicyAccess() {
        // القناة قد تتجاوز لأن المستخدم فعّلها يدوياً من إعدادات القناة.
        assertEquals(DndBypass.State.BYPASS_ACTIVE, DndBypass.resolve(true, false, true))
        assertEquals(DndBypass.State.BYPASS_ACTIVE, DndBypass.resolve(true, true, true))
    }

    @Test fun grantedButNotBypassingNeedsRecreation() {
        assertEquals(DndBypass.State.NEEDS_RECREATION, DndBypass.resolve(true, true, false))
        // لا قناة بعد: الإذن ممنوح، فالتفعيل ينشئ قناة جديدة تتجاوز.
        assertEquals(DndBypass.State.NEEDS_RECREATION, DndBypass.resolve(true, true, null))
    }

    @Test fun notGrantedAndNotBypassingNeedsPermissionFirst() {
        assertEquals(DndBypass.State.NEEDS_PERMISSION, DndBypass.resolve(true, false, false))
        assertEquals(DndBypass.State.NEEDS_PERMISSION, DndBypass.resolve(true, false, null))
    }

    @Test fun needsChannelRecreationRequiresTheGrant() {
        assertTrue(DndBypass.needsChannelRecreation(true, false))
        assertTrue(DndBypass.needsChannelRecreation(true, null))
        assertFalse(DndBypass.needsChannelRecreation(true, true))
        assertFalse(DndBypass.needsChannelRecreation(false, false))
        assertFalse(DndBypass.needsChannelRecreation(false, null))
        assertFalse(DndBypass.needsChannelRecreation(false, true))
    }

    @Test fun stateAndRecreationPredicateAgree() {
        // NEEDS_RECREATION هي بالضبط الحالات التي يصدق فيها الشرط.
        val states = listOf(
            Triple(true, true, false),
            Triple(true, true, null),
            Triple(true, false, false),
            Triple(true, true, true),
            Triple(false, true, false),
        )
        for ((dndOn, granted, bypass) in states) {
            assertEquals(
                DndBypass.resolve(dndOn, granted, bypass) == DndBypass.State.NEEDS_RECREATION,
                DndBypass.needsChannelRecreation(granted, bypass) && dndOn,
            )
        }
    }
}
