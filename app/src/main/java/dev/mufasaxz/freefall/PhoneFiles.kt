package dev.mufasaxz.freefall

import android.net.Uri
import android.os.SystemClock
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * File search between paired phones. The phone that owns the files searches its own names, and
 * sends only a file from the list it just offered. No path or address ever crosses the link.
 */
internal class PhoneFiles(
    private val sky: Sky,
    private val mesh: Mesh,
    private val scope: CoroutineScope,
) {
    sealed interface Answer {
        data object Waiting : Answer

        class Files(val files: List<FileFinder.Found>) : Answer

        class Problem(val reason: String) : Answer
    }

    private class Ask(val link: Mesh.Link, val id: String, val reply: (Answer) -> Unit) {
        var timer: Job? = null
        var fetching: String? = null
        var saved: ((Uri?) -> Unit)? = null
    }

    private class Offer(val id: String, val files: List<FileFinder.Found>, val at: Long)

    private var asking: Ask? = null
    private val offers = mutableMapOf<Mesh.Link, Offer>()
    private var reviewing: Mesh.Link? = null

    private fun name(link: Mesh.Link) = mesh.peers.entries.firstOrNull { it.value === link }?.key

    private fun send(link: Mesh.Link, op: String, id: String, more: JSONObject.() -> Unit = {}) =
        runCatching {
                check(name(link) != null)
                link.send(
                    JSONObject().put("type", "files").put("op", op).put("id", id).apply(more).toString()
                )
            }
            .isSuccess

    private fun wait(ask: Ask, millis: Long, reason: String) {
        ask.timer?.cancel()
        ask.timer =
            scope.launch {
                delay(millis)
                end(ask, reason)
            }
    }

    private fun end(ask: Ask, reason: String) {
        if (asking !== ask) return
        asking = null
        ask.timer?.cancel()
        ask.saved?.invoke(null) ?: ask.reply(Answer.Problem(reason))
    }

    fun drop(link: Mesh.Link) {
        offers.remove(link)
        if (reviewing === link) reviewing = null
        asking?.takeIf { it.link === link }?.let { end(it, "That phone disconnected.") }
    }

    fun clear() {
        offers.clear()
        reviewing = null
        asking?.timer?.cancel()
        asking = null
    }

    fun find(link: Mesh.Link, task: FileTask, reply: (Answer) -> Unit) {
        asking?.timer?.cancel()
        val peer = name(link) ?: return reply(Answer.Problem("That phone disconnected."))
        val ask = Ask(link, UUID.randomUUID().toString(), reply)
        asking = ask
        wait(ask, 12000, "$peer didn’t answer. Unlock it and update Freefall there.")
        if (!send(link, "find", ask.id) { put("name", task.name).put("kind", task.kind.name) })
            end(ask, "Couldn’t reach $peer.")
    }

    fun fetch(link: Mesh.Link, file: FileFinder.Found, saved: (Uri?) -> Unit) {
        val ask = asking?.takeIf { it.link === link } ?: return saved(null)
        ask.saved = saved
        ask.fetching = UUID.randomUUID().toString()
        // Large files keep their own progress, so this only guards against a missing start.
        wait(ask, 60000, "")
        if (!send(link, "fetch", ask.id) { put("item", file.remote).put("file", ask.fetching) })
            end(ask, "")
    }

    /** True for the single transfer this phone just asked for. */
    fun expects(link: Mesh.Link, id: String): Boolean {
        val ask = asking?.takeIf { it.link === link && id.isNotEmpty() && it.fetching == id } ?: return false
        ask.timer?.cancel()
        return true
    }

    fun received(link: Mesh.Link, id: String, uri: Uri?) {
        val ask = asking?.takeIf { it.link === link && id.isNotEmpty() && it.fetching == id } ?: return
        asking = null
        ask.timer?.cancel()
        ask.saved?.invoke(uri)
    }

    fun receive(link: Mesh.Link, packet: JSONObject) {
        val id = packet.getString("id")
        if (id.length != 36 || UUID.fromString(id).toString() != id) return
        when (packet.getString("op")) {
            "find" -> search(link, id, packet)
            "fetch" -> deliver(link, id, packet)
            else -> answer(link, id, packet)
        }
    }

    private fun answer(link: Mesh.Link, id: String, packet: JSONObject) {
        val ask = asking?.takeIf { it.link === link && it.id == id } ?: return
        val peer = name(link) ?: return
        when (packet.getString("op")) {
            "waiting" -> {
                wait(ask, 45000, "$peer didn’t allow the search.")
                ask.reply(Answer.Waiting)
            }
            "found" -> {
                ask.timer?.cancel()
                val rows = packet.getJSONArray("files")
                val files =
                    (0 until minOf(rows.length(), LIMIT)).map { i ->
                        val row = rows.getJSONObject(i)
                        FileFinder.Found(
                            PairedFiles.safeName(row.getString("name")),
                            row.optString("folder").take(80),
                            row.optLong("size"),
                            row.optLong("time"),
                            null,
                            null,
                            i,
                        )
                    }
                ask.reply(Answer.Files(files))
            }
            "declined" -> end(ask, "$peer declined the file request.")
            "access" -> end(ask, "Allow file access in Freefall on $peer, then ask again.")
            "busy" -> end(ask, "$peer is busy. Try again in a moment.")
            "gone" -> end(ask, "That file is no longer on $peer.")
        }
    }

    private fun search(link: Mesh.Link, id: String, packet: JSONObject) {
        val peer = name(link) ?: return
        val wanted = packet.getString("name").trim()
        if (wanted.length !in 2..150 || Apps.key(wanted).length < 2 || sky.guide) return
        val kind =
            FileTask.Kind.entries.firstOrNull { it.name == packet.optString("kind") }
                ?: FileTask.Kind.ANY
        if (!FileFinder.allowed(sky)) {
            sky.show("Allow file access so $peer can find files here.")
            send(link, "access", id)
            return
        }
        val task = FileTask(wanted, FileTask.Action.FIND, kind = kind)
        fun look() {
            scope.launch {
                val found =
                    withContext(Dispatchers.IO) { FileFinder.search(sky, task) }
                        .filter { it.size <= PairedFiles.LIMIT }
                        .take(LIMIT)
                if (name(link) == null || !sky.unlocked) return@launch
                offers[link] = Offer(id, found, SystemClock.elapsedRealtime())
                val rows = JSONArray()
                for (file in found)
                    rows.put(
                        JSONObject()
                            .put("name", file.name.take(150))
                            .put("folder", file.folder.take(80))
                            .put("size", file.size)
                            .put("time", file.modified)
                    )
                send(link, "found", id) { put("files", rows) }
                sky.show("$peer searched for $wanted.")
            }
        }
        if (mesh.permitsRoutine(link)) return look()
        if (reviewing != null) {
            send(link, "busy", id)
            return
        }
        reviewing = link
        var answered = false
        val asked =
            mesh.approve(
                link,
                "Let $peer look for a file?",
                "Freefall will search file names here for “$wanted” and send the one chosen on $peer.",
                reject = {
                    if (!answered && reviewing === link) {
                        answered = true
                        reviewing = null
                        send(link, "declined", id)
                    }
                },
            ) {
                if (!answered && reviewing === link) {
                    answered = true
                    reviewing = null
                    look()
                }
            }
        if (asked) send(link, "waiting", id)
        else {
            reviewing = null
            send(link, "busy", id)
        }
        scope.launch {
            delay(42000)
            if (!answered && reviewing === link) {
                answered = true
                reviewing = null
            }
        }
    }

    private fun deliver(link: Mesh.Link, id: String, packet: JSONObject) {
        val peer = name(link) ?: return
        val offer = offers[link]?.takeIf { it.id == id } ?: return
        offers.remove(link)
        val uri = offer.files.getOrNull(packet.getInt("item"))?.uri
        val transfer = packet.getString("file")
        if (
            uri == null ||
                transfer.length != 36 ||
                SystemClock.elapsedRealtime() - offer.at > 180_000 ||
                sky.guide
        ) {
            send(link, "gone", id)
            return
        }
        mesh.files.send(uri, mapOf(peer to link), captureId = transfer)
    }

    private companion object {
        const val LIMIT = 24
    }
}
