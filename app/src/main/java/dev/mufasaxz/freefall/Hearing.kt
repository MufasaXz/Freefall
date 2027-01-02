package dev.mufasaxz.freefall

import android.content.Context
import java.io.File
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.json.JSONArray

/** What was said and the language it was said in. */
internal data class Heard(val words: String, val language: String) {
    /** Not English, so what an English model made of the same sound means nothing. */
    val foreign get() = language !in setOf("en", "hi") || Hearing.hindi(words)
}

/** Listens to one finished recording. Every call comes from the same thread. */
internal interface Ears {
    /** The most likely of [among] and how sure that is. Null without speech. */
    fun language(pcm: ShortArray, among: List<String>): Pair<String, Float>?

    fun words(pcm: ShortArray, language: String): String

    /** Loads what [language] needs. The first words then come without a delay. */
    fun wake(language: String) = Unit

    fun rest() = Unit
}

/** The recognizer on this phone. A language takes about 50 MB of memory while it is loaded. */
internal class PhoneEars(
    private val packs: VoicePacks,
    private val voice: () -> File,
    private val link: () -> Unit = { System.loadLibrary("freefall_audio") },
) : Ears {
    private var languages = 0L
    private val models = LinkedHashMap<SpeechPack, Long>()

    private val library by lazy { link() }

    private external fun load(model: String, voice: String): Long

    private external fun decode(model: Long, language: String, pcm: ShortArray, hints: String): ByteArray?

    private external fun free(model: Long)

    private external fun loadLanguages(model: String, voice: String): Long

    private external fun language(model: Long, pcm: ShortArray, among: String): ByteArray?

    private external fun freeLanguages(model: Long)

    private fun model(language: String): Long {
        val pack = SpeechPacks.all.firstOrNull { language in it.languages && packs.installed(it) } ?: error("$language is not installed")
        models.remove(pack)?.let { models[pack] = it; return it }
        // Two languages at a time are enough, also for someone who mixes them.
        library
        while (models.size >= 2) models.keys.first().let { free(requireNotNull(models.remove(it))) }
        return load(packs.file(pack).path, voice().path).also {
            check(it != 0L)
            models[pack] = it
        }
    }

    override fun wake(language: String) {
        model(language)
    }

    override fun language(pcm: ShortArray, among: List<String>): Pair<String, Float>? {
        library
        if (languages == 0L) languages = loadLanguages(packs.file(SpeechPacks.LANGUAGE).path, voice().path)
        check(languages != 0L)
        val found = language(languages, pcm, among.joinToString(","))?.decodeToString()?.split(' ') ?: return null
        return if (found.size == 2) found[0] to (found[1].toFloatOrNull() ?: 0f) else null
    }

    override fun words(pcm: ShortArray, language: String) =
        join(decode(model(language), language, pcm, HINTS)?.decodeToString().orEmpty())

    override fun rest() {
        models.values.forEach(::free)
        models.clear()
        if (languages != 0L) freeLanguages(languages)
        languages = 0L
    }

    companion object {
        /** Names that a recognizer can't know. They only win when they sound like what was said. */
        const val HINTS =
            "Hey Blu, Hey Ultron, Freefall, WhatsApp, Telegram, Instagram, YouTube, Spotify, Amazon, Flipkart, PhonePe, Google Pay, Gmail, Google Maps, Chrome, Play Store, Settings, cart, wishlist, checkout, alarm, torch, selfie, screenshot, calculator, earphones, earbuds, headphones, charger, petrol pump"

        /** One JSON list of words per line. A joined word belongs to the one before it. */
        fun join(lines: String) = buildString {
            for (line in lines.lineSequence()) {
                val words = if (line.startsWith("[")) JSONArray(line) else continue
                for (i in 0 until words.length()) {
                    val word = words.getJSONObject(i)
                    if (isNotEmpty() && !word.optBoolean("join")) append(' ')
                    append(word.getString("text"))
                }
            }
        }.trim()
    }
}

/**
 * Speech to text on this phone, in the languages someone speaks. It needs no connection, and nothing
 * that is heard leaves the phone.
 */
