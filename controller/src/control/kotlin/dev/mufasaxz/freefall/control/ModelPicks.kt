package dev.mufasaxz.freefall.control

/**
 * Which model does what when a connection offers several. The chosen model handles tasks, photos and
 * problems. A light one picks the next button, several times sooner, and the chosen one takes over
 * when that goes wrong.
 */
internal object ModelPicks {
    /** For tasks, best first. */
    val OPENAI = listOf("gpt-6.1-terra", "gpt-6-luna", "gpt-5.4-mini", "gpt-5.4-nano", "gpt-4.1-mini", "gpt-4o-mini")
    private val LIGHT = listOf("gpt-6-luna", "gpt-5.4-mini")
    private val CLAUDE = listOf("claude-haiku-5-5", "claude-haiku-5", "claude-haiku")
    private val ACCOUNT = listOf("gpt-6.1-terra", "gpt-6.2-sol", "gpt-6-luna")

    /** The quick model of this provider, or null when the list has none. Gemini has its own order. */
    fun light(provider: ModelProvider, offered: Collection<String>): String? = when (provider) {
        ModelProvider.OPENAI, ModelProvider.CHATGPT -> LIGHT.firstOrNull { it in offered }
        ModelProvider.ANTHROPIC -> CLAUDE.firstNotNullOfOrNull { name -> offered.firstOrNull { it.startsWith(name) } }
        else -> null
    }

    /** Puts the models that suit phone tasks at the top of a ChatGPT plan's list. */
    fun sorted(models: List<ListedModel>): List<ListedModel> =
        models.sortedBy { model -> ACCOUNT.indexOf(model.id).let { if (it < 0) ACCOUNT.size else it } }
}
