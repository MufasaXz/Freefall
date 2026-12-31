package dev.mufasaxz.freefall

import java.text.Normalizer

/**
 * Common Hindi and Hinglish phone requests, matched as whole sentences on the phone, so they start
 * without waiting for a model. Anything else returns null and goes to the connected model.
 */
internal object HindiRequest {
    // Verb endings: चला दो, चलाओ, चलाइए, चलाना, chala do, chalao, chalaiye.
    private const val END =
        "(?: ?(?:दो|दे|दीजिए|दीजिये|देना|do|de|dena|dijiye|dijie)(?: ना| na)?|ओ|ो|इए|इये|िए|िये|ना|o|iye|ie|na)"
    private const val DO = "(?:कर|kar)$END"
    private const val AT = "(?:पर|पे|में|मे|par|pe|pr|mein|main|me)"
    private const val OF = "(?:का|की|के|ka|ki|ke)"
    private const val SONG =
        "(?:गाना|गाने|गीत|संगीत|सॉन्ग|सॉन्ग्स|सोंग|सांग|म्यूज़?िक|gaana|gaane|gana|gane|songs?|music)"
    private const val PLAY =
        "(?:(?:चला|बजा|लगा|सुना|chala|baja|bajaa|laga|suna)$END|(?:प्ले|play|स्टार्ट|start) $DO)"
    private const val BEHIND = "(?:(?:बैकग्राउंड|background) $AT )?"
    private const val PLACE = "(.{2,80}?)"

    private val veto =
        Regex(
            "(?i)(?:^|[ ,])(?:मत|नहीं|नही|ना करो|रद्द|mat|nahi|nahin|nhi|no|not|don.t|never|cancel)(?=[ ,]|$)"
        )
    private val address =
        Regex(
            "(?i)^(?:(?:hey|ok|okay|हे|अरे|ओके)[, ]+)?(?:(?:blu|blue|ब्लू|freefall|फ्रीफॉल|ultron|अल्ट्रॉन)[, ]+)?" +
                "(?:(?:एक काम कर(?:ो|ना)?|ek (?:kaam|kam) kar(?:o|na)?|ज़?रा|zara|jara|प्लीज़?|please|भाई|bhai|यार|yaar|अब|ab|मेरे लिए|mere liye)[, ]+)*"
        )
    private val polite = Regex("(?i)[, ]+(?:प्लीज़?|please|भाई|bhai|यार|yaar|ना|na)$")

    private fun rule(pattern: String) = Regex("(?i)^$pattern$")

    private const val MAPS = "(?:(?:(?:google|गूगल) )?(?:maps?|मैप्?स?) $AT )?"
    private const val GO = "(?:जाना है|jaa?na hai|jaa?na h)"
    private val wish = "(?:[, ]+(?:मुझे|हमें|mujhe|hame|hume) .{0,80}$GO)?"
    private val routes =
        listOf(
            rule("$MAPS$PLACE $OF (?:लोकेशन|location) (?:लगा|सेट कर|laga|set kar)$END$wish"),
            rule(
                "$MAPS$PLACE (?:$OF|के लिए|ke liye) (?:रास्ता|रूट|नेविगेशन|डायरेक्शन|raa?sta|route|navigation|directions?) " +
                    "(?:(?:लगा|दिखा|बता|खोल|laga|dikha|bata|khol)$END|(?:स्टार्ट|शुरू|चालू|start|shuru|chalu) $DO)$wish"
            ),
            rule(
                "(?:मुझे|हमें|mujhe|hame|hume) $PLACE $GO(?:[, ]+.{0,40}(?:लोकेशन|रास्ता|नेविगेशन|location|raa?sta|navigation) .{2,24})?"
            ),
            rule("(?:मुझे |हमें |mujhe |hame )?$PLACE (?:ले चलो|ले चलिए|le chalo|le chaliye)"),
        )
    /** Words that make “go to X” about the phone instead of a place. */
    private val screenWords =
        Regex(
            "(?i)(?:^| )(?:पर|पे|में|par|pe|mein|me|पीछे|वापस|ऊपर|नीचे|होम|सोने|सोना|खाने|आगे|ऐप|peeche|piche|wapas|vapas|upar|neeche|niche|home|sone|sona|aage|app)$"
        )

