package dev.mufasaxz.freefall

/** One sentence can keep several phones busy, each with its own job or all with the same one. */
internal data class PhoneJob(val command: String, val phones: List<String>, val here: Boolean) {
    companion object {
        private const val NUMBERED =
            """phone (?:two|2|three|3)|main (?:phone|device)|(?:other|second) (?:phone|device|mobile)"""
        private const val GROUP =
            """(?:all|both)(?: of)?(?: (?:my|the|our))?(?: (?:two|three|2|3))?(?: (?:other|linked|connected))? (?:phones|devices|mobiles|androids|screens)|every (?:phone|device|screen)"""
        private const val HERE = """this (?:phone|device|mobile)"""
        private const val JOIN = """(?:,? and (?:then )?|,? while |,? meanwhile,? |,? then |, )"""
        private val group = Regex("(?i)$GROUP")
        private val here = Regex("(?i)$HERE|here")
        private val message =
            Regex(
                """(?i)\b(?:type|reply|text|say|saying|says|message|msg|mail|email|letter|note|caption|comment|send|share|dm|tell)\b"""
            )
        private val pointing = Regex("""(?i)\b(?:it|that|them|those)\b""")
        private val sentence = Regex("""(?i)(?:\b(?:am|is|are|was|were|be|me|you|him|her|us)|['’](?:m|s|re))$""")
        private val writing = Regex("""(?i)^write (.+)$""")
        private val verb = Regex("""(?i)^(open|launch|play|draw|sketch|write|search(?: for)?) """)

        fun parse(
            raw: String,
            connected: Collection<String>,
            aliases: Map<String, String> = emptyMap(),
        ): List<PhoneJob>? {
            val text = raw.trim().trimEnd('.', '!', '?')
            if (connected.isEmpty() || text.length > 500) return null
            val names = (connected + aliases.keys).sortedByDescending { it.length }
                .joinToString("|") { Regex.escape(it) }
            val one = "(?:(?:my |the )?(?:$names|$NUMBERED|$GROUP|$HERE)|here)(?:['’]s)?(?: screen| display)?"
            val places = "$one(?:(?:, | and |, and )(?:on )?$one)*"
            val after = Regex("(?i)(.+?) (?:(?:on|over|across) (?=(?!here)))?($places)(?=$JOIN|$)")
            val before = Regex("(?i)on ($places),? (.+?)(?=$JOIN(?:on )(?:$one)\\b|$)")
            val leading = Regex("(?i)^on (?:$one)").containsMatchIn(text)

            val found = mutableListOf<Pair<String, String>>()
            var at = 0
            val pattern = if (leading) before else after
            while (at < text.length) {
                val match = pattern.matchAt(text, at) ?: return null
                val body = if (leading) match.groupValues[2] else match.groupValues[1]
                found += body.trim() to if (leading) match.groupValues[1] else match.groupValues[2]
                at = match.range.last + 1
                if (at < text.length) at = Regex("(?i)$JOIN").matchAt(text, at)?.range?.last?.plus(1) ?: return null
            }

            var last = ""
            val jobs = found.map { (body, spoken) ->
                // “a cat on Phone 2 and a whale on Phone 3” says the verb once.
                val own = verb.find(body)?.value
                val command = if (own == null && last.isNotEmpty() && !PhoneTask.allowed(body)) last + body else body
                last = verb.find(command)?.value.orEmpty()
                if (message.containsMatchIn(command) || pointing.containsMatchIn(command)) return null
                val words = writing.matchEntire(command)?.groupValues?.get(1)
                if (words != null && sentence.containsMatchIn(words)) return null
                val request = if (words != null) "write $words on the screen" else Commands.request(command)
                val phones = linkedSetOf<String>()
                var local = false
                for (place in Regex("(?i)$one").findAll(spoken)) {
                    val name = place.value.replace(Regex("""(?i)^(?:my|the) |(?:['’]s)?(?: screen| display)?$"""), "")
                    // “All my screens” ends in a word that is also a suffix, so look at the whole place.
                    val many = group.find(place.value)?.value
                    when {
                        many != null -> {
                            phones += connected
                            val both = many.startsWith("both", true)
                            if (!many.contains("other", true) && (!both || connected.size == 1)) local = true
                        }
                        here.matches(name) -> local = true
                        else -> phones += PhoneTask.peerName(name, connected, aliases) ?: return null
                    }
                }
                PhoneJob(request, phones.toList(), local)
            }
            // A single phone's ordinary request keeps its usual path.
            val single = jobs.singleOrNull()
            if (single != null && !single.command.startsWith("write ") &&
                single.phones.size + (if (single.here) 1 else 0) < 2) return null
            if (jobs.none { it.phones.isNotEmpty() }) return null
            // A phone does one thing at a time.
            val busy = jobs.flatMap { it.phones + if (it.here) listOf("") else emptyList() }
            if (busy.size != busy.distinct().size) return null
            return jobs.takeIf { list -> list.all { PhoneTask.allowed(it.command) } }
        }
    }
}
