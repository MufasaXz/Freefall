package dev.mufasaxz.freefall

import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.format.Formatter
import java.io.*
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject

/**
 * One bounded window per direction per link. Android keeps the destination pending until verified.
 */
internal class PairedFiles(
    private val sky: Sky,
    private val mesh: Mesh,
    private val scope: CoroutineScope,
) {
    private class Transfer(val id: String) {
        val events = Channel<JSONObject>(WINDOW + 2)
        var job: Job? = null
    }

    private val inbound = mutableMapOf<Mesh.Link, Transfer>()
    private val outbound = mutableMapOf<Mesh.Link, Transfer>()
    private val trusted = mutableSetOf<Mesh.Link>()
    private var reviewing: Mesh.Link? = null

    private fun live(link: Mesh.Link) = scope.isActive && sky.unlocked && link in mesh.peers.values

    fun auto(link: Mesh.Link) = live(link) && !sky.reviews && link in trusted

    fun allow(link: Mesh.Link, yes: Boolean) {
        if (yes && live(link) && !sky.reviews) trusted.add(link) else trusted.remove(link)
    }

    fun drop(link: Mesh.Link) {
        trusted.remove(link)
        if (reviewing === link) reviewing = null
        inbound.remove(link)?.job?.cancel()
        outbound.remove(link)?.job?.cancel()
    }

    fun clear() {
        (trusted + inbound.keys + outbound.keys).toList().forEach(::drop)
    }

    private fun send(link: Mesh.Link, data: JSONObject) {
        check(live(link))
        link.send(data.toString())
    }

    fun send(
        uri: Uri,
        targets: Map<String, Mesh.Link>,
        complete: () -> Unit = {},
        captureId: String? = null,
        finished: (Boolean) -> Unit = {},
    ) {
        if (
            uri.scheme != "content" ||
                targets.isEmpty() ||
                targets.any { (n, l) -> mesh.peers[n] !== l || !live(l) || l in outbound }
        ) {
            complete()
            finished(false)
            return sky.show("Check the phone connections and try again.")
        }
        val entries =
            targets.mapValues { (_, link) ->
                Transfer(UUID.randomUUID().toString()).also { outbound[link] = it }
            }
        var verified = 0
        sky.fileMotion(ActivityArt.SEND, targets.size)
        val results = mutableListOf<String>()
        val group =
            scope.launch(start = CoroutineStart.LAZY) {
                supervisorScope {
                    targets
                        .map { (name, link) ->
                            val transfer = entries.getValue(name)
                            launch(start = CoroutineStart.LAZY) {
                                    var success = false
                                    try {
                                        val (file, length) =
                                            withContext(Dispatchers.IO) { metadata(uri) }
                                        check(length in -1..LIMIT)
                                        sky.show("Waiting for $name…")
                                        send(
                                            link,
                                            frame("offer", transfer.id)
                                                .put("file", file)
                                                .put("size", length)
                                                .put("capture", captureId)
                                                .put("copies", targets.size),
                                        )
                                        transfer.expect("ready", wait = 45000)
                                        withContext(Dispatchers.IO) {
                                            requireNotNull(sky.contentResolver.openInputStream(uri))
                                                .buffered(BLOCK)
                                                .use { input ->
                                                    transfer.pump(input, length) {
                                                        messages,
                                                        progress ->
                                                        withContext(Dispatchers.Main) {
                                                            messages.forEach { send(link, it) }
                                                            if (progress >= 0)
                                                                sky.show(
                                                                    "Sending to $name · $progress%"
                                                                )
                                                        }
                                                    }
                                                }
                                        }
                                        success = true
                                        verified++
                                    } catch (_: Exception) {
                                        runCatching { send(link, frame("abort", transfer.id)) }
                                    } finally {
                                        if (outbound[link] === transfer) outbound.remove(link)
                                        results.add(
                                            if (success) "Saved on $name"
                                            else "Couldn’t verify $name"
                                        )
                                    }
                                }
                                .also {
                                    transfer.job = it
                                    it.start()
                                }
                        }
                        .joinAll()
                }
                if (sky.unlocked && isActive) sky.show(results.joinToString("  ·  "))
            }
        group.invokeOnCompletion {
            entries.forEach { (n, t) ->
                targets[n]?.let { l -> if (outbound[l] === t) outbound.remove(l) }
            }
            complete()
            if (sky.fileArt == ActivityArt.SEND)
                sky.fileMotion(ActivityArt.SEND, targets.size, 1600)
            finished(it == null && verified == targets.size)
        }
        group.start()
    }

    private suspend fun Transfer.expect(action: String, index: Int = -1, wait: Long = 18000) {
        val receipt = withTimeout(wait) { events.receive() }
        check(receipt.getString("op") == action && (index < 0 || receipt.getInt("index") == index))
    }

    private suspend fun Transfer.pump(
        input: InputStream,
        length: Long,
        write: suspend (List<JSONObject>, Int) -> Unit,
    ) {
        val digest = MessageDigest.getInstance("SHA-256")
        var index = 0
        var total = 0L
        var reported = -5
        val buffer = ByteArray(BLOCK)
        while (true) {
            currentCoroutineContext().ensureActive()
            val batch = ArrayList<JSONObject>(WINDOW)
            for (i in 0 until WINDOW) {
                val n = input.read(buffer)
                if (n == -1) break
                total += n
                require(n > 0 && total <= LIMIT && (length < 0 || total <= length))
                digest.update(buffer, 0, n)
                batch.add(
                    frame("data", id).put("index", index++).put("bytes", encoded(buffer.copyOf(n)))
                )
            }
            if (batch.isEmpty()) break
            batch.forEach { it.put("until", index) }
            val percent = if (length > 0) (total * 100 / length).toInt() else -1
            val progress = if (percent >= reported + 5) percent.also { reported = it } else -1
            write(batch, progress)
            expect("ack", index)
        }
        check(length < 0 || length == total)
        write(
            listOf(
                frame("finish", id)
                    .put("index", index)
                    .put("size", total)
                    .put("digest", encoded(digest.digest()))
            ),
            -1,
        )
        expect("saved")
    }

    private fun metadata(uri: Uri): Pair<String, Long> {
        val type = runCatching { sky.contentResolver.getType(uri) }.getOrNull()
        val ext =
            type?.let { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        val fallback = "Shared file" + (ext?.let { ".$it" } ?: "")
        return runCatching {
                sky.contentResolver
                    .query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null,
                        null,
                        null,
                    )
                    ?.use {
                        if (!it.moveToFirst()) return@use null
                        val file = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val size = it.getColumnIndex(OpenableColumns.SIZE)
                        safeName(if (file >= 0) it.getString(file) ?: fallback else fallback) to
                            if (size >= 0 && !it.isNull(size)) it.getLong(size) else -1L
                    }
            }
            .getOrNull() ?: (fallback to -1L)
    }

    fun receive(name: String, link: Mesh.Link, packet: JSONObject) {
        if (!live(link)) return
        val id = packet.getString("id")
        if (id.length != 36 || UUID.fromString(id).toString() != id) return
        val action = packet.getString("op")
        if (action != "offer") {
            val transfer =
                when (action) {
                    "data",
                    "finish",
                    "abort" -> inbound[link]
                    "ready",
                    "ack",
                    "saved",
                    "reject" -> outbound[link]
                    else -> null
                } ?: return
            if (transfer.id != id) return
            if (action == "abort" || !transfer.events.trySend(packet).isSuccess)
                transfer.job?.cancel()
            return
        }
        val length = packet.getLong("size")
        val file = safeName(packet.getString("file"))
        val capture = packet.optString("capture")
        val expected =
            mesh.history.expects(link, capture) &&
                file.substringAfterLast('.').lowercase() in
                    setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "gif") &&
                length in 1..(40L * 1024 * 1024)
        val asked = mesh.search.expects(link, capture)
        val allowed = auto(link) || (expected || asked) && !sky.reviews
        if (length !in -1..LIMIT || link in inbound || (!allowed && reviewing != null)) {
            send(link, frame("reject", id))
            return
        }
        val copies = packet.optInt("copies", 1).coerceIn(1, 2)
        val transfer = Transfer(id)
        inbound[link] = transfer
        transfer.job =
            scope.launch {
                try {
                    if (!allowed) {
                        reviewing = link
                        val decision = CompletableDeferred<Boolean>()
                        val title = "Receive from $name?"
                        val size =
                            if (length < 0) "Up to 512 MB"
                            else Formatter.formatShortFileSize(sky, length)
                        val detail = "$file · $size\nSave in Downloads / Freefall?"
                        val yes: () -> Unit = { decision.complete(true) }
                        val no: () -> Unit = { decision.complete(false) }
                        val ui = sky.ui
                        if (ui != null) ui.confirmPhone(link, title, detail, no, yes)
                        else sky.screen?.confirm(title, detail, yes, no) ?: no()
                        check(withTimeoutOrNull(40000) { decision.await() } == true)
                        if (reviewing === link) reviewing = null
                    }
                    check(live(link))
                    sky.fileMotion(ActivityArt.RECEIVE, copies)
                    val saved = save(transfer, link, file, length)
                    if (expected) mesh.history.received(link, capture, saved)
                    send(link, frame("saved", id))
                    sky.show("Received $file from $name.")
                    if (asked) mesh.search.received(link, capture, saved)
                } catch (_: Exception) {
                    runCatching { send(link, frame("reject", id)) }
                    if (asked) mesh.search.received(link, capture, null)
                } finally {
                    if (sky.fileArt == ActivityArt.RECEIVE)
                        sky.fileMotion(ActivityArt.RECEIVE, copies, 1900)
                    if (inbound[link] === transfer) inbound.remove(link)
                    if (reviewing === link) {
                        reviewing = null
                        sky.ui?.dismissPhone(link)
                    }
                }
            }
    }

    private suspend fun save(transfer: Transfer, link: Mesh.Link, file: String, length: Long) =
        withContext(Dispatchers.IO) {
            val resolver = sky.contentResolver
            val volume = Environment.getExternalStorageDirectory()
            require(length < 0 || volume.usableSpace > length + 16L * 1024 * 1024)
            val spec =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, file)
                    put(
                        MediaStore.MediaColumns.MIME_TYPE,
                        android.webkit.MimeTypeMap.getSingleton()
                            .getMimeTypeFromExtension(file.substringAfterLast('.', "").lowercase())
                            ?: "application/octet-stream",
                    )
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/Freefall",
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            val uri =
                requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, spec))
            var published = false
            try {
                requireNotNull(resolver.openOutputStream(uri)).buffered(BLOCK).use { out ->
                    val receiver = FileWindow(length, out)
                    withContext(Dispatchers.Main) { send(link, frame("ready", transfer.id)) }
                    while (true) {
                        val packet = withTimeout(20000L) { transfer.events.receive() }
                        if (packet.getString("op") == "finish") {
                            receiver.verify(packet)
                            break
                        }
                        val ack = receiver.append(packet) ?: continue
                        withContext(Dispatchers.Main) {
                            send(link, frame("ack", transfer.id).put("index", ack))
                        }
                    }
                }
                withContext(Dispatchers.Main) { check(live(link) && inbound[link] === transfer) }
                ensureActive()
                check(
                    resolver.update(
                        uri,
                        ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                        null,
                        null,
                    ) == 1
                )
                published = true
                uri
            } finally {
                if (!published) runCatching { resolver.delete(uri, null, null) }
            }
        }

    companion object {
        const val LIMIT = 512L * 1024 * 1024
        const val BLOCK = 16384
        const val WINDOW = 12

        private fun frame(action: String, id: String) =
            JSONObject().put("type", "stream").put("op", action).put("id", id)

        internal fun encoded(bytes: ByteArray): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        internal fun safeName(value: String) =
            value
                .take(120)
                .replace(Regex("""[^\p{L}\p{M}\p{N} ._()-]"""), "_")
                .trim(' ', '.')
                .ifBlank { "Shared file" }
    }
}

