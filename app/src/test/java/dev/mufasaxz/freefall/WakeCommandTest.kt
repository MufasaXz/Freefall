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

    /** [name] is where the wake decoder heard the name end. */
    private fun own(words: String, name: Int, key: String = "hey blue", wake: String = "Freefall") =
        WakeCommand.parse(frame(words, key).copy(named = name), wake, 96000, false, local = true)

    @Test
    fun theNameCountsWhenTheGeneralDecoderWritesSomethingLikeIt() {
        // All of these were written for a clear “Hey Blu” by different voices.
        for (said in listOf("i blew", "hebrew", "he blew", "hey do", "a blue", "hi below", "halo blue", "hey lou blue", "hey"))
            assertEquals(said, WakeCommand.Greeting, own(said, 1600 + 4800 * said.split(" ").size))
        assertEquals(WakeCommand.Greeting, own("hey free fall", 16000, "hey free fall"))
        assertNull(own("i blew", 11200, wake = "Nova"))
        assertNull(own("i blew", 0))
    }

    @Test
    fun aHindiRequestAfterTheNameIsLeftToThePhonesOwnRecognizer() {
        assertEquals(WakeCommand.Speech(11200, 96000), own("i blew mary photo gallery the cow", 11200, "hey blue [unk]"))
        assertEquals(WakeCommand.Speech(11200, 96000), own("hey blue dodge challenger crew", 11200, "hey blue [unk]"))
        // The same words never leave the phone as a recording.
        assertNull(request(frame("i blew mary photo gallery the cow").copy(named = 11200)))
    }

    @Test
    fun ordinaryTalkThatSoundsLikeTheNameIsNotARequest() {
        assertNull(own("day by day live and class threatened", 11200, "hey blue free [unk]"))
        assertNull(own("most of the wife of the hebrew family", 30400, "hey blue falling"))
        assertNull(own("in her click career", 20800))
    }

    @Test
    fun theWakeDecoderSaysWhereTheNameEnds() {
        fun cue(words: String, sure: Double = 1.0) = words.split(" ").mapIndexed { i, word -> SpokenWord(word, 4800 * i, 4800 * (i + 1), sure) }
        assertEquals(9600, WakeCommand.named("hey blue [unk]", cue("hey blue [unk]")))
        assertEquals(14400, WakeCommand.named("hey free fall", cue("hey free fall")))
        assertEquals(14400, WakeCommand.named("hey blue blue", cue("hey blue blue")))
        assertEquals(0, WakeCommand.named("[unk] hey blue", cue("[unk] hey blue")))
        assertEquals(0, WakeCommand.named("hey blue", cue("hey blue", .4)))
        assertEquals(0, WakeCommand.named("hey blue", emptyList()))
    }

    @Test
    fun aGreetingLeavesAtLeastTenSecondsToSpeak() {
        assertTrue(WakeCommand.NEXT_COMMAND_MS >= 10_000L)
        for (on in listOf(true, false)) assertTrue(Session.followUp(on) >= 10_000L)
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
