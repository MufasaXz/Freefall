package dev.mufasaxz.freefall

/** Explicit voice steps only. Screen content is a lookup table, never a source of new steps. */
data class Workflow(val app: String?, val actions: List<Step>) {
    sealed interface Step

    data class Tap(val label: String) : Step

    data class Scroll(val down: Boolean) : Step

    data class Search(val query: String) : Step

    data class Type(val value: String) : Step

    data class Point(val label: String) : Step

    companion object {
        private val boundary =
            Regex(
                """(?i),? (?:and then|then|and) (?=(?:tap|select|choose|press|click|scroll|search|type|enter|highlight|show me|open|delete|send|share|pay|buy|install|allow|confirm|remove|transfer|post)\b)"""
            )

        fun parse(raw: String): Workflow? {
            if (raw.length > 600) return null
            val parts = raw.trim().split(boundary)
            if (parts.size !in 2..9) return null
            val app = parts.first().takeIf { it.startsWith("open ", true) }?.drop(5)?.trim()
            if (app != null && app.length !in 1..60) return null
            val steps = parts.drop(if (app == null) 0 else 1)
            if (steps.size > 8) return null
            val actions =
                steps.mapIndexed { index, word ->
                    val s =
                        Commands.request(
                            word.replaceFirst(Regex("(?i)^(?:select|choose) "), "tap ")
                        )
                    val command = Commands.clean(s)
                    val arg = s.substringAfter(' ', "").trim()
                    if (arg.isEmpty() || arg.length > 220) return null
                    when {
                        command == "scroll down" || command == "scroll up" ->
                            Scroll(command.endsWith("down"))
                        command.startsWith("tap ") || command.startsWith("open ") -> {
                            val digit =
                                if (
                                    app != null &&
                                        Apps.key(app) in setOf("calculator", "googlecalculator") &&
                                        command.startsWith("tap ")
                                )
                                    listOf(
                                            "zero",
                                            "one",
                                            "two",
                                            "three",
                                            "four",
                                            "five",
                                            "six",
                                            "seven",
                                            "eight",
                                            "nine",
                                        )
                                        .indexOf(Commands.clean(arg))
                                else -1
                            Tap(if (digit >= 0) digit.toString() else arg)
                        }
                        command.startsWith("search ") ->
                            Search(arg.replaceFirst(Regex("(?i)^for "), ""))
                        (command.startsWith("type ") || command.startsWith("enter ")) &&
                            index == steps.lastIndex -> Type(arg)
                        (command.startsWith("guide ") || command.startsWith("highlight ")) &&
                            index == steps.lastIndex -> Point(arg)
                        else -> return null
                    }
                }
            return Workflow(app, actions)
        }
    }
}

