package dev.mufasaxz.freefall

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node
import kotlin.coroutines.resume
import kotlinx.coroutines.*

/** “Click on Files, then on Downloads, then scroll down.” Works on whatever is in front. */
internal data class ClickTask(val steps: List<Step>) {
    enum class Kind {
        TAP,
        DOUBLE,
        HOLD,
    }

    sealed interface Step

    /** An empty name means the person said “this” and still has to say which one. */
    data class Click(val name: String, val order: Int = 0, val kind: Kind = Kind.TAP) : Step

    data class Scroll(val down: Boolean) : Step

    data class Write(val text: String) : Step

    data object Back : Step

    /** Runs what was typed: the keyboard’s own key, or the page’s Search button. */
    data class Submit(val search: Boolean) : Step

    data class Search(val query: String) : Step

    /** An empty name means the person whose page is open. */
    data class Follow(val name: String) : Step

    data object Message : Step

    /** Presses Send for the text Blu has just typed. */
    data object Send : Step

    data class Launch(val app: String) : Step

    /** Opens somebody’s page. An empty name means the person who was searched for. */
    data class Visit(val name: String) : Step

    /** The keys of a calculator or a number pad, one by one. [fresh] clears what was there. */
    data class Keys(val signs: List<String>, val fresh: Boolean) : Step

    /** Turns something on or off, and leaves it alone when it already is. [hunt] looks through the app’s settings too. */
    data class Switch(val name: String, val on: Boolean, val hunt: Boolean = false) : Step

    /** A part of the app that goes by one of [labels], in sight or behind its account page or menu. */
    data class Go(val title: String, val labels: List<String>) : Step

    /** Opens one of the things in the list: by its place, or the one with the lowest price. */
    data class Choose(val order: Int, val cheapest: Boolean) : Step

    /** Up to the page where the order is checked. Paying stays with the person. */
    data object Checkout : Step

    /** Takes [name], or the only thing there, out of the cart. */
    data class Remove(val name: String, val place: String) : Step

    /** “Start the stopwatch”: a button with those words, or Start on the page called Stopwatch. */
    data class Do(val verb: String, val thing: String) : Step

    /** Opens [name] and presses Play if it doesn’t play by itself. */
    data class Play(val name: String) : Step

    data object Close : Step

    /** An empty name means the person whose page is open. */
    data class Unfollow(val name: String) : Step

    /** Finds [name], or what [order] and [cheapest] point at, opens it and puts it in the cart. It never goes on to pay. */
    data class Add(val name: String, val place: String, val order: Int = 0, val cheapest: Boolean = false) : Step

