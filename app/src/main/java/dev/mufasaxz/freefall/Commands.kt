package dev.mufasaxz.freefall

object Commands {
    fun connections(online: Collection<String>, known: Collection<String>): String {
        val live = online.map { "$it · Connected" }
        val offline = known.filterNot { it in online }.sorted().map { "$it · Offline" }
        return (live + offline).joinToString("   /   ").ifEmpty { "No phones connected" }
    }

    /** Remove a spoken greeting only at the start of an explicitly activated microphone. */
    internal fun tapRequest(raw: String, wake: String): String {
        val aliases =
            when {
                isDefaultWake(wake) -> "blu|blue|free ?fall"
                acceptsBlu(wake) -> "blu|blue"
                else -> Regex.escape(wake)
            }
        return raw.trim()
            .replaceFirst(Regex("""(?i)^(?:hey|hi|okay|ok)[, ]+(?:$aliases)(?:[,.!?। ]+|$)"""), "")
    }

    // Skip the expensive second recognizer only for exact, reversible first-pass commands.
    private val quick =
        Regex(
            """(?:open (?:phone|diall?er|camera|photos|gallery|maps|files|clock|settings|telegram|instagram|whatsapp|whats app|you ?tube|gmail|calculator)|battery level|volume (?:up|down)|(?:go )?home|scroll (?:up|down)|draw (?:a )?(?:cat|dog|heart|whale|tree|rainbow|star|flower|smiley)(?: on (?:my |the )?(?:home )?screen)?)"""
        )

    internal fun immediate(heard: String) =
        quick.matches(clean(heard)) ||
            NumberCommand.parse(heard).let {
                it == NumberCommand.Show || it == NumberCommand.Hide
            } ||
            BrowserTask.parse(heard)?.let { it.mode != BrowserTask.Mode.HIDE } == true

