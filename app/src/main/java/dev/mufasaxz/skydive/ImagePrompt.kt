package dev.mufasaxz.skydive

/** Only explicit image creation starts the studio without an attachment. */
internal object ImagePrompt {
    enum class Action {
        CREATE,
        SKETCH,
        LESSON,
        ASK,
        CIRCLE,
        COMPARE,
        SHARE,
        IGNORE,
    }

    private val generation =
        Regex(
            """(?i)^(?:(?:can|could|would) you |please |blu,? )*(?:generate|create|make|design|render)(?: me| for me)? (?:an? |some )?(?:[\p{L}-]+ ){0,3}(?:image|picture|photo|illustration|poster|wallpaper|portrait|logo|artwork|avatar|icon|photograph|painting)\b"""
        )
    private val edit =
        Regex(
            """(?i)^(?:(?:can|could|would) you |please )*(?:edit|change|replace|retouch|transform|enhance|turn|convert|redesign|draw|remove|erase|crop|recolor|colour|color|make|add|fix|blur|upscale|animate|apply|reimagine|put|give (?:it|this))\b"""
        )
    private val shopping =
        Regex(
            """(?i)\b(?:prices?|pricing|cheapest|cheaper|how much|where (?:can i |to )?buy|similar (?:ones?|items?|products?)|compare (?:this|these|it)|(?:find|shop for|search for|look for|show me) (?:a |an |the )?(?:this|these|similar|same|matching|cheapest)|kitne ka|daam|sasta)\b"""
        )
    private val circle =
        Regex("""(?i)^(?:circle (?:to |and )?search|visual search|circle (?:this|the))\b""")
    private val unrelated =
        Regex(
            """(?i)^(?:don't|don’t|never|do not|open|launch|call|search my|read my|set (?:an? )?alarm|tap|click|press|scroll|send|share|transfer|message|pay|delete|cancel|stop|close|clear|go back|lock|pause|help)\b"""
        )

    fun create(text: String) = generation.containsMatchIn(text)

    fun attached(text: String): Action =
        when {
            text.isBlank() -> Action.IGNORE
            Commands.fileRequest(text)?.app?.let(Apps::messenger) != null -> Action.SHARE
            unrelated.containsMatchIn(text) -> Action.IGNORE
            circle.containsMatchIn(text) -> Action.CIRCLE
            Study.requested(text, photo = true) -> Action.LESSON
            Study.sketch(text) -> Action.SKETCH
            create(text) || edit.containsMatchIn(text) -> Action.CREATE
            shopping.containsMatchIn(text) ||
                Research.visual(text) != null ||
                text.startsWith("find ", true) ||
                text.startsWith("search for ", true) -> Action.COMPARE
            else -> Action.ASK
        }

    fun item(text: String): String {
        val visual = Shopping.parse(text)?.takeIf { it.visual } ?: Research.visual(text)
        if (visual != null) return visual.query
        val noun =
            text
                .replaceFirst(
                    Regex(
                        """(?i)^(?:can you |please )?(?:show me |find |look for |search for |compare (?:the )?prices? (?:of|for) |(?:what is the )?price of )?(?:(?:a|an|the|same|this|these|similar|matching|another) )*"""
                    ),
                    "",
                )
                .split(
                    Regex(
                        """(?i)(?:,| (?:and |in this |on |from |like |across |prices?|for less))"""
                    ),
                    limit = 2,
                )
                .first()
                .trim()
        return noun
            .take(72)
            .takeUnless {
                it.length < 2 ||
                    it.lowercase() in
                        setOf(
                            "compare",
                            "product",
                            "one",
                            "item",
                            "products",
                            "picture",
                            "image",
                            "photo",
                            "it",
                            "this",
                            "this one",
                        ) ||
                    shopping.containsMatchIn(it)
            }
            .orEmpty()
    }
}
