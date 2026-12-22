package dev.freedive

/** Uses the compatible model catalogue with a dedicated AgentRouter key only. */
class AgentRouterSetup {
    @Volatile private var client: PlannerClient? = null
    @Volatile private var cancelled = false
    @Volatile private var verified: PlannerConfig? = null

    fun cancel() {
        cancelled = true
        client?.cancel()
        verified = null
    }

    fun verify(token: String) {
        val provider = ModelProvider.AGENTROUTER
        val config = PlannerConfig(provider.url, "", token, provider = provider)
        require(token.startsWith("sk-") && token.length in 16..512 &&
            !token.startsWith("sk-proj-") && !token.startsWith("sk-ant-") &&
            !token.startsWith("sk-or-") && config.modelsEndpoint != null)
        val request = PlannerClient(config)
        client = request
        check(!cancelled)
        val catalogue = request.listModels()
        val name = select(catalogue.models.map { it.id })
            ?: throw CloudVoice.Failure(if (catalogue.error == PlannerError.KEY)
                "Check your AgentRouter key." else "Couldn’t find an available chat model. Check access and try again.")
        check(!cancelled)
        verified = PlannerConfig(provider.url, name, token, provider = provider)
    }

    fun connect() {
        val config = checkNotNull(verified)
        check(!cancelled && config.isValid)
        ModelSession.current = ModelSession(config, null).apply { homeRequests = true }
        verified = null
    }

    internal companion object {
        fun select(names: List<String>): String? {
            val chat = names.filter {
                it.validModelId() && !Regex("(?i)audio|image|embed|tts|whisper|realtime|moderation|transcrib|video|vision-only").containsMatchIn(it)
            }
            for (hint in listOf("flash-lite", "flash", "mini", "haiku", "gpt-", "sonnet", "deepseek-chat", "qwen", "glm", "claude", "gemini")) {
                chat.lastOrNull { it.contains(hint, ignoreCase = true) }?.let { return it }
            }
            return null
        }
    }
}
