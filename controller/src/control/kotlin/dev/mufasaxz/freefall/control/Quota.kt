package dev.mufasaxz.freefall.control

import okhttp3.Response
import org.json.JSONObject

/**
 * Decides when a request moves to another connected provider. An empty quota is told apart from a
 * short burst limit, because it rests for much longer. A refusal or an accepted answer never moves.
 */
internal object Quota {
    private val exhaustedCodes =
        setOf(
            "insufficient_quota",
            "quota_exhausted",
            "billing_hard_limit_reached",
            "subscription_sharing_usage_limit_exceeded",
            "insufficient_credits",
            "insufficient_balance",
        )

    fun exhausted(response: Response): Boolean {
        if (response.code != 402 && response.code != 429) return false
        val error =
            runCatching {
                    val bytes = response.peekBody(16385).bytes()
                    if (bytes.size !in 1..16384) return false
                    JSONObject(bytes.decodeToString()).optJSONObject("error")
                }
                .getOrNull() ?: return false
        return exhausted(response.code, error)
    }

    internal fun exhausted(status: Int, error: JSONObject): Boolean {
        if (status !in setOf(402, 429)) return false
        if (error.optString("code") in exhaustedCodes || error.optString("type") in exhaustedCodes)
            return true
        val reason = error.optJSONObject("metadata")?.optString("reason")
        if (reason in setOf("in_flight_budget_exhausted", "weight_exceeds_budget")) return false
        val message = error.optString("message").lowercase()
        if (status == 402)
            return "insufficient credits" in message || "insufficient balance" in message
        if (error.optString("status") != "RESOURCE_EXHAUSTED") return false
        // Google's daily and per-minute limits share the same status. Prefer the violation ID.
        val details = error.optJSONArray("details")
        var burst = false
        for (i in 0 until (details?.length() ?: 0)) {
            val violations = details?.optJSONObject(i)?.optJSONArray("violations") ?: continue
            for (j in 0 until violations.length()) {
                val item = violations.optJSONObject(j) ?: continue
                val id = item.optString("quotaId").lowercase()
                if ("perday" in id || "permonth" in id || item.opt("quotaValue")?.toString() == "0")
                    return true
                if ("perminute" in id || "persecond" in id) burst = true
            }
        }
        if (burst || "per minute" in message || "per second" in message) return false
        return "daily quota" in message ||
            "per day" in message ||
            "monthly quota" in message ||
            "exceeded your current quota" in message &&
                ("limit: 0" in message || "retry" !in message)
    }

    /** How long a provider is left alone. Null means another provider would not help. */
    fun rest(error: PlannerError, empty: Boolean): Long? =
        when {
            empty -> 30 * 60_000L
            else ->
                when (error) {
                    PlannerError.LIMIT,
                    PlannerError.TEMPORARY,
                    PlannerError.TIMEOUT -> 60_000L
                    PlannerError.NETWORK -> 30_000L
                    PlannerError.HTTP -> 5 * 60_000L
                    PlannerError.KEY,
                    PlannerError.SIGN_IN,
                    PlannerError.RESTRICTED -> 10 * 60_000L
                    else -> null
                }
        }

    fun reason(error: PlannerError, empty: Boolean) =
        when {
            empty -> "quota is empty"
            else ->
                when (error) {
                    PlannerError.LIMIT -> "reached its limit"
                    PlannerError.TIMEOUT -> "took too long"
                    PlannerError.NETWORK -> "couldn’t be reached"
                    PlannerError.KEY,
                    PlannerError.SIGN_IN,
                    PlannerError.RESTRICTED -> "turned down the key"
                    else -> "isn’t working right now"
                }
        }

    /**
     * Rests a failed provider and moves to the next connected one: its own backup key first, then
     * the other providers. A backup key starts with request-only access.
     */
    fun promote(
        session: ModelSession,
        rest: Long = 30 * 60_000L,
        reason: String = "quota is empty",
        allowed: (ModelSession) -> Boolean = { true },
    ): ModelSession? =
        synchronized(ModelSession) {
            if (!ModelSession.held(session)) return null
            session.restUntil = android.os.SystemClock.elapsedRealtime() + rest
            if (ModelSession.current !== session) return null
            val spare = session.backup?.takeIf(allowed)
            val next = spare ?: ModelSession.standby.firstOrNull { !it.resting && allowed(it) }
            val old = session.label()
            if (next != null) {
                if (spare != null) {
                    session.backup = null
                    next.voiceConsent = next.voiceConsent && session.voiceConsent
                    next.listenConsent = next.listenConsent && session.listenConsent
                }
                ModelSession.switch(session, next)
            }
            if (next != null || reason == "quota is empty" && !session.quotaReported) {
                if (next == null) session.quotaReported = true
                val change =
                    when {
                        next == null -> "Connect another provider in Settings."
                        next.label() == old -> "I switched to your backup key."
                        else -> "I switched to ${next.label()}."
                    }
                CloudVoice.quotaNotice?.invoke("$old $reason. $change")
            }
            next
        }

    internal fun ModelSession.label() =
        when (config.provider) {
            ModelProvider.GEMINI -> "Gemini"
            ModelProvider.OPENAI -> "OpenAI"
            ModelProvider.NVIDIA -> "NVIDIA"
            ModelProvider.AGENTROUTER -> "AgentRouter"
            ModelProvider.ANTHROPIC -> "Anthropic"
            ModelProvider.DEEPSEEK -> "DeepSeek"
            ModelProvider.CHATGPT -> "ChatGPT"
            else -> "AI"
        }
}
