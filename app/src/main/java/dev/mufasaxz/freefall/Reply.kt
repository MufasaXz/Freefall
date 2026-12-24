package dev.mufasaxz.freefall

/** What a person says back when Blu asks for a missing name. */
internal object Reply {
    private val lead =
        Regex(
            """(?i)^(?:(?:no|nope|sorry|oh|um+|uh+|actually|i said|i meant?|it(?:'|’)?s|it is|its|try|use|the name is|name is|called|it(?:'|’)?s called|named|click(?: on)?|tap(?: on)?|press|search(?: for)?|look for|select|choose)[, ]+)+"""
        )
    private val tail = Regex("""(?i)[, ]+(?:please|instead|hai|wala|wali)$""")
    private val command =
        Regex(
            """(?i)^(?:hey |ok(?:ay)? )?(?:open|play|pause|call|send|message|text|set|turn|take|increase|decrease|raise|lower|mute|draw|solve|find|share|show|go|scroll|close|start|read|copy|type|write|what|who|why|how|when|where|remind|navigate|compare|follow) .+"""
        )
    private val retry =
        setOf("again", "try again", "retry", "look again", "check again", "same", "the same", "yes", "phir se")
    private val skip = setOf("skip", "skip it", "skip this", "skip that", "leave it", "next", "chhodo")

    enum class Kind {
        NAME,
        RETRY,
        SKIP,
        /** A new request, or “stop”. It replaces the waiting one. */
        OTHER,
    }

    fun read(raw: String): Pair<Kind, String> {
        val text = raw.trim().trimEnd('.', '!', '?', ',')
        val said = Commands.clean(text)
        val name = text.replaceFirst(lead, "").replace(tail, "").trim().trim('"', '“', '”')
        return when {
            said.isEmpty() || said in Commands.stop || said in setOf("cancel", "no", "never mind", "nevermind") ->
                Kind.OTHER to text
            said in retry -> Kind.RETRY to ""
            said in skip -> Kind.SKIP to ""
            // “Click on Open settings” is still an answer. A bare “open Maps” is a new request.
            name == text && command.matches(text) || ClickTask.parse(text)?.let { it.steps.size > 1 } == true ->
                Kind.OTHER to text
            name.length in 1..80 -> Kind.NAME to name
            else -> Kind.OTHER to text
        }
    }

    /** Puts the corrected name into the request. Null when it isn’t clear which words to change. */
    fun amend(request: String, missing: String, name: String): String? {
        if (missing.isBlank()) return null
        val spot = Regex("""(?i)(?<![\p{L}\p{N}])${Regex.escape(missing.trim())}(?![\p{L}\p{N}])""")
        val hits = spot.findAll(request).toList()
        return hits.singleOrNull()?.let { request.replaceRange(it.range, name) }
    }
}
