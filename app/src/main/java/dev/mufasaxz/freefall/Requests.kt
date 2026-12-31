package dev.mufasaxz.freefall

import java.text.Normalizer

data class Launcher(val pkg: String, val label: String, val activity: String = "")

object Apps {
    const val INSTAGRAM = "com.instagram.android"
    const val YOUTUBE = "com.google.android.youtube"
    const val TG = "org.telegram.messenger"
    const val WA = "com.whatsapp"
    const val BUSINESS = "com.whatsapp.w4b"

    fun key(name: String) =
        Normalizer.normalize(name, Normalizer.Form.NFKD).lowercase().filter { it.isLetterOrDigit() }

    private val aliases =
        mapOf(
            "yt" to "youtube",
            "youtub" to "youtube",
            "whatsup" to "whatsapp",
            "whats" to "whatsapp",
            "whatsap" to "whatsapp",
            "whatapp" to "whatsapp",
            "wa" to "whatsapp",
            "wp" to "whatsapp",
            "tg" to "telegram",
            "tellagram" to "telegram",
            "telegrahm" to "telegram",
            "tellygram" to "telegram",
            "telagram" to "telegram",
            "telegrame" to "telegram",
            "whatsappe" to "whatsapp",
            "whatsaap" to "whatsapp",
            "googlemaps" to "maps",
            "googlegallery" to "gallery",
            "gallary" to "gallery",
            "galkery" to "gallery",
            "galary" to "gallery",
            "galleri" to "gallery",
            "mygallery" to "gallery",
            "thegallery" to "gallery",
            "gellery" to "gallery",
            "photoalbum" to "gallery",
            "photogallery" to "gallery",
            "albums" to "gallery",
            "tele" to "telegram",
            "instaapp" to "instagram",
            "playstor" to "googleplaystore",
            "playstorr" to "googleplaystore",
            "googleplay" to "googleplaystore",
            "googlephotos" to "photos",
            "youtoob" to "youtube",
            "insta" to "instagram",
            "ig" to "instagram",
            "phonepay" to "phonepe",
            "phonep" to "phonepe",
            "terminus" to "termius",
            "termus" to "termius",
            "termious" to "termius",
            "googlemail" to "gmail",
            "gpay" to "googlepay",
            "filemanager" to "files",
            "myfiles" to "files",
            "dolby" to "dolbyatmos",
            "dolbyatmosapp" to "dolbyatmos",
            "dolbyatmosapplication" to "dolbyatmos",
            "dolbyatmostm" to "dolbyatmos",
            "dolbyatmus" to "dolbyatmos",
            "dolbyatmoss" to "dolbyatmos",
            "fileexplorer" to "files",
            "googlefiles" to "files",
            "filesbygoogle" to "files",
            "fikes" to "files",
            "playstore" to "googleplaystore",
            "twitter" to "x",
            "fb" to "facebook",
            "googlemessages" to "messages",
            "facebookmessenger" to "messenger",
            "msteams" to "teams",
            "microsoftteams" to "teams",
        )
    private val packages =
        SocialApps.packages +
            mapOf(
                "youtube" to YOUTUBE,
                "telegram" to TG,
                "whatsapp" to WA,
                "whatsappbusiness" to BUSINESS,
                "gmail" to "com.google.android.gm",
                "playstore" to "com.android.vending",
                "googleplaystore" to "com.android.vending",
                "maps" to "com.google.android.apps.maps",
                "files" to "com.google.android.apps.nbu.files",
                "photos" to "com.google.android.apps.photos",
                "phonepe" to "com.phonepe.app",
                "instagram" to "com.instagram.android",
                "amazon" to Shop.AMAZON.pkg,
                "amazonindia" to Shop.AMAZON.pkg,
                "flipkart" to Shop.FLIPKART.pkg,
                "myntra" to Shop.MYNTRA.pkg,
                "meesho" to Shop.MEESHO.pkg,
            )

    private val digits =
        listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine").withIndex().associate { it.value to it.index + 1 }
    private val lastNumber = Regex("(?i) (${digits.keys.joinToString("|")})$")

    fun canonical(raw: String): String {
        val name = key(raw)
        return aliases[name] ?: name
    }

    private val galleries =
        listOf(
            "com.sec.android.gallery3d",
            "com.miui.gallery",
            "com.oneplus.gallery",
            "com.coloros.gallery3d",
            "com.oplus.gallery",
            "com.oppo.gallery3d",
            "com.vivo.gallery",
            "com.android.gallery3d",
            "com.android.gallery",
            "com.huawei.photos",
            "com.google.android.apps.photosgo",
            "com.google.android.apps.photos",
        )

    private val managers =
        listOf(
            "com.google.android.apps.nbu.files",
            "com.sec.android.app.myfiles",
            "com.mi.android.globalFileexplorer",
            "com.android.fileexplorer",
            "com.oneplus.filemanager",
            "com.coloros.filemanager",
            "com.oplus.filemanager",
            "com.huawei.hidisk",
            "com.vivo.filemanager",
            "com.google.android.documentsui",
            "com.android.documentsui",
        )
    private val audioPanels =
        listOf(
            "com.dolby.daxappui",
            "com.dolby.dax2appUI",
            "com.dolby.dax3appUI",
            "com.dolby.ds1appUI",
            "com.motorola.dolby.dolbyui",
        )

    internal fun dolbyCommand(text: String): Boolean {
        val words =
            Commands.clean(text).removePrefix("open ").removePrefix("the ").trimEnd('!', '?', '.')
        return canonical(words) == "dolbyatmos"
    }

    internal fun packageFor(name: String) = packages[canonical(name)]