    fun request(raw: String): String {
        val source =
            raw.trim()
                .trimEnd('!', '?', '.')
                .replace(Regex("""(?i)^(?:zara |jara |please )+"""), "")
        HindiRequest.parse(source)?.let { return it }
        // Keep position requests intact before the broad "app name + kholo" rule.
        if (RowRequest.parse(source) != null) return source
        // Whole-command patterns only. Never translate embedded dictation.
        if (
            !Regex("""(?i)\b(?:mat|nahi|nahin|nhi|no|not|don.t|cancel|stop|never)\b""")
                .containsMatchIn(source)
        ) {
            val hindiApp =
                Regex(
                        """(?i)^(कैमरा|टेलीग्राम|व्हाट्सएप|व्हाट्सऐप|यूट्यूब|गूगल|camera|telegram|whats ?app|youtube|google) (?:ऐप )?(?:खोलो|खोल दो|ओपन करो|खोलना)[।]?$"""
                    )
                    .matchEntire(source)
            if (hindiApp != null) {
                val name =
                    when (val app = hindiApp.groupValues[1]) {
                        "कैमरा" -> "camera"
                        "टेलीग्राम" -> "Telegram"
                        "व्हाट्सएप",
                        "व्हाट्सऐप" -> "WhatsApp"
                        "यूट्यूब" -> "YouTube"
                        "गूगल" -> "Google"
                        else -> app
                    }
                return "open $name"
            }
            val hindiDrawing =
                Regex(
                        """(?i)^((?:होम |home )?(?:स्क्रीन|screen)) (?:पर|पे) (?:एक )?(बिल्ली|दिल|तारा|फूल|पेड़|cat|heart|star|flower|tree) (?:बनाओ|बना दो|ड्रॉ करो)[।]?$"""
                    )
                    .matchEntire(source)
            if (hindiDrawing != null) {
                val subject =
                    when (val item = hindiDrawing.groupValues[2]) {
                        "बिल्ली" -> "cat"
                        "दिल" -> "heart"
                        "तारा" -> "star"
                        "फूल" -> "flower"
                        "पेड़" -> "tree"
                        else -> item
                    }
                return "draw $subject on my " +
                    if (hindiDrawing.groupValues[1].contains(" ")) "home screen" else "screen"
            }
            val read =
                Regex(
                        """(?i)^(telegram|tg|whats ?app) (?:pe|par|mein|me) (.{1,55}?) (?:kholo|open karo) aur (?:uska |uski )?(?:latest|last|aakhri) (?:post|message) (?:padho|padh do|sunao)$"""
                    )
                    .matchEntire(source)
            if (read != null)
                return "open ${read.groupValues[1]} then open ${read.groupValues[2]} and read the latest post"
            val web =
                Regex(
                        """(?i)^google (?:pe|par|mein|me) (.{1,120}?) (?:search karo|dhundo)( aur (?:pehla|first) (?:result|link) (?:kholo|open karo))?$"""
                    )
                    .matchEntire(source)
            if (web != null)
                return "open Google and search for ${web.groupValues[1]}" +
                    if (web.groupValues[2].isNotEmpty()) " then open the first result" else ""
            val photo =
                Regex(
                        """(?i)^(?:(?:back |front )?camera (?:se|khol ke) )?(?:ek )?(photo|picture|pic|selfie) (?:lo|kheencho|kheecho|khicho|le lo|click karo)(?: aur (whats ?app|telegram|tg) (?:pe|par|mein|me) (.{1,50}?) ko (?:bhejo|bhej do|send karo))?$"""
                    )
                    .matchEntire(source)
            if (photo != null) {
                val front =
                    photo.groupValues[1].equals("selfie", true) || source.startsWith("front ", true)
                val take = if (front) "take a selfie" else "take a photo"
                return if (photo.groupValues[2].isBlank()) take
                else "$take and send it to ${photo.groupValues[3]} on ${photo.groupValues[2]}"
            }
            Regex(
                    """(?i)^(?:open|kholo) (?:karo |kar do )?(telegram|tg|whats ?app|youtube|camera|gallery|photos|settings|gmail|maps) (?:karo|kar do|kijiye|karna)$"""
                )
                .matchEntire(source)
                ?.let {
                    return "open " + it.groupValues[1]
                }
            val open =
                Regex(
                        """(?i)^([a-z0-9 ._-]{2,35}?) (?:app )?(?:khol(?:o|na| do| de| dijiye|iye)|open (?:kar(?:o|na| do| de)|kijiye))$"""
                    )
                    .matchEntire(source)
            if (open != null && !Regex("""(?i) (?:pe|par|mein|me) """).containsMatchIn(source))
                return "open " + open.groupValues[1]
            val group =
                Regex(
                        """(?i)^(telegram|whats ?app|tg) (?:pe|par|mein|me) (.{1,55}?) (?:khol(?:o| do)|open kar(?:o| do))$"""
                    )
                    .matchEntire(source)
            if (group != null)
                return "open ${group.groupValues[1]} then open ${group.groupValues[2]}"
            val draw =
                Regex(
                        """(?i)^((?:home )?screen) (?:pe|par) (?:ek )?([a-z ]{1,40}) (?:bana(?:o| do| de)|draw kar(?:o| do))$"""
                    )
                    .matchEntire(source)
            if (draw != null) return "draw ${draw.groupValues[2]} on my ${draw.groupValues[1]}"
        }
        val stripped =
            raw.trim()
                .replaceFirst(Regex("""(?i)^(?:opne|oepn|openn|opem|opn) """), "open ")
                .replace(
                    Regex(
                        """(?i)^(?:(?:(?:can|could|would|will) you(?: just)?|please|kindly|i (?:want|need) you to|help me to)[, ]+)+"""
                    ),
                    "",
                )
        val text =
            if (
                Regex("""(?i)^(?:type|reply|share|send text|write|on) """).containsMatchIn(stripped)
            )
                stripped
            else if (
                Regex("""(?i)\b(?:saying|type|draft|write|says|message|text) """)
                    .containsMatchIn(stripped)
            )
                stripped
            else
                stripped
                    .trimEnd('?', '.', '!')
                    .replace(Regex("""(?i),? (?:for me please|for me|please|kindly)$"""), "")
        // Accept common spoken word order without rewriting a recipient or a dictated message.
        if (
            !Regex(
                    """(?i)\b(?:type|send|write|message|draft|reply|text|saying|share|search|find)\b"""
                )
                .containsMatchIn(text)
        ) {
            Regex("""(?i)^([a-z0-9 ]{2,32}?) (?:app )?open(?: please)?$""").matchEntire(text)?.let {
                if (
                    Apps.canonical(it.groupValues[1]) in
                        setOf(
                            "telegram",
                            "whatsapp",
                            "youtube",
                            "gmail",
                            "maps",
                            "photos",
                            "camera",
                            "settings",
                            "instagram",
                            "phonepe",
                            "googlepay",
                            "googleplaystore",
                        )
                )
                    return "open " + it.groupValues[1]
            }
            if (Regex("""(?i)^open (?:the |my )?what['’]?s app$""").matches(text))
                return "open WhatsApp"
            Regex("""(?i)^open (?:the |my )?(.{1,45}?) (?:app|application)$""")
                .matchEntire(text)
                ?.let {
                    return "open " + it.groupValues[1]
                }
        }
        if (
            Regex(
                    """(?i)^click (?:a |the |my |one )?(?:picture|pic|photo|photograph|snapshot|selfie|image)(?: |$)"""
                )
                .containsMatchIn(text)
        )
            return "take " + text.substringAfter(" ")
        val rules =
            listOf(
                "^(?:show me where to (?:tap|click)|show me where|where is|point out|highlight) (?:the )?" to
                    "highlight ",
                "^(?:open app switcher)$" to "recent apps",
                "^(?:show me|check|tell me|what is) (?:the |my )?battery(?: level| percentage| status)?$" to
                    "battery level",
                "^show (?:me )?(?:my |the )?(?:photos|gallery)$" to "open photos",
                "^(?:open|start) (?:the |my )?camera (?:and |then )?click (?:a |one )?pick$" to
                    "open camera and click a pic",
                "^(?:clear|remove|erase|hide) (?:the |my )?(?:sketch|drawing|dots|doodle|screen drawing|art)$" to
                    "clear",
                "^(?:launch|bring up|start|go to(?! (?:the )?home)|take me to|open up|open) (?:(?:the|my) )?" to
                    "open ",
                "^(?:press|tap on|click on|tap|click) (?:the )?" to "tap ",
                "^(?:look up|google|search the web for) " to "search for ",
                "^(?:read my messages|read the messages)$" to "read messages",
                "^(?:read the screen|what is on my screen)$" to "read screen",
                "^(?:go to the home screen|go to home|take me home)$" to "home",
                "^(?:clear the drawing|clear drawing|clear screen)$" to "clear",
                "^(?:who is connected|which devices are connected|connected devices|connection status|what devices are connected)$" to
                    "connections",
            )
        for ((pattern, prefix) in rules) {
            val m = Regex(pattern, RegexOption.IGNORE_CASE).find(text) ?: continue
            return prefix + text.drop(m.value.length)
        }
        return text
    }

