package dev.mufasaxz.freefall

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** Plays an answer while it is still being spoken by the model, with the sound Blu and Ultron have. */
internal class LiveVoice(private val sky: Sky, private val rate: Int) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pieces = Channel<ByteArray>(Channel.UNLIMITED)
    @Volatile private var track: AudioTrack? = null
    @Volatile private var until = 0L
    @Volatile private var turn = 0

    val speaking
        get() = SystemClock.elapsedRealtime() < until

    init {
        scope.launch { runCatching { play() } }
    }

    fun add(pcm: ByteArray) {
        if (pcm.size > 1) pieces.trySend(pcm)
    }

    /** Someone spoke over the answer. */
    fun hush() {
        turn++
        while (pieces.tryReceive().isSuccess) Unit
        until = 0
        track?.let { runCatching { it.pause(); it.flush() } }
    }

    private suspend fun play() {
        val room = if (sky.ultron) StudioVoice.room(sky) else null
        // The room is worked out in larger pieces, which is much less work.
        val least = rate * 2 * (if (room == null) 100 else 260) / 1000
        val sound = StudioVoice.Stream(rate, room)
        var heard = turn
        var held = ByteArray(0)
        while (true) {
            val next = if (held.isEmpty()) pieces.receive() else withTimeoutOrNull(220) { pieces.receive() }
            if (turn != heard) {
                heard = turn
                held = ByteArray(0)
                sound.rest()
            }
            held += next ?: ByteArray(0)
            if (next != null && held.size < least) continue
            val voice = FloatArray(held.size / 2) { ((held[it * 2 + 1].toInt() shl 8) or (held[it * 2].toInt() and 255)) / 32768f }
            held = ByteArray(0)
            write(sound.next(voice), heard)
            if (next == null) write(sound.rest(), heard)
        }
    }

    private fun write(voice: FloatArray, from: Int) {
        if (voice.isEmpty() || from != turn || !sky.unlocked) return
        val out = track ?: open().also { track = it }
        if (out.playState != AudioTrack.PLAYSTATE_PLAYING) out.play()
        val samples = ShortArray(voice.size) { (voice[it] * 32767f).toInt().toShort() }
        until = maxOf(until, SystemClock.elapsedRealtime() + 60) + 1000L * samples.size / StudioVoice.RATE
        var at = 0
        while (at < samples.size && from == turn) {
            val n = out.write(samples, at, minOf(4800, samples.size - at), AudioTrack.WRITE_BLOCKING)
            if (n <= 0) return
            at += n
        }
    }

    private fun open() =
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(StudioVoice.RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(StudioVoice.RATE / 2)
            .build()

    override fun close() {
        turn++
        until = 0
        pieces.close()
        scope.cancel()
        track?.let { runCatching { it.pause(); it.flush(); it.release() } }
        track = null
    }
}
