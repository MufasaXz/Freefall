package dev.mufasaxz.skydive

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import com.k2fsa.sherpa.onnx.*
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/** Serialize native inference and release. Playback is interruptible even mid-sentence. */
class Replies(private val sky: Sky) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val initialized = kotlinx.coroutines.CompletableDeferred<Boolean>()
    private var queued: String? = null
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
                            val preferred =
                                if (sky.indianEnglish) "IN" else Locale.getDefault().country
                            val local =
                                voice.voices.orEmpty().filter {
                                    it.locale.language == "en" &&
                                        !it.isNetworkConnectionRequired &&
                                        "notInstalled" !in it.features.orEmpty()
                                }
                            val choice =
                                local.maxByOrNull {
                                    it.quality - it.latency / 4 +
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
                                voice.setSpeechRate(.97f)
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

    fun say(text: String) {
        if (closed || !sky.unlocked) return
        stop()
        if (!initialized.isCompleted) {
            queued = text
            return
        }
        guardedUntil = SystemClock.elapsedRealtime() + 650
        if (
            ready &&
                tts?.speak(text.take(1500), TextToSpeech.QUEUE_FLUSH, null, "skydive-$turn") ==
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
                                .take(1500)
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
                            val audio = engine.generate(line, 0, .97f)
                            if (id != turn || !sky.unlocked) break
                            check(audio.samples.isNotEmpty())
                            play(id, audio)
                        }
                    }
                    .isSuccess
            sky.mainExecutor.execute {
                if (id == turn) {
                    busy = false
                    guardedUntil = SystemClock.elapsedRealtime() + 250
                    if (!ok && ready && sky.unlocked)
                        tts?.speak(text.take(1500), TextToSpeech.QUEUE_FLUSH, null, "skydive")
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

    private fun play(id: Long, audio: GeneratedAudio) {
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
                        .setSampleRate(audio.sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(audio.samples.size * 4)
                .build()
        try {
            check(
                output.write(audio.samples, 0, audio.samples.size, AudioTrack.WRITE_BLOCKING) ==
                    audio.samples.size
            )
            synchronized(this) {
                if (id != turn || !sky.unlocked) return
                track = output
                output.play()
            }
            val deadline =
                SystemClock.elapsedRealtime() + 1000L * audio.samples.size / audio.sampleRate + 500
            while (
                id == turn &&
                    output.playbackHeadPosition < audio.samples.size &&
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
        busy = false
        tts?.stop()
        track?.pause()
        guardedUntil = 0
    }

    fun shutdown() {
        closed = true
        stop()
        tts?.shutdown()
        worker.execute { model?.release() }
        worker.shutdown()
    }
}
