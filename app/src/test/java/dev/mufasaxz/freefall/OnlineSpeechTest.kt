package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class OnlineSpeechTest {
    @Test
    fun shortReadsRetainSpeechContextAndAllowMultiPartRequests() {
        val sample = ShortArray(512) { 8192 }
        var score = .8f
        var window = 0
        SpeechFrames({
                assertEquals(576, it.size)
                assertEquals(if (window++ == 0) 0f else .25f, it[2])
                assertEquals(.25f, it[575])
                score
            })
            .use { gate ->
                repeat(50) {
                    assertFalse(gate.end(sample, 0, 137))
                    assertFalse(gate.end(sample, 137, 375))
                }
                score = .02f
                repeat(30) { assertFalse(gate.end(sample, 0, 512)) }
                score = .7f
                repeat(6) { assertFalse(gate.end(sample, 0, 512)) }
                score = .02f
                repeat(31) { assertFalse(gate.end(sample, 0, 512)) }
                assertTrue(gate.end(sample, 0, 512))
                assertTrue(gate.speech)
            }
    }

    @Test
    fun noUploadForTransientNoiseOrMutedMicrophone() {
        var count = 0
        val gate = SpeechFrames({ if (count++ in 10..11) .9f else 0f })
        assertTrue(gate.end(ShortArray(512 * 188), 0, 512 * 188))
        assertFalse(gate.speech)
        val silence = SilentStream()
        assertFalse(silence.restart(0, 48000, true))
        assertFalse(silence.restart(0, 47999, false))
        assertFalse(silence.restart(1, 512, false))
        assertTrue(silence.restart(0, 48000, false))
        assertFalse(silence.restart(0, 48000, false))
    }

    @Test
    fun keepThePhoneAndTheUsersMeaning() {
        val input = "open Chrome on phone three"
        assertEquals(input, Commands.online(input, "open Chrome"))
        assertEquals(input, Commands.online(input, "open Chrome on Phone 2"))
        assertEquals("Open Telegram", Commands.online("open tell a gram", "Open Telegram"))
        assertEquals("don't call Maya", Commands.online("don't call Maya", "call Maya"))
        val hindi = "मेरे दूसरे फोन पर क्रोम खोलो"
        assertTrue(SpokenLanguage.interpret(hindi))
        assertEquals(hindi, SpokenLanguage.accept(hindi, "open Chrome"))
        assertEquals(input, SpokenLanguage.accept(hindi, input))
        val numbered = "फोन दो पर क्रोम खोलो"
        assertEquals(numbered, SpokenLanguage.accept(numbered, input))
        assertFalse(SpokenLanguage.interpret("कैमरा मत खोलो"))
        assertFalse(SpokenLanguage.interpret("type जरा कैमरा खोलो"))
        assertEquals("दिखाओ", SpokenLanguage.accept("दिखाओ", "send this to Ali"))
    }

    @Test
    fun privatePairingInputIsBounded() {
        assertNull(MuseLink.bounded(ByteArray(16385).inputStream()))
        assertEquals(16384, MuseLink.bounded(ByteArray(16384).inputStream())?.size)
    }
}
