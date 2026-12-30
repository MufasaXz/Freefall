package dev.mufasaxz.freefall.control

import android.util.Base64
import dev.mufasaxz.freefall.control.CloudVoice.Provider.GEMINI
import dev.mufasaxz.freefall.control.CloudVoice.Provider.OPENAI
import okhttp3.Request
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImageRequestsTest {
    private val googleKey = "AIza-local-test-credential"
    private val openKey = "sk-local-test-credential"
    private val jpeg = byteArrayOf(-1, -40, -1, -39)
    private val google = CloudVoice(GEMINI)
    private val open = CloudVoice(OPENAI)
    private val model = "gpt-5.4-mini"
    private val hydrogen = CloudVoice.HYDROGEN

    private fun Request.payload() = Buffer().also { body!!.writeTo(it) }.readUtf8()

    private fun Request.json() = JSONObject(payload())

    @Test
    fun hydrogenIsPreferredOnlyWhenSupported() {
        val models =
            JSONArray(
                """[{"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-4-hydrogen","supportedGenerationMethods":["generateContent"]}]"""
            )
        assertEquals(hydrogen, CloudVoice.selectModel(models))
        assertEquals("gemini-3.5-flash-lite", CloudVoice.selectModel(models, hydrogen))
        models.getJSONObject(1).put("supportedGenerationMethods", JSONArray().put("countTokens"))
        assertEquals("gemini-3.5-flash-lite", CloudVoice.selectModel(models))
        val audio = google.audio(googleKey, hydrogen, byteArrayOf(0), true)
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", audio.url.encodedPath)
        assertEquals(
            "LOW",
            audio
                .json()
                .getJSONObject("generationConfig")
                .getJSONObject("thinkingConfig")
                .getString("thinkingLevel"),
        )
        val research = google.researchRequest(googleKey, hydrogen, "Best phone").json()
        assertEquals(hydrogen, research.getString("model"))
        assertEquals("low", research.getJSONObject("generation_config").getString("thinking_level"))
        assertEquals(
            "google_search",
            research.getJSONArray("tools").getJSONObject(0).getString("type"),
        )
    }

    @Test
    fun imageModelFollowsTheConnectedKey() {
        val catalog =
            JSONObject(
                """{"models":[{"name":"models/gemini-2.5-flash-image"},{"name":"models/gemini-nano-banana-3","deprecated":true},{"name":"models/gemini-3.1-flash-image-preview"}]}"""
            )
        assertEquals(
            listOf("gemini-3.1-flash-image-preview", "gemini-2.5-flash-image"),
            ImageRequests.candidates(CloudVoice.Provider.GEMINI, catalog),
        )
        val request =
            google.imageRequest(googleKey, hydrogen, "A kite", null, true, "gemini-2.5-flash-image")
        assertTrue(
            request.url.encodedPath.endsWith("/models/gemini-2.5-flash-image:generateContent")
        )
        assertEquals(
            "IMAGE",
            request
                .json()
                .getJSONObject("generationConfig")
                .getJSONArray("responseModalities")
                .getString(1),
        )
    }

    @Test
    fun preferCurrentMultimodalModelsOverLegacyOrRetiredOnes() {
        fun models(vararg ids: String) =
            JSONArray().apply {
                ids.forEach { id ->
                    put(
                        JSONObject()
                            .put("name", "models/$id")
                            .put("supportedGenerationMethods", JSONArray().put("generateContent"))
                    )
                }
            }
        val choices = models("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-helium", hydrogen)
        assertEquals(CloudVoice.QUICK, CloudVoice.selectModel(choices, speech = true))
        assertEquals(hydrogen, CloudVoice.selectModel(choices))
        choices.getJSONObject(3).put("state", "RETIRED")
        assertEquals("gemini-helium", CloudVoice.selectModel(choices))
        choices.getJSONObject(2).put("deprecated", true)
        assertEquals("gemini-3.8-flash", CloudVoice.selectModel(choices))
        assertEquals(
            "gemini-4-neon",
            CloudVoice.selectModel(models("gemini-3.1-pro-preview", "gemini-4-neon")),
        )
        assertEquals(
            "gemini-3.1-pro-preview",
            CloudVoice.selectModel(models("gemini-3.1-pro-preview")),
        )
        assertNull(
            CloudVoice.selectModel(
                models(
                    "gemini-4-argon",
                    "gemini-2.0-flash",
                    "gemini-3.8-flash-tts",
                    "gemini-live-1",
                )
            )
        )
    }

    @Test
    fun aReadRequestMovesToTheNextModelOfTheSameKey() {
        google.connect(googleKey, hydrogen, false)
        try {
            val voice = CloudVoice()
            val flash = "gemini-3.5-flash-lite"
            ModelSession.current!!.fallbackModel = flash
            val attempts = mutableListOf<String>()
            for (status in listOf(404, 408, 429, 500, 503)) {
                attempts.clear()
                ModelRest.clear()
                voice.readWithModel { model ->
                    attempts.add(model)
                    if (model == hydrogen) throw CloudVoice.Failure("Model unavailable", status)
                    JSONObject()
                }
                assertEquals(listOf(hydrogen, flash), attempts)
            }
            // A model that let someone wait is left out the next time.
            attempts.clear()
            ModelRest.clear()
            ModelRest.failed(googleKey, hydrogen, 408, false)
            voice.readWithModel { attempts.add(it); JSONObject() }
            assertEquals(listOf(flash), attempts)
            // All of them can fail, and a wrong key fails everywhere.
            attempts.clear()
            ModelRest.clear()
            assertThrows(CloudVoice.Failure::class.java) { voice.readWithModel { attempts.add(it); throw CloudVoice.Failure("Empty", 429, true) } }
            assertEquals(4, attempts.distinct().size)
            assertEquals(attempts.distinct(), attempts)
            for (status in listOf(0, 401, 403)) {
                attempts.clear()
                ModelRest.clear()
                assertThrows(CloudVoice.Failure::class.java) {
                    voice.readWithModel { model ->
                        attempts.add(model)
                        throw CloudVoice.Failure("Unavailable", status)
                    }
                }
                assertEquals(listOf(hydrogen), attempts)
            }
            val planner =
                JSONObject(
                    String(
                        plannerBody(
                            hydrogen,
                            "Open Settings",
                            emptyList(),
                            provider = ModelProvider.GEMINI,
                        )
                    )
                )
            assertEquals("low", planner.getString("reasoning_effort"))
            attempts.clear()
            ModelRest.clear()
            assertThrows(CloudVoice.Failure::class.java) {
                voice.readWithModel { model ->
                    attempts.add(model)
                    voice.cancel()
                    throw CloudVoice.Failure("Unavailable", 404)
                }
            }
            assertEquals(listOf(hydrogen), attempts)
        } finally {
            CloudVoice.disconnect()
        }
    }

    @Test
    fun conversationAcceptsOnlyTextRepliesWithoutActionToolsOrStorage() {
        for (service in CloudVoice.Provider.entries) {
            val api = CloudVoice(service)
            val gemini = service == CloudVoice.Provider.GEMINI
            val key = if (gemini) googleKey else "sk-test-conversation-123"
            val model = if (gemini) hydrogen else "gpt-4.1-mini"
            val request = api.replyRequest(key, model, "Hello Blu", null)
            val body = okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            assertTrue(body.contains("Hello Blu"))
            assertFalse(body.contains(key))
            assertFalse(body.contains("image"))
            assertFalse(body.contains("tools"))
            assertFalse(JSONObject(body).getBoolean("store"))
            val fakeTool =
                JSONObject(
                    """{"steps":[{"type":"function_call","name":"open"}],"output":[{"type":"function_call","name":"open"}]}"""
                )
            assertThrows(CloudVoice.Failure::class.java) { ImageRequests.reply(service, fakeTool) }
        }
    }

    @Test
    fun geminiUsesInteractionsWithOnlySelectedPixels() {
        val create = google.imageRequest(googleKey, hydrogen, " Paint a kite ", null, true)
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/interactions",
            create.url.toString(),
        )
        assertEquals("2026-05-20", create.header("Api-Revision"))
        assertEquals(googleKey, create.header("x-goog-api-key"))
        assertFalse(create.payload().contains(googleKey))
        assertFalse(create.json().getBoolean("store"))
        assertFalse(create.json().has("tools"))
        assertEquals("gemini-nano-banana-3", create.json().getString("model"))
        assertEquals(
            "Paint a kite",
            create.json().getJSONArray("input").getJSONObject(0).getString("text"),
        )
        val edit = google.imageRequest(googleKey, hydrogen, "Add clouds", jpeg, true).json()
        assertEquals(
            "image/jpeg",
            edit.getJSONArray("input").getJSONObject(1).getString("mime_type"),
        )
        assertArrayEquals(
            jpeg,
            Base64.decode(
                edit.getJSONArray("input").getJSONObject(1).getString("data"),
                Base64.DEFAULT,
            ),
        )
        val answer = google.imageRequest(googleKey, hydrogen, "What colour?", jpeg, false).json()
        assertEquals(hydrogen, answer.getString("model"))
        assertFalse(answer.has("tools"))
        assertTrue(
            answer.getJSONArray("input").getJSONObject(0).getString("text").contains("What colour?")
        )
    }

    @Test
    fun openAiSeparatesCreateEditAndQuestions() {
        val create = open.imageRequest(openKey, model, "A kite", null, true)
        assertEquals("https://api.openai.com/v1/images/generations", create.url.toString())
        assertEquals("Bearer $openKey", create.header("Authorization"))
        assertEquals("gpt-image-2.5-flare", create.json().getString("model"))
        val edit = open.imageRequest(openKey, model, "Add clouds", jpeg, true)
        assertEquals("/v1/images/edits", edit.url.encodedPath)
        assertTrue(edit.payload().contains("selected.jpg"))
        assertTrue(edit.payload().contains("image/jpeg"))
        assertTrue(edit.payload().contains("Add clouds"))
        assertFalse(edit.payload().contains(openKey))
        val answer = open.imageRequest(openKey, model, "What colour?", jpeg, false)
        assertEquals("/v1/responses", answer.url.encodedPath)
        val body = answer.json()
        assertFalse(body.getBoolean("store"))
        assertFalse(body.has("tools"))
        assertEquals(model, body.getString("model"))
        assertTrue(
            body
                .getJSONArray("input")
                .getJSONObject(0)
                .getJSONArray("content")
                .getJSONObject(1)
                .getString("image_url")
                .startsWith("data:image/jpeg;base64,")
        )
    }

    @Test
    fun rejectsBadInputAndExpiredSessions() {
        for (value in listOf(" ", "x".repeat(1501), "a\u0000b")) assertThrows(
            IllegalArgumentException::class.java
        ) {
            google.imageRequest(googleKey, hydrogen, value, null, true)
        }
        for (bytes in listOf(null, ByteArray(3), ByteArray(100))) assertThrows(
            IllegalArgumentException::class.java
        ) {
            google.imageRequest(googleKey, hydrogen, "Describe", bytes, false)
        }
        try {
            google.connect(googleKey, hydrogen, false)
            assertEquals(hydrogen, ModelSession.current!!.config.model)
            val cancelled = CloudVoice()
            cancelled.cancel()
            assertThrows(CloudVoice.Failure::class.java) { cancelled.generateImage("A kite") }
            val disconnected = CloudVoice()
            CloudVoice.disconnect()
            assertThrows(CloudVoice.Failure::class.java) { disconnected.askImage("Describe", jpeg) }
        } finally {
            CloudVoice.disconnect()
        }
    }

    @Test
    fun answersExcludeThoughtsToolsAndIncompleteOutput() {
        val gemini =
            JSONObject(
                """{"steps":[{"type":"model_output","content":[{"type":"text","thought":true,"text":"ignore"},{"type":"text","text":"Blue"}]}]}"""
            )
        assertEquals("Blue", ImageRequests.answer(GEMINI, gemini))
        val response =
            JSONObject(
                """{"output":[{"type":"message","content":[{"type":"output_text","text":"Red"}]}]}"""
            )
        assertEquals("Red", ImageRequests.answer(OPENAI, response))
        assertThrows(CloudVoice.Failure::class.java) {
            ImageRequests.answer(OPENAI, response.put("status", "incomplete"))
        }
        assertThrows(CloudVoice.Failure::class.java) {
            ImageRequests.image(
                OPENAI,
                JSONObject("""{"data":[{"url":"https://example.org/image.png"}]}"""),
            )
        }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun imageResultsRequireDecodableInlineData() {
        val png =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        val bytes = Base64.decode(png, Base64.DEFAULT)
        val gemini =
            JSONObject(
                """{"steps":[{"type":"model_output","content":[{"type":"image","data":"$png"}]}]}"""
            )
        assertArrayEquals(bytes, ImageRequests.image(GEMINI, gemini))
        fun result(s: String) = JSONObject("""{"data":[{"b64_json":"$s"}]}""")
        assertArrayEquals(bytes, ImageRequests.image(OPENAI, result(png)))
        assertThrows(CloudVoice.Failure::class.java) { ImageRequests.image(OPENAI, result("YWJj")) }
    }
}
