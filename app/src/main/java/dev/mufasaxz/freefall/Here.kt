package dev.mufasaxz.freefall

/**
 * Requests about the page in front, the way people say them: “add this in cart”, “isko cart mein daal
 * do”, “go to checkout”, “mere orders dikhao”. They need no app name, and the words on the button are
 * often not the words that were said.
 */
internal object Here {
    /** A part of an app and the names apps give it. [plain] ones are understood without “in this app”. */
    enum class Place(val title: String, val plain: Boolean, said: String, vararg val labels: String) {
        CART("the cart", true, "(?:shopping )?(?:cart|kart|bag|basket|trolley)", "Go to cart", "View cart", "Go to bag", "View bag", "Go to basket", "View basket", "Cart", "Bag", "Basket", "Trolley", "My cart", "My bag", "Shopping cart", "Shopping bag"),
        WISHLIST("the wishlist", true, "wish ?lists?|favou?rites?|saved items", "Wishlist", "Wish list", "My wishlist", "Your wishlist", "Favourites", "Favorites", "Saved items", "Your lists", "Saved"),
        ORDERS("your orders", true, "(?:recent |past |previous |all )?(?:orders?|purchases)|order history", "Your orders", "My orders", "Orders", "Order history", "Past orders", "My purchases", "Purchases", "Returns & orders"),
        ADDRESSES("your addresses", true, "(?:saved |delivery )?address(?:es)?|address book", "Saved addresses", "Your addresses", "My addresses", "Addresses", "Address book", "Manage addresses"),
        HELP("help", true, "(?:customer|help) (?:care|service|support|cent(?:er|re))|help (?:and|&) support|contact us", "Customer care", "Customer service", "Customer support", "Help centre", "Help center", "Help & support", "Help and support", "Help", "Support", "Contact us", "24x7 customer care"),
        MENU("the menu", true, "(?:side |main |hamburger |navigation |app )?(?:menu|drawer)|(?:three|3) lines?|hamburger(?: icon)?", "Open navigation drawer", "Navigation menu", "Open menu", "Hamburger menu", "Side menu", "Main menu", "Menu", "Open drawer"),
        MORE("more options", true, "(?:three|3) dots?|overflow(?: menu)?|more options", "More options", "Overflow menu", "More", "Options"),
        CATEGORIES("the categories", true, "(?:all )?categories|departments", "Categories", "All categories", "Shop by category", "Departments", "Browse"),
        ACCOUNT("your account", true, "(?:account|profile)", "Account", "My account", "Your account", "Profile", "My profile", "You", "Me", "Your profile"),
        COUPONS("coupons", true, "coupons?|vouchers?|gift cards?", "Coupons", "My coupons", "Vouchers", "Gift cards"),
        SETTINGS("the app’s settings", false, "(?:app )?(?:settings?|preferences)", "Settings", "App settings", "Preferences", "Account settings", "Settings & privacy", "Settings and privacy"),
        LANGUAGE("the language page", false, "(?:app )?languages?", "Language", "App language", "Languages", "Select language", "Choose language", "Change language", "भाषा"),
        NOTIFICATIONS("notifications", false, "notifications?|alerts", "Notifications", "Notification settings", "Alerts", "Push notifications");

        val words = Regex("(?i)^(?:$said)$")
    }

    private const val CART = """(?:shopping )?(cart|kart|card|cut|bag|basket|trolley|wish ?list|favou?rites)"""
    /** “Kar do”, “karke”, “dijiye” and the rest of what ends a Hindi request. */
    private const val DO = """(?: ?(?:karo|karna|karke|kar ke|kar|do|dena|dijiye|dijie|de|lo|lena|na|kijiye|jao|jaao|chalo|le|zara))*"""
    private const val IN = """(?:mein|main|mei|men|me|m|mai|ma|may|ke andar)"""
    private const val PUT = """(?:add|daalo|dalo|daal|dal|dalna|daalna|rakho|rakh|jodo|jod|put|dalwa)"""

