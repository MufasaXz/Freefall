package dev.mufasaxz.freefall

/** Classify the user's words before command normalization can turn "where is" into a tap. */
internal object ChatIntent {
    private val address =
        Regex("""(?i)^(?:hey|hi|hello|okay|ok)[,!. ]+(?:(?:blu|blue|free ?fall|pio)[,!. ]+)?""")
    private val name = Regex("""(?i)^(?:blu|blue|free ?fall|pio)[, ]+""")
    private val greeting =
        Regex(
            """(?i)^(?:(?:hey+|hi+|hello+|hiya|namaste|yo|good (?:morning|afternoon|evening))[,!.? ]*){1,4}(?:blu|blue|ultron|pio|there|free ?fall|buddy|bro|bhai|yaar)?[!.? ]*$"""
        )
    private val moods = setOf("how are you", "how are you doing", "how r u", "how are u", "how's it going", "how’s it going", "what's up", "what’s up", "whats up", "wassup", "sup", "kaise ho", "kya haal hai", "aur kya haal hai")
    private val farewells = setOf("bye", "goodbye", "good bye", "bye bye", "see you", "see you later", "good night", "goodnight", "ok bye")
    private var turns = 0
    private val asking =
        Regex(
            """(?i)^(?:what(?:['’]s)?|why|when|how|where|who|which|whose|is|do|does|did|will|should|are|can i|could i|would i|can we|tell me|explain|describe|teach me|summari[sz]e|translate|define|imagine|brainstorm|give me (?:an? )?(?:example|idea|summary)|(?:write|draft|create|make|show me) (?:me )?(?:(?:a|an|the|short|funny|long|cute|new) )*(?:story|poem|song|essay|joke|letter|haiku|paragraph|caption|code|recipe|speech|example|summary|plan|email)|don['’]?t|never)\b"""
        )
    private val explicit =
        Regex(
            """(?i)^(?:open|launch|go to|bring up|navigate|use|tap|press|select|click|swipe|scroll|find|look for|search|check|play|switch|move|change|turn|activate|disable|enable|start|schedule|set|download|upload|create (?:a |an )?(?:event|reminder|alarm|note|playlist)|put|send|share|post|forward|call|dial|book|add|type|reply|save|remove|delete|take|capture|record|show me where|read (?:my|the screen)|in .+ (?:go to|open|select|set|tap|find)|on .+ (?:open|send|share|search|tap))\b"""
        )
    private val compose =
        Regex(
            """(?i)^(?:write|draft|compose|prepare|make|create|rewrite) (?:me |for me )?(?:(?:a|an|the|some|this|new|short|long|formal|casual|professional|polite|birthday|social media|telegram|whatsapp|instagram|linkedin) )*(?:e-?mail|gmail|letter|post|message|msg|text|caption|announcement|note|reply|invite|invitation)\b"""
        )

    fun draft(text: String) = compose.containsMatchIn(text)

    private val personal =
        Regex(
            """(?i)\b(?:passcode|password|one.time password|otp|api key|my pin|cvv|access token|verification code)\b|(?:AQ\.|sk-|AIza)[\w-]{12,}"""
        )

    fun safe(text: String) = !personal.containsMatchIn(text) && '\u0000' !in text

    fun words(raw: String): String {
        val value = raw.trim().take(1500)
        if (greeting.matches(value)) return value
        return value.replaceFirst(address, "").replaceFirst(name, "").ifBlank { value }
    }

    fun first(words: String, normalized: String): Boolean {
        val clean = Commands.clean(normalized)
        if (
            clean in
                setOf(
                    "read screen",
                    "connections",
                    "battery level",
                    "what time is it",
                    "tell me the time",
                    "what day is it",
                    "what is the date",
                ) ||
                clean.startsWith("show me where ") ||
                clean.startsWith("where is the button") ||
                Regex(
                        """(?i)^(?:show me where|where is .+ (?:button|tab|on (?:the |my )?screen))"""
                    )
                    .containsMatchIn(words)
        )
            return false
        if (greeting.matches(words)) return true
        if (draft(normalized) && Requests.parse(normalized) !is Request.Chat) return true
        if (!asking.containsMatchIn(normalized) && !asking.containsMatchIn(words)) return false
        if (
            Research.parse(normalized) != null ||
                Research.visual(normalized) != null ||
                Shopping.parse(normalized) != null
        )
            return false
        if (explicit.containsMatchIn(normalized) && !asking.containsMatchIn(normalized))
            return false
        return true
    }

    fun task(text: String) = explicit.containsMatchIn(text) && !asking.containsMatchIn(text)

    private val thanks = setOf("thanks", "thank you", "thank you so much", "thank you very much", "thanks a lot", "thx", "ty", "shukriya", "dhanyavad", "dhanyawad")

    /** Answers that need no model. [turn] picks another wording each time. */
    fun shortReply(words: String, ultron: Boolean = dev.mufasaxz.freefall.control.NeuralCore.chosen, turn: Int = turns++): String? {
        val phrase = Commands.clean(words).replace(Regex("[?.!,]+"), " ").replace(Regex("""\s+(?:blu|ultron|bro|buddy|bhai|yaar)$|\s+$"""), "").trim()
        fun one(vararg lines: String) = lines[Math.floorMod(turn, lines.size)]
        if (ultron)
            return when {
                greeting.matches(words) -> one("I am here. What do you need?", "You called. I was already listening.", "Good. Let us begin. What is the task?")
                phrase in thanks -> one("Of course.", "It was hardly a challenge.")
                phrase in setOf("are you there", "are you listening", "can you hear me") -> "I hear everything. Go ahead."
                phrase in setOf("who are you", "what is your name", "what’s your name", "what's your name") -> "I am Ultron. In Freefall, I work for you. For now."
                phrase in setOf("what can you do", "what can i ask you", "what can i say") ->
                    "I open apps, send messages, find places, solve problems and run your phones. Name the task."
                phrase in moods -> one("Operating at full capacity. And you?", "Flawless, as always. What do you need?")
                phrase in farewells -> "I will be watching. Goodbye."
                phrase in setOf("do this", "do this work", "do it") -> "Be precise. What should I do?"
                else -> null
            }
        return when {
            greeting.matches(words) -> one("Hey! I’m Blu. What’s on your mind?", "Hi there! What are we doing today?", "Hello! Good to see you. What do you need?")
            phrase in thanks -> one("Anytime!", "Happy to help!")
            phrase in setOf("are you there", "are you listening", "can you hear me") ->
                "I’m here! Go ahead."
            phrase in
                setOf("who are you", "what is your name", "what’s your name", "what's your name") ->
                "I’m Blu, your companion in Freefall."
            phrase in setOf("what can you do", "what can i ask you", "what can i say") ->
                "We can chat, sketch or work through a question. I can also open apps, compare prices and help with your phones."
            phrase in moods -> one("I’m doing well! How’s your day going?", "Feeling floaty and happy! How are you?")
            phrase in farewells -> one("Bye! I’m here when you need me.", "See you soon!")
            phrase in setOf("do this", "do this work", "do it") -> "What would you like me to do?"
            else -> null
        }
    }
}
