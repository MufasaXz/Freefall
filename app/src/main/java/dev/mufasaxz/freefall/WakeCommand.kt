package dev.mufasaxz.freefall

/** Sample offsets are relative to the current 16 kHz utterance, never the full mic stream. */
data class SpokenWord(val word: String, val start: Int, val end: Int, val confidence: Double)

/** Only a final local match can delimit a post-wake recording. */
internal sealed interface WakeCommand {
    data object Greeting : WakeCommand

    data class Speech(val start: Int, val end: Int) : WakeCommand

    companion object {
        // A pause after "Hey Blu" permits one request. Ambient conversation during the
        // longer local follow-up window must not become a series of cloud recordings.
        const val NEXT_COMMAND_MS = 12000L
        private val requestStart =
            Regex(
                """^(?:(?:please|kindly|can you|could you|would you|will you|zara|jara) )*(?:on (?:my |the )?(?:other phone|connected phone|second phone|main phone|phone (?:2|3|two|three))|(?:dusre|doosre) phone (?:pe|par)|record|shoot|install|download|browse|transfer|continue|repeat|do the same|hang up|close|restore|select|forward|cts|open|launch|go|show|set|alarm|book|locate|create|add|make|give|bring|look|take|click|capture|zoom|draw|write|sketch|paint|generate|design|edit|search|find|compare|check|tell|ask|read|type|send|reply|message|share|play|start|turn|switch|call|ring|place|cut|end the call|decline|reject|mute|unmute|unhold|hold|put|resume|lower|raise|reduce|dim|brighten|speaker|louder|quieter|brightness|volume|video call|voice call|end call|hang up|solve|work out|follow|dial|tap|press|scroll|remind|explain|translate|summarize|describe|what|why|which|how|where|when|who|is there|i want|i need|wake me|circle|connect|disconnect|pair|join|copy|paste|navigate|change|increase|decrease|move|select|choose|calculate|plan|help|google|telegram|tg|ig|insta|instagram|signal|messenger|facebook|discord|slack|whats ?app|camera|gallery|youtube|spotify|gmail|chrome|mere|mujhe|screen pe|screen par)\b"""
            )

        private val cues = listOf("hey blue", "hey free fall")

        /** What the general decoder writes for the name: “i blew”, “hebrew”, “hey do”, “halo blue”. */
        private val alike =
            Regex("""^(?:hey|hay|he|hi|high|i|a|they|halo|hello|hebrew)(?: .*)?$|(?:^| )(?:blue|blew|blu|boo|bloom|brew|below|free|fall|full)$""")

        /** The sample where the name ends, or 0. [timing] comes from the decoder that only knows the name. */
        fun named(keyword: String, timing: List<SpokenWord>): Int {
            val cue = cues.firstOrNull { keyword == it || keyword.startsWith("$it ") } ?: return 0
            val said = timing.take(cue.count { it == ' ' } + 1)
            if (said.joinToString(" ") { it.word } != cue || said.any { it.confidence < .6 }) return 0
            // A drawn out “blue” is written twice.
            val last = timing.drop(said.size).takeWhile { it.word == "blue" }.lastOrNull() ?: said.last()
            return last.end.coerceAtLeast(0)
        }

        /** The wake decoder is sure of the name, and the general one wrote something like it there. */
        private fun called(frame: Transcript, name: String, size: Int): WakeCommand? {
            val key = Commands.clean(frame.keyword)
            val own = if (key.startsWith(cues[0])) Commands.acceptsBlu(name) else Commands.isDefaultWake(name)
            if (!own || frame.named !in 1 until size) return null
            val (before, after) = frame.timing.partition { (it.start + it.end) / 2 < frame.named }
            if (before.size !in 1..3 || !alike.containsMatchIn(before.joinToString(" ") { it.word })) return null
            if (after.isEmpty()) return Greeting
            return if (size - frame.named >= 4800) Speech(frame.named, size) else null
        }

        /**
         * With [local] the recording never leaves the phone, so any words after the name may be a request. The
         * wake model only writes English, so its words for a Hindi request mean nothing and aren’t looked at.
         */
        fun parse(frame: Transcript, name: String, size: Int, nextCommand: Boolean, local: Boolean = false): WakeCommand? {
            if (frame.partial || size !in 1..256000 || frame.timing.isEmpty()) return null
            if (local) called(frame, name, size)?.let { return it }
            val words = Commands.clean(frame.words)
            val key = Commands.clean(frame.keyword)
            if (words.isEmpty() || frame.timing.joinToString(" ") { it.word } != words) return null
            var previous = 0
            for (entry in frame.timing) {
                if (entry.start < previous || entry.end <= entry.start || entry.end > size)
                    return null
                previous = entry.end
            }
            fun begins(s: String, prefix: String) = s == prefix || s.startsWith("$prefix ")
            val custom = "hey " + Commands.clean(name)
            val prefix =
                when {
                    Commands.acceptsBlu(name) &&
                        begins(words, "hey blue") &&
                        begins(key, "hey blue") -> 2
                    Commands.isDefaultWake(name) &&
                        begins(words, "hey free fall") &&
                        begins(key, "hey free fall") -> 3
                    !Commands.acceptsBlu(name) && name.isNotBlank() && begins(words, custom) ->
                        custom.split(" ").size
                    nextCommand &&
                        !words.startsWith("hey ") &&
                        !Commands.verifyWake(words, name, key) -> 0
                    else -> return null
                }
            // A custom name has no independent keyword decoder. Require a strong local match.
            val minimum = if (Commands.acceptsBlu(name)) 0.55 else 0.90
            if (frame.timing.take(prefix).any { it.confidence !in minimum..1.0 }) return null
            if (prefix == frame.timing.size) return Greeting
            val command = frame.timing.drop(prefix).joinToString(" ") { it.word }
            if (command in Commands.stop || !local && !requestStart.containsMatchIn(command)) return null
            // A recognisable action and a verified wake can still contain a locally
            // unknown contact or product. Never upload a guessed wake or bare unknown.
            if (
                !local &&
                    "[unk]" in command &&
                    (prefix == 0 ||
                        !Regex(
                                """^(?:open|find|search|play|send|call|video call|share|message|draw|compare|show|type|look for) """
                            )
                            .containsMatchIn(command))
            )
                return null
            val wakeEnd = frame.timing.getOrNull(prefix - 1)?.end ?: 0
            // Unknown words can be missing from the timing, so the phone’s own recognizer gets all of it.
            if (local) return if (size - wakeEnd >= 4800) Speech(wakeEnd, size) else null
            val start = maxOf(wakeEnd, frame.timing[prefix].start - 800)
            val end = minOf(size, frame.timing.last().end + 1600)
            return if (end - start >= 4800) Speech(start, end) else null
        }
    }
}
