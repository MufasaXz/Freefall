package dev.mufasaxz.skydive

import org.junit.Assert.*
import org.junit.Test

class SpeechTest {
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
            Commands.verifyWake("the sky days straw on my screen", "Skydive", "hey sky dive sky")
        )
        assertTrue(Commands.verifyWake("a blue cross mildly", "Skydive", "[unk] hey blue [unk]"))
        assertFalse(Commands.verifyWake("we are sky diving", "Skydive", "hey sky dive [unk]"))
        assertFalse(Commands.verifyWake("the sky is blue", "Skydive", "sky blue [unk]"))
        assertEquals("", Commands.refined("", "open camera", "Skydive", true))
        assertEquals(
            "draw me a cat on the screen",
            Commands.refined(
                "to me a catch on the screen screenplay",
                "Hey Skydive, draw me a cat on the screen please.",
                "Skydive",
                true,
            ),
        )
        val raw = Commands.verifiedPrefix("A Skydives, Draw a whale.", "Skydive", "hey sky dive")
        assertEquals("draw a whale", Commands.refined("so well", raw, "Skydive", true))
        assertEquals("type a dog", Commands.refined("type a dog", "Draw a dog", "Skydive", false))
        assertEquals("open maps", Commands.refined("open maps", "Draw a dog", "Skydive", false))
        assertEquals("never draw", Commands.refined("never draw", "Draw a dog", "Skydive", false))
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
