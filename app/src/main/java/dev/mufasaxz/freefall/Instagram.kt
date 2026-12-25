package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri

/** One explicit username only. Never infer a social action from an account suggestion. */
internal class Instagram private constructor(val username: String, val follow: Boolean) {
    fun intent() =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/$username/"))
            .setPackage(Apps.INSTAGRAM)

    data class Match(val index: Int, val state: String) {
        val done
            get() = state == "following" || state == "requested"
    }

    fun match(page: Page): Match? {
        val controls = page.controls
        if (controls.any { it.editable || it.search }) return null
        val header =
            controls.filter { it.top && (it.id in titles || it.name.removePrefix("@") == username) }
        if (
            header.none { it.name.removePrefix("@") == username } ||
                header.any { it.id in titles && it.name.removePrefix("@") != username }
        )
            return null
        val candidates =
            controls.withIndex().filter { (_, c) ->
                c.name in setOf("follow", "follow back", "following", "requested") &&
                    (c.clickable || c.name in setOf("following", "requested")) &&
                    // “Following” is also the caption under the number of accounts.
                    !Regex("count|label|stat|following_container").containsMatchIn(c.id)
            }
        val button =
            candidates
                .filter { (_, c) -> "profile_header" in c.id && "follow" in c.id }
                .singleOrNull()
                ?: candidates.singleOrNull()?.takeIf { (_, c) ->
                    (c.id.isEmpty() || "profile_header" in c.id) &&
                        controls.any {
                            "profile_header" in it.id || it.name.endsWith(" followers")
                        } &&
                        controls.none {
                            it.name.startsWith("suggested") || it.name == "discover people"
                        }
                }
                ?: return null
        return Match(button.index, button.value.name)
    }

    companion object {
        private val titles =
            setOf(
                "action_bar_title",
                "action_bar_title_text_view",
                "profile_header_username",
                "toolbar_title",
            )
        private const val app = "(?:instagram|insta|ig)"
        private const val user = "(?:profile (?:of )?|user(?:name)? |account )?@?([a-z0-9_.]{1,30})"
        private val patterns =
            listOf(
                Regex("""(follow|open|show) $user (?:on|in) $app(?: app)?"""),
                Regex(
                    """(?:open |on |in )?$app(?: app)?[, ]+(?:(?:and |then |and then )?)(follow|open|show) $user"""
                ),
                Regex(
                    """(?:open )?$app(?: app)?[, ]+(?:and )?(?:find|open|search(?: for)?) $user[, ]+(?:and |then |and then )?(follow)(?: (?:them|him|her|that account|this profile))?"""
                ),
            )

        fun parse(text: String): Instagram? {
            val clean =
                Commands.clean(text)
                    .trimEnd('!', '?', '.')
                    .replaceFirst(Regex("""^(?:please |can you |could you )+"""), "")
                    .replace(Regex("""\s+(?:dot|period)\s+"""), ".")
                    .replace(Regex("""\s+underscore\s+"""), "_")
                    .replace(Regex("""\bat (?:the rate )?(?=[a-z0-9_])"""), "@")
            for ((i, pattern) in patterns.withIndex()) {
                val m = pattern.matchEntire(clean) ?: continue
                val name = m.groupValues[if (i == 2) 1 else 2]
                if (
                    name.startsWith(".") ||
                        ".." in name ||
                        name.endsWith(".") ||
                        name in
                            setOf(
                                "accounts",
                                "reels",
                                "p",
                                "explore",
                                "stories",
                                "direct",
                                "all",
                                "everyone",
                                "them",
                                "me",
                                "him",
                                "her",
                                "people",
                                "this",
                                "someone",
                                "it",
                                "profile",
                                "user",
                            )
                )
                    return null
                return Instagram(name, i == 2 || m.groupValues[1] == "follow")
            }
            return null
        }
    }
}
