package dev.mufasaxz.freefall.control

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/** Checks a key for AgentRouter or NVIDIA and picks a chat model from its catalogue. */
class AgentRouterSetup(private val nvidia: Boolean = false) {
    @Volatile private var client: PlannerClient? = null
    @Volatile private var cancelled = false
    @Volatile private var verified: PlannerConfig? = null
    private var strong: String? = null

    fun cancel() {
        cancelled = true
        client?.cancel()
        verified = null
    }

    fun verify(token: String) {
        if (nvidia) return verifyNvidia(token)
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
                "Check your AgentRouter key." else "No free chat model was listed for this key. Check your router’s model list.")
        check(!cancelled)
        strong = artist(catalogue.models.map { it.id }).takeIf { it != name }
        verified = PlannerConfig(provider.url, name, token, provider = provider)
    }

    /** NVIDIA lists its models without a key, so the key is checked with a one-word request. */
    private fun verifyNvidia(token: String) {
        val provider = ModelProvider.NVIDIA
        val config = PlannerConfig(provider.url, "", token, provider = provider)
        require(token.startsWith("nvapi-") && token.length in 16..512 && config.modelsEndpoint != null)
        val request = PlannerClient(config)
        client = request
        check(!cancelled)
        val names = request.listModels().models.map { it.id }
        for (name in quick(names).take(3)) {
            check(!cancelled)
            when (probe(token, name)) {
                in 200..299, 429 -> {
                    check(!cancelled)
                    strong = capable(names).firstOrNull { it != name }
                    verified = PlannerConfig(provider.url, name, token, noThinking = true, provider = provider)
                    return
                }
                401, 403 -> throw CloudVoice.Failure("Check your NVIDIA key.")
            }
        }
        throw CloudVoice.Failure("NVIDIA didn’t answer with a chat model. Try again in a minute.")
    }

    private fun probe(token: String, model: String): Int {
        val body = org.json.JSONObject().put("model", model).put("max_tokens", 1)
            .put("messages", org.json.JSONArray().put(org.json.JSONObject().put("role", "user").put("content", "Hi")))
        val request = okhttp3.Request.Builder().url("${ModelProvider.NVIDIA.url}/chat/completions")
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        val http = okhttp3.OkHttpClient.Builder().callTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(false).build()
        return try {
            http.newCall(request).execute().use { it.code }
        } catch (_: java.io.IOException) {
            0
        }
    }

    fun connect() {
        val config = checkNotNull(verified)
        check(!cancelled && config.isValid)
        ModelSession.connect(ModelSession(config, null).apply {
            homeRequests = true
            artModel = strong
        })
        verified = null
    }

    internal companion object {
        private val chatless = Regex("(?i)embed|clip|guard|safety|detector|translate|gliner|starcoder|calibration|deci(?:der|sion)|reward|cosmos|video|audio|speech|ocr")

        private fun List<String>.ordered(vararg hints: String): List<String> {
            val chat = filter { it.validModelId() && !chatless.containsMatchIn(it) }
            return hints.flatMap { hint -> chat.filter { it.contains(hint, ignoreCase = true) }.sortedDescending() }.distinct()
        }

        /** Light models first, because each screen step waits for one reply. */
        fun quick(names: List<String>) = names.ordered("lightning", "flash", "qwen", "nano", "gemma", "llama", "nemotron")

        fun capable(names: List<String>) = names.ordered("kimi", "nemotron-3-ultra", "super", "deepseek", "glm", "qwen")

        fun select(names: List<String>): String? {
            val chat = names.filter {
                it.validModelId() && !Regex("(?i)audio|image|embed|tts|whisper|realtime|moderation|transcrib|video|vision-only").containsMatchIn(it)
            }
            for (hint in listOf("deepseek-v4.1-flash","deepseek-flash-4.1","deepseek-v4-flash","deepseek-flash","flash-lite", "flash", "mini", "haiku", "gpt-", "sonnet", "deepseek-chat", "qwen", "glm", "claude", "gemini")) {
                chat.lastOrNull { it.contains(hint, ignoreCase = true) }?.let { return it }
            }
            return chat.firstOrNull()
        }

        /** The most capable listed model. A drawing needs one more than it needs the quickest. */
        fun artist(names: List<String>): String? {
            val able = names.filter {
                it.validModelId() && !Regex("(?i)audio|image|embed|tts|whisper|realtime|moderation|transcrib|video|vision-only|flash|mini|nano|lite|haiku|air|\\b[1-9][0-9]?b\\b").containsMatchIn(it)
            }
            for (hint in listOf("sonnet", "opus", "gpt-6", "gpt-5", "gemini", "glm", "deepseek", "kimi", "qwen", "claude")) {
                able.lastOrNull { it.contains(hint, ignoreCase = true) }?.let { return it }
            }
            return null
        }

        // Never guess price from a model family. Reject conflicting fee metadata.
        fun freeModels(bytes: ByteArray): List<String> {
            val models = checkedObject(bytes.decodeToString(throwOnInvalidSequence = true)).getJSONArray("data")
            require(models.length() <= 4096)
            val allowed = linkedSetOf<String>()
            val denied = mutableSetOf<String>()
            for (i in 0 until models.length()) {
                val item = models.optJSONObject(i) ?: continue
                val id = item.opt("id") as? String ?: continue
                if (!id.validModelId()) continue
                val pricing = item.optJSONObject("pricing")
                val explicit = item.opt("is_free") ?: item.opt("free")
                val marked = explicit == true || id.endsWith(":free",true)
                val noFees = pricing?.let { p ->
                    p.keys().asSequence().all { k ->
                        p.opt(k)?.toString()?.toBigDecimalOrNull()?.signum() == 0
                    }
                } != false
                val priced = pricing?.has("prompt") == true && pricing.has("completion")
                if (noFees && (priced || marked) && explicit != false && (!item.has("pricing") || pricing != null))
                    allowed.add(id)
                else denied.add(id)
            }
            return (allowed - denied).filterNot {
                Regex("(?i)audio|image|embed|tts|whisper|realtime|moderation|transcrib|video|vision-only").containsMatchIn(it)
            }.sortedByDescending { it.contains("deepseek",true) && it.contains("flash",true) }
        }
    }
}

internal val ModelProvider.router: Boolean
    get() = this == ModelProvider.AGENTROUTER
