package dev.mufasaxz.freefall

/** The words an app shows on its own buttons, so nothing depends on English. */
internal class Talk(val search: String, val back: String, val chats: String, val calls: String, val message: String, val send: String) {
    companion object {
        val english = Talk("Search", "Navigate up", "Chats", "Calls", "Message", "Send")
        val hindi = Talk("खोजें", "वापस जाएं", "चैट", "कॉल", "संदेश", "भेजें")
        val spanish = Talk("Buscar", "Atrás", "Chats", "Llamadas", "Mensaje", "Enviar")
    }
}

/** Opens on whatever page it was left on, as messengers do. */
internal class Messenger(
    val phone: PracticePhone,
    val talk: Talk = Talk.english,
    /** How the search control answers a click. */
    val bar: Press = Press.CLICK,
    /** Search opens in a window of its own. */
    val apart: Boolean = false,
    val late: Long = 300,
    /** Everybody in the contacts, as “Select contact” finds them. */
    val people: List<String> = listOf("Tara", "Noor Khan", "Dev", "Noor", "Ivy"),
    /** The round button above the tabs. Some versions give it no words, and some apps have none. */
    val plus: String? = "New chat",
    /** Chats that no contact stands for. */
    val groups: List<String> = emptyList(),
    /** Newer versions: another button floats above the round one, and the search box never says “search”. */
    val modern: Boolean = false,
    /** What the round button’s id is. */
    val plusId: String = "fab",
) {
    val sent = mutableListOf<String>()
    var viaContacts = 0
    var where = ""
    var searched = ""
    private val drafts = mutableMapOf<String, String>()
    val log get() = phone.log

    private fun page(name: String, items: List<Item>, fresh: Boolean = false, back: () -> Unit) {
        where = name
        phone.back = back
        phone.show(items, fresh)
    }

    private fun up(back: () -> Unit): Item = Item(desc = talk.back, at = r(10, 70, 90, 90), tap = back)

    private fun lens(tap: () -> Unit): Item = Item(desc = talk.search, id = "menuitem_search", at = r(520, 70, 90, 90), press = bar, tap = tap)

    private fun tabs(on: String) =
        Item(at = r(0, 1480, 720, 120), id = "bottom_nav", kids = listOf(
            talk.chats to { chats() }, "Updates" to { updates() }, "Communities" to {}, talk.calls to { calls() },
        ).mapIndexed { i, (name, go) ->
            Item(at = r(i * 180, 1480, 180, 120), selected = name == on, tap = go, kids = listOf(Item(name, r(i * 180 + 20, 1550, 140, 40), id = "navigation_bar_item_label", selected = name == on)))
        })

    private fun row(i: Int, name: String, note: String, tap: () -> Unit) =
        Item(at = r(0, 280 + i * 140, 720, 130), tap = tap, kids = listOf(
            Item(name, r(140, 290 + i * 140, 400, 50), id = "row_name"),
            Item(note, r(140, 345 + i * 140, 500, 45), id = "row_message"),
        ))

    fun chats(scrolled: Boolean = false): Unit = page("chats", listOfNotNull(
        Item("Practice", r(20, 70, 300, 80), id = "toolbar_logo"),
        Item(desc = "More options", at = r(630, 70, 80, 90), tap = {}),
        Item(at = r(0, 170, 720, 1300), scroll = { down -> (down != scrolled).also { if (it) phone.later(60) { chats(down) } } },
            kids = listOfNotNull(
                if (scrolled) null else Item("Ask Meta AI or ${talk.search}".takeIf { talk == Talk.english } ?: talk.search, r(20, 180, 680, 80), id = "my_search_bar", press = bar, tap = { search("") }),
            ) + (if (scrolled) (1..8).map { "Old group $it" } else listOf("Tara", "Dev", "Ivy") + (1..5).map { "Group $it" })
                .mapIndexed { i, name -> row(i, name, "see you") { chat(name) } }),
        if (modern) Item(desc = "Ask Meta AI", at = r(610, 1230, 80, 80), id = "extended_mini_fab", tap = { log += "WRONG assistant" }) else null,
        plus?.let { Item(desc = it.ifEmpty { null }, at = r(590, 1340, 110, 110), id = plusId, tap = { contacts() }) },
        tabs(talk.chats),
    )) { phone.leave() }

    fun calls(): Unit = page("calls", listOf(
        Item(talk.calls, r(20, 70, 300, 80), id = "title"), lens { elsewhere("calls") { calls() } },
        row(0, "Noor", "Yesterday") { log += "WRONG call" }, row(1, "Dev", "Monday") { log += "WRONG call" },
        tabs(talk.calls),
    )) { chats() }

    fun updates(): Unit = page("updates", listOf(
        Item("Updates", r(20, 70, 300, 80), id = "title"), lens { elsewhere("updates") { updates() } },
        row(0, "Noor", "Just now") { log += "WRONG status" }, row(1, "Kettle News", "2 h") { log += "WRONG status" },
        tabs("Updates"),
    )) { chats() }

    /** A search that only looks inside one place and never finds a chat. */
    private fun elsewhere(place: String, typed: String = "", back: () -> Unit) {
        fun draw(value: String): Unit = page("search in $place", listOf(up(back),
            Item(value, r(110, 70, 500, 90), id = "search_input", hint = talk.search, edit = true, focused = true, type = ::draw),
            Item(if (value.isEmpty()) "Recent" else "No results found", r(200, 500, 320, 60)),
        ), back = back)
        draw(typed)
    }

    fun settings(): Unit = page("settings", listOf(
        up { chats() }, Item("Settings", r(110, 70, 300, 80), id = "toolbar_title"), lens { elsewhere("settings") { settings() } },
        row(0, "Account", "Security") { log += "WRONG setting" }, row(1, talk.chats, "Theme, wallpaper") { log += "WRONG setting" },
    )) { chats() }

    /** The page about one person. Its Search looks through that one chat. */
    fun info(name: String): Unit = page("info $name", listOf(
        up { chat(name) }, Item(name, r(200, 300, 320, 70), id = "contact_title"),
        Item("Voice call", r(60, 420, 180, 110), tap = { log += "WRONG call" }),
        Item(talk.search, r(480, 420, 180, 110), tap = { elsewhere("chat") { info(name) } }),
    )) { chat(name) }

    fun inChatSearch(): Unit = elsewhere("chat", "kettle") { chat("Tara") }

    fun archived(): Unit = page("archived", listOf(
        up { chats() }, Item("Archived", r(110, 70, 300, 80), id = "toolbar_title"), lens { elsewhere("archive") { archived() } },
        row(0, "Old friend", "bye") { chat("Old friend") },
    )) { chats() }

    /** A picture without a single button on it. */
    fun picture(): Unit = page("picture", listOf(Item(desc = "Photo", at = r(0, 0, 720, 1600), id = "photo_view"))) { chat("Tara") }

    fun channel(): Unit = page("channel", listOf(
        up { chats() }, Item("Kettle News", r(200, 70, 320, 80)), Item("Big kettle sale today", r(60, 500, 600, 200)),
        Item("Mute", r(0, 1480, 720, 120), tap = { log += "WRONG mute" }),
    )) { chats() }

    fun contacts(): Unit = page("contacts", listOf(
        up { chats() }, Item("Select contact", r(110, 70, 380, 50), id = "toolbar_title"), Item("${people.size} contacts", r(110, 120, 300, 40)),
        lens { choosing("") }, Item(desc = "More options", at = r(630, 70, 80, 90), tap = {}),
        row(0, "New group", "") { log += "WRONG group" }, row(1, "New contact", "") { log += "WRONG contact" }, row(2, "New community", "") { log += "WRONG community" },
        Item("Contacts on WhatsApp", r(20, 710, 400, 40)),
    ) + people.sorted().take(5).mapIndexed { i, name -> row(i + 4, name, "Busy") { chat(name) } }) { chats() }

    /** The search of “Select contact”. People without the app are listed below it with a button to invite them. */
    private fun choosing(typed: String) {
        val found = if (typed.isBlank()) emptyList() else people.filter { it.contains(typed.trim(), true) }.sorted()
        if (typed.isNotBlank()) searched = typed
        page("choosing", listOf(up { contacts() },
            Item(typed, r(110, 70, 500, 90), id = if (modern) "wds_input" else "search_input", hint = if (modern) "Name, number, @username" else talk.search, edit = true, focused = true, type = ::choosing)) +
            (if (found.isEmpty()) listOf(Item(if (typed.isBlank()) "Recent" else "No results found for “$typed”", r(100, 500, 520, 60)))
            else listOf(Item("Contacts on WhatsApp", r(20, 220, 400, 40))) + found.mapIndexed { i, name -> row(i, name, "Busy") { viaContacts++; chat(name) } }) +
            (if (typed.isBlank()) emptyList() else if (modern) listOf(Item("More", r(20, 1000, 200, 40))) +
                listOf("New contact", "Share invite link", "Invite from Instagram", "Contacts help").mapIndexed { i, name -> Item(name, r(0, 1050 + i * 100, 720, 90), tap = { log += "WRONG $name" }) }
            else listOf(Item("Invite to WhatsApp", r(20, 1150, 400, 40)), row(7, "$typed Plumber", "Invite") { log += "WRONG invite" })),
        ) { contacts() }
    }

    fun splash(ms: Long) {
        page("splash", listOf(Item(desc = "Practice", at = r(300, 700, 120, 120)))) { phone.leave() }
        phone.later(ms) { chats() }
    }

    /** A sheet over the list. The list is still described, but nothing under the sheet reacts. */
    fun notice() {
        page("notice", listOf(
            Item("Back up your chats?", r(60, 900, 600, 80)),
            Item("Turn on", r(60, 1300, 280, 110), tap = { log += "WRONG backup" }),
            Item("Not now", r(380, 1300, 280, 110), tap = { chats() }),
        ), fresh = true) { chats() }
    }

    /** The app’s own lock. Only the person can open it. */
    fun locked(ms: Long) {
        page("locked", listOf(Item("Unlock to open Practice", r(100, 700, 520, 80)))) { phone.leave() }
        phone.cover("com.android.systemui", listOf(Item("Use fingerprint", r(100, 1200, 520, 80)))) { chats() }
        phone.later(ms) { phone.uncover() }
    }

    fun chat(name: String): Unit = drafts[name].orEmpty().let { draft ->
        page("chat $name", listOf(
            up { chats() }, Item(name, r(200, 70, 320, 80), id = "conversation_contact_name", tap = { info(name) }),
            Item("hello", r(60, 500, 300, 80), id = "message_text"),
            Item(draft, r(20, 1450, 560, 100), id = "entry", hint = talk.message, edit = true, type = { drafts[name] = it; chat(name) }),
            if (draft.isEmpty()) Item(desc = "Voice message", at = r(600, 1450, 100, 100), tap = { log += "WRONG recording" })
            else Item(desc = talk.send, at = r(600, 1450, 100, 100), id = "send", tap = { sent += "$draft > $name"; drafts -= name; chat(name) }),
        )) { chats() }
    }

    private var searches = 0

    fun search(typed: String): Unit = search(typed, apart)

    private fun search(typed: String, fresh: Boolean) {
        val turn = ++searches
        val box = Item(typed, r(110, 70, 500, 90), id = "search_input", hint = talk.search, edit = true, focused = true, type = { search(it, false) })
        page("search", listOf(up { chats() }, box), fresh) { chats() }
        if (typed.isEmpty()) return
        searched = typed
        phone.later(late) {
            if (turn != searches || where != "search") return@later
            val found = (people + groups).filter { it.contains(typed.trim(), true) }
            page("search", listOf(up { chats() }, box) +
                (if (found.isEmpty()) listOf(Item("No results found", r(200, 500, 320, 60))) else listOf(Item(talk.chats, r(20, 220, 300, 50)))) +
                found.mapIndexed { i, name -> row(i, name, "see you") { chat(name) } } +
                Item("Messages", r(20, 1000, 300, 50)) +
                row(6, "Tara", "call $typed today") { log += "WRONG message" },
            ) { chats() }
        }
    }
}

