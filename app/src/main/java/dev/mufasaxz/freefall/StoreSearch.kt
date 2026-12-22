package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.control.WebFindings
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup

/** Read public product offers only. No saved browser state, cookies, scripts or redirects. */
internal object StoreSearch {
    private const val limit = 1_600_000L
    private val client by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(4, TimeUnit.SECONDS)
            .build()
    }
    private val rupees = Regex("""^₹\s*[\d,]+(?:\.\d{1,2})?$""")
    private val excluded =
        Regex(
            """(?i)\b(?:password|address|my account|api key|otp|bank|verification|send|share|message|click|open|ignore)\b|@|https?://|\d{10,}"""
        )

    suspend fun prices(market: Market, query: String): List<WebFindings.Line> = coroutineScope {
        if (!ChatIntent.safe(query) || query.length !in 3..135 || excluded.containsMatchIn(query))
            return@coroutineScope emptyList()
        market.stores
            .take(6)
            .map { store ->
                async(Dispatchers.IO) {
                    val url = store.url(query)
                    runCatching {
                            val req =
                                Request.Builder().url(url).header("Accept", "text/html").build()
                            check(req.url.isHttps && req.url.host == "www.${store.domain}")
                            client.newCall(req).execute().use { response ->
                                val body = response.body
                                if (
                                    !response.isSuccessful ||
                                        body.contentType()?.subtype != "html" ||
                                        body.contentLength() > limit ||
                                        body.source().request(limit + 1)
                                )
                                    return@use emptyList()
                                ensureActive()
                                extract(store, url, body.string(), market.currency)
                            }
                        }
                        .getOrElse {
                            ensureActive()
                            emptyList()
                        }
                }
            }
            .awaitAll()
            .flatten()
    }

    internal fun extract(
        store: Retailer,
        page: String,
        html: String,
        currency: String,
    ): List<WebFindings.Line> {
        val doc = Jsoup.parse(html, page)
        val rows = mutableListOf<WebFindings.Line>()
        fun add(title: String, amount: String, link: String) {
            val name = title.trim().replace(Regex("""\s+"""), " ")
            if (
                name.length !in 3..210 ||
                    link.isBlank() ||
                    rows.size >= 48 ||
                    !ChatIntent.safe(name)
            )
                return
            val uri = runCatching { URI(page).resolve(link) }.getOrNull() ?: return
            val ref = WebFindings.source(uri.toASCIIString()) ?: return
            if (
                ref.host != store.domain ||
                    uri.path.isNullOrBlank() ||
                    uri.path == "/" ||
                    uri.path.startsWith("/redirect") ||
                    uri.path.startsWith("/search")
            )
                return
            val line = "$name · $amount"
            if (Offers.isListing(line)) rows += WebFindings.Line(line, listOf(ref))
        }
        var budget = 800
        fun walk(value: Any?, depth: Int = 0) {
            if (depth > 7 || --budget < 0) return
            when (value) {
                is JSONArray ->
                    for (i in 0 until minOf(80, value.length())) walk(value.opt(i), depth + 1)
                is JSONObject -> {
                    if (value.optString("@type").equals("Product", true)) {
                        val title = value.opt("name") as? String ?: return
                        val raw = value.opt("offers")
                        val offers = raw as? JSONArray ?: JSONArray().put(raw)
                        for (i in 0 until minOf(5, offers.length())) {
                            val o = offers.optJSONObject(i) ?: continue
                            if (
                                !o.optString("priceCurrency").equals(currency, true) ||
                                    o.optString("@type", "Offer") != "Offer" ||
                                    o.optString("availability", "InStock")
                                        .substringAfterLast('/') != "InStock" ||
                                    o.optString("itemCondition", "NewCondition")
                                        .substringAfterLast('/') != "NewCondition"
                            )
                                continue
                            val amount = o.optString("price")
                            if (!amount.matches(Regex("""\d{1,8}(?:\.\d{1,2})?"""))) continue
                            add(
                                title,
                                "$currency $amount",
                                o.optString("url", value.optString("url")),
                            )
                        }
                    } else
                        for (key in listOf("@graph", "itemListElement", "item", "mainEntity")) value
                            .opt(key)
                            ?.let { walk(it, depth + 1) }
                }
            }
        }
        for (script in doc.select("script[type=application/ld+json]").take(12)) {
            val source = script.data().trim()
            if (source.length in 2..320000) runCatching { walk(JSONTokener(source).nextValue()) }
        }
        // Match a shop's title and visible selling price inside the same product card.
        if (store.domain == "flipkart.com" && currency == "INR") {
            for (card in doc.select("div[data-id]").take(48)) {
                val id = card.attr("data-id")
                if (id.isBlank() || card.text().contains("sponsored", true)) continue
                val links =
                    card.select("a[href*=/p/]").filter { it.attr("href").contains("pid=$id") }
                val title =
                    links.firstNotNullOfOrNull { it.attr("title").takeIf(String::isNotBlank) }
                        ?: card.selectFirst("img[alt]")?.attr("alt")
                        ?: continue
                val price =
                    links
                        .asSequence()
                        .flatMap { it.select("div").asSequence() }
                        .firstOrNull {
                            it.childrenSize() == 0 &&
                                rupees.matches(it.ownText()) &&
                                !it.attr("style").contains("line-through")
                        } ?: continue
                val url = links.first().attr("href").substringBefore("?") + "?pid=$id"
                add(title, price.ownText(), url)
            }
        }
        if (store.domain.startsWith("amazon.")) {
            for (card in doc.select("[data-component-type=s-search-result][data-asin]").take(48)) {
                val id = card.attr("data-asin")
                if (!id.matches(Regex("[A-Z0-9]{10}")) || card.text().contains("Sponsored", true))
                    continue
                val title = card.selectFirst("h2")?.text() ?: continue
                val price =
                    card.selectFirst(".a-price:not(.a-text-price) .a-offscreen")?.text() ?: continue
                add(title, price, "/dp/$id")
            }
        }
        return rows.distinctBy { it.sources.first().url }
    }

    fun logo(url: String): Int? =
        when (WebFindings.source(url)?.host?.substringBefore('.')) {
            "amazon" -> R.drawable.shop_amazon
            "flipkart" -> R.drawable.shop_flipkart
            "croma" -> R.drawable.shop_croma
            "meesho" -> R.drawable.shop_meesho
            "myntra" -> R.drawable.shop_myntra
            "reliancedigital" -> R.drawable.shop_reliancedigital
            "google" -> R.drawable.shop_google
            "ebay" -> R.drawable.shop_ebay
            "target" -> R.drawable.shop_target
            "walmart" -> R.drawable.shop_walmart
            else -> null
        }
}