    fun appSearch(text: String): Pair<String, String>? {
        val first =
            Regex(
                    """open (.{1,42}?)(?: app)?,? (?:and then|then|and) (?:search|look) (?:for )?(.{1,220})""",
                    RegexOption.IGNORE_CASE,
                )
                .matchEntire(text)
        val last =
            Regex("""search (?:for )?(.{1,220}?) (?:in|on) (.{1,42})""", RegexOption.IGNORE_CASE)
                .matchEntire(text)
        val found =
            Regex("""(?:find|look for|look up|search up|buy|order|shop for) (?:me )?(.{1,220}?) (?:on|using|from) (?:the )?(.{1,42}?)(?: app)?""", RegexOption.IGNORE_CASE)
                .matchEntire(text)
        val hindi =
            Regex(
                    """(.{1,42}?) (?:(?:app )?(?:pe|par|pr|mein|me|mai|main)|(?:app )?(?:kholo|kholkar|khol kar|khol ke|open karo|open karke)(?:,? (?:aur|phir|and))?)(?: (?:jaake|jakar|jaakar))? (.{1,220}?) (?:ko )?(?:search|dhundo|dhoondo|dhundho|khojo|find)(?: (?:karo|karna|kar do|kardo|kar|kijiye|karke dikhao))?""",
                    RegexOption.IGNORE_CASE,
                )
                .matchEntire(text)
        val (app, query) =
            when {
                found != null -> found.groupValues[2] to found.groupValues[1]
                hindi != null -> hindi.groupValues[1] to hindi.groupValues[2]
                first != null -> first.groupValues[1] to first.groupValues[2]
                last != null -> last.groupValues[2] to last.groupValues[1]
                else -> return null
            }
        if (query.contains(" then ", true) || app.contains(" then ", true)) return null
        return app to query
    }

    data class FileRequest(
        val photo: Boolean,
        val destination: String?,
        val app: String? = null,
        val recipient: String? = null,
    )