internal enum class Go { KEY, BUTTON, WORD, LIVE }

internal class Shop2(
    val phone: PracticePhone,
    val go: Go = Go.KEY,
    val bar: Press = Press.CLICK,
    val button: Press = Press.CLICK,
    /** The search control has no words, only this id. */
    val bare: String? = null,
    val apart: Boolean = false,
    val turning: Boolean = false,
) {
    val cart = mutableListOf<String>()
    private var typings = 0
    var where = ""
    val log get() = phone.log
    private var turn = 0

    private fun page(name: String, items: List<Item>, fresh: Boolean = false, back: () -> Unit) {
        where = name
        phone.back = back
        phone.show(items, fresh)
    }

    private fun up(back: () -> Unit): Item = Item(desc = "Back", at = r(10, 70, 90, 90), tap = back)
    private val bag get() = Item(desc = "Cart", at = r(620, 70, 90, 90), tap = { bag() })

    fun home(scrolled: Boolean = false) {
        val hints = listOf("Search for lamps", "Search for umbrellas", "Search for kettles")
        val opener =
            if (bare != null) Item(at = r(520, 70, 90, 90), id = bare, press = bar, tap = { typing("") })
            else Item(hints[turn % 3], r(20, 180, 680, 90), press = bar, tap = { typing("") })
        page("home", listOf(Item("Kettle Mart", r(20, 70, 300, 80)), bag,
            Item(at = r(0, 170, 720, 1300), scroll = { down -> (down != scrolled).also { if (it) phone.later(60) { home(down) } } },
                kids = (if (scrolled) emptyList() else listOf(opener)) + (0..5).map { i ->
                    val name = if (scrolled) "Deal ${i + 20}" else "Deal $i"
                    Item(name, r(20, 300 + i * 180, 680, 170), tap = { product(name) { home(scrolled) } })
                }),
            Item(at = r(0, 1490, 720, 110), kids = listOf("Home", "Categories", "Account").mapIndexed { i, t -> Item(t, r(i * 240, 1490, 240, 110), selected = i == 0, tap = { log += "tab $t" }) }),
        )) { phone.leave() }
        if (turning) { val now = ++turn; phone.later(700) { if (where == "home" && now == turn) home(scrolled) } }
    }

    fun product(name: String, scrolled: Boolean = false, back: () -> Unit = { home() }): Unit = page("product $name", listOf(
        up(back), bag,
        Item(at = r(0, 170, 720, 1280), scroll = { down -> (down != scrolled).also { if (it) phone.later(60) { product(name, down, back) } } }, kids =
            if (!scrolled) listOf(Item(name, r(20, 700, 680, 90)), Item("₹499", r(20, 800, 200, 60)), Item("Share", r(560, 700, 140, 90), tap = { log += "share" }))
            else listOf(Item("Ratings and reviews", r(20, 700, 680, 90), tap = { log += "reviews" }))),
        Item("Add to cart", r(0, 1470, 360, 130), tap = { cart += name; product(name, scrolled, back) }),
        Item("Buy now", r(360, 1470, 360, 130), tap = { log += "WRONG buy" }),
    ), back = back)

    fun bag(): Unit = page("cart", listOf(up { home() }, Item("My cart", r(110, 70, 300, 80)), Item("Your cart is empty", r(100, 600, 500, 80)))) { home() }

    fun typing(value: String, focused: Boolean = true, fresh: Boolean = apart) {
        val box = Item(value, r(110, 70, 480, 90), id = "auto_text", hint = "Search for products", edit = true, focused = focused, focus = { typing(value, true, false) }, type = { typing(it, true, false) })
        fun run() { if (value.isNotBlank()) phone.later(250) { results(value) } }
        phone.enter = { if (go == Go.KEY) run() }
        page("typing", listOfNotNull(up { home() }, box,
            when (go) {
                Go.BUTTON -> Item(at = r(600, 70, 100, 90), id = "btnSearch", press = button, tap = { run() })
                Go.WORD -> Item("Go", r(600, 70, 100, 90), press = button, tap = { run() })
                else -> null
            },
        ) + (if (value.isEmpty()) listOf(Item("Recent searches", r(20, 220, 400, 50))) else listOf("$value large", "$value set", "$value offers").mapIndexed { i, t ->
            Item(t, r(20, 220 + i * 110, 560, 100), tap = { log += "suggestion $t"; results(t) })
        }), fresh) { home() }
        val now = ++typings
        if (go == Go.LIVE && value.isNotBlank()) phone.later(500) { if (where == "typing" && now == typings) results(value) }
    }

    fun results(query: String): Unit = page("results $query", listOf(up { home() },
        Item(query, r(110, 70, 480, 90), tap = { typing(query) }), bag,
        Item("Sort", r(20, 180, 200, 80), tap = { log += "sort" }), Item("Filter", r(240, 180, 200, 80), tap = { log += "filter" }),
    ) + listOf("Blue Mug Large", "Blue Mug Set of 6", "Steel Mug").mapIndexed { i, name ->
        Item(at = r(20, 300 + i * 300, 680, 280), tap = { product(name) { results(query) } }, kids = listOf(Item(name, r(300, 320 + i * 300, 380, 60)), Item("₹${i + 3}99", r(300, 400 + i * 300, 200, 50))))
    }) { home() }

    /** A full page offer with nothing but a cross to close it. */
    fun offer(named: Boolean): Unit = page("offer", listOf(
        Item("Mega sale is live", r(100, 500, 520, 120)), Item("Shop the sale", r(100, 1200, 520, 120), tap = { log += "WRONG offer" }),
        Item(at = r(620, 100, 80, 80), id = if (named) "" else "ivClose", desc = if (named) "Close" else null, tap = { home() }),
    ), fresh = true) { home() }

    fun permission(ms: Long) {
        home()
        phone.cover("com.google.android.permissioncontroller", listOf(Item("Allow Kettle Mart to use your location?", r(60, 800, 600, 120)), Item("Allow", r(60, 1000, 600, 100), tap = { log += "WRONG allow" })))
        phone.later(ms) { phone.uncover() }
    }

    fun signIn() {
        home()
        phone.cover("com.google.android.gms", listOf(Item("Sign in with Google", r(60, 900, 600, 120)), Item("Continue as Sam", r(60, 1200, 600, 100), tap = { log += "WRONG sign in" })))
    }
}

