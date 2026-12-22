package dev.mufasaxz.freefall.control

import android.content.Context
import android.media.*

/** Only request transient focus while the user is speaking to the assistant. */
class SpeechFocus(context: Context, private val lost: () -> Unit) : AutoCloseable {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var held = false
    private val request =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setOnAudioFocusChangeListener {
                if (it == AudioManager.AUDIOFOCUS_LOSS && held) lost()
            }
            .build()

    fun acquire() {
        if (!held)
            held =
                runCatching {
                        audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                    }
                    .getOrDefault(false)
    }

    override fun close() {
        if (held) {
            held = false
            runCatching { audio.abandonAudioFocusRequest(request) }
        }
    }
}
