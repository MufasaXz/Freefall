package dev.mufasaxz.freefall.control

import okhttp3.Request
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SolvingTest {
    private fun event(text: String, thought: Boolean = false) =
        "data: " + JSONObject().put("candidates", JSONArray().put(JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text).put("thought", thought)))))) + "\n\n"

    @Test
    fun linesArriveAsSoonAsTheyAreFinished() {
        val wire = Buffer().writeUtf8(event("Let me think", true) + event("T: Speed\nW: v = ") + event("\\frac{d}{t}\nS: Dis") + ": comment\n\n" + event("tance over time.\nA: 72 km/h"))
        val lines = mutableListOf<String>()
        val all = Solving.read(CloudVoice.Provider.GEMINI, wire, lines::add)
        assertEquals(listOf("T: Speed", "W: v = \\frac{d}{t}", "S: Distance over time.", "A: 72 km/h"), lines)
        assertFalse("think" in all)
        val openai = Buffer().writeUtf8("event: x\ndata: {\"type\":\"response.reasoning.delta\",\"delta\":\"hm\"}\n\ndata: {\"type\":\"response.output_text.delta\",\"delta\":\"A: 4\"}\n\n")
        assertEquals("A: 4", Solving.read(CloudVoice.Provider.OPENAI, openai) {})
        assertThrows(CloudVoice.Failure::class.java) { Solving.read(CloudVoice.Provider.GEMINI, Buffer().writeUtf8(event("only thoughts", true))) {} }
    }

    @Test
    fun hardQuestionsGetRoomToThink() {
        fun body(service: CloudVoice.Provider, model: String): Pair<Request, JSONObject> {
            val request = Solving.request(service, model, "Solve it", null) { Request.Builder().url("https://example.com/$it") }
            return request to JSONObject(Buffer().also { request.body!!.writeTo(it) }.readUtf8())
        }
        val (request, body) = body(CloudVoice.Provider.GEMINI, "gemini-3.1-flash-lite")
        assertTrue(request.url.toString().endsWith("gemini-3.1-flash-lite:streamGenerateContent?alt=sse"))
        val config = body.getJSONObject("generationConfig")
        assertTrue(config.getInt("maxOutputTokens") >= 8000)
        assertEquals("medium", config.getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertTrue(body(CloudVoice.Provider.OPENAI, "gpt-5.4-mini").second.getBoolean("stream"))
    }

    @Test
    fun aModelRestsLongerEveryTimeItIsSlow() {
        ModelRest.clear()
        val models = listOf("a", "b", null, "a")
        assertEquals(listOf("a", "b"), ModelRest.line("key", models))
        ModelRest.failed("key", "a", 408, false)
        assertEquals(listOf("b"), ModelRest.line("key", models))
        assertEquals(listOf("a", "b"), ModelRest.line("other key", models))
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(21))
        assertEquals(listOf("a", "b"), ModelRest.line("key", models))
        ModelRest.failed("key", "a", 408, false)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(21))
        assertEquals(listOf("b"), ModelRest.line("key", models))
        ModelRest.failed("key", "b", 429, true)
        // There is always one left to ask.
        assertEquals(listOf("a"), ModelRest.line("key", models))
        ModelRest.clear()
    }
}
