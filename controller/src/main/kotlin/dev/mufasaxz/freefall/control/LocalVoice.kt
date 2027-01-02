package dev.mufasaxz.freefall.control

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

internal fun speechIntent(languageTag: String?, network: Boolean = false) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    languageTag?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !network)
    if (network && Build.VERSION.SDK_INT >= 34 && languageTag?.startsWith("en-") == true) {
        val allowed = arrayListOf(languageTag, "hi-IN")
        putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
        putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, allowed)
        putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, 
            // Accented English should not turn into Hindi. Switch only when the engine is sure.
            RecognizerIntent.LANGUAGE_SWITCH_HIGH_PRECISION)
        putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, allowed)
    }
    if (languageTag?.startsWith("en-", ignoreCase = true) == true) {
        // Leave time for a pause between the chat name and the message.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1250L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1050L)
        if (Build.VERSION.SDK_INT >= 33) {
            val terms = arrayListOf("Freefall", "Blu", "Telegram", "WhatsApp", "YouTube", "selfie",
                "click a pic", "group chat", "draw on my screen", "sketch", "smiley", "torch",
                "Phone 2", "Phone 3", "main phone", "gallery", "Play Store", "Instagram", "Insta", "Telegram channel",
                "WhatsApp video call", "Signal", "Spotify", "Gmail", "compare prices", "earbuds", "refresh rate")
            if (languageTag.equals("en-IN", true)) terms.addAll(listOf("PhonePe", "cricket", "Mumbai", "Delhi", "Bengaluru", "Hyderabad", "Chennai", "kholo", "karo", "banao", "ek photo", "screen pe", "bhejo", "dikhao", "dhundo", "khol do", "Flipkart", "Meesho", "Myntra"))
            putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, terms)
        }
    }
}

// Query installed packs without requesting audio, starting recognition or downloading anything.
internal fun checkSpeechPacks(context: Context, result: (List<String>?) -> Unit): () -> Unit {
    if (Build.VERSION.SDK_INT < 33) {
        result(null)
        return {}
    }
    val recognizer = try {
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    } catch (_: RuntimeException) {
        result(null)
        return {}
    }
    val timer = Handler(Looper.getMainLooper())
    val check = SpeechPackCheck({
        timer.removeCallbacksAndMessages(null)
        recognizer.destroy()
    }, result)
    timer.postDelayed({ check.finish(null) }, 2500L)
    try {
        recognizer.checkRecognitionSupport(speechIntent(null), context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) = check.finish(support.installedOnDeviceLanguages)
            override fun onError(error: Int) = check.finish(null)
        })
    } catch (_: RuntimeException) {
        check.finish(null)
    }
    return check::close
}

internal class SpeechPackCheck(private val release: () -> Unit, private val result: (List<String>?) -> Unit) {
    private var closed = false

    fun close() {
        if (closed) return
        closed = true
        try {
            release()
        } catch (_: RuntimeException) {
            // The speech service can disconnect before the picker releases its query.
        }
    }

    fun finish(tags: List<String>?) {
        if (closed) return
        close()
        result(tags)
    }
}

internal enum class SpeechSupport {
    INSTALLED, PENDING, DOWNLOADABLE, UNAVAILABLE, UNSUPPORTED, UNKNOWN, LEGACY
}

internal fun speechSupport(
    languageTag: String?,
    installed: List<String>,
    pending: List<String>,
    downloadable: List<String>
): SpeechSupport {
    val requested = SpeechLanguage.parse(languageTag.orEmpty()) ?: return SpeechSupport.UNKNOWN
    fun List<String>.includes() = any { SpeechLanguage.parse(it) == requested }
    return when {
        installed.includes() -> SpeechSupport.INSTALLED
        pending.includes() -> SpeechSupport.PENDING
        downloadable.includes() -> SpeechSupport.DOWNLOADABLE
        else -> SpeechSupport.UNKNOWN
    }
}

internal interface VoiceInput {
    interface Listener : LocalVoice.Feedback {
        fun partial(text: String?)
        fun result(text: String?)
        fun error(code: Int)
        fun timeout()
    }

    fun checkLocale(languageTag: String?, result: (SpeechSupport) -> Unit) =
        result(SpeechSupport.LEGACY)

    /** When this one hears nothing, nothing was said. Another recognizer doesn’t need to listen again. */
    val certain: Boolean get() = false

