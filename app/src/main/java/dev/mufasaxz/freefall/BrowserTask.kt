package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri
import android.provider.Browser

internal data class WebQuery(val text: String, val chrome: Boolean = false) {
    fun intent() =
        Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/search")
                    .buildUpon()
                    .appendQueryParameter("q", text)
                    .build(),
            )
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .apply { if (chrome) setPackage(BrowserTask.CHROME) }

    companion object {
        private const val target =
            """(?:google(?: chrome)?|chrome|(?:the )?web|(?:the )?internet)"""
        private val prefix =
            Regex(
                """(?i)^(?:(?:open|launch) ($target)(?: app)?[, ]+(?:and then |then |and )?(?:search|look up|find)|search (?:on|in|using) ($target)|search (google|chrome))(?: for)? (.+)$"""
            )
        private val suffix = Regex("""(?i)^search (?:for )?(.+?) (?:on|in|using) ($target)$""")

        fun parse(words: String): WebQuery? {
            if (words.length !in 5..550 || GoogleRoute.parse(words) != null) return null
            val lead = prefix.matchEntire(words)?.groupValues
            val tail = suffix.matchEntire(words)?.groupValues
            val site =
                lead?.drop(1)?.take(3)?.firstOrNull { it.isNotEmpty() }
                    ?: tail?.get(2)
                    ?: return null
            val query = (lead?.last() ?: tail?.get(1) ?: return null).trim()
            if (
                query.isEmpty() ||
                    !ChatIntent.safe(query) ||
                    Regex(
                            """(?i)\b(?:and then|then|and (?:tap|open|click|send|share|order|buy|play))\b"""
                        )
                        .containsMatchIn(query)
            )
                return null
            return WebQuery(query, site.contains("chrome", true))
        }
    }
}

/** Use explicit Android browser intents to keep app links in Chrome. */
internal data class BrowserTask(val mode: Mode, val sites: List<Site> = emptyList()) {
    enum class Mode {
        OPEN,
        TABS,
        HIDE,
        RESTORE,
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

    companion object {
        const val CHROME = "com.android.chrome"
        private const val chrome = """(?:the |my )?(?:google )?chrome(?: browser)?"""
        private val open = Regex("""^(?:open|start|launch) $chrome$""")
        private val hide = Regex("""^(?:close|hide|minimi[sz]e) $chrome$""")
        private val restore =
            Regex(
                """^(?:(?:open|reopen|launch) $chrome[, ]+(?:(?:and )?then |and )?)?(?:retrieve|retri|reopen|recover|restore|bring back|resume) (?:(?:all|my|the|previous|last|two|three|four|[1-4]|closed|chrome) )*(?:tabs?|session)(?: (?:in|on) $chrome)?$"""
            )
        private val start = Regex("""^(?:open|launch|go to|show me) """)
        private val before =
            Regex("""^(?:(?:in|on) )?$chrome(?:,? (?:and then |and |then )?(?:open )?|,$)""")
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
                "musicapplecom" to Site.MUSIC,
                "reddit" to Site.REDDIT,
                "spotify" to Site.SPOTIFY,
                "googlemaps" to Site.MAPS,
            )

        fun parse(raw: String): BrowserTask? {
            if (raw.length !in 6..260) return null
            val text =
                Commands.clean(raw)
                    .trimEnd('.', '!', '?')
                    .replaceFirst(Regex("""^(?:(?:can you|could you|please|would you) )+"""), "")
            if (open.matches(text)) return BrowserTask(Mode.OPEN)
            if (hide.matches(text)) return BrowserTask(Mode.HIDE)
            if (
                restore.matches(text) ||
                    text in setOf("restore chrome", "reopen chrome", "bring back chrome")
            )
                return BrowserTask(Mode.RESTORE)
            val request = text.replaceFirst(start, "")
            val body = request.replaceFirst(before, "").replaceFirst(after, "").trim()
            if (
                text == request &&
                    !text.startsWith("chrome open ") &&
                    !text.startsWith("in chrome open ") &&
                    !text.startsWith("on chrome open ")
            )
                return null
            if (body == request && !Regex("""\btabs?\b""").containsMatchIn(body)) return null
            val pieces = body.split(separate)
            if (pieces.size !in 1..4) return null
            val sites =
                pieces.map {
                    val name = it.trim().replaceFirst(tab, "").removeSuffix(" in another").trim()
                    if (!name.matches(Regex("""[a-z .]+"""))) return null
                    sitesByName[Apps.key(name)] ?: return null
                }
            return BrowserTask(Mode.TABS, sites.distinct())
        }
    }
}