internal class Hearing(
    private val ears: Ears,
    private val spoken: () -> List<String>,
    private val installed: (List<String>) -> Boolean,
) {
    private val thread = ScheduledThreadPoolExecutor(1) { Thread(it, "Hearing").apply { isDaemon = true } }.apply { removeOnCancelPolicy = true }
    private val here = thread.asCoroutineDispatcher()
    private var sleep: ScheduledFuture<*>? = null
    @Volatile private var broken = false

    val ready get() = !broken && installed(spoken())

    /** Loads the model while someone starts to speak. */
    fun wake() {
        if (ready) thread.execute { attempt { ears.wake(first(spoken())) } }
    }

    /** Frees the memory now. The next sentence loads the models again. */
    fun rest() = thread.execute { attempt { ears.rest() } }

    suspend fun words(pcm: ShortArray): Heard? {
        if (pcm.size < 4800 || !ready) return null
        val clip = SpeechClip.prepare(pcm)
        try {
            return withContext(here) { attempt { hear(clip, spoken()) } }?.takeIf { it.words.any(Char::isLetterOrDigit) }
        } finally {
            if (clip !== pcm) clip.fill(0)
        }
    }

    private fun <T> attempt(work: () -> T): T? =
        try {
            work()
        } catch (_: LinkageError) {
            broken = true
            null
        } catch (_: Exception) {
            null
        } finally {
            sleep?.cancel(false)
            sleep = thread.schedule({ runCatching { ears.rest() } }, REST, TimeUnit.SECONDS)
        }

    private fun hear(clip: ShortArray, spoken: List<String>): Heard {
        val guess = if (spoken.size > 1) ears.language(clip, spoken) else null
        val sure = guess != null && guess.second >= SURE
        val best = if (sure) requireNotNull(guess).first else first(spoken, guess?.first)
        val heard = Heard(tidy(ears.words(clip, best)), best)
        // A few short words can belong to any language. The one that makes a request out of them is right.
        if (sure || spoken.size < 2 || understood(heard.words)) return heard
        // The Hindi model keeps English words in English letters. Hindi letters mean that it was Hindi.
        if (best == "hi" && spoken.all { it == "hi" || it == "en" } && hindi(heard.words)) return heard
        val next = guess?.first?.takeIf { it != best } ?: spoken.first { it != best }
        val other = Heard(tidy(ears.words(clip, next)), next)
        // The Hindi model follows short English requests. Longer English belongs to the English model.
        val english = best == "hi" && next == "en" && guess?.first == "en" && !hindi(heard.words) && other.words.isNotBlank()
        return if (english || understood(other.words) || heard.words.isBlank()) other else heard
    }

    companion object {
        private const val REST = 60L
        private const val SURE = .8f

        /** The Hindi model also follows English and sentences that mix both. */
        private fun first(spoken: List<String>, guess: String? = null) =
            "hi".takeIf { it in spoken && (guess == null || guess == "hi" || guess == "en") } ?: guess ?: spoken.first()

        private val name = Regex("""^(?:(?:हे|है|हेय|ए|अरे|ओके|हाय|हेलो|हैलो)[, ]+(?:ब्लू|ब्लु|ब्रू|blu|blue)|(?:हि|हे)(?:ब्लू|ब्लु|बलू))(?=[ ,.!?।]|$)""", RegexOption.IGNORE_CASE)

        fun hindi(words: String) = words.any { it in '\u0900'..'\u097f' && it != '।' }

        /** The models write this name as it sounds: “HatsApp खोलो”, “Open what’s app?” */
        private val whatsApp = Regex("""\b(?:h|w|wh)at['’]?s[ -]?app\b""", RegexOption.IGNORE_CASE)

        /** A quick खोलो after an app loses its end. “WhatsApp को” alone is no sentence, so nothing else can be meant. */
        private val opened =
            Regex("""^((?:Hey Blu[,.!]? )?(?:WhatsApp|Telegram|Instagram|YouTube|Spotify|Amazon|Flipkart|PhonePe|Google Pay|Gmail|Google Maps|Chrome|Play Store|Settings|Calculator|Camera|Gallery|कैमरा|गैलरी)) (?:को|खो|खोल)[.।!]?$""", RegexOption.IGNORE_CASE)

        private val brightness = Regex("""\b(?:wr|br)ite?ness(?= (?:बढ़|कम|ज़्यादा|फुल|full))""", RegexOption.IGNORE_CASE)

        fun tidy(words: String) =
            words.trim().replaceFirst(name, "Hey Blu").replace(whatsApp, "WhatsApp").replace(opened, "$1 खोलो.").replace(brightness, "Brightness").take(1500)

        fun understood(words: String): Boolean {
            if (words.isBlank()) return false
            val said = Commands.request(words)
            return QuickEnd.wait(said) != null || said != words && HindiRequest.parse(words) != null || Requests.parse(said) != null ||
                ClickTask.parse(said) != null || Here.parse(said, true) { false } != null || Nearby.parse(said, false) != null || PlaceQuestion.parse(said, false) != null
        }

        fun open(context: Context, spoken: () -> List<String>): Hearing {
            val packs = VoicePacks(context.filesDir)
            // The app already has this file for its microphone. The recognizer reads it from a path.
            val voice = {
                File(context.filesDir, "hearing/voice.onnx").also { file ->
                    val size = context.assets.openFd("silero_vad.onnx").use { it.length }
                    if (file.length() != size) context.assets.open("silero_vad.onnx").use { input -> file.outputStream().use(input::copyTo) }
                }
            }
            return Hearing(PhoneEars(packs, voice), spoken, packs::heard)
        }
    }
}