    fun listen(listener: Listener, languageTag: String?)
    fun finish() = Unit
    fun cancel()
    fun destroy()
}

/** A recognizer the app brings itself. Call on the main thread. */
interface SpeechEngine {
    interface Events {
        fun ready()
        fun level(rmsDb: Float)
        fun partial(text: String)
        fun processing()

        /** Null when there was no clear speech. */
        fun result(text: String?)
    }

    fun listen(events: Events)
    fun finish()
    fun cancel()
}

private class OwnInput(private val engine: SpeechEngine) : VoiceInput {
    override val certain get() = true

    override fun listen(listener: VoiceInput.Listener, languageTag: String?) = engine.listen(object : SpeechEngine.Events {
        override fun ready() = listener.ready()
        override fun level(rmsDb: Float) = listener.level(rmsDb)
        override fun partial(text: String) = listener.partial(text)
        override fun processing() = listener.processing()
        override fun result(text: String?) = listener.result(text)
    })

    override fun finish() = engine.finish()
    override fun cancel() = engine.cancel()
    override fun destroy() = Unit
}

/** One utterance at a time. Call on the main thread and cancel when leaving the foreground. */
class LocalVoice internal constructor(
    private val message: (Int) -> String,
    private val hasEngine: () -> Boolean = { true },
    private val openBackup: () -> VoiceInput? = { null },
    private val openInput: () -> VoiceInput?
) {
    /** With [backup], a recognizer that cannot help hands over to the phone's other one, once. */
    constructor(context: Context, network: Boolean = false, backup: Boolean = false) : this(
        context::getString,
        { val app = own
            if (app != null) app() != null
            else if (network) SpeechRecognizer.isRecognitionAvailable(context)
            else Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) },
        { if (backup && own == null) androidInput(context, !network, false) else null },
        { val app = own
            if (app != null) app()?.let(::OwnInput) else androidInput(context, network, !backup) }
    )

    companion object {
        /** The app’s own recognizer, or null from it while it lacks the languages someone speaks. Android’s service is then never used. */
        @Volatile var own: (() -> SpeechEngine?)? = null

        private fun androidInput(context: Context, network: Boolean, retry: Boolean): VoiceInput? = when {
            network -> if (SpeechRecognizer.isRecognitionAvailable(context))
                AndroidVoiceInput(SpeechRecognizer.createSpeechRecognizer(context), context, true, retry) else null
            Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
                AndroidVoiceInput(SpeechRecognizer.createOnDeviceSpeechRecognizer(context), context, false, retry)
            else -> null
        }
    }

    private var active: Utterance? = null
    val isListening: Boolean get() = active != null
    var language: SpeechLanguage = SpeechLanguage.DEVICE
        set(value) {
            if (field == value) return
            cancel()
            field = value
        }

    // An available engine may still lack the selected language.
    fun isAvailable(): Boolean = try {
        hasEngine()
    } catch (_: RuntimeException) {
        false
    }

    interface Feedback {
        fun ready()
        fun level(rmsDb: Float)
        fun processing()
    }

    fun start(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (String) -> Unit) =
        start(null, onPartial, onFinal, onError)

    fun start(
        feedback: Feedback?,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!releaseInput()) return onError(message(R.string.voice_error_recognition))
        val input = try {
            if (isAvailable()) openInput() else null
        } catch (_: SecurityException) {
            return onError(message(R.string.voice_error_microphone))
        } catch (_: RuntimeException) {
            return onError(message(R.string.voice_error_open))
        } ?: return onError(message(R.string.voice_error_engine))

        val request = Utterance(input, feedback, onPartial, onFinal, onError)
        active = request
        BluControl.capture(this, true)
        try {
            val tag = language.tag
            if (tag == null) {
                request.localeChecked(null, SpeechSupport.LEGACY)
            } else {
                input.checkLocale(tag) { support -> request.localeChecked(tag, support) }
            }
        } catch (_: SecurityException) {
            request.fail(R.string.voice_error_microphone)
        } catch (_: RuntimeException) {
            request.fail(R.string.voice_error_start)
        }
    }

    fun cancel() {
        releaseInput()
    }

    /** Ends capture and keeps the words heard so far. */
    fun finish() {
        try {
            active?.input?.finish()
        } catch (_: RuntimeException) {
            // The capture deadline still ends a recognizer that has disconnected.
        }
    }

    internal fun cancelForRestart(): Boolean = releaseInput()

    private fun releaseInput(): Boolean {
        val input = active?.input ?: return true
        // Invalidate first in case cancel or destroy delivers a queued result.
        active = null
        var cancelled = false
        try {
            input.cancel()
            cancelled = true
        } catch (_: RuntimeException) {
            // A recognizer can disconnect or lose permission while stopping.
        }
        return try {
            input.destroy()
            cancelled
        } catch (_: RuntimeException) {
            false
        } finally {
            BluControl.capture(this, false)
        }
    }

    private inner class Utterance(
        var input: VoiceInput,
        val feedback: Feedback?,
        val onPartial: (String) -> Unit,
        val onFinal: (String) -> Unit,
        val onError: (String) -> Unit
    ) : VoiceInput.Listener {
        private var localeResolved = false
        private var listening = false
        private var ended = false
        private var switched = false
        private var heard = ""

        /** Starts over on the other recognizer. False when there is none or it was already used. */
        private fun switch(): Boolean {
            if (switched) return false
            switched = true
            val next = try { openBackup() } catch (_: RuntimeException) { null } ?: return false
            try {
                input.cancel()
                input.destroy()
            } catch (_: RuntimeException) {
                // The first recognizer has already disconnected.
            }
            input = next
            listening = false
            ended = false
            return try {
                next.listen(this, language.tag)
                true
            } catch (_: RuntimeException) {
                false
            }
        }

        fun localeChecked(tag: String?, support: SpeechSupport) {
            if (active !== this || localeResolved) return
            localeResolved = true
            when (support) {
                SpeechSupport.PENDING -> return fail(R.string.voice_error_language_pending)
                SpeechSupport.DOWNLOADABLE -> return fail(R.string.voice_error_language_download)
                SpeechSupport.UNSUPPORTED -> return fail(R.string.voice_error_language_unsupported)
                SpeechSupport.UNAVAILABLE -> return fail(R.string.voice_error_language_unavailable)
                // An incomplete report cannot distinguish a missing pack from an engine
                // that cannot inspect its packs. Let the recognizer check the request.
                SpeechSupport.INSTALLED, SpeechSupport.UNKNOWN, SpeechSupport.LEGACY -> Unit
            }
            try {
                input.listen(this, tag)
            } catch (_: SecurityException) {
                fail(R.string.voice_error_microphone)
            } catch (_: RuntimeException) {
                fail(R.string.voice_error_start)
            }
        }

        override fun ready() {
            if (active !== this || listening || ended) return
            listening = true
            feedback?.ready()
        }

        override fun level(rmsDb: Float) {
            if (active === this && listening && !ended && rmsDb.isFinite()) feedback?.level(rmsDb)
        }

        override fun processing() {
            if (active !== this || ended) return
            ended = true
            feedback?.processing()
        }

        override fun partial(text: String?) {
            if (active !== this || ended || text.isNullOrBlank()) return
            ready()
            heard = text.trim()
            if (active === this) onPartial(text.trim())
        }

        override fun result(text: String?) {
            if (active !== this) return
            // Some engines show the words as they arrive, then finish with an empty result.
            val words = text?.trim().orEmpty().ifEmpty { heard }
            if (words.isEmpty()) return fail(R.string.voice_error_empty)
            if (releaseInput()) {
                onFinal(words)
            } else {
                onError(message(R.string.voice_error_recognition))
            }
        }

        fun fail(resource: Int) {
            if (active !== this) return
            if (resource != R.string.voice_error_microphone && !(input.certain && resource == R.string.voice_error_empty) && switch()) return
            cancel()
            onError(message(resource))
        }

        override fun timeout() {
            // The capture deadline stops applying once the engine has the
            // audio and is processing it. The input enforces a separate
            // processing deadline, so a late capture timeout must not
            // discard a result that is still on its way.
            if (ended) return
            fail(R.string.voice_error_timeout)
        }

        override fun error(code: Int) {
            if (heard.isNotEmpty() &&
                code in setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                return result(null)
            }
            fail(when (code) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.voice_error_microphone
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.voice_error_language_unavailable
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> R.string.voice_error_language_unsupported
                SpeechRecognizer.ERROR_NO_MATCH -> R.string.voice_error_empty
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_error_timeout
                else -> R.string.voice_error_recognition
            })
        }
    }
}