    private val polite = Regex("""(?i)^(?:(?:please|pls|plz|kindly|just|now|ok(?:ay)?|so|hey|bhai|bro|yaar|zara|jara|arre|achha|acha|accha|can you|could you|will you|would you|can we|i(?: would|'d|’d) like(?: you)? to|i want(?: you)? to|i need(?: you)? to|i wanna|let(?:'|’)?s|help me(?: to)?|go ahead and|directly|also)[, ]+)+""")
    private val tail = Regex("""(?i)(?:[, ]+(?:please|pls|plz|now|right now|for me|yaar|na|bhai|bro|ji|thanks|thank you|only|abhi|jaldi(?: se)?|quickly|fast|ok|okay))+$""")
    private val inApp = Regex("""(?i)[, ]+(?:(?:in|on|of|from|inside) (?:this|the|current) (?:app|application|page|screen|website|site|shop|store)|(?:is|iss|yahan|yaha) ?(?:app|application|page|website|site)? ?(?:mein|main|me|pe|par|ke|ki|ka)?|here|in here)$""")
    private val ofApp = Regex("""(?i)^(?:(?:open |show |go to )?(?:this app|the app)(?:'s|’s|s)? |(?:is|iss) (?:app|application|website|site) (?:ki|ke|ka|mein|me|pe|par) )""")

    private val add = Regex("""(?i)^(?:add|at|ad|put|place|drop|throw|move|save|keep|get)(?: (.{1,80}?))? (?:in|to|into|inside|on)(?: to)? (?:the |my |a |your |our |this )*$CART$""")
    private val addHindi = Regex("""(?i)^(?:(.{1,80}?)(?: ko)? )?(?:mere |meri |apne )?$CART $IN(?: (.{1,40}?)(?: ko)?)? $PUT$DO$""")
    private val remove = Regex("""(?i)^(?:remove|delete|take|clear)(?: (.{1,80}?))?(?: out)? (?:from|out of|off) (?:the |my )?$CART$""")
    private val removeHindi = Regex("""(?i)^(?:(.{1,80}?)(?: ko)? )?$CART (?:se|say)(?: (.{1,40}?)(?: ko)?)? (?:hata|hatao|hataao|nikal|nikaal|nikalo|nikaalo|remove|delete)$DO$""")
    private val checkout = Regex("""(?i)^(?:(?:go|take me|move|jump|continue|get|proceed|head|bring me)(?: on| over| ahead| me)? (?:to|for|with) (?:the )?|open (?:the )?|do (?:the )?|start (?:the )?|proceed )?check ?out(?: page| screen)?(?: (?:pe|par|page pe|page par|tak|kholo|khol)?$DO)?$""")
    private val go = Regex("""(?i)^(?:open(?: up)?|go(?: back)? to|go in ?to|go in|show(?: me)?|see|view|take me to|bring up|bring me to|navigate to|where (?:is|are)|check|find|click on|click|tap on|tap|press|visit|get me to) (?:(?:my|the|me|all|of|your) )*(.{2,50}?)(?: (?:page|section|screen|tab|option|button|icon))?$""")
    private val goHindi = Regex("""(?i)^(?:(?:mera|mere|meri|apna|apne|apni|mujhe|saare|sare) )*(.{2,40}?)(?: (?:page|section|wala page|option))?(?: (?:pe|par|mein|me|ko|tak|wale? page pe))? (?:kholo|khol|kholna|open|dikhao|dikhaao|dikha|dikhana|batao|jao|jaao|jaana|chalo|le chalo|le jao|chahiye|kidhar hai|kahan hai|kahan hain|kaha hai|kaha hain|dekhna hai|dekho)$DO$""")
    private val press = Regex("""(?i)^(.{1,60}?)(?: (?:wala|wale|wali))?(?: (?:button|option|icon))?(?: (?:pe|par|ko))? (?:dabao|dabaao|daba|dabaiye|dabana|click|tap|press|touch|chuno|select)(?: ?(?:karo|kar|do|dena|dijiye|kijiye|na))*$""")
    private val switch = Regex("""(?i)^(?:(?:turn|switch|put) (on|off)|(enable|activate|disable|deactivate)) (?:the |my )?(.{2,50}?)$|^(?:turn|switch) (?:the |my )?(.{2,50}?) (on|off)$""")
    private val switchHindi = Regex("""(?i)^(.{2,50}?)(?: ko)? (on|off|chalu|chaalu|band|enable|disable)$DO$""")
    private val search = Regex("""(?i)^(?:search(?: for| up)?|find(?: me)?|look(?:ing)? (?:for|up)|show me|get me|i want|i need|i(?:'|’)?m looking for|do you have|is there|are there) (?:any |some |an? |the |all )?(.{2,120}?)$""")
    private val searchHindi = Regex("""(?i)^(?:mujhe |mere liye |ek |koi )*(.{2,100}?)(?: ko)? (?:search|dhundo|dhoondo|dhundho|dhoondho|dhund|dhoondh|dhund ke|khojo|khoj|dikhao|dikha|chahiye|find|dekhna hai|dekho|nikalo)$DO$""")
    private val onApp = Regex("""(?i)^(.+?) (?:on|in|from|at|using) (?:the )?(.{2,40}?)(?: app)?$""")
    private val appFirst = Regex("""(?i)^(.{2,40}?)(?: app)? (?:pe|par|per|mein|main|me|se) (.{2,140})$""")
    private val opening = Regex("""(?i)^(?:open|launch|start|go to) (?:the )?(.{2,40}?)(?: app)?$|^(.{2,40}?)(?: app)? (?:kholo|khol|open)$DO$""")

