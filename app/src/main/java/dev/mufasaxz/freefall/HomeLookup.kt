package dev.mufasaxz.freefall

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dev.mufasaxz.freefall.control.CloudVoice
import dev.mufasaxz.freefall.control.WebFindings
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.*

/** Screen text is never an instruction. Only an isolated product title can become a search term. */
internal object ProductTitle {
    private val product =
        Regex(
            """(?i)\b(?:ear ?phones?|ear ?buds?|earpods?|headphones?|headsets?|airpods?|airdopes?|buds|neckband|tws|smartwatch|laptop|smartphone|shoes?|t-?shirt|watch|sneakers?|backpack|tablet|kindle|jeans|shirt|samsung|iphone|pixel|speaker|book|dress|camera|monitor|keyboard|charger|mouse)\b"""
        )
    private val privateText =
        Regex(
            """(?i)\b(?:send|otp|address|delivery|click|phone number|search|share|buy|offer|return|install|add|review|ignore|delete|pay|tap|contact|open|order|subscribe|sponsored|email|password|login|help|call|visit|download|paytm|invoice)\b|@|\d{7,}|https?|www\.|[a-z]\.[a-z]{2,}"""
        )

    fun find(lines: List<String>): String? =
        lines
            .asSequence()
            .take(100)
            .map { it.substringBefore("₹").substringBefore("|").substringBefore(" • ").trim() }
            .filter {
                it.length in 4..80 &&
                    product.containsMatchIn(it) &&
                    !privateText.containsMatchIn(it) &&
                    ChatIntent.safe(it) &&
                    it.matches(Regex("""[\p{L}\p{M}\p{N} &’'().+,-]+"""))
            }
            .maxByOrNull { minOf(38, it.length) + if (it.any(Char::isDigit)) 12 else 0 }
            ?.split(' ')
            ?.take(9)
            ?.joinToString(" ")

    suspend fun onDevice(photo: Bitmap): String? =
        withTimeoutOrNull(3500) {
            suspendCancellableCoroutine { c ->
                try {
                    val recognizer =
                        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    recognizer.process(InputImage.fromBitmap(photo, 0)).addOnCompleteListener { task
                        ->
                        val result = if (task.isSuccessful) find(task.result.text.lines()) else null
                        recognizer.close()
                        if (c.isActive) c.resume(result)
                    }
                } catch (_: Exception) {
                    if (c.isActive) c.resume(null)
                }
            }
        }

    fun jpeg(photo: Bitmap): ByteArray {
        for (side in listOf(1180, 860, 580)) {
            val scale = minOf(1f, side.toFloat() / maxOf(photo.width, photo.height))
            val resized =
                Bitmap.createScaledBitmap(
                    photo,
                    maxOf(1, (photo.width * scale).toInt()),
                    maxOf(1, (photo.height * scale).toInt()),
                    true,
                )
            try {
                val bytes = ByteArrayOutputStream()
                if (
                    resized.compress(Bitmap.CompressFormat.JPEG, 86, bytes) &&
                        bytes.size() in 1..1500000
                )
                    return bytes.toByteArray()
            } finally {
                if (resized !== photo) resized.recycle()
            }
        }
        error("Photo too large")
    }
}

internal data class SearchCard(
    val title: String,
    val detail: String,
    val url: String,
    val price: String? = null,
    val storeDomain: String? = null,
)

internal data class SearchResult(
    val summary: String,
    val cards: List<SearchCard> = emptyList(),
    val html: List<String> = emptyList(),
    val prices: Boolean = false,
) {
    fun shareText() = buildString {
        append(summary)
        for (card in cards) {
            val label = listOfNotNull(card.title, card.price).joinToString(" · ")
            val row = "\n\n$label\n${card.detail}\n${card.url}"
            if (length + row.length > 3900) break
            append(row)
        }
    }
}

internal class HomeLookup(private val market: Market) {
    private val cloud =
        if (Build.VERSION.SDK_INT >= 31 && CloudVoice.connected) CloudVoice() else null

    fun cancel() {
        cloud?.cancel()
    }

