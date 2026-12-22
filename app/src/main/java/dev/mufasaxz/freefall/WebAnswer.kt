package dev.mufasaxz.freefall

import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

/** Only for explicit "ask online" requests. Results are spoken, never routed as commands. */
object WebAnswer {
    fun topic(question: String): String =
        question
            .trim()
            .take(280)
            .replace(
                Regex(
                    """(?i)^(?:(?:who|what|where) (?:is|was|are|were) |tell me about |explain )(?:a |an |the )?"""
                ),
                "",
            )
            .trimEnd('?')

    fun fetch(question: String): String? {
        val query = URLEncoder.encode(topic(question), "UTF-8")
        val url =
            URL(
                "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrsearch=$query&gsrlimit=1&prop=extracts&exintro=1&explaintext=1&exchars=600"
            )
        val connection = url.openConnection() as HttpsURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 3500
            connection.readTimeout = 4500
            connection.setRequestProperty(
                "User-Agent",
                "Freefall/1.0 (https://github.com/MufasaXz)",
            )
            if (connection.responseCode != 200) return null
            val json = connection.inputStream.bufferedReader().use { it.readText() }
            val page =
                JSONObject(json).optJSONObject("query")?.optJSONArray("pages")?.optJSONObject(0)
                    ?: return null
            val intro = page.optString("extract").substringBefore("\n").take(520)
            if (intro.isBlank()) return null
            val short = intro.split(Regex("""(?<=\.)\s+""")).take(2).joinToString(" ")
            "According to Wikipedia, $short"
        } finally {
            connection.disconnect()
        }
    }
}
