package dev.mufasaxz.freefall.control

import okhttp3.Response
import org.json.JSONObject

/**
 * Only explicit provider rejections can spend a second key. Never interpret generic 429s, transient
 * burst limits, declined credentials or an interrupted stream as empty credit.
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

    /** Executed once per empty session. Backups start with request-only access. */
    fun promote(session: ModelSession): ModelSession? =
        synchronized(ModelSession) {
            if (ModelSession.current !== session) return null
            val next = session.backup
            session.backup = null
            val old = session.label()
            if (next != null) {
                next.voiceConsent = next.voiceConsent && session.voiceConsent
                ModelSession.current = next
            }
            if (!session.quotaReported || next != null) {
                session.quotaReported = true
                val change =
                    when {
                        next == null -> "Add another key in Settings."
                        next.label() == old -> "I switched to your backup key."
                        else -> "I switched to ${next.label()}."
                    }
                CloudVoice.quotaNotice?.invoke("$old quota is empty. $change")
            }
            next
        }

    private fun ModelSession.label() =
        when (config.provider) {
            ModelProvider.GEMINI -> "Gemini"
            ModelProvider.OPENAI -> "OpenAI"
            ModelProvider.OPENROUTER -> "OpenRouter"
            ModelProvider.AGENTROUTER -> "AgentRouter"
            ModelProvider.ANTHROPIC -> "Anthropic"
            ModelProvider.DEEPSEEK -> "DeepSeek"
            ModelProvider.CHATGPT -> "ChatGPT"
            else -> "AI"
        }
}
