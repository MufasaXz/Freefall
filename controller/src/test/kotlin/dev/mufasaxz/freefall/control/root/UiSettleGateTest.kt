package dev.mufasaxz.freefall.control.root

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong

class UiSettleGateTest {
    @Test fun profileSelectionMatchesTool() {
        assertEquals(UiSettleProfile.TAP, UiSettleProfile.forTool("tap"))
        assertEquals(UiSettleProfile.SWIPE, UiSettleProfile.forTool("swipe"))
        assertEquals(UiSettleProfile.INPUT, UiSettleProfile.forTool("type"))
        assertEquals(UiSettleProfile.DEFAULT, UiSettleProfile.forTool("unknown"))
    }

    @Test fun returnsFalseWhenNoActivityOccurs() {
        val gate = UiSettleGate()
        val before = gate.currentSequence()
        val profile = UiSettleProfile(minWaitMs = 10L, firstEventWaitMs = 25L, quietWindowMs = 15L, maxWaitMs = 60L)
        assertFalse(gate.awaitSettled(before, profile))
    }

    @Test fun returnsTrueAfterActivityAndQuietWindow() {
        val now = AtomicLong(1_000L)
        val gate = UiSettleGate(clockMs = now::get)
        val before = gate.currentSequence()
        now.addAndGet(20L)
        gate.recordActivity(now.get())
        now.addAndGet(150L)
        val profile = UiSettleProfile(minWaitMs = 10L, firstEventWaitMs = 50L, quietWindowMs = 40L, maxWaitMs = 300L)
        assertTrue(gate.awaitSettled(before, profile))
    }
}
