package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.*

/** Runs one file request from search to delivery, and holds what the Files page shows. */
internal class FileDesk(private val sky: Sky) {
    enum class Stage {
        ACCESS,
        SEARCHING,
        PICK,
        NONE,
        READY,
    }

    class Hunt(
        val task: FileTask,
        val places: FilePlaces,
        val handoff: NamedDownload?,
        val source: Mesh.Link?,
        val sourceName: String?,
    ) {
        var stage = Stage.SEARCHING
        var found: List<FileFinder.Found> = emptyList()
        var chosen: FileFinder.Found? = null
        var started = 0L
        var note = ""
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    var hunt: Hunt? = null
        private set

    fun cancel() {
        job?.cancel()
        job = null
        hunt = null
    }

    private fun change(hunt: Hunt, stage: Stage) {
        hunt.stage = stage
        if (stage != Stage.SEARCHING || sky.ui != null) page(hunt)
    }

    private fun page(hunt: Hunt) {
        if (this.hunt !== hunt || !sky.unlocked) return
        sky.ui?.showFiles() ?: sky.bringUp("files")
    }

    /** Returns false when these words are better handled as something else. */
    fun start(task: FileTask, miss: () -> Unit): Boolean {
        val mesh = sky.session?.mesh
        val sourceName =
            task.from?.let { from ->
                if (mesh?.isSelf(from) == true) null
                else
                    mesh?.identify(from)
                        ?: run {
                            sky.speak("Connect $from in Phones first.")
                            return true
                        }
            }
        val source = sourceName?.let { mesh?.peers?.get(it) }
        val places =
            FilePlaces.parse(
                task.route,
                sourceName,
                mesh?.peers?.keys.orEmpty(),
                { mesh?.isSelf(it) == true },
                { mesh?.identify(it) },
            )
        places.missing?.let {
            sky.speak("Connect $it in Phones first.")
            return true
        }
        val handoff =
            places.app?.let {
                NamedDownload.route(task.name, it)
                    ?: if (task.sure) {
                        sky.speak("Tell me who to send ${task.name} to.")
                        return true
                    } else return false
            }
        val next = Hunt(task, places, handoff, source, sourceName)
        val local = source == null
        if (local && !FileFinder.allowed(sky)) {
            if (!task.sure) return false
            hunt = next
            change(next, Stage.ACCESS)
            return true
        }
        hunt = next
        if (local) search(next, miss) else ask(next)
        return true
    }

    private fun search(hunt: Hunt, miss: (() -> Unit)?) {
        hunt.started = SystemClock.elapsedRealtime()
        // A doubtful request is checked quietly, so ordinary words never flash the Files page.
        if (hunt.task.sure) change(hunt, Stage.SEARCHING)
        sky.show("Looking for ${hunt.task.name}…")
        job?.cancel()
        job =
            scope.launch {
                val found = withContext(Dispatchers.IO) { FileFinder.search(sky, hunt.task) }
                if (this@FileDesk.hunt !== hunt) return@launch
                if (found.isEmpty() && !hunt.task.sure && miss != null) {
                    this@FileDesk.hunt = null
                    job = null
                    sky.show("")
                    return@launch miss()
                }
                settle(hunt, found)
            }
    }

    private suspend fun settle(hunt: Hunt, found: List<FileFinder.Found>) {
        // Let the folders tick past once. A fast phone answers before the page has drawn.
        if (sky.ui?.showingFiles == true) {
            val shown = SystemClock.elapsedRealtime() - hunt.started
            if (shown < 700) delay(700 - shown)
        }
        if (this.hunt !== hunt || !sky.unlocked) return
        hunt.found = found
        val one = FileFinder.certain(hunt.task, found)
        when {
            found.isEmpty() -> {
                change(hunt, Stage.NONE)
                sky.engine.notFound(
                    hunt.task.name,
                    "I couldn’t find ${hunt.task.name}${hunt.sourceName?.let { " on $it" }.orEmpty()}. What else could it be called?",
                )
            }
            one != null -> choose(one)
            else -> {
                change(hunt, Stage.PICK)
                sky.speak(
                    if (found.size == 1) "Is this the one you mean?"
                    else "I found ${found.size}. Which one do you want?"
                )
            }
        }
    }

    private fun ask(hunt: Hunt) {
        val mesh = sky.session?.mesh ?: return
        val link = hunt.source ?: return
        hunt.started = SystemClock.elapsedRealtime()
        change(hunt, Stage.SEARCHING)
        sky.show("Asking ${hunt.sourceName} to look for ${hunt.task.name}…")
        mesh.search.find(link, hunt.task) { result ->
            if (this.hunt !== hunt) return@find
            when (result) {
                is PhoneFiles.Answer.Waiting -> {
                    hunt.note = "Waiting for ${hunt.sourceName} to allow this."
                    sky.show(hunt.note)
                    page(hunt)
                }
                is PhoneFiles.Answer.Files -> {
                    job?.cancel()
                    job = scope.launch { settle(hunt, result.files) }
                }
                is PhoneFiles.Answer.Problem -> {
                    hunt.note = result.reason
                    change(hunt, Stage.NONE)
                    sky.speak(result.reason)
                }
            }
        }
    }

    /** Continues the original request with the file the person picked. */
    fun choose(found: FileFinder.Found) {
        val hunt = hunt ?: return
        hunt.chosen = found
        val uri = found.uri
        if (uri != null) return finish(hunt, uri, found.name)
        val link = hunt.source ?: return
        hunt.note = "Getting ${found.name} from ${hunt.sourceName}…"
        sky.show(hunt.note)
        change(hunt, Stage.SEARCHING)
        sky.session?.mesh?.search?.fetch(link, found) { saved ->
            if (this.hunt !== hunt) return@fetch
            if (saved == null) {
                hunt.note = "${found.name} didn’t arrive. Keep both phones unlocked and try again."
                change(hunt, Stage.NONE)
                sky.speak(hunt.note)
            } else {
                hunt.chosen = found.copy(uri = saved, folder = "Download/Freefall/")
                finish(hunt, saved, found.name)
            }
        }
    }

    private fun finish(hunt: Hunt, uri: Uri, name: String) {
        if (!sky.unlocked || sky.guide) return
        when (hunt.task.action) {
            FileTask.Action.OPEN -> {
                this.hunt = null
                open(uri)
            }
            FileTask.Action.FIND -> {
                change(hunt, Stage.READY)
                sky.speak(
                    if (hunt.source != null) "Saved $name from ${hunt.sourceName}."
                    else "Found $name."
                )
            }
            FileTask.Action.SHARE -> share(hunt, uri, name)
        }
    }

    fun open(uri: Uri) {
        val view =
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, sky.contentResolver.getType(uri) ?: "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { (sky.ui ?: sky.screen ?: sky).startActivity(view) }
            .onSuccess { sky.show("") }
            .onFailure { sky.speak("No installed app can open this file.") }
    }

    fun shareWithApps(uri: Uri) {
        val send = Intent.createChooser(attachment(sky, uri, "*/*"), "Share with")
        runCatching {
            (sky.ui ?: sky.screen ?: sky).startActivity(send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun share(hunt: Hunt, uri: Uri, name: String) {
        val places = hunt.places
        val handoff = hunt.handoff
        if (handoff != null) {
            this.hunt = null
            sky.ui?.leaveFiles()
            return sky.engine.shareFound(handoff, uri, name)
        }
        if (places.phones.isEmpty()) {
            change(hunt, Stage.READY)
            if (hunt.source != null) return sky.speak("Saved $name from ${hunt.sourceName}.")
            return shareWithApps(uri)
        }
        val mesh = sky.session?.mesh ?: return sky.speak("That phone disconnected.")
        val links = places.phones.mapNotNull { n -> mesh.peers[n]?.let { n to it } }.toMap()
        if (links.size != places.phones.size) return sky.speak("That phone disconnected.")
        this.hunt = null
        sky.ui?.leaveFiles()
        val send = { mesh.files.send(uri, links) }
        if (sky.reviews)
            sky.engine.confirmShare("Send $name?", links.keys.joinToString(" and "), send)
        else send()
    }

    /** Returning from Android's settings page picks up where the request stopped. */
    fun resumed() {
        val hunt = hunt?.takeIf { it.stage == Stage.ACCESS } ?: return
        if (FileFinder.allowed(sky)) search(hunt, null)
    }

    /** The person chose the file in Android's own picker. */
    fun picked(uri: Uri) {
        val hunt = hunt ?: return
        val name =
            runCatching {
                    sky.contentResolver
                        .query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                }
                .getOrNull() ?: hunt.task.name
        hunt.chosen = FileFinder.Found(name, "", 0, 0, sky.contentResolver.getType(uri), uri)
        finish(hunt, uri, name)
    }
}
