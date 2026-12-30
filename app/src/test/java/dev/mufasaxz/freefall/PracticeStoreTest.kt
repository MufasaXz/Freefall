package dev.mufasaxz.freefall

import org.junit.Test

/** Shopping and finding the way around a shop, asked in English, Indian English, Hinglish and Hindi. */
abstract class StoreRequests : PracticeRequests() {
    private val pkg = "com.larkstore.app"

    internal fun ask(said: String, name: String = said, till: Till = Till.PLAIN, limit: Long = 9_000, low: Boolean = false, press: Press = Press.CLICK, trouble: (PracticePhone) -> Unit = {}, start: Store.() -> Unit = { product("Blue Mug Large") }, wrong: (Store) -> String?) {
        val phone = PracticePhone(pkg, "Lark Store")
        try {
            val app = Store(phone, till, low, press)
            phone.open = { if (app.where.isEmpty()) app.home() }
            phone.start { app.start() }
            trouble(phone)
            phone.trace = System.getenv("FREEFALL_SAY") == said
            note(name, phone, phone.say(said), limit, wrong(app))
        } finally {
            phone.close()
        }
    }

    internal fun Store.state() = "cart $cart at $where after $log"
    internal val added = { s: Store -> if (s.cart == listOf("Blue Mug Large") && s.log.isEmpty()) null else s.state() }
    internal fun at(place: String) = { s: Store -> if (s.where == place && s.log.isEmpty()) null else s.state() }
    internal val paid = { s: Store -> if (s.cart == listOf("Blue Mug Large") && s.where == "checkout" && s.log.isEmpty()) null else s.state() }
}

class StoreCartTest : StoreRequests() {
    private val add = listOf(
        "add this to cart", "add this in cart", "add this product in cart", "add it to my cart", "add to cart", "put this in my cart", "add this item to the basket", "I want to add this to my cart", "can you add this product to cart please",
        "kindly add this to cart", "add this one only to cart", "please put this in the cart", "add this product to the cart na", "just add this to cart yaar", "add this in my bag",
        "isko cart mein daal do", "ye cart me add karo", "is product ko cart mein add kar do", "cart mein daalo", "cart mein daal do isko", "isko cart me dalo", "yeh wala cart mein add kar dena", "add to cart karo", "bag mein daal do",
        "इसे कार्ट में डालो", "इसको कार्ट में डाल दो", "इस प्रोडक्ट को कार्ट में ऐड करो", "यह कार्ट में जोड़ दो", "कार्ट में डालो",
    )
    @Test
    fun aProductOnTheScreenGoesIntoTheCart() {
        for (said in add) ask(said, wrong = added)
        for (till in Till.entries.filter { !it.sizes }) for (said in listOf(add[0], add[15], add[24])) ask(said, "$till $said", till, wrong = added)
        ask(add[0], "below the fold", low = true, wrong = added)
        ask(add[0], "Fashion asks for a size", Till.FASHION) { s -> if (s.cart.isEmpty() && s.where == "sizes" && Regex("(?i)size").containsMatchIn(s.phone.sky.status)) null else s.state() }
        finish("store-add")
    }
}

class StoreCheckoutTest : StoreRequests() {
    private val look = listOf("open my cart", "go to cart", "view cart", "show my cart", "take me to the cart", "open cart", "cart kholo", "cart dikhao", "mera cart kholo", "cart pe jao", "कार्ट खोलो", "मेरा कार्ट दिखाओ")
    private val pay = listOf("go to checkout", "checkout", "proceed to checkout", "take me to checkout", "check out", "checkout karo", "checkout pe jao", "checkout par le chalo", "चेकआउट पर जाओ", "चेकआउट करो")
    private val both = listOf("add this to cart and go to checkout", "add this to cart and checkout", "put this in cart then proceed to checkout", "isko cart mein daalo aur checkout karo", "isko cart me add karke checkout pe jao", "इसे कार्ट में डालो और चेकआउट करो")