    private val anySong =
        rule("$BEHIND(?:(?:कोई|एक|कुछ|koi|ek|kuch) )?(?:(?:अच्छा|अच्छे|achha|accha|acha)(?: सा| से| sa| se)? )?(?:सा |sa )?$SONG $PLAY")
    private val player =
        "(यूट्यूब|यू ट्यूब|you ?tube|स्पॉटिफ़?ाई|spotify|jio ?saavn|जियो ?सावन)"
    private val namedOn = rule("$BEHIND$player $AT (.{2,110}?)(?: (?:$OF )?$SONG)? $PLAY")
    private val named = rule("$BEHIND(.{2,110}?)( $OF)?(?: (?:वाला|वाले|wala|wale))? $SONG $PLAY")
    private val englishSong =
        rule("play (?:a|any|some)(?: good| nice)? (?:songs?|music)(?: in (?:the )?background)?")

    private val little = "(?: (?:को|ko))?(?: (?:थोड़?[ाीे]|thod[aie]))?(?: (?:सा|सी|sa|si|और|aur))?"
    private const val PHONE = "(?:(?:फ़?ोन|मोबाइल|स्क्रीन|phone|mobile|screen) $OF )?"
    private const val MORE = "(?:(?:बढ़?ा|badha)$END|(?:तेज़?|ज़?्?यादा|tez|zyada) $DO)"
    private const val LESS = "(?:(?:घटा|ghata)$END|(?:कम|धीम[ाीे]|kam|dheem[aie]) $DO)"
    private const val VOLUME = "(?:आवाज़?|वॉल्यूम|वॉल्युम|वोल्यूम|volume|awaa?z|aawaa?z)"
    private const val LIGHT = "(?:ब्राइटनेस|रोशनी|brightness|roshni)"
    private const val TORCH = "(?:टॉर्च|टार्च|फ्लैशलाइट|फ़्लैशलाइट|torch|flash ?light)"
    private const val OPEN =
        "(?:खोल$END|(?:ओपन|open) $DO|(?:चालू|chalu) $DO|khol$END)"

    private val fixed =
        listOf(
            rule("$PHONE$VOLUME$little $MORE") to "volume up",
            rule("$PHONE$VOLUME$little $LESS") to "volume down",
            rule("$PHONE$LIGHT$little $MORE") to "brightness up",
            rule("$PHONE$LIGHT$little $LESS") to "brightness down",
            rule("$TORCH (?:(?:जला|jala)$END|(?:चालू|ऑन|chalu|on) $DO)") to "turn on flashlight",
            rule("$TORCH (?:(?:बुझा|bujha)$END|(?:बंद|ऑफ़?|band|off) $DO)") to "turn off flashlight",
            rule("$SONG (?:(?:रोक|rok)$END|(?:बंद|पॉज़?|band|pause) $DO)") to "pause music",
            rule("(?:अगला|agla|next|नेक्स्ट) $SONG(?: $PLAY)?") to "next song",
            rule("(?:पिछला|pichla|pichhla|previous) $SONG(?: $PLAY)?") to "previous song",
            rule("(?:पीछे|वापस|peeche|piche|wapas|vapas) (?:जाओ|चलो|जाइए|jao|chalo)") to "go back",
            rule("(?:होम|home)(?: (?:स्क्रीन|screen))?(?: $AT)? (?:जाओ|चलो|जाइए|jao|chalo)") to "go home",
            rule("(?:नीचे|neeche|niche) (?:(?:स्क्रॉल|scroll) )?$DO") to "scroll down",
            rule("(?:ऊपर|upar|oopar) (?:(?:स्क्रॉल|scroll) )?$DO") to "scroll up",
            rule("(?:स्क्रीनशॉट|स्क्रीन शॉट|screen ?shot) (?:लो|ले लो|लीजिए|lo|le lo)") to "screenshot",
            rule("$PHONE?(?:बैटरी|battery) (?:कितनी|कितना|kitni|kitna)(?: (?:बची|बाकी|bachi|baki))?(?: (?:है|hai))?") to
                "battery level",
        )

