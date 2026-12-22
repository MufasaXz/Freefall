package dev.freedive

import java.net.URI
import org.json.*

/** Only provider URL annotations may supply links. Model-generated links are never executed. */
data class WebFindings(val lines: List<Line>, val suggestions: List<String>) {
    data class Source(val url: String, val host: String)

    data class Line(
        val text: String,
        val sources: List<Source>,
        // Gemini marks the claim itself. OpenAI marks a trailing link on the same line.
        val claims: Map<Source, List<String>>? = null,
    )

    companion object {
        fun source(url: String): Source? {
            if (url.length !in 10..4096 || '\\' in url) return null
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
            if (
                uri.scheme != "https" ||
                    uri.rawUserInfo != null ||
                    uri.port !in setOf(-1, 443) ||
                    !host.matches(Regex("""[a-z0-9.-]+\.[a-z]{2,24}""")) ||
                    host.endsWith(".local")
            )
                return null
            return Source(url, host)
        }

        internal fun parse(raw: JSONObject, service: CloudVoice.Provider): WebFindings {
            val google = service == CloudVoice.Provider.GEMINI
            val blocks = raw.optJSONArray(if (google) "steps" else "output") ?: JSONArray()
            val lines = mutableListOf<Line>()
            val suggestions = mutableListOf<String>()
            for (i in 0 until minOf(blocks.length(), 64)) {
                val block = blocks.optJSONObject(i) ?: continue
                if (google && block.optString("type") == "google_search_result") {
                    val list = block.optJSONArray("result") ?: continue
                    for (k in 0 until list.length()) {
                        val html = list.optJSONObject(k)?.optString("search_suggestions").orEmpty()
                        if (html.length in 1..100000) suggestions.add(html)
                    }
                }
                if (block.optString("type") != if (google) "model_output" else "message") continue
                val content = block.optJSONArray("content") ?: continue
                for (k in 0 until content.length()) {
                    val part = content.optJSONObject(k) ?: continue
                    if (part.optString("type") != if (google) "text" else "output_text") continue
                    val text = part.optString("text")
                    if (text.length !in 1..12000) continue
                    val annotations = part.optJSONArray("annotations") ?: continue
                    val cited = mutableMapOf<Int, MutableMap<Source, MutableList<String>>>()
                    for (n in 0 until minOf(annotations.length(), 80)) {
                        val item = annotations.optJSONObject(n) ?: continue
                        if (item.optString("type") != "url_citation") continue
                        val start = item.optInt("start_index", -1)
                        val end = item.optInt("end_index", -1)
                        if (start !in text.indices || end !in (start + 1)..text.length) continue
                        val link = source(item.optString("url")) ?: continue
                        // Google annotates the claim. Responses often annotates a trailing
                        // citation.
                        val claim = text.substring(start, end)
                        if (claim.isBlank() || '\n' in claim.trim() || '\r' in claim.trim())
                            continue
                        val first = start + claim.indexOfFirst { !it.isWhitespace() }
                        val row = text.take(first).lines().lastIndex
                        cited
                            .getOrPut(row) { linkedMapOf() }
                            .getOrPut(link) { mutableListOf() }
                            .add(claim.trim())
                    }
                    for ((row, words) in text.lines().withIndex()) {
                        val claims = cited[row] ?: continue
                        val links = claims.keys.take(6)
                        val clean =
                            words
                                .replace(Regex("""\[[^]\n]*]\(https?://[^)\n]+\)"""), "")
                                .replace(Regex("""https?://\S+"""), "")
                                .replace("**", "")
                                .replace("()", "")
                                .trim(' ', '-', '*', '•', '#')
                        if (clean.length in 3..600)
                            lines.add(Line(clean, links, if (google) claims else null))
                    }
                }
            }
            return WebFindings(lines.distinct().take(14), suggestions.distinct().take(3))
        }
    }
}
