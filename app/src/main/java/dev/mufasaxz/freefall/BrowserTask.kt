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
internal data class BrowserTask(
    val mode: Mode,
    val sites: List<Site> = emptyList(),
    val link: String? = null,
) {
    fun tabs(pkg: String): List<Intent> =
        if (link != null) listOf(tab(link, pkg)) else sites.map { it.tab(pkg) }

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

        fun tab(pkg: String) = tab(url, pkg)
    }

    companion object {
        const val CHROME = "com.android.chrome"

        private fun tab(url: String, pkg: String) =
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .putExtra(Browser.EXTRA_CREATE_NEW_TAB, true)
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        private const val newTab =
            """(?:(?:a|an|one|another) )?(?:new |fresh |blank |another )(?:chrome |browser |google )?tab"""
        private val blank by lazy {
            Regex(
                """^(?:(?:(?:open|go to|launch|in|on) )?$chrome[, ]+(?:(?:and )?then |and )?)?(?:(?:open|start|create|make|add)(?: up| me)? )?$newTab(?: (?:in|on) $chrome)?$"""
            )
        }
        private val inTab by lazy {
            Regex(
                """^(?:(?:(?:open|go to|launch|in|on) )?$chrome[, ]+(?:(?:and )?then |and )?)?(?:open |go to |visit |search(?: for)? |look up )(.{2,160}?) in $newTab(?: (?:in|on) $chrome)?$"""
            )
        }
        private val visit by lazy {
            Regex("""^(?:open|go to|visit|launch) (\S+)(?: (?:in|on|using) $chrome)?$""")
        }
        private val domain =
            Regex("""^(?:https?://)?((?:[a-z0-9-]{1,63}\.)+[a-z]{2,24})(/[^\s]*)?$""")

        private fun address(text: String): String? =
            domain.matchEntire(text)?.let { "https://" + it.groupValues[1] + it.groupValues[2] }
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
            if (blank.matches(text)) return BrowserTask(Mode.TABS, listOf(Site.GOOGLE))
            visit.matchEntire(text)?.let { m ->
                address(m.groupValues[1])?.let { return BrowserTask(Mode.TABS, link = it) }
            }
            inTab.matchEntire(text)?.let { m ->
                val what = m.groupValues[1].trim()
                sitesByName[Apps.key(what)]?.let { return BrowserTask(Mode.TABS, listOf(it)) }
                if (!ChatIntent.safe(what)) return null
                if (" and " !in what && ',' !in what)
                    return BrowserTask(
                        Mode.TABS,
                        link =
                            address(what)
                                ?: Uri.parse("https://www.google.com/search")
                                    .buildUpon()
                                    .appendQueryParameter("q", what)
                                    .build()
                                    .toString(),
                    )
            }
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