    private val apps =
        mapOf(
            "इंस्टाग्राम" to "Instagram", "इंस्टा" to "Instagram", "फेसबुक" to "Facebook",
            "क्रोम" to "Chrome", "जीमेल" to "Gmail", "मैप" to "Maps", "मैप्स" to "Maps",
            "गूगल मैप" to "Maps", "गूगल मैप्स" to "Maps", "सेटिंग" to "Settings",
            "सेटिंग्स" to "Settings", "गैलरी" to "gallery", "कैलकुलेटर" to "calculator",
            "घड़ी" to "clock", "स्नैपचैट" to "Snapchat", "स्पॉटिफाई" to "Spotify",
            "फाइल्स" to "files", "प्ले स्टोर" to "Play Store", "कैलेंडर" to "calendar",
            "व्हाट्सएप" to "WhatsApp", "व्हाट्सऐप" to "WhatsApp", "वॉट्सऐप" to "WhatsApp",
            "यूट्यूब" to "YouTube", "टेलीग्राम" to "Telegram", "कैमरा" to "camera",
            "नोटिफिकेशन सेटिंग्स" to "notification settings", "नोटिफिकेशन सेटिंग" to "notification settings",
            "वाईफाई सेटिंग्स" to "wifi settings", "अमेज़न" to "Amazon", "अमेजन" to "Amazon", "फ्लिपकार्ट" to "Flipkart",
            "फोटोज" to "photos", "कॉन्टैक्ट्स" to "contacts", "मैसेजेस" to "messages",
        ).mapKeys { flat(it.key) }
    private val open = rule("(.{2,24}?)(?: (?:ऐप|एप|app))? $OPEN")

    internal fun flat(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace("़", "")

    fun parse(raw: String): String? {
        if (raw.length !in 3..240) return null
        // One spelling for letters that can be written with or without a separate dot.
        var text =
            Normalizer.normalize(raw, Normalizer.Form.NFC)
                .replace(Regex("[।.!?]+$"), "")
                .replace(Regex("[।]"), ",")
                .replace(Regex("\\s+"), " ")
                .trim()
        if (englishSong.matches(text)) return "play popular songs on YouTube"
        text = text.replaceFirst(address, "").replaceFirst(polite, "").trim()
        if (text.isEmpty() || veto.containsMatchIn(text)) return null
        fixed.firstOrNull { it.first.matches(text) }?.let { return it.second }
        if (anySong.matches(text)) return "play popular Hindi songs on YouTube"
        namedOn.matchEntire(text)?.let {
            val app =
                when (it.groupValues[1].first().lowercaseChar()) {
                    'स', 's' -> "Spotify"
                    'ज', 'j' -> "JioSaavn"
                    else -> "YouTube"
                }
            val what = it.groupValues[2].trim()
            return if (Regex("(?i)(?:कोई|एक|koi|ek|$SONG)").matches(what)) "play popular Hindi songs on $app"
            else "play $what on $app"
        }
        named.matchEntire(text)?.let {
            val songs = if (it.groupValues[2].isNotEmpty()) " songs" else ""
            val what = it.groupValues[1].trim(' ', ',')
            if (!Regex("(?i).* $AT(?: .*)?").matches(what)) return "play $what$songs on YouTube"
        }
        for (route in routes) {
            val place = route.matchEntire(text)?.groupValues?.get(1)?.trim(' ', ',') ?: continue
            if (screenWords.containsMatchIn(place) || flat(place) in apps) return null
            return "start navigation to " +
                when (flat(place).lowercase()) {
                    "घर", "अपने घर", "मेरे घर", "ghar", "apne ghar" -> "home"
                    "ऑफिस", "आफिस", "office" -> "work"
                    else -> place
                }
        }
        open.matchEntire(text)?.let { m -> app(m.groupValues[1])?.let { return "open $it" } }
        return HindiTasks.parse(text)
    }

    /** An app or page written in Devanagari. */
    internal fun app(name: String) = apps[flat(name)]
}
