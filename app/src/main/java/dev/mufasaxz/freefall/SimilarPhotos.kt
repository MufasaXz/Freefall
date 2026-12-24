package dev.mufasaxz.freefall

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import kotlin.math.sqrt
import kotlinx.coroutines.*

/** “Send similar pics from my gallery to … on …”, asked about an attached photo. */
internal data class SimilarPhotos(val count: Int?, val route: String?) {
    companion object {
        private const val photos = """(?:pics?|pictures?|photos?|images?|snaps?|ones)"""
        private const val like = """(?:similar(?: looking)?|matching|related|alike|same(?: type of| kind of)?|the same)"""
        private const val after =
            """(?:like (?:this|it|that)(?: one| $photos)?|similar to (?:this|it|that)(?: one| $photos)?|(?:that|which) (?:look|are) (?:like|similar to) (?:this|it)|of (?:this|the same) (?:person|place|thing|kind|type)|matching (?:this|it))"""
        private const val gallery = """(?:from|in|inside|out of) (?:my |the )?(?:gallery|photos|phone|camera roll|google photos|albums?)"""
        private const val amount = """(\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten)"""
        private val lead =
            Regex(
                """(?i)^(?:(?:please|can you|could you|blu|hey|and|now)[, ]+)*(?:(?:go to|open|check|search|look in) (?:my |the )?(?:gallery|photos|google photos)(?: app)?[, ]+(?:and then |then |and )?)?(send|share|forward|find|show|get|pick|select|choose|search(?: for)?|look for)(?: me)? (.+)$"""
            )
        private val before = Regex("""(?i)^(?:(?:the|some|all|my|top|any|other|more|all the) )*(?:$amount )?(?:(?:most|more|other) )?$like $photos(?: (.*))?$""")
        private val behind = Regex("""(?i)^(?:(?:the|some|all|my|top|any|other|more|all the) )*(?:$amount )?(?:other |more )?$photos(?: $gallery)? $after(?: (.*))?$""")
        private val chain =
            Regex("""(?i)^(?:[, ]*(?:and then|then|and)[, ]+)?(?:(?:send|share|forward)(?: (?:them|it|those|these|all))? )?((?:to|with|on|in|via|using|through) .+)$""")

        fun parse(raw: String): SimilarPhotos? {
            val text = raw.trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
            if (text.length > 300) return null
            val start = lead.matchEntire(text)?.groupValues ?: return null
            val m = (before.matchEntire(start[2]) ?: behind.matchEntire(start[2]))?.groupValues ?: return null
            val count = m[1].ifBlank { null }?.let { it.toIntOrNull() ?: DeviceControls.number(it.lowercase()) }
            var rest = m[2]
            val inGallery = Regex("""(?i)$gallery""").containsMatchIn(text) || Regex("(?i)gallery").containsMatchIn(text)
            for (i in 0..1)
                rest = rest.replace(Regex("""(?i)(?:^| )(?:$after|$gallery)(?=$| |,)"""), "").trim()
            val sends = Regex("""(?i)\b(?:send|share|forward)\b""").containsMatchIn(text)
            // “Find similar photos” alone may mean the web, so it needs the gallery named.
            if (!sends && !inGallery) return null
            if (rest.isEmpty()) return SimilarPhotos(count, null)
            val route = chain.matchEntire(rest)?.groupValues?.get(1) ?: return null
            return SimilarPhotos(count, route)
        }
    }
}

/** Compares photos on this phone. Neither the attached photo nor the gallery leaves it. */
internal object PhotoMatcher {
    class Match(val uri: Uri, val score: Float)

    const val NEWEST = 3000

    /** Below this, photos share little more than lighting. */
    const val LOOSE = .5f

    /** Close enough to be ticked for the person already. */
    const val CLOSE = .68f

    private val cache = LruCache<String, FloatArray>(4000)

