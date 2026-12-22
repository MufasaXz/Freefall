package dev.mufasaxz.freefall

/** Keep drawing prompts separate from app names, dictation and accessibility targets. */
internal data class DrawingRequest(
    val idea: String,
    val overlay: Boolean,
    val writing: Boolean = false,
    val destination: String? = null,
) {
    companion object {
        private const val SURFACE =
            """(?:on|over|across) (?:(?:the|my|this|your|our) )?(?:(?:mobile|phone|home|current) )?(?:screen|display)|(?:on|over) (?:the |my )?(?:homescreen|launcher|current app|this app|any app)"""
        private const val SCREEN = "(?:$SURFACE)"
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

        private val colorSuffix =
            Regex(
                """(?i) (without colou?rs?|in black and white|in monochrome|in ink only|in colou?r|with colou?rs?)$"""
            )

        fun plainInk(raw: String): Boolean? =
            colorSuffix.find(raw.trim().trimEnd('.', '!', '?'))?.let {
                val ending = it.value.trim().lowercase()
                !ending.startsWith("with ") && !ending.startsWith("in colo")
            }

        private val cat =
            Regex(
                """(?i)^(?:(?:sleeping|sleepy|napping|curled up|cute|tiny|little) )*(?:kitten|kitty|cat)(?: (?:with|and) (?:a )?(?:pink |red |little )?heart)?$"""
            )

        fun detailed(idea: String): Boolean =
            idea.trim().split(Regex("""\s+""")).size >= 6 ||
                Regex(
                        """(?i)\b(?:detailed|complex|photorealistic|realistic|cinematic|portrait|panorama|intricate|texture|3d|watercolou?r|oil painting|anime|landscape|illustration|architecture|scenery|wallpaper|hyperrealistic)\b"""
                    )
                    .containsMatchIn(idea)

        fun kitten(idea: String) = cat.matches(idea) && idea != "cat"

        fun parse(raw: String, installedApp: ((String) -> Boolean)? = null): DrawingRequest? {
            var value = raw.trim().trimEnd('.', '?', '!', ',').replace(polite, "")
            if (value.isEmpty() || value.length > 180 || negation.containsMatchIn(value))
                return null
            val home =
                Regex(
                    """(?i)\b(?:on|over|across) (?:(?:my|the|this|our|your) )?(?:home ?screen|launcher)\b"""
                )
            var destination = if (home.containsMatchIn(value)) "home" else null
            var onScreen = prefix.containsMatchIn(value)
            if (onScreen) value = value.replaceFirst(prefix, "")
            val write = value.startsWith("write ", true)
            if (!write) value = value.replace(colorSuffix, "")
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
            if (!onScreen && !write) {
                val target =
                    Regex(
                            """(?i)^(.*?) (?:on|over|in) (?:the )?([\p{L}\p{N} ._-]{2,40}?)(?: app)?$"""
                        )
                        .matchEntire(value)
                if (
                    target != null &&
                        (installedApp == null ||
                            value.endsWith(" app", true) ||
                            installedApp(target.groupValues[2])) &&
                        !Regex("""(?i)\b(?:then|send|delete|and|tap)\b""")
                            .containsMatchIn(target.groupValues[2])
                ) {
                    destination = target.groupValues[2]
                    value = target.groupValues[1]
                    onScreen = true
                }
            }
            if (write)
                return if (onScreen && value.isNotBlank())
                    DrawingRequest(value.take(55), true, true, destination)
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
            return DrawingRequest(
                if (onScreen && idea.isEmpty()) "blu" else idea,
                onScreen,
                destination = destination,
            )
        }
    }
}
