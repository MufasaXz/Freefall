package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri

internal data class AppLinks(
    val query: String,
    val install: Boolean = false,
    val copy: Boolean = false,
    val destination: FollowUp? = null,
) {
    val searchUrl
        get() = "https://play.google.com/store/search?q=${Uri.encode(query)}&c=apps"

    fun url(pkg: String?) =
        if (pkg == null) searchUrl else "https://play.google.com/store/apps/details?id=$pkg"

    fun launch(pkg: String?) = Intent(Intent.ACTION_VIEW, Uri.parse(url(pkg))).setPackage(STORE)

    fun title(page: Page) =
        page.controls.any {
            !it.editable && !it.clickable && it.top && Apps.key(it.label) == Apps.key(query)
        }

    fun installButton(page: Page): Int? {
        if (
            !install ||
                !title(page) ||
                page.controls.any {
                    it.editable ||
                        it.name in
                            setOf(
                                "sponsored",
                                "ad",
                                "install on more devices",
                                "choose a device",
                                "buy",
                                "pre-register",
                                "update",
                            )
                }
        )
            return null
        return page.uniqueRow { it.clickable && !it.editable && it.name == "install" }
    }

    companion object {
        const val STORE = "com.android.vending"
        private const val store = """(?:the )?(?:google )?play ?store"""
        private val prefix =
            Regex(
                """(?i)^(?:open |in |on )?$store[, ]+(?:(?:and then|and|then) )?(?:search(?: for)?|look up|find|open|install|download) (.+)$"""
            )
        private val suffix =
            Regex(
                """(?i)^(?:search(?: for)?|find|look up|install|download|open) (.+?) (?:from|on|in|using) $store$"""
            )
        private val install =
            Regex("""(?i)^(?:install|download (?:the |a )?(?:app|game)) (.{1,70})$""")
        private val tail =
            Regex(
                """(?i)[, ]+(?:and then|and|then) (install|download)(?: it| that| this| the app| the game)?$"""
            )
        private val share =
            Regex(
                """(?i)[, ]+(?:and then|and|then) (copy|share|send) (?:its |the |this |that )?(?:(?:play ?store|app|game) )?(?:link|url)(?: (.+))?$"""
            )
        private val link =
            Regex(
                """(?i)^(send|share|copy) (?:the )?(?:(?:google )?play ?store |app |game )?(?:link|url) (?:for|of|to) (.{1,60}?)(?: ((?:to|with|on|via) .+))?$"""
            )
        private val local =
            Regex(
                """(?i)^(send|share|copy) (.{1,60}?) (?:app |game |play ?store )?(?:link|url)(?: ((?:to|with|on|via) .+))?$"""
            )

        fun parse(words: String): AppLinks? {
            val text = words.trim().trimEnd('?', '.', '!')
            val send = share.find(text)
            val end = tail.find(text)
            val start = text.removeSuffix(send?.value ?: end?.value.orEmpty())
            val literal = link.matchEntire(start) ?: local.matchEntire(start)
            val result =
                prefix.matchEntire(start) ?: suffix.matchEntire(start) ?: install.matchEntire(start)
            val query =
                (literal?.groupValues?.get(2) ?: result?.groupValues?.get(1) ?: return null)
                    .replaceFirst(
                        Regex("""(?i)^(?:the |an? )?(?:app|game)(?: called| named)? """),
                        "",
                    )
                    .trim()
            if (
                query.length !in 1..70 ||
                    !ChatIntent.safe(query) ||
                    Regex(
                            """(?i)\b(?:then|and|profile|this|that|their|never|don't|delete|uninstall|apk|https?)\b"""
                        )
                        .containsMatchIn(query)
            )
                return null
            val target = literal?.groupValues?.get(3) ?: send?.groupValues?.get(2)
            val dest =
                target
                    ?.takeIf { it.isNotBlank() }
                    ?.let { FollowUp.parse("send this message $it") ?: return null }
            val action = literal?.groupValues?.get(1) ?: send?.groupValues?.get(1)
            val doInstall =
                end != null ||
                    result != null &&
                        Regex("""(?i)\b(?:install|download)\b""").containsMatchIn(start)
            if (action != null && doInstall) return null
            return AppLinks(query, doInstall, action != null, dest)
        }
    }
}

/** Only an account row with a username can become the selected Instagram profile. */
internal data class ProfileAction(
    val username: String?,
    val follow: Boolean,
    val first: Boolean,
    val copy: Boolean,
    val destination: FollowUp?,
) {
    companion object {
        private val head =
            Regex(
                """(?i)^(?:open |in |on )?(?:instagram|ig|insta)(?: app)?[, ]+(?:(?:then|and|and then) )?(?:search(?: for)?|find|open|look up) (?:username |user |profile )?@?([a-z0-9._]{1,30})(.*)$"""
            )
        private val action =
            Regex(
                """(?i)^(?:(?:and then|then|and) )?(?:(follow)(?: (?:the )?(first (?:one|person|profile|account|result|user)|them|him|her|this user))?)?(?:[, ]*(?:(?:and then|then|and) )?(copy|send|share) (?:the |their |his |her |that |this )?(?:instagram |insta |ig )?profile (?:link|url)(?:[, ]+(?:(?:and |then )?(?:send|share)(?: it| that) )?((?:to|with|on|via) .+))?)?$"""
            )

        fun parse(words: String): ProfileAction? {
            val text = words.trim().trimEnd('.', '!', '?')
            val lead = head.matchEntire(text)
            val name = lead?.groupValues?.get(1)?.lowercase()
            val rest = lead?.groupValues?.get(2)?.trimStart(' ', ',') ?: text
            val parts = action.matchEntire(rest)?.groupValues ?: return null
            val copy = parts[3].isNotBlank()
            val first = parts[2].startsWith("first", true)
            if (
                !copy && !first ||
                    first && name == null ||
                    name != null && Instagram.parse("open @$name on instagram") == null
            )
                return null
            val to =
                parts[4]
                    .takeIf { it.isNotBlank() }
                    ?.let { FollowUp.parse("send this message $it") ?: return null }
            return ProfileAction(name, parts[1].isNotEmpty(), first, copy, to)
        }

        fun visible(page: Page) =
            page.controls
                .filter {
                    it.top &&
                        !it.editable &&
                        it.id in
                            setOf(
                                "action_bar_title",
                                "action_bar_title_text_view",
                                "profile_header_username",
                                "toolbar_title",
                            )
                }
                .map { it.name.removePrefix("@") }
                .distinct()
                .singleOrNull()
                ?.takeIf { n ->
                    Instagram.parse("open @$n on instagram") != null &&
                        page.controls.any {
                            "profile_header" in it.id || it.name.endsWith(" followers")
                        }
                }
    }

    fun result(page: Page): Int? {
        val query = username ?: return null
        if (page.queryField(query) == null) return null
        val candidates =
            page.controls.indices.filter { i ->
                val c = page.controls[i]
                c.clickable &&
                    !c.editable &&
                    c.id in
                        setOf(
                            "row_search_user_username",
                            "row_user_username",
                            "search_result_username",
                            "username",
                            "row_search_user_name_username",
                            "row_search_user_username_textview",
                        ) &&
                    c.name.removePrefix("@").matches(Regex("[a-z0-9._]{1,30}"))
            }
        return if (first) candidates.firstOrNull()
        else candidates.singleOrNull { page.controls[it].name.removePrefix("@") == query }
    }
}
