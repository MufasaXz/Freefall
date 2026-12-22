package dev.mufasaxz.freefall

import android.net.Uri
import android.os.SystemClock
import org.json.JSONObject

/** References never contain a remote path. A request can return only its own CameraX result. */
internal class PhoneHistory(
    private val sky: Sky,
    private val mesh: Mesh,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private class Task(val link: Mesh.Link, val id: String, val at: Long, val camera: Boolean) {
        var remaining = 1
        var ready = false
        var requested = false
        var sent = false
    }

    private class Shot(val link: Mesh.Link, val id: String, val uri: Uri, val at: Long)

    private var last: Task? = null
    private val shots = mutableMapOf<Mesh.Link, Shot>()

    fun clear() {
        last = null
        shots.clear()
    }

    fun drop(link: Mesh.Link) {
        if (last?.link === link) last = null
        shots.remove(link)
    }

    fun sent(link: Mesh.Link, id: String, command: String) {
        val capture = Capture.parse(command)
        last =
            Task(link, id, clock(), capture != null && !capture.previewOnly).apply {
                val batch = GalleryBatch.parse(command)?.takeIf { it.returning }
                remaining = batch?.count ?: 1
                sent = capture?.returnToPeer == true || batch != null
            }
    }

    fun captured(link: Mesh.Link, id: String, uri: Uri) {
        if (!valid(link, clock()) || id.length != 36 || uri.scheme != "content") return
        shots[link] = Shot(link, id, uri, clock())
        notify(link, "photoReady", id)
    }

    private fun valid(link: Mesh.Link, at: Long) =
        sky.unlocked && !sky.guide && link in mesh.peers.values && clock() - at in 0..300_000L

    private fun notify(link: Mesh.Link, type: String, id: String): Boolean =
        runCatching { link.send(JSONObject().put("type", type).put("id", id).toString()) }.isSuccess

    private fun latest() = last?.takeIf { valid(it.link, it.at) }

    private fun name(link: Mesh.Link) = mesh.peers.entries.firstOrNull { it.value === link }?.key

    fun failed(link: Mesh.Link, id: String) {
        if (last?.let { it.link === link && it.id == id } == true) last = null
    }

    fun ready(link: Mesh.Link, id: String) {
        val task = latest()?.takeIf { it.camera && it.link === link && it.id == id } ?: return
        if (task.ready) return
        task.ready = true
        if (task.requested) fetch(task)
        else sky.show("Photo ready on ${name(link)}. Say “Send it back”.")
    }

    /** Only an explicit return to this device can consume the last remote photo. */
    fun follow(words: String): Boolean {
        val task = latest()?.takeIf { it.camera } ?: return false
        val match = back.matchEntire(words.trim().trimEnd('.', '!', '?')) ?: return false
        val to = match.groupValues[1].lowercase()
        if (to.contains("main") && mesh.nickname != null && !sky.name.equals("Main Phone", true))
            return false
        if (task.sent) sky.show("That transfer is already requested.")
        else {
            task.requested = true
            if (task.ready) fetch(task)
            else sky.show("Waiting for the photo from ${name(task.link)}…")
        }
        return true
    }

    private fun fetch(task: Task) {
        if (task.sent || !valid(task.link, task.at)) return
        task.sent = true
        if (notify(task.link, "returnPhoto", task.id))
            sky.show("Receiving from ${name(task.link)}…")
        else {
            task.sent = false
            sky.show("Couldn’t reach that phone.")
        }
    }

    fun expects(link: Mesh.Link, id: String): Boolean =
        latest()?.let { it.sent && it.id == id && it.link === link } == true

    fun received(link: Mesh.Link, id: String, uri: Uri) {
        if (!expects(link, id)) return
        last?.let { if (--it.remaining == 0) last = null }
        sky.lastPhoto = uri
    }

    fun sendBack(link: Mesh.Link, id: String) {
        val shot = shots[link]?.takeIf { it.id == id && valid(link, it.at) } ?: return
        val peer = name(link) ?: return
        shots.remove(link)
        fun send() {
            if (valid(link, shot.at) && mesh.peers[peer] === link)
                mesh.files.send(shot.uri, mapOf(peer to link), captureId = id)
        }
        if (!sky.reviews) send()
        else
            sky.ui?.confirmPhone(
                link,
                "Return photo to $peer?",
                "Only the photo taken for this request will be sent.",
                {},
                ::send,
            )
    }

    fun continueTask(words: String): PhoneTask? {
        val task = latest() ?: return null
        val action = next.matchEntire(words.trim())?.groupValues?.get(1) ?: return null
        if (!PhoneTask.allowed(action)) return null
        return PhoneTask(name(task.link), action)
    }

    companion object {
        private val back =
            Regex(
                """(?i)^(?:now |then |please )*(?:share|send|transfer|bring)(?: me)? (?:it|that|this|(?:(?:that|the|this|my|last|that last|the last) )?(?:picture|licture|photo|pic|image|selfie)) (back|here|(?:back )?(?:to|on|with) (?:me|(?:(?:this|my|the) )?(?:main )?(?:phone|device|mobile)))$"""
            )
        private val next =
            Regex(
                """(?i)^(?:now |then )?(?:on (?:that|the same) (?:phone|device),? |(?:continue|keep going) (?:there|on that phone)[, ]+)(.+)$"""
            )
    }
}
