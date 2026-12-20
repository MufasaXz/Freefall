package dev.mufasaxz.skydive

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Use Google's installed voice first. Keep a few acknowledgement clips for phones without TTS. */
class Replies(private val sky: Sky) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var closed = false
    private var clip: MediaPlayer? = null
    private var guardedUntil = 0L
    val speaking
        get() =
            SystemClock.elapsedRealtime() < guardedUntil ||
                tts?.isSpeaking == true ||
                clip?.isPlaying == true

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
                            val preferred = Locale.getDefault().country
                            val local =
                                voice.voices.orEmpty().filter {
                                    it.locale.language == "en" &&
                                        !it.isNetworkConnectionRequired &&
                                        "notInstalled" !in it.features.orEmpty()
                                }
                            val choice = local.maxByOrNull {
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
                                voice.setSpeechRate(1.02f)
                                ready = voice.setVoice(choice) == TextToSpeech.SUCCESS
                            }
                        }
                        if (!ready && google) {
                            voice?.shutdown()
                            start(false)
                        }
                    }
                },
                engine,
            )
    }

    fun say(text: String) {
        if (closed || !sky.unlocked) return
        stop()
        guardedUntil = SystemClock.elapsedRealtime() + 650
        if (
            ready &&
                tts?.speak(text.take(1500), TextToSpeech.QUEUE_FLUSH, null, "skydive") ==
                    TextToSpeech.SUCCESS
        )
            return
        val id =
            when {
                text.startsWith("Opening") -> R.raw.opening
                text.startsWith("Listening") -> R.raw.ready
                text.startsWith("Working") || text.startsWith("Looking") -> R.raw.wait
                text.startsWith("Done") ||
                    text.startsWith("Tapped") ||
                    text.startsWith("Highlighted") ||
                    text.startsWith("Draft ready") ||
                    text.startsWith("Copied") -> R.raw.done
                else -> R.raw.review
            }
        clip =
            MediaPlayer.create(sky, id)?.apply {
                setOnCompletionListener {
                    if (clip === it) clip = null
                    it.release()
                }
                start()
            }
    }

    fun stop() {
        tts?.stop()
        clip?.release()
        clip = null
        guardedUntil = 0
    }

    fun shutdown() {
        closed = true
        stop()
        tts?.shutdown()
    }
}