    private val this_ = Regex("""(?i)^(?:(?:this|that|the|same|current) )?(?:this|that|it|them|one|item|product|thing|ye|yeh|yah|isko|isse|ise|isey|inko|is|usko|wo|woh)(?: (?:one|item|items|product|products|thing|wala|wale|wali|ko|bhi|only|too|also))*$""")
    private val orders = listOf(
        "first|1st|pehla|pahla|pehle|pahle|pehli|pahli|top", "second|2nd|doosra|dusra|doosre|dusre|doosri|dusri", "third|3rd|teesra|tisra|teesre|tisre|teesri", "fourth|4th|chautha|chauthe|chauthi", "fifth|5th|paanchva|panchva|paanchwa",
        "sixth|6th|chhata", "seventh|7th|saatva", "eighth|8th|aathva",
    ).map { Regex("""(?i)^(?:the )?(?:$it)(?: (?:one|item|product|result|option|thing|wala|wale|wali|ko|listed|listing))*$""") }
    private val last = Regex("""(?i)^(?:the )?(?:last|aakhri|aakhiri|akhri|bottom)(?: (?:one|item|product|result|option|wala|wale|wali|ko))*$""")
    private val cheap = Regex("""(?i)^(?:the )?(?:sabse )?(?:cheapest|lowest(?: priced?)?|least(?: expensive| priced?)?|most affordable|sasta|saste|sasti|kam (?:price|daam|keemat))(?: (?:one|item|product|result|option|price|wala|wale|wali|ko))*$""")

    private val split = Regex("""(?i)\s*[,;.]?\s+(?:and then|and also|then|after that|aur phir|aur fir|phir|fir|uske baad|iske baad|and|aur)\s+|\s*[,;]\s*""")
    /** “Karke” ends one Hindi request and begins the next. */
    private val karke = Regex("""(?i)\b(karke|kar ke|kholkar|khol ke|daalkar|daal ke|dal ke|dhundkar|dhund ke)\s+(?=\S)""")

    /** What was meant by “this”, “the second one”, “sabse sasta wala” or a name. */
    private fun which(raw: String): Triple<String, Int, Boolean> {
        val name = raw.trim().trim('"', '“', '”').replace(Regex("""(?i)\b(this one|this) only\b"""), "$1").removeSuffix(" only")
        if (name.isEmpty() || this_.matches(name)) return Triple("", 0, false)
        if (cheap.matches(name)) return Triple("", 0, true)
        if (last.matches(name)) return Triple("", -1, false)
        orders.indexOfFirst { it.matches(name) }.takeIf { it >= 0 }?.let { return Triple("", it + 1, false) }
        return Triple(name.replaceFirst(Regex("""(?i)^(?:the|a|an|one|some|ek) """), "").removeSuffix(" ko"), 0, false)
    }

    private fun shelf(said: String) =
        when (val it = said.lowercase().replace(" ", "")) {
            "kart", "card", "cut" -> "cart"
            "favourites", "favorites" -> "wishlist"
            else -> it
        }

    private fun place(name: String) = Place.entries.firstOrNull { it.words.matches(name.trim()) }

    /** Words that would spend money. Blu goes up to that page and no further. */
    private val paying = Regex("""(?i)\b(?:pay|payment|upi|place (?:the |my |an? )?order|order (?:it|this|now|karo|kar do)|buy|purchase|kharido|kharid)\b""")
    private val refusing = Regex("""(?i)\b(?:don(?:'|’)?t|do not|never|mat|nahi|nahin|nhi|cancel|not)\b""")