    fun fileRequest(text: String): FileRequest? {
        val app = Requests.mobileMessenger
        val media =
            """(?:a |an |the |this |one )?(photo|picture|image|pic|file|document)(?: from (?:my |the )?(?:gallery|photos|files))?"""
        val via = """(?:on|in|using|via|through|with|to)"""
        val receive = """(?:the |my )?(?:group |grp |channel |chat |contact )?(.{1,64}?)"""
        val rules =
            listOf(
                """(?:send|share) $media $via ($app)(?: (?:to|with) $receive)?""" to
                    listOf(1, 2, 3),
                """(?:send|share) $media (?:to|with) $receive $via ($app)""" to listOf(1, 3, 2),
                """(?:open )?($app)(?: app)?(?: *, *(?:(?:and then|then|and) )?| (?:(?:and then|then|and) )?)(?:send|share) $media(?: (?:to|with) $receive)?""" to
                    listOf(2, 1, 3),
            )
        for ((pattern, order) in rules) {
            val parts =
                Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(text)?.groupValues ?: continue
            val name = parts[order[2]].trim().replace(Regex("(?i) (?:chat|group|grp|channel)$"), "")
            if (Regex("""(?i)\b(?:then|send|share|cancel|delete|open)\b""").containsMatchIn(name))
                return null
            return FileRequest(
                Commands.clean(parts[order[0]]) !in setOf("file", "document"),
                null,
                parts[order[1]],
                name.ifBlank { null },
            )
        }
        val m =
            Regex(
                    """(?:share|send|transfer) (?:a |an |the )?(file|photo|picture|image)(?: to (.{1,48})| (?:using|via|with) (.{1,48}))?""",
                    RegexOption.IGNORE_CASE,
                )
                .matchEntire(text) ?: return null
        return FileRequest(
            !m.groupValues[1].equals("file", true),
            m.groupValues[2].ifBlank { null },
            m.groupValues[3].takeUnless { it.isBlank() || it.equals("quick share", true) },
        )
    }

