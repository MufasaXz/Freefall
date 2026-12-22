package dev.mufasaxz.skydive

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

data class Transcript(val words: String, val keyword: String, val partial: Boolean)

/** Both decoders receive identical samples. Only the general decoder can supply a command. */
class VoiceDecoder(model: Model, name: String, indian: Boolean) : AutoCloseable {
    private val speech =
        Recognizer(model, 16000f).apply {
            // Allow a short pause after the group name. Never exceed the 16 s PCM buffer.
            setEndpointerDelays(5f, 1.24f, 15f)
        }
    private val wake =
        if (Commands.acceptsBlu(name)) {
            val pronunciation = if (indian) "ski dive" else "ski div"
            val grammar =
                if (Commands.isDefaultWake(name))
                    """["hey blue","hey free fall","free fall","hey sky dive","sky dive","sky diving","sky dive eye","$pronunciation","[unk]"]"""
                else """["hey blue","[unk]"]"""
            Recognizer(model, 16000f, grammar)
        } else null
    private var previous: Transcript? = null

    fun accept(data: ShortArray, n: Int): Transcript? {
        val end = speech.acceptWaveForm(data, n)
        wake?.acceptWaveForm(data, n)
        fun result(r: Recognizer): String =
            if (end) JSONObject(r.finalResult).optString("text")
            else JSONObject(r.partialResult).optString("partial")
        val frame = Transcript(result(speech), wake?.let(::result).orEmpty(), !end)
        if (!end && frame == previous) return null
        previous = if (end) null else frame
        return frame
    }

    fun reset() {
        previous = null
        speech.reset()
        wake?.reset()
    }

    override fun close() {
        wake?.close()
        speech.close()
    }
}

object VoiceInput {
    // 80 ms reads give visual feedback without waiting for a full utterance.
    suspend fun capture(
        context: Context,
        model: Model,
        name: String,
        indian: Boolean,
        level: (Float) -> Unit,
        state: (Boolean) -> Unit,
        speaking: () -> Boolean,
        version: () -> Int,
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
                while (currentCoroutineContext().isActive) {
                    val n = mic.read(samples, 0, samples.size)
                    check(n > 0)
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
