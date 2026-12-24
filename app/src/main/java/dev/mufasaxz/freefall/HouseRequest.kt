package dev.mufasaxz.freefall

/** Things about Blu itself that used to need a trip to Settings. */
internal enum class HouseRequest {
    TOUR,
    DEVICES,
    TEST;

    companion object {
        private val tour =
            Regex(
                """(?:please )?(?:(?:take|start|show|play|replay|open|watch|repeat|give)(?: me)? )?(?:the |a |your |blu.?s )?(?:app |freefall |blu )?(?:tour|guide)(?: again)?|(?:show me |teach me )?how (?:do i|to) use (?:you|this app|freefall|blu)"""
            )
        private val devices =
            Regex(
                """(?:open |show )(?:me )?(?:my |the )?(?:phone tools|local devices|connected (?:phones|devices)|paired (?:phones|devices))|(?:which|what) (?:phones|devices) are connected"""
            )
        private val test =
            Regex("""(?:test|check|try)(?: out)? (?:your |the |blu.?s )?(?:voice|spoken replies|speech)""")
        private val voice =
            Regex(
                """(?:please )?(?:use|switch to|change to|speak in|talk in|(?:change|switch|set) (?:your |the |blu.?s )?voice to) (?:a |the |your )?(.{3,24}?)(?: voice)?"""
            )

        fun parse(s: String): HouseRequest? {
            val text = s.trimEnd('.', '!', '?')
            return when {
                // “Guide” alone, and “guide mode”, already mean something else.
                text != "guide" && tour.matches(text) -> TOUR
                devices.matches(text) -> DEVICES
                test.matches(text) -> TEST
                else -> null
            }
        }

        private val language =
            Regex(
                """(?:please )?(?:speak|talk|reply|answer|switch|change)(?: (?:to me|with me|the language|language|your language))?(?: in| to)? (hindi|english)(?: please| language)?|(hindi|english) (?:me|mein|main) (?:baat karo|bolo|jawab do|bol|baat kar)"""
            )

        /** True for Hindi, false for English, null for anything else. */
        fun hindi(s: String): Boolean? =
            language.matchEntire(s.trimEnd('.', '!', '?'))?.let { m ->
                m.groupValues.drop(1).any { it == "hindi" }
            }

        fun voice(s: String): String? {
            val text = s.trimEnd('.', '!', '?')
            if ("voice" !in text) return null
            return when (voice.matchEntire(text)?.groupValues?.get(1)) {
                "cute", "girl", "cute girl", "female", "cute female", "sweet" -> "cute"
                "boy", "cheerful", "cheerful boy", "male", "cute boy", "cute male" -> "boy"
                "butler", "british", "deep", "formal" -> "butler"
                else -> null
            }
        }
    }
}
