package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri

internal enum class Shop(val title: String, val pkg: String) {
    GOOGLE("Google Shopping", ""),
    AMAZON("Amazon", "in.amazon.mShop.android.shopping"),
    FLIPKART("Flipkart", "com.flipkart.android"),
    MYNTRA("Myntra", "com.myntra.android"),
    MEESHO("Meesho", "com.meesho.supply");

    fun search(query: String, country: String = "IN"): Intent {
        val encoded = Uri.encode(query.trim())
        val url =
            when (this) {
                GOOGLE -> Market(country).google(query.trim(), true)
                AMAZON ->
                    Market(country)
                        .stores
                        .firstOrNull { it.domain.startsWith("amazon.") }
                        ?.url(query) ?: "https://www.amazon.com/s?k=$encoded"
                FLIPKART -> "https://www.flipkart.com/search?q=$encoded"
                MYNTRA -> "https://www.myntra.com/" + Uri.encode(query.trim().replace(" ", "-"))
                MEESHO -> "https://www.meesho.com/search?q=$encoded"
            }
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    }
}

internal data class Shopping(
    val query: String = "",
    val shop: Shop = Shop.GOOGLE,
    val visual: Boolean = false,
    val compare: Boolean = false,
    val cart: Boolean = false,
) {
    companion object {
        private const val STORE = "(amazon(?: india)?|flipkart|myntra|meesho|google shopping)"
        private val prefix =
            Regex(
                """(?i)^(?:open |go to )?$STORE(?: app)?[, ]+(?:(?:and then|and|then) )?(?:search(?: for)?|look for|find) (.+)$"""
            )
        private val suffix =
            Regex("""(?i)^(?:search(?: for)?|look for|find) (.+?) (?:on|in) $STORE(?: app)?$""")
        private val cheap =
            Regex("""(?i)\b(?:lowest|least|best|cheapest|minimum|compare|lower)\b""")
        private val add =
            Regex(
                """(?i)(?:,? (?:and then|then|and) |^)add (?:this|that|it|(?:the )?(?:cheapest|lowest priced|first)(?: one| product| item)?|(?:this|that) (?:one|item|product)) (?:in|to|into) (?:the |my |a )?(?:shopping )?(?:cart|bag)$"""
            )
        private val visualPrefix =
            Regex(
                """(?i)^(?:(?:take (?:a )?(?:screenshot|ss) (?:and |then )?)?circle (?:to |and )?search|circle (?:this|that|it)(?: and search)?|(?:search|identify) (?:this |that )?(?:on |from |what.s on |what is on )?(?:my |the |this )screen|identify (?:this|that)(?: item| product| thing)?(?=$)|search (?:this|the) (?:photo|screenshot|image)|visual search|cts)(?: for)?(?: |$)"""
            )
        private val veto =
            Regex(
                """(?i)\b(?:never|don.t|not|nahi|mat|stop|cancel|checkout|purchase|order|pay|delete|buy|send|transfer|password|otp|pin)\b"""
            )

        private val hindiSearch =
            Regex(
                """(?i)^$STORE (?:pe|par|mein|me) (.{1,100}?) (?:search karo|dhundo|dekho)( aur (?:sabse sasta|sabse sasti|lowest price|least price)(?: wala| wali)? (?:dikhao|batao))?$"""
            )
        private val hindiCart =
            Regex(
                """(?i)^(?:ise|isko|yeh|ye|sabse sasta wala|sabse sasti wali) (?:cart|bag) (?:mein|me) (?:add kar do|add karo|daal do)$"""
            )

        private val priceChoice =
            Regex(
                """(?i)^add (?:the |that )?(?:₹|rs\.?|inr)?\s*(\d{1,3}(?:,\d{2})*,\d{3}|\d{1,8})(?:\.(\d{1,2}))?(?: rupees?)?(?: one| item| product)? (?:to|in|into) (?:the |my )?(?:shopping )?(?:bag|cart)$"""
            )

        fun rupeeChoice(raw: String): Long? {
            val value = priceChoice.matchEntire(raw.trim().trimEnd('.', '!')) ?: return null
            val whole = value.groupValues[1].replace(",", "").toLong()
            return (whole * 100 + value.groupValues[2].padEnd(2, '0').toLong()).takeIf { it > 0 }
        }

        fun parse(raw: String): Shopping? {
            val text = raw.trim().trimEnd('.', '?', '!').replace(Regex("""\s+"""), " ")
            if (text.length !in 3..260 || veto.containsMatchIn(text)) return null
            hindiSearch.matchEntire(text)?.let { m ->
                val shop =
                    Shop.entries.firstOrNull { m.groupValues[1].startsWith(it.title, true) }
                        ?: return null
                return Shopping(m.groupValues[2], shop, compare = m.groupValues[3].isNotEmpty())
            }
            if (hindiCart.matches(text))
                return Shopping(compare = text.startsWith("sabse", true), cart = true)
            if (text.equals("sabse sasta dikhao", true)) return Shopping(compare = true)
            val cart = add.find(text)
            val request = text.substring(0, cart?.range?.first ?: text.length)
            if (request.isBlank() && cart != null)
                return Shopping(compare = cheap.containsMatchIn(text), cart = true)
            val visual = visualPrefix.find(request)
            val compare = cheap.containsMatchIn(request)
            if (visual != null) {
                val item =
                    request
                        .drop(visual.value.length)
                        .replaceFirst(Regex("""(?i)^(?:the|a|this) """), "")
                        .split(
                            Regex(
                                """(?i)(?: (?:in|on|from) (?:this|the|my) (?:image|screen|picture|photo|screenshot)|,? (?:and |then )?(?:show|find|compare|tell)| (?:on|in) $STORE)\b"""
                            ),
                            limit = 2,
                        )
                        .first()
                        .trim()
                        .take(72)
                val site =
                    Shop.entries.firstOrNull { request.contains(it.title, true) } ?: Shop.GOOGLE
                return Shopping(item, site, true, compare, cart != null)
            }
            if (
                request.matches(
                    Regex(
                        """(?i)(?:show(?: me)?|find|which is|what.s|what is|compare) (?:the )?(?:lowest price|least price|cheapest(?: one| item| product)?|prices)(?: (?:here|on (?:my |this |the )?screen))?"""
                    )
                )
            )
                return Shopping(compare = true, cart = cart != null)
            val match = prefix.matchEntire(request)
            val reverse = if (match == null) suffix.matchEntire(request) else null
            val store = match?.groupValues?.get(1) ?: reverse?.groupValues?.get(2) ?: return null
            val query =
                (match?.groupValues?.get(2) ?: reverse!!.groupValues[1])
                    .replaceFirst(
                        Regex(
                            """(?i)^(?:the )?(?:cheapest|lowest priced|best price for|lowest price for) """
                        ),
                        "",
                    )
                    .replace(
                        Regex(
                            """(?i),? (?:and |then )(?:show(?: me)?|find|compare) (?:the )?(?:least price|lowest price|cheapest one|prices)$"""
                        ),
                        "",
                    )
                    .trim()
            if (
                query.isBlank() ||
                    query.length > 120 ||
                    Regex("""(?i)\b(?:then|add to|checkout|pay)\b""").containsMatchIn(query)
            )
                return null
            val site = Shop.entries.firstOrNull { store.startsWith(it.title, true) } ?: return null
            return Shopping(
                query,
                site,
                compare = compare || cart?.value?.let(cheap::containsMatchIn) == true,
                cart = cart != null,
            )
        }
    }
}

