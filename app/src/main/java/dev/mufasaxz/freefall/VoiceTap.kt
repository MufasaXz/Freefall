package dev.mufasaxz.freefall

import android.Manifest
import android.content.pm.PackageManager
import android.media.*
import dev.mufasaxz.freefall.control.CloudVoice
import kotlin.math.sqrt
import kotlinx.coroutines.*

/** Only an explicit microphone tap reaches this recorder. Wake audio stays local. */
internal class VoiceTap(
    private val sky: Sky,
    private val listener: dev.mufasaxz.freefall.control.BluControl.TapListener? = null,
    private val hearing: ((String) -> Unit)? = null,
    private val done: (String?, String) -> Unit,
) {
    var transcribing = false
        private set

    private val focus =
        dev.mufasaxz.freefall.control.SpeechFocus(sky) {
            stop()
            done(null, "Listening stopped because another app needs the microphone.")
        }
    private val client = VoiceRoute(sky)
    private var job: Job? = null

    @Volatile private var finishing = false

    /** Sends what has been said so far without waiting for a pause. */
    fun finish() {
        finishing = true
    }

    private val early = HeadStart()
    @Volatile private var live: dev.mufasaxz.freefall.control.LiveHearing? = null

    fun stop() {
        early.drop()
        client.cancel()
        job?.cancel()
        sky.level = 0f
    }

    fun start() {
        CloudVoice.microphone(this, true)
        job =
            CoroutineScope(Dispatchers.Main.immediate).launch {
                var clip: ShortArray? = null
                var words: String? = null
                var detail = ""
                try {
                    focus.acquire()
                    client.warm()
                    live = client.listen()
                    if (sky.session?.listening == true) delay(90)
                    val audio =
                        withContext(Dispatchers.IO) {
                            val raw = record()
                            SpeechClip.prepare(raw).also {
                                if (it !== raw) raw.fill(0)
                                clip = it
                            }
                        }
                    focus.close()
                    check(sky.unlocked && client.validRecording())
                    transcribing = true
                    listener?.processing() ?: sky.show("Understanding…")
                    words =
                        try {
                            withContext(Dispatchers.IO) {
                                early.result() ?: client.transcribe(audio, sky.indianEnglish, live)
                            }
                        } catch (e: Exception) {
                            ensureActive()
                            detail =
                                (e as? CloudVoice.Failure)?.detail
                                    ?: "Voice service unavailable. Try offline voice."
                            null
                        }
                } catch (e: Exception) {
                    ensureActive()
                    detail =
                        (e as? CloudVoice.Failure)?.detail
                            ?: "No clear speech. Check microphone access and try again."
                } finally {
                    early.drop()
                    live?.close()
                    focus.close()
                    clip?.fill(0)
                    sky.level = 0f
                    shown?.cancel()
                    CloudVoice.microphone(this@VoiceTap, false)
                }
                ensureActive()
                if (sky.unlocked && client.validRecording()) done(words, detail)
                else done(null, "Voice request cancelled.")
            }
    }

    private var shown: Job? = null
    private var showAt = 0L

    /** The words appear while someone speaks. A slow phone shows them less often, never later. */
    private fun show(route: VoiceRoute, data: ShortArray, size: Int) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!route.local || shown?.isActive == true || now < showAt || size !in 9600..192000) return
        val said = data.copyOf(size)
        shown = job?.let { owner ->
            CoroutineScope(owner + Dispatchers.Default).launch {
                val words = try { route.preview(said) } finally { said.fill(0) }
                val spent = android.os.SystemClock.elapsedRealtime() - now
                showAt = now + spent + maxOf(350L, spent * 3)
                if (words != null) withContext(Dispatchers.Main) {
                    if (!transcribing && !finishing) hearing?.invoke(words) ?: if (listener == null) sky.show(words) else Unit
                }
            }
        }
    }

    private suspend fun transcribe(route: VoiceRoute, said: ShortArray, live: dev.mufasaxz.freefall.control.LiveHearing?): String {
        val audio = SpeechClip.prepare(said)
        try {
            return route.transcribe(audio, sky.indianEnglish, live, early = true)
        } finally {
            said.fill(0)
            audio.fill(0)
        }
    }

    private suspend fun record(): ShortArray {
        check(
            sky.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
        val bytes =
            AudioRecord.getMinBufferSize(
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        check(bytes > 0)
        val mic =
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(bytes * 2, 16384),
            )
        val data = ShortArray(256000)
        var size = 0
        val gate = SpeechBoundary()
        var frames = SpeechFrames.open(sky.assets)
        var quiet = 0
        var streamed = 0
        try {
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            withContext(Dispatchers.Main) { listener?.ready() ?: sky.show("Listening…") }
            var last = android.os.SystemClock.elapsedRealtime()
            while (size < data.size) {
                currentCoroutineContext().ensureActive()
                if (finishing && size > 0) {
                    check(frames?.speech == true || gate.speech)
                    return data.copyOf(size)
                }
                val n =
                    mic.read(
                        data,
                        size,
                        minOf(640, data.size - size),
                        AudioRecord.READ_NON_BLOCKING,
                    )
                val now = android.os.SystemClock.elapsedRealtime()
                check(n >= 0 && client.validRecording())
                if (n == 0) {
                    check(now - last < 2300)
                    delay(18)
                    continue
                }
                last = now
                var energy = 0L
                for (i in size until size + n) energy += data[i] * data[i]
                val rms = sqrt(energy.toDouble() / n)
                val level = (rms / 1800).toFloat().coerceIn(0f, 1f)
                sky.level = level
                if (listener != null) withContext(Dispatchers.Main) { listener.level(level) }
                val fallback = gate.end(rms, n)
                val end =
                    try {
                        frames?.end(data, size, n) ?: fallback
                    } catch (_: Exception) {
                        frames?.close()
                        frames = null
                        fallback
                    }
                size += n
                val stream = live?.takeIf { it.usable }
                // Nothing leaves the phone until someone speaks. The start of the sentence goes first.
                if (stream != null && frames?.paused != true && (frames?.speech ?: gate.speech)) {
                    stream.feed(data, streamed, size - streamed)
                    streamed = size
                }
                if (client.repeatable) {
                    val paused = frames?.paused ?: gate.paused
                    if (!paused) {
                        early.drop()
                        quiet = 0
                    } else {
                        // Pauses count from their first 300 ms.
                        quiet += n / 16
                        val enough = early.peek()?.let(QuickEnd::wait)
                        if (enough != null && 300 + quiet >= enough) {
                            check(frames?.speech == true || gate.speech)
                            return data.copyOf(size)
                        }
                    }
                    if (!paused) show(client, data, size)
                    else if (early.ready || early.idle && (stream != null || client.local)) {
                        // A route of its own, so dropping this leaves the main request usable.
                        val route = VoiceRoute(sky)
                        val said = data.copyOf(size)
                        early.begin(route::cancel, cheap = stream != null || client.local) { transcribe(route, said, stream) }
                    }
                }
                if (end) {
                    check(frames?.speech == true || gate.speech)
                    return data.copyOf(size)
                }
            }
            throw CloudVoice.Failure("That request was too long. Try a shorter one.")
        } finally {
            mic.release()
            data.fill(0)
            frames?.close()
        }
    }
}