/** Carry the recipient through capture, preview and the verified app picker. */
data class Capture(
    val via: String? = null,
    val hint: String? = null,
    val returnToPeer: Boolean = false,
    val selfie: Boolean = false,
    val zoom: Int = 1,
    val openAfter: Boolean = false,
    val viewZoom: Int = 1,
    val previewOnly: Boolean = false,
) {
    companion object {
        private const val join = "(?:and then|and|then)"
        private val start =
            Regex(
                """(?i)^(?:open (?:the )?camera,? (?:$join )?)?(?:take|click|capture|snap) (?:a |the )?(?:picture|photo|pic|image)(?: (?:in|with) (?:the )?camera)?(?:,? $join (.+))?$"""
            )

        fun parse(raw: String): Capture? {
            if (raw.length > 740) return null
            val input = raw.trim().trimEnd('.', '!', '?')
            if (
                Regex("""(?i)^(?:open |launch )?(?:the )?(?:(front|back|rear) )?camera(?: app)?$""")
                    .matches(input)
            )
                return Capture(selfie = input.contains("front", true), previewOnly = true)
            val zoomFirst =
                Regex(
                        """(?i)^(?:open (?:the )?camera(?: app)?,? (?:$join )?)?(${PhotoCommand.ZOOM}),? $join ((?:take|click|capture|snap) .+)$"""
                    )
                    .matchEntire(input)
            if (zoomFirst != null) {
                val cameraZoom = PhotoCommand.zoom(zoomFirst.groupValues[1]) ?: return null
                return parse(zoomFirst.groupValues[3])
                    ?.takeIf { it.zoom == 1 }
                    ?.copy(zoom = cameraZoom)
            }
            val preview =
                Regex("""(?i)^open (?:the )?camera(?: app)?,? (?:$join )?(${PhotoCommand.ZOOM})$""")
                    .matchEntire(input)
            if (preview != null)
                return Capture(
                    zoom = PhotoCommand.zoom(preview.groupValues[1]) ?: return null,
                    previewOnly = true,
                )
            val after =
                Regex(
                        """(?i)^(.+?),? $join ((?:open|show|view) (?:me )?(?:it|(?:the |this |my |that )?(?:picture|photo|image|pic)))(?:,? $join (${PhotoCommand.ZOOM}))?$"""
                    )
                    .matchEntire(input)
            if (after != null) {
                val base = parse(after.groupValues[1]) ?: return null
                if (base.via != null || base.returnToPeer || base.previewOnly || base.openAfter)
                    return null
                return base.copy(
                    openAfter = true,
                    viewZoom = PhotoCommand.zoom(after.groupValues[3]) ?: 1,
                )
            }
            val atZoom =
                Regex(
                        """(?i)^(.+ (?:photo|pic|picture|image|selfie)) (?:at|with) (${PhotoCommand.FACTOR})(?: zoom)?$"""
                    )
                    .matchEntire(input)
            if (atZoom != null)
                return parse(atZoom.groupValues[1])
                    ?.takeIf { it.zoom == 1 }
                    ?.copy(
                        zoom = PhotoCommand.zoom("zoom to " + atZoom.groupValues[2]) ?: return null
                    )
            val lens =
                Regex(
                        """(?i)^(.*?(?:click|take|capture|snap) (?:a |the |one )?(?:photo|pic|picture|image)) (?:from|using|with|on) (?:the )?(back|rear|front) camera(.*)$"""
                    )
                    .matchEntire(raw.trim())
            if (lens != null) {
                val base = parse(lens.groupValues[1] + lens.groupValues[3]) ?: return null
                return base.copy(selfie = lens.groupValues[2].equals("front", true))
            }
            val clean =
                raw.trim()
                    .replace(Regex("""(?i)(?: please| now)?[.!?]*$"""), "")
                    .replaceFirst(
                        Regex(
                            """(?i)^(open (?:the )?camera(?: app)?,? (?:$join )?click) on (?=(?:a |the )?(?:pic|picture|photo)\b)"""
                        ),
                        "$1 ",
                    )
                    .replaceFirst(Regex("""(?i)^open (?:the )?camera app\b"""), "open camera")
                    .replaceFirst(
                        Regex(
                            """(?i)\b(click|take|capture|snap) (?:one|my) (pic|picture|photo)\b"""
                        ),
                        "$1 a $2",
                    )
                    .replaceFirst(
                        Regex("""(?i)\b(click|take|capture|snap) (?:a )?photograph\b"""),
                        "take a photo",
                    )
                    .replaceFirst(
                        Regex("""(?i)\b(click|take|capture|snap) (?:a )?snapshot\b"""),
                        "take a photo",
                    )
            val front =
                Regex(
                        """(?i)(?:open (?:the )?camera,? (?:$join )?)?(?:take|click|capture|snap) (?:a |the |one |my )?selfie(,? $join (?:share|send) .+)?"""
                    )
                    .matchEntire(clean)
            if (front != null) {
                val tail = front.groupValues[1]
                if (tail.isEmpty()) return Capture(selfie = true)
                return parse("take a photo$tail")?.copy(selfie = true)
            }
            val parts = start.matchEntire(clean) ?: return null
            val rest = parts.groupValues[1]
            if (rest.isBlank()) return Capture()
            val normalized =
                rest
                    .replaceFirst(
                        Regex(
                            """(?i)^send (?:from|via|using) (telegram|tg|whats ?app) (?:this |that |the )?(?:picture|photo|pic) to """
                        ),
                        "send it via $1 to ",
                    )
                    .replaceFirst(
                        Regex("""(?i)^send me (?:the |that )?(?:photo|pic|picture) """),
                        "send it to me ",
                    )
            val share =
                Regex(
                        """(?i)^(?:share|send) (?:it|(?:the |that |this )?(?:picture|photo|pic|image|file))(?: (.+))?$"""
                    )
                    .matchEntire(normalized)
                    ?.groupValues
                    ?.get(1) ?: return null
            if (
                Commands.clean(share) in
                    setOf("back", "back to me", "to me", "to this phone", "back to this phone")
            )
                return Capture(returnToPeer = true)
            val appFirst =
                Regex("""(?i)(?:using|via|with|through|from|on|by) (.{1,45}?)(?: to (.{1,60}))?""")
                    .matchEntire(share)
            val appLast =
                Regex("""(?i)to (.{1,60}?) (?:using|via|through|on|with) (.{1,45})""")
                    .matchEntire(share)
            val (via, hint) =
                when {
                    appFirst != null -> appFirst.groupValues[1] to appFirst.groupValues[2]
                    appLast != null -> appLast.groupValues[2] to appLast.groupValues[1]
                    Commands.clean(share) in setOf("to my telegram", "to my tg") ->
                        "Telegram" to "my Telegram"
                    else -> return null
                }
            if (Apps.key(via) == "quickshare") return null
            return Capture(via, hint.ifBlank { null })
        }
    }
}

