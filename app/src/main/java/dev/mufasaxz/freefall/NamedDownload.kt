package dev.mufasaxz.freefall

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns

/** File names are never interpreted as paths. Only Android-readable documents can be sent. */
internal data class NamedDownload(val name: String, val share: MediaShare) {
    companion object {
        private val request =
            Regex(
                """(?i)^(?:(?:open|go to|in) (?:my |the )?(?:files?(?: manager)?(?: app)?|downloads?)(?:[, ]+(?:and |then )?(?:go to|open) (?:the )?downloads?(?: folder)?)?[, ]+(?:and then |then |and )?)?(?:send|share|transfer|forward) (.{2,180}?) ((?:to|via|on|with|using) .{1,100})$"""
            )
        private val suffix =
            Regex(
                """(?i) (?:from (?:my |the )?downloads?(?: folder)?|(?:this |that |the )?(?:file|document))$"""
            )
        private val prefix =
            Regex(
                """(?i)^(?:this |that |the |my )?(?:downloaded )?(?:file|document|apk|pdf)(?: named| called)? """
            )
        private val extension = Regex("""(?i)\.([a-z][a-z0-9]{1,7})$""")
        private val digits = Regex("""\d+""")

        fun parse(raw: String): NamedDownload? {
            val parts = request.matchEntire(raw.trim())?.groupValues ?: return null
            val subject = parts[1]
            val file =
                subject
                    .replace(suffix, "")
                    .replace(suffix, "")
                    .replaceFirst(prefix, "")
                    .trim()
                    .trim('"', '\'', '“', '”')
            if (
                file.length !in 2..150 ||
                    file.startsWith('.') ||
                    ".." in file ||
                    file.any { it in "/\\:*?|<>" || it.isISOControl() } ||
                    Apps.key(file).length < 2 ||
                    file.lowercase() in
                        setOf(
                            "this",
                            "it",
                            "that",
                            "file",
                            "this file",
                            "the file",
                            "document",
                            "a file",
                            "my file",
                            "that file",
                        )
            )
                return null
            if (
                file == subject &&
                    !extension.containsMatchIn(file) &&
                    !raw.contains("download", true)
            )
                return null
            val route = MediaShare.parse("share a file ${parts[2]}") ?: return null
            return NamedDownload(file, route.copy(filename = file))
        }

        fun score(query: String, name: String): Int {
            if (name.length !in 2..255) return 0
            if (query.equals(name, true)) return 110
            val ext = extension.find(query)?.value
            val other = extension.find(name)?.value
            if (ext != null && !ext.equals(other, true)) return 0
            val wanted = Apps.key(query.replace(extension, ""))
            val actual = Apps.key(name.replace(extension, ""))
            if (wanted.length < 2) return 0
            if (wanted == actual) return 100
            if (wanted.length < 5) return 0
            if (
                ext == null &&
                    wanted.length >= 6 &&
                    actual.startsWith(wanted) &&
                    wanted.none(Char::isDigit) &&
                    actual.drop(wanted.length).matches(Regex("""v?\d.*"""))
            )
                return 88
            if (
                digits.findAll(wanted).map { it.value }.toList() !=
                    digits.findAll(actual).map { it.value }.toList()
            )
                return 0
            return Apps.similarity(wanted, actual).takeIf { it >= 85 } ?: 0
        }

        fun <T> choose(query: String, files: List<Pair<String, T>>): T? {
            val best =
                files
                    .map { score(query, it.first) to it.second }
                    .filter { it.first > 0 }
                    .sortedByDescending { it.first }
            if (best.isEmpty() || best.size > 1 && best[0].first - best[1].first < 6) return null
            return best.first().second
        }

        fun find(resolver: ContentResolver, query: String): Uri? {
            val uri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val files = mutableListOf<Pair<String, Uri>>()
            val args =
                Bundle().apply {
                    putInt(ContentResolver.QUERY_ARG_LIMIT, 1500)
                    putStringArray(
                        ContentResolver.QUERY_ARG_SORT_COLUMNS,
                        arrayOf(MediaStore.MediaColumns.DATE_MODIFIED),
                    )
                    putInt(
                        ContentResolver.QUERY_ARG_SORT_DIRECTION,
                        ContentResolver.QUERY_SORT_DIRECTION_DESCENDING,
                    )
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "is_pending = 0")
                }
            runCatching {
                resolver
                    .query(uri, arrayOf("_id", OpenableColumns.DISPLAY_NAME), args, null)
                    ?.use { cursor ->
                        while (files.size < 1500 && cursor.moveToNext()) {
                            val display = cursor.getString(1) ?: continue
                            files += display to ContentUris.withAppendedId(uri, cursor.getLong(0))
                        }
                    }
            }
            val selected = choose(query, files) ?: return null
            return selected.takeIf {
                runCatching { resolver.openFileDescriptor(it, "r")?.use { true } }.getOrNull() ==
                    true
            }
        }

        fun picker() =
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(
                    DocumentsContract.EXTRA_INITIAL_URI,
                    DocumentsContract.buildRootUri(
                        "com.android.providers.downloads.documents",
                        "downloads",
                    ),
                )

        fun matches(resolver: ContentResolver, query: String, uri: Uri): Boolean =
            runCatching {
                    uri.scheme == "content" &&
                        resolver
                            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use {
                                it.moveToFirst() && score(query, it.getString(0).orEmpty()) > 0
                            } == true
                }
                .getOrDefault(false)
    }
}
