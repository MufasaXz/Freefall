package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri

/** “Find restaurants near me” and “nearest ATM”. Maps already knows where the phone is, so it gets the question. */
internal data class Nearby(val query: String, val rest: String) {
    companion object {
        private const val ask = """(?:please )?(?:can you |could you )?(?:(?:find|show|get|search(?: for)?|look(?:ing)? for|locate|where(?: is|['’]s| are)|is there|are there|any|what(?: is|['’]s| are)|list|suggest)(?: me)? )?(?:any |some |the |a |an |all )?"""
        private const val close = """(?:near ?by|near me|around me|around here|near here|close to me|close by|in my area|near my (?:location|place|home|house))"""
        private const val end = """(?: (?:on|in|using) (?:google )?maps?)?"""
        private val then = Regex("""(?i),? (?:and then|and|then) (?=(?:open|click|tap|press|get|show|call|navigate|start|save|go|take|share|select|choose)\b)|, (?=(?:open|click|tap|press|get|navigate|start|save)\b)""")
        private val opening = Regex("""(?i)^(?:open |in |on )?(?:google )?maps?(?: kholo| app)?,? (?:and then |then |and |aur )?""")
        private val here = Regex("""(?i)^$ask(.{2,60}?) $close$end$""")
        private val nearest = Regex("""(?i)^$ask(?:nearest|closest) (.{2,60}?)(?: (?:to me|from here|$close))?$end$""")
        private val beside = Regex("""(?i)^$ask(.{2,50}?) (?:near|close to|next to) (?:the )?(.{2,60}?)$end$""")
        private val hindi = Regex("""(?i)^(?:(?:mere|hamare|yahan|yaha|idhar) )?(?:aas ?paas|paas|pass|nazdeek|najdik)(?: (?:ke|ki|ka|me|mein))? (.{2,50}?)(?: (?:dhundo|dhoondo|dhundho|dikhao|batao|khojo|search karo|kahan hai|kaha hai))?$""")
        private val hindiNearest = Regex("""(?i)^(?:sabse (?:paas|nazdeek|najdik)(?: (?:wala|wali|ka|ki))?) (.{2,50}?)(?: (?:dhundo|dikhao|batao|khojo|kahan hai|kaha hai))?$""")
        private val other = Regex("""(?i)\b(?:any(?:one|body)|some(?:one|body)|devices?|phones?|share|sharing|bluetooth|wi-?fi|friends?|people|persons?|users?|contacts?|messages?|files?|button|tab|screen|top|bottom|printers?|speakers?|tv)\b""")
        private val kinds =
            Regex("""(?i)^(?:(?:good|best|cheap|open|veg|vegetarian|indian|chinese|italian|24 hour|public|top) )*(?:restaurants?|cafes?|coffee shops?|hotels?|petrol(?: pumps?| stations?)?|gas stations?|fuel stations?|ev (?:chargers?|charging stations?)|atms?|banks?|hospitals?|clinics?|doctors?|dentists?|pharmac(?:y|ies)|chemists?|medical stores?|grocery stores?|supermarkets?|malls?|shopping malls?|bakery|bakeries|dhabas?|parks?|gyms?|schools?|colleges?|libraries|library|salons?|parking|police stations?|bus stops?|bus stands?|metro stations?|railway stations?|airports?|temples?|mosques?|churches|church|cinemas?|movie theat(?:re|er)s?|bars?|pizza(?: places?)?|food|places? to eat|toilets?|public toilets?|washrooms?|mechanics?|garages?|car washe?s?|post offices?|laundry|tourist (?:places?|attractions?)|things to do)$""")

        /** Not a kind of place. */
        fun people(name: String) = other.containsMatchIn(name)

        private val wish =
            Regex("""(?i)^(?:i(?:['’]m| am)? ?(?:want|need|wanna|would like|feel like|crave|craving|hungry|starving|in the mood)(?: (?:to|for))?(?: (?:eat|eating|have|having|get|buy|try|some|a|an|good))*|let['’]?s (?:eat|have|get|try))(?: (.{2,40}?))?(?:,| and| so|\.) (?:then |so )?(?=(?:please )?(?:find|show|search|look|suggest|recommend|where|any|get)\b)""")
        private val vaguePlace = Regex("""(?i)^(?:me )?(?:(?:some|a|an|any|the|good|nice|best) )*(?:places?|spots?|shops?|restaurants?|one|something|somewhere)$""")
        private val hungry = Regex("""(?i)hungry|starving""")

        /** [free] is a page where a kind of place alone can only mean the map: the Home screen or Maps itself. */
        fun parse(raw: String, free: Boolean): Nearby? {
            // “I want to eat noodles, find a place near me” names the thing before the place.
            wish.find(raw.trim())?.let { m ->
                val thing = m.groupValues[1].trim()
                val found = parse(raw.trim().substring(m.range.last + 1), free) ?: return@let
                val kind = found.query.substringBeforeLast(" near ")
                if (!vaguePlace.matches(kind)) return found
                val named = thing.ifEmpty { if (hungry.containsMatchIn(m.value)) "restaurants" else return@let }
                return found.copy(query = (if (thing.isEmpty() || Regex("(?i).*(?:restaurants?|shops?|stores?|places?)").matches(named)) named else "$named places") + found.query.removePrefix(kind))
            }
            val text = raw.trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
            if (text.length !in 4..240) return null
            val cut = then.findAll(text).firstOrNull { it.range.first > 0 && !Regex("(?i)^(?:open )?(?:google )?maps?$").matches(text.substring(0, it.range.first)) }
            val asked = text.substring(0, cut?.range?.first ?: text.length).trimEnd(',')
            val rest = cut?.let { text.substring(it.range.last + 1) }.orEmpty()
            val said = asked.replaceFirst(opening, "")
            fun found(what: String, tail: String): Nearby? {
                val name = what.trim().replaceFirst(Regex("(?i)^(?:nearest|closest) "), "")
                return if (other.containsMatchIn(name) || name.split(' ').size > 6) null else Nearby("$name $tail", rest)
            }
            nearest.matchEntire(said)?.let { m -> return found(m.groupValues[1], "near me") }
            here.matchEntire(said)?.let { m -> return found(m.groupValues[1], "near me") }
            (hindiNearest.matchEntire(said) ?: hindi.matchEntire(said))?.let { m -> return found(m.groupValues[1], "near me") }
            beside.matchEntire(said)?.destructured?.let { (what, place) -> if (kinds.matches(what)) return found(what, "near $place") }
            val maps = said != asked || Regex("(?i) (?:on|in|using) (?:google )?maps?$").containsMatchIn(said)
            if (!free && !maps) return null
            val bare = said.replace(Regex("(?i)$end$"), "").replaceFirst(Regex("(?i)^$ask"), "")
            return if (kinds.matches(bare)) found(bare, "near me") else null
        }

        /** Google documents this link for a search around the current place. */
        fun intent(query: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(query)))
    }
}
