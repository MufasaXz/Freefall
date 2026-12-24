package dev.mufasaxz.freefall.control

import android.util.Base64
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject

/** Both providers are asked for mono signed 16-bit little-endian samples, never a media file. */
internal object SpokenAudio {
    const val RATE = 24000
    // A youthful voice suits a tiny character.
    private const val CUTE = "Leda"
    private const val DEEP = "Charon"
    private val VOICE
        get() = if (butler) DEEP else CUTE

    /** The person's choice in Settings. False keeps Blu's small, sweet voice. */
    @Volatile var butler = false
    private const val MAX_PCM = 2 * RATE * 30
    const val MAX_WIRE = MAX_PCM * 4L / 3 + 65536

    private fun style(words: String, indian: Boolean): String {
        if (butler)
            return "You are a composed, highly capable personal assistant with the manner of an English butler. " +
                "Use a deep, smooth, mature male voice and refined British pronunciation. Speak calmly and precisely " +
                "at a measured but efficient pace, with quiet confidence and a trace of dry warmth. Keep names and numbers clear."
        val accent = if (indian) "Indian English" else "American English"
        val tone =
            when {
                words.startsWith("Ha ha") || words.startsWith("Hee hee") ->
                    "A brief natural giggle, then finish with a soft smile."
                words.contains("getting angry") ->
                    "Playfully pretend to pout. Keep it gentle and amused."
                words.endsWith('?') -> "Friendly and curious, with a small lift on the question."
                words.endsWith('!') -> "Bright and upbeat, with a smile."
                else -> "Warm and conversational. Pause briefly between steps."
            }
        return "You are Blu, a tiny, cuddly cartoon companion. Use a small, high, sweet voice with a smile and a little bounce. " +
            "Speak fluent $accent at an easy, brisk pace, linking words naturally. Vary the melody gently. Keep names and numbers clear. $tone"
    }

    fun payload(provider: CloudVoice.Provider, words: String, indian: Boolean): JSONObject {
        require(words.length in 1..300 && words.isNotBlank())
        val direction = style(words, indian)
        if (provider == CloudVoice.Provider.OPENAI)
            return JSONObject()
                .put("model", "gpt-4o-mini-tts")
                .put("input", words)
                .put("instructions", direction)
                .put("voice", if (butler) "onyx" else "coral")
                .put("response_format", "pcm")

        val metadata = JSONObject().put("type", "speech_metadata").put("style", direction)
        val text =
            JSONObject()
                .put("type", "text")
                .put("text", words)
                .put("annotations", JSONArray().put(metadata))
        val input = JSONObject().put("type", "user_input").put("content", JSONArray().put(text))
        val format =
            JSONObject().put("type", "audio").put("mime_type", "audio/l16").put("sample_rate", RATE)
        val speakers = JSONArray().put(JSONObject().put("voice", VOICE))
        return JSONObject()
            .put("model", "gemini-3.8-flash-tts")
            .put("store", false)
            .put("input", JSONArray().put(input))
            .put("response_format", format)
            .put("generation_config", JSONObject().put("speech_config", speakers))
    }

    fun compatible(words: String, indian: Boolean): JSONObject {
        require(words.length in 1..300)
        val text = style(words, indian) + " Read just these words aloud. " + JSONObject.quote(words)
        val speech =
            JSONObject()
                .put(
                    "voiceConfig",
                    JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", VOICE)),
                )
        return JSONObject()
            .put(
                "contents",
                JSONArray()
                    .put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))),
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put("speechConfig", speech),
            )
    }

    private fun decodedAudio(response: JSONObject): ByteArray {
        check(response.optString("status", "completed") == "completed")
        response
            .optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optJSONObject("inlineData")
            ?.let { audio ->
                val mime = audio.getString("mimeType").lowercase()
                check(
                    mime.substringBefore(';') in setOf("audio/l16", "audio/pcm") &&
                        ("rate=" !in mime || "rate=24000" in mime)
                )
                return Base64.decode(audio.getString("data"), Base64.DEFAULT)
            }
        val steps =
            response.optJSONArray("steps")
                ?: JSONArray()
                    .put(
                        JSONObject()
                            .put("type", "model_output")
                            .put("content", response.getJSONArray("outputs"))
                    )
        for (i in steps.length() - 1 downTo 0) {
            val step = steps.optJSONObject(i) ?: continue
            if (step.optString("type") != "model_output") continue
            val parts = step.getJSONArray("content")
            for (j in parts.length() - 1 downTo 0) {
                val audio = parts.optJSONObject(j) ?: continue
                if (audio.optString("type") != "audio") continue
                check(
                    audio.optString("mime_type", "audio/l16").substringBefore(';').lowercase() in
                        setOf("audio/pcm", "audio/l16")
                )
                check(audio.optInt("sample_rate", RATE) == RATE)
                return Base64.decode(audio.getString("data"), Base64.DEFAULT)
            }
        }
        error("Missing speech audio")
    }

    fun samples(provider: CloudVoice.Provider, wire: ByteArray): FloatArray {
        val pcm =
            if (provider == CloudVoice.Provider.GEMINI)
                decodedAudio(JSONObject(wire.decodeToString()))
            else wire
        try {
            require(pcm.size in 2..MAX_PCM && pcm.size % 2 == 0)
            require(pcm.size < 4 || pcm.decodeToString(0, 4) != "RIFF")
            val data = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
            return FloatArray(pcm.size / 2) { data.short / 32768f }
        } finally {
            pcm.fill(0)
        }
    }
}