    fun clean(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")

    val stop = setOf("stop", "pause", "never mind", "cancel", "take over", "stop now")

    private val wakeNames =
        listOf("freefall", "free fall", "free full", "free fal", "free four", "free foil")

    fun isDefaultWake(name: String) = clean(name) in wakeNames

    fun acceptsBlu(name: String) = isDefaultWake(name) || clean(name) in setOf("blu", "blue")

    private val greeting = Regex("""(?:hey|hay|hi|he|high|a|k|pay|they) (?:blu|blue|blew)""")

    fun verifiedBluGreeting(first: String, second: String?, name: String, key: String = ""): Boolean {
        if (!acceptsBlu(name)) return false
        val said = clean(second.orEmpty().replace(Regex("[,.!?।-]"), " "))
        // Two recognizers that don’t know each other have to agree on anything less than the exact name.
        return if (clean(key) == "hey blue") greeting.matches(said)
        else clean(first) == "hey blew" && said in setOf("hey blu", "hey blue")
    }

    /** What the phone’s recognizer wrote after the name. Null if the name was [needed] and isn’t there. */
    internal fun own(words: String, wake: String, needed: Boolean): String? {
        val rest = tapRequest(words, wake)
        return rest.takeIf { !needed || it != words.trim() }
    }

    // Short unstressed "hey" can transcribe as "a". Only repair it if the
    // independent keyword recognizer heard the same name with "hey".
    fun verifiedPrefix(second: String?, name: String, key: String): String? {
        val keyword = clean(key).removePrefix("[unk] ")
        val once =
            second?.trim()?.let {
                val n = it.length / 2
                if (
                    n > 12 &&
                        it.length % 2 == 1 &&
                        it[n] == ' ' &&
                        it[n - 1] in ".?!" &&
                        it.take(n).equals(it.takeLast(n), true)
                )
                    it.take(n)
                else it
            }
        return when {
            isDefaultWake(name) &&
                (keyword.startsWith("hey free fall") || keyword.startsWith("free fall [unk]")) ->
                once
                    ?.replaceFirst(
                        Regex(
                            """(?i)^(?:a|hey) free ?falls[., ]+(?=(?:(?:can you|please) )?(?:draw|sketch) )"""
                        ),
                        "Hey Freefall ",
                    )
                    ?.replaceFirst(Regex("""(?i)^(?:a|they|day|yeah) (free ?fall)\b"""), "Hey $1")
                    ?.replaceFirst(
                        Regex("""(?i)^victoryfall(?=[, .]+(?:show|what|tell) )"""),
                        "Hey Freefall",
                    )
            acceptsBlu(name) && (keyword == "hey blue" || keyword.startsWith("hey blue ")) ->
                once?.replaceFirst(Regex("""(?i)^a (blu|blue)\b"""), "Hey $1")
            else -> second
        }
    }

    // A tentative wake only requests a second local pass.
    fun verifyWake(phrase: String, name: String, key: String): Boolean {
        val words = clean(phrase)
        // A clipped general transcript can still have an unambiguous keyword.
        // This only asks the second decoder to verify the wake and command together.
        val cue = clean(key).removePrefix("[unk] ")
        if (words.contains("free falling") || words.contains("freefalling")) return false
        if (isDefaultWake(name) && (cue == "hey free fall" || cue.startsWith("hey free fall ")))
            return true
        if (acceptsBlu(name) && (cue == "hey blue" || cue.startsWith("hey blue "))) return true
        if (
            acceptsBlu(name) &&
                (words == "hey blew" ||
                    Regex("""^hey bill (?:please )?(?:open|show|draw|search|find) .+""")
                        .matches(words) ||
                    Regex(
                            """^(?:hey|a|they) (?:blu|blue|blew) (?:open|up|launch|take|click|draw|type|read|send|search|show|play|set|turn|find|what) .+"""
                        )
                        .matches(words))
        )
            return true
        if (!isDefaultWake(name)) return false
        val keyword = clean(key).removePrefix("hey ")
        if (words.startsWith("the free fall ") && keyword.startsWith("[unk] free fall [unk]"))
            return true
        return Regex("""^(?:free fall|free full|free four|free fal) \[unk]""")
            .containsMatchIn(keyword) &&
            Regex(
                    """^(?:hey )?(?!free falling )\S+(?: \S+){0,2} (?:turn|switch|set|open|opened|launch|take|click|search|find|send|type|share|show|draw|sketch|what|read) .+"""
                )
                .matches(clean(phrase))
    }

    fun heard(phrase: String, name: String, awake: Boolean, keyword: String = ""): String? {
        val words = clean(phrase).removePrefix("hey ")
        val standard = isDefaultWake(name)
        val aliases =
            when {
                standard && clean(phrase).startsWith("hey ") -> wakeNames + listOf("blu", "blue")
                standard -> wakeNames
                clean(name) in setOf("blu", "blue") -> listOf("blue", "blu")
                else -> listOf(clean(name))
            }
        if (
            standard &&
                keyword.removePrefix("hey ").startsWith("free fall") &&
                words in setOf("freefall i", "free falls", "free foil", "free folly")
        )
            return ""
        for (alias in aliases) {
            if (words == alias) return ""
            if (words.startsWith("$alias ")) return words.drop(alias.length + 1)
        }
        if (words in stop) return words
        // A wake-only match can open a listening window, never execute a guess.
        if (standard && words != "free falling" && !words.startsWith("free falling ")) {
            val key = clean(keyword).removePrefix("hey ")
            if (
                key in
                    setOf(
                        "free fall",
                        "free fall eye",
                        "free fal eye",
                        "free four",
                        "free full",
                        "free fal",
                    )
            )
                return ""
            if (key == "free fall [unk]" && words.startsWith("free ")) return ""
        }
        return words.takeIf { awake && it.isNotBlank() }
    }

    // A second pass may improve dictation or recover a missed label. Never
    // let an uncertain transcription silently change the requested action.
    /** A verified online transcript supplies wording. Keep explicit destinations and negations. */
    internal fun online(first: String, result: String): String {
        val words = result.trim()
        if (words.isBlank() || words.startsWith("[") || words.startsWith("(")) return first
        val negative = Regex("""(?i)\b(?:no|not|never|don't|don’t|cancel|nahi|mat)\b|मत |नहीं""")
        if (negative.containsMatchIn(first) && !negative.containsMatchIn(words)) return first
        if (negative.containsMatchIn(words)) return words
        val phones = listOf("Phone 2", "Phone 3")
        val before = PhoneTask.resolve(first, phones, emptyList())
        val after = PhoneTask.resolve(words, phones, emptyList())
        if (before != null && (after == null || before.peer != after.peer)) return first
        return words
    }

    fun refined(first: String, transcript: String?, wake: String, named: Boolean): String {
        val single =
            transcript?.trim()?.let { raw ->
                val half = raw.length / 2
                if (
                    half > 12 &&
                        raw.length % 2 == 1 &&
                        raw[half] == ' ' &&
                        raw[half - 1] in ".?!" &&
                        raw.take(half).equals(raw.takeLast(half), true)
                )
                    raw.take(half)
                else raw
            }
        val clean =
            single?.trimEnd('.', '!', '?')?.replace(Regex("""[,.:!]\s+"""), " ") ?: return first
        if (clean.isEmpty() || clean.startsWith("[") || clean.startsWith("(")) return first
        val spoken =
            heard(
                if (named && isDefaultWake(wake))
                    clean.replace(Regex("(?i)^(?:hey )?free(?:fal|full|foil|four) "), "freefall ")
                else clean,
                wake,
                !named,
            ) ?: return first
        if (spoken in stop) return spoken
        if (spoken.isBlank()) return first
        val a = request(first)
        val b =
            request(
                spoken.replaceFirst(
                    Regex("""^open(?=telegram|whatsapp|youtube|camera|maps)"""),
                    "open ",
                )
            )
        val phones = listOf("Phone 2", "Phone 3")
        val firstTarget = PhoneTask.resolve(a, phones, emptyList())
        if (firstTarget != null) {
            val next = PhoneTask.resolve(b, phones, emptyList())
            if (next == null || firstTarget.peer != next.peer) return a
        }
        // A confirmed wake or microphone tap may recover a harmless drawing from
        // e.g. “to me a cat on the screen”. Never reinterpret an app action or text.
        if (
            DrawingRequest.parse(b)?.writing == false &&
                !Regex(
                        """(?i)\b(?:not|no|never|instead|don['’]?t|cancel|stop|open|tap|send|type|share|write|search|delete|call|take|click|switch|turn)\b"""
                    )
                    .containsMatchIn(a) &&
                (a.isBlank() ||
                    DrawingRequest.parse(a) != null ||
                    a.contains("screen") ||
                    a.startsWith("door ") ||
                    a.startsWith("straw ") ||
                    named &&
                        a.split(' ').size <= 3 &&
                        DeviceControls.parse(a) == null &&
                        Requests.parse(a) == null &&
                        Dictation.parse(a) == null &&
                        !sensitive(a))
        )
            return b
        val draft = Dictation.parse(a)
        // If the two passes disagree on a near-homophone, keep the review mandatory.
        val correction = Dictation.parse(b)
        if (
            correction?.send == true &&
                draft?.send != true &&
                (Regex("""(?i) (?:then|and) (?:sen|sent)(?: it| the message)?$""")
                    .containsMatchIn(a) ||
                    (draft == null &&
                        correction.body.split(' ').size >= 4 &&
                        a.replace(Dictation.dispatch, "").endsWith(" " + correction.body, true) &&
                        Dictation.dispatch.containsMatchIn(a)))
        )
            return b
        if (draft != null) {
            val preserved =
                single
                    ?.replaceFirst(Regex("""(?i)^(?:hey )?${Regex.escape(wake)}[,.:! ]+"""), "")
                    ?.trimEnd('.')
                    ?.let { Dictation.parse(it) }
            val better = Dictation.parse(b) ?: return a
            if (
                preserved != null &&
                    a.substringBefore(' ') in setOf("reply", "write", "draft", "text", "type") &&
                    draft.send == preserved.send &&
                    better.send == draft.send &&
                    Apps.key(preserved.body) == Apps.key(better.body)
            )
                return a.substringBefore(' ') +
                    " " +
                    preserved.body +
                    if (draft.send) " and send" else ""
            return if (
                better.send == draft.send && b.substringBefore(' ') == a.substringBefore(' ')
            )
                b
            else a
        }
        if (first.isBlank()) {
            if (b.startsWith("ask online ") || b.startsWith("ask google ") || b.startsWith("tap "))
                return first
            return b
        }
        if (
            named &&
                b.startsWith("draw ") &&
                !sensitive(a) &&
                (a.startsWith("draw ") ||
                    a.startsWith("dra") && a.substringAfterLast(' ') == b.substringAfterLast(' '))
        )
            return b
        if (
            b.startsWith("search for ") &&
                a.contains(" for ") &&
                Apps.key(a.substringAfter(" for ")) == Apps.key(b.substringAfter(" for ")) &&
                !sensitive(a) &&
                !sensitive(b)
        )
            return b
        if (
            DeviceControls.parse(b) is DeviceControls.Panel &&
                DeviceControls.parse(a) == null &&
                !sensitive(a)
        )
            return b
        if (DeviceControls.parse(b) != null && DeviceControls.parse(a) == DeviceControls.parse(b))
            return b
        // Never change the lens, destination or sharing intent from a second guess.
        Capture.parse(a)?.let {
            return if (it == Capture.parse(b)) b else a
        }
        if (
            Workflow.parse(b) != null &&
                Workflow.parse(a) != null &&
                !sensitive(a) &&
                !sensitive(b) &&
                a.substringBefore(' ') == b.substringBefore(' ')
        )
            return b
        val plan = Requests.parse(b)
        val original = Requests.parse(a)
        // A noisy launch verb may be recoverable when the device, recipient,
        // message and send instruction agree. The original transcript still
        // goes to Dictation.requiresReview before any dispatch.
        if (
            named &&
                plan is Request.Chat &&
                original == null &&
                plan.pkg == Apps.TG &&
                plan.body.isNotEmpty() &&
                a.contains("telegram ") &&
                a.contains(" open ") &&
                a.contains(plan.recipient) &&
                a.contains(plan.body) &&
                Dictation.dispatch.containsMatchIn(a) == plan.send &&
                !Regex("""\b(no|not|never|cancel|stop|don['’]?t)\b""").containsMatchIn(a)
        )
            return b
        if (
            plan is Request.Chat &&
                a.substringBefore(' ') == b.substringBefore(' ') &&
                (original !is Request.Chat ||
                    (original.pkg == plan.pkg && original.send == plan.send)) &&
                (!plan.send ||
                    a.contains("send ") ||
                    a.startsWith("message ") ||
                    a.startsWith("text "))
        )
            return b
        if (
            plan is Request.Youtube &&
                (original is Request.Youtube ||
                    a.startsWith("open you tube ") ||
                    a.startsWith("open youtube "))
        )
            return b
        if (
            plan is Request.Photo &&
                (original is Request.Photo ||
                    a.startsWith("take a photo ") ||
                    a.startsWith("take a picture ")) &&
                (!plan.share || a.contains("share"))
        )
            return b
        if (original != null) return a
        if (
            b.startsWith("ask online ") && !a.startsWith("ask online ") ||
                b.startsWith("ask google ") && !a.startsWith("ask google ")
        )
            return first
        if (a.startsWith("open ") && (a.contains(" then ") || a.contains(" and "))) return first
        if (a.startsWith("open ") && (b.contains(" then ") || b.contains(" and "))) return first
        if (
            a.startsWith("open ") &&
                a.substringAfter(" ") in setOf("camera", "photos", "maps", "settings")
        )
            return first
        if (named && b == "open photos" && a.startsWith("show me my ") && !sensitive(a)) return b
        val verb = a.substringBefore(' ')
        if (!verb.equals(b.substringBefore(' '), true)) {
            if (
                verb.lowercase() in setOf("what", "who", "when", "where", "why", "how", "which") &&
                    b.substringBefore(' ').lowercase() in
                        setOf("what", "who", "when", "where", "why", "how", "which")
            )
                return b
            return first
        }
        if (verb == "open" && b.count { it == ' ' } <= 4 && !sensitive(b)) return b
        if (sensitive(a) || sensitive(b)) return first
        return if (
            verb.lowercase() in
                setOf(
                    "type",
                    "reply",
                    "write",
                    "draw",
                    "search",
                    "ask",
                    "what",
                    "who",
                    "where",
                    "how",
                    "why",
                    "when",
                    "which",
                    "open",
                    "find",
                    "highlight",
                )
        )
            b
        else first
    }

    // A clearly spoken capture request in the second pass may correct an
    // unrecognized first pass, but must be confirmed before opening the camera.
    fun cameraSuggestion(
        first: String,
        transcript: String?,
        wake: String,
        named: Boolean,
    ): String? {
        if (
            !named ||
                first.isBlank() ||
                first.length > 50 ||
                sensitive(first) ||
                Regex(
                        """\b(?:not|no|never|cancel|stop|don['’]?t|open|launch|search|type|draw|ask|read|turn|set)\b"""
                    )
                    .containsMatchIn(clean(first)) ||
                Capture.parse(first) != null
        )
            return null
        val correction = refined("", transcript, wake, true)
        val capture = Capture.parse(correction) ?: return null
        if (capture.via != null || capture.returnToPeer) return null
        // A short unrecognized phrase can be offered for review. A recognized
        // command always wins over the second decoder's proposal.
        val original = request(clean(first))
        if (
            original in stop ||
                otherRequest(original) != null ||
                DeviceControls.parse(original) != null ||
                Requests.parse(original) != null ||
                Dictation.parse(original) != null ||
                Workflow.parse(original) != null ||
                original.substringBefore(' ') in
                    setOf(
                        "tap",
                        "highlight",
                        "scroll",
                        "play",
                        "go",
                        "show",
                        "find",
                        "what",
                        "who",
                        "why",
                        "how",
                        "when",
                        "where",
                    )
        )
            return null
        return correction.takeIf { original.split(' ').size in 2..5 }
    }

    private val otherPhone =
        Regex(
            """(?i)^(?:(?:on|ask|tell) (?:my |the )?other (?:phone|device|mobile(?: phone)?)(?: to|,)? (.+)|(.+) on (?:my |the )?other (?:phone|device|mobile(?: phone)?))$"""
        )

    fun otherRequest(raw: String): String? {
        val match = otherPhone.matchEntire(raw.trim()) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }
    }

