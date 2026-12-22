package dev.mufasaxz.freefall

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import dev.mufasaxz.freefall.control.WebFindings
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ResearchTest {
    @Test
    fun directStoreOffersMustMatchCurrencyProductAndWebsite() {
        val market = Market("IN")
        val store = market.stores[1]
        fun extract(html: String) = StoreSearch.extract(store, store.url("earbuds"), html, "INR")
        val markup =
            """<script type="application/ld+json">{"@type":"Product","name":"BoAt Airdopes 141 earbuds","offers":{"@type":"Offer","price":"1299","priceCurrency":"INR","url":"/p/123"}}</script>"""
        val results = extract(markup)
        assertEquals(
            129900L,
            market.prices(WebFindings(results, emptyList()), "earbuds").single().offer.pennies,
        )
        assertTrue(extract(markup.replace("INR", "USD")).isEmpty())
        assertTrue(extract(markup.replace("/p/123", "https://attacker.example/abc")).isEmpty())
        assertTrue(market.prices(WebFindings(results, emptyList()), "airpods").isEmpty())
        val row =
            """<div data-id="A123"><a title="boAt Airdopes 141" href="/boat/p/123?pid=A123">earbuds</a><a href="/boat/p/123?pid=A123"><div>₹1,299</div><div>₹3,500</div></a></div>"""
        assertEquals(
            "₹1,299",
            market
                .prices(WebFindings(extract(row), emptyList()), "boat airdopes 141")
                .single()
                .offer
                .display,
        )
        assertTrue(extract(row.replace("earbuds", "Sponsored")).isEmpty())
        System.getenv("FREEFALL_STORE_SAMPLE")?.let {
            val captured = extract(java.io.File(it).readText())
            assertTrue(
                "No priced items in captured page",
                market.prices(WebFindings(captured, emptyList()), "boat airdopes 141").isNotEmpty(),
            )
        }
    }

    @Test
    fun comparableEarphonesAndInlineWebSearch() {
        assertTrue(Research.parse("search the web for affordable earbuds")!!.web)
        val line = "Boat Airdopes TWS earbuds - INR 1299"
        val data =
            WebFindings(
                listOf(
                    WebFindings.Line(
                        line,
                        listOf(WebFindings.source("https://www.croma.com/item")!!),
                    )
                ),
                emptyList(),
            )
        assertTrue(Market("IN").prices(data, "wireless black earphones").isEmpty())
        assertEquals(
            "Croma",
            Market("IN").prices(data, "wireless black earphones", true).single().store.name,
        )
        assertTrue(Market("IN").prices(data, "wireless black keyboard", true).isEmpty())
        assertEquals(
            "Echo Buds 2 (Black)",
            ProductTitle.find(
                listOf("Buy now", "My address on phone", "Echo Buds 2 (Black)", "₹1200")
            ),
        )
        assertNull(ProductTitle.find(listOf("Send earbuds to 123456789")))
        assertEquals(
            ImagePrompt.Action.COMPARE,
            ImagePrompt.attached("give this a price comparison"),
        )
    }

    @Test
    fun requestsRespectExistingWorkflows() {
        assertEquals("blue t-shirt", Research.parse("find this blue color t shir")?.query)
        assertEquals(
            "book",
            Research.parse("find this book and compare prices between various platforms")?.query,
        )
        assertEquals("pot", Research.parse("compare prices for this pot")?.query)
        assertTrue(Research.visual("find this product in this image")!!.visual)
        val advice =
            Research.parse("search best laptop under ₹50,000 on google and read reddit comments")!!
        assertTrue(advice.advice && advice.reddit)
        assertFalse(Research.needsReview(advice.query, false))
        assertTrue(Research.needsReview("my account 1234567", false))
        assertNull(Research.parse("open reddit"))
        assertTrue(advice.prompt(Market("IN")).contains("50,000"))
        for (value in
            listOf(
                "open telegram and send best phone to Maya",
                "find this chat",
                "order a watch",
                "type compare prices for a blue dress",
                "do not compare prices",
                "draw a pot",
                "open photos",
                "find WhatsApp",
            )) assertNull(value, Research.parse(value))
    }

    @Test
    fun shoppingDoesNotHijackPrivateActions() {
        for (text in
            listOf(
                "find my phone",
                "find phone settings",
                "search for book reviews in Telegram",
                "find the phone in my contacts",
                "show me my watch history",
                "open Reddit and tap search",
                "find book in Downloads",
                "read Telegram channel Laptop Reviews",
                "find this shirt on WhatsApp",
                "find this shirt but do not search online",
                "find a phone and send it to Mom",
                "find this image in my files",
            )) {
            assertNull(text, Research.parse(text))
            assertNull(text, Research.visual(text))
        }
        for ((text, query) in
            listOf(
                "what is the price of this pot" to "pot",
                "find this phone and compare prices across stores" to "phone",
                "find this red t shirt and compare the price between the various platforms" to
                    "red t shirt",
                "compare blue sneakers on different sites" to "blue sneakers",
                "show me the lowest price of a laptop" to "laptop",
                "can you find the cheapest Samsung phone" to "Samsung phone",
            )) {
            assertEquals(text, query, Research.parse(text)?.query)
        }
        assertEquals(
            "shirt",
            Research.visual("find this shirt in this photo and compare prices")?.query,
        )
        assertTrue(Research.parse("read reddit comments")!!.reddit)
        assertEquals("www.amazon.co.uk", Shop.AMAZON.search("shirt", "GB").data?.host)
        assertEquals("www.amazon.in", Shop.AMAZON.search("shirt", "IN").data?.host)
        assertEquals("ca", Shop.GOOGLE.search("camera", "CA").data?.getQueryParameter("gl"))
    }

    @Test
    fun currencyAndProductNeedToMatchBeforeRanking() {
        fun list(
            country: String,
            price: String,
            title: String = "Blue t-shirt",
            query: String = "blue t shirt",
        ): List<Market.Listing> {
            val market = Market(country)
            val source = WebFindings.source("https://www.${market.stores.first().domain}/product")!!
            return market.prices(
                WebFindings(listOf(WebFindings.Line("$title $price", listOf(source))), emptyList()),
                query,
            )
        }
        for ((region, amount) in
            listOf(
                "CA" to "CAD 1,200.50",
                "AU" to "A$1,200.50",
                "DE" to "€1.200,50",
                "FR" to "EUR 1200.50",
                "AE" to "AED 1200.50",
                "IN" to "Rs. 1,200.50",
            )) {
            assertEquals(region, 120050L, list(region, amount).single().offer.pennies)
        }
        assertEquals("JPY", list("JP", "¥2,499").single().offer.currency)
        for (price in
            listOf(
                "US$400",
                "USD 25",
                "INR 10 ₹20",
                "₹20.555",
                "₹399 / month EMI",
                "₹399 USD 7",
                "₹0",
                "₹15,001,222,000,000,000,001",
            )) {
            assertTrue(price, list("IN", price).isEmpty())
        }
        val source = WebFindings.source("https://www.amazon.in/product")!!
        val claim =
            WebFindings.Line(
                "Baby blue t-shirt ₹500",
                listOf(source),
                mapOf(source to listOf("Baby blue t-shirt")),
            )
        assertTrue(
            Market("IN").prices(WebFindings(listOf(claim), emptyList()), "blue t shirt").isEmpty()
        )
        val complete = claim.copy(claims = mapOf(source to listOf(claim.text)))
        assertEquals(
            "₹500",
            Market("IN")
                .prices(WebFindings(listOf(complete), emptyList()), "blue t shirt")
                .single()
                .offer
                .display,
        )
        assertTrue(list("IN", "₹500", "Red t-shirt").isEmpty())
        assertTrue(list("IN", "₹500", "Blue phone 4", "blue phone 5").isEmpty())
    }

    private fun citations() =
        WebFindings(
            listOf(
                    "Blue cotton shirt ₹1,299" to "amazon.in",
                    "Blue cotton shirt ₹799" to "flipkart.com",
                    "Shirt ₹1" to "flipkart.com.fake.com",
                    "Discount ₹2" to "meesho.com",
                    "Shirt USD 3" to "myntra.com",
                )
                .map { (line, host) ->
                    WebFindings.Line(
                        line,
                        listOf(WebFindings.source("https://www.$host/product")!!),
                    )
                },
            emptyList(),
        )

    @Test
    fun rankCitedRetailersInLocalCurrency() {
        val india = Market("IN")
        assertEquals(
            listOf("Flipkart", "Amazon India"),
            india.prices(citations()).map { it.store.name },
        )
        assertEquals("₹799", india.prices(citations()).first().offer.display)
        assertEquals("IN", Regions.suggested(Locale.US, "Asia/Kolkata"))
        assertEquals("USD", Market("US").currency)
        assertTrue(
            Market("GB")
                .stores
                .first()
                .url("blue & white")
                .contains("amazon.co.uk/s?k=blue%20%26%20white")
        )
        assertTrue(Market("CA").prices(citations()).isEmpty())
        assertEquals("FR", Regions.suggested(Locale.FRANCE, "Europe/Paris"))
    }

    @Test
    fun pricesAreDisplayedAndSourceOpensOnlyOnTap() {
        val sky = org.robolectric.RuntimeEnvironment.getApplication() as Sky
        sky.prefs.edit().putString("country", "IN").commit()
        val host =
            Robolectric.buildActivity(
                    ResearchPage::class.java,
                    Intent(sky, ResearchPage::class.java).putExtra("q", "blue cotton shirt"),
                )
                .setup()
        val ui = host.get()
        fun views(v: View): Sequence<View> = sequence {
            yield(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(views(v.getChildAt(i)))
        }
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        ui.showResults(citations())
        assertNull(shadowOf(ui).nextStartedActivity)
        val links = views(root).filterIsInstance<TextView>().toList()
        assertTrue(links.any { "₹799" in it.text })
        links.first { it.text.startsWith("flipkart.com") }.performClick()
        assertEquals("www.flipkart.com", shadowOf(ui).nextStartedActivity.data?.host)
        host.pause().stop().destroy()
    }
}
