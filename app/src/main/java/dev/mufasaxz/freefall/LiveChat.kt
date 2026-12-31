package dev.mufasaxz.freefall

import android.Manifest
import android.content.pm.PackageManager
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.os.SystemClock
import dev.mufasaxz.freefall.control.CloudVoice
import dev.mufasaxz.freefall.control.LiveTalk
import dev.mufasaxz.freefall.control.LocalVoice
import dev.mufasaxz.freefall.control.SpeechLanguage
import dev.mufasaxz.freefall.control.SpeechFocus
import kotlin.math.sqrt
import kotlinx.coroutines.*

/**
 * A conversation that stays open while Blu works in other apps. One tap starts it. It ends with
 * “stop”, another tap, the lock screen, or a quiet minute. Sound leaves the phone only while somebody
 * is speaking, and every step runs through [Engine] like a typed request.
 */
internal class LiveChat(
    private val sky: Sky,
    private val connect: (LiveTalk.Owner) -> LiveTalk?,
    private val valid: () -> Boolean = { true },
    /** Speaks in Blu’s own voice, or calls the second argument when it can’t. */
    private val speak: (String, () -> Unit) -> Unit = { _, _ -> },
    /** The phone’s own recogniser, for connections without a live model. Gives one sentence at a time. */
    private val phone: ((LiveChat) -> suspend () -> String?)? = null,
    private val ended: (String) -> Unit,
) : LiveTalk.Owner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val focus = SpeechFocus(sky) { end("Listening stopped because another app needs the microphone.") }
    private var ear: LiveTalk? = null
    private var voice: LiveVoice? = null
    private var over = false
    @Volatile private var leaving = false
    @Volatile private var active = 0L

    private var work: Job? = null
    private val told = mutableListOf<String>()
    private var words = ""
    private var ignored = false
    private var saying = ""
    private val said = ArrayDeque<Pair<Long, String>>()

    val working
        get() = work?.isActive == true

    /** The live model has answered at least once. */
    var opened = false
        private set

    /** False when this connection has no live model, so the usual microphone is used. */
    fun start(): Boolean {
        ear = connect(this)
        if (ear == null && phone == null) return false
        if (ear != null) voice = LiveVoice(sky, LiveTalk.VOICE_RATE)
        active = SystemClock.elapsedRealtime()
        focus.acquire()
        sky.show("Listening…")
        return true
    }

    fun listen() {
        scope.launch {
            try {
                if (ear == null) follow(requireNotNull(phone)(this@LiveChat)) else withContext(Dispatchers.IO) { record() }
            } catch (_: Exception) {
                ensureActive()
                end("Microphone unavailable. Check Android mic access.")
            }
        }
    }

    fun end(detail: String = "") {
        if (over) return
        over = true
        scope.cancel()
        ear?.close()
        voice?.close()
        focus.close()
        sky.level = 0f
        ended(detail)
    }

    /**
     * Blu’s own words about a step. They go back to the model, which says them if they matter.
     * Returns false for anything else, which Blu then says itself.
     */
    fun told(line: String): Boolean {
        if (over || !working) return false
        told.add(line)
        return ear != null
    }

    /** Lines from [Engine] belong to this work until it ends. */
    internal fun follow(next: Job) {
        work = next
    }

    private fun onMain(next: () -> Unit) {
        // In the order it arrived, also when it is already on the main thread.
        scope.launch(Dispatchers.Main) { if (!over && sky.unlocked) next() }
    }

    override fun ready() = onMain { opened = true }

    override fun heard(words: String) = onMain { take(words) }

    private fun take(words: String) {
        active = SystemClock.elapsedRealtime()
        ignored = echoed(words)
        if (ignored) return
        this.words = words
        val clean = Commands.clean(words).trimEnd('.', '!', '?', ',', '।')
        when {
            clean in HANG_UP -> leave()
            clean in Commands.stop || clean in STOP || QuickWords.of(words) == QuickWords.Kind.WAIT -> halt()
            QuickWords.of(words) == QuickWords.Kind.QUIET -> {
                // The work goes on, only the voice stops.
                ignored = true
                hush()
            }
            else -> sky.show(words)
        }
    }

    /** Nothing more is heard, but what was asked for is still finished. */
    private fun leave() {
        ignored = true
        leaving = true
        ear?.close()
        sky.level = 0f
        scope.launch {
            work?.join()
            end("")
        }
    }

    /** “Stop” ends what is happening now. Said again, it ends the conversation. */
    private fun halt() {
        ignored = true
        val quiet = !busy() && !working && voice?.speaking != true && !sky.speaking
        hush()
        work?.cancel()
        sky.engine.cancel()
        if (quiet) end("") else sky.show("Stopped.")
    }

    override fun act(id: String, steps: List<String>) = onMain { begin(id, steps) }

    private fun begin(id: String, steps: List<String>) {
        if (ignored) return
        val spoken = words
        val before = work
        work = scope.launch {
            // “Open Notes”, then “type hello”: the second waits for the first.
            before?.join()
            val (line, aloud) = perform(steps, spoken)
            ear?.reply(id, line, aloud)
            active = SystemClock.elapsedRealtime()
            if (sky.status == spoken || sky.status.isBlank()) sky.show("Listening…")
        }
    }

    /** The last request to message several places, and when it was heard. */
    private var reached = 0L to ""

    internal suspend fun perform(steps: List<String>, spoken: String): Pair<String, Boolean> {
        var line = "Done."
        var orders = steps
        // Other people will read this message, so it keeps the person’s own words, not the model’s version.
        if (!sky.engine.asking && !choosing() && Outreach.parse(spoken) != null) {
            val now = SystemClock.elapsedRealtime()
            if (reached.second == spoken && now - reached.first < 30_000) return "Already working on it." to false
            reached = now to spoken
            orders = listOf(spoken)
        }
        for (step in orders) {
            told.clear()
            // A waiting question is answered with the person’s own words, never with the model’s.
            if (choosing() || sky.engine.askingFreely || sky.engine.asking && Reply.read(spoken).first != Reply.Kind.OTHER) sky.engine.run(spoken)
            else if (reviewing() && CONSENT.matches(step.trim())) return "Only the person can confirm this, on the screen." to true
            else sky.engine.run(step, voiceFirst = step)
            val finished = withTimeoutOrNull(LIMIT) {
                delay(30)
                while (busy() && !sky.engine.asking && !reviewing()) delay(30)
            }
            line = told.lastOrNull() ?: line
            when {
                finished == null -> return "Still working on it." to false
                choosing() -> return sky.screen?.asked.orEmpty() to true
                reviewing() -> return "${told.lastOrNull().orEmpty()} The person has to confirm this on the screen.".trim() to true
                sky.ui?.teaching == true -> {
                    // The lesson speaks for itself and has its own microphone for doubts.
                    end("")
                    return line to false
                }
                sky.engine.asking || told.isNotEmpty() && Aloud.stuck(line) -> return line to true
            }
        }
        return line to (told.isNotEmpty() && Aloud.needed(line))
    }

    private fun choosing() = sky.screen?.choosing == true

    private fun reviewing() = sky.screen?.reviewing == true || sky.ui?.confirming == true

    private fun busy() = sky.engine.working || sky.engine.sketching || sky.ui?.answering == true

    // The live model’s own sound, kept only until Blu’s voice has taken over.
    private val spare = mutableListOf<ByteArray>()

    override fun voice(pcm: ByteArray) = onMain { if (!ignored && spare.sumOf { it.size } < MAX_SPARE) spare.add(pcm) }

    override fun said(words: String) = onMain { saying = (saying + words).take(1500) }

    override fun finished() = onMain {
        val line = saying.trim()
        val sound = spare.toList()
        saying = ""
        spare.clear()
        if (line.isEmpty() || ignored) return@onMain
        active = SystemClock.elapsedRealtime()
        said.addLast(active to line)
        while (said.size > 4) said.removeFirst()
        speak(line) { sound.forEach { voice?.add(it) } }
    }

    override fun interrupted() = onMain {
        saying = ""
        spare.clear()
        hush()
    }

    private fun hush() {
        voice?.hush()
        sky.session?.silence()
    }

    override fun closed(detail: String) = onMain { end(detail) }

    /** The phone hearing its own voice. Short phrases always count as the person’s. */
    private fun echoed(heard: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        return said.any { (time, line) -> now - time < 20_000 && Echo.of(heard, line) }
    }

    /** One sentence after another with the phone’s recogniser. Blu answers in its own voice. */
    private suspend fun follow(sentence: suspend () -> String?) {
        opened = true
        val audio = sky.getSystemService(AudioManager::class.java)
        var failed = 0
        while (true) {
            // Words from Blu, a song or a video are not the person’s.
            while (sky.speaking || audio.isMusicActive || reviewing() && !choosing()) {
                if (idle()) return end("")
                delay(80)
            }
            if (idle()) return end("")
            val from = SystemClock.elapsedRealtime()
            val said = sentence()
            if (said.isNullOrBlank()) {
                failed = if (SystemClock.elapsedRealtime() - from < 500) failed + 1 else 0
                if (failed >= 4) return end("Listening stopped. Tap the mic to try again.")
                delay(200)
                continue
            }
            failed = 0
            take(Commands.tapRequest(said, sky.wake).ifBlank { said })
            if (leaving) return
            begin("", listOf(words))
            delay(120)
        }
    }

    private fun idle() = SystemClock.elapsedRealtime() - active > QUIET && !working && !busy()

    private suspend fun sentence(phone: LocalVoice): String? = suspendCancellableCoroutine { next ->
        var early: Job? = null
        fun done(words: String?) {
            early?.cancel()
            sky.level = 0f
            if (next.isActive) next.resumeWith(Result.success(words))
        }
        next.invokeOnCancellation {
            early?.cancel()
            phone.cancel()
        }
        phone.start(
            object : LocalVoice.Feedback {
                override fun ready() {
                    if (!working) sky.show("Listening…")
                }

                override fun level(rmsDb: Float) {
                    sky.level = ((rmsDb + 2) / 12).coerceIn(0f, 1f)
                }

                override fun processing() = Unit
            },
            { words ->
                active = SystemClock.elapsedRealtime()
                if (!working) sky.show(words)
                // A finished command starts now instead of after the service’s own long pause.
                early?.cancel()
                early = QuickEnd.wait(words)?.let { pause -> scope.launch { delay(pause); phone.finish() } }
            },
            { done(it) },
            { done(null) },
        )
    }

    private suspend fun record() {
        check(sky.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val bytes = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(bytes > 0)
        val mic =
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(bytes * 2, 16384),
            )
        val cancel =
            if (AcousticEchoCanceler.isAvailable())
                runCatching { AcousticEchoCanceler.create(mic.audioSessionId)?.apply { enabled = true } }.getOrNull()
            else null
        val frames = SpeechFrames.open(sky.assets)
        var plain = SpeechBoundary()
        // The start of a sentence is only recognised as speech a moment later.
        val past = PreRoll(RATE / 2)
        val data = ShortArray(640)
        var sending = false
        try {
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            var last = SystemClock.elapsedRealtime()
            while (true) {
                currentCoroutineContext().ensureActive()
                if (leaving) return
                val n = mic.read(data, 0, data.size, AudioRecord.READ_NON_BLOCKING)
                val now = SystemClock.elapsedRealtime()
                check(n >= 0 && valid())
                if (n == 0) {
                    check(now - last < 2300)
                    delay(12)
                    continue
                }
                last = now
                var energy = 0L
                for (i in 0 until n) energy += data[i] * data[i]
                val rms = sqrt(energy.toDouble() / n)
                sky.level = (rms / 1800).toFloat().coerceIn(0f, 1f)
                // Without echo cancelling the phone would only hear itself.
                val deaf = cancel?.enabled != true && (voice?.speaking == true || sky.speaking)
                val end = if (deaf) false else frames?.end(data, 0, n) ?: plain.end(rms, n)
                val speech = !deaf && (frames?.speech ?: plain.speech)
                if (speech) {
                    active = now
                    if (!sending) {
                        sending = true
                        past.drain { pcm, count -> ear?.feed(pcm, 0, count) }
                    }
                    ear?.feed(data, 0, n)
                } else past.add(data, n)
                if (end || deaf && sending) {
                    if (sending) ear?.pause()
                    sending = false
                    frames?.again()
                    plain = SpeechBoundary()
                }
                if (now - active > QUIET && withContext(Dispatchers.Main) { idle() }) {
                    withContext(Dispatchers.Main) { end("") }
                    return
                }
            }
        } finally {
            cancel?.release()
            mic.release()
            data.fill(0)
            past.clear()
            frames?.close()
        }
    }

    companion object {
        /** Null when a connected assistant already hears by itself, or the phone has no speech service. */
        fun phone(sky: Sky): ((LiveChat) -> suspend () -> String?)? {
            if (android.os.Build.VERSION.SDK_INT < 31 || CloudVoice.listens || !sky.hearing.ready && !sky.prefs.getBoolean("androidSpeech", true)) return null
            if (dev.mufasaxz.freefall.control.BluControl.accountName == null) return null
            if (!sky.hearing.ready && !android.speech.SpeechRecognizer.isRecognitionAvailable(sky)) return null
            return { chat ->
                val voice = LocalVoice(sky, network = true, backup = true)
                voice.language = requireNotNull(SpeechLanguage.parse(if (sky.indianEnglish) "en-IN" else "en-US"));
                { chat.sentence(voice) }
            }
        }

        private const val RATE = 16000
        private const val QUIET = 60_000L
        private const val LIMIT = 45_000L
        private const val MAX_SPARE = LiveTalk.VOICE_RATE * 2 * 40
        private val STOP = setOf("ruko", "ruk jao", "bas", "bas karo", "rehne do", "रुको", "रुक जाओ", "बस", "बस करो", "रहने दो")
        private val HANG_UP = setOf("stop listening", "goodbye", "bye", "bye bye", "goodbye blu", "bye blu", "that's all", "sunna band karo", "सुनना बंद करो")
        private val CONSENT =
            Regex("""(?i)(?:(?:tap|click|press|choose|select|hit)\b(?: on)?(?: the)?\W*)?(?:yes|confirm|ok(?:ay)?|sure|allow|accept|go ahead|(?:yes,? )?send(?: it)?)(?: button)?\W*""")
    }
}

