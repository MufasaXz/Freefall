package dev.mufasaxz.freefall

import android.net.Uri

/**
 * Questions about places that name them or point at what the map shows: “how far is the station”,
 * “distance between the first and the third”, “take me to the second one”.
 */
internal data class PlaceQuestion(val kind: Kind, val stops: List<Spot>, val mode: Directions.Mode = Directions.Mode.DRIVE, val between: Boolean = false, val nearest: Boolean = false) {
    enum class Kind { DISTANCE, GO, SHOW }

    /** Somewhere on the map. */
    sealed interface Spot {
        data class Named(val name: String) : Spot
        /** The third one in the list. -1 is the last. */
        data class Nth(val n: Int) : Spot
        /** “This place” or “there”. */
        data object This : Spot
        /** “These places”. */
        data object All : Spot
        data object Me : Spot
    }

    /** It can only be answered with the places on the screen or the ones just found. */
    val pointing get() = stops.any { it !is Spot.Named && it != Spot.Me }

    companion object {
        private const val PLACE = """(?:places?|locations?|restaurants?|cafes?|hotels?|shops?|stores?|spots?|results?|options?|jagah|wala|wali|ones?|one)"""
        private const val TH = """(first|second|third|fourth|fifth|sixth|last|nearest|closest|1st|2nd|3rd|4th|5th|6th|pehl[aeiy]+|dusr[aeiy]+|doosr[aeiy]+|teesr[aeiy]+|tisr[aeiy]+|chauth[aeiy]+|aakhri)"""
        private val nth = Regex("""(?i)^(?:the )?$TH(?: $PLACE)?(?: wal[aei])?(?: (?:on|in) (?:the )?(?:list|map))?$""")
        private val numbered = Regex("""(?i)^(?:the )?(?:number|no\.?|option|result|place) (\d|one|two|three|four|five|six)$""")
        private val here = Regex("""(?i)^(?:(?:to )?there|it|this|that|this $PLACE|that $PLACE|the (?:place|location|address)|wahan|wahaan|yeh?|is(?:me| jagah)|us jagah|yeh (?:jagah|wala|wali))$""")
        private val all = Regex("""(?i)^(?:these|those|them|both(?: of (?:them|these))?|all(?: of (?:them|these))?|(?:all |both )?(?:of )?(?:these|those|the)(?: (?:two|three|four|\d))? (?:$PLACE|two|three|four)|the places|in(?: sab)?|in dono|dono|in jagahon?)$""")
        private val me = Regex("""(?i)^(?:me|here|my (?:current )?(?:location|place|position)|current location|where i am|yahan|yaha|yahaan|mere (?:yahan|location))$""")

        fun spot(raw: String): Spot? {
            val text = raw.trim().trim(',', '"', '“', '”').replaceFirst(Regex("""(?i) (?:on|in|using|with) (?:the )?(?:google )?maps?$"""), "").trim()
            if (text.length !in 1..100) return null
            nth.matchEntire(text)?.let { m ->
                val word = m.groupValues[1].lowercase()
                return Spot.Nth(
                    when {
                        word == "last" || word == "aakhri" -> -1
                        word[0].isDigit() -> word[0].digitToInt()
                        word.startsWith("sec") || word.startsWith("du") || word.startsWith("do") -> 2
                        word.startsWith("thi") || word.startsWith("te") || word.startsWith("ti") -> 3
                        word.startsWith("fo") || word.startsWith("ch") -> 4
                        word.startsWith("fif") -> 5
                        word.startsWith("six") -> 6
                        else -> 1
                    }
                )
            }
            numbered.matchEntire(text)?.let { m ->
                val word = m.groupValues[1].lowercase()
                return Spot.Nth(word.toIntOrNull() ?: (listOf("one", "two", "three", "four", "five", "six").indexOf(word) + 1))
            }
            return when {
                here.matches(text) -> Spot.This
                all.matches(text) -> Spot.All
                me.matches(text) -> Spot.Me
                else -> Spot.Named(text.replaceFirst(Regex("(?i)^the "), "")).takeIf { it.name.any(Char::isLetterOrDigit) }
            }
        }

        private const val ASK = """(?:(?:please |can you |could you )?(?:what(?: is|['’]s)|tell me|show(?: me)?|find|check|measure|give me|calculate) )?"""
        private const val BY = """(?: (?:by|on|in|via) (?:a |the |my )?(car|drive|driving|road|bike|motorbike|motorcycle|scooter|bicycle|cycle|foot|walk|walking|train|bus|metro))?"""
        private val between = Regex("""(?i)^$ASK(?:the )?(?:road |driving |walking |total )?distances? (?:between|btw|b/w|from|of) (.+?) (?:and|to|&|till) (.+?)$BY$""")
        private val among = Regex("""(?i)^$ASK(?:the )?(?:road |driving |walking |total )?distances? (?:between|btw|b/w|of|to|for) (.+?)(?: from (.+?))?$BY$""")
        private val fromTo = Regex("""(?i)^how far (?:away )?(?:is it |it is )?from (.+?) to (.+?)$BY$""")
        private val far = Regex("""(?i)^(?:$ASK)?how far (?:away )?(?:is|are|r) (.+?)(?: (?:from|to) (.+?))?(?: away)?$BY$""")
        private val long = Regex("""(?i)^(?:$ASK)?how (?:long|much time)(?: (?:does|will|would|is|do|did) (?:it|the drive|i|we)(?: take| need)?)?(?: (?:to|for me to|me to))? (?:get|go|drive|walk|reach|travel|ride|cycle|be)(?: (?:to|from here to))? (.+?)(?: from (.+?))?$BY$""")
        private val hindiPair = Regex("""(?i)^(.+?) (?:se|से) (.+?) (?:(?:ki|ka|की|का) (?:doori|duri|distance|दूरी)(?: .*)?|(?:kitn[aei]|कितन[ाीे]) (?:door|dur|दूर)(?: (?:hai|h|he|है))?)$""")
        private val hindi = Regex("""(?i)^(.+?) (?:kitn[aei]|कितन[ाीे]) (?:door|dur|दूर)(?: (?:hai|h|he|है))?$""")
        private val go = Regex("""(?i)^(?:please |ok |okay |now |then )?(?:(?:can you |could you )?(?:start|begin|give(?: me)?|open|get(?: me)?)(?: the)? (?:direct(?:ion|ions)?|navigation|navigating|nav|route|way)|(?:navigate|take|drive|bring|lead|guide)(?: me)?|let['’]?s go|go|navigation|start(?: directly| direct)?)(?: (?:directly|direct|straight|now))?(?: (?:to|for|towards))? (.+?)$BY(?: (?:on|in|with|using) (?:google )?maps?)?$""")
        private val show = Regex("""(?i)^(?:(?:show|give|get|find)(?: me)? )?(?:the )?(?:directions?|route|way) (?:to|for) (.+?)$BY(?: (?:on|in|with|using) (?:google )?maps?)?$""")
        private val route = Regex("""(?i)^(?:(?:show|give|get|find|start)(?: me)? )?(?:the )?(?:directions?|route|way|navigation) from (.+?) to (.+?)$BY(?: (?:on|in|with|using) (?:google )?maps?)?$""")
        private val hindiGo = Regex("""(?i)^(.+?) (?:(?:ka|ke liye|tak ka|का|के लिए) (?:raa?sta|rasta|route|direction|रास्ता) (?:dikhao|batao|lagao|shuru karo|दिखाओ|बताओ|लगाओ)|(?:le chalo|ले चलो))$""")
        /** Words from a lesson, from space or from talk about people. None of them is a trip. */
        private val lesson =
            Regex("""(?i)[=()]|\b(?:points?|lines?|planes?|parallel|plates?|atoms?|particles?|nucle(?:us|i)|electrons?|protons?|charges?|vertex|vertices|vectors?|lens|mirrors?|origin|slits?|centres?|centers|circles?|spheres?|focus|foci|moon|sun|earth|mars|venus|jupiter|saturn|planets?|stars?|galax\w+|milky way|light ?years?|orbits?|devices?|phones?|words?|cells?|rows?|columns?|deadline|exams?|birthday|christmas|diwali|new year|along|ahead|behind|done|ready|gone|project|download|battery|we|you|they|he|she)\b""")
        private val phonePlaces =
            Regex("""(?i)^(?:(?:back|home|settings?|recents?|sleep|top|bottom|up|down|menu|search|bed|off|on|ahead|away|full ?screen|incognito|offline|online|live|checkout|cart|next|previous)(?: .*)?|(?:my |the )?(?:.* )?(?:page|tab|app|menu|settings?|screen|section|folder|chats?|inbox|profile|cart|website|site|setting))$""")

        private fun mode(word: String) =
            when (word.lowercase()) {
                "bike", "motorbike", "motorcycle", "scooter" -> Directions.Mode.MOTORBIKE
                "bicycle", "cycle" -> Directions.Mode.BICYCLE
                "foot", "walk", "walking" -> Directions.Mode.WALK
                "train", "bus", "metro" -> Directions.Mode.TRANSIT
                else -> Directions.Mode.DRIVE
            }

        /** [map] is true while a map is in front, where “go to the second one” can only mean a place. */
        fun parse(raw: String, map: Boolean): PlaceQuestion? {
            val text = raw.trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ").replaceFirst(Regex("""(?i)^(?:open |in |on )?(?:google )?maps?(?: app)?,? (?:and then |then |and |aur )"""), "")
            if (text.length !in 6..240) return null
            fun make(kind: Kind, from: String?, to: String, by: String, between: Boolean = false): PlaceQuestion? {
                val end = spot(to) ?: return null
                val start = from?.takeIf(String::isNotBlank)?.let { spot(it) ?: return null }
                val stops = listOfNotNull(start.takeIf { it != Spot.Me }, end)
                if (stops.any { it is Spot.Named && (lesson.containsMatchIn(it.name) || it.name.split(' ').size > 9) } || end == Spot.Me && start == null) return null
                val walked = by.ifEmpty { if (Regex("(?i)\\bwalk").containsMatchIn(text)) "walk" else "" }
                return PlaceQuestion(kind, if (end == Spot.Me) stops.dropLast(1).ifEmpty { return null } else stops, mode(walked), between)
            }
            // The live model repeats the names it was told: “which of Spice Hut and Blue Door is the closest”.
            if (Regex("""(?i)^which (?:(?:one|place|restaurant|cafe|shop|hotel|store) |(?:one )?(?:of|among|from|out of) .{3,160} )?is (?:the )?(?:closest|nearest|least far)(?: (?:one|place))?(?: (?:to|from) (?:me|here))?$""").matches(text))
                return PlaceQuestion(Kind.DISTANCE, listOf(Spot.All), nearest = true).takeIf { map || lesson.containsMatchIn(text).not() && " of " in text }
            fromTo.matchEntire(text)?.groupValues?.let { return make(Kind.DISTANCE, it[1], it[2], it[3]) }
            between.matchEntire(text)?.groupValues?.let { return make(Kind.DISTANCE, it[1], it[2], it[3]) }
            far.matchEntire(text)?.groupValues?.let { return make(Kind.DISTANCE, it[2], it[1], it[3]) }
            among.matchEntire(text)?.groupValues?.let { return make(Kind.DISTANCE, it[2], it[1], it[3], Regex("(?i) (?:between|btw|b/w) ").containsMatchIn(text)) }
            long.matchEntire(text)?.groupValues?.let { return make(Kind.DISTANCE, it[2], it[1], it[3]) }
            hindiPair.matchEntire(text)?.groupValues?.let { return make(Kind.DISTANCE, it[1], it[2], "") }
            hindi.matchEntire(text)?.groupValues?.let { return make(Kind.DISTANCE, null, it[1], "") }
            route.matchEntire(text)?.groupValues?.let { return make(Kind.SHOW, it[1], it[2], it[3]) }
            val (kind, found) =
                show.matchEntire(text)?.let { Kind.SHOW to it }
                    ?: go.matchEntire(text)?.let { Kind.GO to it }
                    ?: hindiGo.matchEntire(text)?.let { Kind.GO to it }
                    ?: return null
            val to = spot(found.groupValues[1]) ?: return null
            // A plain name is understood elsewhere, with the page that is open taken into account.
            if (to == Spot.Me || to == Spot.All || to is Spot.Named && (kind == Kind.SHOW || !Regex("(?i)\\bdirect(?:ion|ions)?\\b").containsMatchIn(text) || phonePlaces.matches(to.name))) return null
            // Without a map in front, “open it” and “go to the first one” are about the page.
            if (!map && to !is Spot.Named && !Regex("""(?i)\b(?:direct(?:ion|ions)?|navigat\w+|route|take me|drive me|le chalo|raa?sta)\b""").containsMatchIn(text)) return null
            return PlaceQuestion(kind, listOf(to), mode(found.groupValues.getOrElse(2) { "" }))
        }

        private val length = Regex("""(?i)(?<![\w.,])(\d{1,3}(?:[ ,.]\d{3})*(?:[.,]\d+)?) ?(km|kms|kilomet(?:er|re)s?|mi|miles?|m|met(?:er|re)s?|किमी|मी)(?![\w²])""")
        private val time = Regex("""(?i)(?<![\w.,])((?:\d+ ?(?:d|days?),? )?(?:\d+ ?(?:h|hrs?|hours?),? ?)?\d+ ?(?:min|mins|minutes?)|\d+ ?(?:h|hrs?|hours?)|\d+ ?(?:d|days?)(?:,? \d+ ?(?:h|hrs?|hours?))?)(?!\w)""")

        data class Trip(val distance: String?, val time: String?)

        /** Reads “14 min (5.2 km)” from the page of a route. A line with both is the route itself. */
        fun trip(labels: List<String>): Trip? {
            val lines = labels.filter { it.length <= 160 }
            for (line in lines) {
                val far = length.find(line) ?: continue
                time.find(line)?.let { return Trip(far.value.trim(), it.value.trim()) }
            }
            val far = lines.filter { it.length <= 24 }.firstNotNullOfOrNull { length.find(it) }?.value?.trim() ?: return null
            return Trip(far, lines.firstNotNullOfOrNull { time.find(it) }?.value?.trim())
        }

        /** For putting places in order. */
        fun metres(distance: String): Double {
            val m = length.find(distance) ?: return Double.MAX_VALUE
            val n = m.groupValues[1].replace(" ", "").let { if (Regex("""\d,\d{3}(?:\D|$)""").containsMatchIn(it)) it.replace(",", "") else it.replace(',', '.') }.toDoubleOrNull() ?: return Double.MAX_VALUE
            val unit = m.groupValues[2].lowercase()
            return n * when {
                unit.startsWith("k") || unit.startsWith("कि") -> 1000.0
                unit.startsWith("mi") -> 1609.0
                else -> 1.0
            }
        }

        fun far(label: String) = length.find(label)?.value?.trim()

        fun listed(names: List<String>, word: String = "and") =
            if (names.size < 2) names.joinToString("") else names.dropLast(1).joinToString(", ") + " $word " + names.last()
    }
}

/** Google’s own links for maps. They open the Maps app, or the same map in a browser. */
internal object MapLink {
    fun search(query: String): Uri = Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(query))

    fun route(from: String?, stops: List<String>, mode: Directions.Mode, start: Boolean = false): Uri =
        Uri.parse(
            "https://www.google.com/maps/dir/?api=1" + (if (from == null) "" else "&origin=" + Uri.encode(from)) +
                "&destination=" + Uri.encode(stops.last()) +
                (if (stops.size < 2) "" else "&waypoints=" + Uri.encode(stops.dropLast(1).joinToString("|"))) +
                "&travelmode=" + mode.travel + (if (start) "&dir_action=navigate" else "")
        )
}
