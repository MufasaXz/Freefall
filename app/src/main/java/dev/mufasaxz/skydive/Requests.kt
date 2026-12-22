package dev.mufasaxz.skydive

import java.text.Normalizer

data class Launcher(val pkg: String, val label: String, val activity: String = "")

object Apps {
    const val INSTAGRAM = "com.instagram.android"
    const val YOUTUBE = "com.google.android.youtube"
    const val TG = "org.telegram.messenger"
    const val WA = "com.whatsapp"
    const val BUSINESS = "com.whatsapp.w4b"

    fun key(name: String) =
        Normalizer.normalize(name, Normalizer.Form.NFKD).lowercase().filter { it.isLetterOrDigit() }

    private val aliases =
        mapOf(
            "yt" to "youtube",
            "youtub" to "youtube",
            "whatsup" to "whatsapp",
            "whatsap" to "whatsapp",
            "wa" to "whatsapp",
            "tg" to "telegram",
            "tellagram" to "telegram",
            "telegrahm" to "telegram",
            "tellygram" to "telegram",
            "telagram" to "telegram",
            "telegrame" to "telegram",
            "whatsappe" to "whatsapp",
            "whatsaap" to "whatsapp",
            "googlemaps" to "maps",
            "googlegallery" to "photos",
            "googlephotos" to "photos",
            "youtoob" to "youtube",
            "insta" to "instagram",
            "ig" to "instagram",
            "phonepay" to "phonepe",
            "phonep" to "phonepe",
            "trailnodes" to "trailnotes",
            "trailnotz" to "trailnotes",
            "trailnoted" to "trailnotes",
            "trailnots" to "trailnotes",
            "terminus" to "termius",
            "termus" to "termius",
            "termious" to "termius",
            "googlemail" to "gmail",
            "gpay" to "googlepay",
            "filemanager" to "files",
            "playstore" to "googleplaystore",
            "chessthree" to "chess3",
            "twitter" to "x",
        )
    private val packages =
        mapOf(
            "youtube" to YOUTUBE,
            "telegram" to TG,
            "whatsapp" to WA,
            "whatsappbusiness" to BUSINESS,
            "gmail" to "com.google.android.gm",
            "playstore" to "com.android.vending",
            "googleplaystore" to "com.android.vending",
            "maps" to "com.google.android.apps.maps",
            "files" to "com.google.android.apps.nbu.files",
            "photos" to "com.google.android.apps.photos",
            "phonepe" to "com.phonepe.app",
            "instagram" to "com.instagram.android",
            "amazon" to Shop.AMAZON.pkg,
            "amazonindia" to Shop.AMAZON.pkg,
            "flipkart" to Shop.FLIPKART.pkg,
            "myntra" to Shop.MYNTRA.pkg,
            "meesho" to Shop.MEESHO.pkg,
        )

    fun canonical(raw: String): String {
        val name = key(raw)
        return aliases[name] ?: name
    }

    fun matches(
        name: String,
        choices: List<Launcher>,
        approximate: Boolean = true,
    ): List<Launcher> {
        val spoken = name.trim().replace(Regex("(?i) (?:please|for me)$"), "")
        val raw =
            if (key(spoken) == "whatsapp") "whatsapp"
            else key(spoken.replace(Regex("(?i) (?:app|application)$"), ""))
        if (raw.isEmpty()) return emptyList()
        val q = canonical(raw)
        val scored =
            choices.mapNotNull {
                val label = key(it.label)
                val score =
                    when {
                        spoken.contains('.') && spoken.equals(it.pkg, true) -> 120
                        packages[q] == it.pkg -> 110
                        raw == label -> 105
                        q == label -> 100
                        !approximate || q.length < 4 || label.length < 4 -> return@mapNotNull null
                        label.startsWith(q) || it.label.split(' ').any { part -> key(part) == q } ->
                            90
                        q.length >= 5 &&
                            kotlin.math.abs(q.length - label.length) <= 2 &&
                            q.first() == label.first() -> {
                            val d = distance(q, label)
                            if (d > if (q.length >= 8) 2 else 1) return@mapNotNull null
                            80 - d
                        }
                        else -> return@mapNotNull null
                    }
                it to score
            }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second == best }.map { it.first }.distinctBy { it.pkg }
    }

    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val row = IntArray(prev.size)
            row[0] = i + 1
            for (j in b.indices) row[j + 1] =
                minOf(row[j] + 1, prev[j + 1] + 1, prev[j] + if (a[i] == b[j]) 0 else 1)
            prev = row
        }
        return prev.last()
    }
}

