package dev.mufasaxz.freefall

/**
 * Everyday tasks in Hindi and Hinglish: opening, searching, shopping, places nearby, alarms and switches.
 * Speech recognition writes English words in Latin letters and the rest in Devanagari, so both can be mixed.
 */
internal object HindiTasks {
    private const val END = "(?: ?(?:दो|दे|दीजिए|दीजिये|देना|do|de|dena|dijiye)|ओ|ो|इए|इये|िए|िये|ना|o|iye|ie|na)"
    private const val DO = "(?:कर|kar)$END"
    private const val AT = "(?:पर|पे|में|मे|par|pe|pr|mein|main|me)"
    private const val OF = "(?:का|की|के|ka|ki|ke)"
    private const val TO = "(?:को|ko)"
    private const val SHOW = "(?:(?:दिखा|बता|dikha|bata)$END|(?:खोल|khol)$END|(?:ओपन|open|शो|show) $DO)"
    private const val SEEK =
        "(?:(?:सर्च|फाइंड|search|find) $DO|(?:ढू[ंँ]?ढ|ढूण्ढ|खोज|dh(?:oo?|u)n?dh?|khoj)$END|(?:ढू[ंँ]?ढ|खोज|dh(?:oo?|u)n?dh?|khoj) (?:कर |kar )?(?:$END))"
    private const val PUT = "(?:(?:डाल|रख|जोड़?|daal|dal|rakh|jod)$END|(?:ऐड|एड|add) $DO)"
    private const val SET = "(?:(?:लगा|laga)$END|(?:सेट|सैट|set|चालू|स्टार्ट|शुरू|chalu|start|shuru) $DO|(?:रख|rakh)$END)"
    private const val CART = "(?:कार्ट|कार्ड|cart|card|बास्केट|basket|बैग|bag)"
    private const val NEAR = "(?:आस ?-?पास|नज़?दीक|नजदीक|पास|aa?s ?-?paa?s|nazdee?k|najdee?k|paas)"
    private const val MINE = "(?:मेरे|मेरी|मेरा|यहां|यहाँ|हमारे|mere|meri|mera|yahaa?n?|hamare)"

    private fun rule(pattern: String) = Regex("(?i)^$pattern$")

    private val stores =
        mapOf(
            "अमेज़न" to "Amazon", "अमेजन" to "Amazon", "एमेजॉन" to "Amazon", "अमेज़ॉन" to "Amazon", "फ्लिपकार्ट" to "Flipkart",
            "मिंत्रा" to "Myntra", "मीशो" to "Meesho", "यूट्यूब" to "YouTube", "यू ट्यूब" to "YouTube", "गूगल" to "Google",
            "क्रोम" to "Chrome", "प्ले स्टोर" to "Play Store", "इंस्टाग्राम" to "Instagram", "स्पॉटिफाई" to "Spotify",
        ).mapKeys { HindiRequest.flat(it.key) }
    private val latin = Regex("[A-Za-z0-9][A-Za-z0-9 .&'+-]*")

    /** An app in either script. Chats are left to the rules that look people up. */
    private fun app(said: String): String? {
        val name = stores[HindiRequest.flat(said)] ?: said.takeIf(latin::matches) ?: return null
        return name.takeIf { Apps.messenger(it) == null && !Regex("(?i)(?:contacts?|chats?|phone|screen|ghar|office)").matches(it) }
    }

    private val searchIn = rule("(.{2,20}?) $AT (.{2,90}?)(?: $TO)? $SEEK")
    private val searchThen = rule("(.{2,90})(?: $TO)? (.{2,20}?) $AT $SEEK")
    private const val THIS = "(?:इस|इसे|इसको|ये|यह|यही|वो|iss?|ise|isko|ye|yeh|yahi)"
    private val addThis =
        rule("(?:(?:भाई|यार|bhai|yaar) )?$THIS(?: (?:वाल[ाेी]|wal[aei]))?(?: (?:प्रोडक्ट|आइटम|सामान|चीज़?|product|item|saman|chee?z))?(?: $TO)? (?:$MINE |अपने |apne )?$CART $AT $PUT")
    private val addThat = rule("(.{2,80}?)(?: $TO)? (?:$MINE |अपने |apne )?$CART $AT $PUT")
    private val checkout = rule("(?:चेक ?आउट|check ?out)(?: (?:पेज|page))?(?: (?:$AT|$TO))? (?:जाओ|चलो|जाइए|चलिए|jao|chalo|jaiye|ले चलो|le chalo|$DO)")
    private val mine = rule("(?:$MINE |अपनी |अपना |अपने |apni |apna |apne )(विश ?लिस्ट|wish ?l(?:ist|ess)|कार्ट|cart|ऑर्डर्?स?|orders?) $SHOW")
    private val near = rule("(?:$MINE )?$NEAR(?: (?:$AT|$OF|वाले|वाली|wale|wali))?(?: (?:कोई|सबसे|koi|sabse))? (.{2,60}?)(?: (?:हैं?|hain?))?(?: (?:$SEEK|$SHOW|कहां हैं?|कहाँ हैं?|kahaa?n? hain?))")
    private val nearLast = rule("(.{2,60}?) (?:$MINE )$NEAR(?: $AT)? (?:$SEEK|$SHOW)")
    private val nearest = rule("(?:सबसे |sabse )?(?:नज़?दीकी|nazdee?ki|najdee?ki|paas wal[aei]|पास वाल[ाेी]) (.{2,60}?) (?:$SEEK|$SHOW|कहां है|कहाँ है|kahaa?n? hai)")