    private fun model(context: Context) =
        ImageEmbedder.createFromOptions(
            context,
            ImageEmbedder.ImageEmbedderOptions.builder()
                .setBaseOptions(
                    BaseOptions.builder()
                        .setModelAssetPath("photos/mobilenet_v3_small.tflite")
                        .build()
                )
                .setL2Normalize(true)
                .build(),
        )

    private fun ImageEmbedder.read(bitmap: Bitmap): FloatArray {
        val plain =
            if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap
            else bitmap.copy(Bitmap.Config.ARGB_8888, false)
        return embed(BitmapImageBuilder(plain).build())
            .embeddingResult()
            .embeddings()
            .first()
            .floatEmbedding()
    }

    fun similarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0f
        var x = 0f
        var y = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            x += a[i] * a[i]
            y += b[i] * b[i]
        }
        return if (x == 0f || y == 0f) 0f else dot / sqrt(x * y)
    }

    private fun gallery(resolver: ContentResolver): List<Pair<Uri, String>> {
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val args =
            Bundle().apply {
                putString(
                    ContentResolver.QUERY_ARG_SQL_SELECTION,
                    "_size > 0 AND is_pending=0" +
                        if (Build.VERSION.SDK_INT >= 30) " AND is_trashed=0" else "",
                )
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "date_added DESC, _id DESC")
                putInt(ContentResolver.QUERY_ARG_LIMIT, NEWEST)
            }
        return buildList {
            resolver.query(images, arrayOf("_id", "date_modified"), args, null)?.use { c ->
                while (size < NEWEST && c.moveToNext()) {
                    val uri = ContentUris.withAppendedId(images, c.getLong(0))
                    add(uri to "${c.getLong(0)}:${c.getLong(1)}")
                }
            }
        }
    }

    /** Best matches first. [progress] reports photos checked and the best so far. */
    suspend fun find(
        context: Context,
        photo: Bitmap,
        exclude: Uri?,
        progress: suspend (Int, Int, List<Match>) -> Unit,
    ): List<Match> =
        withContext(Dispatchers.Default) {
            val resolver = context.contentResolver
            val all = gallery(resolver)
            val wanted = model(context).use { it.read(photo) }
            val next = java.util.concurrent.atomic.AtomicInteger()
            val done = java.util.concurrent.atomic.AtomicInteger()
            val matches = java.util.Collections.synchronizedList(ArrayList<Match>())
            fun best() =
                synchronized(matches) { matches.sortedByDescending { it.score }.take(60) }
            coroutineScope {
                repeat(minOf(3, Runtime.getRuntime().availableProcessors())) {
                    launch {
                        // One interpreter per worker, because it isn't safe to share.
                        model(context).use { embedder ->
                            while (true) {
                                ensureActive()
                                val (uri, key) = all.getOrNull(next.getAndIncrement()) ?: break
                                val value =
                                    cache.get(key)
                                        ?: runCatching {
                                                embedder.read(
                                                    resolver.loadThumbnail(uri, Size(256, 256), null)
                                                )
                                            }
                                            .getOrNull()
                                            ?.also { cache.put(key, it) }
                                val n = done.incrementAndGet()
                                if (value != null && uri.lastPathSegment != exclude?.lastPathSegment?.substringAfterLast(':')) {
                                    val score = similarity(wanted, value)
                                    if (score >= LOOSE) matches += Match(uri, score)
                                }
                                if (n % 40 == 0) progress(n, all.size, best())
                            }
                        }
                    }
                }
            }
            best()
        }
}

/** One similar-photo request: search, the person's own check of the picks, then sending. */
internal class PhotoDesk(private val sky: Sky) {
    class Hunt(val task: SimilarPhotos, val photo: Bitmap, val uri: Uri?, val places: FilePlaces, val handoff: NamedDownload?) {
        var searching = true
        var checked = 0
        var total = 0
        var failed = false
        var found: List<PhotoMatcher.Match> = emptyList()
        val picked = linkedSetOf<Uri>()
        val target: String
            get() =
                when {
                    places.phones.isNotEmpty() -> places.phones.joinToString(" and ")
                    handoff != null -> handoff.share.destination.to.ifBlank { "the app" }
                    else -> ""
                }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    var hunt: Hunt? = null
        private set