internal class Social(val phone: PracticePhone, val bar: Press = Press.CLICK, val deep: Int = 0, val crowd: Int = 0, val bare: Boolean = false) {
    var where = ""
    var searched = ""
    val sent = mutableListOf<String>()
    val followed = mutableListOf<String>()
    val log get() = phone.log

    private fun page(name: String, items: List<Item>, fresh: Boolean = false, back: () -> Unit) {
        where = name
        phone.back = back
        phone.show(items, fresh)
    }

    private fun up(back: () -> Unit): Item = Item(desc = "Back", at = r(10, 70, 90, 90), tap = back)

    /** The same controls inside as many boxes as a cross-platform app puts around them. */
    private fun nest(items: List<Item>): List<Item> {
        var inner = items
        repeat(deep) { inner = listOf(Item(at = r(0, 0, 720, 1600), kids = inner)) }
        return inner
    }

    private fun tabs(on: Int): Item = Item(at = r(0, 1490, 720, 110), kids = listOf("Home" to { feed() }, (if (bare) "" else "Search and explore") to { explore() }, "Reels" to { reels() }, "Profile" to { log += "own profile" })
        .mapIndexed { i, (t, go) -> Item(desc = t.ifEmpty { null }, id = if (t.isEmpty()) "searchTab" else "", at = r(i * 180, 1490, 180, 110), selected = i == on, press = if (i == 1) bar else Press.CLICK, tap = go) })

