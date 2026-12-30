package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class HereTest {
    private val apps = setOf("lark store", "fern market", "clock", "notes")

    private fun read(text: String, shop: Boolean = true) =
        Here.parse(text, shop) { it.lowercase() in apps }?.steps?.joinToString(", ") {
            when (it) {
                is ClickTask.Add -> listOf("add", it.name, if (it.order != 0) "${it.order}" else "", if (it.cheapest) "cheapest" else "", "to", it.place).filter(String::isNotEmpty).joinToString(" ")
                is ClickTask.Go -> "go ${it.title}"
                is ClickTask.Choose -> if (it.cheapest) "choose cheapest" else "choose ${it.order}"
                is ClickTask.Remove -> "remove ${it.name}".trim()
                is ClickTask.Switch -> "${if (it.on) "on" else "off"} ${it.name}"
                is ClickTask.Search -> "search ${it.query}"
                is ClickTask.Launch -> "open ${it.app}"
                is ClickTask.Click -> "click ${it.name}"
                ClickTask.Checkout -> "checkout"
                else -> it.toString()
            }
        }

    private fun all(meaning: String?, vararg said: String) = said.forEach { assertEquals(it, meaning, read(it)) }

    @Test
    fun theSameWishInManyWords() {
        all("add to cart", "Add this in cart.", "add this product in cart", "please add this item to my cart", "could you put it into the cart please", "add this to the card", "Isko cart mein daal do", "ye wala product cart me add kar dijiye", "cart mein daal do isko", "इसे कार्ट में डाल दो", "यह प्रोडक्ट कार्ट में ऐड कर दीजिए", "I want you to add this to cart", "bhai isko cart mein daal de")
        all("add to bag", "add this to my bag", "isko bag mein daalo")
        all("add to wishlist", "add this to my wish list", "wishlist mein daal do", "save this to wishlist")
        all("checkout", "go to checkout", "Proceed to checkout please", "check out", "checkout karo", "checkout page pe jao", "चेकआउट पर ले चलो", "take me to the checkout page")
        all("go the cart", "open my cart", "show me the cart", "mera cart dikhao", "cart pe jao", "मेरा कार्ट खोलो", "where is my cart")
        all("remove", "remove this from cart", "cart se hata do", "isko cart se nikal do", "इसे कार्ट से हटा दो")
        all("go your orders", "show my orders", "mere orders dikhao", "where are my orders", "मेरे ऑर्डर दिखाओ", "go to my orders page")
    }

    @Test
    fun oneOfAListIsPointedAt() {
        all("add 1 to cart", "add the first one to cart", "pehla wala cart mein daalo", "add first product in cart", "पहला वाला कार्ट में डालो")
        all("add 2 to cart", "add the 2nd item to cart", "doosre wale ko cart mein daal do")
        all("add -1 to cart", "add the last one to cart")
        all("add cheapest to cart", "add the cheapest one to cart", "sabse sasta wala cart mein daalo", "सबसे सस्ता वाला कार्ट में डालो")
        all("add green tea to cart", "add green tea to cart", "green tea ko cart mein daalo", "cart mein green tea daal do")
        all("choose cheapest", "open the cheapest one", "sabse sasta wala kholo")
        all("choose 3", "open the third one", "teesra wala kholo")
    }

    @Test
    fun severalWishesBecomeSteps() {
        all("add to cart, checkout", "add this to cart and go to checkout", "isko cart mein daalo aur checkout karo", "isko cart me add karke checkout pe jao", "इसे कार्ट में डालो और चेकआउट करो")
        all("open Lark Store, search mug, add 1 to cart, checkout", "search mug on Lark Store, add the first one to cart and go to checkout", "open Lark Store and search mug then add the first one to cart then checkout", "Lark Store pe mug search karo aur pehla wala cart mein daalo phir checkout karo")
        all("open Lark Store, on dark mode", "enable dark mode in Lark Store")
        all("go the app’s settings, go the language page", "go to settings in this app and click on language")
    }

    @Test
    fun otherRequestsAreLeftAlone() {
        // Nothing here may spend money, and nothing may be read out of a refusal.
        for (said in listOf("buy this now", "place the order", "pay for it", "add this to cart and pay", "add this to cart and place order", "isko kharido", "don't add this to cart", "isko cart mein mat daalo", "cancel my order", "order this"))
            assertNull(said, read(said))
        for (said in listOf("open settings", "open notifications", "turn on dark mode", "turn on bluetooth", "bluetooth on karo", "search weather in Delhi", "find a mug", "what is a cart", "send add it to my cart to Mira", "tell Noor to go to checkout", "play some music", "set an alarm for 7", "message Noor hello", "open Lark Store", "call mum"))
            assertNull(said, read(said, shop = false))
    }

    @Test
    fun pricesOnACard() {
        assertEquals(49900L, Here.price(listOf("Blue mug", "₹499", "M.R.P. ₹999", "Save ₹500")))
        assertEquals(1299900L, Here.price(listOf("50% off", "Save ₹2,000", "₹12,999")))
        assertEquals(1950L, Here.price(listOf("$19.50", "$4 shipping")))
        assertNull(Here.price(listOf("Blue mug", "4.5", "Free delivery")))
        assertTrue(Here.shelfLabel("Cart, 3 items") && Here.shelfLabel("My bag") && !Here.shelfLabel("Cartoon"))
    }
}
