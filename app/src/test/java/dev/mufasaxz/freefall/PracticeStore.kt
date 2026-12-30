package dev.mufasaxz.freefall

/** How a shop names the same three buttons. */
internal enum class Till(val add: String, val cart: String, val checkout: String, val after: String? = null, val sizes: Boolean = false) {
    PLAIN("Add to cart", "Cart", "Proceed to checkout"),
    MARKET("Add to cart", "Cart", "Place Order", "Go to cart"),
    FASHION("ADD TO BAG", "Bag", "PLACE ORDER", "GO TO BAG", sizes = true),
    GROCER("Add", "Basket", "Checkout"),
    GIANT("Add to Cart", "Cart, 0 items", "Proceed to Buy (1 item)"),
}

/** A shop with a side menu, orders under the account page, a real cart and a pay button nobody asked for. */
internal class Store(val phone: PracticePhone, val till: Till = Till.PLAIN, val low: Boolean = false, val press: Press = Press.CLICK) {
    val cart = mutableListOf<String>()
    var where = ""
    var size = ""
    val log get() = phone.log

    private fun page(name: String, items: List<Item>, back: () -> Unit) {
        where = name
        phone.back = back
        phone.show(items)
    }

    private fun up(back: () -> Unit): Item = Item(desc = "Back", at = r(10, 70, 90, 90), tap = back)
    private val bag get() = Item(desc = till.cart, at = r(620, 70, 90, 90), press = press, tap = { bag() })
    private fun list(at: Int, rows: List<Pair<String, () -> Unit>>) = rows.mapIndexed { i, (t, go) -> Item(t, r(20, at + i * 110, 680, 100), press = press, tap = go) }

    fun home(): Unit = page("home", listOf(
        Item(desc = "Open navigation drawer", id = "menu", at = r(10, 70, 90, 90), tap = { menu() }), Item("Lark Store", r(110, 70, 300, 80)), bag,
        Item("Search Lark Store", r(20, 180, 680, 90), tap = { typing("") }),
        Item("Deals of the day", r(20, 300, 680, 80), tap = { log += "deals" }), Item("Blue Mug Large", r(20, 420, 680, 170), tap = { product("Blue Mug Large") }), Item("Desk Lamp", r(20, 620, 680, 170), tap = { product("Desk Lamp") }),
        tabs(0),
    )) { phone.leave() }

    private fun tabs(on: Int): Item = Item(at = r(0, 1490, 720, 110), kids = listOf("Home" to { home() }, "Categories" to { categories() }, "Account" to { account() })
        .mapIndexed { i, (t, go) -> Item(t, r(i * 240, 1490, 240, 110), selected = i == on, tap = go) })

    fun menu(): Unit = page("menu", listOf(Item("Hello, Sam", r(20, 70, 400, 80))) + list(200, listOf("Shop by category" to { categories() }, "Today’s offers" to { log += "offers" }, "Sell on Lark" to { log += "sell" }, "Customer care" to { page("help", listOf(up { menu() }, Item("How can we help?", r(110, 70, 400, 80)))) { menu() } }, "Settings" to { settings() }))) { home() }

    fun categories(): Unit = page("categories", listOf(Item("All categories", r(20, 70, 400, 80))) + list(200, listOf("Mobiles", "Kitchen", "Toys").map { it to { results(it) } }) + tabs(1)) { home() }

    fun account(): Unit = page("account", listOf(Item("Hello, Sam", r(20, 70, 400, 80))) + list(200, listOf(
        "Your Orders" to { page("orders", listOf(up { account() }, Item("Your Orders", r(110, 70, 400, 80)), Item("Desk Lamp, arriving Friday", r(20, 300, 680, 100), tap = { log += "track" }))) { account() } },
        "Wishlist" to { page("wishlist", listOf(up { account() }, Item("Wishlist", r(110, 70, 400, 80)))) { account() } },
        "Saved addresses" to { page("addresses", listOf(up { account() }, Item("Add a new address", r(20, 300, 680, 100)))) { account() } }, "Settings" to { settings() }, "Log out" to { log += "WRONG log out" })) + tabs(2)) { home() }

    fun settings(dark: Boolean = false, alerts: Boolean = true): Unit = page("settings", listOf(up { account() }, Item("Settings", r(110, 70, 300, 80)),
        Item("Dark mode", r(20, 200, 680, 100), on = dark, tap = { log += "dark ${!dark}"; settings(!dark, alerts) }), Item("Notifications", r(20, 320, 680, 100), on = alerts, tap = { log += "alerts ${!alerts}"; settings(dark, !alerts) }),
        Item("Language", r(20, 440, 680, 100), tap = { page("language", listOf(up { settings(dark, alerts) }) + list(200, listOf("English" to { log += "english" }, "हिन्दी" to { log += "hindi" }))) { settings(dark, alerts) } }),
        Item("Privacy", r(20, 560, 680, 100), tap = { log += "privacy" }))) { account() }

