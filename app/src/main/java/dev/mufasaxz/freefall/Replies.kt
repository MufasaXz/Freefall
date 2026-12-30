package dev.mufasaxz.freefall

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import com.k2fsa.sherpa.onnx.*
import dev.mufasaxz.freefall.control.CloudVoice
import java.io.File
import java.util.concurrent.Executors

/** Serialize native inference and release. Playback is interruptible even mid-sentence. */
class Replies(private val sky: Sky) {
    // Google's lighter English voices. A raised pitch suits them better than the deep ones.
    private val light = Regex("en-us-x-(?:tpf|sfg|iob|iog|tpc)|en-in-x-(?:ena|enc|ahp)|female")
    private var tts: TextToSpeech? = null
    private var ready = false
    private val initialized = kotlinx.coroutines.CompletableDeferred<Boolean>()
    private var queued: String? = null
    private var speech: CloudVoice? = null
    private var closed = false
    private val worker = Executors.newSingleThreadExecutor()
    private var model: OfflineTts? = null
    @Volatile private var turn = 0L
    @Volatile private var busy = false
    private var track: AudioTrack? = null
    private var guardedUntil = 0L
    val speaking
        get() = SystemClock.elapsedRealtime() < guardedUntil || tts?.isSpeaking == true || busy

    private val deep = Regex("en-(?:us-x-(?:iol|iom|tpd)|in-x-(?:end|ene))")
    private var worn: Pair<String, Boolean>? = null
    private val cache = SpokenCache()

    /** Picks the installed voice that suits the chosen character. */
    private fun dress(voice: TextToSpeech): Boolean {
        val ultron = sky.ultron
        if (sky.hindi) dressHindi(voice)
        val preferred = if (ultron) "US" else if (sky.indianEnglish) "IN" else "US"
        val local =
            voice.voices.orEmpty().filter {
                it.locale.language == "en" &&
                    !it.isNetworkConnectionRequired &&
                    "notInstalled" !in it.features.orEmpty()
            }
        val choice =
            local.maxByOrNull {
                it.quality - it.latency / 4 +
                    (when {
                        !ultron -> if (light.containsMatchIn(it.name)) 150 else 0
                        deep.containsMatchIn(it.name) -> 1500
                        else -> 0
                    }) +
                    if (it.locale.country == preferred) 1000
                    else if (it.locale.country == "US") 400 else 0
            } ?: return false
        voice.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        worn = sky.voice to sky.indianEnglish
        return voice.setVoice(choice) == TextToSpeech.SUCCESS
    }

    private var hindiVoice: android.speech.tts.Voice? = null

    private fun dressHindi(voice: TextToSpeech) {
        val low = Regex("hi-in-x-(?:hid|hie)")
        hindiVoice =
            voice.voices
                .orEmpty()
                .filter {
                    it.locale.language == "hi" &&
                        !it.isNetworkConnectionRequired &&
                        "notInstalled" !in it.features.orEmpty()
                }
                .maxByOrNull { it.quality + if (low.containsMatchIn(it.name) == (sky.voice != "cute")) 1000 else 0 }
    }

    /** The phone’s own Hindi voice. False when it has none. */
    private fun localHindi(text: String): Boolean {
        val voice = tts ?: return false
        if (!ready) return false
        if (hindiVoice == null) dressHindi(voice)
        val chosen = hindiVoice ?: return false
        if (voice.setVoice(chosen) != TextToSpeech.SUCCESS) return false
        // Put the usual voice back before the next English line.
        worn = null
        voice.setSpeechRate(1f)
        voice.setPitch(if (sky.ultron) .8f else 1.4f)
        if (sky.ultron) return forged(text)
        guardedUntil = SystemClock.elapsedRealtime() + 650
        return voice.speak(text, TextToSpeech.QUEUE_FLUSH, null, "freefall-$turn") == TextToSpeech.SUCCESS
    }

    fun start(google: Boolean = true) {

        val engine = if (google) "com.google.android.tts" else null
        tts =
            TextToSpeech(
                sky,
                { result ->
                    sky.mainExecutor.execute {
                        if (closed) return@execute
                        val voice = tts
                        if (result == TextToSpeech.SUCCESS && voice != null) {
                            ready = dress(voice)
                        }
                        if (!ready && google) {
                            voice?.shutdown()
                            start(false)
                        } else {
                            initialized.complete(ready)
                            queued?.let { say(it) }
                        }
                    }
                },
                engine,
            )
    }

