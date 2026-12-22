package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class WakeCommandTest {
    private fun frame(words: String, key: String = "hey blue [unk]", confidence: Double = 0.97) =
        Transcript(
            words,
            key,
            false,
            words.split(" ").mapIndexed { i, word ->
                SpokenWord(word, 1600 + 4800 * i, 1600 + 4800 * (i + 1), confidence)
            },
        )

    private fun request(frame: Transcript, name: String = "Freefall", follow: Boolean = false) =
        WakeCommand.parse(frame, name, 96000, follow)

    @Test
    fun onlyCommandSamplesAfterBothLocalWakeMatchesAreEligible() {
        val spoken = frame("hey blue find a shirt")
        val bounds = request(spoken) as WakeCommand.Speech
        assertEquals(spoken.timing[1].end, bounds.start)
        assertEquals(spoken.timing.last().end + 1600, bounds.end)
        assertEquals(WakeCommand.Greeting, request(frame("hey free fall", "hey free fall")))
        assertTrue(
            request(frame("hey free fall set alarm", "hey free fall [unk]")) is WakeCommand.Speech
        )
        assertTrue(request(frame("hey nova book a ticket", ""), "Nova") is WakeCommand.Speech)
        assertTrue(request(frame("hey nova find a book", ""), "Nova") is WakeCommand.Speech)
        assertNull(request(frame("hey nova find a book", "", 0.75), "Nova"))
    }

    @Test
    fun allowUnknownNamesOnlyAfterAStrongWakeAndExplicitAction() {
        assertTrue(request(frame("hey blue search [unk] on instagram")) is WakeCommand.Speech)
        assertTrue(request(frame("hey blue record a video")) is WakeCommand.Speech)
        assertNull(request(frame("hey blue [unk] on instagram")))
        assertNull(request(frame("open [unk]"), follow = true))
        assertNull(request(frame("hey [unk] open photos")))
    }

    @Test
    fun tentativeWakesIdleSpeechAndUnsafeBoundariesStayLocal() {
        val spoken = frame("hey blue search for shirts")
        assertNull(request(spoken.copy(partial = true)))
        assertNull(request(spoken.copy(timing = emptyList())))
        assertNull(request(spoken.copy(timing = spoken.timing.reversed())))
        assertNull(request(spoken.copy(keyword = "[unk] hey blue")))
        assertNull(request(spoken.copy(keyword = "")))
        assertNull(request(frame("hey blue find a laptop", confidence = 0.3)))
        assertNull(request(frame("hey blew find a laptop")))
        assertNull(request(frame("hey blue what [unk]")))
        assertNull(request(frame("hey blue people are talking")))
        assertNull(request(frame("hey blue stop")))
        assertNull(request(frame("hey blue open photos"), "Nova"))
        assertNull(WakeCommand.parse(spoken, "Freefall", 5000, false))
    }

    @Test
    fun destinationFirstAndBrowserFollowUpsReachOnlineRecognition() {
        for (prefix in
            listOf(
                "on phone two open chrome",
                "on my other phone play music",
                "restore tabs",
                "decline the call",
                "hold the call",
                "mute",
                "turn on speaker",
                "lower my brightness",
                "increase volume",
                "close chrome",
                "dusre phone pe camera kholo",
            )) {
            assertTrue(prefix, request(frame("hey blue $prefix")) is WakeCommand.Speech)
        }
    }

    @Test
    fun onlyACommandCanUseTheOneShotGreetingWindow() {
        val next = frame("please search for a laptop", "[unk]")
        assertNull(request(next))
        assertTrue(request(next, follow = true) is WakeCommand.Speech)
        assertNull(request(frame("my sister had lunch", "[unk]"), follow = true))
        assertNull(request(frame("hey blue send a message", "[unk]"), follow = true))
        assertNull(request(frame("open the camera", "hey blue [unk]"), follow = true))
        assertNull(request(frame("stop", "[unk]"), follow = true))
    }
}
