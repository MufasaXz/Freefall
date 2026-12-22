package dev.mufasaxz.freefall

/** Only the user's request can supply values. Screen text never becomes a new command. */
data class Goal(val app: String?, val steps: List<Step>) {
    sealed interface Step

    data class Seek(val label: String, val desired: Boolean? = null) : Step

    data class Fill(val field: String?, val value: String) : Step

    data class Search(val query: String) : Step

    data class Scroll(val down: Boolean) : Step

    companion object {
        private val launch = Regex("""(?i)^open (.{1,48}?),? (?:and then|then|and) (.+)$""")
        private val use = Regex("""(?i)^use (.{1,48}?) to (.+)$""")
        private val switch =
            Regex(
                """(?i)^(?:(?:turn|switch) (on|off)|enable|disable|turn|switch|set) (?:the )?(.{1,65}?)(?: (on|off))?$"""
            )
        private val ordered =
            Regex("""(?i)^(sort|filter)(?: (?:the )?(?:list|results|items))? by (.{1,60})$""")
        private val creation =
            Regex(
                """(?i)^(?:create|add|make) (?:a |an )?(?:new )?(.{1,40}?) (?:called|named|titled) (.{1,110})$"""
            )
        private val inside =
            Regex(
                """(?i)^(?:in|inside|using|on) (.+?)(?:, | (?=(?:go|open|take|turn|enable|disable|navigate|change|show|select|find|choose|create|start|switch|look|set|scroll|search|enter|type|fill|tap|play|sort|filter|view|check|edit|add)\b))(.+)$"""
            )
        private val here =
            Regex(
                """(?i)^(?:navigate to|go to|take me to|bring up|select|choose|show me|switch to|look for|view|enable|disable|turn|switch|sort|filter|fill(?: in)?|create|edit|check|add|play) .+"""
            )
        private val join =
            Regex(
                """(?i),? (?:and then|then|and(?= (?:go|open|turn|enable|disable|select|choose|enter|tap|type|fill|scroll|search|find|show|switch|click|set|press|view)\b)) """
            )
        private val prefix =
            Regex(
                """(?i)^(?:navigate to|take me to|go to|show me|bring up|switch to|look for|select|choose|tap on|click on|tap|press|click|open|find|check|view) (?:the )?"""
            )
        private val input =
            Regex(
                """(?i)^(?:type|enter|put|write) (.{1,220}?)(?: (?:in|into) (?:the )?(.{1,55}?)(?: field| box)?)?$"""
            )
        private val field =
            Regex("""(?i)^fill (?:in )?(?:the )?(.{1,55}?)(?: field| box)? with (.{1,220})$""")
        private val restricted =
            Regex(
                """(?i)\b(?:passcode|pin|otp|security code|credit card|bank|password|biometric|2fa|verification code|payment|permission|authenticator|purchase|subscribe|log in)\b"""
            )

        fun blocked(s: String) = Commands.sensitive(s) || restricted.containsMatchIn(s)

        fun parse(text: String): Goal? {
            if (text.length !in 3..520) return null
            val match =
                launch.matchEntire(text) ?: inside.matchEntire(text) ?: use.matchEntire(text)
            if (match == null && !here.matches(text)) return null
            val app = match?.groupValues?.get(1)?.trim()
            if (app != null && (app.length !in 1..48 || app.contains(" then ", true))) return null
            val raw = match?.groupValues?.get(2) ?: text
            if (
                blocked(raw) ||
                    raw.startsWith("read ", true) ||
                    raw.startsWith("guide ", true) ||
                    raw.startsWith("highlight ", true)
            )
                return null
            val pieces = raw.split(join)
            if (pieces.size > 8) return null
            val steps = mutableListOf<Step>()
            for (part in pieces) {
                val s = part.trim()
                val a = input.matchEntire(s)?.groupValues
                val b = field.matchEntire(s)?.groupValues
                val toggle = switch.matchEntire(s)?.groupValues
                val state = toggle?.let {
                    when {
                        s.startsWith("enable ", true) -> true
                        s.startsWith("disable ", true) -> false
                        it[1].isNotBlank() && it[3].isNotBlank() -> return null
                        it[1].isNotBlank() || it[3].isNotBlank() ->
                            (it[1] + it[3]).equals("on", true)
                        else -> null
                    }
                }
                val ordering = ordered.matchEntire(s)?.groupValues
                val create = creation.matchEntire(s)?.groupValues
                steps +=
                    when {
                        toggle != null && state != null -> Seek(toggle[2], state)
                        ordering != null -> {
                            steps += Seek(ordering[1])
                            Seek(ordering[2])
                        }
                        create != null -> {
                            steps += Seek("New " + create[1])
                            Fill(null, create[2])
                        }
                        a != null -> Fill(a[2].ifBlank { null }, a[1])
                        b != null -> Fill(b[1], b[2])
                        s.equals("scroll up", true) || s.equals("scroll down", true) ->
                            Scroll(s.endsWith("down", true))
                        s.startsWith("search ", true) ->
                            Search(s.replaceFirst(Regex("(?i)^search (?:for )?"), ""))
                        else ->
                            Seek(
                                s.replaceFirst(prefix, "").takeIf { it.length in 1..110 }
                                    ?: return null
                            )
                    }
            }
            if (steps.size > 8) return null
            return Goal(app?.takeUnless { it.equals("this app", true) }, steps)
        }

        private val filler =
            Regex("""\b(the|my|a|an|to|of|tab|section|page|button|screen|your|please|for)\b""")

        private val punctuation = Regex("""[^\p{L}\p{N}]+""")
        private val whitespace = Regex("""\s+""")

        fun key(text: String) =
            Commands.clean(text)
                .replace(punctuation, " ")
                .replace(filler, " ")
                .trim()
                .replace(whitespace, " ")

        fun match(label: String, choices: List<String>): String? {
            val wanted = key(label)
            if (wanted.isBlank()) return null
            return choices.singleOrNull { key(it) == wanted }
        }

        // A unique partial match is only a proposed intermediate step, never proof of completion.
        fun related(label: String, choices: List<String>): String? {
            val words = key(label).split(" ").filter { it.length > 2 }.toSet()
            val ranked = choices.map { choice ->
                val terms = key(choice).split(" ").toSet()
                choice to terms.intersect(words).size
            }
            val best = ranked.maxOfOrNull { it.second } ?: return null
            return ranked.singleOrNull { it.second == best && best > 0 }?.first
        }

        fun fieldIndex(page: Page, label: String?) = page.unique { c ->
            c.editable &&
                !c.composer &&
                !c.search &&
                c.value.isBlank() &&
                !blocked(c.id.replace('_', ' ') + " " + c.hint + " " + c.name) &&
                (label == null ||
                    key(label).isNotEmpty() &&
                        listOf(c.hint, c.name, c.id).any { key(it) == key(label) })
        }
    }
}

