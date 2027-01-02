package dev.mufasaxz.freefall

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.sqrt
import kotlinx.coroutines.*
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

data class Transcript(
    val words: String,
    val keyword: String,
    val partial: Boolean,
    val timing: List<SpokenWord> = emptyList(),
    /** Where the name ends, if the wake decoder heard it first. The general decoder often writes “i blew”. */
    val named: Int = 0,
)

/** Both decoders receive identical samples. Only the general decoder can supply a command. */
class VoiceDecoder(model: Model, name: String, indian: Boolean) : AutoCloseable {
    private val speech =
        Recognizer(model, 16000f).apply {
            // Allow a short pause after the group name. Never exceed the 16 s PCM buffer.
            setEndpointerDelays(5f, .78f, 15f)
            setWords(true)
        }
    private val wake =
        if (Commands.acceptsBlu(name)) {
            val pronunciation = if (indian) "free full" else "free four"
            val grammar =
                if (Commands.isDefaultWake(name))
                    """["hey blue","hey free fall","free fall","free falling","$pronunciation","[unk]"]"""
                else """["hey blue","[unk]"]"""
            Recognizer(model, 16000f, grammar).apply { setWords(true) }
        } else null
    private var previous: Transcript? = null
    private var processed = 0L
    private var segmentStart = 0L

    fun accept(data: ShortArray, n: Int): Transcript? {
        val end = speech.acceptWaveForm(data, n)
        wake?.acceptWaveForm(data, n)
        processed += n
        val field = if (end) "text" else "partial"
        fun result(r: Recognizer) = JSONObject(if (end) r.finalResult else r.partialResult)
        val decoded = result(speech)
        val cue = wake?.let(::result)
        val keyword = cue?.optString(field).orEmpty()
        val timing = if (end) timings(decoded) else emptyList()
        val named = if (end && cue != null) WakeCommand.named(keyword, timings(cue)) else 0
        if (end) segmentStart = processed
        val frame = Transcript(decoded.optString(field), keyword, !end, timing, named)
        if (!end && frame == previous) return null
        previous = if (end) null else frame
        return frame
    }

    private fun timings(decoded: JSONObject): List<SpokenWord> {
        // Vosk timestamps are seconds since recognizer creation across final results.
        if (processed - segmentStart !in 1L..256000L) return emptyList()
        val times = decoded.optJSONArray("result") ?: return emptyList()
        fun offset(seconds: Double): Int {
            if (!seconds.isFinite()) return -1
            val samples = kotlin.math.round(seconds * 16000.0).toLong() - segmentStart
            return if (samples in 0..256000L) samples.toInt() else -1
        }
        return List(times.length()) { i ->
            val item = times.optJSONObject(i) ?: return emptyList()
            SpokenWord(
                item.optString("word"),
                offset(item.optDouble("start")),
                offset(item.optDouble("end")),
                item.optDouble("conf"),
            )
        }
    }

    fun reset() {
        previous = null
        // Finalizing discards the entire feature pipeline at a mic or playback boundary.
        speech.finalResult
        wake?.finalResult
        segmentStart = processed
    }

    override fun close() {
        wake?.close()
        speech.close()
    }
}

object VoiceInput {
    // 80 ms reads give visual feedback without waiting for a full utterance.
    internal suspend fun capture(
        context: Context,
        model: Model,
        name: String,
        indian: Boolean,
        level: (Float) -> Unit,
        state: (Boolean) -> Unit,
        speaking: () -> Boolean,
        version: () -> Int,
        silence: SilentStream,
        heard: (Transcript, UtteranceBuffer) -> Unit,
    ) {
        check(
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
        val samples = ShortArray(1280)
        val audio = UtteranceBuffer()
        val buffer =
            AudioRecord.getMinBufferSize(
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        check(buffer > 0)
        VoiceDecoder(model, name, indian).use { decoder ->
            val mic =
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(buffer * 2, 16384),
                )
            try {
                currentCoroutineContext().ensureActive()
                mic.startRecording()
                check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                var silenced: Boolean? = null
                var echo = false
                var checks = 0
                var current = version()
                var lastSamples = android.os.SystemClock.elapsedRealtime()
                while (currentCoroutineContext().isActive) {
                    // Some Android audio drivers stop returning buffers when a call or
                    // another recorder takes the mic. A blocking read kept the old lease
                    // alive indefinitely, even after unlock or returning to Freefall.
                    val n = mic.read(samples, 0, samples.size, AudioRecord.READ_NON_BLOCKING)
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (n == 0) {
                        check(now - lastSamples < 2500L)
                        delay(30)
                        continue
                    }
                    check(n > 0)
                    lastSamples = now
                    currentCoroutineContext().ensureActive()
                    if (checks++ % 6 == 0) {
                        val blocked = mic.activeRecordingConfiguration?.isClientSilenced == true
                        if (blocked != silenced) {
                            silenced = blocked
                            withContext(Dispatchers.Main) { state(!blocked) }
                        }
                    }
                    var energy = 0L
                    for (i in 0 until n) energy += samples[i] * samples[i]
                    if (
                        silence.restart(
                            energy,
                            n,
                            silenced != false ||
                                context
                                    .getSystemService(android.media.AudioManager::class.java)
                                    .isMicrophoneMute,
                        )
                    )
                        error("Microphone returned digital silence")
                    level(((sqrt(energy.toDouble() / n) - 50) / 2700).toFloat().coerceIn(0f, 1f))
                    // Reset both decoders at playback boundaries so a reply cannot become
                    // the prefix of the next request. Stop remains available during playback.
                    val playback = withContext(Dispatchers.Main) { speaking() }
                    if (current != version()) {
                        // Drop the frame that crossed an explicit start/stop boundary.
                        current = version()
                        decoder.reset()
                        audio.clear()
                        continue
                    }
                    if (playback != echo) {
                        decoder.reset()
                        audio.clear()
                        echo = playback
                    }
                    audio.add(samples, n)
                    val frame = decoder.accept(samples, n)
                    if (frame != null && silenced == false)
                        withContext(Dispatchers.Main) {
                            if (current == version()) heard(frame, audio)
                        }
                    if (frame?.partial == false) audio.clear()
                }
            } finally {
                mic.release()
                audio.clear()
                level(0f)
            }
        }
    }
}