/** Only compare prices grouped with a product by the app. No model-generated offers. */
internal object Offers {
    data class Offer(
        val index: Int,
        val title: String,
        val currency: String,
        val pennies: Long,
        val display: String,
    )

    private val price =
        Regex(
            """(?i)(?<![\w.])(?:₹|INR|Rs\.?|USD|\$|£|€)\s*(?:\d{1,3}(?:,\d{2})*,\d{3}|\d{1,8})(?:\.\d{1,2})?(?!\d|[.,]\d)"""
        )
    private val skip =
        Regex(
            """(?i)\b(?:sponsored|ad|emi|monthly|shipping|cashback|coupon|delivery|fee|save|mrp|out of stock|sold out|starting at|from|unavailable|subtotal|discount|exchange|per month)\b"""
        )

    internal fun isListing(raw: String) = raw.length in 5..360 && !skip.containsMatchIn(raw)

    private val words = Regex("""[\p{L}\p{N}]+""")

    private fun terms(value: String) =
        words
            .findAll(value.lowercase())
            .map { it.value }
            .filter { it !in setOf("the", "a", "for", "an", "with", "of") }
            .toSet()

    fun candidates(page: Page, query: String): List<Offer> {
        val required = terms(query)
        return page.controls.indices
            .filter { !page.controls[it].editable }
            .groupBy { page.controls[it].row ?: it }
            .mapNotNull { (_, ids) ->
                val raw = ids.map { page.controls[it].label.trim() }.distinct().joinToString(" ")
                if (!isListing(raw)) return@mapNotNull null
                val match = price.findAll(raw).singleOrNull() ?: return@mapNotNull null
                val title = raw.removeRange(match.range).trim(' ', '.', ',', '|', '-')
                if (title.count(Char::isLetter) < 3 || !terms(title).containsAll(required))
                    return@mapNotNull null
                val label = match.value
                val currency =
                    when (label.first()) {
                        '£' -> "GBP"
                        '€' -> "EUR"
                        '$',
                        'U',
                        'u' -> "USD"
                        else -> "INR"
                    }
                val amount =
                    label
                        .dropWhile { !it.isDigit() }
                        .replace(",", "")
                        .toBigDecimalOrNull()
                        ?.movePointRight(2)
                        ?.toLong() ?: return@mapNotNull null
                if (amount <= 0) return@mapNotNull null
                val idx =
                    ids.firstOrNull {
                        page.controls[it].clickable && page.controls[it].label.any(Char::isLetter)
                    } ?: ids.first()
                Offer(idx, title, currency, amount, label)
            }
    }

