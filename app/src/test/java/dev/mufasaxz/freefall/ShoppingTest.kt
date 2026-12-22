package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class ShoppingTest {
    @Test
    fun intentOnlySearchOrExplicitCart() {
        val shirt =
            Shopping.parse("Circle to search the shirt in this image and show me the least price")
        assertEquals(Shopping("shirt", visual = true, compare = true), shirt)
        assertEquals(
            Shopping("shoes", visual = true),
            Shopping.parse("Take a screenshot and circle to search the shoes"),
        )
        assertEquals(
            Shopping("linen shirt", Shop.AMAZON, compare = true, cart = true),
            Shopping.parse(
                "open Amazon and search for linen shirt and add the cheapest one to my cart"
            ),
        )
        assertEquals(
            Shopping("running shoes", Shop.FLIPKART),
            Shopping.parse("search for running shoes on Flipkart"),
        )
        assertEquals(
            Shopping("blue jeans", Shop.MYNTRA, cart = true),
            Shopping.parse("open Myntra then search blue jeans and add it to the bag"),
        )
        assertEquals(Shopping(cart = true), Shopping.parse("Add this product to my bag"))
        assertEquals(Shopping(compare = true), Shopping.parse("Show me the lowest price"))
        for (text in
            listOf(
                "Don't add it to the cart",
                "send add it to my cart",
                "buy this now",
                "open Amazon and search shirts and pay",
                "type circle to search",
                "draw a circle",
            )) assertNull(text, Shopping.parse(text))
    }

    @Test
    fun compareConfirmedProductsInOneCurrency() {
        val page =
            Page(
                1,
                listOf(
                    Control("Navy linen shirt", clickable = true, row = 0),
                    Control("₹1,299", row = 0),
                    Control("Navy cotton shirt ₹850.50", clickable = true),
                    Control("Navy shirt sponsored ₹1"),
                    Control("Navy shirt ₹50 EMI"),
                    Control("Navy shirt ₹499 ₹799"),
                    Control("Navy shorts ₹200"),
                    Control("Navy shirt delivery ₹40"),
                    Control("Navy shirt sold out ₹29"),
                ),
            )
        assertEquals(2, Offers.candidates(page, "navy shirt").size)
        assertEquals(85050L, Offers.lowest(page, "navy shirt")!!.pennies)
        assertEquals("₹1,299", Offers.lowest(page, "linen shirt")!!.display)
        assertNull(Offers.lowest(page, "dress"))
        assertNull(
            Offers.lowest(Page(1, page.controls + Control("Navy shirt USD 28")), "navy shirt")
        )
        assertNull(Offers.addButton(Page(1, listOf(Control("Buy now", clickable = true)))))
        assertEquals(0, Offers.addButton(Page(1, listOf(Control("Add to bag", clickable = true)))))
        assertNull(
            Offers.addButton(
                Page(
                    1,
                    listOf(
                        Control("Add to cart", clickable = true),
                        Control("Add to bag", clickable = true),
                    ),
                )
            )
        )
    }

    @Test
    fun cardActionsRecheckTheVisibleOfferAndOrder() {
        val rows =
            listOf(
                Control("Navy shirt ₹899", clickable = true),
                Control("Navy linen shirt ₹650", clickable = true),
            )
        val visible = Page(12, rows)
        val result =
            PriceList(Shop.AMAZON.pkg, 12, "navy shirt", Offers.ranked(visible, "navy shirt"))
        assertEquals(Shop.AMAZON, result.store)
        assertEquals(2, result.rupeePosition(89900L))
        assertNull(result.rupeePosition(68500L))
        assertNull(result.copy(items = result.items + result.items.first()).rupeePosition(65000L))
        assertNull(
            result
                .copy(items = result.items.map { it.copy(currency = "USD") })
                .rupeePosition(65000L)
        )
        assertEquals(129950L, Shopping.rupeeChoice("Add the ₹1,299.50 one to my cart"))
        assertEquals(75000L, Shopping.rupeeChoice("Add the 750 rupee one to my bag"))
        assertNull(Shopping.rupeeChoice("Don’t add ₹750 to the bag"))
        assertNull(Shopping.rupeeChoice("Add $750 to my cart"))
        assertNull(Shopping.rupeeChoice("Add ₹750 to the bag and checkout"))
        assertEquals("₹650", result.resolve(visible, 1)?.display)
        assertEquals("₹899", result.resolve(visible, 2)?.display)
        assertNull(result.resolve(Page(15, rows), 1))
        assertNull(result.resolve(Page(12, rows + Control("Navy shirt ₹450")), 1))
        assertNull(result.resolve(Page(12, rows + rows[1]), 1))
        assertNull(result.resolve(Page(12, rows + Control("Navy shirt USD 2")), 2))
        assertNull(result.resolve(Page(12, rows.reversed()), 1))
        assertNull(result.resolve(Page(12, listOf(rows[0], Control("Navy linen shirt ₹660"))), 1))
        assertNull(result.resolve(visible, 0))
        assertNull(result.resolve(visible, 4))
    }

    @Test
    fun productViewRequiresDistinctItemAndPriceFieldsAndOneButton() {
        val view =
            listOf(
                Control("Cotton shirt", id = "product_title"),
                Control("₹1,299", id = "selling_price"),
                Control("Add to cart", clickable = true),
            )
        assertEquals("Cotton shirt", Offers.lowest(Page(13, view), "shirt")?.title)
        assertNull(Offers.lowest(Page(13, view + Control("₹350.99")), "shirt"))
        assertNull(Offers.lowest(Page(13, view + Control("Out of stock")), "shirt"))
        assertNull(Offers.lowest(Page(13, view + view.first()), "shirt"))
        assertNull(Offers.lowest(Page(13, view.dropLast(1)), "shirt"))
        assertNull(Offers.lowest(Page(13, view), "shoes"))
    }

    @Test
    fun hinglishAndEnglishPriceFollowups() {
        fun ask(text: String) = Shopping.parse(Commands.request(text))
        assertEquals(
            Shopping("shirt", Shop.FLIPKART, compare = true),
            ask("Flipkart pe shirt search karo aur sabse sasta dikhao"),
        )
        assertEquals(
            Shopping(compare = true, cart = true),
            ask("Sabse sasta wala bag mein daal do"),
        )
        assertEquals(
            Shopping(compare = true, cart = true),
            ask("Add the cheapest one to my shopping cart"),
        )
        assertEquals(Shopping("this", Shop.MEESHO), ask("Search this on Meesho"))
        assertNull(ask("Isko cart mein mat daal do"))
        assertNull(ask("Never add it into the cart"))
        assertNull(ask("Send this and add it to bag"))
    }
}