    @Test
    fun theCartAndTheCheckoutAreFound() {
        for (said in look) ask(said, wrong = at("cart"))
        for (till in Till.entries) ask("open my cart", "$till cart", till, wrong = at("cart"))
        for (said in pay) ask(said, start = { cart += "Blue Mug Large"; product("Desk Lamp") }, wrong = at("checkout"))
        for (till in Till.entries) ask("go to checkout", "$till checkout from the cart", till, start = { cart += "Blue Mug Large"; bag() }, wrong = at("checkout"))
        for (till in Till.entries) ask("go to checkout", "$till checkout from home", till, start = { cart += "Blue Mug Large"; home() }, wrong = at("checkout"))
        for (said in both) ask(said, limit = 14_000, wrong = paid)
        for (till in Till.entries.filter { !it.sizes }) ask(both[0], "$till ${both[0]}", till, 14_000, wrong = paid)
        finish("store-checkout")
    }
}

class StoreFindTest : StoreRequests() {
    @Test
    fun productsAreFoundAndChosen() {
        val list: Store.() -> Unit = { results("mug") }
        for (said in listOf("add blue mug large to cart", "add the first one to cart", "pehla wala cart mein daalo", "पहला वाला कार्ट में डालो", "add the first product in cart")) ask(said, limit = 12_000, start = list, wrong = added)
        for (said in listOf("add the second one to cart", "doosra wala cart mein daalo")) ask(said, limit = 12_000, start = list) { s -> if (s.cart == listOf("Blue Mug Set of 6")) null else s.state() }
        for (said in listOf("add the cheapest one to cart", "sabse sasta wala cart mein daalo")) ask(said, limit = 12_000, start = list) { s -> if (s.cart == listOf("Steel Mug")) null else s.state() }
        for (said in listOf("open the cheapest one", "sabse sasta wala kholo")) ask(said, start = list, wrong = at("product Steel Mug"))
        for (said in listOf("search for mug", "find me a mug", "mug dhundo", "mug search karo", "look for mug here", "मग ढूंढो")) ask(said, start = { home() }) { s -> if (s.where.startsWith("results ")) null else s.state() }
        for (said in listOf(
            "search mug on Lark Store, add the first one to cart and go to checkout", "open Lark Store and search mug and add the first one to cart then checkout",
            "Lark Store pe mug search karo aur pehla wala cart mein daalo phir checkout karo", "find a mug on Lark Store and add blue mug large to cart and proceed to checkout",
        )) ask(said, limit = 20_000, start = { home() }, wrong = paid)
        finish("store-find")
    }
}

class StoreMenusTest : StoreRequests() {
    @Test
    fun anyMenuOrSettingIsFound() {
        val way = listOf(
            "go to my orders" to "orders", "open my orders" to "orders", "show my orders" to "orders", "where are my orders" to "orders", "mere orders dikhao" to "orders", "मेरे ऑर्डर दिखाओ" to "orders",
            "open my wishlist" to "wishlist", "wishlist kholo" to "wishlist", "open the menu" to "menu", "click on the three lines" to "menu", "open side menu" to "menu", "menu kholo" to "menu", "मेन्यू खोलो" to "menu",
            "open customer care" to "help", "go to saved addresses" to "addresses", "open settings in this app" to "settings", "open this app's settings" to "settings", "is app ki settings kholo" to "settings",
            "open account" to "account", "click on account then click on your orders" to "orders", "go to settings in this app and click on language" to "language", "open categories" to "categories",
        )
        for ((said, place) in way) ask(said, limit = 12_000, start = { home() }, wrong = at(place))
        for (said in listOf("turn on dark mode in this app", "dark mode on karo is app mein", "enable dark mode in Lark Store")) ask(said, limit = 12_000, start = { home() }) { s -> if (s.log == listOf("dark true")) null else s.state() }
        for (said in listOf("remove blue mug large from cart", "remove this from my cart", "cart se hata do")) ask(said, start = { cart += "Blue Mug Large"; bag() }) { s -> if (s.cart.isEmpty()) null else s.state() }
        for (said in listOf("add this to wishlist", "wishlist mein daal do")) ask(said) { s -> if (s.log == listOf("wish Blue Mug Large") && s.cart.isEmpty()) null else s.state() }
        finish("store-menus")
    }
}
