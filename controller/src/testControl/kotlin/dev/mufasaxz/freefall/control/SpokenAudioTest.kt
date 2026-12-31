package dev.mufasaxz.freefall.control

import android.util.Base64
import dev.mufasaxz.freefall.control.CloudVoice.Provider
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpokenAudioTest {
    @Test
    fun everyCharacterHasItsOwnVoiceAndManner() {
        try {
            for (who in SpokenAudio.Character.entries) {
                SpokenAudio.character = who
                for (p in Provider.entries) {
                    val raw = SpokenAudio.payload(p, "Where next?").toString()
                    assertTrue(raw.contains(if (p == Provider.GEMINI) who.gemini else who.openAI))
                    assertEquals(who == SpokenAudio.Character.ULTRON, raw.contains("Speak slowly and evenly"))
                    assertTrue(raw.contains("American"))
                    val hindi = SpokenAudio.payload(p, "नमस्ते!").toString()
                    assertTrue(hindi.contains("natural Hindi with native pronunciation"))
                    assertFalse(hindi.contains("American"))
                }
                assertTrue(SpokenAudio.compatible("Hello.").toString().contains(who.gemini))
                val feelings =
                    listOf("Sent it to Maya.", "I couldn’t find that.", "Ha ha! You got me!", "Where next?", "Good news!")
                        .map { SpokenAudio.payload(Provider.OPENAI, it).getString("instructions") }
                // Blu’s mood follows the line. Ultron never changes his.
                assertEquals(if (who == SpokenAudio.Character.ULTRON) 1 else feelings.size, feelings.toSet().size)
            }
            assertEquals(2, SpokenAudio.Character.entries.map { it.gemini }.toSet().size)
            // The models the launch film was recorded with come first.
            assertEquals("gemini-3.8-flash-tts", SpokenAudio.Character.CUTE.models.first())
            assertEquals("gemini-3.8-flash-lite-tts", SpokenAudio.Character.ULTRON.models.first())
            assertEquals(SpokenAudio.Character.CUTE, SpokenAudio.Character.of("unknown"))
        } finally {
            SpokenAudio.character = SpokenAudio.Character.CUTE
        }
    }

    @Test
    fun anEmptySpeechModelRestsWithoutBlamingTheKey() {
        SpeechAllowance.clear()
        assertFalse(SpeechAllowance.empty("one", "a"))
        SpeechAllowance.rest("one", "a", 60_000L)
        assertTrue(SpeechAllowance.empty("one", "a"))
        assertFalse(SpeechAllowance.empty("one", "b"))
        assertFalse(SpeechAllowance.empty("two", "a"))
        android.os.SystemClock.sleep(60_001L)
        assertFalse(SpeechAllowance.empty("one", "a"))
    }

    @Test
    fun providerFormatsKeepTranscriptSeparateFromDeliveryInstructions() {
        for (p in Provider.entries) {
            val google = p == Provider.GEMINI
            val token = if (google) "AIza-local-speech-test" else "sk-openai-speech-test"
            val request = CloudVoice(p).speechRequest(token, "Where next?")
            assertEquals(
                p.url + if (google) "interactions" else "audio/speech",
                request.url.toString(),
            )
            val raw = okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            val body = JSONObject(raw)
            assertFalse(raw.contains(token))
            assertTrue(raw.contains("fluent American English"))
            assertTrue(raw.contains("curious"))
            if (google) {
                assertFalse(body.getBoolean("store"))
                assertEquals("2026-05-20", request.header("Api-Revision"))
                assertTrue(raw.contains("tiny, cuddly cartoon companion"))
                assertEquals(
                    "Leda",
                    body
                        .getJSONObject("generation_config")
                        .getJSONArray("speech_config")
                        .getJSONObject(0)
                        .getString("voice"),
                )
                assertEquals("gemini-3.8-flash-tts", body.getString("model"))
                assertEquals(
                    "audio/l16",
                    body.getJSONObject("response_format").getString("mime_type"),
                )
                assertEquals(24000, body.getJSONObject("response_format").getInt("sample_rate"))
                val content =
                    body
                        .getJSONArray("input")
                        .getJSONObject(0)
                        .getJSONArray("content")
                        .getJSONObject(0)
                assertEquals("Where next?", content.getString("text"))
                assertEquals(
                    "speech_metadata",
                    content.getJSONArray("annotations").getJSONObject(0).getString("type"),
                )
            } else {
                assertEquals("gpt-4o-mini-tts", body.getString("model"))
                assertEquals("pcm", body.getString("response_format"))
                assertEquals("Where next?", body.getString("input"))
            }
        }
    }

    private fun gemini(pcm: ByteArray, rate: Int = 24000): ByteArray {
        val data = Base64.encodeToString(pcm, Base64.NO_WRAP)
        return """{"steps":[{"type":"model_output","content":[{"type":"audio","mime_type":"audio/l16","sample_rate":$rate,"data":"$data"}]}]}"""
            .toByteArray()
    }

    @Test
    fun monoSamplesPreserveSignAndScale() {
        val pcm = byteArrayOf(0, -128, 0, 0, 0, 64, -1, 127)
        val expected = floatArrayOf(-1f, 0f, .5f, 32767f / 32768f)
        assertArrayEquals(expected, SpokenAudio.samples(Provider.GEMINI, gemini(pcm)), .00001f)
        assertArrayEquals(expected, SpokenAudio.samples(Provider.OPENAI, pcm), .00001f)
        assertTrue(pcm.all { it == 0.toByte() })
    }

    @Test
    fun malformedRepliesAreRejectedBeforePlayback() {
        for (data in
            listOf(
                byteArrayOf(),
                byteArrayOf(1, 2, 3),
                "RIFFstub".toByteArray(),
                ByteArray(24000 * 2 * 46),
            )) {
            assertThrows(IllegalArgumentException::class.java) {
                SpokenAudio.samples(Provider.OPENAI, data)
            }
        }
        assertThrows(IllegalStateException::class.java) {
            SpokenAudio.samples(Provider.GEMINI, gemini(byteArrayOf(0, 0), 8000))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SpokenAudio.payload(Provider.GEMINI, "z".repeat(301))
        }
    }

    @Test
    fun neverStartPlaybackOnRevokedOrCancelledSession() {
        try {
            val token = "example-google-voice-test"
            CloudVoice(Provider.GEMINI).connect(token, "gemini-2.5-flash", true, speak = false)
            val voice = CloudVoice()
            assertThrows(IllegalStateException::class.java) { voice.synthesize("Hello!") }
            CloudVoice.speak(true)
            val stopped = CloudVoice()
            stopped.cancel()
            assertThrows(IllegalStateException::class.java) { stopped.synthesize("Hello!") }
            CloudVoice.disconnect()
            assertThrows(IllegalStateException::class.java) { voice.synthesize("Hello!") }
        } finally {
            CloudVoice.disconnect()
        }
    }
}
