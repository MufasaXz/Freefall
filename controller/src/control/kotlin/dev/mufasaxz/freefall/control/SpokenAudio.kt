package dev.mufasaxz.freefall.control

import android.util.Base64
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject

/** Both providers are asked for mono signed 16-bit little-endian samples, never a media file. */
internal object SpokenAudio {
    const val RATE = 24000

    /** Who speaks. Each has a matching Gemini voice, OpenAI voice and manner. */
    enum class Character(val id: String, val gemini: String, val openAI: String, val manner: String) {
        CUTE(
            "cute",
            "Leda",
            "coral",
            "You are Blu, a tiny, cuddly cartoon companion. Use a very small, high, soft, sweet, girlish voice, like a happy little cloud. Keep the vowels round, smile as you talk and add a little bounce.",
        ),
        ULTRON(
            "ultron",
            "Rasalgethi",
            "onyx",
            "You are Ultron, a vast and patient machine intelligence who serves this person. " +
                "Use a very deep, resonant, mature male voice with an American accent. Speak slowly and evenly, with cold confidence " +
                "and dry amusement. This is an original character: don't imitate any actor.",
        );

        companion object {
            fun of(id: String?) = entries.firstOrNull { it.id == id } ?: CUTE
        }
    }

    /** The person’s choice in Settings. */
    @Volatile var character = Character.CUTE

    private val devanagari = Regex("""\p{IsDevanagari}""")

    /** Tried in this order. Each has its own daily allowance, which is small on free keys. */
    val geminiModels = listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts")
    private const val MAX_PCM = 2 * RATE * 30
    const val MAX_WIRE = MAX_PCM * 4L / 3 + 65536

    /** How this particular line should feel. */
    private fun expression(words: String): String {
        val calm = character == Character.ULTRON
        return when {
            words.startsWith("Ha ha") || words.startsWith("Hee hee") ->
                if (calm) "Give a brief, low chuckle, then recover your composure."
                else "A brief natural giggle, then finish with a soft smile."
            words.contains("getting angry") ->
                if (calm) "Mock menace, quietly amused."
                else "Playfully pretend to pout. Keep it gentle and amused."
            Regex("""(?i)^(?:sorry|i couldn.t|i didn.t|i can.t|no .+ found)""").containsMatchIn(words) ->
                if (calm) "Courteous and unruffled, with a trace of regret."
                else "A little sheepish and apologetic, but hopeful."
            words.endsWith('?') ->
                if (calm) "Quietly attentive, with a slight lift on the question."
                else "Friendly and curious, with a small lift on the question."
            Regex("""(?i)^(?:sent|done|saved|shared|found|opened|ready|all set)""").containsMatchIn(words) ->
                if (calm) "Quietly satisfied with a job well done."
                else "Proud and delighted, like finishing a little mission."
            words.endsWith('!') ->
                if (calm) "Warm, with restrained enthusiasm." else "Bright and upbeat, with a smile."
            else ->
                if (calm) "Calm and assured. Pause briefly between steps."
                else "Warm and conversational. Pause briefly between steps."
        }
    }

    private fun style(words: String, indian: Boolean): String {
        if (devanagari.containsMatchIn(words)) {
            val manner =
                when (character) {
                    Character.ULTRON ->
                        "You are a vast, patient machine intelligence. Use a very deep, resonant, mature male voice, slow and even, with cold confidence and dry amusement. Don't imitate any actor."
                    else -> character.manner
                }
            return "$manner Speak fluent, natural Hindi with native pronunciation at ${if (character == Character.ULTRON) "a measured" else "an easy"}, clear pace, never robotic. " +
                "Say English names the way Hindi speakers do. ${expression(words)}"
        }
        val accent =
            when {
                character == Character.ULTRON -> ""
                indian -> "Speak fluent Indian English. "
                else -> "Speak fluent American English. "
            }
        return character.manner +
            " ${accent}Use ${if (character == Character.ULTRON) "a slow, measured" else "an easy, medium"} pace that stays the same from the first word to the last, linking words naturally, never robotic. " +
            "Vary the melody. Keep names and numbers clear. ${expression(words)}"
    }

    fun payload(
        provider: CloudVoice.Provider,
        words: String,
        indian: Boolean,
        model: String = geminiModels.first(),
    ): JSONObject {
        require(words.length in 1..300 && words.isNotBlank())
        val direction = style(words, indian)
        if (provider == CloudVoice.Provider.OPENAI)
            return JSONObject()
                .put("model", "gpt-4o-mini-tts")
                .put("input", words)
                .put("instructions", direction)
                .put("voice", character.openAI)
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
        val speakers = JSONArray().put(JSONObject().put("voice", character.gemini))
        return JSONObject()
            .put("model", model)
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
                    JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", character.gemini)),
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
