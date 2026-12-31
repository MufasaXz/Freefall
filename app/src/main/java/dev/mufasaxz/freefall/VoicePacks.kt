package dev.mufasaxz.freefall

import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream

/** Only data files come from the network. Each download is pinned before extraction. */
internal class VoicePacks(private val home: File) {
    internal interface Download {
        val key: String
        val url: String
        val size: Long
        val sha: String
    }

    internal enum class Pack(override val url: String, override val size: Long, override val sha: String) : Download {
        WAKE(
            "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
            41205931,
            "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498",
        ),
        SPEAKER(
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-ljspeech-medium.tar.bz2",
            67169893,
            "3dfb4b759d8be032a4903a9538d128b0fda2a06ab1de6cbc2d93a97e2dd83dba",
        ),
        INDIA(
            "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip",
            37573330,
            "20663dcac4d5cb783a579c54d98339344a688e4ec6e1b4a4b059fd1235454cc7",
        );

        override val key get() = name
    }

    companion object {
        private val lock = Mutex()
    }

    private val voice = File(home, "voice-015")
    private val india = File(home, "voice-in-04")

    fun wakeDirectory(indian: Boolean) = if (indian) india else voice

    private val narrator = File(home, "lj-medium-1")
    private val hearing = File(home, "hearing")

    fun file(pack: SpeechPack) = File(hearing, pack.file)

    /** Files are renamed into place after their digest was checked, so the size is enough here. */
    fun heard(spoken: List<String>) = SpeechPacks.needed(spoken).all(::installed)

    /** Frees the space of languages that are no longer chosen, and of the recognizer used before. */
    fun tidy(spoken: List<String>) {
        if (!heard(spoken)) return
        val keep = SpeechPacks.needed(spoken).map { it.file }
        (SpeechPacks.all + SpeechPacks.LANGUAGE).filter { it.file !in keep }.forEach { file(it).delete() }
        File(voice, "commands.bin").delete()
    }

    fun installed(p: Download): Boolean =
        when (p) {
            is SpeechPack -> file(p).length() == p.full
            Pack.WAKE ->
                File(voice, "ready-v3").exists() &&
                    File(voice, "am/final.mdl").length() == 15962575L &&
                    File(voice, "graph/Gr.fst").length() == 24013795L &&
                    File(voice, "graph/HCLr.fst").length() == 22416994L
            Pack.INDIA ->
                File(india, "ready-v3").exists() &&
                    File(india, "am/final.mdl").length() == 13767397L &&
                    File(india, "graph/Gr.fst").length() == 24029637L &&
                    File(india, "graph/HCLr.fst").length() == 10419698L
            Pack.SPEAKER ->
                File(narrator, "ready").exists() &&
                    File(narrator, "en_US-ljspeech-medium.onnx").length() == 63531507L &&
                    File(narrator, "espeak-ng-data/phondata").isFile &&
                    File(narrator, "tokens.txt").isFile
            else -> false
        }

    /** One percentage for the remaining set, including bytes from resumable transfers. */
    internal class Progress(private val total: Long) {
        private var previous = -1

        fun update(bytes: Long): DownloadStep? {
            val step = DownloadStep.bytes(bytes, total)
            if (step.percent <= previous) return null
            previous = step.percent
            return step
        }

        fun retry(): DownloadStep {
            val step = DownloadStep(previous, "Connection interrupted · Retrying…")
            previous = -1
            return step
        }
    }

    internal suspend fun ensure(
        indian: Boolean = false,
        speaker: Boolean = true,
        spoken: List<String> = listOf("en"),
        report: suspend (DownloadStep) -> Unit,
    ) = fetch(listOfNotNull(if (indian) Pack.INDIA else Pack.WAKE, Pack.SPEAKER.takeIf { speaker }) + SpeechPacks.needed(spoken), report)

    /** Only what is needed to understand [spoken]. */
    internal suspend fun ensureHearing(spoken: List<String>, report: suspend (DownloadStep) -> Unit) =
        fetch(SpeechPacks.needed(spoken), report)