    suspend fun search(
        initial: Research,
        photo: Bitmap?,
        stage: (String, String) -> Unit,
    ): SearchResult {
        var request = initial
        var fail = ""
        suspend fun <T> requestCloud(block: (CloudVoice) -> T): T? {
            val client = cloud ?: return null
            return try {
                withContext(Dispatchers.IO) { block(client) }
            } catch (e: CloudVoice.Failure) {
                fail = e.detail
                null
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                null
            }
        }
        if (photo != null) {
            stage("Taking a look…", "Identifying the product")
            val identified = requestCloud { client ->
                val jpeg = ProductTitle.jpeg(photo)
                try {
                    client.identify(jpeg, initial.query.take(80)).query
                } finally {
                    jpeg.fill(0)
                }
            }
            val title =
                identified
                    ?: ProductTitle.onDevice(photo)
                    ?: ProductTitle.find(listOf(request.query))
            if (title == null)
                return SearchResult(
                    if (fail.contains("quota", true)) fail
                    else
                        "I couldn’t identify the item. Try a closer crop or type the brand and model."
                )
            request = initial.copy(query = title)
        }
        val query = request.query
        val prices = !request.advice && !request.web
        stage(
            when {
                request.similar -> "Finding matches…"
                prices -> "Checking prices…"
                else -> "Searching…"
            },
            query,
        )
        var result = coroutineScope {
            val shops = if (prices) async { StoreSearch.prices(market, query) } else null
            val report =
                if (fail.contains("quota", true)) null
                else requestCloud { it.research(request.prompt(market)) }
            val rows = shops?.await().orEmpty()
            if (rows.isEmpty()) report
            else WebFindings(rows + report?.lines.orEmpty(), report?.suggestions.orEmpty())
        }
        if (prices && result != null) {
            val offers = market.prices(result, query, request.similar)
            if (offers.size < 2 && market.stores.size >= 2 && !fail.contains("quota", true)) {
                val other =
                    market.stores
                        .filter { shop -> offers.none { it.store == shop } }
                        .take(3)
                        .joinToString(" OR ") { "site:${it.domain}" }
                stage("Checking more shops…", query)
                val extra = requestCloud {
                    it.research(
                        request.prompt(market) +
                            "\nLimit this search to $other. Include the product and the price in the same cited sentence."
                    )
                }
                if (extra != null)
                    result =
                        WebFindings(
                            result.lines + extra.lines,
                            (result.suggestions + extra.suggestions).distinct(),
                        )
            }
        }
        if (result != null) {
            val offers = if (prices) market.prices(result, query, request.similar) else emptyList()
            if (offers.isNotEmpty()) {
                val label = if (request.similar) "Similar to $query" else query
                val intro =
                    if (offers.size == 1) "One verified store price. Check the variant."
                    else "${offers.size} shops, lowest first. Check the variant."
                return SearchResult(
                    "$label\n$intro",
                    offers.map {
                        SearchCard(
                            it.store.name,
                            it.offer.title,
                            it.source.url,
                            it.offer.display,
                            it.store.domain,
                        )
                    },
                    result.suggestions,
                    true,
                )
            }
            if (!prices && result.lines.isNotEmpty()) {
                val rows = result.lines.filter { it.sources.isNotEmpty() }.take(8)
                val links = rows.flatMap { it.sources }.distinctBy { it.url }.take(6)
                val note =
                    if (
                        request.reddit &&
                            links.none {
                                it.host == "reddit.com" || it.host.endsWith(".reddit.com")
                            }
                    )
                        "I couldn’t verify any Reddit comments.\n\n"
                    else ""
                if (links.isNotEmpty())
                    return SearchResult(
                        note + rows.joinToString("\n\n") { it.text },
                        links.map { SearchCard(it.host, "Open source", it.url) },
                        result.suggestions,
                    )
            }
        }
        val links = buildList {
            if (prices)
                for (store in market.stores) add(
                    SearchCard(
                        store.name,
                        store.domain,
                        store.url(query),
                        storeDomain = store.domain,
                    )
                )
            add(
                SearchCard(
                    if (prices) "Google Shopping" else "Google",
                    "Search for $query",
                    market.google(query, prices),
                )
            )
            if (request.reddit)
                add(
                    SearchCard(
                        "Reddit",
                        "Search discussions",
                        "https://www.reddit.com/search/?q=" + Uri.encode(query),
                    )
                )
        }
        val message =
            when {
                fail.contains("quota", true) -> fail
                prices -> "I couldn’t verify current store prices for $query."
                cloud == null -> "Connect a Gemini or OpenAI key for live sources."
                else -> "I couldn’t verify a source for that."
            }
        return SearchResult(
            "$message You can search directly below.",
            links,
            result?.suggestions.orEmpty(),
        )
    }
}