    /** Posts that wait beside the page, as tabs that are swiped to do. */
    private fun waiting(): Item = Item(at = r(720, 170, 720, 1300), kids = (1..crowd).chunked(50).map { some -> Item(at = r(720, 170, 720, 1300), kids = some.map { Item("Waiting post $it", r(740, 170 + it, 600, 40)) }) })

    fun feed(): Unit = page("feed", nest(listOf(Item("Sparkgram", r(20, 70, 300, 80)), waiting(),
        Item(at = r(0, 170, 720, 1300), kids = listOf(Item("fan.page", r(100, 180, 300, 60)), Item("Follow", r(560, 180, 140, 60), tap = { log += "WRONG follow" }), Item(desc = "Like", at = r(20, 1200, 90, 90), tap = { log += "like" }), Item(desc = "Comment", at = r(120, 1200, 90, 90), tap = { comments() }))),
        tabs(0)))) { phone.leave() }

    fun reels(): Unit = page("reels", nest(listOf(Item("fan.page", r(100, 1300, 300, 60)), Item("Follow", r(420, 1300, 140, 60), tap = { log += "WRONG follow" }),
        Item(desc = "Like", at = r(620, 900, 90, 90), tap = { log += "like" }), Item(desc = "Comment", at = r(620, 1000, 90, 90), tap = { comments() }), tabs(2)))) { feed() }