/**
 * Starts recognition at the first pause while the recorder keeps listening. If speech resumes, the
 * attempt is dropped. If the pause was the end, its answer is already on the way.
 */
internal class HeadStart(private val limit: Int = 2) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var attempt: Deferred<String>? = null
    @Volatile private var abort: () -> Unit = {}
    private var used = 0

    val idle
        get() = attempt == null

    /** Each upload costs a request, so only a few are tried. Live recognition has no such limit. */
    val ready
        get() = idle && used < limit

    fun begin(cancel: () -> Unit, cheap: Boolean = false, work: suspend () -> String) {
        if (!cheap) used++
        abort = cancel
        attempt = scope.async { work() }
    }

    fun drop() {
        val running = attempt ?: return
        attempt = null
        running.cancel()
        abort()
    }

    /** The answer if it has already arrived. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun peek(): String? =
        attempt?.takeIf { it.isCompleted && it.getCompletionExceptionOrNull() == null }?.getCompleted()

    /** Null when there was no attempt or it failed, so the caller sends the full recording. */
    suspend fun result(): String? {
        val running = attempt ?: return null
        return try {
            running.await().takeIf(String::isNotBlank)
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            null
        }
    }
}

/** Time in samples at 16 kHz. Ignore a steady noise floor and brief transients. */
internal class SpeechBoundary {
    private var elapsed = 0
    private var last = 0
    private var voiced = 0
    private var floor = Double.MAX_VALUE
    private var peak = 0.0
    private var silenceRun = 0
    val speech
        get() = voiced >= 2560 && peak >= maxOf(105.0, floor * 2.1)

    val paused
        get() = speech && elapsed - last >= 4800

    fun end(rms: Double, samples: Int): Boolean {
        elapsed += samples
        // Some recorders open with several buffers of digital silence. Counting
        // those as room noise keeps a fan above the gate for the whole recording.
        silenceRun = if (rms == 0.0 && peak > 0.0) silenceRun + samples else 0
        if (rms > 0.0 || silenceRun >= 1920) floor = minOf(floor, rms)
        peak = maxOf(peak, rms)
        if (rms > maxOf(85.0, if (voiced < 2560) 85.0 else floor * 1.75)) {
            voiced += samples
            last = elapsed
        } else if (!speech && rms > 85.0) {
            // A quiet utterance may start before the first noise sample.
            last = elapsed
        }
        // Give multi-part instructions more time between phrases than quick requests.
        val silence = if (voiced > 24000) 16000 else 11520
        return (speech && elapsed - last >= silence) || (!speech && elapsed >= 96000)
    }
}
