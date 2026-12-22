package dev.mufasaxz.freefall

import android.app.SearchManager
import android.content.Intent
import android.net.Uri

/** Gmail queries stay in Gmail, including requests that mention Google's website. */
internal data class MailSearch(val query: String, val web: Boolean) {
    fun appIntent() =
        Intent(Intent.ACTION_SEARCH).setPackage(FollowUp.GMAIL).putExtra(SearchManager.QUERY, query)

    fun webIntent() =
        Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://mail.google.com/mail/#search/${Uri.encode(query)}"),
            )
            .addCategory(Intent.CATEGORY_BROWSABLE)

    companion object {
        private const val gmail =
            """(?:g ?mail|google mail|gnail)(?: app| website| web| site| in (?:the )?browser)?"""
        private const val website =
            """(?:google(?: website| site)?|(?:the |my )?browser|chrome|(?:the )?web)"""
        private val webHint =
            Regex("""(?i)\b(?:google(?! mail\b)|website|site|browser|chrome|web)\b""")
        private val head =
            Regex(
                """(?i)^(?:(?:open|go to|in|on|using|use|search) (?:my |the )?)?(?:$gmail|$website)\b[, ]*(?:(?:and then|then|and|to) )?(?:(?:search(?: for)?|find|look for|look up|show me|locate|check|open|for)\b)?\s*"""
            )
        private val verb =
            Regex(
                """(?i)^(?:search(?: for)?|find|look for|look up|locate|show(?: me)?|check|open)\s+"""
            )
        private val destination =
            Regex(
                """(?i)(?:^| )(?:using|in|on|via|from(?= (?:the |my )?(?:$gmail|google website|google site))) (?:the |my )?(?:$gmail|$website)(?=$| (?:from|sent by|about|with|for|regarding|titled|subject|containing) )"""
            )
        private val noun =
            Regex(
                """(?i)^(?:(?:me|the|my|a|an|all|any|that|this|specific|latest|last|unread|starred|sent) )*(?:e-?mails?|mails?|inbox|messages?)\b[ ,:]*"""
            )
        private val field =
            Regex(
                """(?i)^(from|sent by|sent to|to) (.+?)(?: (about|regarding|with (?:the )?subject|subject|titled|for|containing|with the words)[: ]+(.+))?$"""
            )
        private val subject =
            Regex("""(?i)^(?:with (?:the )?subject|subject|titled|called)[: ]+(.+)$""")
        private val recent =
            Regex(
                """(?i)(?:^| )(?:(?:in|from|over|during) )?(?:the )?(?:last|past) (?:([1-9]\d{0,2}) )?(day|week|month|year)s?$"""
            )
        private val attachment = Regex("""(?i)(?:^| )(?:with|having) (?:an? )?attachments?$""")
        private val invalid =
            Regex(
                """(?i)\b(?:and then|then (?:send|delete|forward)|and (?:send|delete|forward|reply)|don't|do not|never)\b"""
            )

        private fun quoted(raw: String) =
            "\"" + raw.trim().trim('"', '“', '”').replace("\"", "") + "\""

        fun parse(raw: String): MailSearch? {
            if (raw.length !in 4..420 || raw.any(Char::isISOControl)) return null
            val text =
                raw.trim()
                    .replace(Regex("""\s+"""), " ")
                    .trimEnd('.', '?', '!')
                    .replaceFirst(
                        Regex("""(?i)^(?:(?:can you|could you|please|would you) )+"""),
                        "",
                    )
            val prefix = head.find(text)
            val request = verb.find(text)
            if (prefix == null && request == null) return null
            var what = text.drop((prefix ?: request!!).value.length)
            val route = destination.find(what)
            val hint = listOfNotNull(prefix?.value, route?.value).joinToString(" ")
            if (route != null) what = what.removeRange(route.range).trim()
            val box = noun.find(what)
            val explicit = Regex("""(?i)\b(?:g ?mail|gnail|google mail)\b""").containsMatchIn(hint)
            if (
                !explicit &&
                    (box == null ||
                        !Regex("""(?i)\b(?:e-?mails?|mails?|inbox)\b""").containsMatchIn(box.value))
            )
                return null
            // Leave "open Gmail" and drafting requests to the app and message routes.
            if (prefix != null && what.isBlank() && !prefix.value.contains("search", true))
                return null
            if (
                prefix != null &&
                    Regex(
                            """(?i)^(?:and |then )?(?:send|compose|draft|write|share|forward|delete)\b"""
                        )
                        .containsMatchIn(what)
            )
                return null
            val tags = mutableListOf<String>()
            val header = box?.value.orEmpty().lowercase()
            if ("unread" in header) tags.add("is:unread")
            if ("starred" in header) tags.add("is:starred")
            if ("sent " in header) tags.add("in:sent")
            what = what.removePrefix(box?.value.orEmpty()).trim()
            recent.find(what)?.let {
                val count = it.groupValues[1].toIntOrNull() ?: 1
                val age =
                    when (it.groupValues[2].lowercase()) {
                        "year" -> "${count}y"
                        "month" -> "${count}m"
                        "week" -> "${count * 7}d"
                        else -> "${count}d"
                    }
                tags.add("newer_than:$age")
                what = what.removeRange(it.range).trim()
            }
            if (attachment.containsMatchIn(what)) {
                tags.add("has:attachment")
                what = attachment.replace(what, "").trim()
            }
            val by = field.matchEntire(what)?.groupValues
            val title = subject.matchEntire(what)?.groupValues
            when {
                by != null -> {
                    val person =
                        by[2]
                            .trim()
                            .replace(Regex("""(?i) (?:at the rate|at) """), "@")
                            .replace(Regex("""(?i) dot """), ".")
                    val operator = if (by[1].endsWith("to", true)) "to:" else "from:"
                    tags.add(operator + if (FollowUp.address(person)) person else quoted(person))
                    val terms = by[4]
                    if (terms.isNotBlank())
                        tags.add(
                            if (by[3].endsWith("subject", true) || by[3].equals("titled", true))
                                "subject:" + quoted(terms)
                            else terms
                        )
                }
                title != null -> tags.add("subject:" + quoted(title[1]))
                else ->
                    tags.add(
                        what.replaceFirst(
                            Regex("""(?i)^(?:about|regarding|containing|for|with the words) """),
                            "",
                        )
                    )
            }
            val query = tags.joinToString(" ").trim()
            return MailSearch(
                if (
                    invalid.containsMatchIn(text.removePrefix(prefix?.value.orEmpty())) ||
                        !ChatIntent.safe(query) ||
                        query.length > 280
                )
                    ""
                else query,
                webHint.containsMatchIn(hint),
            )
        }
    }
}