    companion object {
        private val join =
            Regex(
                """(?i)\s*(?:,\s*(?:and\s+)?then\s+|\s(?:and\s+)?then\s+|\s(?:phir|uske baad)\s+|(?:,\s*(?:and\s+)?|\sand\s+)(?=(?:(?:double |long )?(?:click|tap|press|hit)|scroll|go back|type|write|enter|search|follow|message|comment|open)\b|(?:like|save)(?:$|,|\s(?:it|this|that|the|and|then)\b)|unfollow\b|add (?:.+ )?to (?:the |my )?(?:cart|bag|basket|trolley|wishlist)\b|send(?: (?:it|this|that|now|the message))?(?:$|,|\s(?:and|then)\b)|send (?!.*\b(?:to|on|via|in)\b)))"""
            )
        private val click =
            Regex(
                """(?i)^(?:(?:please|now|also|just|blu) )*(double |long )?(?:click|tap|press)(?: (?:once|down))?(?: (?:on|at|in|the|to))*(?: (.+))?$"""
            )
        private val hindi =
            Regex(
                """(?i)^(.+?) (?:pe|par|ko) (?:click|tap|press)(?: (?:karo|kar do|kardo|kar|kijiye))?$"""
            )
        private val more = Regex("""(?i)^(?:on|the) (?:the )?(.+)$""")
        private val writing = Regex("""(?i)^(?:type|write|enter) (.{1,220})$""")
        private val pointing =
            setOf("this", "that", "it", "here", "there", "this one", "that one", "these", "them", "")
        private val orders =
            listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth")
        private val ordinal =
            Regex("""(?i)^(${orders.joinToString("|")}|last) (.+)$""")
        private val role =
            Regex(
                """(?i) (?:button|icon|tab|link|option|menu item|app|chat|contact|message|email|mail|field|box|bar|image|card)$"""
            )
        private val elsewhere =
            Regex(
                """(?i)^(?:(?:a|an|one|my|some) )+(?:photo|photograph|picture|pic|selfie|image|video|snap)s?\b|^(?:photo|photograph|picture|pic|selfie|snap)$|^(?:enter|return)(?: key)?$|^(?:number |# ?)?\d{1,2}$|^\d+[, ]+\d+$|^(?:home|back|recents|recent apps)(?: button| key)?$"""
            )

        private val enter =
            Regex(
                """(?i)^(?:(?:click|tap|press|hit)(?: (?:on|the))* )?(?:enter|return|go)(?: (?:key|button))?(?: (?:on|in|from) (?:the |my )?keyboard)?(?: (?:karo|kar do|dabao|daba do))?$"""
            )
        private val find =
            Regex(
                """(?i)^(?:(?:click|tap|press|hit)(?: (?:on|the))* )?search(?: (?:it|this|that|now|button|icon|key|karo|kar do))?(?: (?:on|in|from) (?:the |my )?keyboard)?$"""
            )
        private val query = Regex("""(?i)^search (?:for |up )?(.{1,120})$""")
        private val follow =
            Regex("""(?i)^(?:click |tap |press )?(?:on )?follow(?: (?:back|button))?(?: (.{1,60}))?$""")
        private val followHindi = Regex("""(?i)^(.{1,60}?)(?: ko)? follow (?:karo|kar do|kardo|kar|kijiye)$""")
        private val person =
            Regex(
                """(?i)^(?:him|her|them|it|this|that|(?:this|that|the) (?:user|person|account|page|profile|channel|creator|one|id|guy|girl)|is(?: user| bande)?|isko|ise)$"""
            )
        // “Follow up with Maya” and “follow the recipe” are not about an account.
        private val advice =
            Regex("""(?i)^(?:up|through|along|me|my|the|these|those|your|a|an|instructions?|directions?|steps?|if|when|how)\b""")
        private val message =
            Regex(
                """(?i)^(?:open |click (?:on )?|tap (?:on )?)?(?:the |a |their |his |her )?(?:messages?|chat|dm)(?: (?:button|box|them|him|her|this user|this person))?$"""
            )
        private val send = Regex("""(?i)^send(?: (?:it|this|that|now|the message|karo|kar do|kardo))?$""")
        private val say = Regex("""(?i)^(?:send|message) (.{1,220})$""")
        private val open = Regex("""(?i)^(?:open|select|choose) (?:the |up )?(.{1,80})$""")
        private val adding = Regex("""(?i)^(?:please )?add(?: (?:(?:the|a|one) )?(.{1,80}?))? (?:in|to|into) (?:the |my )?(cart|bag|basket|trolley|wishlist)$""")
        private val placed = Regex("""(?i) (?:on|in|from) \S""")
        private val typing =
            Regex("""(?i)^(?:(?:this|the|following) (?:name|text|message|word|username|user name)[:,]? |this[:,] ?)""")
        private val literal = Regex("""(?i)^(?:search|follow|message|open|like|save|comment|add) .+""")
        private val liking = Regex("""(?i)^(?:like|save)(?: (?:it|this|that|the|first|latest|last|top|one|post|photo|picture|video|reel|short))*$""")
        private val commenting = Regex("""(?i)^comment (.{1,220}?)(?: (?:on|under) (?:it|this|that|the)(?: \w+){0,2})?$""")
        private val typingIn = Regex("""(?i)^(?:type|write|enter|put) (.{1,120}?) (?:in|into|on) (?:the )?search(?: ?bar| ?box| field)?$""")
        private val sending = Regex("""(?i)^(?:click|tap|press|hit)(?: on)?(?: the)? send(?: button| icon| key)?$""")
        private val unfollow = Regex("""(?i)^unfollow(?: (.{1,60}))?$""")
        private val theirPage = Regex("""(?i)^(?:open|visit|go to|show)(?: me)? (?:(?:their|his|her|the|this|that)(?: (?:user|person|account|creator)(?:['’]s)?)? )?(?:profile|account|page)$""")
        private val somePage = Regex("""(?i)^(?:open|visit|go to|show)(?: me)? (.{2,60}?)(?:['’]s)? (?:profile|account)$""")
        /** These already have quicker ways of their own to search and open a result. */
        private val direct = Regex("""(?i)^(?:the )?(?:you ?tube|yt|google|chrome|browser|gmail|play ?store|spotify|whats ?app|telegram|settings|files)\b.*""")

        private val looseJoin =
            Regex("""(?i)\s*(?:,\s*(?:and\s+)?|\sand\s+)(?=(?:start|stop|pause|resume|reset|play|record|calculate|solve|work out|do(?= \d)|multiply|divide|subtract|find|look for|get|show|choose|select|turn (?:on|off)|switch (?:on|off)|close|save|add) \S)|\s*,\s*(?=(?:start|stop|pause|resume|reset|play|record|close|save)\b)""")
        private val kholo = Regex("""(?i)^(.{2,40}?) (?:kholo|khol do|kholkar|khol kar|khol ke|open karo|open kar ke|open karke)(?:,? (?:aur|phir|and|then))? (?=\S)""")
        private val summing = Regex("""(?i)^(?:calculate|compute|work out|solve|do|find|what(?:['’]s| is))(?: the)?(?: sum)? (.+)$""")
        private val keying = Regex("""(?i)^(?:(?:type|enter|write|press|click|tap|dial|put)(?: (?:on|in))? )?(.+)$""")
        private val turning = Regex("""(?i)^(?:turn|switch) (on|off) (?:the |my )?(.{1,60})$|^(?:turn|switch) (?:the |my )?(.{1,60}?) (on|off)$""")
        private val doing = Regex("""(?i)^(start|stop|pause|resume|reset|record)(?: (?:the |a |an |my |new |it|this)*(.{0,40}))?$""")
        private val playing = Regex("""(?i)^play(?: (?:the |a )?(.{1,80}))?$""")
        private val closing = Regex("""(?i)^close(?: (?:it|this|that|the (?:sheet|menu|page|window|popup|dialog|panel)))?$""")
        private val routing = Regex("""(?i)^(?:get|show)(?: me)? (?:the )?(?:directions|route|way)(?: (?:to|for) (.{1,60}))?$""")
        private val looking = Regex("""(?i)^(?:find|look for) (?:the |a )?(.{1,120})$""")
        private val otherVerb =
            Regex("""(?i)^(?:tell|read|call|remind|set|send|ask|wait|say|check|take|make|translate|summari[sz]e|what|how|why|when|where|is|are|do|copy|delete|remove|buy|pay|order|if|repeat|keep|return|lock|unlock|switch|turn|go|scroll|swipe|open|show|find|look|get|give|don.t|not)\b""")

        /** Things people say as the next step without “click”: “start it”, “turn on Traffic”, “25 times 4”. */
        private fun everyday(part: String, before: List<Step>): List<Step>? {
            summing.matchEntire(part)?.let { m -> KeyPad.parse(m.groupValues[1])?.let { k -> return listOf(Keys(if (k.last() == "=") k else k + "=", true)) } }
            if (Regex("(?i)^(?:add|subtract|multiply|divide) ").containsMatchIn(part)) KeyPad.parse(part)?.let { return listOf(Keys(if (it.last() == "=") it else it + "=", true)) }
            // “Type 12 plus 30” may be meant for a text box, which is found out on the page itself.
            val calculator = (before.firstOrNull() as? Launch)?.app?.contains("calc", true) == true
            if (calculator || !writing.matches(part)) keying.matchEntire(part)?.let { m -> KeyPad.parse(m.groupValues[1])?.let { return listOf(Keys(it, false)) } }
            turning.matchEntire(part)?.groupValues?.let { g -> return listOf(Switch(g[2] + g[3], (g[1] + g[4]).equals("on", true))) }
            if (closing.matches(part)) return listOf(Close)
            doing.matchEntire(part)?.groupValues?.let { return listOf(Do(it[1].lowercase(), it[2].trim().replace(Regex("(?i)^(?:my )?(?:voice|audio|sound)(?: recording| note)?$"), "recording"))) }
            playing.matchEntire(part)?.let { return listOf(Play(it.groupValues[1].takeUnless { n -> n.lowercase() in pointing }.orEmpty())) }
            routing.matchEntire(part)?.let { m ->
                val to = m.groupValues[1]
                return listOfNotNull(if (to.isEmpty() || to.lowercase() in pointing) null else named(to.replaceFirst(Regex("(?i)^the "), ""), Kind.TAP) ?: return null, Click("Directions"))
            }
            looking.matchEntire(part)?.let { return listOf(Search(it.groupValues[1])) }
            return null
        }

        /** “Click on Settings then Audio quality” */
        private fun bare(part: String, before: Step?): Step? =
            if (before !is Click && before !is Keys || part.split(' ').size > 4 || otherVerb.containsMatchIn(part)) null
            else Click(part.trim('"', '“', '”').replaceFirst(Regex("(?i)^(?:on )?(?:the )?"), ""))

        /** What follows “open App and …” when it needs more than clicks. */
        fun everyday(raw: String): ClickTask? =
            parse(raw, true)
                ?.takeIf { it.steps.first() is Launch }

        /** Splits at the verbs, but leaves “rock and open air” whole inside dictated text. */
        private fun split(text: String): List<String> {
            val out = mutableListOf<String>()
            var from = 0
            var glue = ""
            fun add(part: String) {
                val last = out.lastOrNull()
                if (
                    last != null &&
                        glue.trim().equals("and", true) &&
                        (writing.matches(last) || say.matches(last) && !send.matches(last)) &&
                        literal.matches(part) &&
                        !find.matches(part)
                )
                    out[out.lastIndex] = last + glue + part
                else out += part
            }
            for (hit in join.findAll(text)) {
                add(text.substring(from, hit.range.first))
                glue = hit.value
                from = hit.range.last + 1
            }
            add(text.substring(from))
            return out.map { it.trim() }.filter { it.isNotEmpty() }
        }

        fun parse(raw: String, loose: Boolean = false): ClickTask? {
            val text = kholo.replace(raw.trim().trimEnd('.', '!', '?', ',').replace(Regex("""\s+"""), " ")) { "open ${it.groupValues[1]} then " }
            if (text.length !in 3..400 || NumberCommand.parse(text) != null) return null
            // One typed line with Enter already has its own careful path.
            if (KeyboardRequest.text(text) != null || KeyboardRequest.only(Commands.clean(text))) return null
            val parts =
                split(text).let { all ->
                    if (!loose) all
                    else all.flatMap { p -> if (writing.matches(p) || say.matches(p)) listOf(p) else p.split(looseJoin).map { it.trim() }.filter { it.isNotEmpty() } }
                }
            if (parts.isEmpty() || parts.size > 10) return null
            val steps = mutableListOf<Step>()
            for ((i, part) in parts.withIndex()) {
                val typed = steps.lastOrNull() is Write
                val cart = adding.matchEntire(part)?.groupValues
                val said = if (loose && i > 0) everyday(part, steps) else null
                when {
                    said != null -> steps += said
                    // In an app that was just opened, “press 5” is the key with a 5 on it.
                    loose && i > 0 && click.matchEntire(part)?.groupValues?.get(2)?.matches(Regex("""\d{1,2}""")) == true ->
                        steps += Click(click.matchEntire(part)!!.groupValues[2])
                    cart != null && i > 0 -> {
                        val it = Regex("(?i)(?:(?:it|this|that|item|product|one)(?: (?:item|product|one))?)?").matches(cart[1])
                        steps += Add(if (it) "" else cart[1], cart[2].lowercase())
                    }
                    i > 0 && liking.matches(part) -> steps += Click(part.substringBefore(' ').replaceFirstChar { it.uppercase() })
                    i > 0 && commenting.matches(part) -> {
                        steps += Click("Comment")
                        steps += Write(commenting.matchEntire(part)!!.groupValues[1].trim('"', '“', '”'))
                        steps += Send
                    }
                    typingIn.matches(part) -> steps += Search(typingIn.matchEntire(part)!!.groupValues[1].trim('"', '“', '”'))
                    i > 0 && theirPage.matches(part) && steps.any { it is Search } -> steps += Visit("")
                    i > 0 && somePage.matches(part) -> steps += Visit(somePage.matchEntire(part)!!.groupValues[1])
                    enter.matches(part) -> steps += Submit(false)
                    find.matches(part) ->
                        steps +=
                            if (typed || part.contains("keyboard", true) || i == 0 && part.startsWith("search", true))
                                Submit(true)
                            else Click("Search")
                    typed && sending.matches(part) -> steps += Send
                    unfollow.matches(part) -> {
                        val name = unfollow.matchEntire(part)!!.groupValues[1].ifBlank { "this" }
                        steps += Unfollow(if (person.matches(name)) "" else name.trim('"', '“', '”').removePrefix("@"))
                    }
                    send.matches(part) -> if (typed) steps += Send else return null
                    message.matches(part) && (i > 0 || part.startsWith("open", true)) -> steps += Message
                    // “Press 25 times 4” in an app that was just opened.
                    i > 0 && click.matchEntire(part)?.let { KeyPad.parse(it.groupValues[2]) } != null -> steps += Keys(KeyPad.parse(click.matchEntire(part)!!.groupValues[2])!!, false)
                    else -> steps += step(part, i) ?: (if (loose) bare(part, steps.lastOrNull()) else null) ?: return null
                }
                // “Then send hello” both types it and sends it.
                if (i > 0 && !send.matches(part) && !message.matches(part) && say.matches(part)) steps += Send
            }
            val social = steps.any { it is Follow || it is Message || it is Unfollow }
            // “Open Clock and click on Timer”, but not “open Chrome and open YouTube”.
            val pressed = parts.drop(1).any { click.matches(it) || hindi.matches(it) || adding.matches(it) || liking.matches(it) || commenting.matches(it) }
            // Opening something among the results, or going back and on again, needs the page itself.
            val returns = steps.any { it is Back } && steps.any { it is Click }
            val intoSearch = parts.any(typingIn::matches)
            val further = intoSearch || steps.any { it is Visit } || steps.indexOfFirst { it is Search }.let { at -> at >= 0 && steps.drop(at + 1).any { it is Click } }
            val good =
                when (val first = steps.first()) {
                    is Click -> true
                    is Submit -> steps.size == 1 && first.search
                    is Follow -> first.name.isEmpty() || steps.size > 1 || !advice.containsMatchIn(first.name)
                    is Write -> steps.any { it is Submit || it is Send }
                    is Unfollow -> steps.size > 1 || first.name.isEmpty() || !Regex("(?i) (?:on|in) ").containsMatchIn(first.name)
                    is Message -> steps.any { it is Write }
                    // One switch, search or button already has a quicker way.
                    is Launch -> if (loose) steps.size > 2 || steps.size == 2 && steps[1].let { it is Keys || it is Do || it is Play || it is Switch || it is Click && it.order != 0 } else steps.size > 1 && (social || pressed || returns || further && !direct.matches(first.app))
                    is Search -> steps.size > 1 && (social || (pressed || further) && placed.containsMatchIn(first.query) && !direct.matches(first.query.substringAfterLast(" on ").substringAfterLast(" in ")))
                    else -> false
                }
            return if (good) ClickTask(steps) else null
        }

        private fun step(part: String, i: Int): Step? {
            fun followed(name: String): Follow? {
                val bare = name.trim().trim('"', '“', '”')
                if (person.matches(bare)) return Follow("")
                return if (another.containsMatchIn(bare)) null else Follow(bare)
            }
            follow.matchEntire(part)?.let { return followed(it.groupValues[1].ifBlank { "this" }) }
            followHindi.matchEntire(part)?.let { return followed(it.groupValues[1]) }
            click.matchEntire(part)?.let {
                return named(
                    it.groupValues[2],
                    when (it.groupValues[1].trim().lowercase()) {
                        "double" -> Kind.DOUBLE
                        "long" -> Kind.HOLD
                        else -> Kind.TAP
                    },
                )
            }
            hindi.matchEntire(part)?.let { return named(it.groupValues[1], Kind.TAP) }
            writing.matchEntire(part)?.let {
                return Write(it.groupValues[1].replaceFirst(typing, "").trim('"', '“', '”').ifBlank { return null })
            }
            query.matchEntire(part)?.let { return Search(it.groupValues[1].trim('"', '“', '”')) }
            open.matchEntire(part)?.let {
                return if (i == 0) Launch(it.groupValues[1]) else named(it.groupValues[1], Kind.TAP)
            }
            // Only a request that has already begun may use the short forms.
            if (i == 0) return null
            say.matchEntire(part)?.let { return Write(it.groupValues[1].replaceFirst(typing, "")) }
            if (part.matches(Regex("(?i)(?:go )?back"))) return Back
            if (part.matches(Regex("(?i)scroll (?:up|down)(?: a (?:bit|little))?")))
                return Scroll(part.contains("down", true))
            return more.matchEntire(part)?.let { named(it.groupValues[1], Kind.TAP) }
        }

        private val private =
            Regex("""(?i)\b(?:password|passcode|pin|otp|cvv|cvc|card number|bank|upi|security code|verification code|2fa)\b""")

        /** Fields that only the person holding the phone should fill in. */
        fun secret(field: String) = private.containsMatchIn(field)

        /** 2 is a button that follows, 1 says they are followed already, 0 is neither. */
        fun followState(label: String): Int {
            val a = key(label)
            return when {
                a == "follow" || a.startsWith("follow ") && !a.startsWith("follow up") -> 2
                a == "following" || a == "requested" || a == "unfollow" || a.startsWith("following ") || a.startsWith("unfollow ") -> 1
                else -> 0
            }
        }

        private val posts = setOf("post", "comment", "reply", "publish", "post comment", "send comment", "पोस्ट करें", "publicar", "comentar", "publier", "posten", "kirim")

        /** The button under a comment box says Post more often than Send. */
        fun postButton(label: String) = key(label) in posts

        private val sends = Regex("""^send(?: (?:message|now|button|btn|sms|mms|text message|text|dm|reply|icon|view))*$""")

        fun sendButton(label: String, id: String) =
            sends.matches(key(label)) ||
                sends.matches(key(id.substringAfterLast('/').replace('_', ' '))) &&
                    !Regex("(?i)gift|money|file|photo|location").containsMatchIn(label)

        private fun named(raw: String, kind: Kind): Click? {
            var name = raw.trim().trim('"', '“', '”', '\'')
            if (elsewhere.containsMatchIn(name) || another.containsMatchIn(name)) return null
            if (Commands.clean(name) in pointing) return Click("", 0, kind)
            var order = 0
            ordinal.matchEntire(name)?.let {
                order = orders.indexOf(it.groupValues[1].lowercase()) + 1
                if (order == 0) order = -1
                name = it.groupValues[2]
            }
            // “This Send button” still names a control.
            name = name.replaceFirst(Regex("(?i)^(?:this|that|the|my) "), "")
            return if (name.length in 1..110) Click(name, order, kind) else null
        }

        private val heavy =
            Regex(
                """(?i)\b(?:pay|payment|buy|purchase|order|checkout|transfer|withdraw|delete|erase|wipe|reset|remove|uninstall|install|allow|grant|authori[sz]e|subscribe|password|passcode|pin|otp|cvv|bank|unlock|sign out|log ?out|block)\b"""
            )

        private val acting =
            Regex(
                """(?i)\b(?:add|like|love|react|follow|send|post|share|save|play|pause|next|previous|skip|plus|minus|more|less|increase|decrease|remove|delete|submit|confirm|order|buy|pay|call|dial|record|start|stop|upload|download|vote|join|leave|request|apply|redeem|subscribe|mute|accept|decline|book|bid|repeat|shuffle)\b|[+−]"""
            )

        /** Pressing one of these twice could do it twice. */
        /** Only the control that opens or runs a search, however it was named. */
        fun searches(name: String) = Words.search(name.replace(role, ""))

        private val anyone = setOf("one", "result", "results", "item", "product", "link", "option", "video", "post", "photo", "picture", "listing", "entry", "card", "song", "row", "thing", "account", "person", "profile", "match", "suggestion", "recording", "place", "restaurant", "cafe", "hotel", "shop", "store", "note", "file", "track", "album", "playlist", "reel", "short", "clip", "game", "book", "article", "email", "mail", "chat", "conversation", "message", "alarm", "city")

        /** “The second one” points at a place in a list, not at a word. */
        fun counted(step: Click) = step.order != 0 && key(step.name) in anyone

        private val again =
            mapOf(
                "start" to listOf("Start", "Begin", "Play", "Resume"),
                "stop" to listOf("Stop", "Done", "End", "Pause"),
                "pause" to listOf("Pause", "Stop"),
                "resume" to listOf("Resume", "Continue", "Play", "Start"),
                "reset" to listOf("Reset", "Clear"),
                "record" to listOf("Record", "Start recording", "New recording", "Start"),
            )

        fun short(verb: String) = again[verb] ?: listOf(verb)

        fun whole(verb: String, thing: String): List<String> =
            if (verb == "record" || thing.equals("recording", true) && verb == "start") listOf("Start recording", "Record", "Record audio", "New recording")
            else if (thing.equals("recording", true) && verb == "stop") listOf("Stop recording", "Stop", "Finish recording", "Save", "Done")
            else listOf(if (thing.isEmpty()) verb else "$verb $thing")

        private val single =
            Regex(
                """(?i)\b(?:like|love|react|follow|unfollow|send|post|share|save|submit|confirm|order|buy|pay|call|dial|remove|delete|upload|download|vote|join|leave|request|apply|redeem|subscribe|accept|decline|book|bid|skip|next|previous|plus|minus|more|less|increase|decrease|repeat|shuffle|mute|play)\b|\badd(?:$| (?:.+ )?to\b| (?:friend|contact|item|more|one)\b)|[+−]"""
            )

        /**
         * Pressing one of these twice could send, buy or undo something without a sign on the page.
         * The words are English, so on a phone in another language no button counts as harmless.
         */
        fun once(label: String) =
            single.containsMatchIn(label) || android.content.res.Resources.getSystem().configuration.locales[0].language != "en"

        fun acts(label: String) = acting.containsMatchIn(label)

        /** Money, permissions, secrets and anything that can’t be undone always get a question. */
        fun serious(label: String) = heavy.containsMatchIn(label)

        // “Click on WhatsApp and send hello to…” belongs to the messaging commands.
        private val another =
            Regex(
                """(?i)\b(?:and|then) (?:send|open|share|search|find|play|pause|call|message|text|reply|read|draw|show|tell|ask|turn|set|take|copy|paste|attach|upload|download)\b"""
            )

        private val gap = Regex("""[^\p{L}\p{N}]+""")

        private fun key(s: String) = Commands.clean(s).replace(gap, " ").trim()

        /** “7 am” and “7:00 AM” are the same time. */
        private fun clock(text: String) = text.replace(' ', ' ').replace(Regex("""(?i)\b(\d{1,2}) ?([ap])\.?m\b\.?""")) { "${it.groupValues[1]}:00 ${it.groupValues[2]}m" }

        /** Names people use for a button that shows another word, or only a symbol. */
        private val same =
            listOf(
                "more options|more|menu|overflow menu|three dots|3 dots|three dot menu|options|teen dot",
                "log out|logout|sign out|signout",
                "log in|login|sign in|signin",
                "ok|okay",
                "attach|attachment|attachments|attach file|add attachment|paperclip",
                "next|next track|next song|skip to next|skip",
                "previous|previous track|previous song|last song|skip to previous",
                "like|heart|favorite|favourite|add to favorites|add to favourites",
                "add to cart|add to bag|add to basket|add to trolley",
                "navigate up|back|go back|back arrow",
                "emoji|emojis|smiley|smileys|stickers and emojis",
            ).flatMap { row -> row.split('|').let { all -> all.map { it to all } } }.toMap()

        private val small = setOf("the", "a", "an", "it", "to", "this", "that", "my", "of")

        private val mine = setOf("profile", "account", "my profile", "my account", "avatar", "profile picture")
        private val whose = Regex("""(?i)\baccount (?:and|&) settings\b|^signed in as\b""")

        /** How well a visible label answers the spoken name. Zero means it doesn’t. */
        fun score(label: String, wanted: String, id: String = ""): Int {
            KeyPad.sign(wanted.replace(role, ""))?.let { if (KeyPad.sign(label) == it) return 98 }
            val a = key(clock(label))
            val full = key(clock(wanted))
            val bare = key(clock(wanted.replace(role, "")))
            if (bare in mine && whose.containsMatchIn(label)) return 90
            if (bare == "record" && whole("record", "").any { key(it) == a }) return 90
            if (full.isEmpty()) return 0
            if (a == full) return 100
            if (a.isNotEmpty() && a == bare) return 96
            if (bare.isEmpty()) return 0
            if (same[full]?.contains(a) == true || same[bare]?.contains(a) == true) return 88
            val slug = key(id.substringAfterLast('/').replace('_', ' '))
            if (slug.isNotEmpty() && (slug == full || slug == bare)) return 84
            if (a.isEmpty()) return 0
            val words = a.split(' ')
            val want = bare.split(' ')
            // Long text that merely mentions the word is a weak answer.
            val fit = (12 * want.size / words.size.coerceAtLeast(1)).coerceAtMost(12)
            if (a.startsWith("$bare ")) return 74 + fit
            if (want.all { it in words }) return 60 + fit
            if (want.all { w -> w.length > 2 && words.any { it.startsWith(w) } }) return 50 + fit
            // One slip of speech recognition is fine. Another number is another control.
            if (bare.length >= 5 && a.filter(Char::isDigit) == bare.filter(Char::isDigit)) {
                val far = distance(a, bare)
                if (far <= 1) return 48
            }
            // “Archive it” and “contact the driver”: small words are often said and never written on a button.
            val core = want.filter { it !in small || it in words }
            if (core.size < want.size && core.isNotEmpty()) return (score(label, core.joinToString(" "), id) - 2).coerceAtLeast(0)
            return 0
        }

        private fun distance(a: String, b: String): Int {
            var row = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val next = IntArray(b.length + 1)
                next[0] = i
                for (j in 1..b.length)
                    next[j] =
                        minOf(
                            row[j] + 1,
                            next[j - 1] + 1,
                            row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                        )
                row = next
            }
            return row[b.length]
        }
    }
}

