package dev.mufasaxz.freefall

/** Resolve the destination before interpreting app names, search terms or message bodies. */
internal data class PhoneTask(val peer: String?, val command: String) {
    companion object {
        private const val alias =
            """(?:other|second|connected|paired) (?:phone|device|mobile(?: phone)?)|phone (?:two|2|three|3)|main (?:phone|device)"""
        private val prefix =
            Regex("""(?i)^(?:on|ask|tell|use) (?:my |the )?($alias)(?: to|,|:)? (.+)$""")
        private val suffix =
            Regex(
                """(?i)^(.+?)[, ]+(?:on|using) (?:my |the )?($alias)(?:[, ]+((?:and|then) .+))?[.?!]*$"""
            )
        private val hindi =
            Regex(
                """(?i)^(?:mere )?(?:dusre|doosre|second) (?:phone|mobile) (?:pe|par|mein) (.+)$"""
            )
        private val generic = Regex("""(?i)$alias""")
        private val marker =
            Regex("""(?i)\b(?:on|ask|tell|use|using|from|with|dusre|doosre|second) """)
        private val literal =
            Regex("""(?i)\b(?:type|write|draft|reply|text|saying|message saying|msg saying)\b""")
        private val clicks = Regex("""(?i)^(?:(?:please|now|double|long) )*(?:click|tap|press)\b""")
        private val following = Regex("""(?i)^follow (?!up\b)""")
        private val harmless = Regex("""\b(?:save|cancel|ok|continue)\b""")
        private val dictated = Regex("""(?i)\b(?:then|and) (?:type|write|enter)\b""")
        private val sensitive =
            Regex(
                """(?i)\b(?:password|passcode|verification code|security code|secret key|api key|otp|pin|2fa|cvv|bank|pay|payment|transfer money|send money|withdraw|buy now|checkout|purchase|install|uninstall|delete|wipe|erase all|factory reset|grant|unlock|sign in|log in|publish)\b"""
            )
        private val direct =
            Regex(
                """(?i)^(?:open|launch|go to|switch to|search|find|look for|navigate|highlight|guide|scroll|show|hide|draw|sketch|paint|generate|create|solve|explain|compare|circle|type|reply|write|draft|select|choose|play|pause|set|take|capture|zoom|use blu to|use blue to|ask online|ask google|what|who|where|why|when|how|tell me|summari[sz]e|translate|increase|decrease|turn|double tap|long press|swipe from|pinch)\b"""
            )

        fun reserved(name: String) =
            generic.matches(Commands.clean(name)) ||
                Commands.clean(name) in
                    setOf("both phones", "all phones", "both devices", "all devices")

        fun peerName(
            spoken: String,
            connected: Collection<String>,
            aliases: Map<String, String> = emptyMap(),
        ): String? {
            val key = Commands.clean(spoken).removePrefix("my ").removePrefix("the ")
            connected
                .singleOrNull { it.equals(key, true) }
                ?.let {
                    return it
                }
            val numbered =
                when (key) {
                    "phone two" -> "phone 2"
                    "phone three" -> "phone 3"
                    "main device" -> "main phone"
                    else -> key
                }
            aliases.entries
                .singleOrNull { it.key.equals(numbered, true) && it.value in connected }
                ?.let {
                    return it.value
                }
            if (numbered in setOf("phone 2", "phone 3", "main phone"))
                return connected.singleOrNull { it.equals(numbered, true) }
            return if (generic.matches(key)) connected.singleOrNull() else null
        }

        fun resolve(
            raw: String,
            connected: Collection<String>,
            known: Collection<String>,
            aliases: Map<String, String> = emptyMap(),
        ): PhoneTask? {
            val text = raw.trim()
            if (!marker.containsMatchIn(text)) return null
            // “Share this” and “do the same” need the sender's last result or action.
            FollowUp.parse(text)?.let { if (it.app == null) return null }
            if (GalleryBatch.parse(text) != null) return null
            val peers = (connected + known).distinctBy { it.lowercase() }
            fun destination(name: String): String? =
                peerName(name, connected, aliases)
                    ?: if (generic.matches(name) && !name.startsWith("phone ", true)) null
                    else peerName(name, peers)
            // Explicit prefixes take priority. Leave trailing punctuation in a dictated message.
            prefix.matchEntire(text)?.let {
                return PhoneTask(
                    destination(it.groupValues[1]),
                    Commands.request(it.groupValues[2]),
                )
            }
            hindi.matchEntire(text)?.let {
                return PhoneTask(connected.singleOrNull(), Commands.request(it.groupValues[1]))
            }
            // Never interpret words inside dictated text as an instruction for another phone.
            // The name of a button, like Reply or Message, isn't dictated text.
            val clicking = (clicks.containsMatchIn(text) || following.containsMatchIn(text)) && !dictated.containsMatchIn(text)
            val bodyAt =
                if (clicking) Int.MAX_VALUE
                else literal.find(text)?.range?.first ?: Int.MAX_VALUE
            val post = suffix.matchEntire(text)
            if (post != null && post.groups[2]!!.range.first < bodyAt) {
                val command = (post.groupValues[1] + " " + post.groupValues[3]).trim()
                return PhoneTask(destination(post.groupValues[2]), Commands.request(command))
            }
            if (peers.isEmpty() || bodyAt == 0) return null
            val named = if (bodyAt == Int.MAX_VALUE) text.trimEnd('.', '!', '?') else text
            for (name in peers.sortedByDescending { it.length }) {
                val at = named.indexOf(name, ignoreCase = true)
                if (at < 0 || at >= bodyAt) continue
                val (target, command) = Commands.route(named, listOf(name))
                if (target != null && Commands.otherRequest(named) == null)
                    return PhoneTask(name, command)
                val match =
                    Regex(
                            """(?i)^(.+?) (?:on|using) (?:my |the )?${Regex.escape(name)},? ((?:then|and) .+)$"""
                        )
                        .matchEntire(named)
                if (match != null)
                    return PhoneTask(name, match.groupValues[1] + " " + match.groupValues[2])
            }
            return null
        }

        /** Receiving Blu reviews requests locally. No command can delegate to a third phone. */
        fun allowed(text: String): Boolean {
            if (
                text.isBlank() ||
                    text.length > 1500 ||
                    text.any {
                        it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt()
                    } ||
                    !ChatIntent.safe(text) ||
                    ConnectionRequest.sensitive(text) ||
                    sensitive.containsMatchIn(text)
            )
                return false
            GalleryBatch.parse(text)?.let {
                return it.returning
            }
            val s = Commands.clean(text)
            val follow = FollowUp.parse(text)
            if (s in Commands.stop) return true
            ConnectionRequest.parse(text)?.let {
                return it.radio != "phone"
            }
            if (
                s in
                    setOf(
                        "copy",
                        "read screen",
                        "read this",
                        "read messages",
                        "read clipboard",
                        "read my clipboard",
                        "scan screen",
                        "end session",
                        "confirm",
                        "swipe down",
                        "swipe up",
                    ) ||
                    s.startsWith("read ") ||
                    s.startsWith("copy ") ||
                    Commands.otherRequest(text) != null ||
                    follow != null && follow.app == null
            )
                return false
            if (
                s in
                    setOf(
                        "camera",
                        "back",
                        "go back",
                        "go home",
                        "home",
                        "recent apps",
                        "clear",
                        "volume up",
                        "volume down",
                        "help",
                        "paste",
                        "screenshot",
                        "keyboard enter",
                    )
            )
                return true
            if (
                NumberCommand.parse(s) != null ||
                    BrowserTask.parse(s) != null ||
                    BackgroundMusic.destination(s) != null ||
                    DeviceControls.parse(s) != null ||
                    VideoCommand.parse(s) != null ||
                    DisplayRequest.parse(s) != null ||
                    Capture.parse(s) != null ||
                    Touch.parse(s) != null
            )
                return true
            ClickTask.parse(text)?.let { task ->
                // A message dictated in full may be sent there. Pressing a Send, Share or Buy
                // button on something this person can’t see stays with whoever holds that phone.
                return task.steps.filterIsInstance<ClickTask.Click>().none {
                    ClickTask.serious(it.name) ||
                        Goal.blocked(it.name.lowercase().replace(harmless, " "))
                }
            }
            if (s.startsWith("tap ") || s.startsWith("click ")) return !Goal.blocked(s)
            if (
                Requests.parse(text) != null ||
                    MusicRequest.parse(s) != null ||
                    Directions.parse(text) != null ||
                        Nearby.parse(text, false) != null ||
                        PlaceQuestion.parse(text, false) != null ||
                    WhatsAppCall.parse(s) != null ||
                    Instagram.parse(text) != null ||
                    MailSearch.parse(text) != null ||
                    follow?.app != null ||
                    Shopping.parse(text) != null ||
                    Research.parse(text) != null ||
                    Goal.parse(text) != null ||
                    DrawingRequest.parse(text) != null ||
                    Commands.fileRequest(text)?.app != null
            )
                return true
            return direct.containsMatchIn(s)
        }
    }
}
