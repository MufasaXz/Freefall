package dev.mufasaxz.freefall

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HeadStartTest {
    private var aborted = 0

    @Test
    fun aFinishedPauseUsesTheEarlyAnswer() = runBlocking {
        val early = HeadStart()
        early.begin({ aborted++ }) { "Open Telegram" }
        assertEquals("Open Telegram", early.result())
        assertEquals(0, aborted)
    }

    @Test
    fun speakingAgainAbortsTheRequestAndForgetsTheHalfSentence() = runBlocking {
        val early = HeadStart()
        early.begin({ aborted++ }) { awaitCancellation() }
        early.drop()
        early.drop()
        assertEquals(1, aborted)
        assertNull(early.result())
        assertTrue(early.ready)
    }

    @Test
    fun failuresAndLongHesitationFallBackToTheFullRecording() = runBlocking {
        val early = HeadStart(limit = 1)
        early.begin({}) { error("offline") }
        assertNull(early.result())
        early.drop()
        assertFalse(early.ready)
    }

    @Test
    fun aPauseIsNoticedWellBeforeTheEndOfTheRequest() {
        val frames = SpeechFrames({ pcm -> if (pcm.last() > .1f) .9f else .01f })
        val loud = ShortArray(512) { 8000 }
        val quiet = ShortArray(512)
        repeat(10) { assertFalse(frames.end(loud, 0, 512)) }
        assertFalse(frames.paused)
        repeat(9) { assertFalse(frames.end(quiet, 0, 512)) }
        assertTrue(frames.paused)
        frames.end(loud, 0, 512)
        assertFalse(frames.paused)
    }

    @Test
    fun quietPhonesStillReachTheSpeechDetector() {
        // This detector needs a normal level. The recording peaks at a tenth of one.
        val frames = SpeechFrames({ pcm -> if (pcm.max() > .12f) .9f else .01f })
        val soft = ShortArray(512) { 1100 }
        repeat(6) { frames.end(soft, 0, 512) }
        assertTrue(frames.speech)
    }
}
