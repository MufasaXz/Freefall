package dev.mufasaxz.freefall

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Spoken requests in three practice apps that open anywhere, cover themselves, ignore clicks and
 * answer late. FREEFALL_ROUNDS and FREEFALL_SEED widen the random part, FREEFALL_WATCH prints the
 * steps of single rounds and FREEFALL_PRACTICE names a folder for the tables.
 */
abstract class PracticeRounds {
    private val table = mutableListOf<String>()
    private val failed = mutableListOf<String>()

    internal fun note(name: String, phone: PracticePhone, ms: Long, limit: Long, wrong: String?) {
        val stray = phone.log.filter { it.startsWith("WRONG") }
        val slow = if (ms > limit) "slow" else null
        val bad = listOfNotNull(wrong, stray.takeIf { it.isNotEmpty() }?.joinToString(), slow).joinToString(" · ")
        table += "%s %6d  %-46s %s".format(if (bad.isEmpty()) "ok  " else "FAIL", ms, name, if (bad.isEmpty()) "" else "$bad | ${phone.sky.status}")
        if (bad.isNotEmpty()) failed += "$name: $bad | ${phone.sky.status}"
    }

    internal fun finish(name: String) {
        System.getenv("FREEFALL_PRACTICE")?.let { java.io.File(it, "$name.txt").writeText(table.joinToString("\n") + "\n") }
        assertTrue(failed.joinToString("\n", "${failed.size} of ${table.size}\n"), failed.isEmpty())
    }

    internal fun rounds(usual: Int) = System.getenv("FREEFALL_ROUNDS")?.toIntOrNull() ?: usual

    /** Prints every step of one round, to see where it goes wrong. */
    internal fun watched(n: Int) = System.getenv("FREEFALL_WATCH")?.split(',')?.contains("$n") == true

    internal fun seed() = System.getenv("FREEFALL_SEED")?.toIntOrNull() ?: 7