/** Local utterance buffer. Only a separately bounded, confirmed command may leave the phone. */
class UtteranceBuffer {
    private val data = ShortArray(16000 * 16)
    private var cursor = 0
    private var used = 0
    val size
        get() = used

    fun add(frame: ShortArray, n: Int) {
        val first = minOf(n, data.size - cursor)
        frame.copyInto(data, cursor, 0, first)
        if (n > first) frame.copyInto(data, 0, first, n)
        used = minOf(data.size, used + n)
        cursor = (cursor + n) % data.size
    }

    // Only recover an empty first pass during an already confirmed listening window.
    fun hasSpeech(): Boolean {
        if (used < 4800) return false
        var loud = 0
        var low = Long.MAX_VALUE
        var high = 0L
        for (start in 0..used - 320 step 320) {
            var energy = 0L
            for (i in start until start + 320) energy += data[i] * data[i]
            if (energy > 320L * 115 * 115) loud++
            low = minOf(low, energy)
            high = maxOf(high, energy)
        }
        return loud >= 9 && high > low * 6
    }

    fun copy(): ShortArray {
        val result = ShortArray(used)
        if (used == data.size) data.copyInto(result, 0, cursor)
        data.copyInto(result, used - cursor, 0, cursor)
        return result
    }

    fun clear() {
        data.fill(0, 0, used)
        cursor = 0
        used = 0
    }
}

/** 20 ms energy windows at 16 kHz. Keep a short margin for quiet consonants. */
internal object SpeechClip {
    private const val WINDOW = 320

    fun prepare(pcm: ShortArray): ShortArray {
        if (pcm.size < 4800) return pcm
        var peak = 0
        var first = pcm.size
        var last = 0
        for (start in pcm.indices step WINDOW) {
            val end = minOf(start + WINDOW, pcm.size)
            var energy = 0L
            for (i in start until end) {
                val v = pcm[i].toInt()
                peak = maxOf(peak, kotlin.math.abs(v))
                energy += v * v
            }
            if (energy > (end - start) * 75L * 75) {
                first = minOf(first, start)
                last = end
            }
        }
        if (first >= last || peak < 240) return pcm
        val from = (first - 4800).coerceAtLeast(0)
        val end = (last + 7200).coerceAtMost(pcm.size)
        val data =
            if (end - from >= 4800 && end - from < pcm.size - 8000) pcm.copyOfRange(from, end)
            else pcm
        if (peak < 6200) {
            val gain = minOf(4f, 9500f / peak)
            for (i in data.indices) data[i] = (data[i] * gain).toInt().toShort()
        }
        return data
    }
}
