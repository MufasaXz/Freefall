package dev.mufasaxz.skydive

import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream

/** Only data files come from the network. Each download is pinned before extraction. */
class VoicePacks(private val home: File) {
    enum class Pack(val title: String, val url: String, val size: Long, val sha: String) {
        WAKE(
            "Wake detection",
            "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
            41205931,
            "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498",
        ),
        COMMANDS(
            "Speech recognition",
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.en-q5_1.bin",
            59721011,
            "4baf70dd0d7c4247ba2b81fafd9c01005ac77c2f9ef064e00dcf195d0e2fdd2f",
        ),
        SPEAKER(
            "Spoken replies",
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-ljspeech-medium.tar.bz2",
            67169893,
            "3dfb4b759d8be032a4903a9538d128b0fda2a06ab1de6cbc2d93a97e2dd83dba",
        ),
    }

    companion object {
        private val lock = Mutex()
    }

    private val voice = File(home, "voice-015")
    private val narrator = File(home, "lj-medium-1")
    private val commands = File(voice, "commands.bin")

    fun installed(p: Pack): Boolean =
        when (p) {
            Pack.WAKE ->
                File(voice, "ready-v3").exists() &&
                    File(voice, "am/final.mdl").length() == 15962575L &&
                    File(voice, "graph/Gr.fst").length() == 24013795L &&
                    File(voice, "graph/HCLr.fst").length() == 22416994L
            Pack.COMMANDS -> commands.length() == p.size && File(voice, "ready-v3").exists()
            Pack.SPEAKER ->
                File(narrator, "ready").exists() &&
                    File(narrator, "en_US-ljspeech-medium.onnx").length() == 63531507L &&
                    File(narrator, "espeak-ng-data/phondata").isFile &&
                    File(narrator, "tokens.txt").isFile
        }

    suspend fun ensure(report: suspend (String) -> Unit) = lock.withLock {
        for (p in Pack.entries) {
            if (installed(p)) continue
            val partial = File(home, p.name + ".partial")
            if (home.usableSpace < 160_000_000L) throw IOException("storage")
            for (attempt in 1..3) {
                currentCoroutineContext().ensureActive()
                try {
                    if (partial.length() >= p.size) partial.delete()
                    download(p, partial, report)
                    report("Installing ${p.title.lowercase()}…")
                    install(p, partial)
                    check(installed(p))
                    partial.delete()
                    break
                } catch (e: IOException) {
                    if (attempt == 3) throw e
                    report("Connection interrupted · Retrying ${p.title.lowercase()}…")
                    delay(2000L * attempt)
                }
            }
        }
    }

    private suspend fun download(p: Pack, file: File, report: suspend (String) -> Unit) {
        report("Downloading ${p.title.lowercase()}…")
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
            var percent = -1L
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
                        if (total * 100 / p.size != percent) {
                            percent = total * 100 / p.size
                            report("${p.title} · ${p.ordinal+1}/3 · $percent%")
                        }
                    }
                }
            }
            if (total != p.size) throw EOFException()
        } finally {
            connection.disconnect()
        }
    }

    private fun File.outputStreamFor(append: Boolean) = FileOutputStream(this, append).buffered()

    internal suspend fun install(pack: Pack, file: File) {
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
            Pack.WAKE -> {
                val marker = File(voice, "ready-v3")
                marker.delete()
                ZipInputStream(file.inputStream().buffered()).use { z ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = z.nextEntry ?: break
                        if (!entry.isDirectory) extract(z, entry.name, voice)
                    }
                }
                marker.createNewFile()
            }
            Pack.COMMANDS -> {
                voice.mkdirs()
                if (!file.renameTo(commands)) throw IOException("Could not install speech model")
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
