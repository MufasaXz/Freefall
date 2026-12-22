package dev.mufasaxz.skydive

/** Keep drawing prompts separate from app names, dictation and accessibility targets. */
internal data class DrawingRequest(
    val idea: String,
    val overlay: Boolean,
    val writing: Boolean = false,
) {
    companion object {
        private const val SCREEN =
            """(?:on|over|across) (?:(?:the|my|this|your|our) )?(?:(?:mobile|phone|home|current) )?(?:screen|display)"""
        private val prefix = Regex("(?i)^$SCREEN[, ]+")
        private val suffix = Regex("(?i) $SCREEN$")
        private val start =
            Regex(
                """(?i)^(?:draw|sketch|doodle|paint|make (?:me )?(?:a |an )?(?:sketch|drawing|picture|doodle) of)(?:\s+|$)"""
            )
        private val filler =
            Regex(
                """(?i)^(?:me |us |a |an |the |one |nice |little |cute |beautiful |simple |big |small |(?:picture|image|sketch|drawing|outline) of )+"""
            )
        private val polite = Regex("""(?i)(?: for me| please| with dots| using dots| in dots)+$""")
        private val negation =
            Regex("""(?i)\b(?:never|do not|don['’]?t|cancel|stop|instead of)\b""")

        fun parse(raw: String): DrawingRequest? {
            var value = raw.trim().trimEnd('.', '?', '!', ',').replace(polite, "")
            if (value.isEmpty() || value.length > 180 || negation.containsMatchIn(value))
                return null
            var onScreen = prefix.containsMatchIn(value)
            if (onScreen) value = value.replaceFirst(prefix, "")
            val write = value.startsWith("write ", true)
            val verb = start.find(value)
            if (verb == null && !write) return null
            value = value.drop(verb?.value?.length ?: 6).trim()
            if (value.matches(Regex("(?i)$SCREEN"))) {
                value = ""
                onScreen = true
            } else if (prefix.containsMatchIn(value) || suffix.containsMatchIn(value)) {
                value = value.replaceFirst(prefix, "").replace(suffix, "").trim()
                onScreen = true
            }
            if (write)
                return if (onScreen && value.isNotBlank())
                    DrawingRequest(value.take(55), true, true)
                else null
            value = Commands.clean(value.replace(polite, "").replaceFirst(filler, ""))
            if (shapeCommand(value) != null && !value.contains(" and ")) return null
            val idea =
                when (value) {
                    "something",
                    "anything",
                    "something cool",
                    "something nice",
                    "something beautiful",
                    "scenery" -> "landscape"
                    "yourself",
                    "your face",
                    "you" -> "blu"
                    "picture",
                    "drawing",
                    "sketch",
                    "doodle",
                    "shape" -> if (onScreen) "landscape" else ""
                    "canvas",
                    "blank canvas",
                    "blank" -> ""
                    else -> value
                }
            return DrawingRequest(if (onScreen && idea.isEmpty()) "blu" else idea, onScreen)
        }
    }
}