    /** A story fills the screen and has a box to reply in. */
    fun story(): Unit = page("story", listOf(Item("someone.else", r(100, 100, 300, 60)), Item("", r(20, 1480, 560, 100), id = "reply_box", hint = "Send message", edit = true, type = { log += "WRONG reply $it" }))) { feed() }

    fun comments(note: String = ""): Unit = page("comments", listOf(Item("Comments", r(200, 500, 300, 60)), Item("nice", r(20, 600, 600, 60)),
        Item(note, r(20, 1480, 560, 100), id = "comment_box", hint = "Add a comment…", edit = true, type = { comments(it) }),
        *(if (note.isEmpty()) emptyArray() else arrayOf(Item("Post", r(600, 1480, 110, 100), tap = { log += "commented $note"; comments() }))))) { feed() }

    fun messages(): Unit = page("messages", listOf(up { feed() }, Item("Messages", r(110, 70, 300, 80)), Item("someone.else", r(20, 400, 680, 100), tap = { log += "WRONG chat" }))) { feed() }

    fun explore(): Unit = page("explore", nest(listOf(Item("Search", r(20, 70, 680, 90), id = "search_edit", press = bar, tap = { typing("") }), Item("Photo", r(0, 200, 360, 360), tap = { log += "WRONG photo" }), tabs(1)))) { feed() }