/** Model output can only suggest a displayed control index for a user-reviewed navigation. */
data class Destination(val app: String, val goal: String) {
    companion object {
        fun parse(text: String): Destination? {
            val prefix =
                Regex(
                        """(?i)^open (.{1,48}?) (?:and then|and|then) (?:navigate to|go to|take me to|show me|look for|find|bring up|open) (?:the )?(.{1,110})$"""
                    )
                    .matchEntire(text)
            val suffix =
                Regex(
                        """(?i)^(?:navigate to|show me|find|open|take me to) (?:the )?(.{1,110}?) (?:inside|in) (.{1,48})$"""
                    )
                    .matchEntire(text)
            val target =
                when {
                    prefix != null -> Destination(prefix.groupValues[1], prefix.groupValues[2])
                    suffix != null -> Destination(suffix.groupValues[2], suffix.groupValues[1])
                    else -> return null
                }
            if (Commands.sensitive(target.goal) || target.goal.contains(" then ", true)) return null
            return target
        }

        fun options(controls: List<Control>): List<String> {
            val available =
                controls.filter {
                    it.clickable &&
                        !it.editable &&
                        it.name.length in 2..54 &&
                        !Goal.blocked(it.name) &&
                        !Goal.blocked(it.id.replace('_', ' ')) &&
                        it.name != "[scroll down]" &&
                        !it.name.contains(
                            Regex(
                                """\b(pin|otp|security|passcode|checkout|card|grant|account access|turn off|turn on)\b"""
                            )
                        )
                }
            return available.groupBy { it.name }.filterValues { it.size == 1 }.keys.take(35)
        }

        fun exact(goal: String, choices: List<String>): String? {
            val words =
                Commands.clean(goal)
                    .removeSuffix(" page")
                    .removeSuffix(" tab")
                    .removeSuffix(" section")
            return choices.singleOrNull { it == words }
        }

        fun <T> suggestion(output: String, choices: List<T>): T? {
            val number = output.trim().toIntOrNull() ?: return null
            return if (number in 1..choices.size) choices[number - 1] else null
        }
    }
}