/** The last moments of sound before somebody started to speak. */
internal class PreRoll(size: Int) {
    private val data = ShortArray(size)
    private var at = 0
    private var filled = 0

    fun add(pcm: ShortArray, count: Int) {
        for (i in 0 until count) {
            data[at] = pcm[i]
            at = (at + 1) % data.size
        }
        filled = minOf(data.size, filled + count)
    }

    fun drain(next: (ShortArray, Int) -> Unit) {
        if (filled == 0) return
        val out = ShortArray(filled) { data[(at - filled + it + data.size) % data.size] }
        next(out, out.size)
        clear()
    }

    fun clear() {
        data.fill(0)
        filled = 0
    }
}

/** Freefall’s own words coming back through the microphone. */
internal object Echo {
    private fun words(text: String) = text.lowercase().split(Regex("""[^\p{L}\p{M}\p{N}]+""")).filter(String::isNotEmpty)

    /** Only long, nearly complete matches. “Open the Downloads folder” after a question about it is a request. */
    fun of(heard: String, said: String): Boolean {
        val mine = words(said)
        val theirs = words(heard)
        if (theirs.size < 4 || theirs.size < 6 && theirs.size < mine.size) return false
        // “Whats app” and “WhatsApp” are the same words, only split another way.
        if (theirs.joinToString("") == mine.joinToString("")) return true
        val left = mine.toMutableList()
        return theirs.count(left::remove) >= theirs.size * .8
    }
}