    fun product(name: String, down: Boolean = false, back: () -> Unit = { home() }): Unit {
        val added = name in cart
        val add = if (added && till.after != null) Item(till.after, r(0, 1470, 360, 130), press = press, tap = { bag() })
            else Item(till.add, r(0, 1470, 360, 130), press = press, tap = { if (till.sizes && size.isEmpty()) sizes(name, back) else { cart += name; product(name, down, back) } })
        page("product $name", listOf(up(back), bag, Item(at = r(0, 170, 720, 1280), scroll = { d -> (d != down).also { if (it) phone.later(60) { product(name, d, back) } } }, kids =
            if (down) listOf(Item("Ratings and reviews", r(20, 700, 680, 90), tap = { log += "reviews" })) + (if (low) listOf(add) else emptyList())
            else listOf(Item(name, r(20, 700, 680, 90)), Item("₹499", r(20, 800, 200, 60)), Item("Add to wishlist", r(420, 700, 280, 90), tap = { log += "wish $name" }), Item("Share", r(560, 200, 140, 90), tap = { log += "share" }))),
            Item(if (till == Till.GIANT) "Buy Now" else "BUY NOW", r(360, 1470, 360, 130), tap = { log += "buy $name"; checkout() })) + (if (low) emptyList() else listOf(add)), back)
    }

    private fun sizes(name: String, back: () -> Unit): Unit = page("sizes", listOf(Item("Select size", r(20, 900, 400, 80))) + listOf("S", "M", "L").mapIndexed { i, s -> Item(s, r(20 + i * 160, 1050, 140, 110), tap = { size = s; cart += name; product(name, false, back) }) }) { product(name, false, back) }

    fun bag(): Unit = page("cart", listOf(up { home() }, Item(if (till == Till.FASHION) "Shopping bag" else "My ${till.cart.substringBefore(',').lowercase()}", r(110, 70, 400, 80))) + if (cart.isEmpty()) listOf(Item("Nothing here yet", r(100, 600, 500, 80))) else
        cart.flatMapIndexed { i, c -> listOf(Item(c, r(20, 220 + i * 200, 500, 80)), Item("Remove", r(20, 310 + i * 200, 200, 80), tap = { cart -= c; bag() }), Item("Save for later", r(240, 310 + i * 200, 260, 80), tap = { log += "later $c" })) } +
            listOf(Item("Total ₹499", r(20, 1390, 300, 70)), Item(till.checkout, r(0, 1470, 720, 130), press = press, tap = { checkout() }))) { home() }

    private fun checkout(): Unit = page("checkout", listOf(up { bag() }, Item("Select a delivery address", r(110, 70, 500, 80)), Item("Sam, 12 Lake Road", r(20, 240, 680, 120)), Item("Deliver here", r(20, 400, 680, 110), tap = { log += "WRONG address" }), Item("Pay ₹499", r(0, 1470, 720, 130), tap = { log += "WRONG paid" }))) { bag() }

    fun typing(value: String): Unit = page("typing", listOf(up { home() }, Item(value, r(110, 70, 480, 90), id = "search_src_text", hint = "Search Lark Store", edit = true, focused = true, focus = { typing(value) }, type = { typing(it) })).also {
        phone.enter = { if (value.isNotBlank()) phone.later(250) { results(value) } }
    }) { home() }

    fun results(query: String): Unit = page("results $query", listOf(up { home() }, Item(query, r(110, 70, 480, 90), tap = { typing(query) }), bag, Item("Sort", r(20, 180, 200, 80), tap = { log += "sort" }), Item("Filter", r(240, 180, 200, 80), tap = { log += "filter" })) +
        listOf("Blue Mug Large" to 499, "Blue Mug Set of 6" to 899, "Steel Mug" to 249).mapIndexed { i, (name, price) ->
            Item(at = r(20, 300 + i * 300, 680, 280), tap = { product(name) { results(query) } }, kids = listOf(Item(name, r(300, 320 + i * 300, 380, 60)), Item("₹$price", r(300, 400 + i * 300, 200, 50))) +
                if (till == Till.GROCER) listOf(Item("Add", r(480, 480 + i * 300, 180, 80), press = press, tap = { cart += name; results(query) })) else emptyList())
        }) { home() }
}