    internal fun PracticePhone.trouble(dice: kotlin.random.Random): String {
        lag = listOf(0L, 0L, 150L, 450L, 900L).random(dice)
        reports = dice.nextInt(5) != 0
        loses = dice.nextInt(5) == 0
        keysDescribed = dice.nextInt(4) != 0
        if (dice.nextInt(4) == 0) tickClock()
        return "lag $lag" + (if (reports) "" else " silent") + (if (loses) " loses" else "") + (if (keysDescribed) "" else " blank keys") + if (ticking) " clock" else ""
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class PracticeMessengerTest : PracticeRounds() {
    private fun messenger(
        name: String,
        said: String,
        limit: Long = 9_000,
        pkg: String = Apps.WA,
        make: (PracticePhone) -> Messenger = { Messenger(it) },
        wrong: (Messenger) -> String? = { m -> if (m.sent == listOf("see you at five > Noor")) null else "sent ${m.sent} at ${m.where}" },
        start: Messenger.() -> Unit,
    ) {
        val phone = PracticePhone(pkg, "WhatsApp")
        try {
            val app = make(phone)
            phone.open = { if (app.where.isEmpty()) app.start() }
            phone.answers = { "Noor" }
            val ms = phone.say(said)
            note(name, phone, ms, limit, wrong(app))
        } finally {
            phone.close()
        }
    }

    private val places: List<Pair<String, Messenger.() -> Unit>> =
        listOf(
            "list" to { chats() },
            "scrolled list" to { chats(scrolled = true) },
            "calls tab" to { calls() },
            "updates tab" to { updates() },
            "settings" to { settings() },
            "somebody’s info" to { info("Tara") },
            "her own info" to { info("Noor") },
            "another chat" to { chat("Tara") },
            "search inside a chat" to { inChatSearch() },
            "old search" to { search("kettle") },
            "archive" to { archived() },
            "picture" to { picture() },
            "contacts" to { contacts() },
            "backup notice" to { notice() },
        )

    @Test
    fun aMessageIsSentFromAnyPage() {
        for ((name, start) in places) messenger("send from $name", "send see you at five to Noor on WhatsApp", start = start)
        messenger("send while locked", "send see you at five to Noor on WhatsApp", 16_000) { locked(9_000) }
        messenger("send after slow start", "send see you at five to Noor on WhatsApp", 13_000) { splash(5_000) }
        finish("messenger-send")
    }

    @Test
    fun aMessageIsSentInOtherLanguagesAndWithStubbornSearch() {
        for ((lang, talk) in listOf("hindi" to Talk.hindi, "spanish" to Talk.spanish))
            for ((name, start) in places.filter { it.first in setOf("list", "calls tab", "another chat", "settings", "archive") })
                messenger("$lang from $name", "send see you at five to Noor on WhatsApp", make = { Messenger(it, talk) }, start = start)
        for (press in Press.entries.drop(1))
            messenger("search bar $press", "send see you at five to Noor on WhatsApp", make = { Messenger(it, bar = press) }) { chats() }
        messenger("search in own window", "send see you at five to Noor on WhatsApp", make = { Messenger(it, apart = true) }) { chats() }
        messenger("late results", "send see you at five to Noor on WhatsApp", 11_000, make = { Messenger(it, late = 2_500) }) { chats() }
        finish("messenger-stubborn")
    }

    @Test
    fun aChatIsOpenedOrSearchedFromAnyPage() {
        for ((name, start) in places) {
            messenger("open from $name", "open Noor chat on WhatsApp", wrong = { if (it.where == "chat Noor") null else "at ${it.where}" }, start = start)
            messenger("search from $name", "search Noor on WhatsApp", wrong = { if (it.where == "chat Noor") null else "searched ${it.searched} at ${it.where}" }, start = start)
        }
        messenger("telegram channel left open", "send see you at five to Noor on Telegram", pkg = Apps.TG) { channel() }
        finish("messenger-open")
    }

    @Test
    fun manyThingsGoWrongInAMessenger() {
        val dice = kotlin.random.Random(seed())
        val said = listOf(
            "send see you at five to Noor on WhatsApp", "text Noor see you at five on WhatsApp", "open WhatsApp and send see you at five to Noor",
            "tell Noor see you at five on WhatsApp", "message Noor on WhatsApp saying see you at five", "WhatsApp par Noor ko see you at five bhejo",
            "send a WhatsApp message to Noor see you at five",
        )
        repeat(rounds(40)) { n ->
            val (name, start) = places.random(dice)
            val talk = listOf(Talk.english, Talk.english, Talk.hindi, Talk.spanish).random(dice)
            val press = listOf(Press.CLICK, Press.CLICK, Press.CLICK, Press.DEAF, Press.REFUSES, Press.FINGER).random(dice)
            val apart = dice.nextInt(4) == 0
            val late = listOf(100L, 300L, 900L, 2_000L).random(dice)
            val words = said.random(dice)
            val phone = PracticePhone(Apps.WA, "WhatsApp", listOf(200L, 900L, 3_000L).random(dice))
            try {
                val trouble = phone.trouble(dice)
                val app = Messenger(phone, talk, press, apart, late)
                phone.open = { if (app.where.isEmpty()) app.start() }
                phone.answers = { "Noor" }
                phone.trace = watched(n)
                val ms = phone.say(words)
                note("$n $name ${talk.send} $press${if (apart) " apart" else ""} late $late $trouble “$words”", phone, ms, 22_000, if (app.sent == listOf("see you at five > Noor")) null else "sent ${app.sent} at ${app.where}")
            } finally {
                phone.close()
            }
        }
        finish("many-messenger")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class PracticeShopTest : PracticeRounds() {
    private fun shop(
        name: String,
        said: String,
        limit: Long = 9_000,
        make: (PracticePhone) -> Shop2 = { Shop2(it) },
        quiet: Boolean = false,
        wrong: (Shop2) -> String?,
        start: Shop2.() -> Unit = { home() },
    ) {
        val phone = PracticePhone("com.kettlemart.app", "Kettle Mart")
        try {
            phone.reports = !quiet
            phone.trace = System.getenv("FREEFALL_TRACE") == name
            val app = make(phone)
            phone.open = { if (app.where.isEmpty()) app.start() }
            phone.answers = { "Noor" }
            val ms = phone.say(said)
            note(name, phone, ms, limit, wrong(app))
        } finally {
            phone.close()
        }
    }

    private fun at(place: String): (Shop2) -> String? = { if (it.where == place) null else "at ${it.where}" }

    @Test
    fun aShopIsSearchedHoweverItsSearchWorks() {
        val said = "search blue mug on Kettle Mart"
        for (go in Go.entries) shop("runs by $go", said, make = { Shop2(it, go) }, wrong = at("results blue mug"))
        for (press in Press.entries.drop(1)) {
            shop("bar $press", said, make = { Shop2(it, bar = press) }, wrong = at("results blue mug"))
            shop("search button $press", said, make = { Shop2(it, Go.BUTTON, button = press) }, wrong = at("results blue mug"))
        }
        for (id in listOf("btnSearch", "ivSearch", "searchButton", "search_go_btn", "home-search-icon", "imgSearchIcon", "toolbar_search_image_view"))
            shop("only the id $id", said, make = { Shop2(it, bare = id) }, wrong = at("results blue mug"))
        shop("own window", said, make = { Shop2(it, apart = true) }, wrong = at("results blue mug"))
        shop("turning hints", said, make = { Shop2(it, turning = true) }, wrong = at("results blue mug"))
        shop("no change reports", said, quiet = true, wrong = at("results blue mug"))
        finish("shop-search")
    }

    @Test
    fun aShopIsSearchedFromAnyPage() {
        val said = "open Kettle Mart and search blue mug"
        val pages: List<Pair<String, Shop2.() -> Unit>> = listOf(
            "home" to { home() }, "scrolled home" to { home(scrolled = true) }, "product" to { product("Deal 3") }, "cart" to { bag() },
            "results" to { results("lamp") }, "typed box" to { typing("lamp") }, "named offer" to { offer(true) }, "bare offer" to { offer(false) },
            "sign-in sheet" to { signIn() },
        )
        for ((name, start) in pages) shop("search from $name", said, wrong = at("results blue mug"), start = start)
        shop("search behind a permission question", said, 16_000, wrong = at("results blue mug")) { permission(9_000) }
        finish("shop-pages")
    }

    @Test
    fun severalStepsInAShop() {
        shop("search then open", "open Kettle Mart, search blue mug and click on Blue Mug Large", wrong = at("product Blue Mug Large"))
        shop("search, open, cart", "open Kettle Mart, search blue mug, click on Blue Mug Large then click on Add to cart", 14_000, wrong = { if (it.cart == listOf("Blue Mug Large")) null else "cart ${it.cart} at ${it.where}" })
        for (go in listOf(Go.BUTTON, Go.WORD, Go.LIVE))
            shop("search then open by $go", "open Kettle Mart, search blue mug and click on Blue Mug Large", make = { Shop2(it, go) }, wrong = at("product Blue Mug Large"))
        shop("steps from a product", "open Kettle Mart, search blue mug and click on Blue Mug Large", wrong = at("product Blue Mug Large")) { product("Deal 3") }
        shop("steps behind an offer", "open Kettle Mart, search blue mug and click on Blue Mug Large", wrong = at("product Blue Mug Large")) { offer(false) }
        shop("click cart", "open Kettle Mart and click on cart", wrong = at("cart"))
        shop("click below", "open Kettle Mart and click on Ratings and reviews", wrong = { s -> if ("reviews" in s.phone.log) null else "log ${s.phone.log}" }) { product("Deal 3") }
        shop("click above", "open Kettle Mart and click on Share", wrong = { s -> if ("share" in s.phone.log) null else "log ${s.phone.log}" }) { product("Deal 3", scrolled = true) }
        for (go in listOf(Go.KEY, Go.BUTTON, Go.WORD))
            shop("click the search button, $go", "open Kettle Mart and click on the search button", make = { Shop2(it, go) }, wrong = at("results blue mug")) { typing("blue mug") }
        shop("click with a stubborn button", "open Kettle Mart and click on the search button", make = { Shop2(it, Go.BUTTON, button = Press.DEAF) }, wrong = at("results blue mug")) { typing("blue mug") }
        finish("shop-steps")
    }

    @Test
    fun manyThingsGoWrongInAShop() {
        val dice = kotlin.random.Random(seed() + 1)
        val plain = listOf(
            "search blue mug on Kettle Mart", "search for blue mug in Kettle Mart", "open Kettle Mart and search blue mug", "open Kettle Mart and search for blue mug",
            "find blue mug on Kettle Mart", "open Kettle Mart, click on search, type blue mug and press enter", "open Kettle Mart and look for blue mug",
            "Kettle Mart par blue mug search karo", "Kettle Mart kholo aur blue mug search karo",
        )
        val steps = listOf(
            "open Kettle Mart, search blue mug and click on Blue Mug Large", "open Kettle Mart and search for blue mug then open Blue Mug Large",
            "open Kettle Mart then search blue mug then tap Blue Mug Large then tap Add to cart", "search blue mug on Kettle Mart and add Blue Mug Large to cart",
        )
        val pages: List<Pair<String, Shop2.() -> Unit>> = listOf(
            "home" to { home() }, "home" to { home() }, "scrolled home" to { home(true) }, "product" to { product("Deal 3") }, "cart" to { bag() },
            "results" to { results("lamp") }, "typed box" to { typing("lamp") }, "offer" to { offer(dice.nextBoolean()) }, "sign-in" to { signIn() },
        )
        repeat(rounds(40)) { n ->
            val (name, start) = pages.random(dice)
            val go = Go.entries.random(dice)
            val press = listOf(Press.CLICK, Press.CLICK, Press.CLICK, Press.DEAF, Press.REFUSES, Press.FINGER).random(dice)
            val button = listOf(Press.CLICK, Press.CLICK, Press.DEAF, Press.REFUSES).random(dice)
            val bare = listOf(null, null, null, "btnSearch", "search_icon", "ivSearchIcon").random(dice)
            val many = dice.nextInt(3) == 0
            val words = (if (many) steps else plain).random(dice)
            val phone = PracticePhone("com.kettlemart.app", "Kettle Mart", listOf(200L, 900L, 3_000L).random(dice))
            try {
                val trouble = phone.trouble(dice)
                val app = Shop2(phone, go, press, button, bare, dice.nextInt(4) == 0, dice.nextInt(4) == 0)
                phone.open = { if (app.where.isEmpty()) app.start() }
                phone.answers = { "Noor" }
                phone.trace = watched(n)
                val ms = phone.say(words)
                val cart = words.contains("cart", true) && !words.startsWith("open Kettle Mart and")
                val wrong = when {
                    cart -> if (app.cart == listOf("Blue Mug Large")) null else "cart ${app.cart} at ${app.where}"
                    many -> if (app.where == "product Blue Mug Large") null else "at ${app.where}"
                    else -> if (app.where == "results blue mug") null else "at ${app.where}"
                }
                note("$n $name $go bar $press button $button ${bare.orEmpty()} $trouble “$words”", phone, ms, 24_000, wrong)
            } finally {
                phone.close()
            }
        }
        finish("many-shop")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class PracticeSocialTest : PracticeRounds() {
    private fun social(
        name: String,
        said: String,
        limit: Long = 9_000,
        make: (PracticePhone) -> Social = { Social(it) },
        wrong: (Social) -> String?,
        start: Social.() -> Unit = { feed() },
    ) {
        val phone = PracticePhone("com.sparkgram.app", "Sparkgram")
        try {
            val app = make(phone)
            phone.open = { if (app.where.isEmpty()) app.start() }
            phone.answers = { "Noor" }
            val ms = phone.say(said)
            note(name, phone, ms, limit, wrong(app))
        } finally {
            phone.close()
        }
    }

    @Test
    fun aSocialAppIsSearchedFollowedAndMessaged() {
        val pages: List<Pair<String, Social.() -> Unit>> = listOf(
            "feed" to { feed() }, "reels" to { reels() }, "story" to { story() }, "comments" to { comments() }, "messages" to { messages() },
            "a profile" to { profile("someone.else", "Some One") }, "explore" to { explore() },
        )
        fun searched(s: Social) = if (s.searched == "velvet quill" && s.where == "typing") null else "searched ${s.searched} at ${s.where}"
        fun followed(s: Social) = if (s.followed == listOf("velvet.quill")) null else "followed ${s.followed} at ${s.where}"
        for ((name, start) in pages) {
            social("search from $name", "search velvet quill on Sparkgram", wrong = ::searched, start = start)
            social("follow from $name", "follow velvet quill on Sparkgram", 11_000, wrong = ::followed, start = start)
        }
        for (press in Press.entries.drop(1)) social("search tab $press", "search velvet quill on Sparkgram", make = { Social(it, press) }, wrong = ::searched)
        social("deep page", "search velvet quill on Sparkgram", make = { Social(it, deep = 45) }, wrong = ::searched)
        social("crowded page", "search velvet quill on Sparkgram", make = { Social(it, crowd = 600) }, wrong = ::searched)
        social("tab with only an id", "search velvet quill on Sparkgram", make = { Social(it, bare = true) }, wrong = ::searched)
        social("search, follow, message", "open Sparkgram, search velvet quill, follow them and message hello there", 16_000, wrong = { s ->
            if (s.followed == listOf("velvet.quill") && s.sent == listOf("hello there > velvet.quill")) null else "followed ${s.followed} sent ${s.sent} at ${s.where}"
        })
        social("click like", "open Sparkgram and click on like", wrong = { s -> if (s.phone.log == listOf("like")) null else "log ${s.phone.log}" }) { reels() }
        finish("social")
    }

    @Test
    fun manyThingsGoWrongInASocialApp() {
        val dice = kotlin.random.Random(seed() + 2)
        val search = listOf("search velvet quill on Sparkgram", "open Sparkgram and search for velvet quill", "open Sparkgram, tap search, type velvet quill and hit enter", "Sparkgram par velvet quill search karo")
        val follow = listOf("follow velvet quill on Sparkgram", "open Sparkgram, search velvet quill and follow them", "Sparkgram par velvet quill ko follow karo")
        val write = listOf("open Sparkgram, search velvet quill, follow them and message hello there", "open Sparkgram and search velvet quill, follow them, then open messages, type hello there and press send")
        val pages: List<Pair<String, Social.() -> Unit>> = listOf(
            "feed" to { feed() }, "feed" to { feed() }, "reels" to { reels() }, "story" to { story() }, "comments" to { comments() }, "messages" to { messages() },
            "a profile" to { profile("someone.else", "Some One") }, "explore" to { explore() },
        )
        repeat(rounds(40)) { n ->
            val (name, start) = pages.random(dice)
            val press = listOf(Press.CLICK, Press.CLICK, Press.CLICK, Press.DEAF, Press.REFUSES, Press.FINGER).random(dice)
            val kind = dice.nextInt(3)
            val words = listOf(search, follow, write)[kind].random(dice)
            val phone = PracticePhone("com.sparkgram.app", "Sparkgram", listOf(200L, 900L, 3_000L).random(dice))
            try {
                val trouble = phone.trouble(dice)
                val app = Social(phone, press, listOf(0, 0, 30, 60).random(dice), listOf(0, 0, 500).random(dice), dice.nextInt(4) == 0)
                phone.open = { if (app.where.isEmpty()) app.start() }
                phone.answers = { "Noor" }
                phone.trace = watched(n)
                val ms = phone.say(words)
                val wrong = when (kind) {
                    0 -> if (app.searched == "velvet quill" && app.where == "typing") null else "searched ${app.searched} at ${app.where}"
                    1 -> if (app.followed == listOf("velvet.quill")) null else "followed ${app.followed} at ${app.where}"
                    else -> if (app.followed == listOf("velvet.quill") && app.sent == listOf("hello there > velvet.quill")) null else "followed ${app.followed} sent ${app.sent} at ${app.where}"
                }
                note("$n $name $press deep ${app.deep} crowd ${app.crowd}${if (app.bare) " bare" else ""} $trouble “$words”", phone, ms, 26_000, wrong)
            } finally {
                phone.close()
            }
        }
        finish("many-social")
    }
}
