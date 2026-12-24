package dev.mufasaxz.freefall

/** A request about one file: what it is called, where it is and what should happen to it. */
internal data class FileTask(
    val name: String,
    val action: Action,
    /** The phone to search, as spoken. Null means this phone. */
    val from: String? = null,
    /** Everything after “send it”, such as “to phone 3” or “on Telegram to someone”. */
    val route: String? = null,
    val kind: Kind = Kind.ANY,
    /** False when nothing in the words says this is a file. A miss then falls through quietly. */
    val sure: Boolean = true,
) {
    enum class Action {
        FIND,
        OPEN,
        SHARE,
    }

    enum class Kind(val label: String, val ends: Set<String> = emptySet(), val mime: String = "") {
        ANY("file"),
        PDF("PDF", setOf("pdf")),
        APK("app file", setOf("apk", "apks", "xapk")),
        IMAGE("photo", mime = "image/"),
        VIDEO("video", mime = "video/"),
        AUDIO("song", mime = "audio/"),
        DOCUMENT(
            "document",
            setOf("pdf", "doc", "docx", "txt", "rtf", "odt", "xls", "xlsx", "csv", "ppt", "pptx", "md"),
        ),
        ARCHIVE("zip", setOf("zip", "rar", "7z", "tar", "gz"));

        fun accepts(name: String, type: String?): Boolean =
            this == ANY ||
                name.substringAfterLast('.', "").lowercase() in ends ||
                mime.isNotEmpty() && type?.startsWith(mime) == true
    }

    companion object {
        private const val noun =
            """(?:files?|documents?|docs?|pdf|apk|app file|photo|picture|image|pic|screenshot|video|clip|movie|song|audio|recording|music|zip|folder)"""
        private const val phones =
            """(?:my |the |your )?(?:main (?:phone|device|mobile)|phone (?:two|three|2|3|1|one)|(?:other|second|third|connected|paired) (?:phone|device|mobile))"""
        private const val places =
            """(?:my |the |this )?(?:files?(?: manager| by google)?|file ?manager|downloads?|documents?|pictures?|photos|gallery|music|movies|videos|internal storage|storage|sd card)(?: (?:app|folder|section|directory|tab))?"""
        private const val join = """(?:[, ]+(?:and then|then|and)|,) """
        private const val it =
            """(?:it|this|that|them|the file|this file|that file|this one|that one|the same)"""
        private val polite =
            Regex(
                """(?i)^(?:(?:please|kindly|just|can you|could you|will you|would you|i want you to|i want to|help me|blu|hey blu)[, ]+)+"""
            )
        private val opening =
            Regex(
                """(?i)^(?:open|go to|go in|go into|look in|check|search in|search|in|from) ($places)(?:$join|[, ]+)(?=(?:search|find|look|locate|get|open|share|send|forward|transfer|show|pick|select|choose)\b)"""
            )
        private val seek =
            Regex(
                """(?i)^(search(?: for)?|find(?: me)?|look for|look up|locate|get(?: me)?|fetch|bring(?: me)?|pick|select|choose|open|show(?: me)?|share|send(?: me)?|forward|transfer|move|copy) (.+)$"""
            )
        private val chain =
            Regex(
                """(?i)^(.+?)$join(share|send|forward|transfer|open|show|copy|move)(?: me)?(?: $it)?(?: ((?:to|with|via|using|through|on|in) .+))?$"""
            )
        private val named = Regex("""(?i)^(.+\.[a-z][a-z0-9]{1,7})(?: ((?:to|with|via|using|through|on|in|from) .+))?$""")
        private val routed = Regex("""(?i)^(.+?) ((?:to|with|via|using|through|on|in) .+)$""")
        private val lead =
            Regex(
                """(?i)^(?:(?:for|a|an|the|this|that|my|me|any|one|downloaded) )*(?:($noun)(?: (?:named|called|titled|with (?:the )?name|name|of|by name))? )(?=\S)"""
            )
        private val tail = Regex("""(?i) ($noun)$""")
        private val inPlace = Regex("""(?i) (?:from|in|inside|on) $places$""")
        private val article = Regex("""(?i)^(?:(?:for|the|this|that|my|a|an) )+""")
        private val called = Regex("""(?i)^(?:named|called|titled) """)
        private val extension = Regex("""(?i)\.[a-z][a-z0-9]{1,7}$""")
        private val other =
            Regex(
                """(?i)\b(?:location|screen|link|url|contact|number|wi-?fi|password|hotspot|clipboard|status|message|msg|text|reply|answer|price|prices|channel|playlist|website|tab|app|apps|username|profile|chat|group|user)\b"""
            )
        private val vague =
            setOf("it", "this", "that", "them", "one", "all", "something", "anything", "everything")

        fun parse(raw: String, isPhone: (String) -> Boolean = { false }): FileTask? {
            if (raw.length > 400) return null
            var text =
                raw.trim()
                    .trimEnd('.', '!', '?', ',')
                    .replace(Regex("""\s+"""), " ")
                    .replaceFirst(polite, "")
            var sure = false
            opening.find(text)?.let { found ->
                sure = true
                text = text.substring(found.range.last + 1)
            }
            // “Search downloads for my resume” names the place first.
            Regex("""(?i)^(?:search|look in|check) ($places) for (.+)$""").matchEntire(text)?.let {
                sure = true
                text = "find " + it.groupValues[2]
            }
            val start = seek.matchEntire(text) ?: return null
            val verb = start.groupValues[1].lowercase().substringBefore(' ')
            var subject = start.groupValues[2]
            var route: String? = null
            var action =
                when (verb) {
                    "open", "show" -> Action.OPEN
                    "share", "send", "forward", "transfer", "move", "copy" -> Action.SHARE
                    else -> Action.FIND
                }
            val direct = action == Action.SHARE
            val chained = chain.matchEntire(subject)
            if (chained != null) {
                subject = chained.groupValues[1]
                route = chained.groupValues[3].ifBlank { null }
                action =
                    if (chained.groupValues[2].lowercase() in setOf("open", "show")) Action.OPEN
                    else Action.SHARE
                if (action == Action.OPEN && route != null) return null
            }
            // A second instruction that was not about this file belongs to another command.
            if (Regex("""(?i)\b(?:and|then) (?:send|share|open|play|type|write|message|tell|ask|read|call|delete|remove|archive|reply|\w+ (?:it|them)$)\b""").containsMatchIn(subject))
                return null

            var from: String? = null
            fun phone(pattern: String): Boolean {
                val m = Regex("""(?i)^(.+?),? $pattern (.+)$""").matchEntire(subject) ?: return false
                val rest = m.groupValues[2]
                val device =
                    Regex("""(?i)^($phones)(?:(?: |, )(.*))?$""").matchEntire(rest)?.let {
                        it.groupValues[1] to it.groupValues[2]
                    }
                        ?: rest
                            .split(' ')
                            .let { words ->
                                (words.size downTo 1).firstOrNull {
                                    isPhone(words.take(it).joinToString(" "))
                                }
                                    ?.let { n ->
                                        words.take(n).joinToString(" ") to
                                            words.drop(n).joinToString(" ")
                                    }
                            }
                        ?: return false
                val after = device.second.trim()
                if (after.isNotEmpty()) {
                    if (!direct || !after.startsWith("to ", true) && !after.startsWith("with ", true))
                        return false
                    route = after
                } else if (direct && pattern == "on") return false
                from = device.first.replaceFirst(Regex("(?i)^(?:my|the|your) "), "")
                subject = m.groupValues[1]
                return true
            }
            phone("from") || phone("on") || phone("in")
            if (from != null && verb == "open") return null

            if (direct && chained == null && route == null) {
                val split = named.matchEntire(subject)?.takeIf { it.groupValues[2].isNotEmpty() }
                    ?: routed.matchEntire(subject)
                if (split != null) {
                    subject = split.groupValues[1]
                    route = split.groupValues[2]
                }
            }
            for (i in 0..1)
                inPlace.find(subject)?.let {
                    sure = true
                    subject = subject.substring(0, it.range.first)
                }
            var word = ""
            lead.find(subject)?.let {
                word = it.groupValues[1]
                subject = subject.substring(it.range.last + 1)
            }
            tail.find(subject)?.let {
                if (word.isEmpty()) word = it.groupValues[1]
                subject = subject.substring(0, it.range.first)
            }
            val file =
                subject
                    .replaceFirst(called, "")
                    .replaceFirst(article, "")
                    .trim()
                    .trim('"', '\'', '“', '”')
            val ends = extension.containsMatchIn(file)
            if (
                file.length !in 2..150 ||
                    Apps.key(file).length < 2 ||
                    Commands.clean(file) in vague ||
                    Regex("""(?i)^$noun$""").matches(file) ||
                    ".." in file ||
                    file.any { it in "/\\:*?|<>" || it.isISOControl() } ||
                    !ChatIntent.safe(file)
            )
                return null
            if (word.isEmpty() && !ends && !sure) {
                if (other.containsMatchIn(file)) return null
                // “Send hi to …” is a message. “Share … to …” and “get … from a phone” are not.
                if (verb == "send" && from == null && !(route != null && toPhone(route!!, isPhone)))
                    return null
                if (action == Action.OPEN && chained == null) return null
                if (direct && route == null) return null
                if (action == Action.FIND && verb !in setOf("find", "locate") && from == null)
                    return null
                if (Regex("""(?i) (?:on|in|near|under|below) """).containsMatchIn(" $file "))
                    return null
            }
            sure =
                sure ||
                    word.isNotEmpty() ||
                    ends ||
                    from != null && (chained != null || verb in setOf("get", "fetch", "bring", "send", "share", "transfer", "copy", "move")) ||
                    direct && route?.let { it.startsWith("to ", true) || it.startsWith("with ", true) } == true
            // “Find … on phone 2” with no file word can still mean something on its screen.
            if (from != null && !sure) return null
            return FileTask(file, action, from, route, kind(word), sure)
        }

        private fun toPhone(route: String, isPhone: (String) -> Boolean): Boolean {
            val name = route.substringAfter(' ')
            return Regex("""(?i)^$phones$""").matches(name) || isPhone(name)
        }

        private fun kind(word: String) =
            when (word.lowercase()) {
                "pdf" -> Kind.PDF
                "apk", "app file" -> Kind.APK
                "photo", "picture", "image", "pic", "screenshot" -> Kind.IMAGE
                "video", "clip", "movie" -> Kind.VIDEO
                "song", "audio", "recording", "music" -> Kind.AUDIO
                "doc", "docs" -> Kind.DOCUMENT
                "zip" -> Kind.ARCHIVE
                // People call almost anything a file or a document.
                else -> Kind.ANY
            }
    }
}

