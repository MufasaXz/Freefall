package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri

/** Resolve the user's explicit destination independently of the item and of any model output. */
internal data class MediaShare(
    val type: String,
    val destination: FollowUp,
    val visible: Boolean,
    val filename: String? = null,
) {
    companion object {
        private const val kind =
            """(?:photo|pic|picture|image|img|video|clip|movie|file|document|pdf|audio|recording|song)"""
        private val phrase =
            Regex(
                """(?i)^(?:(?:select|choose|pick) (?:this |that |the )?($kind)[, ]+(?:and |then )?)?(?:send|share|forward|transfer) (?:(this|the|my|that|an?|one|selected|the selected|this selected) )?($kind|it)?(?: from (?:my |the )?(?:gallery|photos|files))? *((?:on|to|with|via|using|through|in) .+)$"""
            )
        private val via =
            Regex("""(?i) (?:using|via|through|with) (?:nearby(?: share)?|quick share)$""")
        private val both =
            Regex(
                """(?i)(?:both|all)(?: of)? (?:my |the )?(?:connected |paired |other )?(?:phones|devices)|phone (?:2|two) and (?:phone )?(?:3|three)"""
            )

        fun multiple(target: String) = both.matches(target)

        fun parse(words: String): MediaShare? {
            val raw = words.trim().trimEnd('!', '?', '.').replace(via, "")
            if (raw.length > 320) return null
            val match = phrase.matchEntire(raw)?.groupValues ?: return null
            val noun =
                match[3].lowercase().takeUnless { it.isBlank() || it == "it" }
                    ?: match[1].lowercase()
            if (noun.isBlank() || match[1].isNotBlank() && !match[1].equals(noun, true)) return null
            val type =
                when (noun) {
                    "video",
                    "clip",
                    "movie" -> "video/*"
                    "file",
                    "document" -> "*/*"
                    "pdf" -> "application/pdf"
                    "audio",
                    "song",
                    "recording" -> "audio/*"
                    else -> "image/*"
                }
            val route = FollowUp.parse("share this image ${match[4]}") ?: return null
            if (
                route.app == null &&
                    (route.to.contains("quick share", true) ||
                        route.to.contains("nearby share", true))
            )
                return null
            val current =
                match[1].isNotBlank() ||
                    match[2].lowercase() in
                        setOf("this", "that", "the", "selected", "the selected", "this selected")
            return MediaShare(type, route, current)
        }
    }
}

/** A literal number uses only digits and an optional country prefix. No dialer control codes. */
internal object MessageAddress {
    fun number(raw: String): String? {
        if (!raw.matches(Regex("""\+?[\d() .-]{7,35}"""))) return null
        return raw.replace(Regex("""[() .-]"""), "").takeIf {
            Regex("""(?:\+[1-9]\d{6,14}|\d{7,15})""").matches(it)
        }
    }

    fun text(pkg: String, to: String, body: String): Intent {
        require(number(to) == to && body.isNotBlank())
        return Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", to, null))
            .setPackage(pkg)
            .putExtra("sms_body", body)
    }

    private const val service =
        """(?:google )?(?:messages?|messaging|sms|text messages?)(?: app)?"""
    private val sms =
        listOf(
            Regex(
                """(?i)^(?:send|text|message) (.+?) (?:to|with) (.+?) (?:through|via|on|using|in) (?:my )?$service$"""
            ),
            Regex(
                """(?i)^(?:send|text|message) (.+?) (?:through|via|on|using|in) (?:my )?$service to (.+)$"""
            ),
        )
    private val named =
        Regex(
            """(?i)^(?:send (?:a |an )?(?:text|sms|message)(?: (?:via|through|using|in|on) $service)? to|text|sms) (.+?) (?:saying|that says|says|with text) (.+)$"""
        )

    fun draft(raw: String): Pair<String, String>? {
        if (raw.length !in 5..1500 || FollowUp.parse(raw) != null || MediaShare.parse(raw) != null)
            return null
        val values = sms.firstNotNullOfOrNull { it.matchEntire(raw)?.groupValues }
        val (to, body) =
            if (values != null) values[2] to values[1]
            else {
                val m = named.matchEntire(raw)?.groupValues ?: return null
                if (Requests.parse(raw) is Request.Chat) return null
                m[1] to m[2]
            }
        val target =
            to.replaceFirst(
                    Regex(
                        """(?i)^(?:(?:this|the|my) )?(?:phone number|number|contact)(?: named| called)? """
                    ),
                    "",
                )
                .trim()
        if (!FollowUp.validName(target) || body.isBlank()) return null
        return target to body
    }
}