    /** “The cheapest one” points at a result, and a second verb means a second step. Neither is the name of a thing. */
    private val notThing =
        Regex(
            "(?i)(?:^| )(?:सबसे|सस्त[ाीे]|महंग[ाीे]|वाल[ाीे]|पहल[ाीे]|दूसर[ाीे]|तीसर[ाीे]|sabse|sast[aie]|mehe?ng[aie]|wal[aie]|pehl[aie]|pahl[aie]|dusr[aie]|doosr[aie]|teesr[aie]|" +
                "करो|करके|कर के|खोलो|खोलकर|खोल के|ढू[ंँ]?ढो|ढू[ंँ]?ढकर|दिखाओ|भेजो|जाओ|जाकर|karo|karke|kar ke|kholo|kholkar|khol ke|dh(?:oo?|u)n?dh?o|dikhao|bhejo|jao|jaa?kar)(?: |$)"
        )

    private val pointing = Regex("(?i)^(?:(?:भाई|यार|bhai|yaar) )?$THIS(?: |$)")

    private fun thing(said: String) = said.trim(' ', ',').takeIf { it.isNotEmpty() && !notThing.containsMatchIn(it) && !pointing.containsMatchIn(it) }

    private val switches =
        listOf(
            Regex("(?i)वा[ईइ] ?-?फ़?ा[ईइ]|wi-?fi") to "wifi", Regex("(?i)ब्लू ?टूथ|blue ?tooth") to "bluetooth",
            Regex("(?i)(?:मोबाइल )?(?:डेटा|डाटा|इंटरनेट)|(?:mobile )?(?:data|internet)") to "mobile data",
            Regex("(?i)हॉट ?स्पॉट|hot ?spot") to "hotspot", Regex("(?i)(?:एयरप्लेन|फ्लाइट) मोड|(?:airplane|flight) mode") to "airplane mode",
        )
    private val turn = rule("(.{2,20}?)(?: $TO)? (?:(चालू|ऑन|chalu|on)|(बंद|ऑफ़?|band|off)) $DO")

    private val opening = rule("(.{2,40}?)(?: (?:ऐप|एप|app))?(?: $TO)? (?:खोल$END|(?:ओपन|open) $DO|khol$END)")

    private val numbers =
        listOf(
            "एक|ek", "दो|do", "तीन|teen|tin", "चार|chaa?r", "पांच|पाँच|paa?nch", "छह|छः|छ|छे|chh?eh?|chhah?", "सात|saat", "आठ|aath|ath",
            "नौ|nau", "दस|das", "ग्यारह|gyaa?rah?", "बारह|baa?rah?",
        ).map { Regex("(?i)$it") }
    private val more = mapOf("पंद्रह" to 15, "पन्द्रह" to 15, "pandrah" to 15, "बीस" to 20, "bees" to 20, "पच्चीस" to 25, "pachis" to 25, "तीस" to 30, "tees" to 30, "पैंतालीस" to 45, "paintalis" to 45, "साठ" to 60)

    private fun number(said: String): Int? =
        said.toIntOrNull() ?: numbers.indexOfFirst { it.matches(said) }.takeIf { it >= 0 }?.plus(1) ?: more[said.lowercase()]

    private const val DAY = "(?:(आज|कल|aaj|kal) )?"
    private const val PART = "(?:(सुबह|सवेरे|दोपहर|शाम|रात|subah|savere|dopahar|dopehar|shaa?m|raa?t) (?:$TO |$OF |में )?)?"
    private const val BELL = "(?:अलार्म|अलाम|अलाभ|लाभ|alarm)"
    private val alarm =
        rule("(?:$BELL )?$DAY$PART(?:(साढ़े|साढे|सवा|पौने|saa?dhe|sava|paune) )?([0-9]{1,2}(?:[:.][0-9]{2})?|डेढ़|ढाई|dedh|dhai|[^ 0-9]{1,8})(?: ?(?:बजे|बजकर|baje|bajkar)(?: ([^ ]{1,9}) (?:मिनट|minute)(?: $AT)?)?)(?: $OF(?: (?:लिए|liye))?)?(?: $BELL)? (?:$SET|जगा $END|जगा$END|jaga ?$END|उठा$END|utha$END)")
    private val timer = rule("([^ ]{1,9}) (मिनट|घंटे|घंटा|सेकंड|minutes?|ghan?te|ghan?ta|hours?|seconds?) (?:$OF )?(?:टाइमर|timer) $SET")