/** Where a found file goes: paired phones, this phone, or an app on this phone. */
internal data class FilePlaces(
    val phones: Set<String> = emptySet(),
    val here: Boolean = false,
    val app: String? = null,
    val missing: String? = null,
) {
    companion object {
        private val everyone =
            Regex("""(?i)^(?:both|all|everyone)(?: of)?(?: (?:my |the )?(?:other |connected |paired )?(?:phones|devices|mobiles))?$""")
        private val self =
            Regex("""(?i)^(?:me|here|this (?:phone|device|mobile)|my phone|back|back here|back to me)$""")
        private val phone =
            Regex("""(?i)^(?:main (?:phone|device)|phone (?:one|two|three|1|2|3)|(?:other|second|third|connected|paired) (?:phone|device|mobile))$""")

        fun parse(
            route: String?,
            source: String?,
            peers: Collection<String>,
            isSelf: (String) -> Boolean,
            identify: (String) -> String?,
        ): FilePlaces {
            if (route == null) return FilePlaces(here = source != null)
            val target = route.replaceFirst(Regex("""(?i)^(?:to|with|on|in|via|using|through) """), "")
            val parts =
                target
                    .split(Regex("""(?i)\s*(?:,|&|\band\b|\bor\b|\bplus\b)\s*(?:to |with |on )?"""))
                    .map { it.trim().replaceFirst(Regex("(?i)^(?:my|the) (?=\\S)"), "") }
                    .filter { it.isNotEmpty() }
            val phones = linkedSetOf<String>()
            var here = false
            for (part in parts) {
                when {
                    everyone.matches(part) -> {
                        phones += peers.filter { it != source }
                        if (source != null) here = true
                    }
                    self.matches(part) || isSelf(part) -> here = true
                    else -> {
                        val name = identify(part)
                        when {
                            name != null -> if (name != source) phones += name
                            phone.matches(part) -> return FilePlaces(missing = part)
                            // One unknown name makes the whole phrase a person or an app.
                            else -> return FilePlaces(here = source != null, app = route)
                        }
                    }
                }
            }
            return FilePlaces(phones, here)
        }
    }
}
