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
        val rules =
            listOf(
                "^(?:show me where to (?:tap|click)|show me where|where is|point out|highlight) (?:the )?" to
                    "highlight ",
                "^(?:open app switcher)$" to "recent apps",
                "^(?:launch|bring up|open) (?:the )?" to "open ",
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

    fun heard(phrase: String, name: String, awake: Boolean): String? {
        val words = clean(phrase).removePrefix("hey ")
        val key = clean(name)
        val aliases = if (key == "skydive") listOf("sky dive", "skydive") else listOf(key)
        for (alias in aliases) {
            if (words == alias) return ""
            if (words.startsWith("$alias ")) return words.drop(alias.length + 1)
        }
        return words.takeIf { awake || it in stop }
    }

    fun route(raw: String, devices: Collection<String>): Pair<String?, String> {
        val text = raw.trim()
        for (name in devices.sortedByDescending { it.length }) {
            val prefix = "on $name "
            val suffix = " on $name"
            if (text.startsWith(prefix, true)) return name to text.drop(prefix.length).trim()
            if (text.endsWith(suffix, true)) return name to text.dropLast(suffix.length).trim()
        }
        return null to text
    }

    fun twoSteps(text: String): Pair<String, String>? {
        val match =
            Regex(
                    """open (.{1,48}?) then ((?:guide|find|highlight|tap|click) .{1,90}|scroll (?:up|down)|read screen)""",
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