/** Finds each named control on the live screen, sends the cursor there and presses it. */
internal class Clicker(
    private val sky: Sky,
    private val screen: Screen,
    asked: String = "",
    private val ask: (suspend (String) -> Pair<Reply.Kind, String>?)? = null,
) {
    open class Stop(message: String) : Exception(message)

    /** Blu doesn’t know the way from here. Nothing was refused, so the model may look for one. */
    open class Lost(message: String) : Stop(message)

    private class Missing(message: String) : Lost(message)

    /** Nothing was pressed, because the page changed under the cursor. Looking again is safe. */
    private class Moved(message: String) : Lost(message)

    private var asked = 0

    /** Asks for help with [missing] and waits. Without an answer the task stops where it is. */
    private suspend fun help(missing: Stop, prompt: String): Pair<Reply.Kind, String> {
        val question = ask
        if (question == null || asked++ >= 3) throw missing
        val reply = question(prompt) ?: throw missing
        check()
        // The question sat above the app. Let the page take the front again.
        screen.settle(1500) { root() != null }
        return reply
    }


    private class Target(val label: String, val rect: Rect, val node: Node?, val sure: Boolean)

    companion object {
        const val PROTECTED = "I don’t click in Settings, payment or password apps. Please tap that one yourself."
    }

    private fun live() = sky.unlocked && !sky.guide && sky.screen === screen

    private fun root(): Node? =
        screen.root()?.takeIf {
            it.packageName?.toString()?.let { p -> p != sky.packageName && !Commands.protectedPackage(p) } == true
        }

    private fun check() {
        if (!live()) throw Stop("Stopped.")
    }

    suspend fun run(task: ClickTask): String {
        // The request may have been typed inside Freefall. Return to the app behind it.
        if (screen.root()?.packageName?.toString() == sky.packageName) {
            sky.ui?.moveTaskToBack(true)
            screen.settle(3200) { root() != null }
        }
        screen.clearTop()
        if (root() == null) screen.settle(2500) { root() != null }
        if (root() == null) {
            val front = screen.root()?.packageName?.toString()
            throw Stop(
                if (front != null && Commands.protectedPackage(front)) PROTECTED
                else "Open the app or page you want me to click in."
            )
        }
        known = false
        try {
            for ((i, step) in task.steps.withIndex()) {
                currentCoroutineContext().ensureActive()
                check()
                // The last step already waited for its page, so only let it settle.
                if (i > 0) screen.awaitUpdate(70)
                when (step) {
                    is ClickTask.Click -> if (step.kind == ClickTask.Kind.TAP && Here.alias(step.name) != null) go(ClickTask.Go(step.name, Here.alias(step.name)!!.labels.toList())) else {
                        // With words already in the box, the Search button means “run it”.
                        if (step.kind == ClickTask.Kind.TAP && ClickTask.searches(step.name)) {
                            // The page may hide its search, or need two presses to reach the box.
                            if (task.steps.getOrNull(i + 1) is ClickTask.Write) reach()
                            else if (filled()) submit(true)
                            else if (look(step).isEmpty()) reach()
                            else click(step)
                        } else click(step)
                        searched = ""
                    }
                    is ClickTask.Scroll ->
                        if (!scroll(step.down)) throw Lost("There’s nothing more to scroll here.")
                    is ClickTask.Write -> {
                        // “Message hello” on a profile first has to open the chat.
                        if (task.steps.getOrNull(i + 1) is ClickTask.Send) composer()
                        // Late results can close the search box that was just opened.
                        val before = task.steps.getOrNull(i - 1)
                        if (before is ClickTask.Click && ClickTask.searches(before.name) && !screen.settle(700) { box() != null }) reach()
                        write(step.text)
                    }
                    is ClickTask.Submit -> submit(step.search)
                    is ClickTask.Search -> search(step.query, task.steps.getOrNull(i + 1) is ClickTask.Follow)
                    is ClickTask.Follow -> if (!follow(step.name)) known = true
                    is ClickTask.Launch ->
                        if (searched.isEmpty()) screen.awaitUpdate(400)
                        // The app was opened with the question, so its answers are on the way.
                        else until(5000, 1500) { cards().isNotEmpty() || look(ClickTask.Click(searched)).isNotEmpty() }
                    is ClickTask.Visit -> visit(step.name)
                    is ClickTask.Add -> add(step)
                    is ClickTask.Go -> go(step)
                    is ClickTask.Choose -> choose(step.order, step.cheapest)
                    ClickTask.Checkout -> checkout()
                    is ClickTask.Remove -> remove(step)
                    is ClickTask.Keys -> keys(step.signs, step.fresh)
                    is ClickTask.Switch -> switch(step.name, step.on, step.hunt)
                    is ClickTask.Do -> perform(step.verb, step.thing)
                    is ClickTask.Play -> play(step.name)
                    ClickTask.Close -> close()
                    is ClickTask.Unfollow -> unfollow(step.name)
                    ClickTask.Message -> message()
                    ClickTask.Send -> send(typed, comment = (task.steps.getOrNull(i - 2) as? ClickTask.Click)?.name.equals("comment", true))
                    ClickTask.Back -> {
                        screen.acted()
                        screen.performGlobalAction(
                            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
                        )
                        screen.awaitUpdate(700)
                    }
                }
            }
        } finally {
            screen.cursor.rest()
        }
        if (unseen.isNotEmpty() && task.steps.last().let { it is ClickTask.Click || it is ClickTask.Play || it is ClickTask.Do } && ClickTask.once(unseen)) return "I pressed ${unseen.take(40)}, but the page didn’t change."
        return when (val last = task.steps.last()) {
            is ClickTask.Send -> "Sent."
            is ClickTask.Add ->
                if (known) "It’s already in your ${last.place}."
                else if (unseen.isNotEmpty()) "I pressed ${unseen.take(40)}. Please check your ${last.place}."
                else "Added to your ${last.place}. Please check it before you order."
            is ClickTask.Go -> if (known) "You’re already there." else "Here’s ${last.title}."
            is ClickTask.Choose -> "Opened ${chosen.ifEmpty { "it" }.take(60)}."
            is ClickTask.Remove -> "Removed from your ${last.place}."
            ClickTask.Checkout -> "You’re at checkout. Check the details and pay yourself."
            is ClickTask.Unfollow -> "Unfollowed."
            is ClickTask.Search -> "I entered your search."
            is ClickTask.Follow -> if (known) "You already follow them." else "Followed."
            is ClickTask.Keys -> if (answer.isEmpty()) "Done." else "Done. It says $answer."
            is ClickTask.Switch -> if (known) "It’s already ${if (last.on) "on" else "off"}." else "Turned ${if (last.on) "on" else "off"} ${last.name}."
            is ClickTask.Click -> if (task.steps.size == 1) "Clicked ${last.name}." else "Done."
            else -> "Done."
        }
    }

    private var typed = ""
    private var answer = ""
    private var chosen = ""
    private var known = false
    private var searched = asked

    private suspend fun page(): List<Node> =
        Reading.read {
            root()?.let { screen.nodes(it) }.orEmpty().filter { it.isEnabled && it.isVisibleToUser && !it.rect().isEmpty }
        }

    private suspend fun outline() =
        page().let { all -> Reading.read { all.map { Triple(it.label(), it.rect(), it.isSelected || it.isCheckable && it.isChecked) } } }

    private suspend fun fields() = page().filter { it.isEditable && !it.isPassword }

    private suspend fun filled() = fields().any { it.isFocused && it.typed().isNotEmpty() && searches(it) }

    /** Waits up to [limit], but not on a page that stopped changing [still] ago. An empty page may be loading. */
    private suspend fun until(limit: Long, still: Long, done: suspend () -> Boolean): Boolean {
        fun now() = android.os.SystemClock.elapsedRealtime()
        var last = outline()
        var since = now()
        var over = false
        val good =
            screen.settle(limit) {
                if (done()) return@settle true
                val seen = outline()
                if (seen != last) {
                    last = seen
                    since = now()
                }
                over = now() - since >= if (seen.size < 4) maxOf(still, 3500L) else still
                over
            }
        return good && !over
    }

    private fun Node.typed() = if (isShowingHintText) "" else text?.toString().orEmpty().trim()

    private fun about(node: Node) =
        listOf(node.label(), node.hintText.text(), node.viewIdResourceName.text().substringAfterLast('/').replace('_', ' '))
            .joinToString(" ")

    private suspend fun submit(search: Boolean) {
        var field: Node? = null
        screen.settle(1800) {
            field = fields().singleOrNull { it.isFocused }
            field?.typed()?.isNotEmpty() == true
        }
        val node = field
        val text = node?.typed().orEmpty()
        if (text.isNotEmpty() && (search || node?.let(::searches) == true)) {
            screen.cursor.press()
            if (screen.submitSearch(text)) return
        } else if (node != null && text.isNotEmpty()) {
            val before = outline()
            screen.cursor.fly(node.rect())
            screen.cursor.press()
            if (screen.submitEditor(node, node.text.text(), false)) {
                screen.settle(1600) { outline() != before }
                return
            }
            // The key itself, as asked.
            if (screen.keyboardOpen && screen.tapEnterKey(search = false)) {
                screen.settle(1600) { outline() != before }
                return
            }
        }
        // Some pages only offer a button.
        val button =
            look(ClickTask.Click("Search")).filter {
                it.node?.isEditable != true && ClickTask.score(it.label, "Search") >= 96 &&
                    // The Search tab at the bottom starts over instead of searching.
                    (text.isEmpty() || it.rect.top < screen.resources.displayMetrics.heightPixels * .8f)
            }
        if (button.isNotEmpty()) return click(ClickTask.Click("Search"), button.last())
        if (text.isEmpty()) throw Stop("Type something first.")
        // Pages without a Search key list their results while the words are typed.
        if (!search || page().none { !it.isEditable && who(it, text) > 0 })
            throw Lost("I typed it, but this page has no Search or Enter.")
    }

    private fun searches(node: Node) =
        about(node).contains("search", true) || Words.searchBar(node.hintText.text()) ||
            Words.searchId(node.viewIdResourceName.text().substringAfterLast('/'))

    private suspend fun box(query: String = ""): Node? =
        fields().let { all ->
            all.firstOrNull(::searches)
                ?: all.firstOrNull { query.isNotEmpty() && Words.same(it.typed(), query) }
                // A box for a comment or a message is never the place to search.
                ?: all.singleOrNull { it.isFocused && !Words.writing(about(it)) }
        }

    /** Finds the way to a box to search in, from whatever page the app was left on. */
    private suspend fun reach() {
        val pkg = root()?.packageName?.toString() ?: throw Stop("The screen changed.")
        val messenger = pkg in SocialApps.chats
        val way = WayBack(screen, pkg, messenger)
        // Only the list of chats has the search that finds everybody.
        if (messenger) for (turn in 0..6) if (!(way.hasArrow() && way.up()) && !way.tab()) break
        // A search tab often opens a page with the real box on it.
        val pressed = mutableSetOf<String>()
        val touched = mutableSetOf<String>()
        // Everything that was there when something was pressed. A second press would undo a slow first one.
        val known = mutableSetOf<String>()
        fun key(node: Node) = node.viewIdResourceName.text() + node.rect()
        var read = false
        // After a press the page gets longer to answer than after a step that was seen to work.
        var patience = 1100L
        for (round in 0..15) {
            if (box() != null) break
            check()
            screen.clearTop()
            var openers = emptyList<Node>()
            until(if (round == 0) 6500 else 3200, patience) {
                openers = page().let { all -> Reading.read { searchOpeners(all) } }
                openers.any { key(it) !in known } || box() != null
            }
            if (box() != null) break
            val fresh = openers.firstOrNull { key(it) !in known }
            // The click was accepted and nothing opened. A finger on the glass is different.
            val deaf = if (fresh == null) openers.firstOrNull { key(it) in pressed && key(it) !in touched } else null
            val opener = fresh ?: if (deaf == null) openers.firstOrNull { key(it) !in pressed } else null
            if (opener != null) {
                pressed += key(opener)
                known += openers.map(::key)
                patience = 900
                try {
                    click(ClickTask.Click("Search"), Target("Search", opener.rect(), opener, true), true)
                } catch (e: Moved) {
                    screen.awaitUpdate(160)
                }
            } else if (deaf != null) {
                touched += key(deaf)
                patience = 1500
                val at = deaf.rect()
                screen.inject(Touch("tap", listOf(at.centerX(), at.centerY()), 60L), deaf.windowId, pkg)
            } else {
                // An icon without a name can still be read off the screen.
                val seen = if (read || way.hasArrow()) null else screen.seenSearch().also { read = true }
                if (seen != null) {
                    click(ClickTask.Click("Search"), Target("Search", seen, null, true), true)
                } else if (way.step()) {
                    pressed.clear()
                    touched.clear()
                    known.clear()
                    patience = 420
                } else {
                    val (kind, name) = help(Missing("I can’t see Search here."), "I can’t see Search here. What should I click instead?")
                    if (kind == Reply.Kind.SKIP) return
                    if (kind == Reply.Kind.NAME) click(ClickTask.Click(name))
                    read = false
                }
            }
        }
    }

    private suspend fun search(query: String, person: Boolean = false) {
        reach()
        val field = box()
        if (field != null)
            try {
                write(query, field)
            } catch (e: Lost) {
                // Late results can replace the page just as the first letter goes in.
                screen.awaitUpdate(300)
                reach()
                write(query, box() ?: throw e)
            }
        else if (!screen.typeSearch(query)) throw Lost("I can’t find the search box here.")
        // Apps swap the box for another while it opens, and the words can be lost with it.
        for (again in 0..1) {
            if (screen.settle(1200) { fields().any { Words.same(it.typed(), query) } }) break
            box()?.takeIf { it.typed().isEmpty() }?.let { write(query, it) } ?: break
        }
        if (fields().none { Words.same(it.typed(), query) } && box() != null && !screen.typeSearch(query, known = true))
            throw Lost("The search box didn’t keep what I typed.")
        searched = query
        // Many apps list the account while the name is typed. Submitting would leave that list.
        if (person && screen.settle(2200) { people(query, emptySet()).any { it.rank > 10 } }) return
        screen.submitSearch(query)
        screen.awaitUpdate(250)
    }

    private fun squash(text: String) =
        text.lowercase().filter { it.isLetterOrDigit() || Character.getType(it).let { t -> t == 6 || t == 8 } }

    /** 3 is the same username, 2 the same name, 1 somebody similar and 0 somebody else. */
    private fun who(node: Node, name: String): Int {
        val label = node.label()
        if (label.isBlank()) return 0
        val want = squash(name)
        return label.split('\n', ',', '·', '•', '|').maxOf { part ->
            val said = part.trim()
            when {
                want.isEmpty() || said.isEmpty() -> 0
                // Usernames have no spaces or capitals. A display name can belong to anybody.
                squash(said) == want -> if (' ' in said || said != said.lowercase()) 2 else 3
                ClickTask.score(said, name) >= 60 -> 1
                else -> 0
            }
        }
    }

    private class Person(val target: Target, val rank: Int, val exact: Boolean, val lines: List<String>)

    /** Rows for [name] below the search box. An account has more to say than a suggested search. */
    private suspend fun people(name: String, skip: Set<String>): List<Person> {
        val all = page()
        return Reading.read {
            val top = all.filter { it.isEditable }.maxOfOrNull { it.rect().bottom } ?: 0
            val found =
                all.filter { !it.isEditable && it.rect().top >= top && ClickTask.followState(it.label()) == 0 }
                    .map { it to who(it, name) }
                    .filter { it.second > 0 }
                    .groupBy { (press(it.first) ?: it.first).rect() }
                    .map { (_, group) ->
                        val (node, match) = group.maxBy { it.second }
                        val row = press(node) ?: node
                        val lines =
                            (screen.nodes(row).map { it.label() } + node.label().split('\n', ',', '·', '•'))
                                .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                        val rich = lines.size - (if (node.label() in lines && lines.size > 1 && node.label().contains(Regex("[\n,·•]"))) 1 else 0) > 1
                        val rank = if (rich && match > 1) 10 + match else if (match > 1) 5 + match else match
                        Person(Target(node.label(), node.rect(), node, match > 1), rank, match > 1, lines)
                    }
                    .filter { "${it.target.label}|${it.target.rect.top}" !in skip }
            val best = found.maxOfOrNull { it.rank } ?: 0
            found.filter { it.rank == best }.sortedBy { it.target.rect.top }
        }
    }

    private val sections = setOf("accounts", "people", "users", "profiles", "channels", "अकाउंट", "लोग", "cuentas", "personas", "contas", "pessoas", "akun", "orang", "comptes", "personnes", "konten", "personen")

    private class Button(val node: Node, val state: Int, val match: Int)

    /** Follow buttons on this page. [match] says whether the row or the page belongs to [name]. */
    private suspend fun buttons(name: String, also: List<String> = emptyList()): List<Button> {
        val all = page()
        return Reading.read {
            val state =
                all.filter { !it.isEditable }.map { it to ClickTask.followState(it.label()) }
                    .filter { (n, s) -> s == 2 || s == 1 && !counted(n) }
                    .distinctBy { (n) -> (press(n) ?: n).rect() }
                    .sortedBy { (n) -> n.rect().top }
            // A profile shows its own button first, then other people to follow.
            val heading =
                if (all.any { it.isEditable && it.typed().isNotEmpty() }) 0
                else state.firstOrNull()?.let { (first) ->
                    all.filter { it.rect().top <= first.rect().top && ClickTask.followState(it.label()) == 0 }
                        // The row that opened this page may have shown a username the page repeats instead.
                        .maxOfOrNull { n -> maxOf(who(n, name), also.maxOfOrNull { who(n, it) }?.takeIf { it > 1 } ?: 0) }
                } ?: 0
            state.mapIndexed { i, (node, s) ->
                val row =
                    generateSequence(node.parent) { it.parent }.take(4)
                        .takeWhile { r -> screen.nodes(r).count { ClickTask.followState(it.label()) > 0 && !counted(it) } <= 1 }
                        .maxOfOrNull { r -> screen.nodes(r).filter { !it.isEditable && ClickTask.followState(it.label()) == 0 }.maxOfOrNull { who(it, name) } ?: 0 } ?: 0
                val own = who(node, name).coerceAtLeast(if (ClickTask.score(node.label().substringAfter(' ', ""), name) >= 60) 1 else 0)
                Button(node, s, if (name.isEmpty()) 3 else maxOf(row, own, if (i == 0) heading else 0))
            }
        }
    }

    /** “210 following” is a number on a profile, not a button that says you follow them. */
    private fun counted(node: Node): Boolean {
        val id = node.viewIdResourceName.text().substringAfterLast('/')
        if (Regex("count|stat|following_container|following_label").containsMatchIn(id)) return true
        val row = node.parent ?: return false
        return row.childCount in 2..3 &&
            (0 until row.childCount).any { row.getChild(it)?.label()?.matches(Regex("""[\d.,\s]+[KMBkmb]?""")) == true }
    }

    /** Returns false when the account was followed before Blu got there. */
    private suspend fun follow(asked: String): Boolean {
        val name = asked.ifEmpty { searched }
        val opened = mutableSetOf<String>()
        val twice = mutableSetOf<String>()
        var lines = emptyList<String>()
        for (round in 0..7) {
            var found = emptyList<Button>()
            var rows = emptyList<Person>()
            screen.settle(if (round == 0 || opened.isNotEmpty()) 5000 else 3000) {
                found = buttons(name, lines).filter { it.match > 0 }
                rows = if (name.isEmpty()) emptyList() else people(name, opened)
                found.any { it.match > 1 } || rows.any { it.exact }
            }
            val best = found.maxOfOrNull { it.match } ?: 0
            // An exact account further down beats a similar name with a button.
            if (best > 1 || best == 1 && rows.none { it.exact }) {
                val mine = found.filter { it.match == best }
                val able = mine.filter { it.state == 2 }
                if (able.isEmpty()) return false
                val step = ClickTask.Click("Follow")
                val target = pick(step, able.map { Target(it.node.label(), it.node.rect(), it.node, true) })
                if (!tried(step, target, true)) continue
                val at = target.rect
                if (!screen.settle(3000) {
                    buttons(name, lines).none { it.state == 2 && it.match == best && Rect.intersects(it.node.rect(), at) }
                }) throw Stop("I pressed Follow, but it didn’t change. Please check.")
                return true
            }
            if (name.isEmpty()) break
            val tab =
                if (rows.any { it.exact && it.rank > 10 } || "tab" in opened) null
                else page().firstOrNull { Words.plain(it.label()) in sections && press(it) != null }
            if (tab != null) {
                opened += "tab"
                click(ClickTask.Click(tab.label()), Target(tab.label(), tab.rect(), tab, true), true)
                continue
            }
            if (rows.isEmpty()) {
                // The box can lose its words while it opens. Without them there is nothing to find.
                if (searched.isNotEmpty() && opened.isEmpty() && "again" !in twice && box()?.typed().isNullOrEmpty()) {
                    twice += "again"
                    search(searched, true)
                    continue
                }
                if (opened.isEmpty() && asked.isNotEmpty() && searched.isEmpty() && page().let { all -> all.any(::searches) || Reading.read { searchOpeners(all) }.isNotEmpty() }) {
                    search(name, true)
                    continue
                }
                break
            }
            val person = pick(ClickTask.Click(name), rows.map { it.target })
            opened += "${person.label}|${person.rect.top}"
            lines = rows.firstOrNull { it.target === person }?.takeIf { it.rank > 10 }?.lines.orEmpty()
            val row = "${person.label}|${person.rect.top}"
            val pressed = tried(ClickTask.Click(name), person, person.sure)
            // Opening the same row again is harmless, and a busy page can swallow the first press.
            if (!pressed || !until(2600, 1800) { page().none { "${it.label()}|${it.rect().top}" == row } } && twice.add(row)) opened -= row
        }
        val (kind, other) =
            help(Lost("I can’t see a Follow button here."), "I can’t see a Follow button here. Whose account is it?")
        return if (kind == Reply.Kind.SKIP) true else follow(if (kind == Reply.Kind.NAME) other else name)
    }

    private suspend fun writable() = fields().any { !about(it).contains("search", true) }

    private suspend fun message() {
        if (writable()) return
        click(ClickTask.Click("Message"))
        if (!screen.settle(5000) { writable() }) throw Lost("The chat didn’t open.")
    }

    /** Opens the chat of the profile on screen when there is nowhere to write yet. */
    private suspend fun composer() {
        if (until(1500, 500) { writable() }) return
        if (look(ClickTask.Click("Message")).size == 1) message()
    }

    /** Opens the page of [asked], or of whoever was searched for. */
    private suspend fun visit(asked: String) {
        val name = asked.ifEmpty { searched }
        if (name.isEmpty()) throw Lost("Whose profile should I open?")
        repeat(3) {
            // The page may already be theirs.
            if (box() == null && page().let { all -> Reading.read { all.any { n -> who(n, name) > 1 && n.rect().top < screen.dp(130) && press(n) == null } } }) return
            var rows = emptyList<Person>()
            until(6000, 1600) {
                rows = people(name, emptySet())
                rows.any { it.exact && it.rank > 10 }
            }
            if (rows.isEmpty()) {
                if (searched.isEmpty()) return@repeat search(name, true)
                throw Lost("I can’t find an account called $name here.")
            }
            val person = pick(ClickTask.Click(name), rows.map { it.target })
            val at = person.rect
            if (tried(ClickTask.Click(name), person, person.sure) && until(2800, 1900) { page().none { it.label() == person.label && it.rect() == at } }) return
        }
        throw Lost("I couldn’t open the profile of $name.")
    }

    /** Opens the row or card called [name], and searches for it when it isn’t on the page. */
    private suspend fun reveal(name: String) {
        val step = ClickTask.Click(name)
        suspend fun shown() = Reading.read { matches(step, 60) }
        if (!until(3000, 900) { shown().isNotEmpty() } && searched != name) {
            search(name)
            until(6000, 1500) { box()?.isFocused != true && shown().isNotEmpty() }
        }
        // The words in the search box, or repeated above the results, are not the product.
        val found = shown().let { all -> all.filter { t -> t.node?.let(::press)?.let { opens(it, t.label) } == true }.ifEmpty { all } }
        val exact = found.filter { ClickTask.score(it.label, name) >= 96 }
        if (found.isEmpty()) click(step) else click(step, pick(step, exact.ifEmpty { found }))
    }

    private val time = Regex("""\d?\d:\d\d(?::\d\d)?(?: ?[AaPp][Mm])?""")

    /** Every press has to show on the display before the next one, so no digit is lost or doubled. */
    private suspend fun keys(signs: List<String>, fresh: Boolean) {
        var pad = emptyMap<String, Node>()
        suspend fun read() = page().let { all ->
            Reading.read {
                val keys = all.mapNotNull { n -> KeyPad.sign(n.label())?.let { it to n } }.groupBy({ it.first }, { it.second })
                pad = keys.mapValues { (_, same) -> same.maxWith(compareBy({ press(it) != null }, { it.rect().top })) }
                all.filter { n -> n !in pad.values && !time.matches(n.label()) }.map { it.label().ifEmpty { it.typed() } }
            }
        }
        until(6500, 1500) { read(); signs.all { it in pad } }
        signs.firstOrNull { it !in pad }?.let { throw Lost("I can’t see a key for $it here.") }
        var finger = false
        suspend fun tap(sign: String, sure: Boolean) {
            check()
            val before = read()
            val key = pad[sign] ?: throw Lost("I can’t see a key for $sign here.")
            val at = key.rect()
            suspend fun touch() = screen.inject(Touch("tap", listOf(at.centerX(), at.centerY()), 40), key.windowId, key.packageName.toString())
            screen.acted()
            if (finger || press(key)?.performAction(Node.ACTION_CLICK) != true) {
                finger = true
                if (!touch()) throw Lost("Something is covering the keys.")
            }
            if (screen.settle(if (sure) 2500 else 450) { read() != before } || !sure) return
            // Some keys only answer to a finger.
            finger = true
            if (!touch() || !screen.settle(2500) { read() != before }) throw Lost("The $sign key didn’t answer.")
        }
        pad[signs.first()]?.let { screen.cursor.fly(it.rect()) }
        if (fresh && "AC" in pad) tap("AC", false)
        for (sign in signs) {
            val old = if (sign == "=") read() else emptyList()
            tap(sign, sign != "=")
            if (sign == "=") {
                val result = page().firstOrNull { it.viewIdResourceName.orEmpty().substringAfterLast('/').contains("result", true) && it.label().isNotBlank() }?.label()
                answer = result ?: read().filter { it !in old && it.any(Char::isDigit) }.minByOrNull { it.length }.orEmpty()
            }
        }
    }

    /** The switch may be the control itself, or sit at the end of the row that names it. */
    private suspend fun switch(name: String, on: Boolean, hunt: Boolean = false) {
        val target = (if (hunt) hunt(listOf(name), Here.Place.SETTINGS.labels.toList()) else null) ?: find(ClickTask.Click(name))
        val node = target.node
        val box = page().let { all ->
            Reading.read {
                val row = target.rect
                node?.takeIf { it.isCheckable } ?: node?.let(::press)?.takeIf { it.isCheckable }
                    ?: all.filter { it.isCheckable && it.rect().let { r -> r.centerY() in row.top - screen.dp(12)..row.bottom + screen.dp(12) } }.minByOrNull { kotlin.math.abs(it.rect().centerY() - row.centerY()) }
            }
        }
        // Read again from the page, because the control may be drawn anew when it changes.
        val it = box ?: node?.let(::press) ?: node
        val place = it?.rect()
        suspend fun state() = page().let { all -> Reading.read { all.any { n -> n.rect() == place && (n.isChecked || n.isSelected) } } }
        if (state() == on) {
            known = true
            return
        }
        known = false
        click(ClickTask.Click(name), if (box == null) target else Target(target.label, box.rect(), box, target.sure))
        if (box != null && !screen.settle(2500) { state() == on }) {
            // The state is known, so a second press can’t undo the first.
            screen.inject(Touch("tap", listOf(box.rect().centerX(), box.rect().centerY()), 50), box.windowId, box.packageName.toString())
            if (screen.settle(2000) { state() == on }) return
        } else return
        throw Stop("I pressed $name, but it’s still ${if (on) "off" else "on"}.")
    }

    private suspend fun button(names: List<String>): Target? =
        names.firstNotNullOfOrNull { n -> look(ClickTask.Click(n)).filter { ClickTask.score(it.label, n) >= 84 }.singleOrNull() }

    private suspend fun perform(verb: String, thing: String) {
        val whole = ClickTask.whole(verb, thing)
        val short = ClickTask.short(verb)
        suspend fun tab() =
            if (thing.isEmpty()) null
            else look(ClickTask.Click(thing)).singleOrNull { ClickTask.score(it.label, thing) >= 96 && it.node?.let { n -> n.isSelected || press(n)?.isSelected == true } != true }
        var hit: Target? = null
        var page: Target? = null
        until(6500, 1300) {
            hit = button(whole)
            page = if (hit == null) tab() else null
            hit != null || page != null || button(short) != null
        }
        page?.let {
            click(ClickTask.Click(it.label), it)
            until(3500, 1100) { button(whole + short) != null }
        }
        val it = hit ?: button(whole + short) ?: return click(ClickTask.Click(whole.first()))
        click(ClickTask.Click(it.label), it, true)
    }

    private suspend fun play(name: String) {
        if (name.isNotEmpty()) reveal(name)
        var it: Target? = null
        until(if (name.isEmpty()) 5000 else 2200, 1100) {
            it = button(listOf("Play"))
            it != null
        }
        it?.let { t -> click(ClickTask.Click(t.label), t, true) } ?: if (name.isEmpty()) click(ClickTask.Click("Play")) else Unit
    }

    private suspend fun close() {
        val cross = page().let { all -> Reading.read { all.filter { Words.close(it.label(), it.viewIdResourceName.orEmpty()) && press(it) != null }.maxByOrNull { it.rect().top } } }
        if (cross != null) return click(ClickTask.Click("Close"), Target(cross.label().ifEmpty { "Close" }, cross.rect(), cross, true), true)
        screen.acted()
        screen.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        screen.awaitUpdate(700)
    }

    private suspend fun unfollow(asked: String) {
        if (asked.isNotEmpty()) visit(asked)
        var button: Button? = null
        until(5000, 1500) {
            button = buttons(asked).firstOrNull { it.match > 1 }
            button != null
        }
        val mine = button ?: throw Lost("I can’t see whom you follow here.")
        if (mine.state != 1) throw Stop("You don’t follow them.")
        val step = ClickTask.Click(mine.node.label())
        click(step, Target(mine.node.label(), mine.node.rect(), mine.node, true), true)
        // Most apps ask once more, or open a small menu.
        val again = ClickTask.Click("Unfollow")
        if (until(1800, 900) { look(again).any { it.sure && it.node?.let(::press) != null && it.rect != mine.node.rect() } })
            click(again, look(again).last { it.sure }, true)
        if (!screen.settle(3000) { buttons(asked).none { it.match > 1 && it.state == 1 } }) throw Stop("I pressed it, but you still follow them. Please check.")
    }

    /** The control that answers best to one of [names], the first name winning a tie. One look at the page is enough for all of them. */
    private suspend fun spot(names: List<String>, floor: Int = 74, high: Int = 96): Target? =
        page().let { all ->
            Reading.read {
                val hits =
                    all.mapNotNull { n ->
                        if (n.isEditable) return@mapNotNull null
                        val label = n.label()
                        if (label.isEmpty() && n.viewIdResourceName == null || label.length > 44) return@mapNotNull null
                        var top = 0
                        var at = 0
                        names.forEachIndexed { i, name ->
                            val s = ClickTask.score(label, name, n.viewIdResourceName.orEmpty())
                            if (s > top) { top = s; at = i }
                        }
                        if (top < floor || press(n) == null) null else Triple(n, top, at)
                    }
                val exact = hits.filter { it.second >= high }
                (if (exact.isNotEmpty()) exact.minWith(compareBy({ it.third }, { -it.first.rect().top })) else hits.maxWithOrNull(compareBy({ it.second }, { -it.third })))
                    ?.let { (n) -> Target(n.label().ifBlank { names.first() }, n.rect(), n, true) }
            }
        }

    /** Is this page already the one with that name? Its title is a heading and not a button. */
    private suspend fun titled(names: List<String>): Boolean {
        val high = root()?.rect()?.let { it.top + it.height() / 6 } ?: return false
        return page().let { all -> Reading.read { all.any { n -> n.rect().top < high && press(n) == null && names.any { ClickTask.score(n.label(), it) >= 96 } } } }
    }

    private val accounts = Here.Place.ACCOUNT.labels.toList()
    private val menus = Here.Place.MENU.labels.toList()

    /**
     * Looks for one of [names] the way a person would: here, further down, then behind the account page,
     * the menu or “More”, and at last from the app’s first page. [first] are doors to try before those.
     */
    private suspend fun hunt(names: List<String>, first: List<String> = emptyList(), limit: Long = 24_000): Target? {
        val end = android.os.SystemClock.elapsedRealtime() + limit
        fun over() = android.os.SystemClock.elapsedRealtime() > end
        val tried = mutableSetOf<String>()
        suspend fun seen(wait: Long, still: Long): Target? {
            var hit: Target? = null
            until(wait, still) { hit = spot(names); hit != null }
            return hit
        }
        suspend fun look(depth: Int): Target? {
            seen(if (depth == 0) 1800 else 3000, if (depth == 0) 500 else 800)?.let { return it }
            if (depth > 0) {
                // A menu or a settings page may be longer than the screen.
                var down = 0
                while (down < 4 && !over() && scroll(true)) { down++; spot(names)?.let { return it } }
                repeat(down) { scroll(false) }
            }
            if (depth == 3) return null
            for (door in listOf(first, accounts, menus, listOf("More options", "More", "See all", "View all")).filter { it.isNotEmpty() }) {
                if (over()) return null
                check()
                val way = spot(door) ?: continue
                if (names.any { ClickTask.score(way.label, it) >= 96 } || !tried.add(door.first() + way.label)) continue
                val before = outline()
                try {
                    click(ClickTask.Click(way.label), way, meant = true, cleared = true)
                } catch (e: Moved) {
                    screen.awaitUpdate(200)
                    continue
                }
                if (!until(1500, 900) { outline() != before }) continue
                look(depth + 1)?.let { return it }
                screen.acted()
                screen.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                screen.awaitUpdate(500)
            }
            return null
        }
        look(0)?.let { return it }
        val way = WayBack(screen, root()?.packageName?.toString().orEmpty())
        for (turn in 0..5) {
            if (over() || !way.step()) break
            screen.awaitUpdate(200)
            tried.clear()
            look(if (turn == 0) 0 else 1)?.let { return it }
        }
        return null
    }

    private suspend fun go(step: ClickTask.Go) {
        known = false
        if (titled(step.labels) && spot(step.labels, 96) == null) { known = true; return }
        val target = hunt(step.labels) ?: run {
            // Something on this page may still say it in a longer line, or only in a picture.
            return click(ClickTask.Click(step.labels.first().takeIf { step.labels.size == 1 } ?: throw Missing("I can’t find ${step.title} in this app.")))
        }
        click(ClickTask.Click(target.label), target, meant = true, cleared = true)
    }

    /** Opens a thing from the list by its place or its price. */
    private suspend fun choose(order: Int, cheapest: Boolean) {
        var all = emptyList<Target>()
        until(6000, 1200) { all = Reading.read { cards() }; all.size > 1 }
        if (all.isEmpty()) throw Lost("I can’t see a list to choose from here.")
        val card =
            if (cheapest) {
                val priced = Reading.read { all.mapNotNull { t -> t.node?.let { n -> Here.price(screen.nodes(n).map { it.label() }) }?.let { t to it } } }
                priced.minByOrNull { it.second }?.first ?: throw Lost("I can’t read the prices here.")
            } else if (order == -1) all.last()
            else all.getOrNull(order - 1) ?: throw Stop("I can see only ${all.size}.")
        chosen = card.label
        click(ClickTask.Click(card.label), card, meant = true, cleared = true)
    }

    private val sizes = Regex("""(?i)\b(?:select|choose|pick|enter)(?: (?:a|the|your|an))? (?:size|colou?r|variant|option|quantity|pin ?code)\b""")

    /** The product is opened first, so that only the one that was asked for goes in the cart. */
    private suspend fun add(step: ClickTask.Add) {
        known = false
        val place = step.place
        val shelves = if (place == "wishlist") listOf("wishlist", "wish list", "favourites", "favorites") else (listOf(place) + listOf("cart", "bag", "basket", "trolley")).distinct()
        val names = shelves.map { "Add to $it" } + (if (place == "wishlist") listOf("Save to wishlist", "Wishlist", "Save", "Favourite", "Favorite", "Save for later", "Like") else listOf("Add item", "Add"))
        if (step.name.isNotEmpty()) reveal(step.name)
        else if (step.order != 0 || step.cheapest) choose(step.order, step.cheapest)
        val there = shelves.flatMap { listOf("Go to $it", "View $it", "Added to $it", "In your $it") }
        suspend fun exact() = names.firstNotNullOfOrNull { n -> look(ClickTask.Click(n)).filter { ClickTask.score(it.label, n) >= 96 }.let { all -> if (n == "Add") all.singleOrNull() else all.maxByOrNull { it.rect.top } } }
        var button: Target? = null
        var already = false
        until(5000, 1300) {
            button = exact()
            already = button == null && spot(there, 96) != null
            button != null || already
        }
        if (already) { known = true; return }
        val it = button ?: find(ClickTask.Click(names.first())).also { t -> if (ClickTask.score(t.label, names.first()) < 74) throw Lost("I can’t see “${names.first()}” here.") }
        click(ClickTask.Click(it.label), it, meant = true, cleared = true)
        screen.awaitUpdate(250)
        if (exact() != null) page().let { all -> Reading.read { all.firstOrNull { n -> sizes.containsMatchIn(n.label()) && n.label().length < 60 }?.label() } }?.let { throw Stop("It says “$it”. Choose one, then say “Add to $place” again.") }
        else if (spot(there, 96) == null) page().let { all -> Reading.read { all.firstOrNull { n -> sizes.containsMatchIn(n.label()) && n.label().length < 60 }?.label() } }?.let { throw Stop("It says “$it”. Tell me which size or option, for example “Click on M”.") }
    }

    private val leaving = listOf("Proceed to checkout", "Proceed to buy", "Go to checkout", "Continue to checkout", "Secure checkout", "Checkout", "Check out", "Checkout now", "Proceed to pay")
    /** On a cart these lead to the address. One page later the same words would order it. */
    private val ordering = listOf("Place order", "Continue", "Proceed", "Buy now", "Next")
    private val settling = Regex("""(?i)\b(?:payment (?:method|options?)|pay (?:now|₹|rs|with|using)|cash on delivery|card ending|(?:select|choose|add|confirm)(?: a| your)? (?:delivery |shipping )?address|deliver(?:y|ing)? (?:to|here|address)|shipping address|order summary|place your order)\b""")
    private val holding = Regex("""(?i)^(?:remove|delete|save for later|move to wishlist|qty|quantity|subtotal|price details)\b""")

    private suspend fun checkout() {
        suspend fun reads(what: Regex) = page().let { all -> Reading.read { all.any { what.containsMatchIn(it.label()) } } }
        suspend fun basket() = reads(holding)
        suspend fun door(): Target? = spot(leaving) ?: if (basket() && !reads(settling)) spot(ordering) else null
        var way: Target? = null
        until(1500, 500) { way = door(); way != null }
        if (way == null) {
            if (!basket() && reads(settling)) { known = true; return }
            if (!basket()) {
                val cart = hunt(Here.Place.CART.labels.toList()) ?: throw Missing("I can’t find the cart here.")
                click(ClickTask.Click(cart.label), cart, meant = true, cleared = true)
            }
            until(6000, 1500) { way = door(); way != null }
            // A long cart keeps the button at its end.
            var down = 0
            while (way == null && down++ < 5 && scroll(true)) way = door()
        }
        val button = way ?: throw if (basket()) Missing("I can’t see the checkout button in the cart.") else Stop("Your cart looks empty.")
        click(ClickTask.Click(button.label), button, meant = true, cleared = true)
        if (unseen.isNotEmpty()) throw Stop("I pressed ${unseen.take(40)}, but the page didn’t change.")
    }

    private suspend fun remove(step: ClickTask.Remove) {
        val names = listOf("Remove", "Delete", "Remove item", "Remove from ${step.place}")
        suspend fun rows() = names.firstNotNullOfOrNull { n -> look(ClickTask.Click(n)).filter { ClickTask.score(it.label, n) >= 96 }.ifEmpty { null } }.orEmpty()
        if (rows().isEmpty()) {
            val cart = hunt((if (step.place == "wishlist") Here.Place.WISHLIST else Here.Place.CART).labels.toList()) ?: throw Missing("I can’t find the ${step.place} here.")
            click(ClickTask.Click(cart.label), cart, meant = true, cleared = true)
            until(4000, 1200) { rows().isNotEmpty() }
        }
        val all = rows()
        if (all.isEmpty()) throw Stop("I can’t see anything to remove here.")
        val button =
            if (step.name.isEmpty()) all.singleOrNull() ?: throw Stop("There are ${all.size} things here. Say which one to remove.")
            else {
                val title = look(ClickTask.Click(step.name)).firstOrNull() ?: throw Missing("I can’t see ${step.name} in the ${step.place}.")
                all.filter { it.rect.centerY() >= title.rect.top }.minByOrNull { it.rect.top } ?: all.minBy { kotlin.math.abs(it.rect.centerY() - title.rect.centerY()) }
            }
        click(ClickTask.Click(button.label), button, meant = true, cleared = true)
    }

    private suspend fun send(text: String, comment: Boolean = false) {
        suspend fun box() = fields().firstOrNull { !it.isShowingHintText && it.text?.toString()?.trim() == text.trim() }
        if (text.isBlank() || box() == null) throw Stop("The message changed, so I didn’t send it.")
        var buttons = emptyList<Node>()
        screen.settle(2500) {
            buttons =
                page().filter {
                    !it.isEditable && press(it) != null &&
                        (ClickTask.sendButton(it.label(), it.viewIdResourceName.text()) || comment && ClickTask.postButton(it.label()))
                }.distinctBy { (press(it) ?: it).rect() }
            buttons.isNotEmpty()
        }
        val node = buttons.singleOrNull() ?: throw Stop("I typed it, but I can’t tell which button sends it.")
        click(ClickTask.Click("Send"), Target(node.label().ifBlank { "Send" }, node.rect(), node, true), true)
        if (!screen.settle(3000) { box() == null }) throw Stop("I pressed Send, but the text is still there. Check the chat.")
    }

    private fun press(node: Node): Node? = node.presses()

    private suspend fun look(step: ClickTask.Click): List<Target> = Reading.read { matches(step) }

    /**
     * The things in the main list, such as products or posts: the largest group of boxes of one size.
     * Tabs, filters and buttons are smaller and stay out of the count.
     */
    private fun cards(): List<Target> {
        val page = root() ?: return emptyList()
        val area = page.rect()
        val high = screen.dp(52)
        val boxes =
            screen.nodes(page).filter { n ->
                val r = n.rect()
                n.isEnabled && !n.isEditable && n.isClickable && r.height() >= high && r.width() >= area.width() / 4 &&
                    r.top >= area.top + area.height() / 10 && r.height() < area.height() * 4 / 5 && Rect.intersects(area, r)
            }
        fun words(n: Node) = screen.nodes(n).map { it.label() }.firstOrNull { it.length > 1 }
        val named = boxes.mapNotNull { n -> words(n)?.let { n to it } }
        val outer = named.filter { (n) -> named.none { (o) -> o != n && o.rect() != n.rect() && o.rect().contains(n.rect()) } }
        return outer
            .groupBy { (n) -> n.rect().width() / screen.dp(12) }
            .values.let { all -> all.filter { it.size > 1 }.ifEmpty { all } }
            .maxByOrNull { group -> group.sumOf { (n) -> n.rect().let { it.width().toLong() * it.height() } } }.orEmpty()
            .sortedWith(compareBy({ (n) -> n.rect().top / 24 }, { (n) -> n.rect().left }))
            .map { (n, label) -> Target(label, n.rect(), n, true) }
    }

    /** With [floor], every control that answers at least that well, and not only the best. */
    private fun matches(step: ClickTask.Click, floor: Int = 0): List<Target> {
        if (ClickTask.counted(step)) cards().takeIf { it.size >= maxOf(1, step.order) }?.let { return it }
        val page = root() ?: return emptyList()
        val area = page.rect()
        val hits =
            screen.nodes(page).mapNotNull { node ->
                val r = node.rect()
                if (r.isEmpty || !Rect.intersects(area, r) || !node.isEnabled) return@mapNotNull null
                // The words Blu just typed are not the result it is looking for.
                if (node.isEditable && node.typed().isNotEmpty() && Words.same(node.typed(), step.name)) return@mapNotNull null
                val label = node.label().ifBlank { node.hintText?.toString().orEmpty() }
                // Nor is the bar that repeats them above the results.
                if (searched.isNotEmpty() && Words.same(label, searched) && listOfNotNull(node, press(node)).any { Words.searchId(it.viewIdResourceName.orEmpty().substringAfterLast('/')) }) return@mapNotNull null
                val s = ClickTask.score(label, step.name, node.viewIdResourceName.orEmpty())
                if (s == 0) null else Triple(node, label, s)
            }
        if (hits.isEmpty())
            return if (!ClickTask.searches(step.name)) emptyList()
            else searchOpeners(screen.nodes(page)).take(1).map { Target(it.label().ifBlank { "Search" }, it.rect(), it, true) }
        // A label and the row around it are one control.
        val grouped =
            hits
                .groupBy { (node) -> (press(node) ?: node).rect() }
                .map { (_, group) -> group.maxBy { it.third } }
        val top = grouped.maxOf { it.third }
        // Equal answers compete. A clickable one beats a heading that says the same.
        // A loose word in a heading, like Recordings for “record”, gives way to a button.
        val buttons = if (floor > 0 || step.order != 0 || top >= 84) emptyList() else grouped.filter { press(it.first) != null }
        val best =
            if (buttons.isNotEmpty() && grouped.none { it.third == top && press(it.first) != null }) buttons.filter { b -> b.third == buttons.maxOf { it.third } }
            else grouped.filter { it.third >= if (floor > 0) floor else if (step.order != 0) 50 else top }
        val able = best.filter { press(it.first) != null }.ifEmpty { best }
        return able
            .sortedWith(compareBy({ it.first.rect().top / 24 }, { it.first.rect().left }))
            .map { (node, label, s) ->
                val shown = node.rect()
                // Press where the words are, so a link inside a long card is still the one hit.
                val whole = (press(node) ?: node).rect()
                val at = if (shown.height() > 6 && shown.width() > 6) shown else whole
                Target(label.ifBlank { step.name }, at, node, s >= 60 || best === buttons || best.size == 1 && s >= 50 && grouped.size > 1 && press(node) != null)
            }
    }

    private suspend fun read(step: ClickTask.Click): List<Target> {
        val lines =
            withTimeoutOrNull(5000) {
                suspendCancellableCoroutine<List<Pair<String, Rect>>> { wait ->
                    screen.ocr { if (wait.isActive) wait.resume(it) }
                }
            } ?: return emptyList()
        val scored = lines.map { it to ClickTask.score(it.first, step.name) }.filter { it.second >= 50 }
        val top = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored
            .filter { it.second == top }
            .map { (line, s) -> Target(line.first, line.second, null, s >= 60) }
    }

    private suspend fun find(step: ClickTask.Click): Target {
        val until = android.os.SystemClock.elapsedRealtime() + 20_000
        val way = WayBack(screen, root()?.packageName?.toString().orEmpty())
        // Below first, then back up past the place it started from.
        var down = !ClickTask.searches(step.name)
        var turned = false
        var scrolls = 0
        var tries = 0
        while (android.os.SystemClock.elapsedRealtime() < until) {
            currentCoroutineContext().ensureActive()
            check()
            var found = look(step)
            // Give a page that is still loading a moment before moving it.
            if (found.isEmpty() && ++tries > 4) {
                screen.clearTop()
                if (way.notice()) {
                    tries = 2
                    continue
                }
                found = read(step)
                // Scrolling through every chat is slow. Its own search is not.
                if (found.isEmpty() && way.messenger && step.name.lowercase() !in controls) break
                if (found.isEmpty()) {
                    if (scrolls++ >= (if (turned) 9 else 6) || !scroll(down)) {
                        if (turned) break
                        turned = true
                        down = !down
                        scrolls = 0
                        if (!scroll(down)) break
                    }
                    tries = 3
                }
            }
            if (found.isNotEmpty()) return pick(step, found)
            screen.awaitUpdate(if (tries < 2) 120 else 260)
        }
        throw Missing("I can’t see ${step.name} here.")
    }

    private suspend fun pick(step: ClickTask.Click, found: List<Target>): Target {
        if (step.order == -1) return found.last()
        if (step.order > 0)
            return found.getOrNull(step.order - 1) ?: throw Stop("I can see only ${found.size}.")
        if (found.size == 1) return found.single()
        val some = found.take(8)
        val answer = CompletableDeferred<Int>()
        val names =
            some.mapIndexed { i, t ->
                val around = t.node?.parent?.let(::words).orEmpty().filter { it != t.label }.take(2)
                "${i + 1}. " + (listOf(t.label) + around).joinToString(" · ").take(70)
            }
        screen.choose("Which ${step.name}?", names) { answer.complete(it) }
        sky.speak("I see ${found.size}. Which one?")
        val n = withTimeoutOrNull(30_000) { answer.await() }
        if (n == null || n !in some.indices) {
            screen.dismiss()
            throw Stop("Okay, I left it.")
        }
        screen.awaitUpdate(220)
        return some[n]
    }

    private fun words(node: Node): List<String> =
        (0 until minOf(12, node.childCount)).mapNotNull { node.getChild(it)?.label()?.takeIf(String::isNotBlank) }

    private val controls =
        setOf("settings", "calls", "updates", "status", "communities", "menu", "more", "more options", "camera", "back", "send", "attach", "mute", "new chat", "new group", "archived", "starred", "unread", "groups", "contacts", "saved messages")

    /** In a messenger, a name that isn’t on the page is a chat further down. Its search finds it. */
    private suspend fun person(step: ClickTask.Click): Boolean {
        val pkg = root()?.packageName?.toString() ?: return false
        if (pkg !in SocialApps.chats || step.order != 0 || step.kind != ClickTask.Kind.TAP || step.name.lowercase() in controls || step.name.length !in 2..60) return false
        return try {
            Navigation(screen, pkg).chat(Request.Chat(pkg, step.name, "", false))
            true
        } catch (e: Navigation.Changed) {
            false
        }
    }

    /** False when the page changed under the cursor and nothing was pressed. */
    private suspend fun tried(step: ClickTask.Click, target: Target, meant: Boolean) =
        try {
            click(step, target, meant)
            true
        } catch (e: Moved) {
            screen.awaitUpdate(180)
            false
        }

    private var revealed = false

    private suspend fun click(step: ClickTask.Click) {
        var wanted = step
        var again = 0
        while (true) {
            val target =
                try {
                    find(wanted)
                } catch (e: Missing) {
                    if (person(wanted)) return
                    // “Search Central Park and save it”: the button is on the page of the result.
                    if (searched.isNotEmpty() && !revealed && ClickTask.acts(wanted.name) && !Words.same(wanted.name, searched)) {
                        revealed = true
                        reveal(searched)
                        continue
                    }
                    val (kind, name) = help(e, "I can’t see ${wanted.name} here. What should I click instead?")
                    if (kind == Reply.Kind.SKIP) return
                    if (kind == Reply.Kind.NAME) wanted = step.copy(name = name, order = 0)
                    continue
                }
            try {
                return click(wanted, target)
            } catch (e: Moved) {
                if (++again > 4) throw e
                screen.awaitUpdate(180)
            }
        }
    }

    /**
     * [meant] marks a button the person asked for by what it does, such as Follow or Send. [cleared] marks
     * one that was asked for and spends nothing, such as the way from the cart to checkout.
     */
    private suspend fun click(step: ClickTask.Click, target: Target, meant: Boolean = false, cleared: Boolean = false) {
        val window = root()?.windowId ?: throw Stop("The screen changed.")
        val id = target.node?.viewIdResourceName.orEmpty().substringAfterLast('/').replace('_', ' ')
        val earlier = outline()
        screen.cursor.fly(target.rect)
        val named = meant || ClickTask.score(target.label, step.name) >= 96
        if (
            sky.reviews ||
                !cleared && !target.sure ||
                !cleared && ClickTask.serious(target.label + " " + id) ||
                // The person said this exact button. Anything looser that sends or saves is checked.
                !named && !cleared && Goal.blocked(target.label)
        ) {
            val yes = CompletableDeferred<Boolean>()
            screen.confirm(
                "Click “${target.label.take(60)}”?",
                "Blu is pointing at it.",
                { yes.complete(true) },
                { yes.complete(false) },
            )
            if (withTimeoutOrNull(26_000) { yes.await() } != true) {
                screen.dismiss()
                throw Stop("Okay, I didn’t click it.")
            }
            screen.settle(900) { root()?.windowId == window }
        }
        check()
        val page = root()
        if (page == null || page.windowId != window) throw Moved("The screen changed. Try again.")
        // The page may have moved while the cursor travelled. Never press a stale spot.
        if (target.node != null && (!target.node.refresh() || !target.node.isVisibleToUser))
            throw Moved("${target.label} moved. Try again.")
        val rect = if (target.node != null) target.node.rect() else target.rect
        if (rect.isEmpty) throw Moved("${target.label} moved. Try again.")
        if (rect != target.rect) screen.cursor.fly(rect)
        val start = outline().also { compare(earlier, it) }
        unseen = ""
        screen.cursor.press()
        screen.acted()
        val node = target.node?.let(::press)
        val done =
            when (step.kind) {
                ClickTask.Kind.TAP -> !finger && node?.performAction(Node.ACTION_CLICK) == true
                ClickTask.Kind.HOLD ->
                    node?.isLongClickable == true && node.performAction(Node.ACTION_LONG_CLICK)
                ClickTask.Kind.DOUBLE -> false
            }
        if (!done) {
            // Many websites and games draw controls that report no click action.
            val kind =
                when (step.kind) {
                    ClickTask.Kind.TAP -> "tap"
                    ClickTask.Kind.HOLD -> "long press"
                    ClickTask.Kind.DOUBLE -> "double tap"
                }
            val touch =
                Touch(
                    kind,
                    listOf(rect.centerX(), rect.centerY()),
                    if (step.kind == ClickTask.Kind.HOLD) 680 else 50,
                )
            if (!screen.inject(touch, window, page.packageName.toString())) {
                if (screen.keyboardOpen) {
                    // The keyboard covers the lower half of the page. Close it and look again.
                    screen.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    if (screen.settle(1200) { !screen.keyboardOpen }) throw Moved("The keyboard is covering ${target.label}.")
                }
                throw Lost("Something is covering ${target.label}.")
            }
        }
        suspend fun moved() = root()?.windowId != window || outline().let { now -> ticked(start, now); still(now) != still(start) }
        if (screen.settle(1100, ::moved)) return
        unseen = target.label
        if (step.kind != ClickTask.Kind.TAP || node == null || !done || target.node.isSelected || ClickTask.once(target.label) || ClickTask.serious(target.label)) return
        // Some buttons accept a click and only answer to a finger, and a busy page can swallow one.
        // A slow page gets time first, and a button that has changed its name is not pressed again.
        if (screen.settle(1500, ::moved) || !live()) {
            unseen = ""
            return
        }
        if (!Reading.read { target.node.refresh() } || target.node.rect() != rect || page().none { it.rect() == rect && it.label().ifBlank { it.hintText.text() }.ifBlank { target.label } == target.label }) return
        screen.acted()
        if (screen.inject(Touch("tap", listOf(rect.centerX(), rect.centerY()), 50), window, page.packageName.toString()) && screen.settle(1800, ::moved)) {
            unseen = ""
            finger = true
        }
    }

    /** A card or a row with several things on it leads somewhere. */
    private suspend fun opens(node: Node, label: String) =
        !ClickTask.acts(label) && !ClickTask.serious(label) && !node.isCheckable &&
            Reading.read { screen.nodes(node).map { it.label() }.filter { it.isNotEmpty() }.distinct().size > 1 }

    /** What was pressed last, when nothing on the page answered. */
    private var unseen = ""

    /** This app has a button that ignored a click and answered a finger. */
    private var finger = false

    private val counting = Regex("""[\d\s:.,%]+(?:[AaPp][Mm])?""")

    /** Where a clock or a counter runs by itself. Any other number that changes is the page answering. */
    private val running = mutableSetOf<Rect>()

    private fun still(page: List<Triple<String, Rect, Boolean>>) = page.map { if (it.second in running && counting.matches(it.first)) it.copy(first = "") else it }

    /** A clock that moves on by a second or two does so by itself. */
    private fun ticked(old: List<Triple<String, Rect, Boolean>>, now: List<Triple<String, Rect, Boolean>>) {
        fun seconds(text: String) = if (time.matches(text)) text.substringBefore(' ').split(':').fold(0) { all, n -> all * 60 + n.toInt() } else null
        val then = old.associate { it.second to it.first }
        for ((label, at) in now) {
            val a = then[at]?.let(::seconds) ?: continue
            val b = seconds(label) ?: continue
            if (b != a && (b - a in -2..5 || a - b >= 55)) running += at
        }
    }

    private fun compare(old: List<Triple<String, Rect, Boolean>>, now: List<Triple<String, Rect, Boolean>>) {
        val then = old.associate { it.second to it.first }
        for ((label, at) in now) if (counting.matches(label) && then[at].let { it != null && it != label && counting.matches(it) }) running += at
    }

    /** Opens each result of a map search and reads the name, phone number and address on its page. */
    /** One result of a map with whatever stands under its name. */
    internal data class Shown(val name: String, val about: List<String>)

    private val mapButtons = Regex("""(?i)^(?:directions?|call|website|share|save[d]?|order(?: online)?|menu|reserve|book|filters?|sort(?: by)?.*|open now|top rated|start|view (?:list|map)|search this area|sign in|use app|open app|more|close|back|clear.*)$""")

    /** The places a map lists now, once it shows [query]. */
    internal suspend fun shown(query: String = "", limit: Long = 2600): List<Shown> {
        val topic = query.replace(Regex("(?i) near (?:me|.*)$"), "").trim()
        suspend fun read(): List<Shown> = Reading.read {
            val loose = screen.root()?.packageName?.toString() != Directions.MAPS
            cards().mapNotNull { c ->
                val about = c.node?.let { n -> screen.nodes(n).map { it.label() }.filter { it.isNotEmpty() && it != c.label } }.orEmpty()
                val name = c.label.lineSequence().first().trim()
                Shown(name.take(60), about).takeIf { (loose || about.isNotEmpty()) && name.any(Char::isLetter) && name.length > 2 && !mapButtons.matches(name) }
            }.distinctBy { it.name }
        }
        var found = emptyList<Shown>()
        screen.settle(limit) {
            val ready = topic.isEmpty() || page().let { all -> Reading.read { all.any { it.label().contains(topic, true) } } }
            if (ready) found = read()
            found.isNotEmpty()
        }
        return found
    }

    /** The name on the page of one place: the last line of words above its Directions button. */
    internal suspend fun placeTitle(): String? = page().let { all ->
        Reading.read {
            val button = all.filter { Regex("(?i)directions?").matches(it.label()) }.singleOrNull()?.rect() ?: return@read null
            all.filter { !it.isEditable && it.rect().bottom <= button.top + 8 && it.label().any(Char::isLetter) && !mapButtons.matches(it.label()) && it.label().length in 3..80 }
                .maxByOrNull { it.rect().height() * 100 + it.rect().top / 10 }?.label()
        }
    }

    /** Distance and time of the route to [end], once the map shows them. */
    internal suspend fun trip(end: String, old: PlaceQuestion.Companion.Trip?, limit: Long = 9000): PlaceQuestion.Companion.Trip? {
        val key = end.split(' ', ',').firstOrNull { it.length > 2 }?.take(12).orEmpty()
        var seen: PlaceQuestion.Companion.Trip? = null
        val began = android.os.SystemClock.elapsedRealtime()
        val good = screen.settle(limit) {
            val labels = page().let { all -> Reading.read { all.map { it.label() } } }
            seen = PlaceQuestion.trip(labels)
            // The list that was open before also has distances on it. A route has a time and is new.
            val sure = seen?.time != null && seen != old || android.os.SystemClock.elapsedRealtime() - began > 3500
            seen != null && sure && labels.any { it.contains(key, true) }
        }
        return seen?.takeIf { good || it != old }
    }

    internal suspend fun tripNow() = page().let { all -> PlaceQuestion.trip(Reading.read { all.map { it.label() } }) }

    internal suspend fun directory(kind: String, limit: Int): List<Outreach.Place> {
        val found = linkedMapOf<String, Outreach.Place>()
        // A result has a rating or an address under its name. Tabs and chips only have a name.
        fun fresh() = cards().filter { c ->
            c.label !in found.keys && c.label.any(Char::isLetter) &&
                c.node?.let { n -> screen.nodes(n).map { it.label() }.filter { it.isNotEmpty() && it != c.label }.any() } == true
        }
        suspend fun contact(): Pair<String?, String?> = page().let { all ->
            Reading.read { all.map { it.label() }.let { l -> l.firstNotNullOfOrNull(Outreach::number) to l.firstNotNullOfOrNull(Outreach::mail) } }
        }
        // Maps shows the page it was left on until the search has loaded.
        screen.settle(9000) { page().let { all -> Reading.read { all.any { it.label().contains(kind, true) } } } && Reading.read { fresh() }.isNotEmpty() }
        var ends = 0
        while (found.size < limit && ends < 2) {
            check()
            val next = Reading.read { fresh() }.firstOrNull()
            if (next == null) {
                if (scroll(true)) until(900, 300) { Reading.read { fresh() }.isNotEmpty() } else ends = 2
                ends++
                continue
            }
            ends = 0
            sky.show("Reading ${next.label.take(40)}…")
            val list = outline()
            val moved = runCatching { click(ClickTask.Click(next.label), next, meant = true, cleared = true) }
            currentCoroutineContext().ensureActive()
            // One place that doesn’t open must not end the search for the others.
            if (moved.isFailure) {
                if (moved.exceptionOrNull() !is Stop) throw moved.exceptionOrNull()!!
                found[next.label] = Outreach.Place(next.label)
                continue
            }
            var seen: Pair<String?, String?> = null to null
            until(2600, 900) { contact().also { seen = it }.first != null }
            if (seen.first == null && scroll(true)) seen = contact()
            found[next.label] = Outreach.Place(next.label, seen.first, seen.second)
            // Back to the same list, where this place is already known.
            repeat(2) {
                if (outline() != list && Reading.read { fresh() + cards().filter { it.label in found.keys } }.none { it.label in found.keys && it.label != next.label || it.label == next.label && it.rect == next.rect }) {
                    screen.acted()
                    screen.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    until(2600, 700) { outline() == list }
                }
            }
        }
        return found.values.toList()
    }

    private suspend fun scroll(down: Boolean): Boolean {
        val page = root() ?: return false
        val action = if (down) Node.ACTION_SCROLL_FORWARD else Node.ACTION_SCROLL_BACKWARD
        val list =
            screen
                .nodes(page)
                .filter { it.isScrollable && it.actionList.any { a -> a.id == action } }
                .maxByOrNull { it.rect().let { r -> r.height() * r.width() } } ?: return false
        screen.acted()
        if (!list.performAction(action)) return false
        screen.awaitUpdate(500)
        return true
    }

    private suspend fun write(text: String, into: Node? = null) {
        var field: Node? = into
        if (into == null) screen.settle(3500) {
            field =
                fields().let { all -> all.singleOrNull { it.isFocused } ?: all.singleOrNull() }
            field != null
        }
        var node = field
        if (node != null && !node.isFocused) {
            // Opening a bar can replace its box, so take the one that has the cursor now.
            screen.openBox(node)
            node = fields().let { all -> all.singleOrNull { it.isFocused } ?: node.takeIf { it.refresh() } ?: all.singleOrNull() }
        }
        if (node == null) {
            val (kind, name) =
                help(Lost("Click the box you want me to type in first."), "Which box should I type in? Say its name.")
            if (kind == Reply.Kind.SKIP) return
            if (kind == Reply.Kind.NAME) click(ClickTask.Click(name))
            return write(text)
        }
        if (ClickTask.secret(about(node)))
            throw Stop("I leave private fields to you.")
        screen.cursor.fly(node.rect())
        screen.cursor.press()
        screen.acted()
        // The keyboard’s Search and Enter keys answer only to a focused box.
        if (!node.isFocused && !node.performAction(Node.ACTION_FOCUS)) node.performAction(Node.ACTION_CLICK)
        val args =
            android.os.Bundle().apply {
                putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
        if (!node.performAction(Node.ACTION_SET_TEXT, args) && !screen.retryKeyboard(node, text) && !screen.typeSearch(text)) throw Lost("This box didn’t accept typing.")
        typed = text
        screen.awaitUpdate(90)
    }

    private fun CharSequence?.text() = this?.toString() ?: ""
}
