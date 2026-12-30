package dev.mufasaxz.freefall.control

import android.graphics.PathMeasure
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BluInkTest {
    private val bodies = mutableListOf<JSONObject>()

    // Exercise the same request, streaming decoder and parser without sending a key or a prompt.
    private fun connect(
        provider: ModelProvider,
        content: String,
        stream: Boolean = true,
        firstStatus: Int = 200,
        install: Boolean = true,
    ): ModelSession {
        val model = if (provider == ModelProvider.GEMINI) CloudVoice.HYDROGEN else "gpt-5.4-mini"
        val config = PlannerConfig(provider.url, model, "test-key", provider = provider)
        val client =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    assertEquals("${provider.url}/chat/completions", request.url.toString())
                    val buffer = Buffer()
                    request.body!!.writeTo(buffer)
                    val status = if (bodies.isEmpty()) firstStatus else 200
                    bodies.add(JSONObject(buffer.readUtf8()))
                    val type = if (stream) "text/event-stream" else "application/json"
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(status)
                        .message("OK")
                        .body(content.toResponseBody(type.toMediaType()))
                        .build()
                }
                .build()
        return ModelSession(config, null, ModelTransport(client)).apply {
            homeRequests = true
            if (install) ModelSession.current = this
        }
    }

    private fun events(vararg chunks: String) = buildString {
        for (chunk in chunks) {
            append("data: {\"choices\":[{\"delta\":{\"content\":")
            append(JSONObject.quote(chunk))
            append("}}]}\n\n")
        }
        append(
            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n"
        )
    }

    @After
    fun disconnect() {
        ModelRest.clear()
        ModelSession.current = null
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun hydrogenStreamsWholeColoredCurvesWithoutRestartingThePreview() {
        connect(
            ModelProvider.GEMINI,
            events("""{"draw":[[4,1,3""", "0,5,20,20,50,40]", ",[2,8,100,50,100,50]]}"),
        )
        val updates = mutableListOf<List<BluInk.Stroke>>()
        val drawing = requireNotNull(BluInk().draw("an owl") { updates.add(it) })
        assertEquals(listOf(1, 2), updates.map { it.size })
        assertSame(updates.first()[0], updates.last()[0])
        assertSame(updates.last()[0], drawing[0])
        assertSame(updates.last()[1], drawing[1])
        assertEquals(0xff387bdc.toInt(), drawing[0].color)
        assertEquals(0xffed9e1b.toInt(), drawing[1].color)
        assertEquals(0.82f, drawing[0].width, .001f)
        assertEquals(3.2f, drawing[1].width, .001f)
        val measure = PathMeasure(BluInk.path(drawing), false)
        assertTrue(measure.length > 20)
        assertTrue(measure.nextContour())
        assertTrue(measure.length > 0)
        val body = bodies.single()
        assertEquals(CloudVoice.HYDROGEN, body.getString("model"))
        assertEquals(DRAW_MAX_TOKENS, body.getInt("max_tokens"))
        assertEquals("json_object", body.getJSONObject("response_format").getString("type"))
        val messages = body.getJSONArray("messages")
        val goal = JSONObject(messages.getJSONObject(1).getString("content"))
        assertEquals("Draw an owl", goal.getString("goal"))
        assertEquals(1, goal.length())
        assertFalse(messages.getJSONObject(0).getString("content").contains("tap"))
    }

    @Test
    fun openAiAcceptsAnUnstreamedDrawingButNeverAnActionOrCanvas() {
        val content = JSONObject.quote("""{"draw":[[5,4,4,1,80,70]]}""")
        val reply =
            """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":$content}}]}"""
        connect(ModelProvider.OPENAI, reply, stream = false)
        assertEquals(0xff8d59cf.toInt(), BluInk().draw("violet line")?.single()?.color)
        assertEquals(DRAW_MAX_TOKENS, bodies.single().getInt("max_completion_tokens"))
        for (invalid in
            listOf(
                """{"tap":7}""",
                """{"draw":[[1,1,1,2,3,4]],"canvas":2}""",
                """{"draw":[[4,2,8,8,90,90],[4,3,0,0,101,80]]}""",
                """{"draw":[[0,0,1,1,8,8]]}""",
                """{"draw":[[1,1,1,2,3,4]]""",
            )) {
            connect(ModelProvider.OPENAI, events(invalid))
            assertNull(invalid, BluInk().draw("line"))
        }
    }

    @Test
    fun aGeminiModelThatCantAnswerPassesTheDrawingToTheKeysAlternate() {
        val reply = events("""{"draw":[[0,4,10,50,50,40]]}""")
        for (status in listOf(404, 401, 429, 503)) {
            bodies.clear()
            ModelRest.clear()
            connect(ModelProvider.GEMINI, reply, firstStatus = status)
            val session = requireNotNull(ModelSession.current)
            session.fallbackModel = "gemini-3.1-flash-lite"
            val result = BluInk().draw("a line")
            val models = bodies.map { it.getString("model") }
            if (status != 401) {
                assertEquals(1, result?.size)
                assertEquals(listOf(CloudVoice.HYDROGEN, session.fallbackModel), models)
            } else {
                assertNull(result)
                assertEquals(listOf(CloudVoice.HYDROGEN), models)
            }
            assertEquals(CloudVoice.HYDROGEN, session.config.model)
        }
    }

    @Test
    fun plannerUsesTheSameConnectedFallbackWhenThePrimaryIsUnavailable() {
        connect(ModelProvider.GEMINI, events("""{"answer":"Blue."}"""), firstStatus = 404)
        val session = requireNotNull(ModelSession.current)
        session.fallbackModel = "gemini-3.8-flash"
        val turn = AgentTurn("What color is the sky", null, emptyList(), emptyList(), standalone = true)
        val result = session.newRequest().next(turn)
        assertEquals("Blue.", (result.action as? AgentAction.Answer)?.text)
        assertEquals(listOf(CloudVoice.HYDROGEN, session.fallbackModel), bodies.map { it.getString("model") })
    }

    @Test
    fun drawingCanSwitchProvidersOnlyAfterAnExplicitQuotaRejection() {
        val session = connect(ModelProvider.GEMINI, """{"error":{"status":"RESOURCE_EXHAUSTED","message":"daily quota exceeded"}}""", false, 429)
        val spare = connect(ModelProvider.OPENAI, events("""{"draw":[[4,2,8,8,90,90]]}"""), install = false)
        session.backup = spare
        assertEquals(1, BluInk().draw("a diagonal line")?.size)
        assertSame(spare, ModelSession.current)
        assertEquals(listOf(CloudVoice.HYDROGEN, "gpt-5.4-mini"), bodies.map { it.getString("model") })
    }

    private val page = (0 until 9).joinToString(",") { "[4,2,${it * 9},8,${it * 9 + 6},70]" }

    @Test
    fun aDrawingThatIsCutShortKeepsItsFinishedStrokes() {
        connect(ModelProvider.GEMINI, events("""{"draw":[$page,[3,2,5"""))
        assertEquals(9, BluInk().draw("a harbour")?.size)
    }

    @Test
    fun aStepUsesTheLightModelAndTheStrongOneAfterAProblemOrAnEmptyQuota() {
        val turn = AgentTurn("open the harbour map", null, emptyList(), emptyList())
        val reply = events("""{"finish":"Done"}""")
        fun models() = bodies.map { it.getString("model") }.also { bodies.clear() }
        connect(ModelProvider.GEMINI, reply).stepRequest().next(turn)
        assertEquals(listOf(CloudVoice.QUICK), models())
        connect(ModelProvider.GEMINI, reply).stepRequest(retrying = true).next(turn)
        assertEquals(listOf(CloudVoice.HYDROGEN), models())
        connect(ModelProvider.GEMINI, reply, firstStatus = 429).stepRequest().next(turn)
        assertEquals(listOf(CloudVoice.QUICK, CloudVoice.HYDROGEN), models())
        connect(ModelProvider.OPENAI, reply).stepRequest().next(turn)
        assertEquals(listOf("gpt-5.4-mini"), models())
    }

    @Test
    fun aDrawingInsideAFenceOrASentenceStillCounts() {
        val rows = (0 until 9).joinToString(",") { "[4, 2.0, ${it * 9}.4, 8, ${it * 9 + 6}, 103]" }
        for (reply in listOf("```json\n{\"draw\":[$rows]}\n```", "Here is your drawing: [$rows] Enjoy!")) {
            connect(ModelProvider.GEMINI, events(reply))
            assertEquals(reply, 9, BluInk().draw("a harbour")?.size)
        }
    }

    @Test
    fun aThinDrawingIsTriedOnTheOtherProviderAndTheFullerOneWins() {
        val rich = connect(ModelProvider.OPENAI, events("""{"draw":[$page]}"""))
        val thin = connect(ModelProvider.GEMINI, events("""{"draw":[[4,2,8,8,90,90]]}"""), install = false)
        ModelSession.connect(thin)
        assertEquals(listOf(rich), ModelSession.standby)
        assertEquals(9, BluInk().draw("a harbour", { it.size >= 8 })?.size)
        assertEquals(2, bodies.size)
        // A thin page doesn't count as a failed provider.
        assertSame(thin, ModelSession.current)
        bodies.clear()
        assertEquals("nothing better was available", 9, BluInk().draw("a harbour", { false })?.size)
    }

    @Test
    fun theOnlyProviderTriesItsStrongModelAndThenItsQuickOne() {
        connect(ModelProvider.OPENAI, events("""{"draw":[[4,2,8,8,90,90]]}"""))
        ModelSession.current!!.artModel = "gpt-5.4"
        assertEquals(1, BluInk().draw("a harbour", { false })?.size)
        assertEquals(listOf("gpt-5.4", "gpt-5.4-mini"), bodies.map { it.getString("model") })
    }

    @Test
    fun aRateLimitedProviderPassesTheDrawingOn() {
        val spare = connect(ModelProvider.OPENAI, events("""{"draw":[$page]}"""))
        ModelSession.connect(connect(ModelProvider.GEMINI, """{"error":{"code":"rate_limit_exceeded"}}""", false, 429, install = false))
        assertEquals(9, BluInk().draw("a harbour")?.size)
        assertSame(spare, ModelSession.current)
        assertEquals(2, bodies.size)
    }

    @Test
    fun cancellationOrDisconnectionDropsTheRestOfTheStream() {
        val reply = events("""{"draw":[[4,2,8,8,90,90]""", ",[3,5,10,50,20,30]]}")
        for (disconnect in listOf(false, true)) {
            connect(ModelProvider.GEMINI, reply)
            val ink = BluInk()
            var count = 0
            assertNull(
                ink.draw("two lines") {
                    count++
                    if (disconnect) CloudVoice.disconnect() else ink.cancel()
                }
            )
            assertEquals(1, count)
        }
    }

    @Test
    fun staleCancelledAndPrivatePromptsNeverStartARequest() {
        connect(ModelProvider.GEMINI, "")
        val old = BluInk()
        connect(ModelProvider.OPENAI, "")
        assertNull(old.draw("a boat"))
        assertNull(BluInk().apply { cancel() }.draw("a boat"))
        assertNull(BluInk().draw("a number 9876543210"))
        assertNull(BluInk().draw(""))
        assertTrue(bodies.isEmpty())
    }
}