    /** Only app guidance and model answers can opt in. Private readouts stay local. */
    fun say(text: String, allowCloud: Boolean = false, phrase: String? = null) {
        if (closed || !sky.unlocked) return
        stop()
        val words = sky.inLanguage(text.trim()).take(1500)
        if (words.isEmpty()) return
        if (
            phrase != null &&
                Build.VERSION.SDK_INT >= 31 &&
                CloudVoice.enabled &&
                Phrasing.wanted(phrase)
        )
            return phrased(phrase, words)
        ready(words, allowCloud)
    }

    /** Ask the model first. Everything Blu needed to do has already happened by now. */
    private fun phrased(line: String, backup: String) {
        val id = turn
        val hindi = sky.hindi
        val voice = sky.voice
        val client = CloudVoice()
        speech = client
        busy = true
        worker.execute {
            if (id != turn) return@execute
            val live = Phrasing.live(client, line, hindi, voice)
            sky.mainExecutor.execute {
                if (id != turn || closed || !sky.unlocked) return@execute
                busy = false
                speech = null
                if (live == null) ready(backup, false)
                else {
                    if (sky.status == backup) sky.show(live)
                    ready(live, true)
                }
            }
        }
    }

    private fun ready(words: String, allowCloud: Boolean) {
        if (Recordings.has(sky, sky.voice, words)) return recorded(words, allowCloud)
        fresh(words, allowCloud)
    }

    private fun recorded(words: String, allowCloud: Boolean) {
        val id = turn
        val voice = sky.voice
        busy = true
        worker.execute {
            if (id != turn) return@execute
            val played =
                runCatching {
                        val (samples, rate) = requireNotNull(Recordings.read(sky, voice, words))
                        if (id == turn && sky.unlocked) play(id, samples, rate, words, speed = 1f)
                    }
                    .isSuccess
            sky.mainExecutor.execute {
                if (id == turn) {
                    busy = false
                    guardedUntil = SystemClock.elapsedRealtime() + 250
                    if (!played && sky.unlocked && !closed) fresh(words, allowCloud)
                }
            }
        }
    }

