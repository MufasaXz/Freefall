package dev.mufasaxz.freefall

/** Decides how long a pause must last before a request that already makes sense is carried out. */
internal object QuickEnd {
    // These words promise more to come.
    private val open =
        Regex(
            """(?i)(?:^|\s)(?:and|then|or|to|on|in|into|at|of|for|from|with|by|the|a|an|my|this|that|his|her|their|named|called|saying|say|type|write|search|find|send|open|play|click|tap|press|follow|phone|please|pe|par|ko|ka|ki|aur|phir|minus|plus|times)$"""
        )
    private val dictated =
        Regex("""(?i)\b(?:say(?:ing)?|message|msg|text|type|write|reply|send|tell|ask|note|remind|bolo|likho|bhejo)\b""")
    private val whole =
        setOf("go home", "go back", "back", "home", "pause", "play", "resume", "stop", "next song",
            "previous song", "scroll down", "scroll up", "take a screenshot", "show numbers",
            "hide numbers", "recent apps", "clear")

    /** Milliseconds of quiet that are enough, or null to keep the normal wait. */
    fun wait(raw: String): Long? {
        val text = raw.trim().trimEnd('.', '!', '?', ',')
        val said = Commands.clean(text)
        if (said in whole) return SHORT
        val task = ClickTask.parse(text)
        val last = task?.steps?.last()
        if (last is ClickTask.Send || last is ClickTask.Submit) return SHORT
        if (last is ClickTask.Follow && last.name.isEmpty()) return SHORT
        // Never cut into a message or a sentence that is clearly unfinished.
        if (text.isEmpty() || open.containsMatchIn(text) || dictated.containsMatchIn(text)) return null
        val number = text.last().isDigit()
        return when {
            DeviceControls.parse(text) != null -> if (number) LONG else SHORT
            NumberCommand.parse(text) != null || task != null -> LONG
            said.matches(Regex("open \\S+(?: \\S+)?")) -> LONG
            else -> null
        }
    }

    const val SHORT = 420L
    const val LONG = 700L
}
