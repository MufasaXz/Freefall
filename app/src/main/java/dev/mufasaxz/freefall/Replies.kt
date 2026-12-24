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
                            val preferred = if (sky.indianEnglish) "IN" else "US"
                            val local =
                                voice.voices.orEmpty().filter {
                                    it.locale.language == "en" &&
                                        !it.isNetworkConnectionRequired &&
                                        "notInstalled" !in it.features.orEmpty()
                                }
                            val choice =
                                local.maxByOrNull {
                                    it.quality - it.latency / 4 +
                                        (if (light.containsMatchIn(it.name)) 150 else 0) +
                                        if (it.locale.country == preferred) 1000
                                        else if (it.locale.country == "US") 400 else 0
                                }
                            if (choice != null) {
                                voice.setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                        .build()
                                )
                                ready = voice.setVoice(choice) == TextToSpeech.SUCCESS
                            }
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
    fun say(text: String, allowCloud: Boolean = false) {
        if (closed || !sky.unlocked) return
        stop()
        val words = text.trim().take(1500)
        if (words.isEmpty()) return
        if (
            Build.VERSION.SDK_INT < 31 ||
                !allowCloud ||
                !CloudVoice.enabled ||
                !ReplyTone.eligible(words)
        )
            return local(words)
        val id = turn
        val client = CloudVoice()
        val indian = sky.indianEnglish
        speech = client
        busy = true
        worker.execute {
            if (id != turn) return@execute
            val played =
                runCatching {
                        check(sky.unlocked)
                        val samples = client.synthesize(words, indian)
                        try {
                            if (id == turn && client.validRecording() && sky.unlocked)
                                play(id, samples, (CloudVoice.SPEECH_RATE_HZ * TINY).toInt(), client)
                        } finally {
                            samples.fill(0f)
                        }
                    }
                    .isSuccess
            sky.mainExecutor.execute {
                if (turn == id && speech === client) {
                    speech = null
                    busy = false
                    guardedUntil = SystemClock.elapsedRealtime() + 250
                    if (!played && sky.unlocked && !closed && client.validRecording()) local(words)
                }
            }
        }
    }

    private fun local(text: String) {
        if (!initialized.isCompleted) {
            queued = text
            return
        }
        val tone = ReplyTone.of(text)
        guardedUntil = SystemClock.elapsedRealtime() + 650
        if (ready) {
            tts?.setSpeechRate(tone.rate)
            tts?.setPitch(tone.pitch)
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
                            val audio = engine.generate(line, 0, ReplyTone.of(line).rate / SMALL)
                            if (id != turn || !sky.unlocked) break
                            check(audio.samples.isNotEmpty())
                            play(id, audio.samples, (audio.sampleRate * SMALL).toInt())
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

    private fun play(id: Long, samples: FloatArray, sampleRate: Int, provider: CloudVoice? = null) {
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
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 4)
                .build()
        try {
            check(output.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING) == samples.size)
            synchronized(this) {
                if (id != turn || !sky.unlocked || provider?.validRecording() == false) return
                track = output
                output.play()
            }
            val deadline = SystemClock.elapsedRealtime() + 1000L * samples.size / sampleRate + 500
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
        // Playing slightly fast raises the pitch, which makes the speaker sound smaller.
        const val TINY = 1.07f
        const val SMALL = 1.18f
    }

    fun shutdown() {
        closed = true
        stop()
        tts?.shutdown()
        worker.execute { model?.release() }
        worker.shutdown()
    }
}

/** Blu speaks above a normal voice. Questions and cheers lift further, and a pout dips. */
internal enum class ReplyTone(val rate: Float, val pitch: Float) {
    SPEAK(1.06f, 1.28f),
    GIGGLE(1.12f, 1.45f),
    POUT(1.02f, 1.14f),
    ASK(1.04f, 1.36f),
    CHEER(1.09f, 1.38f),
    CAREFUL(1.0f, 1.22f);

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
