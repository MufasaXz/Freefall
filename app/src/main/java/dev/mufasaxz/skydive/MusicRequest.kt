package dev.mufasaxz.skydive

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore

internal data class MusicRequest(val player: Player, val query: String) {
    enum class Player(val label: String, val pkg: String) {
        SPOTIFY("Spotify", "com.spotify.music"),
        APPLE("Apple Music", "com.apple.android.music"),
        YOUTUBE("YouTube Music", "com.google.android.apps.youtube.music"),
        AMAZON("Amazon Music", "com.amazon.mp3"),
        SAAVN("JioSaavn", "com.jio.media.jiobeats"),
        SOUNDCLOUD("SoundCloud", "com.soundcloud.android"),
    }

    fun playIntent() =
        Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage(player.pkg)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            .putExtra(MediaStore.EXTRA_MEDIA_TITLE, query)

    fun searchIntent(country: String): Intent {
        val term = Uri.encode(query)
        val page =
            when (player) {
                Player.SPOTIFY -> "https://open.spotify.com/search/$term"
                Player.APPLE -> "https://music.apple.com/${country.lowercase()}/search?term=$term"
                Player.YOUTUBE -> "https://music.youtube.com/search?q=$term"
                Player.SOUNDCLOUD -> "https://soundcloud.com/search/sounds?q=$term"
                else -> null
            }
        return if (page != null) Intent(Intent.ACTION_VIEW, Uri.parse(page)).setPackage(player.pkg)
        else
            Intent(Intent.ACTION_SEARCH).setPackage(player.pkg).putExtra(SearchManager.QUERY, query)
    }

    fun playing(page: Page): Boolean {
        val target = Apps.key(query.substringBefore(" by ", query))
        return page.controls.any { c ->
            val label = c.name
            label.startsWith("pause ") && target in Apps.key(label) ||
                c.selected &&
                    target in Apps.key(label) &&
                    page.controls.any { it.name == "pause" && it.clickable }
        }
    }

    /** Never tap a stale mini player, an ad, a subscription or a category row. */
    fun firstSong(page: Page): Int? {
        val text = Commands.clean(query)
        if (
            page.controls.none {
                (it.editable && Commands.clean(it.value) == text) ||
                    (it.top &&
                        it.name.trim('"', '“', '”') in
                            setOf(text, "results for $text", "search results for $text"))
            }
        )
            return null
        var songs = false
        for ((index, item) in page.controls.withIndex()) {
            val label = item.name
            if (label in sections) {
                songs = label == "songs" || label == "tracks"
                continue
            }
            if (
                item.editable ||
                    !item.clickable ||
                    item.checked != null ||
                    label.isEmpty() ||
                    label.length > 260 ||
                    label == text && item.top ||
                    item.id.contains("mini_player") ||
                    item.id.contains("now_playing") ||
                    forbidden.containsMatchIn(label) ||
                    label in actions ||
                    Goal.blocked(label)
            )
                continue
            val track = title.containsMatchIn(item.id) || song.containsMatchIn(label)
            if (!track && !songs) continue
            // A previously visible result list can survive the first few search frames.
            val visible = Apps.key(label)
            val words =
                Regex("""[\p{L}\p{N}]+""")
                    .findAll(text)
                    .map { it.value }
                    .filter { it.length >= 2 && it !in setOf("by", "the", "of", "and", "ft") }
                    .toList()
            if (Apps.key(query) !in visible && words.none { Apps.key(it) in visible }) continue
            return index
        }
        return null
    }

    companion object {
        private const val app =
            """(spotify|spot(?:i| )?fy|apple ?music|aple music|you ?tube music|yt music|amazon music|jio ?saavn|saavn|sound ?cloud)"""
        private const val join = """(?:[, ]+(?:and then |then |and )?(?:please |just )?)"""
        private const val songQuery = """(?:the song |song |track |the track )?(.{1,144}?)"""
        private val direct = Regex("""(?i)^play $songQuery (?:on|in|using|via) $app(?: app)?$""")
        private val inside =
            Regex(
                """(?i)^(?:(?:open|launch|go to|use|on|in) )?$app(?: app)?$join(?:to )?play $songQuery$"""
            )
        private val search =
            Regex(
                """(?i)^(?:(?:open|launch|go to|use|on|in) )?$app(?: app)?$join(?:search(?: for)?|find) $songQuery${join}play (?:it|(?:the )?(?:first|1st|top)(?: song| result| track| one)?)$"""
            )
        private val forbidden =
            Regex(
                """\b(?:album|playlist|podcast|artist|radio|station|premium|trial|sponsored|advertisement|ad|shuffle|subscribe|download|add to|more options|pause|playing|lyrics|library|purchase|upgrade|videos?)\b"""
            )
        private val title = Regex("""(?:^|_)(?:track|song)(?:_title|_name|_row|_item)?$""")
        private val song = Regex("""(?:^play |(?:^|[ ,·•-])(?:track|song)(?:$|[ ,·•-]))""")
        private val sections =
            setOf(
                "songs",
                "tracks",
                "albums",
                "playlists",
                "artists",
                "top result",
                "top results",
                "podcasts",
                "videos",
                "profiles",
            )
        private val actions =
            setOf("play", "play all", "play next", "more", "options", "queue", "previous", "next")

        fun parse(raw: String): MusicRequest? {
            val text =
                raw.trim()
                    .trimEnd('.', '!', '?')
                    .replace(Regex("""\s+"""), " ")
                    .replaceFirst(
                        Regex("""(?i)^(?:(?:please|can you|could you|would you|just) )+"""),
                        "",
                    )
            val d = direct.matchEntire(text)
            val row =
                (d ?: search.matchEntire(text) ?: inside.matchEntire(text))?.groupValues
                    ?: return null
            val player =
                when (Apps.key(row[if (d != null) 2 else 1])) {
                    "spotify",
                    "spotfy" -> Player.SPOTIFY
                    "applemusic",
                    "aplemusic" -> Player.APPLE
                    "youtubemusic",
                    "ytmusic" -> Player.YOUTUBE
                    "amazonmusic" -> Player.AMAZON
                    "jiosaavn",
                    "saavn" -> Player.SAAVN
                    "soundcloud" -> Player.SOUNDCLOUD
                    else -> return null
                }
            val query = row[if (d != null) 1 else 2].trim().trim('"', '“', '”')
            if (
                query.isBlank() ||
                    !ChatIntent.safe(query) ||
                    !query.any(Char::isLetterOrDigit) ||
                    Commands.clean(query) in
                        setOf(
                            "it",
                            "this",
                            "this song",
                            "the first result",
                            "the first song",
                            "something",
                        ) ||
                    Regex(
                            """(?i)\b(?:and then|then (?:open|tap|buy)|and (?:send|share|open|play|delete))\b"""
                        )
                        .containsMatchIn(query)
            )
                return null
            return MusicRequest(player, query)
        }
    }
}