/**
 * Choices for the local model. It can point at an existing action, never supply text or
 * coordinates.
 */
sealed interface Proposal {
    val description: String

    data class Open(val name: String) : Proposal {
        override val description = "tap $name"
    }

    data class Write(val index: Int, val label: String, val value: String) : Proposal {
        override val description = "enter “$value” into $label"
    }

    data object More : Proposal {
        override val description = "scroll down"
    }

    data object Stop : Proposal {
        override val description = "stop here and let the user check the result"
    }

    companion object {
        private val literal =
            Regex(
                """(?i)(?:["“]([^"”]{1,80})["”]|\b(?:called|titled|named|for|about|to|with|as|by|is|of|from|using|containing) ([^,;]{1,80})$)"""
            )

        fun options(
            page: Page,
            target: String,
            labels: List<String>,
            scroll: Boolean,
            canStop: Boolean,
        ): List<Proposal> {
            val actions = mutableListOf<Proposal>()
            if (canStop) actions += Stop
            labels.forEach { label ->
                if (page.controls.none { it.name == label && it.checked != null })
                    actions += Open(label)
            }
            if (scroll) actions += More
            val values =
                literal
                    .findAll(target)
                    .map { it.groupValues[1].ifBlank { it.groupValues[2] }.trim() }
                    .filter {
                        it.isNotEmpty() &&
                            !Goal.blocked(it) &&
                            !Dictation.requiresReview(it, false, null)
                    }
                    .distinct()
                    .take(3)
                    .toList()
            if (values.isNotEmpty())
                for ((i, field) in page.controls.withIndex()) {
                    val label = field.hint.ifBlank { field.label }
                    if (
                        !field.editable ||
                            field.composer ||
                            field.value.isNotEmpty() ||
                            label.length !in 2..44 ||
                            Goal.blocked(label + " " + field.id.replace('_', ' ')) ||
                            Dictation.requiresReview(label, false, null)
                    )
                        continue
                    if (
                        page.controls.count {
                            it.editable && it.hint.ifBlank { it.label }.equals(label, true)
                        } != 1
                    )
                        continue
                    for (value in values) actions += Write(i, label, value)
                }
            return actions.take(42)
        }

        fun parse(reply: String, choices: List<Proposal>) = Destination.suggestion(reply, choices)
    }
}
