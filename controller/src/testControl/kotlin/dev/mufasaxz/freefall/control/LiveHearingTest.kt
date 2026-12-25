package dev.mufasaxz.freefall.control

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveHearingTest {
    private val sent = mutableListOf<JSONObject>()
    private lateinit var request: Request
    private val socket = object : WebSocket {
        override fun request() = request
        override fun queueSize() = 0L
        override fun send(text: String) = sent.add(JSONObject(text))
        override fun send(bytes: ByteString) = false
        override fun close(code: Int, reason: String?) = true
        override fun cancel() = Unit
    }
    private val live = LiveHearing({ r: Request, _: WebSocketListener -> request = r; socket }, "example-key-for-tests")

    private fun open() {
        live.onOpen(socket, Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(101).message("").build())
        live.onMessage(socket, """{"setupComplete":{}}""")
    }

    private fun hears(kind: String, words: String) =
        live.onMessage(socket, JSONObject().put("serverContent", JSONObject().put(kind, JSONObject().put("text", words))).toString())

    private fun audio() = sent.count { it.optJSONObject("realtimeInput")?.has("audio") == true }

    @After
    fun clear() {
        ModelSession.current = null
    }

    @Test
    fun speechFromBeforeTheConnectionIsSentOnceItOpens() = runBlocking {
        live.feed(ShortArray(4000) { 7 }, 0, 4000)
        assertEquals(0, sent.size)
        open()
        assertTrue(sent.first().has("setup"))
        assertEquals(2, audio())
        assertFalse("The key belongs in a header", request.url.toString().contains("example-key"))
        val words = async { live.words() }
        delay(50)
        // The unfinished chunk goes out before the pause is announced.
        assertEquals(3, audio())
        assertTrue(sent.last().getJSONObject("realtimeInput").getBoolean("audioStreamEnd"))
        hears("inputTranscription", "Open the harbour map.")
        assertEquals("Open the harbour map.", words.await())
    }

    @Test
    fun aSentenceContinuedAfterAPauseIsKeptWhole() = runBlocking {
        open()
        live.feed(ShortArray(1600), 0, 1600)
        hears("interimInputTranscription", "Search for")
        val first = async { live.words() }
        delay(30)
        hears("inputTranscription", "Search for")
        assertEquals("Search for", first.await())
        live.feed(ShortArray(1600), 0, 1600)
        hears("interimInputTranscription", "velvet")
        val whole = async { live.words() }
        delay(30)
        assertFalse(whole.isCompleted)
        hears("inputTranscription", "velvet quill")
        assertEquals("Search for velvet quill", whole.await())
    }

    @Test
    fun aBrokenOrSilentConnectionLeavesTheUpload() = runBlocking {
        open()
        assertNull(live.words(limit = 40))
        live.onFailure(socket, java.io.IOException("lost"), null)
        assertFalse(live.usable)
        assertNull(live.words())
    }
}