    /**
     * An answer from a live conversation, spoken in Blu’s own voice. [instead] is used when that voice
     * can’t be reached or keeps the person waiting.
     */
    internal fun answer(text: String, instead: () -> Unit) {
        if (closed || !sky.unlocked) return
        stop()
        val words = text.trim().take(1500)
        if (words.isEmpty()) return
        if (Recordings.has(sky, sky.voice, words)) return recorded(words, true)
        fresh(words, true, instead)
        val id = turn
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (id == turn && busy && track == null) {
                stop()
                instead()
            }
        }, PATIENCE)
    }

    private fun fresh(words: String, allowCloud: Boolean, otherwise: () -> Unit = { local(words) }) {
        if (
            Build.VERSION.SDK_INT < 31 ||
                !allowCloud ||
                !CloudVoice.enabled ||
                !ReplyTone.eligible(words)
        )
            return otherwise()
        val id = turn
        val client = CloudVoice()
        val voice = sky.voice
        speech = client
        busy = true
        worker.execute {
            if (id != turn) return@execute
            val played =
                runCatching {
                        check(sky.unlocked)
                        val key = "$voice|$words"
                        val samples = cache[key] ?: client.synthesize(words).also { cache[key] = it }
                        run {
                            if (id == turn && client.validRecording() && sky.unlocked) {
                                val rate = CloudVoice.SPEECH_RATE_HZ
                                val ultron = voice == Persona.ULTRON.id
                                val speed = Pace.steady(words, samples, rate, if (ultron) Pace.ULTRON_FILM else Pace.BLU_FILM)
                                val film = StudioVoice.apply(samples, rate, if (ultron) StudioVoice.room(sky) else null)
                                play(id, film, StudioVoice.RATE, words, client, speed)
                            }
                        }
                    }
                    .isSuccess
            sky.mainExecutor.execute {
                if (turn == id && speech === client) {
                    speech = null
                    busy = false
                    guardedUntil = SystemClock.elapsedRealtime() + 250
                    if (!played && sky.unlocked && !closed && client.validRecording()) otherwise()
                }
            }
        }
    }

    /**
     * Android's speech engine plays its own sound, so Ultron's lines are written to a private file
     * first, given the metal effect and deleted. One sentence at a time keeps the wait short.
     */
    private fun forged(text: String): Boolean {
        val voice = tts ?: return false
        val id = turn
        val parts = text.split(Regex("(?<=[.!?।])\\s+")).filter { it.any(Char::isLetterOrDigit) }
        if (parts.isEmpty()) return false
        val files = parts.indices.associate { "metal-$id-$it" to File(sky.cacheDir, "metal-$id-$it.wav") }
        val last = files.keys.last()
        busy = true
        fun finish(name: String) {
            files[name]?.delete()
            if (name == last) sky.mainExecutor.execute {
                if (id == turn) {
                    busy = false
                    guardedUntil = SystemClock.elapsedRealtime() + 250
                }
            }
        }
        voice.setOnUtteranceProgressListener(
            object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(name: String) = Unit

                override fun onDone(name: String) {
                    val file = files[name] ?: return
                    if (closed) return finish(name)
                    worker.execute {
                        runCatching {
                            if (id == turn && sky.unlocked) {
                                val (samples, rate) = MetalVoice.read(file)
                                play(id, samples, rate, parts[files.keys.indexOf(name)])
                            }
                        }
                        finish(name)
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(name: String) = finish(name)

                override fun onStop(name: String, interrupted: Boolean) = finish(name)
            }
        )
        parts.forEachIndexed { i, part ->
            val name = "metal-$id-$i"
            if (voice.synthesizeToFile(part, null, files.getValue(name), name) != TextToSpeech.SUCCESS) {
                voice.stop()
                files.values.forEach(File::delete)
                busy = false
                return false
            }
        }
        return true
    }

    private fun local(text: String) {
        if (!initialized.isCompleted) {
            queued = text
            return
        }
        // An English voice cannot read Hindi, and staying silent is better than noise.
        if (Hindi.isHindi(text)) {
            if (!localHindi(text) && sky.hindi)
                sky.show("Add Hindi in Android’s text-to-speech settings to hear this.")
            return
        }
        val ultron = sky.ultron
        val tone = ReplyTone.of(text)
        // The voice can change in Settings while this speaker is alive.
        if (ready && worn != (sky.voice to sky.indianEnglish)) tts?.let { ready = dress(it) }
        val small = if (ultron) LOW else SMALL
        guardedUntil = SystemClock.elapsedRealtime() + 650
        if (ready) {
            tts?.setSpeechRate(if (ultron) .94f else tone.rate)
            tts?.setPitch(if (ultron) .8f else tone.pitch)
            if (ultron && forged(text)) return
        }
        if (
            ready &&
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "freefall-$turn") ==
                    TextToSpeech.SUCCESS
        )
            return
        val id = turn
        busy = true
        worker.execute {
            if (id != turn) return@execute
            val ok =
                runCatching {
                        val engine = model ?: prepare()
                        // Keep interruptions responsive and bound peak memory for long screen
                        // reads.
                        val chunks =
                            text
                                .replace("…", ".")
                                .replace(" · ", ", ")
                                .split(Regex("(?<=[.!?]) +"))
                                .flatMap { phrase ->
                                    val pieces = mutableListOf<String>()
                                    var rest = phrase.trim()
                                    while (rest.length > 210) {
                                        val pos =
                                            rest.lastIndexOf(' ', 210).takeIf { it > 0 } ?: 210
                                        pieces += rest.take(pos)
                                        rest = rest.drop(pos).trimStart()
                                    }
                                    pieces + rest
                                }
                        for (line in chunks) {
                            if (id != turn || !sky.unlocked) break
                            if (line.none { it.isLetterOrDigit() }) continue
                            val audio = engine.generate(line, 0, 1f / small)
                            if (id != turn || !sky.unlocked) break
                            check(audio.samples.isNotEmpty())
                            play(id, audio.samples, (audio.sampleRate * small).toInt(), line)
                        }
                    }
                    .isSuccess
            sky.mainExecutor.execute {
                if (id == turn) {
                    busy = false
                    guardedUntil = SystemClock.elapsedRealtime() + 250
                    if (!ok && ready && sky.unlocked)
                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "freefall")
                }
            }
        }
    }

    suspend fun hasSystemVoice(): Boolean =
        kotlinx.coroutines.withTimeoutOrNull(700L) { initialized.await() } == true

    private fun prepare(): OfflineTts {
        val dir = File(sky.filesDir, "lj-medium-1")
        check(File(dir, "ready").exists())
        val config =
            OfflineTtsConfig().apply {
                model.numThreads = 2
                model.vits.model = "$dir/en_US-ljspeech-medium.onnx"
                model.vits.tokens = "$dir/tokens.txt"
                model.vits.dataDir = "$dir/espeak-ng-data"
            }
        return OfflineTts(null, config).also { model = it }
    }

    /**
     * A [speed] means that [voice] already sounds as it should. Without one it comes from the phone’s
     * own speech engine, which needs help to sound like Blu or Ultron.
     */
    private fun play(id: Long, voice: FloatArray, sampleRate: Int, words: String, provider: CloudVoice? = null, speed: Float? = null) {
        val pace = speed ?: Pace.speed(words, voice, sampleRate, if (sky.ultron) Pace.ULTRON else Pace.BLU)
        val pitch = if (speed != null || sky.ultron) 1f else CUTE
        val shaped = if (speed == null && sky.ultron) MetalVoice.apply(voice, sampleRate) else voice
        val samples = ShortArray(shaped.size) { (shaped[it].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
        val output =
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
        try {
            check(output.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING) == samples.size)
            // Changes the speed without changing the pitch, and lifts the phone’s own voice a little for Blu.
            if (pace != 1f || pitch != 1f)
                runCatching { output.playbackParams = android.media.PlaybackParams().setSpeed(pace).setPitch(pitch) }
            synchronized(this) {
                if (id != turn || !sky.unlocked || provider?.validRecording() == false) return
                track = output
                output.play()
            }
            val deadline = SystemClock.elapsedRealtime() + (1000L * samples.size / sampleRate / minOf(pace, 1f)).toLong() + 500
            while (
                id == turn &&
                    provider?.validRecording() != false &&
                    output.playbackHeadPosition < samples.size &&
                    SystemClock.elapsedRealtime() < deadline
            ) Thread.sleep(20)
        } finally {
            synchronized(this) {
                track = null
                output.release()
            }
        }
    }

    @Synchronized
    fun stop() {
        queued = null
        turn++
        speech?.cancel()
        speech = null
        busy = false
        tts?.stop()
        track?.pause()
        guardedUntil = 0
    }

    private companion object {
        const val PATIENCE = 4500L
        // Playing slightly fast raises the pitch, which makes the speaker sound smaller.
        const val CUTE = 1.07f
        const val SMALL = 1.18f
        // Playing slowly has the opposite effect, for Ultron.
        const val LOW = .84f
    }

    fun shutdown() {
        closed = true
        cache.clear()
        stop()
        tts?.shutdown()
        worker.execute { model?.release() }
        worker.shutdown()
    }
}

/** Blu speaks above a normal voice. Questions and cheers lift further, and a pout dips. */
internal enum class ReplyTone(val rate: Float, val pitch: Float) {
    SPEAK(1.02f, 1.4f),
    GIGGLE(1.05f, 1.52f),
    POUT(1f, 1.28f),
    ASK(1.02f, 1.46f),
    CHEER(1.04f, 1.48f),
    CAREFUL(.98f, 1.34f);

    companion object {
        private val privateText =
            Regex(
                """(?i)\b(?:otp|pin|passcode|password|secret|token|verification|account|api key)\b|https?://|@|\d{5,}|[<>]"""
            )

        fun eligible(text: String) =
            text.length in 1..300 && text.isNotBlank() && !privateText.containsMatchIn(text)

        fun of(text: String): ReplyTone =
            when {
                text == "Now I’m getting angry!" -> POUT
                text.startsWith("Ha ha") ||
                    text.startsWith("Hee hee") ||
                    text.endsWith("tickles!") -> GIGGLE
                text.count(Char::isDigit) >= 4 -> CAREFUL
                text.endsWith('?') -> ASK
                text.endsWith('!') -> CHEER
                else -> SPEAK
            }
    }
}