    private fun time(day: String, part: String, shift: String, said: String, minutes: String): String? {
        var hour: Int
        var minute = 0
        when (said.lowercase()) {
            "डेढ़", "dedh" -> { hour = 1; minute = 30 }
            "ढाई", "dhai" -> { hour = 2; minute = 30 }
            else -> {
                val clock = said.split(':', '.')
                hour = number(clock[0]) ?: return null
                minute = clock.getOrNull(1)?.toInt() ?: 0
            }
        }
        if (minutes.isNotEmpty()) minute = number(minutes) ?: return null
        when (shift.lowercase().take(3)) {
            "सा", "साढ", "sad", "saa" -> minute = 30
            "सवा", "sav" -> minute = 15
            "पौन", "pau" -> { hour -= 1; minute = 45 }
        }
        if (hour == 0) hour = 12
        if (hour !in 1..12 || minute !in 0..59) return if (hour in 13..23 && minute in 0..59) at(hour, minute, "", day) else null
        val half = when {
            Regex("(?i)सुबह|सवेरे|subah|savere").matches(part) -> "am"
            Regex("(?i)दोपहर|dopa?e?har").matches(part) -> if (hour == 11) "am" else "pm"
            Regex("(?i)शाम|shaa?m").matches(part) -> "pm"
            Regex("(?i)रात|raa?t").matches(part) -> if (hour == 12 || hour <= 4) "am" else "pm"
            else -> ""
        }
        return at(hour, minute, half, day)
    }

    private fun at(hour: Int, minute: Int, half: String, day: String) =
        "set an alarm for $hour:${"%02d".format(minute)}" + (if (half.isEmpty()) "" else " $half") + if (Regex("(?i)कल|kal").matches(day)) " tomorrow" else ""

    /** [text] is already without the name, politeness and the full stop. Nothing here was forbidden or cancelled. */
    fun parse(text: String): String? {
        alarm.matchEntire(text)?.groupValues?.let { return time(day = it[1], part = it[2], shift = it[3], said = it[4], minutes = it[5]) }
        timer.matchEntire(text)?.groupValues?.let { (_, count, unit) ->
            val n = number(count) ?: return null
            val name = when { unit.startsWith("मि") || unit.startsWith("m", true) -> "minute"; unit.startsWith("से") || unit.startsWith("s", true) -> "second"; else -> "hour" }
            return "set a timer for $n $name${if (n == 1) "" else "s"}"
        }
        turn.matchEntire(text)?.groupValues?.let { (_, what, on) ->
            switches.firstOrNull { it.first.matches(what) }?.let { return "turn ${if (on.isEmpty()) "off" else "on"} ${it.second}" }
        }
        if (addThis.matches(text)) return "add this to my cart"
        if (checkout.matches(text)) return "go to checkout"
        mine.matchEntire(text)?.groupValues?.get(1)?.lowercase()?.let {
            return when { it.startsWith("w") || it.startsWith("व") -> "open my wishlist"; it.startsWith("c") || it.startsWith("क") -> "open my cart"; else -> "open my orders" }
        }
        // “Near me” before the search rules, because “मेरे आसपास में” looks like the name of an app.
        for (rule in listOf(nearest, near, nearLast)) {
            val what = rule.matchEntire(text)?.groupValues?.get(1)?.trim(' ', ',') ?: continue
            if (thing(what) != null && !Regex("(?i).*(?:$TO|भेज|bhej|message|मैसेज).*").matches(what)) return "find $what near me"
        }
        searchIn.matchEntire(text)?.groupValues?.let { (_, where, what) -> app(where)?.let { return thing(what)?.let { w -> "search for $w on $it" } } }
        searchThen.matchEntire(text)?.groupValues?.let { (_, what, where) ->
            app(where)?.let { return thing(what)?.let { w -> "search for $w on $it" } }
        }
        addThat.matchEntire(text)?.groupValues?.get(1)?.let { return thing(it)?.let { w -> "add $w to my cart" } }
        opening.matchEntire(text)?.groupValues?.get(1)?.let { name ->
            // An English name in a Hindi sentence is an app or a page. Hindi words may be a door or a shop.
            val mixed = text.any { it in '\u0900'..'\u097f' }
            val known = HindiRequest.app(name)
            if (known != null) return "open $known"
            if (thing(name) != null && latin.matches(name) && (mixed || Regex("(?i).*\\b(?:settings?|store|calculator|camera|calendar|gallery|files|maps)").matches(name)) && !Regex("(?i).*\\b(?:$AT|link|photo|video|file|message|chat)\\b.*").matches(name)) return "open $name"
        }
        return null
    }
}
