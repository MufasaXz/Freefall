package dev.mufasaxz.freefall

import android.net.Uri
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

/**
 * The freely licensed picture at the top of a Wikipedia article, for a drawing no model finished.
 * Only the subject leaves the phone. Needs no key.
 */
internal object WebPicture {
    class Found(val title: String, val url: String)

    private val small = Regex("""(?i)^(?:(?:a|an|the|some|my|very|detailed|beautiful|nice|cute|big|realistic|colou?rful|picture|drawing|sketch|painting|of) )+""")
    private val scene = Regex("""(?i) (?:on|in|at|with|under|near|by|over|beside|behind|during|and|from|wearing|holding|sitting|standing|made) .*""")
    private val signs = Regex("""(?i)logo|\bmap\b|_map|flag|coat_of_arms|seal_of|diagram|icon|\.svg""")

    /** The whole subject first, then its main words: “red sports car”, “sports car”, “car”. */
    fun titles(idea: String): List<String> {
        val words = idea.trim().trimEnd('.', '!', '?').replaceFirst(small, "")
        val main = words.replaceFirst(scene, "").split(' ').filter { it.isNotBlank() }
        return (listOf(words) + main.indices.map { main.drop(it).joinToString(" ") })
            .map { it.trim() }
            .filter { it.length in 2..80 && it.none { c -> c in "|#<>[]{}" } }
            .distinct()
            .take(5)
    }

    fun choose(json: String, titles: List<String>): Found? {
        val query = JSONObject(json).optJSONObject("query") ?: return null
        val moved = mutableMapOf<String, String>()
        for (kind in listOf("normalized", "redirects")) {
            val rows = query.optJSONArray(kind) ?: continue
            for (i in 0 until rows.length()) rows.getJSONObject(i).let { moved[it.getString("from")] = it.getString("to") }
        }
        val pages = query.optJSONArray("pages") ?: return null
        val found =
            (0 until pages.length()).map(pages::getJSONObject).mapNotNull { page ->
                val url = page.optJSONObject("thumbnail")?.optString("source").orEmpty()
                if (signs.containsMatchIn(page.optString("pageimage")) || !trusted(url)) null
                else page.getString("title") to url
            }.toMap()
        for (title in titles) {
            var name = title
            repeat(3) { name = moved[name] ?: name }
            found[name]?.let { return Found(name, it) }
        }
        return null
    }

    private fun trusted(url: String) =
        Uri.parse(url).let { it.scheme == "https" && it.host.orEmpty().endsWith(".wikimedia.org") }

    private fun read(url: String, limit: Int): ByteArray? {
        val connection = URL(url).openConnection() as HttpsURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 4000
            connection.readTimeout = 8000
            connection.setRequestProperty("User-Agent", "Freefall/1.0 (https://github.com/MufasaXz)")
            if (connection.responseCode != 200) null
            else connection.inputStream.use { it.readNBytesUpTo(limit) }
        } finally {
            connection.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16384)
        while (true) {
            val n = read(chunk)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > limit) return null
            out.write(chunk, 0, n)
        }
    }

    suspend fun sketch(idea: String): Pair<Found, SketchLayers>? {
        val titles = titles(idea)
        if (titles.isEmpty() || !ChatIntent.safe(idea)) return null
        val query = titles.joinToString("|") { URLEncoder.encode(it, "UTF-8") }
        val page =
            read(
                "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&redirects=1&prop=pageimages&piprop=thumbnail%7Cname&pithumbsize=960&pilicense=free&titles=$query",
                256 * 1024,
            ) ?: return null
        val found = choose(page.decodeToString(), titles) ?: return null
        val bitmap = ImageStudio.preview(read(found.url, 6 * 1024 * 1024) ?: return null).preview
        return try {
            found to PhotoSketch.create(bitmap, original = true, fullScene = true)
        } finally {
            bitmap.recycle()
        }
    }
}
