package dev.mufasaxz.skydive

object Commands {
    fun connections(online: Collection<String>, known: Collection<String>): String {
        val live = online.map { "$it · Connected" }
        val offline = known.filterNot { it in online }.sorted().map { "$it · Offline" }
        return (live + offline).joinToString("   /   ").ifEmpty { "No phones connected" }
    }

    fun request(raw: String): String {
        val stripped =
            raw.trim().replace(Regex("""(?i)^(?:(?:can|could|would|will) you |please )+"""), "")
        val text =
            if (
                Regex("""(?i)^(?:type|reply|share|send text|write|on) """).containsMatchIn(stripped)
            )
                stripped
            else stripped.removeSuffix("?")
        if (
            Regex("""(?i)^click (?:a |the )?(?:picture|pic|photo|image)(?: |$)""")
                .containsMatchIn(text)
        )
            return "take " + text.substringAfter(" ")
        val rules =
            listOf(
                "^(?:show me where to (?:tap|click)|show me where|where is|point out|highlight) (?:the )?" to
                    "highlight ",
                "^(?:open app switcher)$" to "recent apps",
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
            return prefix + text.drop(m.value.length).trimEnd('?')
        }
        return text
    }

    fun appSearch(text: String): Pair<String, String>? {
        val first =
            Regex(
                    """open (.{1,42}?) (?:then|and) search (?:for )?(.{1,220})""",
                    RegexOption.IGNORE_CASE,
                )
                .matchEntire(text)
        val last =
            Regex("""search (?:for )?(.{1,220}?) (?:in|on) (.{1,42})""", RegexOption.IGNORE_CASE)
                .matchEntire(text)
        val (app, query) =
            when {
                first != null -> first.groupValues[1] to first.groupValues[2]
                last != null -> last.groupValues[2] to last.groupValues[1]
                else -> return null
            }
        if (query.contains(" then ", true) || app.contains(" then ", true)) return null
        return app to query
    }

    data class FileRequest(val photo: Boolean, val destination: String?, val app: String? = null)

    fun fileRequest(text: String): FileRequest? {
        val m =
            Regex(
                    """(?:share|send|transfer) (?:a |the )?(file|photo|picture|image)(?: to (.{1,48})| (?:using|via|with) (.{1,48}))?""",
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
        listOf("sky dive", "skydive", "sky devie", "skidive", "sky die", "sky div", "skye dive")

    fun isDefaultWake(name: String) =
        clean(name) in listOf("skydive", "sky dive", "skidive", "sky devie")

    // Only ask the second decoder to verify a wake + command. This never supplies an action.
    fun verifyWake(phrase: String, name: String, key: String): Boolean {
        if (!isDefaultWake(name)) return false
        val keyword = clean(key).removePrefix("hey ")
        return Regex("""^(?:sky dive|sky div|ski div|ski dive) \[unk]""")
            .containsMatchIn(keyword) &&
            Regex(
                    """^(?:hey )?(?!sky diving )\S+(?: \S+){0,2} (?:turn|switch|set|open|opened|launch|take|click|search|find|send|type|share|show|draw|what|read) .+"""
                )
                .matches(clean(phrase))
    }

    fun heard(phrase: String, name: String, awake: Boolean, keyword: String = ""): String? {
        val words = clean(phrase).removePrefix("hey ")
        val standard = isDefaultWake(name)
        val aliases = if (standard) wakeNames else listOf(clean(name))
        if (
            standard &&
                keyword.removePrefix("hey ").startsWith("sky dive") &&
                words in setOf("skydive i", "sky device", "sky dev", "sky divvy")
        )
            return ""
        for (alias in aliases) {
            if (words == alias) return ""
            if (words.startsWith("$alias ")) return words.drop(alias.length + 1)
        }
        if (words in stop) return words
        // A wake-only match can open a listening window, never execute a guess.
        if (standard && words != "sky diving" && !words.startsWith("sky diving ")) {
            val key = clean(keyword).removePrefix("hey ")
            if (
                key in
                    setOf(
                        "sky dive",
                        "sky dive eye",
                        "sky div eye",
                        "ski div",
                        "ski dive",
                        "sky div",
                    )
            )
                return ""
            if (key == "sky dive [unk]" && words.startsWith("sky ")) return ""
        }
        return words.takeIf { awake && it.isNotBlank() }
    }

    // A second pass may improve dictation or recover a missed label. Never
    // let an uncertain transcription silently change the requested action.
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
                    clean.replace(Regex("(?i)^(?:hey )?sky(?:div|dev|deve|dove) "), "skydive ")
                else clean,
                wake,
                !named,
            ) ?: return first
        if (spoken in stop) return spoken
        if (spoken.isBlank()) return first
        val a = request(first)
        val b = request(spoken)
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
            DeviceControls.parse(b) is DeviceControls.Panel &&
                DeviceControls.parse(a) == null &&
                !sensitive(a)
        )
            return b
        if (DeviceControls.parse(b) != null && DeviceControls.parse(a) == DeviceControls.parse(b))
            return b
        if (
            Capture.parse(b) != null &&
                Capture.parse(a) != null &&
                a.substringBefore(' ') == b.substringBefore(' ')
        )
            return b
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

    fun route(raw: String, devices: Collection<String>): Pair<String?, String> {
        val text = raw.trim()
        for (name in devices.sortedByDescending { it.length }) {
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
            val suffix = " on $name"
            if (text.endsWith(suffix, true)) return name to text.dropLast(suffix.length).trim()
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

    fun remoteAllowed(text: String): Boolean {
        val s = clean(text)
        if (
            DeviceControls.parse(s) != null ||
                Capture.parse(s) != null ||
                Requests.parse(s) is Request.Photo
        )
            return true
        return s in setOf("camera", "open camera", "stop", "pause", "take over") ||
            listOf("open ", "guide ", "highlight ", "search for ", "type ").any { s.startsWith(it) }
    }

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
