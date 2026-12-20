package dev.mufasaxz.skydive

enum class Mode {
    Guide,
    Act,
    Ask,
}

object Commands {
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
