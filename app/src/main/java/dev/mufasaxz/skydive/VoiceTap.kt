package dev.mufasaxz.skydive

import android.Manifest
import android.content.pm.PackageManager
import android.media.*
import dev.freedive.GeminiVoice
import java.io.File
import kotlin.math.sqrt
import kotlinx.coroutines.*

/** Only an explicit Home microphone tap reaches this recorder. Wake audio stays local. */
internal class VoiceTap(private val sky: Sky, private val done: (String?, String) -> Unit) {
    private val focus =
        dev.freedive.SpeechFocus(sky) {
            stop()
            done(null, "Listening stopped because another app needs the microphone.")
        }
    private val google = GeminiVoice()
    private var job: Job? = null

    fun stop() {
        google.cancel()
        job?.cancel()
        sky.level = 0f
    }

    fun start() {
        GeminiVoice.microphone(this, true)
        job =
            CoroutineScope(Dispatchers.Main.immediate).launch {
                var clip: ShortArray? = null
                var words: String? = null
                var detail = "Check the transcript, then tap Send."
                try {
                    sky.show("Listening…")
                    focus.acquire()
                    delay(240)
                    val audio = withContext(Dispatchers.IO) { record().also { clip = it } }
                    focus.close()
                    if (!sky.unlocked || !GeminiVoice.enabled) return@launch
                    sky.show("Transcribing with Gemini…")
                    words =
                        try {
                            withContext(Dispatchers.IO) {
                                google.transcribe(audio, sky.indianEnglish)
                            }
                        } catch (e: Exception) {
                            ensureActive()
                            detail = (e as? GeminiVoice.Failure)?.detail ?: "Gemini is unavailable."
                            val file = File(sky.filesDir, "voice-015/commands.bin")
                            if (!file.isFile || !sky.unlocked) null
                            else {
                                sky.show("Trying offline recognition…")
                                withContext(Dispatchers.Default) {
                                        CommandModel(file).use { it.transcribe(audio) }
                                    }
                                    ?.also {
                                        detail = "Offline transcript. Check it before sending."
                                    }
                            }
                        }
                } catch (e: Exception) {
                    ensureActive()
                    detail = "No clear speech. Check microphone access and try again."
                } finally {
                    focus.close()
                    clip?.fill(0)
                    sky.level = 0f
                    GeminiVoice.microphone(this@VoiceTap, false)
                }
                ensureActive()
                if (sky.unlocked) done(words, detail)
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
        var loud = 0
        var last = 0
        try {
            mic.startRecording()
            while (size < data.size) {
                currentCoroutineContext().ensureActive()
                val n = mic.read(data, size, minOf(640, data.size - size))
                check(n > 0 && sky.unlocked && GeminiVoice.enabled)
                var energy = 0L
                for (i in size until size + n) energy += data[i] * data[i]
                val level = sqrt(energy.toDouble() / n)
                sky.level = (level / 2200).toFloat().coerceIn(0f, 1f)
                size += n
                if (level > 160) {
                    loud += n
                    last = size
                }
                if (loud >= 2400 && size - last > 32000) break
                if (loud < 2400 && size > 96000) break
            }
            check(loud >= 2400 && size < data.size)
            return data.copyOf(size)
        } finally {
            mic.release()
            data.fill(0)
        }
    }
}