    fun returnPhoto(command: String, local: String): String {
        val clean =
            command.replace(
                Regex(
                    """(?i) (?:and then|and|then) (?:share|send)(?: it| the (?:picture|photo))? (?:to|back to) ${Regex.escape(local)}$"""
                ),
                " and send it back",
            )
        return if (Capture.parse(clean)?.returnToPeer == true) clean else command
    }

    fun route(raw: String, devices: Collection<String>): Pair<String?, String> {
        val text = raw.trim()
        for (name in devices.sortedByDescending { it.length }) {
            val delegated =
                Regex("""(?i)^(?:ask|tell) (?:my )?${Regex.escape(name)} to (.+)$""")
                    .matchEntire(text)
            if (delegated != null) return name to request(delegated.groupValues[1])
            val camera =
                Regex(
                        """(?i)^((?:(?:open (?:the )?camera,? (?:(?:and|then) )?)?(?:click|take|capture|snap) (?:a |the )?(?:photo|pic|picture)|open (?:the )?camera)) (?:from|on|using|with) (?:my )?${Regex.escape(name)}(,? (?:and|then) .+)?$"""
                    )
                    .matchEntire(text)
            if (camera != null)
                return name to (camera.groupValues[1] + camera.groupValues[2].removePrefix(","))
            val namedPrefix =
                Regex("""(?i)^on (?:my )?${Regex.escape(name)},? (.+)$""").matchEntire(text)
            if (namedPrefix != null) return name to namedPrefix.groupValues[1]
            for (suffix in listOf(" on $name", " on my $name")) {
                if (text.endsWith(suffix, true)) return name to text.dropLast(suffix.length).trim()
            }
        }
        val other = otherRequest(text)
        if (other != null)
            devices.singleOrNull()?.let {
                return it to request(other)
            }
        return null to text
    }

