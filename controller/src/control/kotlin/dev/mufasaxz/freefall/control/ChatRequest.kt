package dev.mufasaxz.freefall.control

/** Home chat has no screen, destination or tool dispatcher, including for advanced providers. */
class ChatRequest {
    private val session = ModelSession.current
    // A router can be first while Gemini waits behind it. Chat stays with the first one.
    private val cloud =
        when (session?.config?.provider) {
            ModelProvider.GEMINI,
            ModelProvider.OPENAI -> if (CloudVoice.connected) CloudVoice() else null
            else -> null
        }
    @Volatile private var running: PlannerClient? = null
    @Volatile private var cancelled = false

    fun stillConnected(): Boolean =
        !cancelled &&
            session != null &&
            ModelSession.current === session.following()

    val switched
        get() = session != null && session.following() !== session

    fun cancel() {
        cancelled = true
        cloud?.cancel()
        running?.cancel()
    }

    fun reply(question: String, prompt: String, newPrompt: String): String {
        check(stillConnected())
        cloud?.let {
            try {
                return it.chatReply(prompt, newPrompt, brief(question))
            } catch (failure: CloudVoice.Failure) {
                // The next provider may be one that only answers through the planner.
                if (!failure.movable || !switched || !stillConnected()) throw failure
            }
        }
        val active = checkNotNull(session).following()
        val text = question.trim()
        if (!standaloneMessage(text) || active.config.isRealtime)
            throw CloudVoice.Failure("Try a shorter question or choose a text model.")
        // The quick model of the same connection is right for a short remark.
        val client = if (brief(question)) active.stepRequest() else active.newRequest()
        running = client
        try {
            check(stillConnected())
            val result =
                client.next(AgentTurn(text, null, emptyList(), emptyList(), standalone = true))
            check(stillConnected())
            return answer(result)
                ?: throw CloudVoice.Failure(
                    if (result.error == PlannerError.LIMIT)
                        "This model reached its limit. Check AI & models."
                    else "I couldn’t get a text reply. Try rephrasing the question."
                )
        } finally {
            running = null
        }
    }

    companion object {
        private val thoughtful =
            Regex("""(?i)\b(?:solve|prove|derive|derivation|explain|essay|code|program|script|equation|integra\w+|differentiat\w+|calculate|step by step|in detail|compare|analy[sz]e|summari[sz]e|write (?:a|an|me))\b""")

        /** Small talk and quick questions go to a quick model. Work that needs thought goes to the chosen one. */
        internal fun brief(question: String) = question.length <= 120 && !thoughtful.containsMatchIn(question)

        internal fun answer(result: PlannerResult): String? {
            if (result.error != null || result.steps.isNotEmpty()) return null
            val reply = result.action as? AgentAction.Answer ?: return null
            return reply.text.takeIf { isValidAnswer(reply, null) }
        }
    }
}