sealed interface Request {
    data class Chat(
        val pkg: String,
        val recipient: String,
        val body: String = "",
        val send: Boolean = false,
        val readLatest: Boolean = false,
    ) : Request

    data class Youtube(
        val query: String,
        val channel: String? = null,
        val videos: Boolean = false,
    ) : Request

    data class Photo(val share: Boolean) : Request

    data object QuickFile : Request
}

object Requests {
    private const val chatApp =
        """(?:what['’]?s ?(?:app|aap|up)(?: business)?|wa|tele ?gram|tell a gram|telly ?gram|tela ?gram|tg)"""
    private const val join = """(?:and then|and|then)"""
    private const val yt = """(?:you ?tube|y ?t)"""
    private const val quick = """(?:via|using|through|with|by|on) quick ?share"""

    private fun match(pattern: String, text: String) =
        Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(text)?.groupValues

    // Support a second spoken command after opening a messenger. Require an
    // explicit chat noun to keep a request such as "open Maps" unambiguous.
    fun inMessenger(text: String, pkg: String?): Request.Chat? {
        val app =
            when (pkg) {
                Apps.TG -> "Telegram"
                Apps.WA -> "WhatsApp"
                Apps.BUSINESS -> "WhatsApp Business"
                else -> return null
            }
        if (
            !Regex(
                    """(?i)^(?:open|find|search for|go to) (?:.{0,64} )?(?:group|grp|channel|chat)\b"""
                )
                .containsMatchIn(text)
        )
            return null
        return parse("$app $text") as? Request.Chat
    }

