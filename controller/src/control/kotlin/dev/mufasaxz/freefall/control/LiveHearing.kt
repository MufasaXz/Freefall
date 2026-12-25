package dev.mufasaxz.freefall.control

import android.util.Base64
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject

/**
 * Sends a request to Gemini's live recogniser as it is spoken, so the words are nearly ready when
 * the person stops. It only listens and writes. Any failure leaves the recording to be uploaded.
 */
class LiveHearing internal constructor(client: WebSocket.Factory, key: String) :
    WebSocketListener(), AutoCloseable {
    private class State(
        val open: Boolean = false,
        val failed: Boolean = false,
        val text: String = "",
        val pending: Boolean = false,
        /** How many pauses have been answered. */
        val finals: Int = 0,
    ) {
        fun with(open: Boolean = this.open, failed: Boolean = this.failed, text: String = this.text,
            pending: Boolean = this.pending, finals: Int = this.finals) = State(open, failed, text, pending, finals)
    }

    private val state = MutableStateFlow(State())
    private val chunk = ShortArray(CHUNK)
    private var filled = 0
    private var samples = 0
    private val waiting = ArrayDeque<String>()
    private var marked = -1
    private val socket: WebSocket =
        client.newWebSocket(Request.Builder().url(ADDRESS).header("x-goog-api-key", key).build(), this)

    val usable get() = !state.value.failed

    override fun onOpen(webSocket: WebSocket, response: Response) {
        val words = JSONArray()
        VOCABULARY.forEach(words::put)
        val setup = JSONObject().put("model", "models/$MODEL")
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT")))
            .put("inputAudioTranscription", JSONObject().put("languageCodes", JSONArray()).put("customVocabulary", words))
        webSocket.send(JSONObject().put("setup", setup).toString())
    }

    /** Takes the next recorded samples. Speech from before the connection opened is kept and sent first. */
    @Synchronized fun feed(pcm: ShortArray, start: Int, count: Int) {
        if (!usable) return
        samples += count
        if (samples > MAX_SAMPLES) return fail()
        marked = -1
        for (i in start until start + count) {
            chunk[filled++] = pcm[i]
            if (filled == CHUNK) flush()
        }
    }

    private fun flush() {
        if (filled == 0) return
        val bytes = ByteBuffer.allocate(filled * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until filled) bytes.putShort(chunk[i])
        filled = 0
        val audio = JSONObject().put("mimeType", "audio/pcm;rate=16000")
            .put("data", Base64.encodeToString(bytes.array(), Base64.NO_WRAP))
        send(JSONObject().put("audio", audio))
    }

    private fun send(input: JSONObject) {
        val message = JSONObject().put("realtimeInput", input).toString()
        if (!state.value.open) waiting.add(message)
        else if (!socket.send(message)) fail()
    }

    /** Asks for everything said so far. More speech can follow on the same connection. */
    @Synchronized private fun mark() {
        if (marked >= 0 || !usable) return
        flush()
        marked = state.value.finals
        send(JSONObject().put("audioStreamEnd", true))
    }

    /** The whole request so far, or null if the live connection can't say. */
    suspend fun words(limit: Long = 1500L): String? {
        mark()
        val from = synchronized(this) { marked }
        if (from < 0) return null
        withTimeoutOrNull(limit) {
            // The service may have finished a sentence by itself just before it was asked.
            val done = withTimeoutOrNull(if (state.value.text.isEmpty()) limit else 450L) {
                state.first { it.failed || it.finals > from && !it.pending }
            }
            if (done == null) state.first { it.failed || !it.pending && it.text.isNotEmpty() }
        }
        return state.value.takeIf { !it.failed && !it.pending }?.text?.let(CloudVoice::cleanTranscript)
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) = onMessage(webSocket, bytes.utf8())

    @Synchronized override fun onMessage(webSocket: WebSocket, text: String) {
        val event = runCatching { JSONObject(text) }.getOrNull() ?: return fail()
        if (event.has("setupComplete")) {
            state.value = state.value.with(open = true)
            while (waiting.isNotEmpty()) if (!socket.send(waiting.removeFirst())) return fail()
            return
        }
        val content = event.optJSONObject("serverContent") ?: return
        val now = state.value
        if (content.optJSONObject("interimInputTranscription")?.optString("text")?.isNotBlank() == true)
            state.value = now.with(pending = true)
        val said = content.optJSONObject("inputTranscription")?.optString("text")?.trim()
        if (!said.isNullOrEmpty()) {
            if (now.text.length + said.length > 1024) return fail()
            state.value = now.with(text = (now.text + " " + said).trim(), pending = false, finals = now.finals + 1)
        }
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = fail()
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = fail()

    private fun fail() {
        state.value = state.value.with(failed = true)
        synchronized(this) { waiting.clear() }
        socket.cancel()
    }

    override fun close() {
        if (!usable) return
        socket.close(1000, null)
        state.value = state.value.with(failed = true)
        synchronized(this) {
            waiting.clear()
            chunk.fill(0)
        }
    }

    internal companion object {
        const val MODEL = "gemini-transcribe-live-1"
        const val ADDRESS =
            "https://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        private const val CHUNK = 1600
        private const val MAX_SAMPLES = 256_000
        private val VOCABULARY = listOf("Blu", "Freefall", "WhatsApp", "Telegram", "Instagram", "YouTube", "Spotify",
            "Gmail", "Chrome", "Signal", "Phone 2", "Phone 3", "main phone", "Play Store", "Flipkart", "Meesho", "Myntra")
    }
}
