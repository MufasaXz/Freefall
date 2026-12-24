package dev.mufasaxz.freefall

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Lines Blu says word for word every time, recorded in advance in each voice. They play instantly,
 * offline and without spending anyone’s allowance.
 */
internal object Recordings {
    val voices = setOf("cute", "boy", "butler")

    fun name(words: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(Words.plain(words).replace('’', '\'').toByteArray())
            .take(6)
            .joinToString("") { "%02x".format(it) }

    fun path(voice: String, words: String) = "voice/$voice/${name(words)}.ogg"

    fun has(context: Context, voice: String, words: String) =
        runCatching { context.assets.openFd(path(voice, words)).close() }.isSuccess

    /** Mono samples and their rate, or null when this line has no recording. */
    fun read(context: Context, voice: String, words: String): Pair<FloatArray, Int>? =
        runCatching {
                context.assets.openFd(path(voice, words)).use { file ->
                    val source = MediaExtractor()
                    try {
                        source.setDataSource(file.fileDescriptor, file.startOffset, file.length)
                        decode(source)
                    } finally {
                        source.release()
                    }
                }
            }
            .getOrNull()

    private fun decode(source: MediaExtractor): Pair<FloatArray, Int> {
        source.selectTrack(0)
        val format = source.getTrackFormat(0)
        val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val parts = mutableListOf<FloatArray>()
            val info = MediaCodec.BufferInfo()
            var fed = false
            val deadline = System.nanoTime() + 4_000_000_000L
            while (System.nanoTime() < deadline) {
                if (!fed) {
                    val i = codec.dequeueInputBuffer(5000)
                    if (i >= 0) {
                        val size = source.readSampleData(requireNotNull(codec.getInputBuffer(i)), 0)
                        fed = size < 0
                        codec.queueInputBuffer(
                            i,
                            0,
                            maxOf(0, size),
                            maxOf(0L, source.sampleTime),
                            if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0,
                        )
                        if (!fed) source.advance()
                    }
                }
                val out = codec.dequeueOutputBuffer(info, 5000)
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (out >= 0) {
                    val data = requireNotNull(codec.getOutputBuffer(out))
                    data.position(info.offset).limit(info.offset + info.size)
                    val pcm = data.order(ByteOrder.nativeOrder()).asShortBuffer()
                    parts += FloatArray(pcm.remaining() / channels) { pcm.get(it * channels) / 32768f }
                    codec.releaseOutputBuffer(out, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        val all = FloatArray(parts.sumOf { it.size })
                        var at = 0
                        for (p in parts) {
                            p.copyInto(all, at)
                            at += p.size
                        }
                        check(all.isNotEmpty())
                        return all to rate
                    }
                }
            }
            error("Recording didn’t finish decoding")
        } finally {
            codec.release()
        }
    }
}

/** Keeps the last few generated replies in memory, so hearing one again costs nothing. */
internal class SpokenCache(private val limit: Int = 12) {
    private val kept =
        object : LinkedHashMap<String, FloatArray>(16, .75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>) = size > limit
        }

    @Synchronized operator fun get(key: String) = kept[key]

    @Synchronized
    operator fun set(key: String, samples: FloatArray) {
        kept[key] = samples
    }

    @Synchronized fun clear() = kept.clear()
}
