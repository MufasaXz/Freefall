package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.control.BluControl
import dev.mufasaxz.freefall.control.SpeechEngine

/** Lends the recognizer on this phone to every microphone button of the app. */
internal class OwnVoice(private val sky: Sky) : SpeechEngine {
    private var tap: VoiceTap? = null

    override fun listen(events: SpeechEngine.Events) {
        val feedback =
            object : BluControl.TapListener {
                override fun ready() = events.ready()

                // The meter expects the decibels of Android’s own service.
                override fun level(strength: Float) = events.level(strength * 12 - 2)

                override fun processing() = events.processing()

                override fun finish(text: String?, error: String) {
                    tap = null
                    events.result(text)
                }
            }
        tap = VoiceTap(sky, feedback, events::partial, feedback::finish).also { it.start() }
    }

    override fun finish() {
        tap?.finish()
    }

    override fun cancel() {
        tap?.stop()
        tap = null
    }
}