    fun parse(raw: String): Request? {
        val s =
            raw.trim()
                .replace(Regex("""\s+"""), " ")
                .replace(Regex("""(?i), (?=and |then )"""), " ")
                .replaceFirst(
                    Regex(
                        """(?i)^(open (?:telegram|tg|whats ?app|instagram)), (?=search|find|open)"""
                    ),
                    "$1 then ",
                )
                .replaceFirst(
                    Regex("""(?i), (?:and )?open it(?=,? (?:and|then) read|$)"""),
                    " then open it",
                )
        if (s.length > 740) return null
        val read =
            match(
                """(.{1,200}?) (?:and then|and|then) read(?: me)? (?:the )?(?:latest|last|most recent) (?:post|message)""",
                s,
            )
        if (read != null) {
            val base = parse(read[1]) as? Request.Chat ?: return null
            return base.takeIf { it.body.isBlank() && !it.readLatest }?.copy(readLatest = true)
        }
        val insta =
            match(
                """(?:open )?(?:instagram|insta)(?: app)?(?: $join)? (?:find|search(?: for)?|open|go to) (?:user |profile )?(@?[a-z0-9_.]{1,30})(?: $join (?:send (?:them |him |her )?(?:a )?message|message (?:them|him|her)|type|draft)(?: saying)?[,:]? (.{1,480}))?""",
                s,
            )
        if (insta != null)
            return Request.Chat(
                Apps.INSTAGRAM,
                insta[1].removePrefix("@"),
                insta[2],
                insta[2].isNotBlank() &&
                    Regex("""(?i) (?:and|then) (?:send|message) """).containsMatchIn(s),
            )
        val tg =
            match(
                """(?:open )?(?:telegram|tg)(?: app)?(?: $join)? (?:open |go to )?(?:https?://)?t\.me/([a-zA-Z0-9_]{5,32})/?""",
                s,
            )
        if (tg != null) return Request.Chat(Apps.TG, "@" + tg[1])
        val photo =
            match(
                """(?:open (?:the )?camera $join )?(?:take|click|capture|snap) (?:a |the )?(?:picture|photo|pic)(?: (?:in|with) (?:the )?camera)?( $join (?:go to files? $join )?share (?:it|this|this file|the photo|this photo)(?: $quick)?)?""",
                s,
            )
        if (photo != null) return Request.Photo(photo[1].isNotEmpty())
        if (
            match(
                """(?:(?:go to|open) (?:the )?files?(?: app)? $join )?(?:send|share) (?:this |the |a )?(?:file|document) $quick""",
                s,
            ) != null
        )
            return Request.QuickFile
        val video =
            match(
                    """(?:open )?$yt(?: app)?(?: $join)? (?:search(?: for)?|find|look up|open) (.{1,200})""",
                    s,
                )
                ?.get(1)
                ?: match("""(?:search(?: for)?|find|open) (.{1,200}?) (?:on|in) $yt(.*)""", s)
                    ?.let { it[1] + it[2] }
        if (video != null) {
            val follow =
                match(
                    """(.+?) $join (?:open|show|play|go to) (?:me )?(?:(?:the|a|that|this|its|their) )?(?:(.{1,65}?) )?channel(?:['’]s)?( videos?| $join (?:open|show|go to) (?:the )?videos?)?""",
                    video,
                )
            val direct = match("""(.{1,65}?) channel(?:['’]s)?( videos?)?""", video)
            if (follow != null)
                return Request.Youtube(
                    follow[1],
                    follow[2].ifBlank { follow[1] },
                    follow[3].isNotEmpty(),
                )
            if (direct != null) return Request.Youtube(direct[1], direct[1], direct[2].isNotEmpty())
            return Request.Youtube(video)
        }
        val prefix = match("""(?:open |in |on |using )?($chatApp)(?: app)?,?(?: $join)? (.+)""", s)
        val suffix = match("""(.+?) (?:on|in|via) ($chatApp)( .*)?""", s)
        val (app, action) =
            when {
                prefix != null -> prefix[1] to prefix[2]
                suffix != null -> suffix[2] to (suffix[1] + suffix[3])
                else -> return null
            }
        val pkg =
            when (Apps.canonical(app)) {
                "telegram" -> Apps.TG
                "whatsappbusiness" -> Apps.BUSINESS
                else -> Apps.WA
            }
        val destination = match("""(?:send|text) (.{1,350}?) to (.{1,80})""", action)
        if (
            destination != null &&
                !destination[1].matches(Regex("(?i)(?:a |the )?(?:text|message|msg)")) &&
                !action.contains(" saying ", true)
        )
            return Request.Chat(pkg, destination[2], destination[1], true)
        val normalized =
            action.replaceFirst(
                Regex(
                    "(?i) (?:and then|and|then) (?:open|select|tap) (?:it|the group|the chat|the channel)(?= (?:and|then) |$)"
                ),
                "",
            )
        val request =
            match(
                """(?:send (?:a |the )?(?:message|text|msg) to|message|text|chat with|open|find|search(?: for)?|go to|select) (.+)""",
                normalized,
            ) ?: return null
        val parts =
            match(
                """(.{1,80}?),? (?:$join (send|type|draft|write|say|message)(?: (?:a |the |this )?(?:message|text|msg))?(?: saying)?|(?:saying|that says|which says|says))[,:]? (.{1,600})""",
                request[1],
            )
        val recipient =
            (parts?.get(1) ?: request[1])
                .trim()
                .replace(
                    Regex(
                        """(?i)^(?:(?:the|my|a) )?(?:group|grp|chat|channel)(?: named| called| by (?:the )?name(?: of)?)? """
                    ),
                    "",
                )
                .replace(Regex("(?i)^the "), "")
                .replace(Regex("(?i)^a (?=.+ (group|grp|channel|chat)$)"), "")
                .replace(Regex("(?i) (group|grp|channel|chat)$"), "")
                .trim()
        if (
            recipient.isBlank() ||
                recipient.length > 80 ||
                Regex(
                        """(?i) (?:and|then) (?:send|type|open|share|delete|tap|write|draft|read|switch|forward) """
                    )
                    .containsMatchIn(recipient)
        )
            return null
        val rawBody = parts?.get(3).orEmpty()
        val sendAfter = Dictation.dispatch
        val after =
            parts?.get(2)?.lowercase() in
                setOf("type", "write", "draft", "say", "message", "send") &&
                sendAfter.containsMatchIn(rawBody)
        val body = if (after) rawBody.replace(sendAfter, "") else rawBody
        val send =
            after ||
                parts?.get(2).equals("send", true) ||
                action.startsWith("send ", true) ||
                action.startsWith("message ", true) ||
                action.startsWith("text ", true)
        if (
            parts == null &&
                (action.startsWith("send ", true) ||
                    Regex("""(?i)\b(?:type|write|send|draft|saying|delete|tap|share)$""")
                        .containsMatchIn(recipient))
        )
            return null
        return Request.Chat(pkg, recipient, body, send && body.isNotEmpty())
    }
}