    internal fun launchCandidates(name: String): List<String> =
        when (canonical(name)) {
            "gallery" -> galleries
            "photos" -> galleries.reversed()
            "files" -> managers
            "dolbyatmos" -> audioPanels
            else -> listOfNotNull(packageFor(name))
        }

    fun matches(
        name: String,
        choices: List<Launcher>,
        approximate: Boolean = true,
    ): List<Launcher> {
        val spoken =
            name.trim().replace(Regex("(?i) (?:please|for me)$"), "").replace(Regex("(?i) dot (?=\\w{2,4}$)"), ".").let { said ->
                // “The Chrome browser” and “Amazon shopping”, unless an app really has that name.
                val short = said.replace(Regex("(?i)^the | (?:browser|shopping|website|mobile app)$"), "")
                if (short.length >= 2 && choices.none { key(it.label) == key(said) }) short else said
            }
        val raw =
            if (key(spoken) == "whatsapp") "whatsapp"
            else key(spoken.replace(Regex("(?i) (?:app|application)$"), ""))
        if (raw.isEmpty()) return emptyList()
        // “Chess three” is how “Chess 3” is said.
        val counted = key(spoken.replace(lastNumber) { " " + digits.getValue(it.groupValues[1].lowercase()) })
        val q = if (raw == "whats" && choices.none { it.pkg == WA }) raw else canonical(raw)
        val sound = if (Devanagari.has(spoken) || approximate && q.length >= 6) Sounds.key(spoken) else ""
        val scored =
            choices.mapNotNull {
                val label = key(it.label)
                val score =
                    when {
                        spoken.contains('.') && spoken.equals(it.pkg, true) -> 120
                        packages[q] == it.pkg -> 110
                        raw == label || counted == label -> 105
                        q == label -> 100
                        q == "files" && (it.pkg in managers || canonical(label) == q) -> 97
                        q == "dolbyatmos" && (it.pkg in audioPanels || canonical(label) == q) -> 97
                        q in setOf("gallery", "photos") && it.pkg in galleries -> 97
                        q in setOf("gallery", "photos") &&
                            label in
                                setOf(
                                    "albums",
                                    "gallery",
                                    "galleria",
                                    "pictures",
                                    "photos",
                                    "galerie",
                                    "gallerygo",
                                    "googlephotos",
                                    "gallery3d",
                                ) -> 96
                        // Hindi letters spell the same name, so this is no guess.
                        sound.length >= 2 && Devanagari.has(spoken) && Sounds.key(it.label) == sound -> 95
                        !approximate || q.length < 4 || label.length < 4 -> return@mapNotNull null
                        label.startsWith(q) || it.label.split(' ').any { part -> key(part) == q } ->
                            90
                        else ->
                            similarity(q, label).takeIf { it >= 80 }?.minus(12)
                                ?: 80.takeIf { _ -> sound.length >= 4 && Sounds.key(it.label) == sound }
                                ?: return@mapNotNull null
                    }
                it to score
            }
        if (
            q in setOf("gallery", "photos", "files", "dolbyatmos") &&
                scored.isNotEmpty() &&
                scored.maxOf { it.second } == 97
        ) {
            val best = launchCandidates(q).firstOrNull { pkg -> scored.any { it.first.pkg == pkg } }
            if (best != null) return listOf(scored.first { it.first.pkg == best }.first)
        }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored
            .filter { it.second == best || best < 90 && it.second >= best - 4 }
            .map { it.first }
            .distinctBy { it.pkg }
    }