    fun cancel() {
        job?.cancel()
        hunt = null
    }

    fun start(task: SimilarPhotos, photo: Bitmap, uri: Uri?) {
        val mesh = sky.session?.mesh
        val places =
            FilePlaces.parse(
                task.route,
                null,
                mesh?.peers?.keys.orEmpty(),
                { mesh?.isSelf(it) == true },
                { mesh?.identify(it) },
            )
        places.missing?.let {
            return sky.speak("Connect $it in Phones first.")
        }
        val handoff =
            places.app?.let {
                NamedDownload.route("photos", it) ?: return sky.speak("Tell me who to send them to.")
            }
        val next = Hunt(task, photo, uri, places, handoff)
        hunt = next
        sky.ui?.showSimilar()
        sky.show("Looking for similar photos…")
        job?.cancel()
        job =
            scope.launch {
                try {
                    next.found =
                        PhotoMatcher.find(sky, photo, uri) { n, total, best ->
                            withContext(Dispatchers.Main) {
                                if (hunt === next) {
                                    next.checked = n
                                    next.total = total
                                    next.found = best
                                    sky.ui?.similarProgress()
                                }
                            }
                        }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    next.failed = true
                }
                if (hunt !== next) return@launch
                next.searching = false
                next.picked.clear()
                next.found
                    .filter { it.score >= PhotoMatcher.CLOSE || task.count != null }
                    .take(task.count ?: 10)
                    .mapTo(next.picked) { it.uri }
                sky.speak(
                    when {
                        next.failed -> "I couldn’t compare photos on this phone."
                        next.found.isEmpty() -> "I didn’t find any similar photos."
                        next.target.isBlank() -> "Here are the closest photos."
                        else -> "Check the photos, then tap Send."
                    }
                )
                sky.ui?.showSimilar()
            }
    }

    fun send() {
        val hunt = hunt ?: return
        val uris = hunt.picked.toList()
        if (uris.isEmpty() || !sky.unlocked) return
        if (hunt.places.phones.isNotEmpty()) {
            val mesh = sky.session?.mesh
            val links = hunt.places.phones.mapNotNull { n -> mesh?.peers?.get(n)?.let { n to it } }.toMap()
            if (mesh == null || links.size != hunt.places.phones.size)
                return sky.speak("That phone disconnected.")
            cancel()
            sky.ui?.leaveFiles()
            fun next(i: Int) {
                if (i == uris.size) return sky.show("Sent ${uris.size} photos to ${links.keys.joinToString(" and ")}.")
                mesh.files.send(uris[i], links, finished = { ok ->
                    if (ok) next(i + 1) else sky.show("Sent $i of ${uris.size} photos.")
                })
            }
            return next(0)
        }
        val handoff = hunt.handoff
        cancel()
        sky.ui?.leaveFiles()
        if (handoff == null) {
            runCatching {
                sky.startActivity(
                    android.content.Intent.createChooser(attachments(uris), "Share with")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        } else sky.engine.sharePhotos(handoff, uris)
    }
}

internal fun attachments(uris: List<Uri>): android.content.Intent {
    if (uris.size == 1)
        return android.content
            .Intent(android.content.Intent.ACTION_SEND)
            .setType("image/*")
            .putExtra(android.content.Intent.EXTRA_STREAM, uris[0])
            .apply { clipData = android.content.ClipData.newRawUri("Photos", uris[0]) }
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return android.content
        .Intent(android.content.Intent.ACTION_SEND_MULTIPLE)
        .setType("image/*")
        .putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, ArrayList(uris))
        .apply {
            clipData = android.content.ClipData.newRawUri("Photos", uris[0])
            uris.drop(1).forEach { clipData!!.addItem(android.content.ClipData.Item(it)) }
        }
        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
