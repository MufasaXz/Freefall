package dev.mufasaxz.freefall.control.root

import android.accessibilityservice.AccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FastRootControlTest {
    @Test fun parseWmSizePrefersOverrideOverPhysical() {
        val output = """
            Physical size: 1080x2400
            Override size: 720x1600
        """.trimIndent()
        assertEquals(720 to 1600, RootShellParsers.parseWmSize(output))
    }

    @Test fun parseWmSizeFallsBackToPhysical() {
        assertEquals(1080 to 2400, RootShellParsers.parseWmSize("Physical size: 1080x2400\n"))
        assertNull(RootShellParsers.parseWmSize("invalid"))
    }

    @Test fun parseFocusedComponentExtractsPackageAndActivity() {
        val output = "  mCurrentFocus=Window{a1b2c3 u0 com.android.settings/.SubSettings}"
        assertEquals(
            "com.android.settings" to ".SubSettings",
            RootShellParsers.parseFocusedComponent(output),
        )
        assertNull(RootShellParsers.parseFocusedComponent("mCurrentFocus=null"))
    }

    @Test fun escapeInputTextHandlesSpacesQuotesAndPercents() {
        assertEquals("''", RootShellParsers.escapeInputText(""))
        assertEquals("'hello%sworld'", RootShellParsers.escapeInputText("hello world"))
        assertEquals("'100%%sfree'", RootShellParsers.escapeInputText("100% free"))
        assertEquals("'it'\\''s%sok'", RootShellParsers.escapeInputText("it's ok"))
    }

    @Test fun fallbackPolicyAndKeyEvents() {
        assertTrue(RootShellParsers.mayFallbackToRoot("GESTURE_NOT_DISPATCHED"))
        assertTrue(RootShellParsers.mayFallbackToRoot("GLOBAL_ACTION_FAILED"))
        assertFalse(RootShellParsers.mayFallbackToRoot("WINDOW_CHANGED"))

        assertEquals(4, RootShellParsers.keyEventForGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        assertEquals(3, RootShellParsers.keyEventForGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))
        assertEquals(187, RootShellParsers.keyEventForGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS))
        assertNull(RootShellParsers.keyEventForGlobalAction(-999))
    }
}