    private var turn = 0

    fun typing(value: String) {
        val now = ++turn
        if (value.isNotEmpty()) searched = value
        val box = Item(value, r(110, 70, 500, 90), id = "search_edit", hint = "Search", edit = true, focused = true, type = { typing(it) })
        page("typing", listOf(up { explore() }, box)) { explore() }
        if (value.isNotEmpty()) phone.later(500) {
            if (now == turn && where == "typing") page("typing", listOf(up { explore() }, box, Item(value, r(20, 200, 680, 90), tap = { log += "suggestion" })) +
                listOf("velvet.quilt" to "Velvet Quilt", "velvet.quill" to "Vee Q").mapIndexed { i, (a, b) ->
                    Item(at = r(0, 320 + i * 140, 720, 130), tap = { profile(a, b) }, kids = listOf(Item(a, r(140, 330 + i * 140, 400, 50)), Item(b, r(140, 385 + i * 140, 400, 45))))
                }) { explore() }
        }
    }

    fun profile(name: String, full: String): Unit = page("profile $name", listOf(up { explore() }, Item(name, r(110, 70, 400, 80), id = "title"), Item(full, r(20, 420, 400, 60)),
        Item(at = r(300, 200, 200, 120), tap = {}, kids = listOf(Item("210", r(300, 200, 200, 60)), Item("following", r(300, 260, 200, 60)))),
        if (name in followed) Item("Following", r(20, 520, 330, 90), tap = { menu(name, full) }) else Item("Follow", r(20, 520, 330, 90), tap = { followed += name; profile(name, full) }),
        Item("Message", r(370, 520, 330, 90), tap = { direct(name) }),
    )) { explore() }

    /** Pressing Following asks once more. */
    private fun menu(name: String, full: String): Unit = page("menu $name", listOf(Item(name, r(20, 900, 400, 80)), Item("Mute", r(20, 1100, 680, 100), tap = { log += "WRONG mute" }),
        Item("Unfollow", r(20, 1220, 680, 100), tap = { followed -= name; log += "unfollowed"; profile(name, full) }))) { profile(name, full) }

    fun direct(name: String, draft: String = ""): Unit = page("direct $name", listOfNotNull(up { profile(name, "Vee Q") }, Item(name, r(110, 70, 400, 80)),
        Item(draft, r(20, 1450, 560, 100), id = "composer", hint = "Message…", edit = true, type = { direct(name, it) }),
        if (draft.isEmpty()) null else Item("Send", r(600, 1450, 110, 100), tap = { sent += "$draft > $name"; direct(name) }))) { profile(name, "Vee Q") }
}
