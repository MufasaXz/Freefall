package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class AndroidTasksTest {
    @Test
    fun cameraAndVideo() {
        assertEquals(Capture(previewOnly = true), Capture.parse("open camera"))
        assertEquals(
            Capture(openAfter = true, viewZoom = 5),
            Capture.parse("open camera click pic and open that pic and zoom to 5x"),
        )
        assertEquals(
            VideoCommand(10, false),
            VideoCommand.parse("open camera and record a video for ten seconds"),
        )
        assertEquals(VideoCommand(120, true), VideoCommand.parse("record a 2 minute selfie video"))
        assertNull(VideoCommand.parse("record a video in background"))
        assertNull(VideoCommand.parse("record a video for 20 minutes"))
    }

    @Test
    fun settingsStayBoundToTheRequestedChoice() {
        val r = DisplayRequest.parse("Open phone settings and change the refresh rate to 120 Hz")!!
        assertTrue(r.matches("Motion smoothness"))
        assertTrue(r.selection("120Hz"))
        assertFalse(r.selection("Up to 120 Hz"))
        assertFalse(r.selection("90 Hz"))
        assertEquals("font size", DisplayRequest.parse("search for font size in settings")?.label)
        assertNull(DisplayRequest.parse("open settings and search for reset phone"))
        assertNull(DisplayRequest.parse("open developer options in settings and grant access"))
        assertTrue(Commands.protectedPackage("com.android.settings"))
        assertTrue(Commands.protectedPackage("com.android.settings.intelligence"))
    }
}
