package dev.mufasaxz.freefall.control

import android.util.Base64
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LiveTalkTest {
    private class Line(val request: Request) : WebSocket {
        val sent = mutableListOf<JSONObject>()
        override fun request() = request
        override fun queueSize() = 0L
        override fun send(text: String) = sent.add(JSONObject(text))
        override fun send(bytes: ByteString) = false
        override fun close(code: Int, reason: String?) = true
        override fun cancel() = Unit
        fun setup() = sent.first().getJSONObject("setup")
        fun replies() = sent.mapNotNull { it.optJSONObject("toolResponse")?.getJSONArray("functionResponses")?.getJSONObject(0) }
        fun audio() = sent.count { it.optJSONObject("realtimeInput")?.has("audio") == true }
    }

    private val lines = mutableListOf<Line>()
    private val log = mutableListOf<String>()
    private val owner = object : LiveTalk.Owner {
        override fun ready() { log += "ready" }
        override fun heard(words: String) { log += "heard $words" }
        override fun act(id: String, steps: List<String>) { log += "act $id $steps" }
        override fun voice(pcm: ByteArray) { log += "voice ${pcm.size}" }
        override fun said(words: String) { log += "said $words" }
        override fun finished() { log += "finished" }
        override fun interrupted() { log += "interrupted" }
        override fun closed(detail: String) { log += "closed $detail" }
    }
    private val talk = LiveTalk({ r, _ -> Line(r).also(lines::add) }, "example-key-for-tests", "Be kind.", "Leda", owner)

    private fun open(line: Line = lines.last()) {
        talk.onOpen(line, Response.Builder().request(line.request).protocol(Protocol.HTTP_1_1).code(101).message("").build())
        talk.onMessage(line, """{"setupComplete":{}}""")
    }

    private fun content(value: JSONObject) = talk.onMessage(lines.last(), JSONObject().put("serverContent", value).toString())
    private fun hears(words: String) = content(JSONObject().put("inputTranscription", JSONObject().put("text", words)))
    private fun orders(id: String, vararg steps: String) =
        talk.onMessage(lines.last(), JSONObject().put("toolCall", JSONObject().put("functionCalls", JSONArray().put(
            JSONObject().put("id", id).put("name", "act").put("args", JSONObject().put("steps", JSONArray(steps.toList())))))).toString())

    @Test
    fun speechFromBeforeTheConnectionIsSentOnceItOpens() {
        talk.feed(ShortArray(4000) { 7 }, 0, 4000)
        val line = lines.single()
        assertEquals("example-key-for-tests", line.request.header("x-goog-api-key"))
        assertFalse("The key belongs in a header", line.request.url.toString().contains("example-key"))
        assertEquals(0, line.sent.size)
        open()
        assertEquals("models/${LiveTalk.MODELS[0]}", line.setup().getString("model"))
        assertEquals(2, line.audio())
        talk.pause()
        assertEquals(3, line.audio())
        assertTrue(line.sent.last().getJSONObject("realtimeInput").getBoolean("audioStreamEnd"))
    }

    @Test
    fun theSameOrderOnlyRunsAgainWhenItIsSaidAgain() {
        open()
        hears("Add this ")
        hears("to my cart.")
        orders("a", "add this to cart")
        talk.reply("a", "Done.", false)
        orders("b", "Add this to cart")
        assertEquals(listOf("ready", "heard Add this", "heard Add this to my cart.", "act a [add this to cart]"), log)
        assertEquals(listOf("Done.", "Already done."), lines.last().replies().map { it.getJSONObject("response").getString("result") })
        assertTrue(lines.last().replies().all { it.getString("scheduling") == "SILENT" })
        hears("Add this to my cart.")
        orders("c", "add this to cart")
        assertEquals("act c [add this to cart]", log.last())
    }

    @Test
    fun nothingRunsBeforeSomebodySpoke() {
        open()
        orders("a", "open Notes")
        assertEquals(listOf("ready"), log)
        hears("Open notes")
        for (n in 1..9) orders("n$n", "step $n")
        assertEquals("One sentence can't start an endless task", 4, log.count { it.startsWith("act") })
    }

    @Test
    fun anAnswerIsHeardAndCanBeInterrupted() {
        open()
        val sound = JSONObject().put("inlineData", JSONObject().put("data", Base64.encodeToString(ByteArray(48), Base64.NO_WRAP)))
        content(JSONObject().put("modelTurn", JSONObject().put("parts", JSONArray().put(sound))))
        content(JSONObject().put("outputTranscription", JSONObject().put("text", "Hello!")))
        content(JSONObject().put("generationComplete", true))
        content(JSONObject().put("interrupted", true))
        assertEquals(listOf("ready", "voice 48", "said Hello!", "finished", "interrupted"), log)
        hears("Which one?")
        orders("q", "open the first one")
        talk.reply("q", "Which name?", true)
        assertEquals("WHEN_IDLE", lines.last().replies().single().getString("scheduling"))
    }

    @Test
    fun anUnavailableModelIsReplacedByTheNext() {
        talk.onClosing(lines.last(), 1008, "model not found")
        talk.onClosing(lines.last(), 1011, "You exceeded your current quota")
        open()
        assertEquals("models/${LiveTalk.MODELS[2]}", lines.last().setup().getString("model"))
        assertEquals(listOf("ready"), log)
    }

    @Test
    fun itSaysSoWhenNoModelAnswers() {
        repeat(3) { talk.onClosing(lines.last(), 1011, "You exceeded your current quota") }
        assertEquals(3, lines.size)
        assertEquals(listOf("closed Gemini’s live allowance is used up for now."), log)
    }

    @Test
    fun aLostConnectionGoesOnWhereItWas() {
        open()
        talk.onMessage(lines.last(), """{"sessionResumptionUpdate":{"newHandle":"place-7","resumable":true}}""")
        val old = lines.last()
        talk.onMessage(old, """{"goAway":{"timeLeft":"5s"}}""")
        assertEquals(2, lines.size)
        // Late news from the old connection changes nothing.
        talk.onFailure(old, java.io.IOException(), null)
        assertEquals(2, lines.size)
        talk.feed(ShortArray(1600), 0, 1600)
        open()
        assertEquals("place-7", lines.last().setup().getJSONObject("sessionResumption").getString("handle"))
        assertEquals(1, lines.last().audio())
        repeat(3) { talk.onFailure(lines.last(), java.io.IOException(), null); if (lines.size < 5) open() }
        assertEquals("closed The live connection ended.", log.last())
    }

    @Test
    fun nothingIsSentAfterTheEnd() {
        open()
        talk.close()
        val before = lines.last().sent.size
        talk.feed(ShortArray(3200), 0, 3200)
        talk.pause()
        talk.reply("a", "Done.", false)
        hears("open notes")
        assertEquals(before, lines.last().sent.size)
        assertEquals(listOf("ready"), log)
    }
}