    /**
     * A product detail view often separates the title and price from the purchase toolbar. Only
     * combine explicit product fields on a page with exactly one price and one Add control.
     */
    private fun detail(page: Page, query: String): Offer? {
        if (addButton(page) == null) return null
        val titles =
            setOf(
                "product_title",
                "product_name",
                "producttitle",
                "productname",
                "pdp_title",
                "pdp_product_title",
            )
        val amounts =
            setOf(
                "price",
                "product_price",
                "selling_price",
                "price_amount",
                "pdp_price",
                "productprice",
            )
        val title = page.unique { !it.editable && it.id.lowercase() in titles } ?: return null
        val amount =
            page.unique {
                !it.editable && it.id.lowercase() in amounts && price.matches(it.label.trim())
            } ?: return null
        if (
            page.controls.count { price.containsMatchIn(it.label) } != 1 ||
                page.controls.any { skip.containsMatchIn(it.label) }
        )
            return null
        val joined = Control(page.controls[title].label + " " + page.controls[amount].label)
        return candidates(Page(page.window, listOf(joined)), query)
            .singleOrNull()
            ?.copy(index = title)
    }

    fun ranked(page: Page, query: String): List<Offer> {
        val offers = candidates(page, query).ifEmpty { listOfNotNull(detail(page, query)) }
        if (offers.map { it.currency }.distinct().size != 1) return emptyList()
        return offers.sortedBy { it.pennies }
    }

    fun lowest(page: Page, query: String): Offer? = ranked(page, query).firstOrNull()

    fun addButton(page: Page) =
        page.uniqueRow {
            it.clickable &&
                !it.editable &&
                it.name in
                    setOf("add to cart", "add to bag", "add to shopping bag", "add to my bag")
        }
}

/** A short-lived, foreground-only reference to the exact offers Blu just showed. */
internal data class PriceList(
    val pkg: String,
    val window: Int,
    val query: String,
    val items: List<Offers.Offer>,
) {
    val store = Shop.entries.firstOrNull { it.pkg.isNotEmpty() && it.pkg == pkg }

    fun rupeePosition(paise: Long): Int? =
        items.indices
            .singleOrNull { items[it].currency == "INR" && items[it].pennies == paise }
            ?.plus(1)

    fun resolve(page: Page, position: Int): Offers.Offer? {
        if (page.window != window || position !in 1..items.size) return null
        val current = Offers.ranked(page, query)
        val expected = items[position - 1]
        if (current.getOrNull(position - 1) != expected) return null
        return current.singleOrNull { it.title == expected.title && it.pennies == expected.pennies }
    }
}
