package dev.freedive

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
class GeminiVoiceTest {
    @Test
    fun wavAndPrivacy() {
        val wav = GeminiVoice.encode(shortArrayOf(-120, 41, 3000))
        val data = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16000, data.getInt(24))
        assertEquals(6, data.getInt(40))
        assertEquals(-120, data.getShort(44).toInt())
        val body = GeminiVoice.audioRequest(wav, true).toString()
        assertTrue(body.contains("Hinglish"))
        assertTrue(body.contains("inlineData"))
        assertFalse(body.contains("api-key"))
        assertFalse(body.contains("image_url"))
        assertThrows(IllegalArgumentException::class.java) {
            GeminiVoice.encode(ShortArray(256001))
        }
    }

    @Test
    fun voiceRequiresSeparateSessionConsent() {
        val catalog =
            JSONArray(
                """[{"name":"models/gemini-2.5-flash-image","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]}]"""
            )
        val model = GeminiVoice.selectModel(catalog)
        assertEquals("gemini-2.5-flash", model)
        assertNull(GeminiVoice.selectModel(JSONArray()))
        val voice = GeminiVoice()
        try {
            voice.connect("example-for-local-test", model!!, false)
            assertFalse(GeminiVoice.enabled)
            assertEquals(0, GeminiVoice.sharing)
            GeminiVoice.enable(true)
            assertTrue(GeminiVoice.enabled)
            GeminiVoice.sharing(2)
            assertEquals(2, GeminiVoice.sharing)
            voice.connect("another-test-credential", model, false)
            assertFalse(GeminiVoice.enabled)
            assertEquals(0, GeminiVoice.sharing)
        } finally {
            GeminiVoice.disconnect()
        }
        assertFalse(GeminiVoice.connected)
    }

    @Test
    fun parseOnlyCompleteWords() {
        fun reply(text: String, finish: String = "STOP") =
            JSONObject(
                """{"candidates":[{"finishReason":"$finish","content":{"parts":[{"text":"$text"}]}}]}"""
            )
        assertEquals("Open Photos", GeminiVoice.parse(reply("Open Photos")))
        assertNull(GeminiVoice.parse(reply("Open Photos", "MAX_TOKENS")))
        assertNull(GeminiVoice.parse(reply("[unclear]")))
        assertNull(GeminiVoice.parse(JSONObject()))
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
}