    // A swapped adjacent pair counts as one edit. Compare only bounded names, never whole requests.
    internal fun similarity(first: String, second: String): Int {
        val a = key(first)
        val b = key(second)
        val size = maxOf(a.length, b.length)
        if (size !in 1..80) return 0
        if (a == b) return 100
        if (minOf(a.length, b.length) < 4 || kotlin.math.abs(a.length - b.length) * 5 > size)
            return 0
        var previous = IntArray(b.length + 1) { it }
        var older = previous
        for (i in a.indices) {
            val row = IntArray(b.length + 1)
            row[0] = i + 1
            for (j in b.indices) {
                row[j + 1] =
                    minOf(row[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
                if (i > 0 && j > 0 && a[i] == b[j - 1] && a[i - 1] == b[j])
                    row[j + 1] = minOf(row[j + 1], older[j - 1] + 1)
            }
            older = previous
            previous = row
        }
        return (size - previous.last()) * 100 / size
    }

    internal fun messenger(label: String): String? {
        val name = canonical(label)
        if (name != "messages")
            SocialApps.packages[name]?.let {
                return it
            }
        return when (name) {
            "telegram",
            "tellagram",
            "teligram" -> TG
            "whatsapp",
            "whatsup",
            "whatsaap" -> WA
            "whatsappbusiness" -> BUSINESS
            else ->
                listOf("telegram" to TG, "whatsapp" to WA)
                    .singleOrNull { similarity(name, it.first) >= 80 }
                    ?.second
        }
    }
}

sealed interface Request {
    data class Chat(
        val pkg: String,
        val recipient: String,
        val body: String = "",
        val send: Boolean = false,
        val readLatest: Boolean = false,
    ) : Request

    data class Youtube(
        val query: String,
        val channel: String? = null,
        val videos: Boolean = false,
        val play: Boolean = false,
    ) : Request

    data class Photo(val share: Boolean) : Request

    data object QuickFile : Request
}

object Requests {
    private val placed = Regex("""(?i)^(.+?)(?: ko)? (?:on|in|from|par|pe|pr|mein|पर|में) (?:the )?([^ ].{1,38}?)(?: app)?$""")
    private val placedLast = Regex("""(?i)^(.+?) (?:ko|को) (.{2,38}?) (?:par|pe|pr|mein|पर|में)$""")
    private val placedFirst = Regex("""(?i)^(.{2,38}?) (?:par|pe|pr|mein|पर|में) (.+?)(?: ko| को)?$""")

    /** “Nova Lane on Sparkgram” is a name and the app to look in. */
    internal fun onApp(text: String): Pair<String, String?> {
        placedLast.matchEntire(text.trim())?.let { return it.groupValues[1] to it.groupValues[2] }
        placed.matchEntire(text.trim())?.let {
            if (!Regex("(?i) (?:par|pe|pr|mein|पर|में) ").containsMatchIn(text)) return it.groupValues[1] to it.groupValues[2]
        }
        placedFirst.matchEntire(text.trim())?.let { return it.groupValues[2] to it.groupValues[1] }
        return text to null
    }

    internal const val mobileMessenger =
        """(?:what['’]?s ?(?:app|aap|up)(?: business)?|whatapp|whats|wa|w ?p|tele ?gram|tell a gram|telly ?gram|tela ?gram|tg)"""
    private const val chatApp = """(?:$mobileMessenger|${SocialApps.names})"""
    private const val join = """(?:and then|and|then)"""
    private const val appJoin = """(?:$join|n|&)"""
    private const val appStart = """(?:open |in |on |using )?"""
    private const val appEnd = """(?: app)?(?: *[,.:;] *| )(?:$appJoin )?"""
    private const val chatVerb =
        """(?:send|post|write|type|draft|message|msg|open|find|search|go to|text)"""
    private val messengerHead = Regex("""(?i)^$appStart($chatApp|[a-z]{5,15})$appEnd(.+)$""")
    private val messageWords = Regex("""(?i)\b(?:send|post|write|type|draft|message|msg|text)\b""")

    private fun head(s: String): Pair<String, String>? {
        val m = messengerHead.matchEntire(s)?.groupValues ?: return null
        val pkg = Apps.messenger(m[1]) ?: return null
        val rest =
            m[2].replaceFirst(
                Regex("""(?i)^(?:ssnd|snd) (?=(?:a )?(?:msg|message|text)\b)"""),
                "send ",
            )
        if (
            !Regex("""(?i)$chatApp""").matches(m[1]) &&
                !Regex("""(?i)^$chatVerb\b""").containsMatchIn(rest)
        )
            return null
        return pkg to rest
    }

    // A partial dictation is not a launcher label.
    internal fun unfinishedChat(s: String): String? {
        val (pkg, action) = head(s.trim()) ?: return null
        if (!messageWords.containsMatchIn(action)) return null
        return when (pkg) {
            Apps.TG -> "Telegram"
            Apps.WA -> "WhatsApp"
            Apps.BUSINESS -> "WhatsApp Business"
            else -> null
        }
    }

    private const val yt = """(?:you ?tube|y ?t)"""
    private const val quick = """(?:via|using|through|with|by|on) quick ?share"""

    private fun match(pattern: String, text: String) =
        Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(text)?.groupValues

    // Support a second spoken command after opening a messenger. Require an
    // explicit chat noun to keep a request such as "open Maps" unambiguous.
    fun inMessenger(text: String, pkg: String?): Request.Chat? {
        val app =
            when (pkg) {
                Apps.TG -> "Telegram"
                Apps.WA -> "WhatsApp"
                Apps.BUSINESS -> "WhatsApp Business"
                else ->
                    SocialApps.packages.entries
                        .singleOrNull { it.value == pkg && pkg in SocialApps.chats }
                        ?.key ?: return null
            }
        if (
            !Regex(
                    """(?i)^(?:open|find|search for|go to) (?:.{0,64} )?(?:group|grp|channel|chat)\b"""
                )
                .containsMatchIn(text)
        )
            return null
        return parse("$app $text") as? Request.Chat
    }

    private val lookedUp = Regex("""(?i)\b(?:search|find|look up|look for)\b""")
    private val pronoun =
        Regex("""(?i) (?:to|for) (?:him|her|them|it|this (?:person|user|contact)|that (?:person|user|contact)|the same (?:person|user))[.!]*$""")
    private val pointed =
        Regex("""(?i)^(?:(?:this|that|the|a|my) )?(?:user ?name|user|profile|person|contact|friend|id|handle)(?: (?:named|called|with (?:the )?name))? (?=\S)""")
    private val opening = Regex("""(?i)^(?:app )?(?:kholo|kholkar|khol kar|khol ke|open karo|open karke)(?:,? (?:aur|phir|and))? (?=\S)""")
    private val theirs = Regex("""(?i)^(?:(?:my |the )?(?:chat|chats|conversation|dm|messages) )?with (?=\S)""")
    private val personFirst =
        Regex("""(?i)^(?:message|msg|text|dm|ping) (.{1,48}?) (?:on|in|via|using) ($chatApp)(?: app)?(?:[,:]| saying| that|) (.{1,480})$""")

    /** In “search X and send hi to him”, the pronoun points at X and is not part of the text. */
    fun parse(raw: String): Request? = if (forbids(raw)) null else person(raw, true) ?: parseSaid(lookedFor(raw)) ?: person(raw)

    private const val LOOK = """(?:(?:search|sarch|find|look ?up|सर्च|फाइंड)(?: ?(?:kar|kr|कर)(?: ?(?:ke|kar|na|o|lo|do|के|ना|ो|लो|दो))?)|(?:dh(?:oo?|u)n?dh?|khoj|ढूंढ|ढूँढ|ढूंड|खोज)(?: ?(?:kar|kr|कर)(?: ?(?:ke|के))?|o|na|lo| lo| do|ो|ना| लो| दो| के|ke)?)"""
    private val lookFirst =
        Regex("""(?i) (?:(?:ko|ka (?:naam|contact)|ka|को|का नाम|का) )?$LOOK,?(?: (?:aur|phir|fir|and|then|और|फिर))?(?: (?:usko|use|usse|unko|unhe|isko|उसको|उसे|उनको|उन्हें))? (?=\S.* (?:bhej|likh|bol|keh|kah|send|भेज|लिख|बोल|कह|सेंड))""")

    /** In “search karke … bhejo”, looking for the person is a step and not part of the text. */
    private fun lookedFor(raw: String) = if (lookFirst.containsMatchIn(raw)) raw.replaceFirst(lookFirst, " ko ") else raw

    private const val SAY = """(?:,? (?:and then|then|and|to)|,) (?:(?:send|text|message|msg|say|tell|write|ask)(?: (?:to )?(?:him|her|them|it))?(?: (?:a |the )?message)?(?: (?:that|saying))?) (.{1,480})"""
    private const val WHO = """(?:the )?(?:(?:contact|person|name|chat|conversation|friend)(?: (?:of|with|named|called|for))? )?(.{2,48}?)(?:(?:['’]s| ki| ka| की| का)? (?:chat|contacts?|conversation|dm|inbox|name))?"""
    private const val SEEK = """(?:search(?: for)?|find|look ?(?:up|for)|open|go to|show(?: me)?)"""
    private val findInApp = Regex("""(?i)^(?:please )?$SEEK $WHO (?:on|in|from|inside|using) (?:my )?($chatApp)(?: app)?(?: contacts?(?: list)?| search| chats)?(?:$SAY)?$""")
    private val appThenFind = Regex("""(?i)^(?:please )?(?:open|launch|go to|on|in) ($chatApp)(?: app)?,? (?:and then |then |and |to )?$SEEK $WHO(?:$SAY)?$""")
    private const val INSIDE = """(?:pe|par|pr|mein|main|me|में|मे|पर|पे|kholo|kholkar|khol ke|open karo|open karke|खोलो|खोलकर)"""
    private val hindiFind = Regex("""(?i)^($chatApp|व्हाट्सएप|व्हाट्सऐप|वॉट्सऐप|टेलीग्राम) $INSIDE(?:,? (?:aur|phir|और|फिर))? (.{2,48}?)(?: (?:ko|को) $LOOK| (?:ka|ko|का|को) (?:contact|कॉन्टैक्ट) $LOOK| (?:ki|ka|की|का) (?:chat|chaat|चैट) (?:khol\w*|open kar\w*|खोल\S*|ओपन कर\S*))$""")
    private val hindiNameFirst = Regex("""(?i)^(.{2,48}?) (?:ko|को) ($chatApp|व्हाट्सएप|व्हाट्सऐप|वॉट्सऐप|टेलीग्राम) $INSIDE $LOOK$""")
    private const val HINDI_APP = """($chatApp|व्हाट्स ?[एऐ]प|वॉट्स ?[एऐ]प|वाट्स ?[एऐ]प|टेलीग्राम) (?:pe|par|pr|mein|main|me|में|मे|पर|पे)"""
    private const val GIVE = """(?: ?(?:dijiye|dena|do|de|iye|ie|na|o|दीजिए|दीजिये|देना|दो|दे|िए|िये|ना|ो|ओ))?"""
    private const val WRITE = """(?:(?:ek |एक )?(?:message|msg|text|मैसेज|मेसेज|संदेश|टेक्स्ट) (?:(?:bhej|likh|भेज|लिख)$GIVE|(?:kar|कर)$GIVE)|(?:bhej|likh|bol|bata|keh|kah|भेज|लिख|बोल|बता|कह)$GIVE)"""
    /** “Mira को WhatsApp पर मैसेज भेजो कि …”: the person, the app and the words, in the order Hindi puts them. */
    private val hindiSays =
        listOf(
            Regex("""(?i)^(?<to>.{2,48}?) (?:ko|को) $HINDI_APP $WRITE(?:,? (?:ki|ke|कि|की)|[:,]) (?<body>.{1,480})$""") to 2,
            Regex("""(?i)^$HINDI_APP (?<to>.{2,48}?) (?:ko|को) $WRITE(?:,? (?:ki|ke|कि|की)|[:,]) (?<body>.{1,480})$""") to 1,
            Regex("""(?i)^(?<to>.{2,48}?) (?:ko|को) $HINDI_APP (?<body>.{1,480}?) (?:(?:bhej|likh|भेज|लिख)$GIVE)$""") to 2,
        )
    private val everyone = Regex("""(?i)आस ?-?पास|aa?s ?-?paa?s|(?:^| )(?:सभी|सारे|सब|उन|sabhi|saa?re|sab|un)(?: |$)""")
    private val thing = Regex("""(?i)^(?:(?:ek|ye|yeh|meri|mera|apni|एक|ये|यह|मेरी|मेरा|अपनी|इस|is) )*(?:photo|video|pic|picture|selfie|location|file|document|message|msg|link|screenshot|contact|फोटो|फ़ोटो|वीडियो|लोकेशन|फाइल|मैसेज|लिंक|स्क्रीनशॉट|नंबर|number)(?: .{0,8})?$""")

    /** “मैसेज मत भेजो” forbids it. Only the order itself counts, not the words of a message after “कि”. */
    private val forbidden =
        Regex("""(?i)(?:^| )(?:मत|नहीं|नही|ना|न|mat|nahi|nahin|nhi|na) (?:(?:भेज|लिख|बोल|बता|कह|कर|bhej|likh|bol|bata|keh|kah|kar)$GIVE)(?: (?:है|hai))?$""")

    private fun forbids(raw: String) =
        forbidden.containsMatchIn(raw.trim().trimEnd('.', '!', '?', '।').split(Regex("""(?i),? (?:कि|ki) """), 2).first().trim())

    private fun hindiMessage(text: String): Request.Chat? {
        for ((rule, app) in hindiSays) {
            val said = rule.matchEntire(text) ?: continue
            val to = said.groups["to"]?.value.orEmpty()
            val body = said.groups["body"]?.value?.trim().orEmpty()
            val name = said.groupValues[app]
            val pkg = Apps.messenger(if (name.any { it > '\u0900' }) (if (name.startsWith("ट")) "telegram" else "whatsapp") else name)?.takeIf { it in SocialApps.chats } ?: continue
            if (everyone.containsMatchIn(to) || thing.matches(body) || !validRecipient(to) || notPerson.containsMatchIn(to) || to.split(' ').size > 4) return null
            return Request.Chat(pkg, cleanRecipient(to), body, true)
        }
        return null
    }

    private val communities = listOf("slack", "discord", "teams", "googlechat", "element", "threema").mapNotNull { SocialApps.packages[it] }
    private val notPerson = Regex("""(?i)\b(?:messages?|photos?|videos?|links?|docs?|documents?|files?|about|settings?|status|updates?|groups?|channels?|communit(?:y|ies)|chats?|calls?|search|unread|archived|starred|for|and|then|backup|privacy|account|wallpaper|theme|notifications?|stickers?|polls?)\b""")

    /** “Search Mira in WhatsApp” and “open Mira’s chat”: somebody from the contacts, sometimes with words for them. */
    private fun person(raw: String, hindi: Boolean = false): Request.Chat? {
        val text = raw.trim().trimEnd('.', '!', '?', '।').replace(Regex("""\s+"""), " ")
        if (hindi) hindiMessage(raw.trim().trimEnd('।').replace(Regex("""\s+"""), " "))?.let { return it }
        val (app, name, body) =
            if (!hindi)
                findInApp.matchEntire(text)?.groupValues?.let { Triple(it[2], it[1], it[3]) }
                    ?: appThenFind.matchEntire(text)?.groupValues?.let { Triple(it[1], it[2], it[3]) }
                    ?: return null
            else hindiFind.matchEntire(text)?.groupValues?.let { Triple(it[1], it[2], "") }
                ?: hindiNameFirst.matchEntire(text)?.groupValues?.let { Triple(it[2], it[1], "") }
                ?: return null
        val pkg = Apps.messenger(if (app.any { it > '\u0900' }) (if (app.startsWith("ट")) "telegram" else "whatsapp") else app)?.takeIf { it in SocialApps.chats } ?: return null
        // Teams and communities are searched for what was said there, unless a chat is asked for.
        if (pkg in communities && body.isBlank() && !Regex("""(?i)\b(?:chat|contacts?|conversation|dm|inbox)\b|चैट""").containsMatchIn(text)) return null
        val to = cleanRecipient(name).takeIf { validRecipient(it) && !notPerson.containsMatchIn(it) && it.split(' ').size <= 4 } ?: return null
        return Request.Chat(pkg, to, body.trim(), body.isNotBlank())
    }

    private fun parseSaid(raw: String): Request? {
        // “Tell me what is new on WhatsApp” wants an answer, not a message to somebody called Me.
        asking.find(raw.trim())?.let { if (Names.nobody(raw.trim().substring(it.range.last + 1))) return null }
        personFirst.matchEntire(raw.trim())?.groupValues?.let { (_, to, app, body) ->
            val pkg = Apps.messenger(app)
            if (pkg != null && !Regex("""(?i)\b(?:and|then)\b""").containsMatchIn(to))
                return Request.Chat(pkg, to.trim(), body.trim(), true)
        }
        match("""(?:please )?send (?:a |an )?($chatApp) (?:message|msg|text) to (.{1,560})""", raw)?.let { m ->
            val pkg = Apps.messenger(m[1])
            val parts = Names.andWords(m[2])
            if (pkg != null && parts != null && !Regex("""(?i)\b(?:saying|that says)\b""").containsMatchIn(m[2]))
                return Request.Chat(pkg, parts.first, parts.second, true)
        }
        match("""(?:please )?(?:ask|tell) (.{1,520}?) (?:on|in|via|using) ($chatApp)(?: app)?""", raw)?.let { m ->
            val pkg = Apps.messenger(m[2])
            val parts = Names.andWords(m[1])
            if (pkg != null && parts != null) return Request.Chat(pkg, parts.first, parts.second, true)
        }
        val found = parseRequest(raw)
        val chat =
            if (found == null || found is Request.Chat && !found.send && !found.readLatest && spoken.containsMatchIn(raw))
                MessageOrder.parse(raw)?.let { sorted(it) } ?: found
            else found
        if (chat !is Request.Chat) return chat
        if (chat.body.isBlank() && !chat.readLatest && texting.containsMatchIn(raw))
            Names.andWords(chat.recipient)?.let { (to, body) -> return Request.Chat(chat.pkg, to, body, true) }
        val named = Regex("""(?i)(?:['’]s| ki| ka)?(?: (?:whats ?app|telegram))? (?:contacts?|chat|conversation|dm|inbox)$""")
        val owned = Regex("""(?i)['’]s (?:chat|contacts?|conversation|dm|inbox)\b""").containsMatchIn(raw)
        val to =
            chat.recipient.replaceFirst(named, "").let { if (Regex("""(?i) (?:ki|ka) chat\b""").containsMatchIn(raw)) it.replaceFirst(Regex("""(?i) (?:ki|ka)$"""), "") else it }.let { if (owned) it.replaceFirst(Regex("""['’]s$"""), "") else it }.replaceFirst(opening, "").replaceFirst(pointed, "").replaceFirst(theirs, "").ifBlank { chat.recipient }
        val body =
            if (lookedUp.containsMatchIn(raw.substringBefore(chat.body.ifEmpty { "\u0000" })))
                chat.body.replace(pronoun, "").trim()
            else chat.body
        return chat.copy(recipient = to, body = body)
    }

    /**
     * “Send hi to Mira and send hello to Ravi on WhatsApp” is two messages, not one long one.
     * Every part has to name somebody, so “send I’ll come and tell them to Mira” stays whole.
     */
    fun several(raw: String): List<Request.Chat>? {
        val app =
            Regex("""(?i)\b(?:on|in|via|using|open) ($chatApp)\b""").findAll(raw).map { it.groupValues[1] }
                .distinctBy { it.lowercase() }.toList().singleOrNull() ?: return null
        val parts =
            raw.trim().trimEnd('.', '!')
                .replaceFirst(Regex("""(?i)^(?:please )?open $app(?: app)?,? (?:and then|then|and) """), "")
                .split(Regex("""(?i)(?:,? and (?:then |also )?|,? then |, )(?=(?:send|text|message|msg|tell|wish|say)\b)"""))
        if (parts.size !in 2..5) return null
        val place = Regex("""(?i),? (?:on|in|via|using) $app(?: app)?$""")
        val whole = Regex("""(?i)^(?:(?:send|say|wish) .+ to \S.*|(?:text|message|msg|tell) \S+ .+)$""")
        return parts.map { part ->
            val said = part.replace(place, "")
            if (!whole.matches(said)) return null
            (parse("$said on $app") as? Request.Chat)?.takeIf { it.send && it.body.isNotBlank() } ?: return null
        }
    }

    private val asking = Regex("""(?i)^(?:please )?(?:(?:open|go to|on|in) \S+(?: \S+)?,? (?:and then |then |and )?)?(?:ask|tell) (?=\S)""")

    /** “Text Mira I’m late” holds a name and a message without a word between them. */
    private val texting = Regex("""(?i)^(?:please )?(?:(?:open|go to|on|in) \S+(?: \S+)?,? (?:and then|then|and)? ?)?(?:(?:text|message|msg|dm|ask|tell)\b|send (?:a |an )?(?:[a-z ]{0,20} )?(?:text|message|msg) to\b)""")

    /** “Say hi” asks to send it. “Write hi” leaves a draft. */
    private val spoken = Regex("""(?i)\b(?:and|then|to|,) (?:say|tell|wish)\b|^(?:say|tell|wish)\b""")

    internal fun sorted(parts: MessageOrder.Parts): Request.Chat? {
        val pkg = Apps.messenger(parts.app) ?: return null
        val to = cleanRecipient(parts.to).takeIf(::validRecipient) ?: return null
        return Request.Chat(pkg, to, parts.body, true)
    }

    private fun parseRequest(raw: String): Request? {
        val s =
            raw.trim()
                .replace(Regex("""\s+"""), " ")
                .replace(Regex("""(?i), (?=and |then )"""), " ")
                .replaceFirst(
                    Regex(
                        """(?i)^(open (?:$chatApp|instagram)(?: app)?) *, *(?=search|find|open|go to|send|write|type|draft|text|msg)"""
                    ),
                    "$1 then ",
                )
                .replaceFirst(
                    Regex("""(?i), (?:and )?open it(?=,? (?:and|then) read|$)"""),
                    " then open it",
                )
        if (s.length > 740) return null
        val read =
            match(
                """(.{1,200}?) (?:and then|and|then) read(?: me)? (?:the )?(?:latest|last|most recent) (?:post|message)""",
                s,
            )
        if (read != null) {
            val base = parse(read[1]) as? Request.Chat ?: return null
            return base.takeIf { it.body.isBlank() && !it.readLatest }?.copy(readLatest = true)
        }
        val insta =
            match(
                """(?:open )?(?:instagram|insta)(?: app)?(?: $join)? (?:find|search(?: for)?|open|go to) (?:user |profile )?(@?[a-z0-9_.]{1,30})(?: $join (?:send (?:them |him |her )?(?:a )?message|message (?:them|him|her)|type|draft)(?: saying)?[,:]? (.{1,480}))?""",
                s,
            )
        if (insta != null)
            return Request.Chat(
                Apps.INSTAGRAM,
                insta[1].removePrefix("@"),
                insta[2],
                insta[2].isNotBlank() &&
                    Regex("""(?i) (?:and|then) (?:send|message) """).containsMatchIn(s),
            )
        val tg =
            match(
                """(?:open )?(?:telegram|tg)(?: app)?(?: $join)? (?:open |go to )?(?:https?://)?t\.me/([a-zA-Z0-9_]{5,32})/?""",
                s,
            )
        if (tg != null) return Request.Chat(Apps.TG, "@" + tg[1])
        val photo =
            match(
                """(?:open (?:the )?camera $join )?(?:take|click|capture|snap) (?:a |the )?(?:picture|photo|pic)(?: (?:in|with) (?:the )?camera)?( $join (?:go to files? $join )?share (?:it|this|this file|the photo|this photo)(?: $quick)?)?""",
                s,
            )
        if (photo != null) return Request.Photo(photo[1].isNotEmpty())
        if (
            match(
                """(?:(?:go to|open) (?:the )?files?(?: app)? $join )?(?:send|share) (?:this |the |a )?(?:file|document) $quick""",
                s,
            ) != null
        )
            return Request.QuickFile
        val playing =
            match("""play (.{1,200}?) (?:on|in|from|using) $yt(?: app)?""", s)?.get(1)
                ?: match(
                        """(?:(?:open|go to|in|on) )?$yt(?: app)?(?:,? $join|,)? (?:search(?: for)? .{1,120}? $join )?play (.{1,200})""",
                        s,
                    )
                    ?.takeIf { !Regex("""(?i) (?:search|find) """).containsMatchIn(s) }
                    ?.get(1)
        if (playing != null) {
            val thing = playing.trim()
            val latest =
                match(
                    """(?:me )?(?:the |a |any )?(?:(?:latest|newest|last|recent|most recent|new) )(?:video|upload|vlog|episode)s? (?:of|from|by|on|in) (?:the )?(.{1,80}?)(?: channel)?""",
                    thing,
                ) ?: match("""(.{1,80}?)(?:['’]s)? (?:latest|newest|last|most recent|new) (?:video|upload|vlog|episode)""", thing)
            if (latest != null) return Request.Youtube(latest[1], latest[1], true, true)
            // “Play it” or “play the video” is about what is already on screen.
            if (
                match(
                    """(?:it|this|that|(?:the |this |that )?(?:(?:first|top|1st) )?(?:video|song|music|one|result))""",
                    thing,
                ) == null
            )
                return Request.Youtube(
                    thing.replaceFirst(Regex("""(?i)^(?:me |a |the )?(?:video|song)s? (?:of|called|named|about) """), ""),
                    play = true,
                )
        }
        val video =
            match(
                    """(?:open )?$yt(?: app)?(?: $join)? (?:search(?: for)?|find|look up|open) (.{1,200})""",
                    s,
                )
                ?.get(1)
                ?: match("""(?:search(?: for)?|find|open) (.{1,200}?) (?:on|in) $yt(.*)""", s)
                    ?.let { it[1] + it[2] }
        if (video != null) {
            val follow =
                match(
                    """(.+?) $join (?:open|show|play|go to) (?:me )?(?:(?:the|a|that|this|its|their) )?(?:(.{1,65}?) )?channel(?:['’]s)?( videos?| $join (?:open|show|go to) (?:the )?videos?)?""",
                    video,
                )
            val direct = match("""(.{1,65}?) channel(?:['’]s)?( videos?)?""", video)
            if (follow != null)
                return Request.Youtube(
                    follow[1],
                    follow[2].ifBlank { follow[1] },
                    follow[3].isNotEmpty(),
                )
            if (direct != null) return Request.Youtube(direct[1], direct[1], direct[2].isNotEmpty())
            val start =
                match(
                    """(.+?) $join (?:play|open|start) (?:it|(?:the |a )?(?:(?:first|top|1st|any) )?(?:video|one|result|song))""",
                    video,
                )
            if (start != null) return Request.Youtube(start[1], play = true)
            return Request.Youtube(video)
        }
        val (pkg, action) =
            head(s)
                ?: run {
                    val suffix =
                        match("""(.+?) (?:on|in|via|through|using) ($chatApp)( .*)?""", s)
                            ?: return null
                    val target = Apps.messenger(suffix[2]) ?: return null
                    target to (suffix[1] + suffix[3])
                }
        if (pkg in SocialApps.packages.values && !SocialApps.conversation(action)) return null
        // Bind the destination before looking for a text field. "Write" drafts unless
        // the user also asks to send. Keep spelling and case inside the message.
        // A destination-first request must include a boundary before the message.
        // Do not guess which word ends a multi-word name.
        val addressed =
            match(
                """(?:send|post) (?:a |the |this )?(?:message|msg|text) (?:to|in|into|on) (.{1,80}?)(?:[, :] *(?:saying|that says|which says|says|with text|and say|and write|and type)[,:]? +| *[:,] *)(.{1,600})""",
                action,
            )
        if (addressed != null) {
            val recipient = cleanRecipient(addressed[1])
            val body = addressed[2].trim()
            if (!validRecipient(recipient) || body.isBlank()) return null
            return Request.Chat(pkg, recipient, body, true)
        }
        val explicitSend = Dictation.dispatch.containsMatchIn(action)
        val direct =
            match(
                """(send|post|write|type|draft|text|msg|message) (.{1,400}) (to|in|into|on) (.{1,80})""",
                action.replace(Dictation.dispatch, ""),
            )
        if (
            direct != null &&
                (!action.contains(" saying ", true) ||
                    Regex("""(?i)^(?:send|post) (?:a |the )?(?:message|text|msg) saying """)
                        .containsMatchIn(action)) &&
                !direct[2].matches(
                    Regex("(?i)(?:a |the )?(?:text|message|msg|photo|file|picture|image)")
                )
        ) {
            val recipient = cleanRecipient(direct[4])
            val body =
                direct[2]
                    .replaceFirst(
                        Regex("""(?i)^(?:a |the )?(?:message|msg|text) (?:saying |that says )?"""),
                        "",
                    )
                    .replace(Regex("""(?i) (?:message|msg)$"""), "")
                    .trim()
            if (
                !validRecipient(recipient) ||
                    body.isBlank() ||
                    direct[3].lowercase() in setOf("in", "on") &&
                        !(direct[3].equals("in", true) &&
                            direct[1].equals("send", true) &&
                            pkg == Apps.TG &&
                            !Regex(
                                    """(?i)^(?:a |an |the |english|hindi|marathi|tamil|telugu|spanish|french|german|urdu|[0-9])"""
                                )
                                .containsMatchIn(recipient)) &&
                        !Regex("""(?i)\b(?:group|grp|channel|chat)\b""")
                            .containsMatchIn(direct[4]) &&
                        !direct[2].endsWith(" message", true) &&
                        !direct[2].endsWith(" msg", true)
            )
                return null
            return Request.Chat(
                pkg,
                recipient,
                body,
                explicitSend ||
                    direct[1].lowercase() in setOf("send", "post", "text", "msg", "message"),
            )
        }
        // "Open Telegram and News channel and type hello" omits the second "open".
        // Supply it only for a named chat, never for another app or an arbitrary verb.
        val implied =
            Regex(
                    """(?i)^(?!(?:open|find|go to|search|select|send|type|write|draft|msg|message|text|chat with|read|don't|never|do not) )(?:(?:[\p{L}\p{N}@_. -]{1,60} (?:group|grp|channel|chat))|(?:group|grp|channel|chat) [\p{L}\p{N}@_. -]{1,60}?|@[\w_]{5,32})(?=$|,? (?:$join )?(?:type|write|draft|send|msg|message|say) )"""
                )
                .containsMatchIn(action)
        val normalized =
            (if (implied) "open $action" else action)
                .replaceFirst(Regex("""(?i)^msg """), "message ")
                .replaceFirst(
                    Regex(
                        """(?i)^((?:open|find|select|go to|search(?: for)?) [^,]{1,80}?)(?: *[,;] *| (?:n|&) | (?<=(?:channel|group|chat|grp) ))(?=(?:send|post|write|type|draft|msg|message) )"""
                    ),
                    "$1 then ",
                )
                .replaceFirst(
                    Regex(
                        "(?i) (?:and then|and|then) (?:open|select|tap) (?:it|the group|the chat|the channel)(?= (?:and|then) |$)"
                    ),
                    "",
                )
        val request =
            match(
                """(?:send (?:a |the )?(?:message|text|msg) to|message|dm|text|chat with|open|find|search(?: for)?|go to|select) (.+)""",
                normalized,
            ) ?: return null
        val parts =
            match(
                """(.{1,80}?),? (?:$join (send|post|type|draft|write|say|message|msg)(?: (?:them|him|her))?(?: (?:a |the |this )?(?:message|text|msg))?(?: saying)?|(?:saying|that says|which says|says))[,:]? (.{1,600})""",
                request[1],
            )
        val recipient = cleanRecipient(parts?.get(1) ?: request[1])
        if (!validRecipient(recipient)) return null
        val rawBody =
            parts
                ?.get(3)
                .orEmpty()
                .replace(Regex("""(?i) (and then|and|then) send iy[.!?]*$"""), " $1 send it")
        val sendAfter = Dictation.dispatch
        val after =
            parts?.get(2)?.lowercase() in
                setOf("type", "write", "draft", "say", "msg", "message", "send") &&
                sendAfter.containsMatchIn(rawBody)
        // A repeated instruction ("send write hey and send it") has an explicit
        // ending. Without that ending preserve a literal message such as "write tomorrow".
        val body =
            if (after)
                rawBody.replace(sendAfter, "").let { text ->
                    if (parts?.get(2).equals("send", true))
                        text.replaceFirst(Regex("""(?i)^(?:write|type) +"""), "")
                    else text
                }
            else rawBody
        if (after && body.isBlank()) return null
        val send =
            after ||
                parts?.get(2)?.lowercase() in setOf("send", "post", "msg", "message") ||
                action.startsWith("msg ", true) ||
                action.startsWith("send ", true) ||
                action.startsWith("message ", true) ||
                action.startsWith("text ", true)
        if (
            parts == null &&
                (action.startsWith("send ", true) ||
                    Regex("""(?i)\b(?:type|write|send|draft|saying|delete|tap|share)$""")
                        .containsMatchIn(recipient))
        )
            return null
        return Request.Chat(pkg, recipient, body, send && body.isNotEmpty())
    }

    private fun cleanRecipient(name: String) =
        name
            .trim()
            .trimEnd(',', '.', '!', '?')
            .replace(
                Regex(
                    """(?i)^(?:(?:the|my|a|this) )?(?:group|grp|chat|channel|contact|phone number|number)(?: named| called| by (?:the )?name(?: of)?)? """
                ),
                "",
            )
            .replace(Regex("(?i)^the "), "")
            .replace(Regex("(?i)^a (?=.+ (group|grp|channel|chat)$)"), "")
            .replace(Regex("(?i) (group|grp|channel|chat)$"), "")
            .trim()

    private fun validRecipient(name: String) =
        name.isNotBlank() &&
            name.length <= 80 &&
            name.lowercase() !in setOf("them", "him", "her", "it", "my", "me and", "the") &&
            !Regex(
                    """(?i)\b(?:and|then) (?:send|type|open|share|delete|tap|write|draft|read|switch|forward|pay|call|buy|msg|message)\b"""
                )
                .containsMatchIn(name)

    private val followUp =
        Regex(
            """(?i)^(?:send|message|msg|text) (?:them|him|her)(?: (?:a )?(?:message|msg|text))?(?: saying)?[,:]? +(.{1,450})$"""
        )

    fun replyToCurrent(text: String): Dictation? {
        val body = followUp.matchEntire(text)?.groupValues?.get(1) ?: return null
        if (
            body.isBlank() ||
                body.matches(
                    Regex("""(?i)(?:a |the )?(?:message|msg|text|photo|file|image|picture)""")
                )
        )
            return null
        return Dictation(body, true)
    }
}