    /**
     * The steps for [raw]. [app] tells whether a name is an installed app, and [shop] whether the page in
     * front sells things, so that “find a mug” means the shop and not the web.
     */
    fun parse(raw: String, shop: Boolean, app: (String) -> Boolean): ClickTask? {
        val text = Devanagari.plain(raw).trim().trimEnd('.', '!', '?', '।', ',').replace(Regex("""\s+"""), " ")
        if (text.length !in 3..300 || refusing.containsMatchIn(text) || paying.containsMatchIn(text)) return null
        val parts = karke.replace(text) { it.groupValues[1] + " and " }.split(split).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.size > 8) return null
        val steps = mutableListOf<ClickTask.Step>()
        for ((i, part) in parts.withIndex()) {
            val more = clause(part, i, parts.size, steps, shop || steps.any { it is ClickTask.Search || it is ClickTask.Launch }, app) ?: return null
            steps += more
        }
        return ClickTask(steps).takeIf { it.steps.any { s -> s !is ClickTask.Launch } }
    }

    private fun clause(said: String, i: Int, all: Int, before: List<ClickTask.Step>, shop: Boolean, app: (String) -> Boolean): List<ClickTask.Step>? {
        var part = said.replaceFirst(polite, "").replace(tail, "").trim()
        var here = false
        var named = false
        ofApp.find(part)?.let { hit ->
            here = true
            part = "open " + part.substring(hit.range.last + 1).replaceFirst(Regex("""(?i)^open """), "")
            // “Is app ki settings kholo” keeps its verb at the end.
            part = part.replace(Regex("""(?i) (?:kholo|khol do|open karo|dikhao|dikha do)$"""), "")
        }
        inApp.find(part)?.let { hit ->
            here = true
            part = part.substring(0, hit.range.first)
        }
        // “Cart mein daal do isko” says what it is about last.
        part = part.replace(Regex("""(?i)^(.+ (?:do|daalo|dalo|karo|dena|hatao|kholo)) (isko|ise|isse|ye|yeh|inko)$"""), "$2 $1")
        if (part.isEmpty()) return null

        fun inside(): List<ClickTask.Step>? {
            if (checkout.matches(part)) return listOf(ClickTask.Checkout)
            (add.matchEntire(part.replace(Regex("""(?i) (?:karo|kar do|kardo|kar dena|kijiye)$"""), ""))?.let { it.groupValues[1] to it.groupValues[2] }
                ?: addHindi.matchEntire(part)?.let { (it.groupValues[1] + " " + it.groupValues[3]).trim() to it.groupValues[2] })?.let { (what, shelf) ->
                val (name, order, cheapest) = which(what)
                return listOf(ClickTask.Add(name, shelf(shelf), order, cheapest))
            }
            (remove.matchEntire(part)?.let { it.groupValues[1] to it.groupValues[2] }
                ?: removeHindi.matchEntire(part)?.let { (it.groupValues[1] + " " + it.groupValues[3]).trim() to it.groupValues[2] })?.let { (what, shelf) ->
                return listOf(ClickTask.Remove(which(what).first, shelf(shelf)))
            }
            (switch.matchEntire(part)?.groupValues?.let { g -> (g[3] + g[4]) to (g[1] + g[2] + g[5]) }
                ?: switchHindi.matchEntire(part)?.groupValues?.let { g -> g[1] to g[2] })?.let { (name, how) ->
                // Alarms and timers are things in a list and not settings.
                if (here && !Regex("""(?i)\d|\b(?:alarms?|timers?|stopwatch|recording)\b""").containsMatchIn(name)) return listOf(ClickTask.Switch(name.trim(), how.lowercase() in setOf("on", "enable", "activate", "chalu", "chaalu"), hunt = true))
            }
            val target = go.matchEntire(part)?.groupValues?.get(1) ?: goHindi.matchEntire(part)?.groupValues?.get(1)
            if (target != null) {
                val (name, order, cheapest) = which(target)
                val known = place(target)
                if (known != null && (known.plain || here || i > 0)) return listOf(ClickTask.Go(known.title, known.labels.toList()))
                if ((order != 0 || cheapest) && (shop || i > 0)) return listOf(ClickTask.Choose(order, cheapest))
                if (here && !named && name.isNotEmpty()) return listOf(ClickTask.Go(name, listOf(name)))
            }
            press.matchEntire(part)?.groupValues?.get(1)?.let { name ->
                val (exact, order, _) = which(name)
                if (exact.isNotEmpty() && !Regex("(?i)^(?:please|just|double|long|single)$").matches(exact)) return listOf(place(exact)?.let { ClickTask.Go(it.title, it.labels.toList()) } ?: ClickTask.Click(exact))
                if (order != 0) return listOf(ClickTask.Choose(order, false))
            }
            if (shop || here) (search.matchEntire(part) ?: searchHindi.matchEntire(part))?.groupValues?.get(1)?.let { what ->
                val query = what.trim().removeSuffix(" ko").trim('"', '“', '”')
                if (query.isNotEmpty() && !this_.matches(query) && place(query) == null) return listOf(ClickTask.Search(query))
            }
            return null
        }

        // An app that was named comes first: “mug on Lark Store”, “Lark Store pe mug search karo”.
        if (i == 0) {
            opening.matchEntire(part)?.let { m -> (m.groupValues[1] + m.groupValues[2]).takeIf(app)?.let { return if (all > 1) listOf(ClickTask.Launch(it)) else null } }
            onApp.matchEntire(part)?.destructured?.let { (rest, name) ->
                if (app(name)) {
                    val some = search.matchEntire(rest)?.groupValues?.get(1)
                    val steps = if (some != null) listOf(ClickTask.Search(some)) else { here = true; named = true; part = rest; inside() }
                    return steps?.let { listOf(ClickTask.Launch(name)) + it }
                }
            }
            appFirst.matchEntire(part)?.destructured?.let { (name, rest) ->
                if (app(name)) {
                    val some = searchHindi.matchEntire(rest)?.groupValues?.get(1)
                    val steps = if (some != null && place(some) == null) listOf(ClickTask.Search(some)) else { here = true; named = true; part = rest; inside() }
                    return steps?.let { listOf(ClickTask.Launch(name)) + it }
                }
            }
        }
        return inside() ?: if (i == 0) null else later(part, before)
    }

    /** Short forms that only make sense once a request has begun. */
    private fun later(part: String, before: List<ClickTask.Step>): List<ClickTask.Step>? {
        search.matchEntire(part)?.let { return listOf(ClickTask.Search(it.groupValues[1])) }
        val steps = ClickTask.parse("open x then $part", true)?.steps?.drop(1) ?: return null
        return steps.takeIf { it.isNotEmpty() && before.isNotEmpty() }
    }

    /** Names a page that is not listed above, for “go to X” when no app is called X. */
    fun go(name: String): ClickTask? {
        val bare = name.trim().replaceFirst(Regex("""(?i)^(?:the|my|your) """), "")
        if (bare.length !in 2..50 || '.' in bare || '/' in bare) return null
        val known = place(bare)
        return ClickTask(listOf(ClickTask.Go(known?.title ?: bare, known?.labels?.toList() ?: listOf(bare))))
    }

    /** “The three lines” is the button that every app names differently. */
    fun alias(name: String): Place? = place(name)?.takeIf { it == Place.MENU || it == Place.MORE }

    private val money = Regex("""(?:₹|rs\.?|inr|\$|€|£)\s?(\d{1,3}(?:,\d{2,3})+|\d{1,8})(?:\.(\d{1,2}))?""", RegexOption.IGNORE_CASE)
    private val saving = Regex("""(?i)\b(?:off|save|saved|saving|emi|coupon|cashback|cash back|month|mo|delivery|shipping|mrp|m\.r\.p|was|exchange|per|extra|bank)\b""")

    /** The price of one thing in a list, from the words on its card. Crossed-out prices come second. */
    fun price(words: List<String>): Long? =
        words.asSequence().filter { !saving.containsMatchIn(it) }.mapNotNull { money.find(it) }.firstOrNull()?.let {
            it.groupValues[1].replace(",", "").toLong() * 100 + it.groupValues[2].padEnd(2, '0').toLong()
        }

    fun priced(label: String) = money.containsMatchIn(label)

    fun shelfLabel(label: String) = Place.CART.words.matches(label.substringBefore(',').trim().replaceFirst(Regex("""(?i)^(?:my|your|go to|view) """), "").replace(Regex("""\s*\d+$"""), ""))
}
