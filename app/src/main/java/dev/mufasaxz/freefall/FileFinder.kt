package dev.mufasaxz.freefall

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings

/** Searches file names in shared storage. File contents are never read while searching. */
internal object FileFinder {
    enum class Section(val label: String, val folder: String) {
        DOWNLOADS("Downloads", "Download"),
        DOCUMENTS("Documents", "Documents"),
        PICTURES("Pictures", "Pictures"),
        CAMERA("Camera", "DCIM"),
        VIDEOS("Videos", "Movies"),
        MUSIC("Music", "Music"),
        OTHER("Other folders", ""),
    }

    data class Found(
        val name: String,
        val folder: String,
        val size: Long,
        val modified: Long,
        val type: String?,
        val uri: Uri?,
        /** Position in another phone's own list, for a result found there. */
        val remote: Int = -1,
    ) {
        val section
            get() =
                Section.entries.firstOrNull {
                    it.folder.isNotEmpty() && folder.startsWith(it.folder, true)
                } ?: Section.OTHER
    }

    fun allowed(context: Context) =
        if (Build.VERSION.SDK_INT >= 30) runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        else
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED

    fun accessPages(context: Context): List<Intent> =
        if (Build.VERSION.SDK_INT < 30) emptyList()
        else
            listOf(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ),
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
            )

    private val ending = Regex("""\.[A-Za-z][A-Za-z0-9]{1,7}$""")
    private val gaps = Regex("""[^\p{L}\p{M}\p{N}]+""")

    /** How well a file name answers the words someone said. Zero means no match. */
    fun score(asked: String, name: String): Int {
        val want = asked.trim()
        if (name.equals(want, true)) return 120
        val wantedEnd = ending.find(want)?.value
        val end = ending.find(name)?.value
        if (wantedEnd != null && !wantedEnd.equals(end, true)) return 0
        val query = Apps.key(want.replace(ending, ""))
        val stem = name.replace(ending, "")
        val whole = Apps.key(stem)
        if (query.length < 2 || whole.isEmpty()) return 0
        if (query == whole) return 100
        // Split camelCase, dots, dashes and digits so “budget” finds “MyBudget_2026-v2”.
        val words =
            stem
                .replace(Regex("""(\p{Ll})(\p{Lu})"""), "$1 $2")
                .replace(Regex("""(\p{L})(\d)|(\d)(\p{L})"""), "$1$3 $2$4")
                .split(gaps)
                .map(Apps::key)
                .filter { it.isNotEmpty() }
        val parts = want.replace(ending, "").split(gaps).map(Apps::key).filter { it.isNotEmpty() }
        if (query in words) return 92
        if (whole.startsWith(query)) return 88
        if (query.length >= 3 && query in whole) return 80
        if (parts.size > 1 && parts.all { p -> words.any { it == p || p.length >= 3 && it.startsWith(p) } })
            return 76
        if (query.length < 4) return 0
        // Speech can split or misspell a name, so compare runs of neighbouring words too.
        var best = 0
        for (i in words.indices) {
            var run = ""
            for (j in i until minOf(words.size, i + 4)) {
                run += words[j]
                best = maxOf(best, Apps.similarity(query, run))
            }
        }
        return if (best >= 75) best / 2 + 10 else 0
    }

    /** The best tier of matches, newest first. Copies of one file count once. */
    fun rank(task: FileTask, files: Sequence<Found>): List<Found> {
        val hits =
            files
                .filter { task.kind.accepts(it.name, it.type) }
                .map { score(task.name, it.name) to it }
                .filter { it.first > 0 }
                .toList()
        val top = hits.maxOfOrNull { it.first } ?: return emptyList()
        val floor = if (top >= 100) 100 else if (top >= 70) 70 else 1
        return hits
            .filter { it.first >= floor }
            .sortedWith(compareByDescending<Pair<Int, Found>> { it.first }.thenByDescending { it.second.modified })
            .map { it.second }
            .distinctBy { it.name.lowercase() to it.size }
            .take(40)
    }

    /** One plain match can go ahead. A guess from a misheard name is always shown first. */
    fun certain(task: FileTask, found: List<Found>): Found? =
        found.singleOrNull()?.takeIf { score(task.name, it.name) >= 70 }

    fun search(context: Context, task: FileTask): List<Found> {
        val listed = rank(task, listed(context.contentResolver).asSequence())
        if (listed.isNotEmpty() || !allowed(context)) return listed
        return rank(task, unlisted(context, task).asSequence())
    }

    private fun listed(resolver: ContentResolver): List<Found> {
        val base = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val args =
            Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "_size > 0 AND is_pending = 0")
                putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf("date_modified"))
                putInt(
                    ContentResolver.QUERY_ARG_SORT_DIRECTION,
                    ContentResolver.QUERY_SORT_DIRECTION_DESCENDING,
                )
            }
        val out = ArrayList<Found>()
        runCatching {
            resolver
                .query(
                    base,
                    arrayOf("_id", "_display_name", "relative_path", "_size", "date_modified", "mime_type", "volume_name"),
                    args,
                    null,
                )
                ?.use { c ->
                    while (c.moveToNext() && out.size < 200_000) {
                        val name = c.getString(1) ?: continue
                        if (name.startsWith('.')) continue
                        out +=
                            Found(
                                name,
                                c.getString(2).orEmpty(),
                                c.getLong(3),
                                c.getLong(4),
                                c.getString(5),
                                ContentUris.withAppendedId(
                                    MediaStore.Files.getContentUri(c.getString(6) ?: MediaStore.VOLUME_EXTERNAL),
                                    c.getLong(0),
                                ),
                            )
                    }
                }
        }
        return out
    }

    /** Files copied in moments ago may not be in Android's list yet, so look in the folders too. */
    private fun unlisted(context: Context, task: FileTask): List<Found> {
        @Suppress("DEPRECATION") val root = Environment.getExternalStorageDirectory()
        val files =
            root
                .walkTopDown()
                .maxDepth(5)
                .onEnter { !it.name.startsWith('.') && it.name != "Android" }
                .filter { it.isFile && score(task.name, it.name) > 0 }
                .take(40)
                .toList()
        if (files.isEmpty()) return emptyList()
        val uris = java.util.concurrent.ConcurrentHashMap<String, Uri>()
        val left = java.util.concurrent.CountDownLatch(files.size)
        android.media.MediaScannerConnection.scanFile(
            context,
            files.map { it.path }.toTypedArray(),
            null,
        ) { path, uri ->
            if (uri != null) uris[path] = uri
            left.countDown()
        }
        left.await(4, java.util.concurrent.TimeUnit.SECONDS)
        return files.mapNotNull { file ->
            val uri = uris[file.path] ?: return@mapNotNull null
            Found(
                file.name,
                file.parentFile?.relativeTo(root)?.path.orEmpty(),
                file.length(),
                file.lastModified() / 1000,
                context.contentResolver.getType(uri),
                uri,
            )
        }
    }
}