/** Nearby may reorder byte payloads. Reject duplicate chunks, gaps and mismatched final sizes. */
internal class FileWindow(private val length: Long, private val output: OutputStream) {
    private val digest = MessageDigest.getInstance("SHA-256")
    private var total = 0L
    private var index = 0
    private var end = 0
    private val pending = mutableMapOf<Int, ByteArray>()

    fun append(packet: JSONObject): Int? {
        val until = packet.getInt("until")
        val n = packet.getInt("index")
        require(
            until in (index + 1)..(index + PairedFiles.WINDOW) &&
                (pending.isEmpty() || until == end)
        )
        require(n in index until until && n !in pending)
        val data = Base64.getUrlDecoder().decode(packet.getString("bytes"))
        require(data.size in 1..PairedFiles.BLOCK)
        total += data.size
        require(total <= PairedFiles.LIMIT && (length < 0 || total <= length))
        pending[n] = data
        end = until
        if (pending.size != end - index) return null
        while (index < end) {
            val chunk = pending.remove(index++)!!
            output.write(chunk)
            digest.update(chunk)
        }
        return index
    }

    fun verify(packet: JSONObject) {
        require(
            pending.isEmpty() &&
                packet.getInt("index") == index &&
                packet.getLong("size") == total &&
                (length < 0 || total == length) &&
                packet.getString("digest") == PairedFiles.encoded(digest.digest())
        )
    }
}