    private suspend fun fetch(wanted: List<Download>, report: suspend (DownloadStep) -> Unit) =
        lock.withLock {
            val pending = wanted.filterNot(::installed)
            if (pending.isEmpty()) return@withLock
            val progress = Progress(pending.sumOf { it.size })
            progress.update(0)?.let { report(it) }
            var completed = 0L
            for (p in pending) {
                val partial = File(home, p.key + ".partial")
                if (home.usableSpace < 160_000_000L) throw IOException("storage")
                for (attempt in 1..3) {
                    currentCoroutineContext().ensureActive()
                    try {
                        if (partial.length() > p.size) partial.delete()
                        if (partial.length() < p.size) {
                            download(p, partial) { bytes ->
                                progress.update(completed + bytes)?.let { report(it) }
                            }
                        }
                        if (p == pending.last()) report(DownloadStep.finishing())
                        install(p, partial)
                        check(installed(p))
                        completed += p.size
                        partial.delete()
                        break
                    } catch (e: IOException) {
                        if (partial.length() >= p.size) partial.delete()
                        if (attempt == 3) throw e
                        report(progress.retry())
                        delay(2000L * attempt)
                    }
                }
            }
            report(DownloadStep.complete())
        }

    private suspend fun download(p: Download, file: File, report: suspend (Long) -> Unit) {
        report(file.length())
        val connection = URL(p.url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 20000
            connection.readTimeout = 35000
            connection.setRequestProperty("Accept-Encoding", "identity")
            val offset = file.length()
            if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
            val status = connection.responseCode
            val append =
                status == 206 &&
                    connection.getHeaderField("Content-Range")?.startsWith("bytes $offset-") == true
            if (status != 200 && !append) {
                file.delete()
                throw IOException("Download $status")
            }
            var total = if (append) offset else 0L
            connection.inputStream.use { input ->
                file.outputStreamFor(append).use { out ->
                    val data = ByteArray(131072)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(data)
                        if (n < 0) break
                        total += n
                        if (total > p.size) throw IOException("Unexpected model size")
                        out.write(data, 0, n)
                        report(total)
                    }
                }
            }
            if (total != p.size) throw EOFException()
        } finally {
            connection.disconnect()
        }
    }

    private fun File.outputStreamFor(append: Boolean) = FileOutputStream(this, append).buffered()

    internal suspend fun install(pack: Download, file: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(131072)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        if (
            file.length() != pack.size ||
                digest.digest().joinToString("") { "%02x".format(it) } != pack.sha
        )
            throw IOException("Model verification failed")

        fun extract(input: InputStream, path: String, dir: File) {
            val name = path.substringAfter('/', "")
            require(name.isNotEmpty() && !name.startsWith('/') && ".." !in name.split('/'))
            val target = File(dir, name)
            require(target.canonicalPath.startsWith(dir.canonicalPath + File.separator))
            target.parentFile!!.mkdirs()
            target.outputStream().buffered().use { input.copyTo(it, 65536) }
        }
        when (pack) {
            Pack.WAKE,
            Pack.INDIA -> {
                val directory = wakeDirectory(pack == Pack.INDIA)
                val marker = File(directory, "ready-v3")
                marker.delete()
                ZipInputStream(file.inputStream().buffered()).use { z ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = z.nextEntry ?: break
                        if (!entry.isDirectory) extract(z, entry.name, directory)
                    }
                }
                marker.createNewFile()
            }
            is SpeechPack -> {
                hearing.mkdirs()
                val target = file(pack)
                val unpacked = File(hearing, "${pack.file}.part")
                try {
                    GZIPInputStream(file.inputStream().buffered(131072)).use { input ->
                        unpacked.outputStream().buffered(131072).use { out ->
                            val data = ByteArray(131072)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(data)
                                if (n < 0) break
                                out.write(data, 0, n)
                            }
                        }
                    }
                    if (unpacked.length() != pack.full || !unpacked.renameTo(target)) throw IOException("Could not install speech model")
                } finally {
                    unpacked.delete()
                }
            }
            Pack.SPEAKER -> {
                val marker = File(narrator, "ready")
                marker.delete()
                TarArchiveInputStream(
                        BZip2CompressorInputStream(file.inputStream().buffered(131072))
                    )
                    .use { tar ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val entry = tar.nextEntry ?: break
                            if (entry.isFile) extract(tar, entry.name, narrator)
                        }
                    }
                marker.createNewFile()
            }
        }
    }
}