    fun twoSteps(text: String): Pair<String, String>? {
        val match =
            Regex(
                    """open (.{1,48}?) (?:and then|then|and) ((?:guide|find|highlight|tap|click) .{1,90}|scroll (?:up|down)|read screen)""",
                    RegexOption.IGNORE_CASE,
                )
                .matchEntire(text.trim()) ?: return null
        if (match.groupValues.drop(1).any { it.contains(" then ", true) }) return null
        return match.groupValues[1] to match.groupValues[2]
    }

    /** Only explicit requests for ordinary text. Both phone names must match. */
    fun pullText(raw: String, local: String, devices: Collection<String>): Pair<String, String>? {
        val m =
            Regex(
                    """(?i)^copy (?:the |some )?(?:text|clipboard text) from (.{1,24}?) (?:and then|then|and) paste(?: it)? (?:in|into) (.{1,40}?) on (.{1,24})$"""
                )
                .matchEntire(raw.trim()) ?: return null
        if (!m.groupValues[3].equals(local, true)) return null
        val peer = devices.singleOrNull { it.equals(m.groupValues[1], true) } ?: return null
        val app = m.groupValues[2]
        if (Goal.blocked(app) || app.contains(" then ", true)) return null
        return peer to app
    }

    fun transfer(text: String, names: Collection<String>): Triple<String, String, Boolean>? {
        val copy = text.startsWith("copy ", true)
        if (!copy && !text.startsWith("send text ", true)) return null
        val peer = names.firstOrNull { text.endsWith(" to $it", true) } ?: return null
        val value = text.drop(if (copy) 5 else 10).dropLast(peer.length + 4).trim()
        return if (value.isEmpty()) null else Triple(peer, value, copy)
    }

