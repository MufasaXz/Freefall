package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class SpeechTest {
    @Test
    fun greetingsIndianPhrasingAndQuickCommands() {
        assertEquals("Open WhatsApp.", Commands.tapRequest("Hey Blue, Open WhatsApp.", "Freefall"))
        assertEquals("Draw a cat", Commands.tapRequest("Hi, Nova! Draw a cat", "Nova"))
        assertEquals(
            "type Hey Blu, come here",
            Commands.tapRequest("type Hey Blu, come here", "Freefall"),
        )
        assertEquals("open Telegram", Commands.request("टेलीग्राम खोलो।"))
        assertEquals("draw heart on my screen", Commands.request("स्क्रीन पर एक दिल बना दो"))
        assertEquals("open WhatsApp", Commands.request("WhatsApp open kijiye"))
        assertEquals("open Telegram", Commands.request("Telegram khol dijiye"))
        assertEquals("draw cat on my screen", Commands.request("screen pe cat draw kar do"))
        assertEquals("कैमरा मत खोलो", Commands.request("कैमरा मत खोलो"))
        for (s in
            listOf(
                "open camera",
                "draw a cat on my screen",
                "open whats app",
                "scroll up",
            )) assertTrue(s, Commands.immediate(s))
        for (s in
            listOf(
                "don't open camera",
                "open camera and click a pic",
                "take a selfie",
                "open Telegram and send hello",
                "draw a cat then send it",
                "open",
            )) assertFalse(s, Commands.immediate(s))
    }

    @Test
    fun speechBoundaryIgnoresNoiseAndPauses() {
        for (base in listOf(8.0, 210.0)) {
            val gate = SpeechBoundary()
            repeat(10) { assertFalse(gate.end(base, 640)) }
            repeat(18) { assertFalse(gate.end(base * 3 + 115, 640)) }
            repeat(16) { assertFalse(gate.end(base, 640)) }
            repeat(6) { assertFalse(gate.end(base * 3 + 120, 640)) }
            repeat(17) { assertFalse(gate.end(base, 640)) }
            assertTrue(gate.end(base, 640))
            assertTrue(gate.speech)
        }
        for (base in listOf(0.0, 135.0, 800.0)) {
            val noise = SpeechBoundary()
            repeat(149) { assertFalse(noise.end(base, 640)) }
            assertTrue(noise.end(base, 640))
            assertFalse(noise.speech)
        }
    }

    @Test
    fun digitalSilenceBeforeFanNoiseAndQuietSpeech() {
        val gate = SpeechBoundary()
        repeat(6) { assertFalse(gate.end(0.0, 640)) }
        repeat(15) { assertFalse(gate.end(220.0, 640)) }
        assertFalse(gate.speech)
        repeat(18) { assertFalse(gate.end(680.0, 640)) }
        repeat(17) { assertFalse(gate.end(220.0, 640)) }
        assertTrue(gate.end(220.0, 640))
        val direct = SpeechBoundary()
        repeat(7) { assertFalse(direct.end(0.0, 640)) }
        repeat(10) { assertFalse(direct.end(140.0, 640)) }
        repeat(17) { assertFalse(direct.end(0.0, 640)) }
        assertTrue(direct.end(0.0, 640))
        assertTrue(direct.speech)
    }

    @Test
    fun commonPhrasingAndAppNames() {
        for ((heard, command) in
            mapOf(
                "Can you just please open my YouTube app for me?" to "open YouTube",
                "Kindly open the Camera app please" to "open Camera",
                "Telegram app open" to "open Telegram",
                "I want you to open WhatsApp" to "open WhatsApp",
                "Please show me my photos" to "open photos",
                "Show me the battery level" to "battery level",
                "Could you draw a tree on my screen for me please?" to "draw a tree on my screen",
                "Erase the sketch" to "clear",
            )) assertEquals(heard, command, Commands.request(heard))
        assertEquals(Capture(), Capture.parse(Commands.request("Open camera and click one pic")))
        assertEquals(Capture(selfie = true), Capture.parse(Commands.request("Click the selfie")))
        assertEquals("type hello, please!", Commands.request("type hello, please!"))
        assertEquals("delete draft open", Commands.request("delete draft open"))
        assertEquals(
            Request.Chat(Apps.TG, "Cricket Club", "I’ll be there!", true),
            Requests.parse(
                Commands.request(
                    "Please open Telegram and go to my group by the name of Cricket Club and type I’ll be there! and send it"
                )
            ),
        )
        assertEquals(
            Request.Youtube("cricket"),
            Requests.parse("open YouTube app then search for cricket"),
        )
    }

    @Test
    fun aKeywordIsNotItselfAnAction() {
        assertTrue(
            Commands.verifyWake("the sky days straw on my screen", "Freefall", "hey free fall sky")
        )
        assertTrue(Commands.verifyWake("a blue cross mildly", "Freefall", "[unk] hey blue [unk]"))
        assertFalse(Commands.verifyWake("we are free falling", "Freefall", "hey free fall [unk]"))
        assertFalse(Commands.verifyWake("the sky is blue", "Freefall", "sky blue [unk]"))
        assertEquals("", Commands.refined("", "open camera", "Freefall", true))
        assertEquals(
            "draw me a cat on the screen",
            Commands.refined(
                "to me a catch on the screen screenplay",
                "Hey Freefall, draw me a cat on the screen please.",
                "Freefall",
                true,
            ),
        )
        val raw = Commands.verifiedPrefix("A Freefalls, Draw a whale.", "Freefall", "hey free fall")
        assertEquals("draw a whale", Commands.refined("so well", raw, "Freefall", true))
        assertEquals("type a dog", Commands.refined("type a dog", "Draw a dog", "Freefall", false))
        assertEquals("open maps", Commands.refined("open maps", "Draw a dog", "Freefall", false))
        assertEquals("never draw", Commands.refined("never draw", "Draw a dog", "Freefall", false))
    }

    @Test
    fun silentAndSteadyBackgroundsDoNotTriggerRecovery() {
        val audio = UtteranceBuffer()
        val silence = ShortArray(16000)
        audio.add(silence, silence.size)
        assertFalse(audio.hasSpeech())
        audio.clear()
        val constant = ShortArray(16000) { 800 }
        audio.add(constant, constant.size)
        assertFalse(audio.hasSpeech())
        audio.add(silence, silence.size)
        assertTrue(audio.hasSpeech())
        audio.clear()
        assertFalse(audio.hasSpeech())
        assertEquals(0, audio.copy().size)
    }

    @Test
    fun softSpeechIsRaisedWithMarginsAndLoudSpeechIsUnchanged() {
        val pcm = ShortArray(48000)
        pcm.fill(880, 16000, 32000)
        val prepared = SpeechClip.prepare(pcm)
        assertEquals(28000, prepared.size)
        assertEquals(3520, prepared[5000].toInt())
        assertEquals(0, prepared[0].toInt())
        assertEquals(0, prepared.last().toInt())
        val loud = ShortArray(16000) { Short.MIN_VALUE }
        assertArrayEquals(loud.copyOf(), SpeechClip.prepare(loud))
    }
}
