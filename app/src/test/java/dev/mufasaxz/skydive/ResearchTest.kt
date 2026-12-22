package dev.mufasaxz.skydive

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import dev.freedive.WebFindings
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