private class AndroidVoiceInput(
    private val recognizer: SpeechRecognizer,
    private val context: Context,
    private val network: Boolean = false,
    retry: Boolean = true
) : VoiceInput {
    private companion object {
        const val CAPTURE_TIMEOUT_MS = 12_000L
        const val PROCESSING_TIMEOUT_MS = 10_000L
    }

    private val timer = Handler(Looper.getMainLooper())
    private var listenRequested = false
    private var retried = !retry
    private var focus:SpeechFocus?=null

    override fun checkLocale(languageTag: String?, result: (SpeechSupport) -> Unit) {
        if (network || Build.VERSION.SDK_INT < 33) {
            result(SpeechSupport.LEGACY)
            return
        }
        var finished = false
        val timeout = Runnable {
            finished = true
            result(SpeechSupport.UNKNOWN)
        }
        fun finish(support: SpeechSupport) {
            if (finished) return
            finished = true
            timer.removeCallbacks(timeout)
            result(support)
        }
        timer.postDelayed(timeout, 600L)
        try {
            recognizer.checkRecognitionSupport(
                speechIntent(languageTag),
                context.mainExecutor,
                object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        if (finished) return
                        val state = speechSupport(
                            languageTag,
                            support.installedOnDeviceLanguages,
                            support.pendingOnDeviceLanguages,
                            support.supportedOnDeviceLanguages
                        )
                        // Only a deliberate microphone request can reach this check.
                        if (state == SpeechSupport.DOWNLOADABLE && languageTag in setOf("en-IN", "en-US") &&
                            runCatching { recognizer.triggerModelDownload(speechIntent(languageTag)) }.isSuccess) {
                            finish(SpeechSupport.PENDING)
                        } else finish(state)
                    }

                    override fun onError(error: Int) = finish(when (error) {
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> SpeechSupport.UNSUPPORTED
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SpeechSupport.UNAVAILABLE
                        else -> SpeechSupport.UNKNOWN
                    })
                }
            )
        } catch (error: SecurityException) {
            throw error
        } catch (_: RuntimeException) {
            finish(SpeechSupport.UNKNOWN)
        }
    }

    override fun listen(listener: VoiceInput.Listener, languageTag: String?) {
        if(focus==null) focus=SpeechFocus(context) { listener.error(SpeechRecognizer.ERROR_AUDIO) }.also { it.acquire() }
        val captureTimeout = Runnable { listener.timeout() }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(partialResults: Bundle?) = listener.partial(transcript(partialResults))
            override fun onResults(results: Bundle?) = listener.result(transcript(results))
            override fun onError(error: Int) {
                if (!listenRequested) return
                if (!retried && error in setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                    retried=true
                    timer.removeCallbacksAndMessages(null)
                    timer.postDelayed({
                        if (listenRequested) try { listen(listener,languageTag) }
                        catch (_:RuntimeException) { listener.error(error) }
                    },300L)
                } else listener.error(error)
            }
            override fun onReadyForSpeech(params: Bundle?) = listener.ready()
            override fun onBeginningOfSpeech() = listener.ready()
            override fun onRmsChanged(rmsdB: Float) = listener.level(rmsdB)
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                // Capture is over, but the engine may still need time to
                // transcribe the audio. Swap the capture deadline for a
                // processing one so a slow result is not discarded, while
                // an engine that never answers still times out.
                timer.removeCallbacks(captureTimeout)
                timer.postDelayed(
                    { listener.error(SpeechRecognizer.ERROR_SPEECH_TIMEOUT) },
                    PROCESSING_TIMEOUT_MS
                )
                listener.processing()
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        timer.postDelayed(captureTimeout, CAPTURE_TIMEOUT_MS)
        listenRequested = true
        recognizer.startListening(speechIntent(languageTag, network))
    }

    override fun finish() {
        if (listenRequested) recognizer.stopListening()
    }

    override fun cancel() {
        timer.removeCallbacksAndMessages(null)
        focus?.close()
        focus=null
        if (listenRequested) { listenRequested=false; recognizer.cancel() }
    }

    override fun destroy() = recognizer.destroy()

    private fun transcript(results: Bundle?): String? =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
}
