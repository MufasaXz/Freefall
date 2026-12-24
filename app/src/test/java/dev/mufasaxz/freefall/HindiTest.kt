package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HindiTest {
    @Test
    fun theTourIsRecordedInHindiForEveryVoice() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        val asks = listOf("I didn’t get that. Can you say it another way?", "This is how I sound. How is it?")
        for (voice in Recordings.voices) for (line in Tour.entries.map { it.voice } + asks) {
            val hindi = requireNotNull(Hindi.of(line, voice == "cute")) { line }
            assertTrue(hindi, Hindi.isHindi(hindi))
            assertTrue("$voice $hindi", Recordings.has(sky, voice, hindi))
        }
    }

    @Test
    fun namesStayAndTheGirlUsesHerOwnVerbs() {
        assertEquals("Noor को फ़ाइल भेज दी।", Hindi.of("Sent the file to Noor.", false))
        assertEquals("Maps खोल रही हूँ।", Hindi.of("Opening Maps.", true))
        assertEquals("Maps खोल रहा हूँ।", Hindi.of("Opening Maps.", false))
        assertEquals("a\$1b नहीं मिला।", Hindi.of("I couldn’t find a\$1b.", false))
        assertNull(Hindi.of("Something Blu has no Hindi for.", false))
    }

    @Test
    fun hindiIsChosenByAskingAndChangesTheReplies() {
        for (s in listOf("speak in hindi", "reply in hindi", "switch language to hindi", "hindi me baat karo"))
            assertEquals(s, true, HouseRequest.hindi(s))
        assertEquals(false, HouseRequest.hindi("speak english"))
        for (s in listOf("play hindi songs", "translate this to hindi", "hindi news")) assertNull(s, HouseRequest.hindi(s))
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs.edit().putBoolean("hindi", false).commit()
        assertEquals("Paused.", sky.inLanguage("Paused."))
        sky.prefs.edit().putBoolean("hindi", true).commit()
        assertEquals("रुक गया।", sky.inLanguage("Paused."))
        assertTrue(BluChat.prompt("hello", emptyList(), true).contains("Devanagari"))
        assertFalse(BluChat.prompt("hello", emptyList()).contains("Devanagari"))
    }
}
