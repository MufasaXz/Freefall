package dev.mufasaxz.freefall.control

import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSource
import org.json.JSONArray
import org.json.JSONObject

/** A worked solution as it is written: the request that streams it, and the lines as they arrive. */
internal object Solving {
    private const val TOKENS = 12_000
    private const val MAX_CHARS = 32_000

    /** How long to think. The light models get hard questions right with a medium effort. */
    fun level(model: String) =
        when {
            "3.5-flash-lite" in model -> "high"
            "flash-lite" in model -> "medium"
            else -> "low"
        }

    fun request(service: CloudVoice.Provider, model: String, prompt: String, jpeg: ByteArray?, endpoint: (String) -> Request.Builder): Request {
        require(prompt.length in 1..14_000 && prompt.none { it == '\u0000' })
        if (jpeg != null) require(jpeg.size in 4..4_000_000 && jpeg[0] == (-1).toByte() && jpeg[1] == (-40).toByte())
        val photo = jpeg?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        val body: JSONObject
        val path: String
        if (service == CloudVoice.Provider.GEMINI) {
            path = "models/$model:streamGenerateContent?alt=sse"
            val parts = JSONArray()
            if (photo != null) parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", photo)))
            parts.put(JSONObject().put("text", prompt))
            body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", JSONObject().put("maxOutputTokens", TOKENS).put("thinkingConfig", JSONObject().put("thinkingLevel", level(model)).put("includeThoughts", true)))
        } else {
            path = "responses"
            val content = JSONArray().put(JSONObject().put("type", "input_text").put("text", prompt))
            if (photo != null) content.put(JSONObject().put("type", "input_image").put("image_url", "data:image/jpeg;base64,$photo"))
            body = JSONObject().put("model", model).put("store", false).put("stream", true).put("max_output_tokens", TOKENS)
                .put("input", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            if (model.startsWith("gpt-5") || model.startsWith("gpt-6")) body.put("reasoning", JSONObject().put("effort", "medium"))
        }
        return endpoint(path).header("Accept", "text/event-stream")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
    }

    /** The words in one event. Thoughts are left out. */
    fun words(service: CloudVoice.Provider, event: JSONObject): String {
        if (service == CloudVoice.Provider.OPENAI)
            return if (event.optString("type") == "response.output_text.delta") event.optString("delta") else ""
        val parts = event.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        return (0 until minOf(parts.length(), 64)).mapNotNull { parts.optJSONObject(it) }.filterNot { it.optBoolean("thought") }.joinToString("") { it.optString("text") }
    }

    /** Reads to the end and hands over every finished line on the way. */
    fun read(service: CloudVoice.Provider, source: BufferedSource, line: (String) -> Unit): String {
        val all = StringBuilder()
        var from = 0
        while (true) {
            val row = source.readUtf8Line() ?: break
            if (!row.startsWith("data:")) continue
            val event = runCatching { JSONObject(row.substring(5).trim()) }.getOrNull() ?: continue
            all.append(words(service, event))
            if (all.length > MAX_CHARS) break
            while (true) {
                val end = all.indexOf("\n", from)
                if (end < 0) break
                all.substring(from, end).trim().takeIf { it.isNotEmpty() }?.let(line)
                from = end + 1
            }
        }
        all.substring(from).trim().takeIf { it.isNotEmpty() }?.let(line)
        if (all.isBlank()) throw CloudVoice.Failure("I couldn’t work this one out. Try again.", 408)
        return all.toString()
    }
}
