package dev.mufasaxz.freefall.control

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CloudVoiceTest {
    @Test
    fun wavAndPrivacy() {
        val wav = CloudVoice.encode(shortArrayOf(-120, 41, 3000))
        val data = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16000, data.getInt(24))
        assertEquals(6, data.getInt(40))
        assertEquals(-120, data.getShort(44).toInt())
        val body = CloudVoice.audioRequest(wav, true).toString()
        assertTrue(body.contains("Hinglish"))
        assertTrue(body.contains("inlineData"))
        assertFalse(body.contains("api-key"))
        assertFalse(body.contains("image_url"))
        assertThrows(IllegalArgumentException::class.java) { CloudVoice.encode(ShortArray(256001)) }
    }

    @Test
    fun openAiAndGoogleUseTheirOwnCredentialsAndFormats() {
        val ai = CloudVoice(CloudVoice.Provider.OPENAI)
        val token = "sk-local-test-credential"
        val google = CloudVoice(CloudVoice.Provider.GEMINI)
        val other = "AIza-local-test-credential"
        assertThrows(IllegalArgumentException::class.java) { google.catalogue(token) }
        assertThrows(IllegalArgumentException::class.java) { ai.catalogue(other) }
        val req = ai.audio(token, "gpt-5.4-mini", byteArrayOf(5, 6, 7), true)
        assertEquals("https://api.openai.com/v1/audio/transcriptions", req.url.toString())
        assertEquals("Bearer $token", req.header("Authorization"))
        assertNull(req.header("x-goog-api-key"))
        val payload = okio.Buffer().also { req.body!!.writeTo(it) }.readUtf8()
        assertTrue(payload.contains("gpt-transcribe"))
        val standard = ai.audio(token, "gpt-5.4-mini", byteArrayOf(5, 6, 7), true, true)
        val simple = okio.Buffer().also { standard.body!!.writeTo(it) }.readUtf8()
        assertTrue(simple.contains("gpt-4o-transcribe"))
        assertFalse(simple.contains("languages[]"))
        assertFalse(simple.contains("keywords[]"))
        assertTrue(payload.contains("Hinglish"))
        assertTrue(payload.contains("languages[]"))
        assertFalse(payload.contains(token))
        val g = google.audio(other, "gemini-2.5-flash-lite", byteArrayOf(0), true)
        assertNull(g.header("Authorization"))
        assertEquals(other, g.header("x-goog-api-key"))
        assertEquals("generativelanguage.googleapis.com", g.url.host)
        assertFalse(g.url.toString().contains(other))
        assertEquals(
            "gpt-5.4-mini",
            CloudVoice.selectOpenAI(
                JSONArray("""[{"id":"gpt-4o-mini"},{"id":"gpt-5.4-mini"},{"id":"untrusted"}]""")
            ),
        )
        assertEquals(
            "gemini-3.5-flash-lite",
            CloudVoice.selectModel(
                JSONArray(
                    """[{"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-3.5-flash","supportedGenerationMethods":["generateContent"]}]"""
                )
            ),
        )
        try {
            ai.connect(token, "gpt-5.4-mini", true)
            val recording = CloudVoice()
            assertTrue(recording.validRecording())
            assertEquals(ModelProvider.OPENAI, ModelSession.current!!.config.provider)
            google.connect(other, "gemini-2.5-flash-lite", true)
            assertFalse(recording.validRecording())
            assertEquals(0, CloudVoice.sharing)
            assertNull(CloudVoice.cleanTranscript("..."))
            assertNull(CloudVoice.cleanTranscript("Open\\nContacts".replace("\\n", "\n")))
            assertNull(CloudVoice.cleanTranscript("x".repeat(513)))
        } finally {
            ModelSession.current = null
        }
    }

    @Test
    fun voiceRequiresSeparateSessionConsent() {
        val catalog =
            JSONArray(
                """[{"name":"models/gemini-2.5-flash-image","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]}]"""
            )
        val model = CloudVoice.selectModel(catalog)
        assertEquals("gemini-2.5-flash", model)
        assertNull(CloudVoice.selectModel(JSONArray()))
        val voice = CloudVoice()
        try {
            voice.connect("example-for-local-test", model!!, false)
            assertFalse(CloudVoice.listens)
            assertEquals(0, CloudVoice.sharing)
            CloudVoice.listen(true)
            assertTrue(CloudVoice.listens)
            CloudVoice.sharing(2)
            assertEquals(2, CloudVoice.sharing)
            voice.connect("another-test-credential", model, false)
            assertFalse(CloudVoice.listens)
            assertEquals(0, CloudVoice.sharing)
        } finally {
            CloudVoice.disconnect()
        }
        assertFalse(CloudVoice.connected)
    }

    @Test
    fun parseOnlyCompleteWords() {
        fun reply(text: String, finish: String = "STOP") =
            JSONObject(
                """{"candidates":[{"finishReason":"$finish","content":{"parts":[{"text":"$text"}]}}]}"""
            )
        assertEquals("Open Photos", CloudVoice.parse(reply("Open Photos")))
        assertNull(CloudVoice.parse(reply("Open Photos", "MAX_TOKENS")))
        assertNull(CloudVoice.parse(reply("[unclear]")))
        assertNull(CloudVoice.parse(JSONObject()))
    }

    @Test
    fun providerCanReturnOnlyAProductDescriptionAndBoundedCoordinates() {
        val item =
            CloudVoice.readMatch("""{"query":"blue striped shirt","box":[100,150,750,900]}""")
        assertEquals("blue striped shirt", item?.query)
        assertEquals(listOf(100, 150, 750, 900), item?.box)
        assertNull(CloudVoice.readMatch("""{"query":"https://example.com"}"""))
        assertNull(CloudVoice.readMatch("""{"query":"socks","box":[-1,2,40,1001]}""")?.box)
        assertNull(CloudVoice.readMatch("""{"action":"click","query":""}"""))
    }

    @Test
    fun imageMarksReferToTheSameSafeControls() {
        val target =
            ControlTarget(
                "Open",
                ControlNode("0.1", 1, "View", "example:id/open", null),
                0,
                0,
                140,
                90,
                clickable = true,
            )
        val page =
            ControlScreen(
                "example",
                1,
                listOf(target, target.copy(label = "Read only", clickable = false)),
                visionSafe = true,
            )
        val view = page.forAgent("Example")
        val rows = view.marks()
        assertEquals(1, rows.length())
        assertEquals("open", rows.getJSONArray(0).getString(1))
        assertEquals("Open", view.item(rows.getJSONArray(0).getInt(0))?.label)
        assertEquals(0, page.copy(visionSafe = false).forAgent("Example").marks().length())
    }

    @Test
    fun aNewConnectionSpeaksButHearsNothingUntilAllowed() {
        try {
            CloudVoice(CloudVoice.Provider.GEMINI).connect("example-for-local-test", "gemini-2.5-flash", false)
            val voice = CloudVoice()
            assertTrue(CloudVoice.speaks && voice.maySpeak())
            assertFalse(CloudVoice.listens || voice.validRecording() || voice.talks)
            assertNull(voice.listen())
            assertThrows(IllegalStateException::class.java) { voice.transcribe(ShortArray(16000), true) }
            assertTrue(voice.stillConnected())
            CloudVoice.listen(true)
            assertTrue(voice.validRecording() && voice.talks)
            CloudVoice.speak(false)
            assertFalse(voice.maySpeak())
            assertTrue(voice.validRecording())
        } finally {
            CloudVoice.disconnect()
        }
    }
}
