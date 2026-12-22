package dev.mufasaxz.freefall

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore

/** A connected phone may return only a bounded number of recent local images to the requester. */
internal data class GalleryBatch(val count: Int, val destination: String) {
    val returning
        get() = destination in setOf("back", "me", "here")

    val command
        get() = "send the newest $count photos back"

    class Pending(
        val batch: GalleryBatch,
        val link: Mesh.Link,
        val id: String?,
        val requestTime: Long = android.os.SystemClock.elapsedRealtime(),
        var started: Boolean = false,
    )

    companion object {
        private val phrase =
            Regex(
                """^(?:(?:open |go to |from |in )?(?:my |the )?(?:gallery|photos|google photos)(?: app)?[, ]+(?:(?:and then|and|then) )?)?(?:(?:select|choose|pick|send|share|transfer) )?(?:my |the )?(top|last|latest|first|newest|most recent|recent) (one|two|three|four|five|six|seven|eight|nine|ten|[1-9]|10) (?:images?|pictures?|photos?|pics?)(?: (?:from|in) (?:my |the )?(?:gallery|photos|google photos))?(?:[, ]+(?:(?:and then|and|then) )?(?:send|share|transfer)(?: them| those| these| it| all)?)? (?:back )?(?:(?:to|on|with) (?:my |the )?)?(back|here|me|main phone|phone (?:2|3|two|three)|other phone)$"""
            )

        fun parse(words: String): GalleryBatch? {
            val raw = Commands.clean(words).trimEnd('!', '?', '.')
            if (!Regex("""\b(?:send|share|transfer)\b""").containsMatchIn(raw)) return null
            val m = phrase.matchEntire(raw)?.groupValues ?: return null
            return GalleryBatch(DeviceControls.number(m[2]) ?: return null, m[3])
        }

        fun missingAccess(
            granted: (String) -> Boolean,
            sdk: Int = Build.VERSION.SDK_INT,
        ): List<String> {
            val read =
                if (sdk >= 33) android.Manifest.permission.READ_MEDIA_IMAGES
                else android.Manifest.permission.READ_EXTERNAL_STORAGE
            if (granted(read)) return emptyList()
            if (sdk < 34) return listOf(read)
            val selected = android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            return if (granted(selected)) emptyList() else listOf(read, selected)
        }

        fun latest(resolver: ContentResolver, count: Int): List<Uri> {
            require(count in 1..10)
            val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val args =
                Bundle().apply {
                    putString(
                        ContentResolver.QUERY_ARG_SQL_SELECTION,
                        "_size > 0 AND is_pending=0" +
                            if (Build.VERSION.SDK_INT >= 30) " AND is_trashed=0" else "",
                    )
                    putString(
                        ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                        "datetaken DESC, date_added DESC, _id DESC",
                    )
                    putInt(ContentResolver.QUERY_ARG_LIMIT, count)
                }
            return buildList {
                resolver.query(images, arrayOf("_id"), args, null)?.use { cursor ->
                    while (size < count && cursor.moveToNext()) add(
                        ContentUris.withAppendedId(images, cursor.getLong(0))
                    )
                }
            }
        }
    }
}
