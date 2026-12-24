package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhrasingTest {
    @Test
    fun privateLinesAndQuickNotesAreNeverSent() {
        assertTrue(Phrasing.wanted("Sent the file to Noor."))
        for (line in listOf("Opening Maps.", "Searching…", "Your OTP is ready.", "Call 9876543210?", "See https://example.com", "x".repeat(260)))
            assertFalse(line, Phrasing.wanted(line))
    }

    @Test
    fun aReplyThatLosesSomethingIsNotSpoken() {
        assertEquals("All done, 3 photos went to Noor.", Phrasing.checked("Sent 3 photos to Noor.", "\"All done, 3 photos went to Noor.\"", false))
        assertNull(Phrasing.checked("Sent 3 photos to Noor.", "Photos went to Noor.", false))
        assertNull(Phrasing.checked("What name should I look for?", "I need a name.", false))
        assertNull(Phrasing.checked("Paused.", "I have paused.", true))
        assertNull(Phrasing.checked("Paused.", "**Paused**", false))
        assertNull(Phrasing.checked("Paused.", "", false))
    }

    @Test
    fun thePromptCarriesTheCharacterAndTheLanguage() {
        val girl = Phrasing.prompt("Paused.", true, "cute")
        assertTrue(girl.contains("female companion") && girl.contains("Devanagari"))
        val butler = Phrasing.prompt("Paused.", false, "butler")
        assertTrue(butler.contains("butler") && butler.contains("English"))
        assertTrue(butler.contains("A failure stays a failure"))
    }
}