    fun protectedPackage(id: String) =
        listOf(
                "permissioncontroller",
                "packageinstaller",
                "systemui",
                "authenticator",
                "banking",
                "password",
                "keyguard",
                "wallet",
                "bitwarden",
                "settings",
                "keychain",
                "onepassword",
                "paytm",
                "phonepe",
                "apps.nbu.paisa",
                "paypal",
                "money",
            )
            .any { id.contains(it, true) }

    private val risky =
        Regex(
            """\b(send|pay|delete|erase|remove|purchase|order|transfer|buy|sell|post|allow|grant|install|uninstall|submit|confirm|agree|accept|reset|subscribe|authorize|call|share|publish|checkout|login|password|unlock|block|wipe|sign in|sign out|save|cancel|ok|yes|continue)\b""",
            RegexOption.IGNORE_CASE,
        )

    fun sensitive(label: String) = risky.containsMatchIn(label)

    fun canAutoTap(label: String) =
        clean(label) in
            setOf(
                "search",
                "next page",
                "previous page",
                "home",
                "back",
                "inbox",
                "chats",
                "library",
                "albums",
                "explore",
                "notifications",
                "menu",
            )

    fun remoteAllowed(text: String) = PhoneTask.allowed(text)

    fun device(s: String) = s.trim().replace(Regex("[^A-Za-z0-9 _-]"), "").take(24).trim()

    fun validInviteHost(host: String): Boolean {
        val parts = host.split(".")
        if (
            parts.size != 4 ||
                parts.any { !it.matches(Regex("[0-9]{1,3}")) || it.toInt() !in 0..255 }
        )
            return false
        val (a, b) = parts.map { it.toInt() }
        return a == 10 || a == 192 && b == 168 || a == 172 && b in 16..31 || a == 169 && b == 254
    }
}
