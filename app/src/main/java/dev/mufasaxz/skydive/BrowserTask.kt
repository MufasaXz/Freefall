package dev.mufasaxz.skydive

import android.content.Intent
import android.net.Uri
import android.provider.Browser

/** Local, bounded shortcuts. A laptop receives only operation and site names, never dictation. */
internal data class BrowserTask(
    val mode: Mode,
    val sites: List<Site> = emptyList(),
    val laptop: Boolean = false,
) {
    enum class Mode {
        OPEN,
        TABS,
        HIDE,
        RESTORE,
        MUSIC,
    }

    enum class Site(val url: String) {
        YOUTUBE("https://www.youtube.com/"),
        GITHUB("https://github.com/"),
        GOOGLE("https://www.google.com/"),
        GMAIL("https://mail.google.com/"),
        MUSIC("https://music.apple.com/"),
        REDDIT("https://www.reddit.com/"),
        SPOTIFY("https://open.spotify.com/"),
        MAPS("https://maps.google.com/");

        fun tab(pkg: String) =
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .putExtra(Browser.EXTRA_CREATE_NEW_TAB, true)
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun wireValue() = (listOf(mode.name) + sites.map { it.name }).joinToString(",")

    companion object {
        const val CHROME = "com.android.chrome"
        private const val device = """(?:my |the )?(?:laptop|pc|computer|desktop)"""
        private val prefix = Regex("""^(?:on $device,? |(?:tell|ask) $device to )""")
        private val suffix = Regex(""" (?:on|in) $device$""")
        private const val chrome = """(?:the |my )?(?:google )?chrome(?: browser)?"""
        private val open = Regex("""^(?:open|start|launch) $chrome$""")
        private val hide = Regex("""^(?:close|hide|minimi[sz]e) $chrome$""")
        private val restore =
            Regex(
                """^(?:(?:open|reopen|launch) $chrome[, ]+(?:(?:and )?then |and )?)?(?:retrieve|retri|reopen|recover|restore|bring back|resume) (?:(?:all|my|the|previous|last|two|three|four|[1-4]|closed|chrome) )*(?:tabs?|session)(?: (?:in|on) $chrome)?$"""
            )
        private val start = Regex("""^(?:open|launch|go to|show me) """)
        private val before = Regex("""^(?:(?:in|on) )?$chrome(?:,? (?:and |then )?(?:open )?|,$)""")
        private val after = Regex(""" (?:on|in|using) $chrome$""")
        private val separate = Regex("""(?:,? (?:and then|then|and|plus|&) |, *)(?:open )?""")
        private val tab =
            Regex(
                """(?:^| )(?:(?:each |both )?(?:in|on|as|into) )?(?:(?:one|an|a|the|first|second|third|new|separate|another|other|different|next|chrome) )*tabs?(?: each)?$"""
            )
        private val sitesByName =
            mapOf(
                "youtube" to Site.YOUTUBE,
                "youtubecom" to Site.YOUTUBE,
                "github" to Site.GITHUB,
                "githubcom" to Site.GITHUB,
                "google" to Site.GOOGLE,
                "gmail" to Site.GMAIL,
                "applemusic" to Site.MUSIC,
                "reddit" to Site.REDDIT,
                "spotify" to Site.SPOTIFY,
                "googlemaps" to Site.MAPS,
            )

        fun parse(raw: String): BrowserTask? {
            if (raw.length !in 6..260) return null
            val words =
                Commands.clean(raw)
                    .trimEnd('.', '!', '?')
                    .replaceFirst(Regex("""^(?:(?:can you|could you|please|would you) )+"""), "")
            val laptop = prefix.containsMatchIn(words) || suffix.containsMatchIn(words)
            val text =
                words
                    .replaceFirst(prefix, "")
                    .replaceFirst(suffix, "")
                    .trimEnd(',')
                    .replaceFirst(Regex("""^please """), "")
            if (open.matches(text)) return BrowserTask(Mode.OPEN, laptop = laptop)
            if (hide.matches(text)) return BrowserTask(Mode.HIDE, laptop = laptop)
            if (
                restore.matches(text) ||
                    text in setOf("restore chrome", "reopen chrome", "bring back chrome")
            )
                return BrowserTask(Mode.RESTORE, laptop = laptop)
            if (
                laptop &&
                    text in
                        setOf(
                            "open apple music",
                            "launch apple music",
                            "open the apple music app",
                            "open apple music app",
                        )
            )
                return BrowserTask(Mode.MUSIC, laptop = true)
            val request = text.replaceFirst(start, "")
            val body = request.replaceFirst(before, "").replaceFirst(after, "").trim()
            if (
                text == request &&
                    !text.startsWith("chrome open ") &&
                    !text.startsWith("in chrome open ") &&
                    !text.startsWith("on chrome open ")
            )
                return null
            if (!laptop && body == request && !Regex("""\btabs?\b""").containsMatchIn(body))
                return null
            val pieces = body.split(separate)
            if (pieces.size !in 1..4) return null
            val sites =
                pieces.map {
                    val name = it.trim().replaceFirst(tab, "").removeSuffix(" in another").trim()
                    if (!name.matches(Regex("""[a-z .]+"""))) return null
                    sitesByName[Apps.key(name)] ?: return null
                }
            return BrowserTask(Mode.TABS, sites.distinct(), laptop)
        }
    }
}
